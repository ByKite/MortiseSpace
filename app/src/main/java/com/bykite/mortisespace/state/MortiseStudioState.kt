package com.bykite.mortisespace.state

import android.content.BroadcastReceiver
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.SharedPreferences
import android.content.pm.ApplicationInfo
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.util.Log
import androidx.core.content.FileProvider
import com.bykite.mortisespace.audio.MortiseWoodAudioEngine
import com.bykite.mortisespace.mortisecore.Aabb3f
import com.bykite.mortisespace.mortisecore.AssemblyConstraintGraph
import com.bykite.mortisespace.mortisecore.AssemblySliceResult
import com.bykite.mortisespace.mortisecore.BlueprintImportResult
import com.bykite.mortisespace.mortisecore.ChallengeActionOutcome
import com.bykite.mortisespace.mortisecore.ChallengeEngine
import com.bykite.mortisespace.mortisecore.ChallengePhase
import com.bykite.mortisespace.mortisecore.ChallengeSessionState
import com.bykite.mortisespace.mortisecore.CommissionId
import com.bykite.mortisespace.mortisecore.ContactPatch
import com.bykite.mortisespace.mortisecore.DesignCommissionEvaluator
import com.bykite.mortisespace.mortisecore.DesignCommissionReport
import com.bykite.mortisespace.mortisecore.InterferenceEngine
import com.bykite.mortisespace.mortisecore.JointParams
import com.bykite.mortisespace.mortisecore.JointSpecs
import com.bykite.mortisespace.mortisecore.JointType
import com.bykite.mortisespace.mortisecore.LockDiagnosis
import com.bykite.mortisespace.mortisecore.MechanicsEvaluation
import com.bykite.mortisespace.mortisecore.MechanicsEvaluator
import com.bykite.mortisespace.mortisecore.MortiseAssembly
import com.bykite.mortisespace.mortisecore.MortiseBlueprintImporter
import com.bykite.mortisespace.mortisecore.MortiseBlueprintPresets
import com.bykite.mortisespace.mortisecore.MortiseExporter
import com.bykite.mortisespace.mortisecore.MortiseJointFactory
import com.bykite.mortisespace.mortisecore.MortiseSoundCue
import com.bykite.mortisespace.mortisecore.PullAxis
import com.bykite.mortisespace.mortisecore.SectionAnalyzer
import com.bykite.mortisespace.mortisecore.SliceAxis
import com.bykite.mortisespace.mortisecore.SolveStep
import com.bykite.mortisespace.mortisecore.SpatialDragAxisMapper
import com.bykite.mortisespace.mortisecore.Vec3f
import com.bykite.mortisespace.mortisecore.CornerTrial
import com.bykite.mortisespace.mortisecore.SweepResult
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

data class BlockedFeedback(
    val partId: String,
    val partNameZh: String,
    val axis: PullAxis,
    val blockedByNameZh: String,
    val freeTravelMm: Float,
    val oppositeFreeTravelMm: Float = 0f,
    val contactRegionMm: Aabb3f?,
    val contactCenterMm: Vec3f? = null,
    val contactNormal: Vec3f? = null,
    val contactExtentMm: Vec3f? = null,
    val contactPatch: ContactPatch? = null,
    val blockerPartId: String? = null,
    val directBlockerIds: List<String> = emptyList(),
    val lockDiagnosis: LockDiagnosis? = null,
    val futureBlockedPartIds: List<String> = emptyList(),
    val futureBlockedSummaryZh: String = "",
    val isOrderTrap: Boolean = false,
    val timestampMs: Long = System.currentTimeMillis(),
)

data class GuideHint(
    val partId: String,
    val axis: PullAxis,
    val isReassembly: Boolean = false,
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
    val succeeded: Boolean = true,
)

enum class LeftTab(val labelZh: String) {
    CATALOG("识榫"),
    CHALLENGE("解榫"),
    CRAFT("造榫"),
}

enum class StageInteractionMode(val labelZh: String) {
    ORBIT("旋转观察"),
    DIRECT_PULL("直手抽榫"),
}

/**
 * Isolated high-frequency 60 Hz camera/transform stream so center-stage orbit, auto-turntable,
 * and spatial pinch-scale never trigger Compose recomposition in the left/right planar windows.
 */
data class StageCameraState(
    val yawDeg: Float = 36f,
    val pitchDeg: Float = 24f,
    val userScale: Float = 1.0f,
    val autoRotate: Boolean = false,
)

data class BenchTrial(
    val pose: CornerTrial,
    val hit: SweepResult,
    val prediction: Boolean? = null,
    val inspected: Boolean = false,
    val jam: SweepResult? = null,
    val autoInspect: Boolean = false,
) {
    val stopped get() = jam != null
    val returning get() = jam != null && jam.axis != PullAxis.POS_X
    val cleared get() = hit.canPullOut
    val solved get() = pose.x >= 12f
    val atStop get() = pose.z >= pose.limit - .001f
}

data class MortiseStudioUiState(
    val trial: BenchTrial? = null,
    val jointType: JointType = JointType.ZONGJIAO_CORNER,
    val params: JointParams = JointParams(),
    val assembly: MortiseAssembly,
    val constraintGraph: AssemblyConstraintGraph,
    val evaluation: MechanicsEvaluation,
    val solvePlan: List<SolveStep>,
    val commissionReports: List<DesignCommissionReport>,
    val activeCommissionId: CommissionId = CommissionId.STRAIGHT_LOAD_LIMIT,
    val meshRevision: Long = 1L,
    val explodeProgress: Float = 0.0f,
    val xrayMode: Boolean = false,
    val darkLockXrayEnabled: Boolean = true,
    val sliceEnabled: Boolean = false,
    val sliceAxis: SliceAxis = SliceAxis.Z,
    val sliceNormalizedPos: Float = 0.50f,
    val sliceResult: AssemblySliceResult? = null,
    val autoRotate: Boolean = false,
    val showRuler: Boolean = true,
    val soundMuted: Boolean = false,
    val blindExamMode: Boolean = false,
    val interactionMode: StageInteractionMode = StageInteractionMode.DIRECT_PULL,
    val stageYawDeg: Float = 36f,
    val stagePitchDeg: Float = 24f,
    val userScale: Float = 1.0f,
    val leftTab: LeftTab = LeftTab.CATALOG,
    val selectedPartId: String? = null,
    val challengeSession: ChallengeSessionState = ChallengeEngine.initialState(),
    val removedParts: Map<String, PullAxis> = emptyMap(),
    val attemptCount: Int = 0,
    val blockedCount: Int = 0,
    val challengeSolved: Boolean = false,
    val blockedFeedback: BlockedFeedback? = null,
    val activeHint: GuideHint? = null,
    val liveDragPartId: String? = null,
    val liveDragAxis: PullAxis? = null,
    val liveDragOffsetMm: Float = 0f,
    val liveDragMaxTravelMm: Float = 0f,
    val liveDragIsBlockedRail: Boolean = false,
    val tourActive: Boolean = false,
    val tourStepIndex: Int = 0,
    val tourCaptionZh: String? = null,
    val statusBannerZh: String = "直手轻拉任意木件体验真实防干涉；卡住时自动透视内部暗榫接触面。",
    val exportInProgress: Boolean = false,
    val lastExport: ExportReport? = null,
    val lastImportMessageZh: String? = null,
    val lastImportSuccess: Boolean = true,
    val masteredStarsByJoint: Map<String, Int> = emptyMap(),
    val completedCommissions: Set<String> = emptySet(),
)

/**
 * Process-wide reactive store synchronizing the 3 PICO Shared Space windows:
 * Center Volumetric Bench (`mortise_bench`), Left Catalog/Challenge/Craft (`catalog_challenge`),
 * and Right Parametric Workshop (`param_workshop`).
 */
object MortiseStudioStore {

    private const val TAG = "MortiseSpace"
    private const val PREFS_NAME = "mortisespace_v2_prefs"
    const val DEBUG_ACTION = "com.bykite.mortisespace.preview.DEBUG_CMD"

    private val ioExecutor = Executors.newSingleThreadExecutor { job ->
        Thread(job, "MortiseStudioIO").apply { isDaemon = true }
    }
    private val exportBusy = AtomicBoolean(false)

    private val _cameraState = MutableStateFlow(StageCameraState())
    val cameraState: StateFlow<StageCameraState> = _cameraState.asStateFlow()

    private val _state: MutableStateFlow<MortiseStudioUiState> = MutableStateFlow(buildInitialState())
    val state: StateFlow<MortiseStudioUiState> = _state.asStateFlow()

    @Volatile
    private var receiverRegistered = false

    @Volatile
    private var appPrefs: SharedPreferences? = null

    private fun buildInitialState(defaultParams: JointParams = JointParams()): MortiseStudioUiState {
        val defaultType = JointType.ZONGJIAO_CORNER
        val assembly = MortiseJointFactory.generate(defaultType, defaultParams)
        val graph = AssemblyConstraintGraph.build(assembly)
        val eval = MechanicsEvaluator.evaluate(assembly)
        val plan = InterferenceEngine.solveDisassembly(assembly).orEmpty()
        val commissions = DesignCommissionEvaluator.evaluateAll(assembly)
        return MortiseStudioUiState(
            jointType = defaultType,
            params = defaultParams,
            assembly = assembly,
            constraintGraph = graph,
            evaluation = eval,
            solvePlan = plan,
            commissionReports = commissions,
            meshRevision = 1L,
            selectedPartId = assembly.parts.lastOrNull()?.id,
        )
    }

    /**
     * Loads persisted progress (mastered joint stars & completed commissions) once at app startup.
     */
    @Synchronized
    fun restorePersistence(appContext: Context) {
        if (appPrefs != null) return
        val prefs = runCatching {
            appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        }.getOrNull() ?: return
        appPrefs = prefs

        val savedStars = HashMap<String, Int>()
        for (type in JointType.entries) {
            val st = prefs.getInt("stars_${type.id}", 0)
            if (st > 0) savedStars[type.id] = st
        }
        val savedCommissions = prefs.getStringSet("completed_commissions", emptySet()).orEmpty().toSet()
        val savedMuted = prefs.getBoolean("sound_muted", false)
        MortiseWoodAudioEngine.muted = savedMuted

        _state.update { cur ->
            cur.copy(
                masteredStarsByJoint = savedStars,
                completedCommissions = savedCommissions,
                soundMuted = savedMuted,
            )
        }
    }

    private fun persistProgress(stars: Map<String, Int>, commissions: Set<String>, muted: Boolean) {
        val prefs = appPrefs ?: return
        runCatching {
            val edit = prefs.edit()
            for ((k, v) in stars) edit.putInt("stars_$k", v)
            edit.putStringSet("completed_commissions", commissions)
            edit.putBoolean("sound_muted", muted)
            edit.apply()
        }
    }

    private fun recomputeSlice(
        assembly: MortiseAssembly,
        enabled: Boolean,
        axis: SliceAxis,
        normPos: Float,
    ): AssemblySliceResult? {
        if (!enabled) return null
        return SectionAnalyzer.sliceAssembly(assembly, axis, normPos)
    }

    private var workshop: MortiseStudioUiState? = null

    fun startTrial(width: Float = 36f, limit: Float = 12f) {
        if (state.value.exportInProgress || width !in listOf(36f, 42f, 48f) || limit !in listOf(12f, 18f)) return
        if (state.value.tourActive) stopQuickTour()
        val cur = state.value
        if (cur.trial == null) {
            val camera = cameraState.value
            workshop = cur.copy(liveDragPartId = null, liveDragAxis = null, liveDragOffsetMm = 0f,
                blockedFeedback = null, stageYawDeg = camera.yawDeg, stagePitchDeg = camera.pitchDeg,
                userScale = camera.userScale)
        }
        val p = JointParams(beamWidthMm = width)
        val base = if (cur.jointType == JointType.ZONGJIAO_CORNER && cur.params == p) cur else buildInitialState(p)
        val reuseMesh = base === cur && cur.trial != null && !cur.sliceEnabled
        val pose = CornerTrial(limit = limit)
        _cameraState.value = StageCameraState(-43f, 24f, .925f)
        _state.value = MortiseStudioUiState(
            trial = BenchTrial(pose, pose.obstruction(base.assembly)), params = p, assembly = base.assembly,
            constraintGraph = base.constraintGraph, evaluation = base.evaluation,
            solvePlan = base.solvePlan, commissionReports = base.commissionReports,
            stageYawDeg = -43f, userScale = .925f, showRuler = false,
            meshRevision = if (reuseMesh) cur.meshRevision else cur.meshRevision + 1,
            soundMuted = cur.soundMuted, masteredStarsByJoint = cur.masteredStarsByJoint,
            completedCommissions = cur.completedCommissions,
        )
    }

    fun leaveTrial() {
        val old = workshop ?: return
        workshop = null
        _cameraState.value = StageCameraState(old.stageYawDeg, old.stagePitchDeg, old.userScale, old.autoRotate)
        _state.value = old.copy(meshRevision = state.value.meshRevision + 1, soundMuted = state.value.soundMuted)
    }

    fun predict(clear: Boolean) {
        _state.update { cur ->
            val trial = cur.trial ?: return@update cur
            if (trial.prediction != null || trial.inspected) cur else cur.copy(trial = trial.copy(prediction = clear))
        }
    }

    fun moveTrial(id: String, target: Float): Boolean {
        val cur = state.value
        val old = cur.trial ?: return false
        if (id != "rail_x" && id != "rail_z" || !target.isFinite()) return false
        val pose = old.pose.move(cur.assembly, id, target)
        val hit = if (pose == old.pose) old.hit else pose.obstruction(cur.assembly)
        val x = id == "rail_x"
        val value = if (x) pose.x else pose.z
        val delta = target.coerceIn(0f, if (x) 45f else pose.limit) - value
        val jam = when {
            delta < -.001f -> pose.obstruction(cur.assembly, if (x) PullAxis.NEG_X else PullAxis.NEG_Z)
            delta > .001f && x -> hit
            else -> null
        }
        val auto = !hit.canPullOut && (old.autoInspect || jam == hit && !old.stopped && !cur.xrayMode)
        val next = old.copy(pose = pose, hit = hit, jam = jam, autoInspect = auto,
            inspected = old.inspected || jam != null || target > .1f)
        if (next == old && id == cur.selectedPartId) return next.stopped
        _state.value = cur.copy(trial = next, selectedPartId = id,
            xrayMode = auto || cur.xrayMode && !old.autoInspect)
        when {
            next.stopped && old.jam?.axis != jam?.axis -> MortiseWoodAudioEngine.play(MortiseSoundCue.BLOCKED_THUD)
            next.cleared && !old.cleared || next.solved && !old.solved ->
                MortiseWoodAudioEngine.play(MortiseSoundCue.SNAP_LOCK)
            next.atStop && !old.atStop || value == 0f && pose != old.pose ->
                MortiseWoodAudioEngine.play(MortiseSoundCue.PICK_WOOD)
            pose != old.pose -> {
                val distance = kotlin.math.abs(value - if (x) old.pose.x else old.pose.z)
                MortiseWoodAudioEngine.play(MortiseSoundCue.SLIDE_GRAIN, distance)
            }
        }
        return next.stopped
    }

    fun selectJoint(type: JointType) {
        leaveTrial()
        _state.update { cur ->
            val assembly = MortiseJointFactory.generate(type, cur.params)
            val graph = AssemblyConstraintGraph.build(assembly)
            val eval = MechanicsEvaluator.evaluate(assembly)
            val plan = InterferenceEngine.solveDisassembly(assembly).orEmpty()
            val commissions = DesignCommissionEvaluator.evaluateAll(assembly)
            val sliceRes = recomputeSlice(assembly, cur.sliceEnabled, cur.sliceAxis, cur.sliceNormalizedPos)
            val freshSession = ChallengeEngine.initialState()
            val updatedCompleted = cur.completedCommissions + commissions.filter { it.passed }.map { it.id.id }
            persistProgress(cur.masteredStarsByJoint, updatedCompleted, cur.soundMuted)
            cur.copy(
                jointType = type,
                assembly = assembly,
                constraintGraph = graph,
                evaluation = eval,
                solvePlan = plan,
                commissionReports = commissions,
                completedCommissions = updatedCompleted,
                meshRevision = cur.meshRevision + 1L,
                explodeProgress = 0.0f,
                sliceResult = sliceRes,
                selectedPartId = assembly.parts.lastOrNull()?.id,
                challengeSession = freshSession,
                removedParts = emptyMap(),
                attemptCount = 0,
                blockedCount = 0,
                challengeSolved = false,
                blockedFeedback = null,
                activeHint = null,
                liveDragPartId = null,
                liveDragAxis = null,
                liveDragOffsetMm = 0f,
                liveDragMaxTravelMm = 0f,
                liveDragIsBlockedRail = false,
                tourActive = false,
                tourStepIndex = 0,
                tourCaptionZh = null,
                statusBannerZh = "已切换至【${type.displayNameZh}】(${assembly.parts.size} 件封闭流形 · ${assembly.totalTriangles} 面)。",
            )
        }
        MortiseWoodAudioEngine.play(MortiseSoundCue.PICK_WOOD)
        logState("selectJoint(${type.id})")
    }

    fun updateParams(transform: (JointParams) -> JointParams) {
        _state.update { cur ->
            val nextParams = transform(cur.params).validated()
            if (nextParams == cur.params) return@update cur
            val assembly = MortiseJointFactory.generate(cur.jointType, nextParams)
            val graph = AssemblyConstraintGraph.build(assembly)
            val eval = MechanicsEvaluator.evaluate(assembly)
            val plan = InterferenceEngine.solveDisassembly(assembly).orEmpty()
            val commissions = DesignCommissionEvaluator.evaluateAll(assembly)
            val sliceRes = recomputeSlice(assembly, cur.sliceEnabled, cur.sliceAxis, cur.sliceNormalizedPos)
            val hadProgress = cur.removedParts.isNotEmpty() || cur.challengeSession.phase != ChallengePhase.DISASSEMBLY
            val freshSession = if (hadProgress) ChallengeEngine.initialState() else cur.challengeSession
            val updatedCompleted = cur.completedCommissions + commissions.filter { it.passed }.map { it.id.id }
            persistProgress(cur.masteredStarsByJoint, updatedCompleted, cur.soundMuted)

            val b = assembly.boundsMm
            val angleNote = if (
                cur.jointType == JointType.DOVETAIL &&
                kotlin.math.abs(assembly.effectiveDovetailAngleDeg - nextParams.dovetailAngleDeg) > 0.15f
            ) {
                " · 实成角 ${String.format(Locale.US, "%.1f", assembly.effectiveDovetailAngleDeg)}°"
            } else {
                ""
            }
            val resetNote = if (hadProgress) " · 拆装已重置" else ""
            cur.copy(
                params = nextParams,
                assembly = assembly,
                constraintGraph = graph,
                evaluation = eval,
                solvePlan = plan,
                commissionReports = commissions,
                completedCommissions = updatedCompleted,
                sliceResult = sliceRes,
                meshRevision = cur.meshRevision + 1L,
                challengeSession = freshSession,
                removedParts = if (hadProgress) emptyMap() else cur.removedParts,
                attemptCount = if (hadProgress) 0 else cur.attemptCount,
                blockedCount = if (hadProgress) 0 else cur.blockedCount,
                challengeSolved = if (hadProgress) false else cur.challengeSolved,
                selectedPartId = cur.selectedPartId?.takeIf { assembly.partById(it) != null }
                    ?: assembly.parts.lastOrNull()?.id,
                blockedFeedback = null,
                activeHint = null,
                liveDragPartId = null,
                liveDragAxis = null,
                liveDragOffsetMm = 0f,
                liveDragMaxTravelMm = 0f,
                liveDragIsBlockedRail = false,
                statusBannerZh = "实时重构：宽 ${nextParams.beamWidthMm.toInt()}mm · 公差 ${String.format(Locale.US, "%.2f", nextParams.toleranceMm)}mm · 外廓 ${b.sizeX.toInt()}×${b.sizeY.toInt()}×${b.sizeZ.toInt()}mm$angleNote$resetNote",
            )
        }
    }

    fun resetParams() {
        updateParams { JointParams() }
        logState("resetParams")
    }

    fun setExplodeProgress(progress: Float) {
        val clamped = progress.coerceIn(0f, 1f)
        _state.update { cur ->
            cur.copy(
                explodeProgress = clamped,
                blockedFeedback = if (clamped > 0.05f) null else cur.blockedFeedback,
                liveDragPartId = null,
                liveDragAxis = null,
                liveDragOffsetMm = 0f,
                liveDragMaxTravelMm = 0f,
                liveDragIsBlockedRail = false,
            )
        }
    }

    fun toggleXray(enabled: Boolean? = null) {
        _state.update { cur ->
            val next = enabled ?: !cur.xrayMode
            cur.copy(
                xrayMode = next,
                trial = cur.trial?.copy(autoInspect = false),
                statusBannerZh = if (next) {
                    "已开启透视轮廓：只绘真实结构折痕，清晰呈现内部暗榫咬合。"
                } else {
                    "已切回 PBR 2.0 实木肌理模式。"
                },
            )
        }
        logState("toggleXray")
    }

    fun toggleSlice(enabled: Boolean? = null) {
        _state.update { cur ->
            val next = enabled ?: !cur.sliceEnabled
            val sliceRes = recomputeSlice(cur.assembly, next, cur.sliceAxis, cur.sliceNormalizedPos)
            cur.copy(
                sliceEnabled = next,
                sliceResult = sliceRes,
                meshRevision = cur.meshRevision + 1L,
                statusBannerZh = if (next && sliceRes != null) {
                    "实时 ${cur.sliceAxis.labelZh}已开：当前截面积 ${String.format(Locale.US, "%.0f", sliceRes.totalSectionAreaMm2)} mm²（可见真实木心端面年轮）。"
                } else {
                    "已关闭实体剖切，恢复完整木构模型。"
                },
            )
        }
        logState("toggleSlice")
    }

    fun setSliceAxis(axis: SliceAxis) {
        _state.update { cur ->
            val sliceRes = recomputeSlice(cur.assembly, true, axis, cur.sliceNormalizedPos)
            cur.copy(
                sliceEnabled = true,
                sliceAxis = axis,
                sliceResult = sliceRes,
                meshRevision = cur.meshRevision + 1L,
                statusBannerZh = "${axis.labelZh} · 截面积 ${String.format(Locale.US, "%.0f", sliceRes?.totalSectionAreaMm2 ?: 0f)} mm²",
            )
        }
        logState("setSliceAxis(${axis.code})")
    }

    fun setSlicePosition(normalizedPos: Float) {
        val clamped = normalizedPos.coerceIn(0.08f, 0.92f)
        _state.update { cur ->
            val sliceRes = recomputeSlice(cur.assembly, true, cur.sliceAxis, clamped)
            cur.copy(
                sliceEnabled = true,
                sliceNormalizedPos = clamped,
                sliceResult = sliceRes,
                meshRevision = cur.meshRevision + 1L,
            )
        }
    }

    fun jumpToCriticalNeckSlice() {
        _state.update { cur ->
            val (bestNorm, minArea) = SectionAnalyzer.findCriticalNeckSlice(cur.assembly, cur.sliceAxis)
            val sliceRes = SectionAnalyzer.sliceAssembly(cur.assembly, cur.sliceAxis, bestNorm)
            cur.copy(
                sliceEnabled = true,
                sliceNormalizedPos = bestNorm,
                sliceResult = sliceRes,
                meshRevision = cur.meshRevision + 1L,
                statusBannerZh = "已定位 ${cur.sliceAxis.labelZh}采样最小总截面（${(bestNorm * 100).toInt()}% 处 · 截面面积 ${String.format(Locale.US, "%.0f", minArea)} mm²）。",
            )
        }
        MortiseWoodAudioEngine.play(MortiseSoundCue.PICK_WOOD)
        logState("jumpToCriticalNeckSlice")
    }

    fun toggleRuler(enabled: Boolean? = null) {
        _state.update { cur ->
            val next = enabled ?: !cur.showRuler
            val b = cur.assembly.boundsMm
            cur.copy(
                showRuler = next,
                statusBannerZh = if (next) {
                    "3D 毫米标尺已开：外廓 ${b.sizeX.toInt()}×${b.sizeY.toInt()}×${b.sizeZ.toInt()} mm（随参数实时伸缩）。"
                } else {
                    "已隐藏 3D 毫米标尺。"
                },
            )
        }
        logState("toggleRuler")
    }

    fun toggleSoundMuted(muted: Boolean? = null) {
        _state.update { cur ->
            val next = muted ?: !cur.soundMuted
            MortiseWoodAudioEngine.muted = next
            persistProgress(cur.masteredStarsByJoint, cur.completedCommissions, next)
            cur.copy(
                soundMuted = next,
                statusBannerZh = if (next) "空间木作拟音已静音。" else "空间木作拟音已开启。",
            )
        }
    }

    fun toggleBlindExamMode(enabled: Boolean? = null) {
        _state.update { cur ->
            val next = enabled ?: !cur.blindExamMode
            val freshSession = ChallengeEngine.initialState()
            cur.copy(
                blindExamMode = next,
                selectedPartId = null,
                tourActive = false,
                leftTab = LeftTab.CHALLENGE,
                interactionMode = StageInteractionMode.DIRECT_PULL,
                explodeProgress = 0f,
                challengeSession = freshSession,
                removedParts = emptyMap(),
                attemptCount = 0,
                blockedCount = 0,
                challengeSolved = false,
                blockedFeedback = null,
                activeHint = null,
                statusBannerZh = if (next) {
                    "素木盲考已开：隐藏黄铜钥匙色提示与自动示范，全靠三维几何洞察独立解榫冲三星！"
                } else {
                    "已切回常规识榫模式（恢复黄铜钥匙视觉编码与 3D 引导）。"
                },
            )
        }
        logState("toggleBlindExamMode")
    }

    fun selectCommission(commissionId: CommissionId) {
        val targetJoint = commissionId.targetJoint
        if (_state.value.jointType != targetJoint) {
            selectJoint(targetJoint)
        }
        _state.update { cur ->
            val report = cur.commissionReports.firstOrNull { it.id == commissionId }
            cur.copy(
                leftTab = LeftTab.CRAFT,
                activeCommissionId = commissionId,
                statusBannerZh = "已载入【${commissionId.titleZh}】：${report?.briefZh ?: "在右窗调节参数直至所有工单指标通过。"}",
            )
        }
        logState("selectCommission(${commissionId.id})")
    }

    fun toggleInteractionMode() {
        _state.update { cur ->
            val next = if (cur.interactionMode == StageInteractionMode.ORBIT) {
                StageInteractionMode.DIRECT_PULL
            } else {
                StageInteractionMode.ORBIT
            }
            cur.copy(
                interactionMode = next,
                autoRotate = if (next == StageInteractionMode.DIRECT_PULL) false else cur.autoRotate,
                explodeProgress = if (next == StageInteractionMode.DIRECT_PULL) 0f else cur.explodeProgress,
                liveDragPartId = null,
                liveDragAxis = null,
                liveDragOffsetMm = 0f,
                liveDragMaxTravelMm = 0f,
                liveDragIsBlockedRail = false,
                statusBannerZh = if (next == StageInteractionMode.DIRECT_PULL) {
                    "直手抽榫已开：直接点拖木件沿轴平滑滑出，拖空白区仍可自由旋转观察。"
                } else {
                    "旋转观察模式：拖动旋转木构、双指缩放细看榫卯微纹。"
                },
            )
        }
        if (_state.value.interactionMode == StageInteractionMode.DIRECT_PULL) {
            _cameraState.update { it.copy(autoRotate = false) }
        }
        logState("toggleInteractionMode")
    }

    fun setInteractionMode(mode: StageInteractionMode) {
        if (_state.value.interactionMode != mode) toggleInteractionMode()
    }

    fun toggleAutoRotate(enabled: Boolean? = null) {
        val next = enabled ?: !_cameraState.value.autoRotate
        _cameraState.update { it.copy(autoRotate = next) }
        _state.update { cur -> cur.copy(autoRotate = next) }
    }

    /**
     * 60 Hz high-frequency orbit update: updates ONLY [cameraState] so side Compose windows
     * never recompose while orbiting or auto-rotating.
     */
    fun nudgeStageAngles(deltaYaw: Float, deltaPitch: Float) {
        _cameraState.update { cam ->
            cam.copy(
                yawDeg = (cam.yawDeg + deltaYaw) % 360f,
                pitchDeg = (cam.pitchDeg + deltaPitch).coerceIn(-68f, 68f),
            )
        }
    }

    fun adjustUserScale(scaleFactor: Float) {
        if (!scaleFactor.isFinite() || scaleFactor <= 0f) return
        _cameraState.update { cam ->
            cam.copy(userScale = (cam.userScale * scaleFactor).coerceIn(0.65f, 1.85f))
        }
    }

    fun setUserScale(scale: Float) {
        val clamped = scale.coerceIn(0.65f, 1.85f)
        _cameraState.update { it.copy(userScale = clamped) }
        _state.update { it.copy(userScale = clamped) }
    }

    fun setStageAngles(yawDeg: Float, pitchDeg: Float) {
        val y = yawDeg % 360f
        val p = pitchDeg.coerceIn(-68f, 68f)
        _cameraState.update { it.copy(yawDeg = y, pitchDeg = p) }
        _state.update { it.copy(stageYawDeg = y, stagePitchDeg = p) }
    }

    fun setLeftTab(tab: LeftTab) {
        if (tab != LeftTab.CHALLENGE && state.value.blindExamMode) toggleBlindExamMode(false)
        _state.update { cur ->
            val selected = pickSelectablePartId(cur)
            cur.copy(
                leftTab = tab,
                explodeProgress = if (tab == LeftTab.CHALLENGE) 0f else cur.explodeProgress,
                selectedPartId = selected,
            )
        }
        logState("setLeftTab(${tab.name})")
    }

    fun clearBlockedFeedback() {
        _state.update { cur -> cur.copy(blockedFeedback = null) }
    }

    fun selectPart(partId: String) {
        _state.update { cur ->
            val part = cur.assembly.partById(partId) ?: return@update cur
            val phase = cur.challengeSession.phase
            if (phase == ChallengePhase.DISASSEMBLY && partId in cur.removedParts) return@update cur
            if (phase == ChallengePhase.REASSEMBLY && partId !in cur.removedParts) return@update cur
            val b = part.mesh.boundsMm
            val diag = if (phase == ChallengePhase.DISASSEMBLY) {
                cur.constraintGraph.explainLock(partId, cur.removedParts.keys)
            } else {
                null
            }
            val lockNote = when {
                diag == null -> part.roleZh
                diag.isUnlocked -> "当前可沿 ${diag.freeAxes.joinToString("/") { it.code }} 抽出"
                else -> "当前六向锁死 · 试抽可透视内部暗榫卡点"
            }
            cur.copy(
                selectedPartId = partId,
                blockedFeedback = null,
                activeHint = null,
                liveDragPartId = null,
                liveDragAxis = null,
                liveDragOffsetMm = 0f,
                liveDragMaxTravelMm = 0f,
                liveDragIsBlockedRail = false,
                statusBannerZh = "已选【${part.displayNameZh}】(${b.sizeX.toInt()}×${b.sizeY.toInt()}×${b.sizeZ.toInt()}mm)·$lockNote",
            )
        }
        MortiseWoodAudioEngine.play(MortiseSoundCue.PICK_WOOD)
        logState("selectPart($partId)")
    }

    fun setLiveDragPreview(
        partId: String?,
        axis: PullAxis?,
        offsetMm: Float,
        maxTravelMm: Float = 0f,
        isBlockedRail: Boolean = false,
    ) {
        _state.update { cur ->
            cur.copy(
                liveDragPartId = partId,
                liveDragAxis = axis,
                liveDragOffsetMm = offsetMm,
                liveDragMaxTravelMm = maxTravelMm,
                liveDragIsBlockedRail = isBlockedRail,
            )
        }
    }

    /**
     * Maps a 2D/3D view-space spatial drag gesture to the closest of the 6 principal joint axes
     * and commits a real SAT-verified pull or reassembly push.
     */
    fun commitDirectDragPull(dragX: Float, dragY: Float, dragZ: Float = 0f): PullAxis? {
        val cur = _state.value
        val cam = _cameraState.value
        val projection = SpatialDragAxisMapper.projectViewDragToPullAxis(
            dragX = dragX,
            dragY = dragY,
            stageYawDeg = cam.yawDeg,
            stagePitchDeg = cam.pitchDeg,
            dragZ = dragZ,
            minDragMagnitude = 0.015f,
            minAlignment = 0.65f,
        ) ?: return null

        val targetId = pickSelectablePartId(cur) ?: return null
        setLiveDragPreview(null, null, 0f)
        if (cur.challengeSession.phase == ChallengePhase.REASSEMBLY) {
            attemptReassemble(targetId, projection.axis)
        } else {
            attemptPull(targetId, projection.axis)
        }
        Log.e(
            TAG,
            "DIRECT_DRAG part=$targetId axis=${projection.axis.code} align=${String.format(Locale.US, "%.2f", projection.alignment)} " +
                "mag=${String.format(Locale.US, "%.3f", projection.dragMagnitude)}",
        )
        return projection.axis
    }

    fun attemptPullSelected(axis: PullAxis) {
        val cur = _state.value
        val partId = pickSelectablePartId(cur) ?: return
        if (cur.challengeSession.phase == ChallengePhase.REASSEMBLY) {
            attemptReassemble(partId, axis)
        } else {
            attemptPull(partId, axis)
        }
    }

    fun attemptPull(partId: String, axis: PullAxis) {
        var cueToPlay: MortiseSoundCue? = null
        _state.update { cur ->
            if (cur.challengeSession.phase == ChallengePhase.REASSEMBLY) {
                val (next, cue) = applyReassembleInternal(cur, partId, axis)
                cueToPlay = cue
                return@update next
            }
            if (cur.challengeSession.phase == ChallengePhase.DISASSEMBLY_COMPLETE ||
                cur.challengeSession.phase == ChallengePhase.MASTER_COMPLETE ||
                cur.assembly.parts.size - cur.removedParts.size <= 1
            ) {
                return@update cur.copy(
                    statusBannerZh = "拆解已通关！点击「开启逆向重装」挑战双阶大师三星，或点击「还原」再战。",
                )
            }
            val part = cur.assembly.partById(partId) ?: return@update cur
            if (partId in cur.removedParts) {
                return@update cur.copy(statusBannerZh = "【${part.displayNameZh}】已抽出，请选择其余在位构件。")
            }

            val (nextSession, outcome) = ChallengeEngine.attemptDisassemble(
                assembly = cur.assembly,
                current = cur.challengeSession,
                partId = partId,
                axis = axis,
            )
            when (outcome) {
                is ChallengeActionOutcome.Extracted -> {
                    cueToPlay = if (part.isKeyPart && !cur.blindExamMode) MortiseSoundCue.BRASS_CHIME else MortiseSoundCue.SNAP_LOCK
                    val remaining = cur.assembly.parts.filter { it.id !in nextSession.removedParts }
                    val solved = nextSession.phase == ChallengePhase.DISASSEMBLY_COMPLETE
                    val nextSelected = if (solved) null else remaining.firstOrNull()?.id
                    val rating = nextSession.disassemblyRating
                    val updatedStars = if (solved && rating != null && rating.stars > 0) {
                        val prev = cur.masteredStarsByJoint[cur.jointType.id] ?: 0
                        if (rating.stars > prev) {
                            cur.masteredStarsByJoint + (cur.jointType.id to rating.stars)
                        } else cur.masteredStarsByJoint
                    } else cur.masteredStarsByJoint
                    if (updatedStars !== cur.masteredStarsByJoint) {
                        persistProgress(updatedStars, cur.completedCommissions, cur.soundMuted)
                    }
                    val banner = if (solved && rating != null) {
                        if (rating.guidedDemoUsed) {
                            "示范演练完毕【${rating.gradeZh}】· 重置后可独立拆装冲三星！"
                        } else {
                            "拆解通关 ${"★".repeat(rating.stars)}【${rating.gradeZh}】！可一键开启「逆向重装」。"
                        }
                    } else {
                        "顺滑抽出【${part.displayNameZh}】（${axis.labelZh}），剩余 ${remaining.size} 件。"
                    }
                    cur.copy(
                        leftTab = LeftTab.CHALLENGE,
                        explodeProgress = 0f,
                        challengeSession = nextSession,
                        removedParts = nextSession.removedParts,
                        attemptCount = nextSession.disassemblyAttempts + nextSession.reassemblyAttempts,
                        blockedCount = nextSession.disassemblyBlocked + nextSession.reassemblyBlocked,
                        challengeSolved = solved,
                        selectedPartId = if (cur.blindExamMode) null else nextSelected,
                        blockedFeedback = null,
                        activeHint = null,
                        liveDragPartId = null,
                        liveDragAxis = null,
                        liveDragOffsetMm = 0f,
                        liveDragMaxTravelMm = 0f,
                        liveDragIsBlockedRail = false,
                        masteredStarsByJoint = updatedStars,
                        statusBannerZh = banner,
                    )
                }
                is ChallengeActionOutcome.Blocked -> {
                    cueToPlay = MortiseSoundCue.BLOCKED_THUD
                    val blockerName = outcome.blockerNameZh.ifBlank { "相邻构件" }
                    val diagnosis = outcome.lockDiagnosis
                        ?: cur.constraintGraph.explainLock(partId, cur.removedParts.keys, axis)
                    val directBlockers = buildList {
                        outcome.sweep.blockedByPartId?.let { add(it) }
                        for (id in diagnosis.directBlockerIds) if (id !in this) add(id)
                    }
                    val playStr = String.format(Locale.US, "%.2f", outcome.sweep.freeTravelMm)
                    val diagHint = if (!cur.blindExamMode && diagnosis.summaryZh.isNotBlank()) {
                        diagnosis.summaryZh
                    } else {
                        "干涉受阻：【${part.displayNameZh}】沿 ${axis.code} 被【$blockerName】锁死（微动 ${playStr}mm）"
                    }
                    cur.copy(
                        leftTab = LeftTab.CHALLENGE,
                        explodeProgress = 0f,
                        selectedPartId = partId,
                        challengeSession = nextSession,
                        attemptCount = nextSession.disassemblyAttempts + nextSession.reassemblyAttempts,
                        blockedCount = nextSession.disassemblyBlocked + nextSession.reassemblyBlocked,
                        blockedFeedback = BlockedFeedback(
                            partId = partId,
                            partNameZh = part.displayNameZh,
                            axis = axis,
                            blockedByNameZh = blockerName,
                            freeTravelMm = outcome.sweep.freeTravelMm,
                            oppositeFreeTravelMm = outcome.oppositeFreeTravelMm,
                            contactRegionMm = outcome.sweep.contactRegionMm,
                            contactCenterMm = outcome.sweep.contactCenterMm,
                            contactNormal = outcome.sweep.contactNormal,
                            contactExtentMm = outcome.sweep.contactExtentMm,
                            contactPatch = outcome.sweep.contactPatch,
                            blockerPartId = outcome.sweep.blockedByPartId,
                            directBlockerIds = directBlockers,
                            lockDiagnosis = diagnosis,
                            isOrderTrap = outcome.isOrderTrap,
                        ),
                        activeHint = null,
                        liveDragPartId = null,
                        liveDragAxis = null,
                        liveDragOffsetMm = 0f,
                        liveDragMaxTravelMm = 0f,
                        liveDragIsBlockedRail = false,
                        statusBannerZh = diagHint,
                    )
                }
                else -> cur
            }
        }
        cueToPlay?.let { MortiseWoodAudioEngine.play(it) }
        logState("attemptPull($partId,${axis.code})")
    }

    fun startReassemblyChallenge() {
        _state.update { cur ->
            val nextSession = ChallengeEngine.startReassembly(cur.assembly, cur.challengeSession)
            if (nextSession.phase != ChallengePhase.REASSEMBLY) {
                return@update cur.copy(statusBannerZh = "请先完成当前木构拆解，再开启逆向重装挑战。")
            }
            val firstOutside = nextSession.disassemblyHistory.lastOrNull()?.partId
                ?: nextSession.removedParts.keys.firstOrNull()
            cur.copy(
                leftTab = LeftTab.CHALLENGE,
                explodeProgress = 0f,
                challengeSession = nextSession,
                removedParts = nextSession.removedParts,
                challengeSolved = false,
                selectedPartId = if (cur.blindExamMode) null else firstOutside,
                blockedFeedback = null,
                activeHint = null,
                liveDragPartId = null,
                liveDragAxis = null,
                liveDragOffsetMm = 0f,
                liveDragMaxTravelMm = 0f,
                liveDragIsBlockedRail = false,
                statusBannerZh = "逆向重装已开启：选中外部构件，沿推入轴逐件归位（共 ${nextSession.removedParts.size} 件，防未来死锁）。",
            )
        }
        MortiseWoodAudioEngine.play(MortiseSoundCue.PICK_WOOD)
        logState("startReassembly")
    }

    fun attemptReassemble(partId: String, insertAxis: PullAxis) {
        var cueToPlay: MortiseSoundCue? = null
        _state.update { cur ->
            val (next, cue) = applyReassembleInternal(cur, partId, insertAxis)
            cueToPlay = cue
            next
        }
        cueToPlay?.let { MortiseWoodAudioEngine.play(it) }
        logState("attemptReassemble($partId,${insertAxis.code})")
    }

    private fun applyReassembleInternal(
        cur: MortiseStudioUiState,
        partId: String,
        insertAxis: PullAxis,
    ): Pair<MortiseStudioUiState, MortiseSoundCue?> {
        if (cur.challengeSession.phase != ChallengePhase.REASSEMBLY) return cur to null
        val part = cur.assembly.partById(partId) ?: return cur to null
        if (partId !in cur.removedParts) {
            return cur.copy(statusBannerZh = "【${part.displayNameZh}】已归位，请选择尚在外部的构件。") to null
        }
        val (nextSession, outcome) = ChallengeEngine.attemptReassemble(
            assembly = cur.assembly,
            current = cur.challengeSession,
            partId = partId,
            insertAxis = insertAxis,
        )
        return when (outcome) {
            is ChallengeActionOutcome.Inserted -> {
                val cue = if (part.isKeyPart && !cur.blindExamMode) MortiseSoundCue.BRASS_CHIME else MortiseSoundCue.SNAP_LOCK
                val masterDone = nextSession.phase == ChallengePhase.MASTER_COMPLETE
                val nextSelected = if (masterDone) {
                    null
                } else {
                    ChallengeEngine.nextHint(cur.assembly, nextSession)?.first
                        ?: nextSession.removedParts.keys.firstOrNull()
                }
                val rating = nextSession.masterRating
                val updatedStars = if (masterDone && rating != null && rating.stars > 0) {
                    val prev = cur.masteredStarsByJoint[cur.jointType.id] ?: 0
                    if (rating.stars > prev) {
                        cur.masteredStarsByJoint + (cur.jointType.id to rating.stars)
                    } else cur.masteredStarsByJoint
                } else cur.masteredStarsByJoint
                if (updatedStars !== cur.masteredStarsByJoint) {
                    persistProgress(updatedStars, cur.completedCommissions, cur.soundMuted)
                }
                val banner = if (masterDone && rating != null) {
                    if (rating.guidedDemoUsed) {
                        "拆装示范演练完成【${rating.gradeZh}】· 点击还原后可独立挑战三星！"
                    } else {
                        "拆装全通 ${"★".repeat(rating.stars)}【${rating.gradeZh}】！${rating.summaryZh}"
                    }
                } else {
                    "严丝合缝装回【${part.displayNameZh}】（沿 ${insertAxis.code}），尚余 ${nextSession.removedParts.size} 件。"
                }
                cur.copy(
                    leftTab = LeftTab.CHALLENGE,
                    explodeProgress = 0f,
                    challengeSession = nextSession,
                    removedParts = nextSession.removedParts,
                    attemptCount = nextSession.disassemblyAttempts + nextSession.reassemblyAttempts,
                    blockedCount = nextSession.disassemblyBlocked + nextSession.reassemblyBlocked,
                    challengeSolved = masterDone,
                    selectedPartId = if (cur.blindExamMode) null else nextSelected,
                    blockedFeedback = null,
                    activeHint = null,
                    liveDragPartId = null,
                    liveDragAxis = null,
                    liveDragOffsetMm = 0f,
                    liveDragMaxTravelMm = 0f,
                    liveDragIsBlockedRail = false,
                    masteredStarsByJoint = updatedStars,
                    statusBannerZh = banner,
                ) to cue
            }
            is ChallengeActionOutcome.Blocked -> {
                val blockerName = outcome.blockerNameZh.ifBlank { if (outcome.isOrderTrap) "后续构件" else "已装构件" }
                val futureIds = if (outcome.isOrderTrap) {
                    outcome.futureBlockedPartIds.ifEmpty {
                        cur.constraintGraph.findFutureDeadlockedParts(partId, cur.removedParts.keys)
                    }
                } else emptyList()
                val futureNames = futureIds.mapNotNull { cur.assembly.partById(it)?.displayNameZh?.substringAfter("·") }
                val futureSummary = outcome.futureBlockedSummaryZh.ifBlank {
                    if (futureNames.isNotEmpty()) {
                        "一步之后死锁预警：先装【${part.displayNameZh.substringAfter("·")}】将永久锁死【${futureNames.joinToString("、")}】！"
                    } else {
                        "次序拦截：先装【${part.displayNameZh}】将锁死剩余构件，请先装回内层构件！"
                    }
                }
                val banner = if (outcome.isOrderTrap) {
                    futureSummary
                } else {
                    "推入受阻：【${part.displayNameZh}】沿 ${insertAxis.code} 被【$blockerName】挡住，请换推入方向。"
                }
                cur.copy(
                    leftTab = LeftTab.CHALLENGE,
                    explodeProgress = 0f,
                    selectedPartId = partId,
                    challengeSession = nextSession,
                    attemptCount = nextSession.disassemblyAttempts + nextSession.reassemblyAttempts,
                    blockedCount = nextSession.disassemblyBlocked + nextSession.reassemblyBlocked,
                    blockedFeedback = BlockedFeedback(
                        partId = partId,
                        partNameZh = part.displayNameZh,
                        axis = insertAxis,
                        blockedByNameZh = blockerName,
                        freeTravelMm = outcome.sweep.freeTravelMm,
                        oppositeFreeTravelMm = outcome.oppositeFreeTravelMm,
                        contactRegionMm = outcome.sweep.contactRegionMm,
                        contactCenterMm = outcome.sweep.contactCenterMm,
                        contactNormal = outcome.sweep.contactNormal,
                        contactExtentMm = outcome.sweep.contactExtentMm,
                        contactPatch = outcome.sweep.contactPatch,
                        blockerPartId = outcome.sweep.blockedByPartId,
                        directBlockerIds = listOfNotNull(outcome.sweep.blockedByPartId),
                        lockDiagnosis = outcome.lockDiagnosis,
                        futureBlockedPartIds = futureIds,
                        futureBlockedSummaryZh = futureSummary,
                        isOrderTrap = outcome.isOrderTrap,
                    ),
                    activeHint = null,
                    liveDragPartId = null,
                    liveDragAxis = null,
                    liveDragOffsetMm = 0f,
                    liveDragMaxTravelMm = 0f,
                    liveDragIsBlockedRail = false,
                    statusBannerZh = banner,
                ) to MortiseSoundCue.BLOCKED_THUD
            }
            else -> cur to null
        }
    }

    fun requestSolverHint() {
        _state.update { cur ->
            if (cur.blindExamMode) {
                return@update cur.copy(
                    statusBannerZh = "素木盲考模式下已禁用 3D 提示：请结合几何剖切或关闭盲考查看提示。",
                )
            }
            val next = ChallengeEngine.nextHint(cur.assembly, cur.challengeSession)
            if (next == null) {
                cur.copy(statusBannerZh = "当前阶段已无待操作构件。")
            } else {
                val (partId, axis) = next
                val part = cur.assembly.partById(partId)
                val isReasm = cur.challengeSession.phase == ChallengePhase.REASSEMBLY
                val actionVerb = if (isReasm) "推入归位" else "抽出"
                val countedSession = ChallengeEngine.recordHintUsed(cur.challengeSession)
                cur.copy(
                    leftTab = LeftTab.CHALLENGE,
                    explodeProgress = 0f,
                    challengeSession = countedSession,
                    selectedPartId = partId,
                    blockedFeedback = null,
                    activeHint = GuideHint(partId = partId, axis = axis, isReassembly = isReasm),
                    statusBannerZh = "3D 空间引导：请先将【${part?.displayNameZh ?: partId}】沿 ${axis.labelZh} $actionVerb。",
                )
            }
        }
        MortiseWoodAudioEngine.play(MortiseSoundCue.PICK_WOOD)
        logState("requestSolverHint")
    }

    /**
     * Guided auto-step demonstration ("示范解扣 / 示范装回").
     * Records `autoSteps` in [ChallengeEngine] so guided demonstration never grants autonomous 3-star mastery.
     */
    fun executeNextSolverStep() {
        val cur = _state.value
        if (cur.blindExamMode) {
            setStatus("素木盲考模式下不可用自动示范，请手动完成拆装或先退出盲考。")
            return
        }
        if (cur.challengeSession.phase == ChallengePhase.DISASSEMBLY_COMPLETE) {
            startReassemblyChallenge()
            return
        }
        val next = ChallengeEngine.nextHint(cur.assembly, cur.challengeSession) ?: return
        _state.update { st ->
            st.copy(challengeSession = ChallengeEngine.recordAutoStepUsed(st.challengeSession))
        }
        if (cur.challengeSession.phase == ChallengePhase.REASSEMBLY) {
            attemptReassemble(next.first, next.second)
        } else {
            attemptPull(next.first, next.second)
        }
    }

    // --- 15-Second Single-Joint Causal Guided Tour ("拔不出来的木头") ---

    fun startQuickTour() {
        if (state.value.blindExamMode || state.value.trial != null) return
        _state.update { cur ->
            cur.copy(
                tourActive = true,
                tourStepIndex = 0,
                tourCaptionZh = "15 秒沉浸导览启动：一根“拔不出来的木头”如何靠暗榫互锁…",
            )
        }
        _cameraState.update { it.copy(autoRotate = false) }
        logState("tour_start")
    }

    fun stopQuickTour(reasonZh: String? = null) {
        _state.update { cur ->
            if (!cur.tourActive) return@update cur
            cur.copy(
                tourActive = false,
                tourStepIndex = 0,
                tourCaptionZh = null,
                statusBannerZh = reasonZh ?: "已退出导览，当前画面可立即自由抽拉或剖切交互。",
            )
        }
        logState("tour_stop")
    }

    /**
     * Executes a deterministic tour beat (1..6) using real engine calls.
     * Beat 5 keeps LUBAN_LOCK_6 + xrayMode=true to preserve full v1.1 regression parity;
     * Beat 6 showcases v2.0 Live Z Cross-Section on Half-Blind Dovetail with concentric end-grain caps.
     */
    fun applyTourStep(step: Int) {
        when (step) {
            1 -> {
                toggleSlice(false)
                selectJoint(JointType.ZONGJIAO_CORNER)
                toggleXray(false)
                toggleRuler(true)
                setStageAngles(38f, 24f)
                setLeftTab(LeftTab.CHALLENGE)
                setInteractionMode(StageInteractionMode.DIRECT_PULL)
                attemptPull("rail_x", PullAxis.POS_X)
                _state.update {
                    it.copy(
                        tourActive = true,
                        tourStepIndex = 1,
                        tourCaptionZh = "① 见榫透视：横枨沿 +X 抽不动！自动透视内部暗榫接触面",
                    )
                }
            }
            2 -> {
                requestSolverHint()
                _state.update {
                    it.copy(
                        tourActive = true,
                        tourStepIndex = 2,
                        tourCaptionZh = "② 3D 因果引导：先沿 +Z 抽出黄铜主锁纵枨（唯一自由度）",
                    )
                }
            }
            3 -> {
                attemptPull("rail_z", PullAxis.POS_Z)
                _state.update {
                    it.copy(
                        tourActive = true,
                        tourStepIndex = 3,
                        tourCaptionZh = "③ 黄铜清音解扣：抽出主锁纵枨，内部暗槽通道瞬间打开",
                    )
                }
            }
            4 -> {
                attemptPull("rail_x", PullAxis.POS_X)
                _state.update {
                    it.copy(
                        tourActive = true,
                        tourStepIndex = 4,
                        tourCaptionZh = "④ 顺滑解榫通关：横枨自由抽离，支持一键逆向重装防死锁",
                    )
                }
            }
            5 -> {
                toggleSlice(false)
                selectJoint(JointType.LUBAN_LOCK_6)
                setStageAngles(42f, 26f)
                setExplodeProgress(0.68f)
                toggleXray(true)
                toggleRuler(true)
                setLeftTab(LeftTab.CATALOG)
                _state.update {
                    it.copy(
                        tourActive = true,
                        tourStepIndex = 5,
                        tourCaptionZh = "⑤ 六柱鲁班锁：纯净折痕透视 + 3D 实时毫米标尺",
                    )
                }
            }
            6 -> {
                selectJoint(JointType.DOVETAIL)
                toggleXray(false)
                setStageAngles(32f, 28f)
                setSliceAxis(SliceAxis.Z)
                setSlicePosition(0.56f)
                setLeftTab(LeftTab.CRAFT)
                _state.update {
                    it.copy(
                        tourActive = true,
                        tourStepIndex = 6,
                        tourCaptionZh = "⑥ 实时实体剖切：端面年轮直显燕尾斜壁自锁与实测截面积",
                    )
                }
            }
        }
        logState("tour_step_$step")
    }

    fun resetAssemblyView() {
        _cameraState.update { StageCameraState(yawDeg = 36f, pitchDeg = 24f, userScale = 1.0f, autoRotate = false) }
        _state.update { cur ->
            val freshSession = ChallengeEngine.initialState()
            val needsMeshRefresh = cur.sliceEnabled
            cur.copy(
                explodeProgress = 0f,
                xrayMode = false,
                sliceEnabled = false,
                sliceResult = null,
                meshRevision = if (needsMeshRefresh) cur.meshRevision + 1L else cur.meshRevision,
                autoRotate = false,
                stageYawDeg = 36f,
                stagePitchDeg = 24f,
                userScale = 1.0f,
                challengeSession = freshSession,
                removedParts = emptyMap(),
                attemptCount = 0,
                blockedCount = 0,
                challengeSolved = false,
                selectedPartId = if (cur.blindExamMode) null else cur.assembly.parts.lastOrNull()?.id,
                blockedFeedback = null,
                activeHint = null,
                liveDragPartId = null,
                liveDragAxis = null,
                liveDragOffsetMm = 0f,
                liveDragMaxTravelMm = 0f,
                liveDragIsBlockedRail = false,
                tourActive = false,
                tourStepIndex = 0,
                tourCaptionZh = null,
                statusBannerZh = "已还原合拢并归位视角，可重新亲手试抽或剖切观察。",
            )
        }
        MortiseWoodAudioEngine.play(MortiseSoundCue.PICK_WOOD)
        logState("resetAssemblyView")
    }

    fun importBlueprintJson(rawJson: String, sourceLabel: String = "剪贴板"): BlueprintImportResult {
        val result = MortiseBlueprintImporter.importJson(rawJson)
        when (result) {
            is BlueprintImportResult.Success -> {
                val bp = result.blueprint
                val assembly = MortiseJointFactory.generate(bp.jointType, bp.params)
                val graph = AssemblyConstraintGraph.build(assembly)
                val eval = MechanicsEvaluator.evaluate(assembly)
                val plan = InterferenceEngine.solveDisassembly(assembly).orEmpty()
                val commissions = DesignCommissionEvaluator.evaluateAll(assembly)
                _state.update { cur ->
                    val sliceRes = recomputeSlice(assembly, cur.sliceEnabled, cur.sliceAxis, cur.sliceNormalizedPos)
                    val msg = "已从${sourceLabel}导入【${bp.displayNameZh}】(宽 ${bp.params.beamWidthMm.toInt()}mm · 公差 ${String.format(Locale.US, "%.2f", bp.params.toleranceMm)}mm)"
                    cur.copy(
                        jointType = bp.jointType,
                        params = bp.params,
                        assembly = assembly,
                        constraintGraph = graph,
                        evaluation = eval,
                        solvePlan = plan,
                        commissionReports = commissions,
                        sliceResult = sliceRes,
                        meshRevision = cur.meshRevision + 1L,
                        explodeProgress = 0f,
                        challengeSession = ChallengeEngine.initialState(),
                        removedParts = emptyMap(),
                        attemptCount = 0,
                        blockedCount = 0,
                        challengeSolved = false,
                        selectedPartId = assembly.parts.lastOrNull()?.id,
                        blockedFeedback = null,
                        activeHint = null,
                        tourActive = false,
                        tourStepIndex = 0,
                        tourCaptionZh = null,
                        lastImportMessageZh = msg,
                        lastImportSuccess = true,
                        statusBannerZh = msg,
                    )
                }
                MortiseWoodAudioEngine.play(MortiseSoundCue.SNAP_LOCK)
                Log.e(TAG, "IMPORT_OK source=$sourceLabel joint=${bp.jointType.id} w=${bp.params.beamWidthMm} tol=${bp.params.toleranceMm}")
            }
            is BlueprintImportResult.Failure -> {
                val msg = "导入校验拦截 (${result.code.name})：${result.messageZh}"
                _state.update { cur ->
                    cur.copy(
                        lastImportMessageZh = msg,
                        lastImportSuccess = false,
                        statusBannerZh = msg,
                    )
                }
                MortiseWoodAudioEngine.play(MortiseSoundCue.BLOCKED_THUD)
                Log.e(TAG, "IMPORT_FAIL source=$sourceLabel code=${result.code.name} msg=${result.messageZh}")
            }
        }
        return result
    }

    fun importBlueprintPreset(presetId: String): BlueprintImportResult {
        val preset = MortiseBlueprintPresets.all.firstOrNull { it.id == presetId }
            ?: return BlueprintImportResult.Failure(
                com.bykite.mortisespace.mortisecore.BlueprintImportErrorCode.UNKNOWN_JOINT_TYPE,
                "未找到预设蓝图 $presetId",
            )
        return importBlueprintJson(preset.json, "预设")
    }

    private fun pickSelectablePartId(state: MortiseStudioUiState): String? {
        if (state.blindExamMode) return state.selectedPartId
        val phase = state.challengeSession.phase
        return if (phase == ChallengePhase.REASSEMBLY) {
            state.selectedPartId?.takeIf { it in state.removedParts }
                ?: state.challengeSession.disassemblyHistory.lastOrNull { it.partId in state.removedParts }?.partId
                ?: state.removedParts.keys.firstOrNull()
        } else {
            state.selectedPartId?.takeIf { it !in state.removedParts && state.assembly.partById(it) != null }
                ?: state.assembly.parts.firstOrNull { it.id !in state.removedParts }?.id
        }
    }

    // --- Async Single-Flight Manufacturing Exports (fixes B2 UI-thread block & duplicate serialization) ---

    fun exportManufacturingBundle(context: Context) {
        if (!exportBusy.compareAndSet(false, true)) {
            setStatus("正在后台打包造物包，请稍候…")
            return
        }
        val appCtx = context.applicationContext
        val snapshot = _state.value
        _state.update { it.copy(exportInProgress = true, statusBannerZh = "正在后台生成封闭流形 STL + 1:1 剖面图 .ZIP…") }

        ioExecutor.execute {
            try {
                val report = runManufacturingExportOnIo(appCtx, snapshot)
                _state.update {
                    it.copy(
                        exportInProgress = false,
                        lastExport = report,
                        statusBannerZh = report.messageZh,
                    )
                }
                MortiseWoodAudioEngine.play(if (report.succeeded) MortiseSoundCue.SNAP_LOCK else MortiseSoundCue.BLOCKED_THUD)
            } catch (t: Throwable) {
                Log.e(TAG, "exportManufacturingBundle error: ${t.message}", t)
                _state.update {
                    it.copy(
                        exportInProgress = false,
                        statusBannerZh = "导出失败：${t.message ?: "存储不可用"}",
                    )
                }
            } finally {
                exportBusy.set(false)
            }
        }
    }

    fun exportFitCalibrationPack(context: Context) {
        if (!exportBusy.compareAndSet(false, true)) {
            setStatus("正在后台导出中，请稍候…")
            return
        }
        val appCtx = context.applicationContext
        val snapshot = _state.value
        _state.update { it.copy(exportInProgress = true, statusBannerZh = "正在后台生成 5 档打印公差测试套装 (0.10–0.30mm)…") }

        ioExecutor.execute {
            try {
                val ts = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
                val zipName = "${snapshot.jointType.id}_fit_gauge_5step_$ts.zip"
                val zipBytes = MortiseExporter.exportFitCalibrationZipBytes(snapshot.jointType, snapshot.params)
                val outDir = File(appCtx.getExternalFilesDir(null) ?: appCtx.filesDir, "exports/fit_packs").apply { mkdirs() }
                val zipFile = File(outDir, zipName)
                zipFile.writeBytes(zipBytes)
                val publicLabel = publishZipToPublicDownloads(appCtx, zipName, zipBytes)
                val dest = publicLabel ?: zipFile.name
                val report = ExportReport(
                    formatLabel = "5档公差测试包",
                    fileCount = 5 * snapshot.assembly.parts.size + 7,
                    totalTriangles = snapshot.assembly.totalTriangles * 5,
                    outputDirPath = outDir.absolutePath,
                    zipFilePath = zipFile.absolutePath,
                    publicDownloadLabel = publicLabel,
                    messageZh = "已生成 5 档公差测试套装 (0.10/0.15/0.20/0.25/0.30mm + calibration.csv) → $dest",
                    succeeded = true,
                )
                Log.e(TAG, "EXPORT_FIT_PACK_DONE zip=${zipFile.absolutePath} public=${publicLabel ?: "private_only"} bytes=${zipBytes.size}")
                _state.update {
                    it.copy(
                        exportInProgress = false,
                        lastExport = report,
                        statusBannerZh = report.messageZh,
                    )
                }
                MortiseWoodAudioEngine.play(MortiseSoundCue.BRASS_CHIME)
            } catch (t: Throwable) {
                Log.e(TAG, "exportFitCalibrationPack error: ${t.message}", t)
                _state.update {
                    it.copy(
                        exportInProgress = false,
                        statusBannerZh = "5 档测试包导出失败：${t.message ?: "存储异常"}",
                    )
                }
            } finally {
                exportBusy.set(false)
            }
        }
    }

    fun exportMultiPartStl(context: Context) {
        exportManufacturingBundle(context)
    }

    fun exportBlueprintJson(context: Context) {
        exportManufacturingBundle(context)
    }

    fun shareManufacturingBundle(context: Context) {
        if (!exportBusy.compareAndSet(false, true)) {
            setStatus("正在后台打包中，请稍候再分享…")
            return
        }
        val appCtx = context.applicationContext
        val snapshot = _state.value
        _state.update { it.copy(exportInProgress = true, statusBannerZh = "正在打包用于系统分享的造物包…") }

        ioExecutor.execute {
            try {
                val report = runManufacturingExportOnIo(appCtx, snapshot)
                _state.update { it.copy(exportInProgress = false, lastExport = report, statusBannerZh = report.messageZh) }
                if (report.succeeded) {
                    val zipFile = File(report.zipFilePath)
                    val uri = FileProvider.getUriForFile(appCtx, "${appCtx.packageName}.fileprovider", zipFile)
                    val shareIntent = Intent(Intent.ACTION_SEND).apply {
                        type = "application/zip"
                        putExtra(Intent.EXTRA_STREAM, uri)
                        putExtra(Intent.EXTRA_SUBJECT, "MortiseSpace ${snapshot.jointType.displayNameZh} 造物包")
                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
                    }
                    val chooser = Intent.createChooser(shareIntent, "分享榫卯造物包 (.zip)").apply {
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    }
                    runCatching { appCtx.startActivity(chooser) }.onFailure { err ->
                        Log.e(TAG, "shareManufacturingBundle chooser fallback: ${err.message}")
                        setStatus("已就绪（${report.publicDownloadLabel ?: zipFile.name}），当前环境未配置外部分享器。")
                    }
                }
            } catch (t: Throwable) {
                Log.e(TAG, "shareManufacturingBundle error: ${t.message}", t)
                _state.update { it.copy(exportInProgress = false, statusBannerZh = "分享打包失败：${t.message}") }
            } finally {
                exportBusy.set(false)
            }
        }
    }

    private fun runManufacturingExportOnIo(appCtx: Context, snapshot: MortiseStudioUiState): ExportReport {
        val assembly = snapshot.assembly
        val ts = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        val stem = MortiseExporter.snapshotStem(assembly, ts)
        val rootDir = File(appCtx.getExternalFilesDir(null) ?: appCtx.filesDir, "exports")
        val snapDir = File(rootDir, stem).apply { mkdirs() }

        // Single-pass serialization (fixes B2 duplicate STL serialization!)
        val bundle = MortiseExporter.buildManufacturingBundle(
            assembly = assembly,
            evaluation = snapshot.evaluation,
            solveSteps = snapshot.solvePlan,
            includeSectionSvg = true,
        )
        for ((name, stlText) in bundle.stlFiles) {
            File(snapDir, name).writeText(stlText, Charsets.UTF_8)
        }
        File(snapDir, "${assembly.type.id}.mortise.json").writeText(bundle.blueprintJson, Charsets.UTF_8)

        val zipName = "$stem.zip"
        val zipFile = File(snapDir, zipName)
        zipFile.writeBytes(bundle.zipBytes)

        val publicLabel = publishZipToPublicDownloads(appCtx, zipName, bundle.zipBytes)
        val destLabel = publicLabel ?: "Android/data/${appCtx.packageName}/files/exports/$stem/$zipName"
        val msg = "已打包 ${bundle.stlFiles.size} 件 STL + .mortise.json + 1:1 剖面 SVG → $destLabel"
        Log.e(
            TAG,
            "EXPORT_DONE format=ZIP stem=$stem parts=${bundle.stlFiles.size} tris=${assembly.totalTriangles} " +
                "zip=${zipFile.absolutePath} public=${publicLabel ?: "private_only"} bytes=${bundle.zipBytes.size}",
        )
        return ExportReport(
            formatLabel = "ZIP造物包",
            fileCount = bundle.stlFiles.size + 3,
            totalTriangles = assembly.totalTriangles,
            outputDirPath = snapDir.absolutePath,
            zipFilePath = zipFile.absolutePath,
            publicDownloadLabel = publicLabel,
            messageZh = msg,
            succeeded = true,
        )
    }

    /**
     * Publishes ZIP into public `Downloads/MortiseSpaceV3/` via MediaStore.
     * Strictly verifies `openOutputStream(uri) != null` and deletes orphan rows on failure (fixes B2).
     */
    private fun publishZipToPublicDownloads(context: Context, filename: String, bytes: ByteArray): String? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return null
        val resolver = context.contentResolver
        var insertedUri: android.net.Uri? = null
        return runCatching {
            val values = ContentValues().apply {
                put(MediaStore.Downloads.DISPLAY_NAME, filename)
                put(MediaStore.Downloads.MIME_TYPE, "application/zip")
                put(MediaStore.Downloads.RELATIVE_PATH, "${Environment.DIRECTORY_DOWNLOADS}/MortiseSpaceV3")
                put(MediaStore.Downloads.IS_PENDING, 1)
            }
            val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values) ?: return null
            insertedUri = uri
            val stream = resolver.openOutputStream(uri)
                ?: throw IllegalStateException("MediaStore openOutputStream returned null for $filename")
            stream.use { it.write(bytes) }
            values.clear()
            values.put(MediaStore.Downloads.IS_PENDING, 0)
            resolver.update(uri, values, null, null)
            "Downloads/MortiseSpaceV3/$filename"
        }.onFailure { err ->
            Log.e(TAG, "publishZipToPublicDownloads fallback (private snapshot preserved): ${err.message}")
            insertedUri?.let { orphan -> runCatching { resolver.delete(orphan, null, null) } }
        }.getOrNull()
    }

    fun setStatus(msg: String) {
        _state.update { it.copy(statusBannerZh = msg) }
    }

    fun logState(event: String) {
        val s = _state.value
        val c = _cameraState.value
        Log.e(
            TAG,
            "STATE event=$event joint=${s.jointType.id} parts=${s.assembly.parts.size} " +
                "tris=${s.assembly.totalTriangles} explode=${String.format(Locale.US, "%.2f", s.explodeProgress)} " +
                "xray=${s.xrayMode} slice=${s.sliceEnabled}:${s.sliceAxis.code}@${String.format(Locale.US, "%.2f", s.sliceNormalizedPos)} " +
                "ruler=${s.showRuler} blind=${s.blindExamMode} mode=${s.interactionMode.name} " +
                "tab=${s.leftTab.name} phase=${s.challengeSession.phase.name} removed=${s.removedParts.size} " +
                "blocked=${s.blockedFeedback?.partId ?: "none"} scale=${String.format(Locale.US, "%.2f", c.userScale)} " +
                "tol=${String.format(Locale.US, "%.2f", s.params.toleranceMm)} w=${String.format(Locale.US, "%.0f", s.params.beamWidthMm)}",
        )
    }

    /**
     * Registers an internal verification broadcast receiver ONLY in debuggable builds
     * (`ApplicationInfo.FLAG_DEBUGGABLE`) gated by `android.permission.DUMP`.
     */
    @Synchronized
    fun registerDebugReceiver(appContext: Context) {
        restorePersistence(appContext)
        if (receiverRegistered) return
        val isDebuggable = (appContext.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE) != 0
        if (!isDebuggable) return
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                if (intent.action != DEBUG_ACTION) return
                val cmd = intent.getStringExtra("cmd") ?: return
                Log.e(TAG, "DEBUG_CMD received cmd=$cmd")
                when (cmd) {
                    "trial" -> startTrial(intent.getFloatExtra("width", 36f), intent.getFloatExtra("limit", 12f))
                    "trial_move" -> {
                        moveTrial(intent.getStringExtra("id") ?: return, intent.getFloatExtra("value", 0f))
                        val trial = state.value.trial ?: return
                        Log.e(TAG, "TRIAL pose=${trial.pose} clear=${trial.cleared} area=${trial.hit.contactPatch?.areaMm2}")
                    }
                    "workshop" -> leaveTrial()
                    "joint" -> {
                        val id = intent.getStringExtra("id") ?: return
                        JointType.entries.firstOrNull { it.id == id }?.let { selectJoint(it) }
                    }
                    "explode" -> {
                        val v = intent.getFloatExtra("value", 0f)
                        setExplodeProgress(v)
                        logState("debug_explode")
                    }
                    "xray" -> toggleXray(intent.getBooleanExtra("enabled", false))
                    "slice" -> {
                        val on = intent.getBooleanExtra("enabled", true)
                        val axisStr = intent.getStringExtra("axis")
                        if (axisStr != null) {
                            SliceAxis.entries.firstOrNull { it.code.equals(axisStr, ignoreCase = true) }?.let { setSliceAxis(it) }
                        }
                        if (intent.hasExtra("pos")) {
                            setSlicePosition(intent.getFloatExtra("pos", 0.50f))
                        }
                        if (!on) toggleSlice(false) else if (axisStr == null && !intent.hasExtra("pos")) toggleSlice(true)
                    }
                    "slice_neck" -> jumpToCriticalNeckSlice()
                    "ruler" -> toggleRuler(intent.getBooleanExtra("enabled", true))
                    "blind_exam" -> toggleBlindExamMode(intent.getBooleanExtra("enabled", true))
                    "mute" -> toggleSoundMuted(intent.getBooleanExtra("enabled", false))
                    "scale" -> setUserScale(intent.getFloatExtra("value", 1.0f))
                    "commission" -> {
                        val id = intent.getStringExtra("id") ?: return
                        CommissionId.entries.firstOrNull { it.id == id || it.name.equals(id, ignoreCase = true) }
                            ?.let { selectCommission(it) }
                    }
                    "mode" -> {
                        val m = intent.getStringExtra("mode") ?: return
                        StageInteractionMode.entries.firstOrNull { it.name.equals(m, ignoreCase = true) }
                            ?.let { setInteractionMode(it) }
                    }
                    "select_part" -> {
                        val partId = intent.getStringExtra("part") ?: return
                        selectPart(partId)
                    }
                    "drag_pull" -> {
                        val dx = intent.getFloatExtra("dx", 0f)
                        val dy = intent.getFloatExtra("dy", 0f)
                        val dz = intent.getFloatExtra("dz", 0f)
                        commitDirectDragPull(dx, dy, dz)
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
                    "start_reassembly" -> startReassemblyChallenge()
                    "reassemble" -> {
                        val partId = intent.getStringExtra("part") ?: return
                        val axisCode = intent.getStringExtra("axis") ?: return
                        val axis = PullAxis.entries.firstOrNull { it.code == axisCode || it.name == axisCode } ?: return
                        attemptReassemble(partId, axis)
                    }
                    "import_preset" -> {
                        val id = intent.getStringExtra("id") ?: return
                        importBlueprintPreset(id)
                    }
                    "import_json" -> {
                        val raw = intent.getStringExtra("json") ?: ""
                        importBlueprintJson(raw, "指令")
                    }
                    "tour" -> {
                        when (intent.getStringExtra("action")?.lowercase(Locale.US)) {
                            "start" -> startQuickTour()
                            "stop" -> stopQuickTour()
                            "step" -> applyTourStep(intent.getIntExtra("step", 1))
                            else -> startQuickTour()
                        }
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
                    "export_fit_pack" -> exportFitCalibrationPack(context)
                    "clear_blocked" -> clearBlockedFeedback()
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
