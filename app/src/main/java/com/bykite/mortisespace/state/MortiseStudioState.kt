package com.bykite.mortisespace.state

import android.content.BroadcastReceiver
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ApplicationInfo
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.util.Log
import androidx.core.content.FileProvider
import com.bykite.mortisespace.mortisecore.Aabb3f
import com.bykite.mortisespace.mortisecore.InterferenceEngine
import com.bykite.mortisespace.mortisecore.JointParams
import com.bykite.mortisespace.mortisecore.JointType
import com.bykite.mortisespace.mortisecore.MechanicsEvaluation
import com.bykite.mortisespace.mortisecore.MechanicsEvaluator
import com.bykite.mortisespace.mortisecore.MortiseAssembly
import com.bykite.mortisespace.mortisecore.MortiseExporter
import com.bykite.mortisespace.mortisecore.MortiseJointFactory
import com.bykite.mortisespace.mortisecore.PullAxis
import com.bykite.mortisespace.mortisecore.SolveStep
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class BlockedFeedback(
    val partId: String,
    val partNameZh: String,
    val axis: PullAxis,
    val blockedByNameZh: String,
    val freeTravelMm: Float,
    val oppositeFreeTravelMm: Float = 0f,
    val contactRegionMm: Aabb3f?,
    val timestampMs: Long = System.currentTimeMillis(),
)

data class GuideHint(
    val partId: String,
    val axis: PullAxis,
    val timestampMs: Long = System.currentTimeMillis(),
)

data class ExportReport(
    val formatLabel: String,
    val fileCount: Int,
    val totalTriangles: Int,
    val outputDirPath: String,
    val zipFilePath: String,
    val publicDownloadLabel: String?,
    val messageZh: String,
)

enum class LeftTab(val labelZh: String) {
    CATALOG("榫卯图鉴"),
    CHALLENGE("拆装挑战"),
}

data class MortiseStudioUiState(
    val jointType: JointType = JointType.ZONGJIAO_CORNER,
    val params: JointParams = JointParams(),
    val assembly: MortiseAssembly,
    val evaluation: MechanicsEvaluation,
    val solvePlan: List<SolveStep>,
    val meshRevision: Long = 1L,
    val explodeProgress: Float = 0.0f,
    val xrayMode: Boolean = false,
    val autoRotate: Boolean = false,
    val stageYawDeg: Float = 36f,
    val stagePitchDeg: Float = 24f,
    val leftTab: LeftTab = LeftTab.CATALOG,
    val selectedPartId: String? = null,
    val removedParts: Map<String, PullAxis> = emptyMap(),
    val attemptCount: Int = 0,
    val blockedCount: Int = 0,
    val challengeSolved: Boolean = false,
    val blockedFeedback: BlockedFeedback? = null,
    val activeHint: GuideHint? = null,
    val statusBannerZh: String = "拖动爆炸滑块或切入拆装挑战，探索暗榫互锁奥秘。",
    val lastExport: ExportReport? = null,
)

/**
 * Process-wide reactive store synchronizing the 3 PICO Shared Space windows:
 * Center Volumetric Bench (`mortise_bench`), Left Catalog/Challenge (`catalog_challenge`),
 * and Right Parametric Workshop (`param_workshop`).
 */
object MortiseStudioStore {

    private const val TAG = "MortiseSpace"
    const val DEBUG_ACTION = "com.bykite.mortisespace.DEBUG_CMD"

    private val _state: MutableStateFlow<MortiseStudioUiState> = MutableStateFlow(buildInitialState())
    val state: StateFlow<MortiseStudioUiState> = _state.asStateFlow()

    @Volatile
    private var receiverRegistered = false

    private fun buildInitialState(): MortiseStudioUiState {
        val defaultType = JointType.ZONGJIAO_CORNER
        val defaultParams = JointParams()
        val assembly = MortiseJointFactory.generate(defaultType, defaultParams)
        val eval = MechanicsEvaluator.evaluate(assembly)
        val plan = InterferenceEngine.solveDisassembly(assembly).orEmpty()
        return MortiseStudioUiState(
            jointType = defaultType,
            params = defaultParams,
            assembly = assembly,
            evaluation = eval,
            solvePlan = plan,
            meshRevision = 1L,
            selectedPartId = assembly.parts.lastOrNull()?.id,
        )
    }

    fun selectJoint(type: JointType) {
        _state.update { cur ->
            val assembly = MortiseJointFactory.generate(type, cur.params)
            val eval = MechanicsEvaluator.evaluate(assembly)
            val plan = InterferenceEngine.solveDisassembly(assembly).orEmpty()
            cur.copy(
                jointType = type,
                assembly = assembly,
                evaluation = eval,
                solvePlan = plan,
                meshRevision = cur.meshRevision + 1L,
                explodeProgress = 0.0f,
                selectedPartId = assembly.parts.firstOrNull()?.id,
                removedParts = emptyMap(),
                attemptCount = 0,
                blockedCount = 0,
                challengeSolved = false,
                blockedFeedback = null,
                activeHint = null,
                statusBannerZh = "已载入【${type.displayNameZh}】（${assembly.parts.size} 件 · ${assembly.totalTriangles} 三角面）",
            )
        }
        logState("selectJoint(${type.id})")
    }

    fun updateParams(transform: (JointParams) -> JointParams) {
        _state.update { cur ->
            val nextParams = transform(cur.params).validated()
            if (nextParams == cur.params) return@update cur
            val assembly = MortiseJointFactory.generate(cur.jointType, nextParams)
            val eval = MechanicsEvaluator.evaluate(assembly)
            val plan = InterferenceEngine.solveDisassembly(assembly).orEmpty()
            cur.copy(
                params = nextParams,
                assembly = assembly,
                evaluation = eval,
                solvePlan = plan,
                meshRevision = cur.meshRevision + 1L,
                blockedFeedback = null,
            )
        }
        logState("updateParams")
    }

    fun resetParams() {
        updateParams { JointParams() }
        setStatus("参数已恢复默认木作规格（36mm / 0.20mm 公差）")
    }

    fun setExplodeProgress(progress: Float) {
        val clamped = progress.coerceIn(0f, 1f)
        _state.update { cur ->
            cur.copy(
                explodeProgress = clamped,
                removedParts = if (clamped > 0.02f && cur.leftTab == LeftTab.CATALOG) emptyMap() else cur.removedParts,
                blockedFeedback = null,
                activeHint = null,
            )
        }
    }

    fun toggleXray(enabled: Boolean? = null) {
        _state.update { cur ->
            val next = enabled ?: !cur.xrayMode
            cur.copy(
                xrayMode = next,
                statusBannerZh = if (next) "X 光剖切已开启：半透外壳 + 金线暗槽轮廓" else "已切回实体 PBR 木纹质感",
            )
        }
        logState("toggleXray")
    }

    fun toggleAutoRotate(enabled: Boolean? = null) {
        _state.update { cur -> cur.copy(autoRotate = enabled ?: !cur.autoRotate) }
    }

    fun setStageAngles(yawDeg: Float, pitchDeg: Float) {
        _state.update { cur ->
            cur.copy(
                stageYawDeg = ((yawDeg % 360f) + 360f) % 360f,
                stagePitchDeg = pitchDeg.coerceIn(-65f, 75f),
            )
        }
    }

    fun nudgeStageAngles(deltaYaw: Float, deltaPitch: Float) {
        _state.update { cur ->
            cur.copy(
                stageYawDeg = (((cur.stageYawDeg + deltaYaw) % 360f) + 360f) % 360f,
                stagePitchDeg = (cur.stagePitchDeg + deltaPitch).coerceIn(-65f, 75f),
            )
        }
    }

    fun setLeftTab(tab: LeftTab) {
        _state.update { cur ->
            if (tab == LeftTab.CHALLENGE) {
                cur.copy(
                    leftTab = tab,
                    explodeProgress = 0f,
                    autoRotate = false,
                    selectedPartId = cur.selectedPartId ?: cur.assembly.parts.firstOrNull()?.id,
                    statusBannerZh = "拆装挑战：选中构件并沿空间轴试抽，错向将被三维防干涉拦截。",
                )
            } else {
                cur.copy(
                    leftTab = tab,
                    blockedFeedback = null,
                    activeHint = null,
                    statusBannerZh = "图鉴浏览：拖动爆炸滑块或开启 X 光观察内部暗槽。",
                )
            }
        }
        logState("setLeftTab(${tab.name})")
    }

    fun selectPart(partId: String) {
        _state.update { cur ->
            val part = cur.assembly.partById(partId) ?: return@update cur
            cur.copy(
                selectedPartId = partId,
                blockedFeedback = null,
                activeHint = null,
                statusBannerZh = "已选中【${part.displayNameZh}】· ${part.roleZh}",
            )
        }
    }

    fun attemptPullSelected(axis: PullAxis) {
        val cur = _state.value
        val partId = cur.selectedPartId ?: cur.assembly.parts.firstOrNull { it.id !in cur.removedParts }?.id ?: return
        attemptPull(partId, axis)
    }

    fun attemptPull(partId: String, axis: PullAxis) {
        _state.update { cur ->
            if (cur.challengeSolved || cur.assembly.parts.size - cur.removedParts.size <= 1) {
                return@update cur.copy(
                    statusBannerZh = "当前木构已全部解锁通关，点击「重置」可再战。",
                )
            }
            val part = cur.assembly.partById(partId) ?: return@update cur
            if (partId in cur.removedParts) {
                return@update cur.copy(statusBannerZh = "【${part.displayNameZh}】已抽出，请选择其余在位构件。")
            }
            val activeOthers = cur.assembly.parts.filter { it.id != partId && it.id !in cur.removedParts }
            if (activeOthers.isEmpty()) {
                return@update cur.copy(
                    challengeSolved = true,
                    statusBannerZh = "当前木构已全部解锁通关，点击「重置」可再战。",
                )
            }
            val maxDist = maxOf(
                cur.assembly.boundsMm.sizeX,
                cur.assembly.boundsMm.sizeY,
                cur.assembly.boundsMm.sizeZ,
            ) * 2.5f + 20f

            val sweep = InterferenceEngine.checkAxialSweep(part, activeOthers, axis, maxDist)
            if (sweep.canPullOut) {
                val nextRemoved = cur.removedParts + (partId to axis)
                val remaining = cur.assembly.parts.filter { it.id !in nextRemoved }
                val solved = remaining.size <= 1
                val nextSelected = if (solved) null else remaining.firstOrNull()?.id
                val banner = if (solved) {
                    "全部解锁通关！共尝试 ${cur.attemptCount + 1} 次，受阻 ${cur.blockedCount} 次。"
                } else {
                    "顺滑抽出【${part.displayNameZh}】（${axis.labelZh}），剩余 ${remaining.size} 件。"
                }
                cur.copy(
                    leftTab = LeftTab.CHALLENGE,
                    explodeProgress = 0f,
                    removedParts = nextRemoved,
                    attemptCount = cur.attemptCount + 1,
                    challengeSolved = solved,
                    selectedPartId = nextSelected,
                    blockedFeedback = null,
                    activeHint = null,
                    statusBannerZh = banner,
                )
            } else {
                val oppSweep = InterferenceEngine.checkAxialSweep(part, activeOthers, axis.opposite(), 4f)
                val blockerName = sweep.blockedByPartId?.let { cur.assembly.partById(it)?.displayNameZh } ?: "相邻构件"
                val playStr = String.format(Locale.US, "%.2f", sweep.freeTravelMm)
                cur.copy(
                    leftTab = LeftTab.CHALLENGE,
                    explodeProgress = 0f,
                    selectedPartId = partId,
                    attemptCount = cur.attemptCount + 1,
                    blockedCount = cur.blockedCount + 1,
                    blockedFeedback = BlockedFeedback(
                        partId = partId,
                        partNameZh = part.displayNameZh,
                        axis = axis,
                        blockedByNameZh = blockerName,
                        freeTravelMm = sweep.freeTravelMm,
                        oppositeFreeTravelMm = oppSweep.freeTravelMm,
                        contactRegionMm = sweep.contactRegionMm,
                    ),
                    activeHint = null,
                    statusBannerZh = "干涉受阻：【${part.displayNameZh}】沿 ${axis.code} 被【$blockerName】锁死（微动 ${playStr}mm）",
                )
            }
        }
        logState("attemptPull($partId,${axis.code})")
    }

    fun requestSolverHint() {
        val cur = _state.value
        val remaining = cur.assembly.parts.filter { it.id !in cur.removedParts }
        if (remaining.size <= 1) {
            setStatus("当前木构已全部解开，点击「还原合拢」可重新挑战。")
            return
        }
        for (part in remaining) {
            val legal = InterferenceEngine.legalPullAxes(cur.assembly, part.id, cur.removedParts.keys)
            if (legal.isNotEmpty()) {
                val preferred = legal.maxByOrNull { it.toVec3f().dot(part.explodeDirection) } ?: legal.first()
                _state.update {
                    it.copy(
                        leftTab = LeftTab.CHALLENGE,
                        explodeProgress = 0f,
                        selectedPartId = part.id,
                        blockedFeedback = null,
                        activeHint = GuideHint(part.id, preferred),
                        statusBannerZh = "匠师提示：选中【${part.displayNameZh}】，沿空间翠绿箭头 ${preferred.labelZh} 抽出。",
                    )
                }
                logState("hint(${part.id},${preferred.code})")
                return
            }
        }
        setStatus("当前无可单轴抽出构件，请还原合拢重试。")
    }

    fun executeNextSolverStep() {
        val cur = _state.value
        val remaining = cur.assembly.parts.filter { it.id !in cur.removedParts }
        if (remaining.size <= 1) {
            setStatus("当前木构已全部解锁通关，点击「重置」可再战。")
            return
        }
        val hinted = cur.activeHint
        if (hinted != null && hinted.partId !in cur.removedParts) {
            attemptPull(hinted.partId, hinted.axis)
            return
        }
        for (part in remaining) {
            val legal = InterferenceEngine.legalPullAxes(cur.assembly, part.id, cur.removedParts.keys)
            if (legal.isNotEmpty()) {
                val preferred = legal.maxByOrNull { it.toVec3f().dot(part.explodeDirection) } ?: legal.first()
                attemptPull(part.id, preferred)
                return
            }
        }
    }

    fun resetAssemblyView() {
        _state.update { cur ->
            cur.copy(
                explodeProgress = 0.0f,
                removedParts = emptyMap(),
                attemptCount = 0,
                blockedCount = 0,
                challengeSolved = false,
                blockedFeedback = null,
                activeHint = null,
                stageYawDeg = 36f,
                stagePitchDeg = 24f,
                selectedPartId = cur.assembly.parts.lastOrNull()?.id,
                statusBannerZh = "已还原合拢至标准视角。",
            )
        }
        logState("resetAssemblyView")
    }

    /**
     * Atomically writes a versioned snapshot folder (all closed-manifold part STL files + matching
     * `.mortise.json` from the exact same assembly state) AND a self-contained `.zip` bundle into
     * app exports AND public `Downloads/MortiseSpace/` (zero permissions required on Android 15).
     */
    fun exportManufacturingBundle(context: Context): ExportReport {
        val cur = _state.value
        val stamp = SimpleDateFormat("yyyyMMdd_HHmmss_SSS", Locale.US).format(Date())
        val stem = MortiseExporter.snapshotStem(cur.assembly, stamp)
        val exportsRoot = File(context.getExternalFilesDir("exports") ?: context.filesDir, "snapshots").apply { mkdirs() }
        val snapDir = File(exportsRoot, stem).apply { mkdirs() }

        val stlMap = MortiseExporter.exportAssemblyMultiPartAsciiStl(cur.assembly)
        for ((name, content) in stlMap) {
            File(snapDir, name).writeText(content, Charsets.UTF_8)
        }
        val json = MortiseExporter.exportBlueprintJson(cur.assembly, cur.evaluation, cur.solvePlan)
        File(snapDir, "${cur.jointType.id}.mortise.json").writeText(json, Charsets.UTF_8)

        val zipBytes = MortiseExporter.exportManufacturingZipBytes(cur.assembly, cur.evaluation, cur.solvePlan)
        val zipFile = File(exportsRoot, "$stem.zip")
        zipFile.writeBytes(zipBytes)

        val publicDownload = publishZipToPublicDownloads(context, "$stem.zip", zipBytes)
        val downloadHint = if (publicDownload != null) "（已存至 Downloads/MortiseSpace）" else ""
        val report = ExportReport(
            formatLabel = "造物包 .ZIP (STL+蓝图)",
            fileCount = stlMap.size + 1,
            totalTriangles = cur.assembly.totalTriangles,
            outputDirPath = snapDir.absolutePath,
            zipFilePath = zipFile.absolutePath,
            publicDownloadLabel = publicDownload,
            messageZh = "已打包 ${stlMap.size} 件 STL + 蓝图 → $stem.zip$downloadHint",
        )
        _state.update { it.copy(lastExport = report, statusBannerZh = report.messageZh) }
        Log.e(
            TAG,
            "EXPORT_ZIP file=${zipFile.absolutePath} bytes=${zipBytes.size} stlCount=${stlMap.size} " +
                "tris=${cur.assembly.totalTriangles} public=${publicDownload ?: "none"}",
        )
        return report
    }

    fun exportMultiPartStl(context: Context): ExportReport = exportManufacturingBundle(context)

    fun exportBlueprintJson(context: Context): ExportReport = exportManufacturingBundle(context)

    fun shareManufacturingBundle(context: Context): ExportReport {
        val report = exportManufacturingBundle(context)
        val zipFile = File(report.zipFilePath)
        runCatching {
            val contentUri = FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                zipFile,
            )
            val sendIntent = Intent(Intent.ACTION_SEND).apply {
                type = "application/zip"
                putExtra(Intent.EXTRA_STREAM, contentUri)
                putExtra(Intent.EXTRA_SUBJECT, "MortiseSpace 造物包：${zipFile.name}")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            val chooser = Intent.createChooser(sendIntent, "分享或保存造物包 (.ZIP)").apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(chooser)
            Log.e(TAG, "SHARE_ZIP uri=$contentUri")
        }.onFailure { ex ->
            Log.e(TAG, "SHARE_ZIP fallback (zip already saved to Downloads): ${ex.message}")
            setStatus("已保存造物包至 Downloads/MortiseSpace/${zipFile.name}")
        }
        return report
    }

    private fun publishZipToPublicDownloads(context: Context, filename: String, bytes: ByteArray): String? {
        return runCatching {
            val values = ContentValues().apply {
                put(MediaStore.Downloads.DISPLAY_NAME, filename)
                put(MediaStore.Downloads.MIME_TYPE, "application/zip")
                put(MediaStore.Downloads.RELATIVE_PATH, "${Environment.DIRECTORY_DOWNLOADS}/MortiseSpace")
                put(MediaStore.Downloads.IS_PENDING, 1)
            }
            val resolver = context.contentResolver
            val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values) ?: return null
            resolver.openOutputStream(uri)?.use { it.write(bytes) }
            values.clear()
            values.put(MediaStore.Downloads.IS_PENDING, 0)
            resolver.update(uri, values, null, null)
            "Downloads/MortiseSpace/$filename"
        }.getOrNull()
    }

    fun setStatus(msg: String) {
        _state.update { it.copy(statusBannerZh = msg) }
    }

    fun logState(event: String) {
        val s = _state.value
        Log.e(
            TAG,
            "STATE event=$event joint=${s.jointType.id} parts=${s.assembly.parts.size} " +
                "tris=${s.assembly.totalTriangles} explode=${String.format(Locale.US, "%.2f", s.explodeProgress)} " +
                "xray=${s.xrayMode} tab=${s.leftTab.name} removed=${s.removedParts.size} " +
                "blocked=${s.blockedFeedback?.partId ?: "none"} tol=${String.format(Locale.US, "%.2f", s.params.toleranceMm)} " +
                "w=${String.format(Locale.US, "%.0f", s.params.beamWidthMm)}",
        )
    }

    /**
     * Registers an internal emulator/verification broadcast receiver ONLY in debuggable builds
     * (`ApplicationInfo.FLAG_DEBUGGABLE`), and requires `android.permission.DUMP` so normal
     * third-party apps cannot send commands even against a Debug APK (only ADB shell / system can).
     * Release APKs register no debug receiver at all.
     */
    @Synchronized
    fun registerDebugReceiver(appContext: Context) {
        if (receiverRegistered) return
        val isDebuggable = (appContext.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE) != 0
        if (!isDebuggable) return
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                if (intent.action != DEBUG_ACTION) return
                val cmd = intent.getStringExtra("cmd") ?: return
                Log.e(TAG, "DEBUG_CMD received cmd=$cmd")
                when (cmd) {
                    "joint" -> {
                        val id = intent.getStringExtra("id") ?: return
                        JointType.entries.firstOrNull { it.id == id }?.let { selectJoint(it) }
                    }
                    "explode" -> {
                        val v = intent.getFloatExtra("value", 0f)
                        setExplodeProgress(v)
                        logState("debug_explode")
                    }
                    "xray" -> {
                        val on = intent.getBooleanExtra("enabled", false)
                        toggleXray(on)
                    }
                    "angle" -> {
                        val yaw = intent.getFloatExtra("yaw", 36f)
                        val pitch = intent.getFloatExtra("pitch", 24f)
                        setStageAngles(yaw, pitch)
                        logState("debug_angle")
                    }
                    "pull" -> {
                        val partId = intent.getStringExtra("part") ?: return
                        val axisCode = intent.getStringExtra("axis") ?: return
                        val axis = PullAxis.entries.firstOrNull { it.code == axisCode || it.name == axisCode } ?: return
                        attemptPull(partId, axis)
                    }
                    "tab" -> {
                        val tabName = intent.getStringExtra("tab") ?: return
                        LeftTab.entries.firstOrNull { it.name.equals(tabName, ignoreCase = true) }?.let { setLeftTab(it) }
                    }
                    "params" -> {
                        val w = intent.getFloatExtra("beamWidthMm", _state.value.params.beamWidthMm)
                        val r = intent.getFloatExtra("tenonLengthRatio", _state.value.params.tenonLengthRatio)
                        val a = intent.getFloatExtra("dovetailAngleDeg", _state.value.params.dovetailAngleDeg)
                        val t = intent.getFloatExtra("toleranceMm", _state.value.params.toleranceMm)
                        updateParams { JointParams(w, r, a, t) }
                    }
                    "export_stl" -> exportMultiPartStl(context)
                    "export_json" -> exportBlueprintJson(context)
                    "export_zip" -> exportManufacturingBundle(context)
                    "hint" -> requestSolverHint()
                    "step_solve" -> executeNextSolverStep()
                    "reset" -> resetAssemblyView()
                    "status" -> logState("debug_status")
                }
            }
        }
        val filter = IntentFilter(DEBUG_ACTION)
        val senderPerm = android.Manifest.permission.DUMP
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            appContext.registerReceiver(receiver, filter, senderPerm, null, Context.RECEIVER_EXPORTED)
        } else {
            @Suppress("DEPRECATION")
            appContext.registerReceiver(receiver, filter, senderPerm, null)
        }
        receiverRegistered = true
        Log.e(TAG, "Debug receiver registered for $DEBUG_ACTION (perm=$senderPerm)")
    }
}
