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
import com.bykite.mortisespace.mortisecore.BlueprintImportResult
import com.bykite.mortisespace.mortisecore.ChallengeActionOutcome
import com.bykite.mortisespace.mortisecore.ChallengeEngine
import com.bykite.mortisespace.mortisecore.ChallengePhase
import com.bykite.mortisespace.mortisecore.ChallengeSessionState
import com.bykite.mortisespace.mortisecore.InterferenceEngine
import com.bykite.mortisespace.mortisecore.JointParams
import com.bykite.mortisespace.mortisecore.JointType
import com.bykite.mortisespace.mortisecore.MechanicsEvaluation
import com.bykite.mortisespace.mortisecore.MechanicsEvaluator
import com.bykite.mortisespace.mortisecore.MortiseAssembly
import com.bykite.mortisespace.mortisecore.MortiseBlueprintImporter
import com.bykite.mortisespace.mortisecore.MortiseBlueprintPresets
import com.bykite.mortisespace.mortisecore.MortiseExporter
import com.bykite.mortisespace.mortisecore.MortiseJointFactory
import com.bykite.mortisespace.mortisecore.PullAxis
import com.bykite.mortisespace.mortisecore.SolveStep
import com.bykite.mortisespace.mortisecore.SpatialDragAxisMapper
import com.bykite.mortisespace.mortisecore.Vec3f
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
    val contactCenterMm: Vec3f? = null,
    val contactNormal: Vec3f? = null,
    val contactExtentMm: Vec3f? = null,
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
)

enum class LeftTab(val labelZh: String) {
    CATALOG("榫卯图鉴"),
    CHALLENGE("拆装挑战"),
}

enum class StageInteractionMode(val labelZh: String) {
    ORBIT("旋转观察"),
    DIRECT_PULL("直手抽榫"),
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
    val showRuler: Boolean = true,
    val interactionMode: StageInteractionMode = StageInteractionMode.ORBIT,
    val stageYawDeg: Float = 36f,
    val stagePitchDeg: Float = 24f,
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
    val tourActive: Boolean = false,
    val tourStepIndex: Int = 0,
    val tourCaptionZh: String? = null,
    val statusBannerZh: String = "拖动爆炸滑块、点选「15秒导览」或切换「直手抽榫」体验三维防干涉。",
    val lastExport: ExportReport? = null,
    val lastImportMessageZh: String? = null,
    val lastImportSuccess: Boolean = true,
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
            val freshSession = ChallengeEngine.initialState()
            cur.copy(
                jointType = type,
                assembly = assembly,
                evaluation = eval,
                solvePlan = plan,
                meshRevision = cur.meshRevision + 1L,
                explodeProgress = 0.0f,
                selectedPartId = assembly.parts.firstOrNull()?.id,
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
                liveDragPartId = null,
                liveDragAxis = null,
                liveDragOffsetMm = 0f,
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
            val resetRemoved = clamped > 0.02f && cur.leftTab == LeftTab.CATALOG
            val nextSession = if (resetRemoved) ChallengeEngine.initialState() else cur.challengeSession
            cur.copy(
                explodeProgress = clamped,
                challengeSession = nextSession,
                removedParts = if (resetRemoved) emptyMap() else cur.removedParts,
                challengeSolved = if (resetRemoved) false else cur.challengeSolved,
                blockedFeedback = null,
                activeHint = null,
                liveDragPartId = null,
                liveDragAxis = null,
                liveDragOffsetMm = 0f,
            )
        }
    }

    fun toggleXray(enabled: Boolean? = null) {
        _state.update { cur ->
            val next = enabled ?: !cur.xrayMode
            cur.copy(
                xrayMode = next,
                statusBannerZh = if (next) "X 光剖切已开启：半透木壳 + 分材色暗槽轮廓" else "已切回实体 PBR 木纹质感",
            )
        }
        logState("toggleXray")
    }

    fun toggleRuler(enabled: Boolean? = null) {
        _state.update { cur ->
            val next = enabled ?: !cur.showRuler
            val b = cur.assembly.boundsMm
            cur.copy(
                showRuler = next,
                statusBannerZh = if (next) {
                    "3D 毫米标尺已开启：外廓 ${b.sizeX.toInt()}×${b.sizeY.toInt()}×${b.sizeZ.toInt()} mm"
                } else {
                    "3D 毫米标尺已隐藏"
                },
            )
        }
        logState("toggleRuler")
    }

    fun setInteractionMode(mode: StageInteractionMode) {
        _state.update { cur ->
            if (mode == StageInteractionMode.DIRECT_PULL) {
                val defaultSel = pickSelectablePartId(cur)
                cur.copy(
                    interactionMode = mode,
                    leftTab = LeftTab.CHALLENGE,
                    explodeProgress = 0f,
                    autoRotate = false,
                    selectedPartId = defaultSel,
                    liveDragPartId = null,
                    liveDragAxis = null,
                    liveDragOffsetMm = 0f,
                    statusBannerZh = "直手抽榫：在中窗点选构件并沿轴拖动，顺轴滑出、错向零穿模回弹。",
                )
            } else {
                cur.copy(
                    interactionMode = mode,
                    liveDragPartId = null,
                    liveDragAxis = null,
                    liveDragOffsetMm = 0f,
                    statusBannerZh = "旋转观察：拖拽中窗 360° 绕看，可开启爆炸视图或分材色 X 光。",
                )
            }
        }
        logState("setInteractionMode(${mode.name})")
    }

    fun toggleInteractionMode() {
        val next = if (_state.value.interactionMode == StageInteractionMode.ORBIT) {
            StageInteractionMode.DIRECT_PULL
        } else {
            StageInteractionMode.ORBIT
        }
        setInteractionMode(next)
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
                    selectedPartId = pickSelectablePartId(cur),
                    statusBannerZh = if (cur.challengeSession.phase == ChallengePhase.REASSEMBLY) {
                        "逆向重装：选中外部构件并沿推入轴装回原位（SAT 物理与防死锁校验）。"
                    } else {
                        "拆装挑战：选中构件并在中窗直拖或按六轴试抽，错向将被三维防干涉拦截。"
                    },
                )
            } else {
                cur.copy(
                    leftTab = tab,
                    blockedFeedback = null,
                    activeHint = null,
                    liveDragPartId = null,
                    liveDragAxis = null,
                    liveDragOffsetMm = 0f,
                    statusBannerZh = "图鉴浏览：拖动爆炸滑块、开启 X 光或切入「直手抽榫」细查暗卯。",
                )
            }
        }
        logState("setLeftTab(${tab.name})")
    }

    fun selectPart(partId: String) {
        _state.update { cur ->
            val part = cur.assembly.partById(partId) ?: return@update cur
            val b = part.mesh.boundsMm
            cur.copy(
                selectedPartId = partId,
                blockedFeedback = null,
                activeHint = null,
                liveDragPartId = null,
                liveDragAxis = null,
                liveDragOffsetMm = 0f,
                statusBannerZh = "已选中【${part.displayNameZh}】(${b.sizeX.toInt()}×${b.sizeY.toInt()}×${b.sizeZ.toInt()}mm)·${part.roleZh}",
            )
        }
        logState("selectPart($partId)")
    }

    fun setLiveDragPreview(partId: String?, axis: PullAxis?, offsetMm: Float) {
        _state.update { cur ->
            cur.copy(
                liveDragPartId = partId,
                liveDragAxis = axis,
                liveDragOffsetMm = offsetMm,
            )
        }
    }

    /**
     * Maps a 2D/3D view-space spatial drag gesture to the closest of the 6 principal joint axes
     * using `SpatialDragAxisMapper` and commits a real SAT-verified pull or reassembly push.
     */
    fun commitDirectDragPull(dragX: Float, dragY: Float, dragZ: Float = 0f): PullAxis? {
        val cur = _state.value
        val projection = SpatialDragAxisMapper.projectViewDragToPullAxis(
            dragX = dragX,
            dragY = dragY,
            stageYawDeg = cur.stageYawDeg,
            stagePitchDeg = cur.stagePitchDeg,
            dragZ = dragZ,
            minDragMagnitude = 0.015f,
            minAlignment = 0.35f,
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
        _state.update { cur ->
            if (cur.challengeSession.phase == ChallengePhase.REASSEMBLY) {
                return@update applyReassembleInternal(cur, partId, axis)
            }
            if (cur.challengeSession.phase == ChallengePhase.DISASSEMBLY_COMPLETE ||
                cur.challengeSession.phase == ChallengePhase.MASTER_COMPLETE ||
                cur.assembly.parts.size - cur.removedParts.size <= 1
            ) {
                return@update cur.copy(
                    statusBannerZh = "拆解已通关！点击「开启逆向重装」挑战双阶段大师三星，或点击「重置」再战。",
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
                    val remaining = cur.assembly.parts.filter { it.id !in nextSession.removedParts }
                    val solved = nextSession.phase == ChallengePhase.DISASSEMBLY_COMPLETE
                    val nextSelected = if (solved) null else remaining.firstOrNull()?.id
                    val rating = nextSession.disassemblyRating
                    val banner = if (solved && rating != null) {
                        "拆解通关 ${"★".repeat(rating.stars)}【${rating.gradeZh}】！可一键开启「逆向重装」。"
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
                        selectedPartId = nextSelected,
                        blockedFeedback = null,
                        activeHint = null,
                        liveDragPartId = null,
                        liveDragAxis = null,
                        liveDragOffsetMm = 0f,
                        statusBannerZh = banner,
                    )
                }
                is ChallengeActionOutcome.Blocked -> {
                    val blockerName = outcome.blockerNameZh.ifBlank { "相邻构件" }
                    val playStr = String.format(Locale.US, "%.2f", outcome.sweep.freeTravelMm)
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
                            isOrderTrap = outcome.isOrderTrap,
                        ),
                        activeHint = null,
                        liveDragPartId = null,
                        liveDragAxis = null,
                        liveDragOffsetMm = 0f,
                        statusBannerZh = "干涉受阻：【${part.displayNameZh}】沿 ${axis.code} 被【$blockerName】锁死（微动 ${playStr}mm）",
                    )
                }
                else -> cur
            }
        }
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
                selectedPartId = firstOutside,
                blockedFeedback = null,
                activeHint = null,
                liveDragPartId = null,
                liveDragAxis = null,
                liveDragOffsetMm = 0f,
                statusBannerZh = "逆向重装已开启：选中外部构件，沿推入轴逐件归位（共 ${nextSession.removedParts.size} 件）。",
            )
        }
        logState("startReassembly")
    }

    fun attemptReassemble(partId: String, insertAxis: PullAxis) {
        _state.update { cur -> applyReassembleInternal(cur, partId, insertAxis) }
        logState("attemptReassemble($partId,${insertAxis.code})")
    }

    private fun applyReassembleInternal(
        cur: MortiseStudioUiState,
        partId: String,
        insertAxis: PullAxis,
    ): MortiseStudioUiState {
        if (cur.challengeSession.phase != ChallengePhase.REASSEMBLY) return cur
        val part = cur.assembly.partById(partId) ?: return cur
        if (partId !in cur.removedParts) {
            return cur.copy(statusBannerZh = "【${part.displayNameZh}】已归位，请选择尚在外部的构件。")
        }
        val (nextSession, outcome) = ChallengeEngine.attemptReassemble(
            assembly = cur.assembly,
            current = cur.challengeSession,
            partId = partId,
            insertAxis = insertAxis,
        )
        return when (outcome) {
            is ChallengeActionOutcome.Inserted -> {
                val masterDone = nextSession.phase == ChallengePhase.MASTER_COMPLETE
                val nextSelected = if (masterDone) {
                    null
                } else {
                    ChallengeEngine.nextHint(cur.assembly, nextSession)?.first
                        ?: nextSession.removedParts.keys.firstOrNull()
                }
                val rating = nextSession.masterRating
                val banner = if (masterDone && rating != null) {
                    "拆装全通 ${"★".repeat(rating.stars)}【${rating.gradeZh}】！${rating.summaryZh}"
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
                    selectedPartId = nextSelected,
                    blockedFeedback = null,
                    activeHint = null,
                    liveDragPartId = null,
                    liveDragAxis = null,
                    liveDragOffsetMm = 0f,
                    statusBannerZh = banner,
                )
            }
            is ChallengeActionOutcome.Blocked -> {
                val blockerName = outcome.blockerNameZh.ifBlank { if (outcome.isOrderTrap) "后续构件" else "已装构件" }
                val banner = if (outcome.isOrderTrap) {
                    "次序拦截：先装【${part.displayNameZh}】将锁死剩余构件，请先装回内层构件！"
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
                        isOrderTrap = outcome.isOrderTrap,
                    ),
                    activeHint = null,
                    liveDragPartId = null,
                    liveDragAxis = null,
                    liveDragOffsetMm = 0f,
                    statusBannerZh = banner,
                )
            }
            else -> cur
        }
    }

    fun requestSolverHint() {
        val cur = _state.value
        val hint = ChallengeEngine.nextHint(cur.assembly, cur.challengeSession)
        if (hint == null) {
            val msg = when (cur.challengeSession.phase) {
                ChallengePhase.DISASSEMBLY_COMPLETE -> "拆解已通关！点击「开启逆向重装」继续挑战，或点「重置」。"
                ChallengePhase.MASTER_COMPLETE -> "拆解与逆向重装均已通关！点击「重置」可再战。"
                else -> "当前无可单轴操作构件，请还原合拢重试。"
            }
            setStatus(msg)
            return
        }
        val (partId, axis) = hint
        val part = cur.assembly.partById(partId) ?: return
        val isReasm = cur.challengeSession.phase == ChallengePhase.REASSEMBLY
        val nextSession = ChallengeEngine.recordHintUsed(cur.challengeSession)
        _state.update {
            it.copy(
                leftTab = LeftTab.CHALLENGE,
                explodeProgress = 0f,
                challengeSession = nextSession,
                selectedPartId = partId,
                blockedFeedback = null,
                activeHint = GuideHint(partId, axis, isReassembly = isReasm),
                statusBannerZh = if (isReasm) {
                    "重装提示：选中【${part.displayNameZh}】，沿翠绿箭头 ${axis.labelZh} 推回归位。"
                } else {
                    "匠师提示：选中【${part.displayNameZh}】，沿空间翠绿箭头 ${axis.labelZh} 抽出。"
                },
            )
        }
        logState("hint($partId,${axis.code})")
    }

    fun executeNextSolverStep() {
        val cur = _state.value
        val isReasm = cur.challengeSession.phase == ChallengePhase.REASSEMBLY
        val hinted = cur.activeHint
        if (hinted != null && hinted.isReassembly == isReasm) {
            val valid = if (isReasm) hinted.partId in cur.removedParts else hinted.partId !in cur.removedParts
            if (valid) {
                if (isReasm) attemptReassemble(hinted.partId, hinted.axis) else attemptPull(hinted.partId, hinted.axis)
                return
            }
        }
        val next = ChallengeEngine.nextHint(cur.assembly, cur.challengeSession)
        if (next == null) {
            if (cur.challengeSession.phase == ChallengePhase.DISASSEMBLY_COMPLETE) {
                setStatus("拆解已全部通关！可点击「开启逆向重装」或「重置」。")
            } else {
                setStatus("当前木构已全部通关，点击「重置」可再战。")
            }
            return
        }
        if (isReasm) attemptReassemble(next.first, next.second) else attemptPull(next.first, next.second)
    }

    fun importBlueprintJson(rawJson: String, sourceLabel: String = "剪贴板"): BlueprintImportResult {
        val result = MortiseBlueprintImporter.importJson(rawJson)
        when (result) {
            is BlueprintImportResult.Success -> {
                val bp = result.blueprint
                val assembly = MortiseJointFactory.generate(bp.jointType, bp.params)
                val eval = MechanicsEvaluator.evaluate(assembly)
                val plan = InterferenceEngine.solveDisassembly(assembly).orEmpty()
                val msg = "已从${sourceLabel}导入【${bp.displayNameZh}】（${bp.params.beamWidthMm.toInt()}mm / 公差 ${String.format(Locale.US, "%.2f", bp.params.toleranceMm)}mm）"
                _state.update { cur ->
                    cur.copy(
                        jointType = bp.jointType,
                        params = bp.params,
                        assembly = assembly,
                        evaluation = eval,
                        solvePlan = plan,
                        meshRevision = cur.meshRevision + 1L,
                        explodeProgress = 0.0f,
                        selectedPartId = assembly.parts.firstOrNull()?.id,
                        challengeSession = ChallengeEngine.initialState(),
                        removedParts = emptyMap(),
                        attemptCount = 0,
                        blockedCount = 0,
                        challengeSolved = false,
                        blockedFeedback = null,
                        activeHint = null,
                        liveDragPartId = null,
                        liveDragAxis = null,
                        liveDragOffsetMm = 0f,
                        lastImportMessageZh = msg,
                        lastImportSuccess = true,
                        statusBannerZh = msg,
                    )
                }
                Log.e(
                    TAG,
                    "IMPORT_BLUEPRINT ok=true source=$sourceLabel joint=${bp.jointType.id} " +
                        "w=${bp.params.beamWidthMm} r=${bp.params.tenonLengthRatio} a=${bp.params.dovetailAngleDeg} t=${bp.params.toleranceMm}",
                )
            }
            is BlueprintImportResult.Failure -> {
                val msg = "蓝图导入失败（${result.code.name}）：${result.messageZh}"
                _state.update { cur ->
                    cur.copy(
                        lastImportMessageZh = msg,
                        lastImportSuccess = false,
                        statusBannerZh = msg,
                    )
                }
                Log.e(TAG, "IMPORT_BLUEPRINT ok=false source=$sourceLabel code=${result.code.name} msg=${result.messageZh}")
            }
        }
        return result
    }

    fun importBlueprintPreset(presetId: String): BlueprintImportResult {
        val preset = MortiseBlueprintPresets.all.firstOrNull { it.id == presetId }
            ?: return importBlueprintJson("", "预设")
        return importBlueprintJson(preset.json, "预设")
    }

    fun startQuickTour() {
        _state.update { cur ->
            cur.copy(
                tourActive = true,
                tourStepIndex = 0,
                tourCaptionZh = "导览 1/4 · 错向零穿模拦截与精确 3D 接触环",
            )
        }
        logState("tour_start")
    }

    fun stopQuickTour(finalBanner: String? = null) {
        _state.update { cur ->
            if (!cur.tourActive) return@update cur
            cur.copy(
                tourActive = false,
                tourStepIndex = 0,
                tourCaptionZh = null,
                autoRotate = false,
                statusBannerZh = finalBanner ?: "已停止导览，可随时切换「直手抽榫」或调参造物。",
            )
        }
        logState("tour_stop")
    }

    /**
     * Executes one discrete milestone of the 15-second judge guided tour using real engine calls.
     */
    fun applyTourStep(stepIndex: Int) {
        when (stepIndex) {
            1 -> {
                selectJoint(JointType.ZONGJIAO_CORNER)
                toggleXray(false)
                toggleRuler(true)
                setStageAngles(38f, 24f)
                setInteractionMode(StageInteractionMode.DIRECT_PULL)
                attemptPull("rail_x", PullAxis.POS_X)
                _state.update {
                    it.copy(
                        tourActive = true,
                        tourStepIndex = 1,
                        tourCaptionZh = "导览 1/4 · 错向零穿模红闪与 3D 碰撞接触环",
                    )
                }
            }
            2 -> {
                requestSolverHint()
                _state.update {
                    it.copy(
                        tourActive = true,
                        tourStepIndex = 2,
                        tourCaptionZh = "导览 2/4 · 3D 翠绿引导箭头定位唯一黄铜钥匙柱",
                    )
                }
            }
            3 -> {
                executeNextSolverStep()
                _state.update {
                    it.copy(
                        tourActive = true,
                        tourStepIndex = 3,
                        tourCaptionZh = "导览 3/4 · 顺轴抽出锁芯，级联解锁暗榫",
                    )
                }
            }
            4 -> {
                executeNextSolverStep()
                _state.update {
                    it.copy(
                        tourActive = true,
                        tourStepIndex = 3,
                        tourCaptionZh = "导览 3/4 · 拆解通关，可继续逆向重装挑战",
                    )
                }
            }
            5 -> {
                selectJoint(JointType.LUBAN_LOCK_6)
                setLeftTab(LeftTab.CATALOG)
                setInteractionMode(StageInteractionMode.ORBIT)
                setStageAngles(34f, 22f)
                toggleRuler(true)
                setExplodeProgress(0.72f)
                toggleXray(true)
                toggleAutoRotate(true)
                _state.update {
                    it.copy(
                        tourActive = true,
                        tourStepIndex = 4,
                        tourCaptionZh = "导览 4/4 · 六柱鲁班锁爆炸 + 分材色 X 光 + 3D 毫米标尺",
                    )
                }
            }
        }
        logState("tour_step($stepIndex)")
    }

    fun resetAssemblyView() {
        _state.update { cur ->
            cur.copy(
                explodeProgress = 0.0f,
                challengeSession = ChallengeEngine.initialState(),
                removedParts = emptyMap(),
                attemptCount = 0,
                blockedCount = 0,
                challengeSolved = false,
                blockedFeedback = null,
                activeHint = null,
                liveDragPartId = null,
                liveDragAxis = null,
                liveDragOffsetMm = 0f,
                tourActive = false,
                tourStepIndex = 0,
                tourCaptionZh = null,
                autoRotate = false,
                stageYawDeg = 36f,
                stagePitchDeg = 24f,
                selectedPartId = cur.assembly.parts.lastOrNull()?.id,
                statusBannerZh = "已还原合拢至标准视角。",
            )
        }
        logState("resetAssemblyView")
    }

    private fun pickSelectablePartId(cur: MortiseStudioUiState): String? {
        val sel = cur.selectedPartId
        return if (cur.challengeSession.phase == ChallengePhase.REASSEMBLY) {
            if (sel != null && sel in cur.removedParts) sel
            else cur.challengeSession.disassemblyHistory.lastOrNull { it.partId in cur.removedParts }?.partId
                ?: cur.removedParts.keys.firstOrNull()
        } else {
            if (sel != null && sel !in cur.removedParts && cur.assembly.partById(sel) != null) sel
            else cur.assembly.parts.firstOrNull { it.id !in cur.removedParts }?.id
        }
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
                "xray=${s.xrayMode} ruler=${s.showRuler} mode=${s.interactionMode.name} " +
                "tab=${s.leftTab.name} phase=${s.challengeSession.phase.name} removed=${s.removedParts.size} " +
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
                    "ruler" -> {
                        val on = intent.getBooleanExtra("enabled", true)
                        toggleRuler(on)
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
