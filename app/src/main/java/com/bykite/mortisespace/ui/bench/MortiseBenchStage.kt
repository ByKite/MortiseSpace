package com.bykite.mortisespace.ui.bench

import android.os.SystemClock
import android.util.Log
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.launch
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.bykite.mortisespace.WINDOW_CATALOG_ID
import com.bykite.mortisespace.WINDOW_WORKSHOP_ID
import com.bykite.mortisespace.audio.MortiseTactileFeedback
import com.bykite.mortisespace.audio.MortiseWoodAudioEngine
import com.bykite.mortisespace.mortisecore.ChallengePhase
import com.bykite.mortisespace.mortisecore.CreaseEdgeExtractor
import com.bykite.mortisespace.mortisecore.InterferenceEngine
import com.bykite.mortisespace.mortisecore.MortiseSoundCue
import com.bykite.mortisespace.mortisecore.PullAxis
import com.bykite.mortisespace.mortisecore.SliceAxis
import com.bykite.mortisespace.mortisecore.SpatialDragAxisMapper
import com.bykite.mortisespace.mortisecore.Vec3f
import com.bykite.mortisespace.mortisecore.WoodSpecies
import com.bykite.mortisespace.render.MortiseMeshBridge
import com.bykite.mortisespace.render.timberSurface
import com.bykite.mortisespace.render.ContactShade
import com.bykite.mortisespace.mortisecore.CornerTrial
import com.bykite.mortisespace.mortisecore.TrialDrag
import com.bykite.mortisespace.mortisecore.stageDragMetres
import com.bykite.mortisespace.BENCH_W
import com.bykite.mortisespace.BENCH_H
import com.bykite.mortisespace.BENCH_D
import com.bykite.mortisespace.mortisecore.chooseRail
import com.bykite.mortisespace.mortisecore.PinchStart
import com.bykite.mortisespace.mortisecore.trialFrame
import com.bykite.mortisespace.mortisecore.trialHandle
import com.bykite.mortisespace.render.stopMesh
import com.pico.spatial.ui.platform.LocalPhysicalLengthConverter
import com.pico.spatial.ui.platform.LengthUnit
import com.pico.spatial.ui.foundation.gesture.data.InteractionKind
import com.pico.spatial.core.ecs.DynamicShadowComponent
import com.bykite.mortisespace.state.BenchTrial
import com.bykite.mortisespace.render.ProceduralMaterialLibrary
import com.bykite.mortisespace.state.LeftTab
import com.bykite.mortisespace.state.MortiseStudioStore
import com.bykite.mortisespace.state.MortiseStudioUiState
import com.bykite.mortisespace.state.StageCameraState
import com.bykite.mortisespace.state.StageInteractionMode
import com.bykite.mortisespace.ui.theme.MortisePalette
import com.pico.spatial.core.ecs.BoundingBox
import com.pico.spatial.core.ecs.CollisionComponent
import com.pico.spatial.core.ecs.DirectionalLightComponent
import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.ecs.EnvironmentLightingSettingsComponent
import com.pico.spatial.core.ecs.HoverEffectComponent
import com.pico.spatial.core.ecs.InteractableComponent
import com.pico.spatial.core.ecs.LookAtComponent
import com.pico.spatial.core.ecs.LookAtForwardDirection
import com.pico.spatial.core.ecs.ModelComponent
import com.pico.spatial.core.ecs.ModelEntity
import com.pico.spatial.core.ecs.PointLightComponent
import com.pico.spatial.core.ecs.TransformComponent
import com.pico.spatial.core.ecs.ViewCoordinateSpace
import com.pico.spatial.core.ecs.resource.MeshModel
import com.pico.spatial.core.ecs.resource.MeshResource
import com.pico.spatial.core.ecs.resource.PhysicsMaterialResource
import com.pico.spatial.core.ecs.resource.ShapeResource
import com.pico.spatial.core.math.Color4
import com.pico.spatial.core.math.Quat
import com.pico.spatial.core.math.Vector2
import com.pico.spatial.core.math.Vector3
import com.pico.spatial.ui.design.Text
import com.pico.spatial.ui.design.windows.Toolbar
import com.pico.spatial.ui.design.windows.ToolbarDefaults
import com.pico.spatial.ui.foundation.content.SpatialView
import com.pico.spatial.ui.foundation.gesture.TargetEntity
import com.pico.spatial.ui.foundation.gesture.detectSpatialDragGesture
import com.pico.spatial.ui.foundation.gesture.detectSpatialScaleGesture
import com.pico.spatial.ui.foundation.gesture.detectSpatialTapGesture
import com.pico.spatial.ui.geometry.Offset3D
import com.pico.spatial.ui.platform.LocalAudioEffectPlayer
import com.pico.spatial.ui.platform.LocalHandControllerHaptic
import com.pico.spatial.ui.platform.containers.LocalSpatialNavigator
import com.pico.spatial.ui.platform.containers.WindowContainerScope
import kotlinx.coroutines.delay
import java.util.Locale
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

private const val TAG = "MortiseSpace"
private const val MAX_PART_SLOTS = 16
private const val STAGE_CENTER_Y = 0.012f
private const val ATTACHMENT_TOP_PLAQUE = "mortise_top_plaque"
private const val ATTACHMENT_LOCK_TAG = "mortise_lock_tag"
private const val ATTACHMENT_RULER_TAG = "mortise_ruler_tag"

private class PooledPartSlot(
    val meshResource: MeshResource,
    val capMeshResource: MeshResource,
    val creaseMeshResource: MeshResource,
    val solidEntity: ModelEntity,
    val capEntity: ModelEntity,
    val creaseEntity: ModelEntity,
    val hitProxyEntity: Entity,
    var creaseMesh: com.bykite.mortisespace.mortisecore.PartMesh? = null,
    var handle: com.bykite.mortisespace.mortisecore.PartMesh? = null,
    var rounded: com.bykite.mortisespace.mortisecore.PartMesh? = null,
    var hasBodyGeometry: Boolean = false,
    var hasCapGeometry: Boolean = false,
    var hasCreaseGeometry: Boolean = false,
)

private class PooledRulerRig(
    val root: Entity,
    val xRail: ModelEntity,
    val yRail: ModelEntity,
    val zRail: ModelEntity,
    val xMinCap: ModelEntity,
    val xMaxCap: ModelEntity,
    val yMinCap: ModelEntity,
    val yMaxCap: ModelEntity,
    val zMinCap: ModelEntity,
    val zMaxCap: ModelEntity,
)

private class BenchSceneRig(
    val lights: BenchLights,
    val halfSize: Vec3f,
    var trialScale: Float = 0f,
    val stageRoot: Entity,
    val partSlots: List<PooledPartSlot>,
    val interferenceEntity: ModelEntity,
    val contactRingEntity: ModelEntity,
    val shadeEntity: ModelEntity,
    val shadeMesh: MeshResource,
    var shade: ContactShade? = null,
    var lastShadowPose: CornerTrial? = null,
    val contactPatchEntity: ModelEntity,
    val contactPolyMeshResource: MeshResource,
    val contactPolyEntity: ModelEntity,
    val contactArrowRoot: Entity,
    val guideArrowRoot: Entity,
    val slicePlaneEntity: ModelEntity,
    val rulerRig: PooledRulerRig,
    val plinthEntity: Entity,
    val stop: ModelEntity,
    val stopInlay: ModelEntity,
    val gauge: List<ModelEntity>,
    val source: Entity,
    val topPlaqueEntity: Entity?,
    val lockTagEntity: Entity?,
    val rulerTagEntity: Entity?,
    var appliedMeshRevision: Long = -1L,
    var appliedMeshScale: Float = -1f,
    var lastPatch: com.bykite.mortisespace.mortisecore.ContactPatch? = null,
    var appliedContactTimestampMs: Long = -1L,
    var hasExactContactPolygon: Boolean = false,
)

@Composable
fun WindowContainerScope.MortiseBenchStage(modifier: Modifier = Modifier) {
    val uiState by MortiseStudioStore.state.collectAsState()
    val camState by MortiseStudioStore.cameraState.collectAsState()
    val context = LocalContext.current
    val lengths = LocalPhysicalLengthConverter.current
    val metresPerDp = lengths.dpToLength(1.dp, LengthUnit.Meters)
    val metresPerPixel = metresPerDp / lengths.density
    val navigator = LocalSpatialNavigator.current
    val haptic = runCatching { LocalHandControllerHaptic.current }.getOrNull()
    val sysAudio = runCatching { LocalAudioEffectPlayer.current }.getOrNull()

    var sceneRig by remember { mutableStateOf<BenchSceneRig?>(null) }
    var lightMode by remember { mutableStateOf(BenchLightMode.AUTO) }
    FollowRoomLight(sceneRig?.lights, lightMode)
    var animExplode by remember { mutableFloatStateOf(uiState.explodeProgress) }
    var animTickMs by remember { mutableLongStateOf(System.currentTimeMillis()) }
    var showMoreTools by remember { mutableStateOf(false) }
    val removedProgress = remember { mutableStateMapOf<String, Float>() }
    val lastKnownPullAxes = remember { mutableStateMapOf<String, PullAxis>() }
    var pendingTapPos by remember { mutableStateOf<Offset3D?>(null) }
    var lastDragEndMs by remember { mutableLongStateOf(0L) }
    var isScaling by remember { mutableStateOf(false) }

    val sceneScope = rememberCoroutineScope()
    // Open companion windows only once the handles and their collision shapes are live.
    LaunchedEffect(sceneRig) {
        if (sceneRig == null) return@LaunchedEffect
        MortiseStudioStore.registerDebugReceiver(context.applicationContext)
        delay(320L)
        runCatching {
            navigator.openWindowContainer(id = WINDOW_CATALOG_ID, tag = "catalog")
        }.onFailure {
            Log.e(TAG, "openWindowContainer(catalog) warning: ${it.message}")
        }
        delay(220L)
        runCatching {
            navigator.openWindowContainer(id = WINDOW_WORKSHOP_ID, tag = "workshop")
        }.onFailure {
            Log.e(TAG, "openWindowContainer(workshop) warning: ${it.message}")
        }
        MortiseStudioStore.logState("startup_3window_ready")
    }

    // 15-second 6-beat causal Guided Tour ("拔不出来的木头" -> 见榫 -> 黄铜解扣 -> 鲁班折痕 -> 燕尾剖切)
    LaunchedEffect(uiState.tourActive) {
        if (!uiState.tourActive) return@LaunchedEffect
        if (MortiseStudioStore.state.value.tourStepIndex != 0) return@LaunchedEffect
        MortiseStudioStore.applyTourStep(1) // 0.0s: Zongjiao blocked + Dark-Lock X-ray + exact contact polygon
        delay(3000L)
        MortiseStudioStore.applyTourStep(2) // 3.0s: 3D Jade guide arrow on brass key
        delay(2500L)
        MortiseStudioStore.applyTourStep(3) // 5.5s: Extract rail_z (+Z) with brass chime
        delay(2000L)
        MortiseStudioStore.applyTourStep(4) // 7.5s: Extract rail_x (+X) -> unlocked!
        delay(2000L)
        MortiseStudioStore.applyTourStep(5) // 9.5s: Luban Lock 6 exploded + clean crease X-ray + 3D mm ruler
        delay(2700L)
        MortiseStudioStore.applyTourStep(6) // 12.2s: Half-Blind Dovetail Live Z Cross-Section + end-grain cap
        delay(2800L)
        MortiseStudioStore.stopQuickTour("15 秒导览完毕：拖动任意木件亲手试抽，或滑动剖切面直看内部榫卯结构。")
    }

    // Smooth animation driver (~60 Hz when animating, ~10 Hz idle)
    LaunchedEffect(Unit) {
        var lastFrameMs = System.currentTimeMillis()
        var lastJointId = MortiseStudioStore.state.value.jointType.id
        var prevRemoved = MortiseStudioStore.state.value.removedParts
        while (true) {
            val now = System.currentTimeMillis()
            val dtSec = ((now - lastFrameMs).coerceIn(1L, 80L)) / 1000f
            lastFrameMs = now

            val cur = MortiseStudioStore.state.value
            val cam = MortiseStudioStore.cameraState.value
            if (cur.jointType.id != lastJointId || cur.trial != null && removedProgress.isNotEmpty()) {
                removedProgress.clear()
                lastKnownPullAxes.clear()
                lastJointId = cur.jointType.id
            }

            // Fix B4: detect newly re-inserted part and record exact pull direction for smooth return animation
            if (cur.challengeSession.phase == ChallengePhase.REASSEMBLY ||
                cur.challengeSession.phase == ChallengePhase.MASTER_COMPLETE
            ) {
                for ((k, prevAxis) in prevRemoved) {
                    if (k !in cur.removedParts) {
                        val validPull = cur.constraintGraph.legalAxes(k, cur.removedParts.keys)
                        val chosenAxis = if (prevAxis in validPull) prevAxis else validPull.firstOrNull() ?: prevAxis
                        lastKnownPullAxes[k] = chosenAxis
                    }
                }
            }
            prevRemoved = cur.removedParts

            val targetExplode = cur.explodeProgress
            val explodeDiff = targetExplode - animExplode
            val explodeMoving = abs(explodeDiff) > 0.002f
            if (explodeMoving) {
                animExplode += explodeDiff * (dtSec * 10f).coerceAtMost(1f)
            } else if (animExplode != targetExplode) {
                animExplode = targetExplode
            }

            var slideMoving = false
            for ((k, axis) in cur.removedParts) {
                lastKnownPullAxes[k] = axis
                val p = removedProgress[k] ?: 0f
                if (p < 0.998f) {
                    removedProgress[k] = (p + dtSec * 3.4f).coerceAtMost(1f)
                    slideMoving = true
                }
            }
            val returningKeys = removedProgress.keys.filter { it !in cur.removedParts }
            for (k in returningKeys) {
                if (cur.challengeSession.phase == ChallengePhase.REASSEMBLY ||
                    cur.challengeSession.phase == ChallengePhase.MASTER_COMPLETE
                ) {
                    val p = removedProgress[k] ?: 0f
                    val nextP = (p - dtSec * 3.8f).coerceAtLeast(0f)
                    if (nextP > 0.002f) {
                        removedProgress[k] = nextP
                        slideMoving = true
                    } else {
                        removedProgress.remove(k)
                        lastKnownPullAxes.remove(k)
                    }
                } else {
                    removedProgress.remove(k)
                    lastKnownPullAxes.remove(k)
                }
            }

            if (cam.autoRotate) {
                MortiseStudioStore.nudgeStageAngles(deltaYaw = dtSec * 14f, deltaPitch = 0f)
            }

            val blockedActive = cur.blockedFeedback != null
            val hintActive = cur.activeHint != null
            val dragActive = cur.liveDragPartId != null
            if (explodeMoving || slideMoving || cam.autoRotate || blockedActive || hintActive || dragActive) {
                animTickMs = now
                delay(16L)
            } else {
                delay(90L)
            }
        }
    }

    Box(modifier = modifier.fillMaxSize()) {
        SpatialView(
            modifier = Modifier
                .fillMaxSize()
                // 1. Unified Spatial Drag: drag wooden part = continuous constrained rail pull; drag background = orbit!
                .pointerInput(uiState.trial != null, uiState.meshRevision, isScaling, metresPerPixel) {
                    var grip: TrialDrag? = null
                    var cumX = 0f
                    var cumY = 0f
                    var cumZ = 0f
                    var pullingPart = false
                    var dragPartId: String? = null
                    var lockedAxis: PullAxis? = null
                    var dragCommitted = false
                    var lastRatchetMm = 0f

                    var firstDelta = false
                    var downRail: String? = null
                    var pinchHand = Float.NaN
                    var opening = PinchStart()
                    fun grab(id: String, kind: InteractionKind, trial: Boolean) {
                        pullingPart = true
                        dragPartId = id
                        grip = if (!trial) null else TrialDrag(
                            if (id == "rail_x") PullAxis.POS_X else PullAxis.POS_Z,
                            kind == InteractionKind.Pointer || kind == InteractionKind.GazePinch ||
                                kind == InteractionKind.RayBasedPinch
                        )
                        MortiseStudioStore.selectPart(id)
                        MortiseTactileFeedback.onPickPart(haptic, if (trial) null else sysAudio)
                    }

                    detectSpatialDragGesture(
                        context = context,
                        onDragStart = { _, startVal ->
                            if (isScaling || sceneRig == null) return@detectSpatialDragGesture
                            cumX = 0f; cumY = 0f; cumZ = 0f
                            lockedAxis = null
                            dragCommitted = false
                            lastRatchetMm = 0f
                            val st = MortiseStudioStore.state.value
                            if (st.tourActive) MortiseStudioStore.stopQuickTour()
                            pullingPart = false
                            dragPartId = null
                            grip = null
                            pinchHand = (startVal.inputDevicePose?.rawPosition?.x ?: Float.NaN) / size.width
                            opening = PinchStart()
                            firstDelta = st.trial != null && st.interactionMode == StageInteractionMode.DIRECT_PULL
                            if (st.interactionMode == StageInteractionMode.DIRECT_PULL) {
                                downRail = resolveHitPartId(startVal.targetEntity, st)
                                if (!firstDelta || startVal.interactionKind != InteractionKind.GazePinch) {
                                    downRail?.let { grab(it, startVal.interactionKind, st.trial != null) }
                                }
                            }
                        },
                        onDrag = { drag ->
                            if (isScaling || sceneRig == null) return@detectSpatialDragGesture
                            val st = MortiseStudioStore.state.value
                            val cam = MortiseStudioStore.cameraState.value
                            val pixels = drag.dragAmount
                            var motion = stageDragMetres(pixels.x, pixels.y, pixels.z, metresPerPixel)
                            if (!motion.isFinite()) return@detectSpatialDragGesture
                            // Decide once, before any feedback or displacement. Keep this grip through reversal.
                            if (firstDelta) {
                                if (!pullingPart && st.trial != null) {
                                    val hit = resolveHitPartId(drag.targetEntity, st) ?: downRail
                                    val id = if (drag.interactionKind == InteractionKind.GazePinch) {
                                        val hand = pinchHand
                                        val wait = opening.waiting(motion, SystemClock.uptimeMillis())
                                        motion = opening.motion
                                        val candidate = chooseRail(hit, hand, motion.x, motion.y,
                                            cam.yawDeg, cam.pitchDeg, st.trial.pose)
                                        if (wait && candidate == hit && (hit == null ||
                                                (hit == "rail_x") != (hand > .5f))) return@detectSpatialDragGesture
                                        candidate
                                    } else hit
                                    id?.let { grab(it, drag.interactionKind, true) }
                                }
                                firstDelta = false
                            }
                            // An unclaimed pinch must not spin the trial while the gaze ray catches up.
                            if (!pullingPart && st.trial != null && st.interactionMode == StageInteractionMode.DIRECT_PULL &&
                                drag.interactionKind == InteractionKind.GazePinch) return@detectSpatialDragGesture
                            if (!pullingPart || st.interactionMode == StageInteractionMode.ORBIT) {
                                MortiseStudioStore.toggleAutoRotate(false)
                                MortiseStudioStore.nudgeStageAngles(
                                    deltaYaw = motion.x * 185f,
                                    deltaPitch = motion.y * 145f,
                                )
                            } else if (!dragCommitted) {
                                val targetId = dragPartId ?: st.selectedPartId ?: return@detectSpatialDragGesture
                                cumX += motion.x
                                cumY += motion.y
                                cumZ += motion.z
                                val scale = MortiseMeshBridge.displayScaleFor(st.assembly.boundsMm, cam.userScale)
                                if (st.trial != null) {
                                    val hand = grip ?: return@detectSpatialDragGesture
                                    val amount = hand.travel(motion.x, motion.y, motion.z,
                                        cam.yawDeg, cam.pitchDeg, sceneRig?.trialScale ?: scale)
                                    if (amount == 0f) return@detectSpatialDragGesture
                                    val position = if (targetId == "rail_x") st.trial.pose.x else st.trial.pose.z
                                    val blocked = MortiseStudioStore.moveTrial(targetId, position + amount)
                                    val current = MortiseStudioStore.state.value.trial ?: return@detectSpatialDragGesture
                                    val atWall = targetId == "rail_z" && current.atStop
                                    if (hand.pulse(blocked || atWall || current.cleared && !st.trial.cleared, SystemClock.uptimeMillis())) {
                                        if (blocked) MortiseTactileFeedback.onBlockedThud(haptic, null)
                                        else MortiseTactileFeedback.onExtractOrSnap(haptic, null)
                                    }
                                    return@detectSpatialDragGesture
                                }
                                val rail = SpatialDragAxisMapper.projectContinuousRailDrag(
                                    dragXMeters = cumX,
                                    dragYMeters = cumY,
                                    dragZMeters = cumZ,
                                    stageYawDeg = cam.yawDeg,
                                    stagePitchDeg = cam.pitchDeg,
                                    displayScaleMetersPerMm = scale,
                                    lockedAxis = lockedAxis,
                                    minDragMeters = 0.009f,
                                    minAlignment = 0.72f,
                                    minAxisMargin = 0.14f,
                                ) ?: return@detectSpatialDragGesture

                                lockedAxis = rail.axis
                                val part = st.assembly.partById(targetId) ?: return@detectSpatialDragGesture
                                val dispMm = rail.axialDisplacementMm.coerceAtLeast(0f)

                                if (st.challengeSession.phase == ChallengePhase.REASSEMBLY) {
                                    val detachMm = (part.explodeDistanceMm * 1.15f).coerceAtLeast(24f)
                                    val clamped = dispMm.coerceIn(0f, detachMm * 0.75f)
                                    MortiseStudioStore.setLiveDragPreview(targetId, rail.axis, clamped, detachMm, false)
                                    if (abs(clamped - lastRatchetMm) >= 6f) {
                                        lastRatchetMm = clamped
                                        MortiseWoodAudioEngine.play(MortiseSoundCue.SLIDE_GRAIN)
                                        MortiseTactileFeedback.onSlideRatchet(haptic)
                                    }
                                    if (dispMm >= detachMm * 0.50f) {
                                        dragCommitted = true
                                        MortiseStudioStore.setLiveDragPreview(null, null, 0f)
                                        MortiseStudioStore.attemptReassemble(targetId, rail.axis)
                                        val after = MortiseStudioStore.state.value
                                        if (after.blockedFeedback != null) {
                                            MortiseTactileFeedback.onBlockedThud(haptic, sysAudio)
                                        } else {
                                            MortiseTactileFeedback.onExtractOrSnap(haptic, sysAudio)
                                        }
                                    }
                                } else {
                                    val others = st.assembly.parts.filter { it.id != targetId && it.id !in st.removedParts }
                                    val sweep = InterferenceEngine.checkAxialSweep(part, others, rail.axis)
                                    if (sweep.canPullOut) {
                                        val detachMm = InterferenceEngine.computeDetachDistanceMm(part, others, rail.axis)
                                            .coerceAtLeast(24f)
                                        val clamped = dispMm.coerceIn(0f, detachMm)
                                        MortiseStudioStore.setLiveDragPreview(targetId, rail.axis, clamped, detachMm, false)
                                        if (abs(clamped - lastRatchetMm) >= 6.5f) {
                                            lastRatchetMm = clamped
                                            MortiseWoodAudioEngine.play(MortiseSoundCue.SLIDE_GRAIN)
                                            MortiseTactileFeedback.onSlideRatchet(haptic)
                                        }
                                        if (dispMm >= detachMm * 0.62f) {
                                            dragCommitted = true
                                            MortiseStudioStore.setLiveDragPreview(null, null, 0f)
                                            MortiseStudioStore.attemptPull(targetId, rail.axis)
                                            MortiseTactileFeedback.onExtractOrSnap(haptic, sysAudio)
                                        }
                                    } else {
                                        val maxPlay = sweep.freeTravelMm.coerceAtLeast(0f)
                                        val clamped = dispMm.coerceIn(0f, maxPlay)
                                        MortiseStudioStore.setLiveDragPreview(targetId, rail.axis, clamped, maxPlay, true)
                                        if (dispMm >= maxPlay + 8.5f) {
                                            dragCommitted = true
                                            MortiseStudioStore.setLiveDragPreview(null, null, 0f)
                                            MortiseStudioStore.attemptPull(targetId, rail.axis)
                                            MortiseTactileFeedback.onBlockedThud(haptic, sysAudio)
                                        }
                                    }
                                }
                            }
                        },
                        onDragEnd = {
                            lastDragEndMs = SystemClock.uptimeMillis()
                            val st = MortiseStudioStore.state.value
                            val axis = lockedAxis
                            val targetId = dragPartId
                            if (pullingPart && !dragCommitted && axis != null && targetId != null) {
                                val offset = st.liveDragOffsetMm
                                val maxT = st.liveDragMaxTravelMm
                                MortiseStudioStore.setLiveDragPreview(null, null, 0f)
                                if (st.liveDragIsBlockedRail && sqrt(cumX * cumX + cumY * cumY + cumZ * cumZ) >= 0.018f) {
                                    MortiseStudioStore.attemptPull(targetId, axis)
                                    MortiseTactileFeedback.onBlockedThud(haptic, sysAudio)
                                } else if (!st.liveDragIsBlockedRail && maxT > 1f && offset >= maxT * 0.36f) {
                                    if (st.challengeSession.phase == ChallengePhase.REASSEMBLY) {
                                        MortiseStudioStore.attemptReassemble(targetId, axis)
                                    } else {
                                        MortiseStudioStore.attemptPull(targetId, axis)
                                    }
                                    val after = MortiseStudioStore.state.value
                                    if (after.blockedFeedback != null) {
                                        MortiseTactileFeedback.onBlockedThud(haptic, sysAudio)
                                    } else {
                                        MortiseTactileFeedback.onExtractOrSnap(haptic, sysAudio)
                                    }
                                }
                            } else {
                                MortiseStudioStore.setLiveDragPreview(null, null, 0f)
                            }
                            pullingPart = false
                            dragPartId = null
                            grip = null
                            lockedAxis = null
                        },
                        onDragCancel = {
                            lastDragEndMs = SystemClock.uptimeMillis()
                            MortiseStudioStore.setLiveDragPreview(null, null, 0f)
                            pullingPart = false
                            dragPartId = null
                            grip = null
                            lockedAxis = null
                        },
                    )
                }
                // 2. Native Spatial Pinch Scale (0.65x..1.85x)
                .pointerInput(Unit) {
                    detectSpatialScaleGesture(
                        context = context,
                        targetedToEntity = TargetEntity.any(),
                        onScaleStart = {
                            isScaling = true
                            val st = MortiseStudioStore.state.value
                            if (st.tourActive) MortiseStudioStore.stopQuickTour()
                        },
                        onScale = { scaleValue ->
                            MortiseStudioStore.adjustUserScale(scaleValue.scaleValue)
                        },
                        onScaleEnd = {
                            isScaling = false
                            MortiseStudioStore.setUserScale(MortiseStudioStore.cameraState.value.userScale)
                            lastDragEndMs = SystemClock.uptimeMillis()
                        },
                    )
                }
                // 3. Spatial Tap Part Picking
                .pointerInput(Unit) {
                    detectSpatialTapGesture(context = context) { tap ->
                        if (isScaling || SystemClock.uptimeMillis() - lastDragEndMs < 200L) return@detectSpatialTapGesture
                        val st = MortiseStudioStore.state.value
                        if (st.tourActive) MortiseStudioStore.stopQuickTour()
                        val directHit = resolveHitPartId(tap.targetEntity, st)
                        if (directHit != null) {
                            MortiseStudioStore.selectPart(directHit)
                            MortiseTactileFeedback.onPickPart(haptic, if (st.trial == null) sysAudio else null)
                        } else {
                            if (st.trial == null) pendingTapPos = tap.position
                        }
                    }
                },
            initial = { content, attachments -> sceneScope.launch {
                // Let the host process focus events between SDK uploads on the UI thread.
                delay(1)
                ProceduralMaterialLibrary.ensureInitialized(context)
                delay(1)

                // Let the spatial environment provide most of the fill. Keep a grazing light on the bevels.
                val envEntity = Entity().apply {
                    setName("env_light")
                    components.set(EnvironmentLightingSettingsComponent(1.22f))
                }
                content.addEntity(envEntity)

                val keyLight = Entity().apply {
                    setName("key_light")
                    components.set(
                        TransformComponent(
                            Vector3(0.58f, 0.74f, 0.68f),
                            quatFromYawPitchDeg(32f, -36f),
                            Vector3.ONE,
                        )
                    )
                    components.set(DirectionalLightComponent(Color4(1.0f, 0.95f, 0.90f, 1.0f), 2.74f, true))
                }
                content.addEntity(keyLight)

                val fillLight = Entity().apply {
                    setName("fill_light")
                    components.set(
                        TransformComponent(
                            Vector3(-0.68f, 0.34f, 0.48f),
                            quatFromYawPitchDeg(-52f, -18f),
                            Vector3.ONE,
                        )
                    )
                    components.set(DirectionalLightComponent(Color4(0.84f, 0.91f, 1.0f, 1.0f), .75f, false))
                }
                content.addEntity(fillLight)

                val rimLight = Entity().apply {
                    setName("rim_light")
                    components.set(
                        TransformComponent(
                            Vector3(-.42f, .39f, .19f),
                            Quat.identity(),
                            Vector3.ONE,
                        )
                    )
                    components.set(PointLightComponent(Color4(1.0f, 0.93f, 0.79f, 1.0f), 1.16f, 1.65f))
                }
                content.addEntity(rimLight)

                // Dark charred walnut + brushed brass inlay craft plinth (scaled cleanly under hero wood)
                val plinthGroup = Entity().apply {
                    setName("craft_plinth")
                    components.set(TransformComponent(Vector3(0f, -0.275f, 0f), Quat.identity(), Vector3.ONE))
                }
                val plinthWoodMesh = MeshResource.createCylinder(0.018f, 0.285f).apply { toGlobal() }
                val plinthWoodEntity = ModelEntity(plinthWoodMesh, ProceduralMaterialLibrary.plinthWoodMaterial).apply {
                    setName("plinth_disc")
                    components.set(TransformComponent(Vector3(0f, 0.002f, 0f), Quat.identity(), Vector3.ONE))
                }
                val plinthRimMesh = MeshResource.createCylinder(0.011f, 0.298f).apply { toGlobal() }
                val plinthRimEntity = ModelEntity(plinthRimMesh, ProceduralMaterialLibrary.plinthBrassRingMaterial).apply {
                    setName("plinth_brass_rim")
                    components.set(TransformComponent(Vector3(0f, -0.002f, 0f), Quat.identity(), Vector3.ONE))
                }
                plinthGroup.addChild(plinthWoodEntity)
                plinthGroup.addChild(plinthRimEntity)
                content.addEntity(plinthGroup)

                // Pooled global shapes & physics material (zero native leak across 30-min soak)
                val unitBoxShape = ShapeResource.createBox(Vector3(1f, 1f, 1f)).apply { toGlobal() }
                val backdropBoxShape = ShapeResource.createBox(Vector3(0.92f, 0.92f, 0.02f)).apply { toGlobal() }
                val sharedPhysMat = PhysicsMaterialResource().apply { toGlobal() }

                // Rear empty-space orbit catcher (behind wood so front rays always hit part_hit_* first)
                val interactionBackdrop = Entity().apply {
                    setName("stage_interaction_backdrop")
                    components.set(TransformComponent(Vector3(0f, STAGE_CENTER_Y, -0.40f), Quat.identity(), Vector3.ONE))
                    components.set(InteractableComponent())
                    components.set(CollisionComponent(collisionShape = listOf(backdropBoxShape), physicsMaterial = sharedPhysMat))
                }
                content.addEntity(interactionBackdrop)

                // Stage root hosting pooled timber parts, cross-section caps, crease tubes, hit proxies & spatial audio anchor
                val stageRoot = Entity().apply {
                    setName("mortise_stage_root")
                    components.set(TransformComponent(Vector3(0f, STAGE_CENTER_Y, 0f), Quat.identity(), Vector3.ONE))
                }
                content.addEntity(stageRoot)
                val source = Entity().apply {
                    components.set(TransformComponent(Vector3.ZERO, Quat.identity(), Vector3.ONE))
                }
                stageRoot.addChild(source)
                MortiseWoodAudioEngine.bindSpatialAnchorEntity(source)

                val placeholder = createPlaceholderMeshModel()
                val slots = List(MAX_PART_SLOTS) { idx ->
                    delay(1)
                    val meshRes = MeshResource.createWithMeshModel(
                        placeholder.first,
                        placeholder.second,
                        "mortise_part_slot_$idx",
                    ).apply { toGlobal() }

                    val capMeshRes = MeshResource.createWithMeshModel(
                        placeholder.first,
                        placeholder.second,
                        "mortise_cap_slot_$idx",
                    ).apply { toGlobal() }

                    val creaseMeshRes = MeshResource.createWithMeshModel(
                        placeholder.first,
                        placeholder.second,
                        "mortise_crease_slot_$idx",
                    ).apply { toGlobal() }

                    val solid = ModelEntity(
                        meshRes,
                        ProceduralMaterialLibrary.materialFor(
                            species = WoodSpecies.BLACK_WALNUT,
                            xrayMode = false,
                            isSelected = false,
                            isBlockedTarget = false,
                        ),
                    ).apply {
                        setName("part_solid_$idx")
                        enabled = false
                        components.set(TransformComponent(Vector3.ZERO, Quat.identity(), Vector3.ONE))
                    }

                    val cap = ModelEntity(
                        capMeshRes,
                        ProceduralMaterialLibrary.sectionCapMaterialFor(WoodSpecies.BLACK_WALNUT),
                    ).apply {
                        setName("part_cap_$idx")
                        enabled = false
                        components.set(TransformComponent(Vector3.ZERO, Quat.identity(), Vector3.ONE))
                    }

                    val crease = ModelEntity(
                        creaseMeshRes,
                        ProceduralMaterialLibrary.creaseLineDefaultMaterial,
                    ).apply {
                        setName("part_crease_$idx")
                        enabled = false
                        components.set(TransformComponent(Vector3.ZERO, Quat.identity(), Vector3.ONE))
                    }

                    val hitProxy = Entity().apply {
                        setName("part_hit_$idx")
                        enabled = false
                        components.set(TransformComponent(Vector3.ZERO, Quat.identity(), Vector3(0.05f, 0.05f, 0.05f)))
                        components.set(InteractableComponent())
                        components.set(HoverEffectComponent())
                        components.set(CollisionComponent(collisionShape = listOf(unitBoxShape), physicsMaterial = sharedPhysMat))
                    }

                    solid.components.set(DynamicShadowComponent(true, true, false))
                    cap.components.set(DynamicShadowComponent(true, true, false))
                    stageRoot.addChild(solid)
                    stageRoot.addChild(cap)
                    stageRoot.addChild(crease)
                    stageRoot.addChild(hitProxy)
                    PooledPartSlot(meshRes, capMeshRes, creaseMeshRes, solid, cap, crease, hitProxy)
                }

                val unitBoxMesh = MeshResource.createBox(Vector3(1f, 1f, 1f)).apply { toGlobal() }
                val interferenceEntity = ModelEntity(
                    unitBoxMesh,
                    ProceduralMaterialLibrary.interferenceBoxMaterial,
                ).apply {
                    setName("interference_highlight")
                    enabled = false
                    components.set(TransformComponent(Vector3.ZERO, Quat.identity(), Vector3.ONE))
                }
                stageRoot.addChild(interferenceEntity)

                val shadeMesh = MeshResource.createWithMeshModel(
                    placeholder.first, placeholder.second, "corner_contact_ambient"
                ).apply { toGlobal() }
                val shadeEntity = ModelEntity(shadeMesh, ProceduralMaterialLibrary.shadeMaterial).apply {
                    enabled = false
                    components.set(TransformComponent(Vector3.ZERO, Quat.identity(), Vector3.ONE))
                }
                stageRoot.addChild(shadeEntity)
                // Exact Clipped Vermilion Contact Polygon (pooled once)
                val contactPolyMeshRes = MeshResource.createWithMeshModel(
                    placeholder.first,
                    placeholder.second,
                    "contact_poly_global",
                ).apply { toGlobal() }
                val contactPolyEntity = ModelEntity(
                    contactPolyMeshRes,
                    ProceduralMaterialLibrary.contactPatchMaterial,
                ).apply {
                    setName("contact_poly_highlight")
                    enabled = false
                    components.set(TransformComponent(Vector3.ZERO, Quat.identity(), Vector3.ONE))
                }
                stageRoot.addChild(contactPolyEntity)

                // Crisp Cinnabar Contact Ring + Fallback Patch
                delay(1)
                val ringData = MortiseMeshBridge.createContactRingMeshModel()
                val contactRingMesh = MeshResource.createWithMeshModel(
                    ringData.first,
                    ringData.second,
                    "contact_ring_global",
                ).apply { toGlobal() }
                val contactRingEntity = ModelEntity(
                    contactRingMesh,
                    ProceduralMaterialLibrary.contactRingMaterial,
                ).apply {
                    setName("contact_ring_highlight")
                    enabled = false
                    components.set(TransformComponent(Vector3.ZERO, Quat.identity(), Vector3.ONE))
                }
                stageRoot.addChild(contactRingEntity)

                val patchData = MortiseMeshBridge.createContactPatchMeshModel()
                val contactPatchMesh = MeshResource.createWithMeshModel(
                    patchData.first,
                    patchData.second,
                    "contact_patch_global",
                ).apply { toGlobal() }
                val contactPatchEntity = ModelEntity(
                    contactPatchMesh,
                    ProceduralMaterialLibrary.contactPatchMaterial,
                ).apply {
                    setName("contact_patch_highlight")
                    enabled = false
                    components.set(TransformComponent(Vector3.ZERO, Quat.identity(), Vector3.ONE))
                }
                stageRoot.addChild(contactPatchEntity)

                // 3D Cinnabar Contact Normal Arrow (points along contactNormal from exact jam centroid)
                val contactArrowRoot = Entity().apply {
                    setName("contact_normal_arrow")
                    enabled = false
                    components.set(TransformComponent(Vector3.ZERO, Quat.identity(), Vector3.ONE))
                }
                val cShaftMesh = MeshResource.createCylinder(0.056f, 0.0055f).apply { toGlobal() }
                val cHeadMesh = MeshResource.createCone(0.028f, 0.015f).apply { toGlobal() }
                contactArrowRoot.addChild(
                    ModelEntity(cShaftMesh, ProceduralMaterialLibrary.contactArrowMaterial).apply {
                        setName("contact_arrow_shaft")
                        components.set(TransformComponent(Vector3(0f, 0.028f, 0f), Quat.identity(), Vector3.ONE))
                    }
                )
                contactArrowRoot.addChild(
                    ModelEntity(cHeadMesh, ProceduralMaterialLibrary.contactArrowMaterial).apply {
                        setName("contact_arrow_head")
                        components.set(TransformComponent(Vector3(0f, 0.068f, 0f), Quat.identity(), Vector3.ONE))
                    }
                )
                stageRoot.addChild(contactArrowRoot)

                // 3D Spatial Jade Guide Arrow (local +Y; rotated to PullAxis on Hint)
                val guideArrowRoot = Entity().apply {
                    setName("guide_arrow_root")
                    enabled = false
                    components.set(TransformComponent(Vector3.ZERO, Quat.identity(), Vector3.ONE))
                }
                val shaftMesh = MeshResource.createCylinder(0.088f, 0.009f).apply { toGlobal() }
                val headMesh = MeshResource.createCone(0.046f, 0.024f).apply { toGlobal() }
                guideArrowRoot.addChild(
                    ModelEntity(shaftMesh, ProceduralMaterialLibrary.guideArrowMaterial).apply {
                        setName("guide_arrow_shaft")
                        components.set(TransformComponent(Vector3(0f, 0.044f, 0f), Quat.identity(), Vector3.ONE))
                    }
                )
                guideArrowRoot.addChild(
                    ModelEntity(headMesh, ProceduralMaterialLibrary.guideArrowMaterial).apply {
                        setName("guide_arrow_head")
                        components.set(TransformComponent(Vector3(0f, 0.106f, 0f), Quat.identity(), Vector3.ONE))
                    }
                )
                stageRoot.addChild(guideArrowRoot)

                // 3D Translucent Jade Slice Plane Guide Frame
                val slicePlaneEntity = ModelEntity(
                    unitBoxMesh,
                    ProceduralMaterialLibrary.slicePlaneFrameMaterial,
                ).apply {
                    setName("slice_plane_guide")
                    enabled = false
                    components.set(TransformComponent(Vector3.ZERO, Quat.identity(), Vector3(0.50f, 0.50f, 0.002f)))
                }
                stageRoot.addChild(slicePlaneEntity)

                // 3D Real-Time Millimeter Outer Caliper Ruler Rig
                delay(1)
                val rulerRoot = Entity().apply {
                    setName("mm_ruler_root")
                    components.set(TransformComponent(Vector3.ZERO, Quat.identity(), Vector3.ONE))
                }
                fun rulerPart(name: String, isTick: Boolean): ModelEntity = ModelEntity(
                    unitBoxMesh,
                    if (isTick) ProceduralMaterialLibrary.rulerTickMaterial else ProceduralMaterialLibrary.rulerRailMaterial,
                ).apply {
                    setName(name)
                    components.set(TransformComponent(Vector3.ZERO, Quat.identity(), Vector3(0.004f, 0.004f, 0.004f)))
                }
                val rulerRig = PooledRulerRig(
                    root = rulerRoot,
                    xRail = rulerPart("ruler_x_rail", false),
                    yRail = rulerPart("ruler_y_rail", false),
                    zRail = rulerPart("ruler_z_rail", false),
                    xMinCap = rulerPart("ruler_x_min", true),
                    xMaxCap = rulerPart("ruler_x_max", true),
                    yMinCap = rulerPart("ruler_y_min", true),
                    yMaxCap = rulerPart("ruler_y_max", true),
                    zMinCap = rulerPart("ruler_z_min", true),
                    zMaxCap = rulerPart("ruler_z_max", true),
                )
                listOf(
                    rulerRig.xRail, rulerRig.yRail, rulerRig.zRail,
                    rulerRig.xMinCap, rulerRig.xMaxCap,
                    rulerRig.yMinCap, rulerRig.yMaxCap,
                    rulerRig.zMinCap, rulerRig.zMaxCap,
                ).forEach { rulerRoot.addChild(it) }
                stageRoot.addChild(rulerRoot)

                // 3 Floating 3D AttachmentPanels (Top Curator Plaque + 3D Anchored Causal Lock Callout + 3D Ruler Tag)
                delay(1)
                val topPlaque = attachments.entity(ATTACHMENT_TOP_PLAQUE)?.apply {
                    setName(ATTACHMENT_TOP_PLAQUE)
                    components[TransformComponent::class.java]?.apply {
                        setPosition(Vector3(0f, 0.365f, 0.14f))
                        setScaleVector(Vector3(1.25f, 1.25f, 1.25f))
                    }
                    content.addEntity(this)
                }

                val lockTag = attachments.entity(ATTACHMENT_LOCK_TAG)?.apply {
                    setName(ATTACHMENT_LOCK_TAG)
                    enabled = false
                    components[TransformComponent::class.java]?.apply {
                        setPosition(Vector3(0f, 0.16f, 0.24f))
                        setScaleVector(Vector3(1.12f, 1.12f, 1.12f))
                    }
                    runCatching {
                        components.set(
                            LookAtComponent().apply {
                                alignLocalUpToWorldUp = true
                                lookAtForwardDirection = LookAtForwardDirection.POSITIVE_Z
                                setViewerAsTarget()
                            }
                        )
                    }
                    content.addEntity(this)
                }

                val rulerTag = attachments.entity(ATTACHMENT_RULER_TAG)?.apply {
                    setName(ATTACHMENT_RULER_TAG)
                    enabled = false
                    components[TransformComponent::class.java]?.apply {
                        setPosition(Vector3(0.24f, -0.22f, 0.24f))
                        setScaleVector(Vector3(1.05f, 1.05f, 1.05f))
                    }
                    runCatching {
                        components.set(
                            LookAtComponent().apply {
                                alignLocalUpToWorldUp = true
                                lookAtForwardDirection = LookAtForwardDirection.POSITIVE_Z
                                setViewerAsTarget()
                            }
                        )
                    }
                    content.addEntity(this)
                }

                fun fixture(inlay: Boolean): ModelEntity {
                    val (model,bounds) = MortiseMeshBridge.toMeshModelAndBounds(stopMesh(inlay), .001f)
                    val mesh = MeshResource.createWithMeshModel(model,bounds,"stop_$inlay").apply { toGlobal() }
                    val material = if (inlay) ProceduralMaterialLibrary.materialFor(
                        WoodSpecies.BLACK_WALNUT, false, false, false
                    ) else ProceduralMaterialLibrary.stopBrass
                    return ModelEntity(mesh,material).apply {
                        components.set(DynamicShadowComponent(true,true,false))
                    }
                }
                val stop = fixture(false)
                val stopInlay = fixture(true)
                val gauge = List(8) { i -> ModelEntity(unitBoxMesh, if (i == 0)
                    ProceduralMaterialLibrary.plinthWoodMaterial else ProceduralMaterialLibrary.stopBrass) }
                for (item in listOf(stop, stopInlay) + gauge) {
                    item.components.set(TransformComponent(Vector3.ZERO, Quat.identity(), Vector3.ONE))
                    stageRoot.addChild(item)
                }
                delay(1)
                val rig = BenchSceneRig(
                    lights = BenchLights(envEntity, keyLight, fillLight, rimLight),
                    halfSize = Vec3f(BENCH_W.value,BENCH_H.value,BENCH_D.value) * (.49f*metresPerDp),
                    shadeEntity = shadeEntity, shadeMesh = shadeMesh,
                    stop = stop, stopInlay = stopInlay, gauge = gauge, source = source,
                    stageRoot = stageRoot,
                    partSlots = slots,
                    interferenceEntity = interferenceEntity,
                    contactRingEntity = contactRingEntity,
                    contactPatchEntity = contactPatchEntity,
                    contactPolyMeshResource = contactPolyMeshRes,
                    contactPolyEntity = contactPolyEntity,
                    contactArrowRoot = contactArrowRoot,
                    guideArrowRoot = guideArrowRoot,
                    slicePlaneEntity = slicePlaneEntity,
                    rulerRig = rulerRig,
                    plinthEntity = plinthGroup,
                    topPlaqueEntity = topPlaque,
                    lockTagEntity = lockTag,
                    rulerTagEntity = rulerTag,
                )
                syncRigToState(
                    rig = rig,
                    state = MortiseStudioStore.state.value,
                    cam = MortiseStudioStore.cameraState.value,
                    animExplode = animExplode,
                    removedProgress = removedProgress,
                    lastKnownPullAxes = lastKnownPullAxes,
                    nowMs = System.currentTimeMillis(),
                )
                sceneRig = rig
                Log.e(TAG, "SpatialView v3.0 initialized: PBR 2.0 + end-grain caps + crease tubes + 3D LookAt callouts")
            } },
            update = { content, _ ->
                val rig = sceneRig ?: return@SpatialView

                val tap = pendingTapPos
                if (tap != null) {
                    pendingTapPos = null
                    runCatching {
                        val tx = rig.stageRoot.components[TransformComponent::class.java]
                        if (tx != null) {
                            val localScene = content.convertPosition(
                                Vector3(tap.x, tap.y, tap.z),
                                ViewCoordinateSpace.Global,
                                content.localSpatialCoordinateSpace,
                            )
                            val rel = Vector3(
                                localScene.x - tx.position.x,
                                localScene.y - tx.position.y,
                                localScene.z - tx.position.z,
                            )
                            val unrot = tx.quaternion.normalize().conjugate().rotateVector(rel)
                            val scale = MortiseMeshBridge.displayScaleFor(uiState.assembly.boundsMm, camState.userScale)
                            if (scale > 1e-6f) {
                                val ptMm = Vec3f(unrot.x / scale, unrot.y / scale, unrot.z / scale)
                                val partOffsetsMm = HashMap<String, Vec3f>()
                                for (part in uiState.assembly.parts) {
                                    val pullAxis = uiState.removedParts[part.id] ?: lastKnownPullAxes[part.id]
                                    val slideT = removedProgress[part.id] ?: if (part.id in uiState.removedParts) 1f else 0f
                                    if (pullAxis != null && slideT > 0.001f) {
                                        val ease = 1f - (1f - slideT) * (1f - slideT)
                                        val dist = part.explodeDistanceMm * 1.45f * ease
                                        partOffsetsMm[part.id] = pullAxis.toVec3f() * dist
                                    }
                                }
                                val picked = SpatialDragAxisMapper.pickPartAtLocalPointMm(
                                    assembly = uiState.assembly,
                                    pointLocalMm = ptMm,
                                    removedPartIds = if (uiState.challengeSession.phase == ChallengePhase.REASSEMBLY) {
                                        emptySet()
                                    } else {
                                        uiState.removedParts.keys
                                    },
                                    explodeProgress = animExplode,
                                    maxSnapDistanceMm = 68f,
                                    partOffsetsMm = partOffsetsMm,
                                )
                                if (picked != null) {
                                    MortiseStudioStore.selectPart(picked)
                                    MortiseTactileFeedback.onPickPart(haptic, sysAudio)
                                }
                            }
                        }
                    }.onFailure {
                        Log.e(TAG, "Fallback tap pick warning: ${it.message}")
                    }
                }

                syncRigToState(
                    rig = rig,
                    state = uiState,
                    cam = camState,
                    animExplode = animExplode,
                    removedProgress = removedProgress,
                    lastKnownPullAxes = lastKnownPullAxes,
                    nowMs = animTickMs,
                )
            },
            attachments = {
                AttachmentPanel(id = ATTACHMENT_TOP_PLAQUE) {
                    TopCuratorPlaque(uiState)
                }
                AttachmentPanel(id = ATTACHMENT_LOCK_TAG) {
                    SpatialLockDiagnosisCallout(uiState)
                }
                AttachmentPanel(id = ATTACHMENT_RULER_TAG) {
                    SpatialRulerCallout(uiState)
                }
            },
        )

        // Sleek Museum Floating Bottom Toolbar (clean 1-row resting dock + expandable micro drawer)
        Toolbar(
            contentConfiguration = ToolbarDefaults.contentConfiguration(
                enableMaterial = false,
                backgroundColor = Color.Transparent,
                cornerSize = 28.dp,
                contentPadding = PaddingValues(0.dp),
            ),
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                if (sceneRig == null) {
                    Text(
                        text = "正在准备木料与工台…",
                        modifier = Modifier.clip(RoundedCornerShape(24.dp))
                            .background(MortisePalette.DockSurface).padding(horizontal = 22.dp, vertical = 12.dp),
                        color = MortisePalette.DockText,
                        fontSize = 18.sp,
                    )
                    return@Column
                }
                val trial = uiState.trial
                if (trial != null) {
                    TrialDock(uiState, trial, lightMode) { lightMode = lightMode.next() }
                    return@Column
                }

                if (showMoreTools) {
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(22.dp))
                            .background(MortisePalette.DockElevated)
                            .border(1.dp, MortisePalette.BrassAccent.copy(alpha = 0.45f), RoundedCornerShape(22.dp))
                            .padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        DockChipButton(
                            label = if (uiState.showRuler) "标尺:开" else "标尺",
                            semanticId = "dock_toggle_ruler",
                            active = uiState.showRuler,
                            onClick = {
                                MortiseTactileFeedback.onUiClick(sysAudio)
                                MortiseStudioStore.toggleRuler()
                            },
                        )
                        DockChipButton(
                            label = if (camState.autoRotate) "停转" else "慢转",
                            semanticId = "dock_toggle_rotate",
                            active = camState.autoRotate,
                            onClick = {
                                MortiseTactileFeedback.onUiClick(sysAudio)
                                MortiseStudioStore.toggleAutoRotate()
                            },
                        )
                        DockChipButton(
                            label = if (uiState.soundMuted) "拟音:关" else "拟音:开",
                            semanticId = "dock_toggle_audio",
                            active = !uiState.soundMuted,
                            jade = !uiState.soundMuted,
                            onClick = { MortiseStudioStore.toggleSoundMuted() },
                        )
                        DockChipButton(lightMode.label, "dock_light", lightMode != BenchLightMode.AUTO) {
                            lightMode = lightMode.next()
                        }
                        DockChipButton(
                            label = "双窗",
                            semanticId = "dock_open_panels",
                            active = false,
                            onClick = {
                                MortiseTactileFeedback.onUiClick(sysAudio)
                                runCatching { navigator.openWindowContainer(id = WINDOW_CATALOG_ID, tag = "catalog") }
                                runCatching { navigator.openWindowContainer(id = WINDOW_WORKSHOP_ID, tag = "workshop") }
                            },
                        )
                    }
                }

                // Primary Clean Row
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(28.dp))
                        .background(MortisePalette.DockSurface)
                        .border(1.2.dp, MortisePalette.BrassAccent.copy(alpha = 0.58f), RoundedCornerShape(28.dp))
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(end = 3.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(9.dp)
                                .clip(CircleShape)
                                .background(MortisePalette.CinnabarSeal),
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = uiState.jointType.displayNameZh,
                            color = MortisePalette.DockText,
                            fontSize = 14.5.sp,
                            fontWeight = FontWeight.Bold,
                        )
                    }

                    DockChipButton("案角实验", "trial_enter", false, jade = true) { MortiseStudioStore.startTrial() }
                    val isDirectPull = uiState.interactionMode == StageInteractionMode.DIRECT_PULL
                    DockChipButton(
                        label = if (isDirectPull) "直手抽榫" else "纯旋转",
                        semanticId = "dock_toggle_mode",
                        active = isDirectPull,
                        jade = isDirectPull,
                        onClick = {
                            MortiseTactileFeedback.onUiClick(sysAudio)
                            MortiseStudioStore.toggleInteractionMode()
                        },
                    )

                    DockChipButton(
                        label = if (uiState.tourActive) "停导览 ${uiState.tourStepIndex}/6" else "15秒导览",
                        semanticId = "dock_quick_tour",
                        active = uiState.tourActive,
                        brass = !uiState.tourActive,
                        onClick = {
                            MortiseTactileFeedback.onUiClick(sysAudio)
                            if (uiState.tourActive) MortiseStudioStore.stopQuickTour()
                            else MortiseStudioStore.startQuickTour()
                        },
                    )

                    DockChipButton(
                        label = if (uiState.sliceEnabled) "剖切:${uiState.sliceAxis.code}" else "剖切",
                        semanticId = "dock_toggle_slice",
                        active = uiState.sliceEnabled,
                        jade = uiState.sliceEnabled,
                        onClick = {
                            MortiseTactileFeedback.onUiClick(sysAudio)
                            if (uiState.tourActive) MortiseStudioStore.stopQuickTour()
                            MortiseStudioStore.toggleSlice()
                        },
                    )

                    DockChipButton(
                        label = if (uiState.xrayMode) "透视:开" else "透视",
                        semanticId = "dock_toggle_xray",
                        active = uiState.xrayMode,
                        onClick = {
                            MortiseTactileFeedback.onUiClick(sysAudio)
                            if (uiState.tourActive) MortiseStudioStore.stopQuickTour()
                            MortiseStudioStore.toggleXray()
                        },
                    )

                    DockChipButton(
                        label = if (uiState.explodeProgress > 0.15f) "合拢" else "爆炸",
                        semanticId = "dock_toggle_explode",
                        active = uiState.explodeProgress > 0.15f,
                        onClick = {
                            MortiseTactileFeedback.onUiClick(sysAudio)
                            if (uiState.tourActive) MortiseStudioStore.stopQuickTour()
                            MortiseStudioStore.setExplodeProgress(if (uiState.explodeProgress > 0.15f) 0f else 0.72f)
                        },
                    )

                    DockChipButton(
                        label = "还原",
                        semanticId = "dock_reset",
                        active = false,
                        onClick = {
                            MortiseTactileFeedback.onUiClick(sysAudio)
                            MortiseStudioStore.resetAssemblyView()
                        },
                    )

                    DockChipButton(
                        label = if (showMoreTools) "收起" else "更多",
                        semanticId = "dock_toggle_more",
                        active = showMoreTools,
                        onClick = {
                            MortiseTactileFeedback.onUiClick(sysAudio)
                            showMoreTools = !showMoreTools
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun TrialDock(state: MortiseStudioUiState, t: BenchTrial, light: BenchLightMode, changeLight: () -> Unit) {
    val store = MortiseStudioStore
    val p = t.pose
    Row(Modifier.clip(RoundedCornerShape(28.dp)).background(MortisePalette.DockSurface)
        .padding(10.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
        DockChipButton("试拉横枨", "trial_pull_x", t.solved, jade = t.cleared) { store.moveTrial("rail_x", maxOf(p.x, 32f)) }
        DockChipButton("纵枨 −", "trial_less", false) { store.moveTrial("rail_z", p.z - 1f) }
        DockChipButton("纵枨 +", "trial_more", false) { store.moveTrial("rail_z", p.z + 1f) }
        val orbit = state.interactionMode == StageInteractionMode.ORBIT
        DockChipButton(if (orbit) "返回试拉" else "转动", "trial_orbit", orbit) { store.toggleInteractionMode() }
        DockChipButton("透视", "trial_inspect", state.xrayMode) { store.toggleXray() }
        DockChipButton(light.label, "trial_light", light != BenchLightMode.AUTO, onClick = changeLight)
        DockChipButton("复位", "trial_reset", false) { store.startTrial(state.params.beamWidthMm, p.limit) }
        DockChipButton("七款木构", "trial_exit", false) { store.leaveTrial() }
    }
}

@Composable
private fun TopCuratorPlaque(state: MortiseStudioUiState) {
    val accentBorder = when {
        state.tourActive -> MortisePalette.CinnabarSeal
        state.sliceEnabled -> MortisePalette.JadeOk
        state.blindExamMode -> MortisePalette.BrassAccent
        else -> MortisePalette.BrassAccent.copy(alpha = 0.55f)
    }
    val headline = when {
        state.trial != null -> {
            val p = state.trial.pose
            val action = when {
                state.trial.returning -> "回推受阻"
                state.trial.solved -> "试拉成功"
                state.trial.cleared -> "挡面已让开"
                state.trial.stopped -> "榫肩相抵"
                state.trial.atStop -> "已抵止挡"
                else -> "靠墙的案角"
            }
            "$action   ·   纵枨 ${String.format(Locale.US, "%.1f", p.z)} / ${p.limit.toInt()} mm"
        }
        state.tourActive && state.tourCaptionZh != null -> state.tourCaptionZh
        state.sliceEnabled && state.sliceResult != null ->
            "实时 ${state.sliceAxis.labelZh} · 总截面积 ${String.format(Locale.US, "%.0f", state.sliceResult.totalSectionAreaMm2)} mm²"
        state.blindExamMode ->
            "素木盲考 · ${state.jointType.displayNameZh} · 无黄铜色提示独立拆装"
        else ->
            "${state.jointType.displayNameZh} · ${state.jointType.eraTag}"
    }
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(18.dp))
            .background(MortisePalette.DockSurface)
            .border(1.2.dp, accentBorder, RoundedCornerShape(18.dp))
            .padding(horizontal = 14.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Box(
            modifier = Modifier
                .size(8.dp)
                .clip(CircleShape)
                .background(if (state.sliceEnabled) MortisePalette.JadeOk else MortisePalette.CinnabarSeal),
        )
        Text(
            text = headline,
            color = MortisePalette.DockText,
            fontSize = 14.sp,
            fontWeight = FontWeight.Bold,
        )
    }
}

@Composable
private fun SpatialLockDiagnosisCallout(state: MortiseStudioUiState) {
    val fb = state.blockedFeedback ?: return
    val isTrap = fb.isOrderTrap
    val borderCol = if (isTrap) MortisePalette.AmberWarn else MortisePalette.CinnabarSeal
    val badgeText = if (isTrap) "一步之后死锁预警" else "见榫 · 内部暗锁卡点"
    val bodyText = when {
        state.blindExamMode -> "此次移动受阻，试试其他方向或顺序。"
        isTrap && fb.futureBlockedSummaryZh.isNotBlank() -> fb.futureBlockedSummaryZh
        !state.blindExamMode && !fb.lockDiagnosis?.summaryZh.isNullOrBlank() -> fb.lockDiagnosis!!.summaryZh
        else -> "沿 ${fb.axis.code} 被【${fb.blockedByNameZh.substringAfter("·")}】挡住 · 微动 ${String.format(Locale.US, "%.2f", fb.freeTravelMm)} mm"
    }
    val areaNote = fb.contactPatch?.takeIf { it.areaMm2 > 0.5f }?.let {
        "首处阻挡面 ${String.format(Locale.US, "%.0f", it.areaMm2)} mm²"
    }

    Column(
        modifier = Modifier
            .clip(RoundedCornerShape(14.dp))
            .background(MortisePalette.DockSurface)
            .border(1.5.dp, borderCol, RoundedCornerShape(14.dp))
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = badgeText,
                color = if (isTrap) Color(0xFFFFB84D) else Color(0xFFFF7A66),
                fontSize = 12.5.sp,
                fontWeight = FontWeight.Bold,
            )
            if (areaNote != null) {
                Text(
                    text = areaNote,
                    color = MortisePalette.DockMuted,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                )
            }
        }
        Text(
            text = bodyText,
            color = MortisePalette.DockText,
            fontSize = 13.5.sp,
            fontWeight = FontWeight.SemiBold,
        )
    }
}

@Composable
private fun SpatialRulerCallout(state: MortiseStudioUiState) {
    val b = state.assembly.boundsMm
    val text = "${b.sizeX.toInt()} × ${b.sizeY.toInt()} × ${b.sizeZ.toInt()} mm · 间隙 ${String.format(Locale.US, "%.2f", state.params.toleranceMm)} mm"
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(12.dp))
            .background(MortisePalette.DockSurface)
            .border(1.dp, MortisePalette.BrassAccent.copy(alpha = 0.72f), RoundedCornerShape(12.dp))
            .padding(horizontal = 10.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = text,
            color = MortisePalette.DockText,
            fontSize = 12.5.sp,
            fontWeight = FontWeight.Bold,
        )
    }
}

private fun resolveHitPartId(entity: Entity?, state: MortiseStudioUiState): String? {
    val name = entity?.getName() ?: return null
    if (!name.startsWith("part_hit_")) return null
    val idx = name.removePrefix("part_hit_").toIntOrNull() ?: return null
    return state.assembly.parts.getOrNull(idx)?.id
}

@Composable
private fun DockChipButton(
    label: String,
    semanticId: String,
    active: Boolean,
    jade: Boolean = false,
    brass: Boolean = false,
    onClick: () -> Unit,
) {
    val bg = when {
        jade -> MortisePalette.JadeOk
        active -> MortisePalette.CinnabarSeal
        brass -> MortisePalette.BrassAccent.copy(alpha = 0.88f)
        else -> MortisePalette.DockChip
    }
    val border = when {
        active || jade -> MortisePalette.ParchmentElevated.copy(alpha = 0.75f)
        brass -> MortisePalette.ParchmentElevated.copy(alpha = 0.58f)
        else -> MortisePalette.DockMuted.copy(alpha = 0.30f)
    }
    Box(
        modifier = Modifier
            .semantics { contentDescription = semanticId }
            .clip(RoundedCornerShape(20.dp))
            .background(bg)
            .border(1.dp, border, RoundedCornerShape(20.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 7.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            color = MortisePalette.DockText,
            fontSize = 13.5.sp,
            fontWeight = FontWeight.SemiBold,
        )
    }
}

private fun syncRigToState(
    rig: BenchSceneRig,
    state: MortiseStudioUiState,
    cam: StageCameraState,
    animExplode: Float,
    removedProgress: Map<String, Float>,
    lastKnownPullAxes: Map<String, PullAxis>,
    nowMs: Long,
) {
    val assembly = state.assembly
    val trial = state.trial
    // In the trial the wood, handle colliders, stop and shade share one transform.
    val scale = MortiseMeshBridge.displayScaleFor(assembly.boundsMm, if (trial == null) cam.userScale else 1f)
    val scaleChanged = abs(rig.appliedMeshScale - scale) > 1e-5f

    // 1. Upload geometry buffers in-place ONLY when meshRevision or userScale changes (fixes B1: commit revision ONLY if all succeed!)
    if (rig.appliedMeshRevision != state.meshRevision || scaleChanged) {
        val sliceMap = state.sliceResult?.parts?.associateBy { it.partId }
        var allUploadsOk = true

        for (i in rig.partSlots.indices) {
            val slot = rig.partSlots[i]
            if (i < assembly.parts.size) {
                val part = assembly.parts[i]
                val sliced = sliceMap?.get(part.id)
                val bodyMesh = if (state.sliceEnabled && sliced != null) sliced.bodyMesh else part.mesh
                val sliceCap = if (state.sliceEnabled && sliced != null) sliced.capMesh else null

                if (bodyMesh != null && bodyMesh.triangleCount > 0) {
                    if (rig.appliedMeshRevision != state.meshRevision) {
                        slot.handle = null
                        slot.rounded = null
                    }
                    val surface = slot.rounded ?: (if (trial != null) {
                        timberSurface(part, bodyMesh, true) { slot.handle = it }
                    } else timberSurface(part, bodyMesh, false)).also { slot.rounded = it }
                    val (meshModel, bounds) = MortiseMeshBridge.toMeshModelAndBounds(surface, scale)
                    val ok = runCatching {
                        slot.meshResource.replaceWithMeshModel(meshModel, bounds)
                    }.getOrElse { ex ->
                        Log.e(TAG, "replaceWithMeshModel(body) failed for ${part.id}: ${ex.message}")
                        false
                    }
                    slot.hasBodyGeometry = ok
                    if (!ok) allUploadsOk = false

                    // Build clean dihedral crease tubes from the active bodyMesh (zero noisy voxel lines!)
                    if (rig.appliedMeshRevision != state.meshRevision) {
                        val edges = CreaseEdgeExtractor.extractFeatureEdges(bodyMesh, dihedralThresholdDeg = 25f)
                        slot.creaseMesh = CreaseEdgeExtractor.buildEdgeTubeMesh(edges, radiusMm = if (trial == null) .42f else .19f)
                    }
                    val creaseMesh = slot.creaseMesh
                    if (creaseMesh != null && creaseMesh.triangleCount > 0) {
                        val (cModel, cBounds) = MortiseMeshBridge.toMeshModelAndBounds(creaseMesh, scale)
                        val cOk = runCatching { slot.creaseMeshResource.replaceWithMeshModel(cModel, cBounds) }.getOrDefault(false)
                        slot.hasCreaseGeometry = cOk
                    } else {
                        slot.hasCreaseGeometry = false
                    }
                } else {
                    slot.hasBodyGeometry = false
                    slot.hasCreaseGeometry = false
                }

                val capMesh = if (trial != null) slot.handle else sliceCap?.let { timberSurface(part, it, false) }
                if (capMesh != null && capMesh.triangleCount > 0) {
                    val (capModel, capBounds) = MortiseMeshBridge.toMeshModelAndBounds(capMesh, scale)
                    val capOk = runCatching {
                        slot.capMeshResource.replaceWithMeshModel(capModel, capBounds)
                    }.getOrElse { ex ->
                        Log.e(TAG, "replaceWithMeshModel(cap) failed for ${part.id}: ${ex.message}")
                        false
                    }
                    slot.hasCapGeometry = capOk
                    if (!capOk) allUploadsOk = false
                } else {
                    slot.hasCapGeometry = false
                }
            } else {
                slot.hasBodyGeometry = false
                slot.hasCapGeometry = false
                slot.hasCreaseGeometry = false
            }
        }
        if (allUploadsOk) {
            rig.appliedMeshRevision = state.meshRevision
            rig.appliedMeshScale = scale
        }
    }

    // 2. Apply stage orbital rotation
    val stageQuat = quatFromYawPitchDeg(cam.yawDeg, cam.pitchDeg)
    val frame = trial?.let {
        trialFrame(assembly,it.pose.limit,cam.yawDeg,cam.pitchDeg,scale*cam.userScale,rig.halfSize)
    }
    rig.trialScale = frame?.scale ?: scale
    val zoom = rig.trialScale / scale
    rig.stageRoot.components[TransformComponent::class.java]?.apply {
        setQuaternion(stageQuat)
        setScaleVector(Vector3(zoom, zoom, zoom))
        // Allow for the full 45 mm stroke in the fixed volume without moving the workpiece mid-drag.
        setPosition(frame?.offset?.let { Vector3(it.x,it.y,it.z) } ?: Vector3(0f, STAGE_CENTER_Y, 0f))
    }

    rig.plinthEntity.enabled = trial == null
    rig.stop.enabled = trial != null
    rig.stopInlay.enabled = trial != null
    if (trial == null) rig.gauge.forEach { it.enabled = false }
    var soundPoint = Vec3f.ZERO
    if (trial != null) {
        val rail = requireNotNull(assembly.partById("rail_z")).mesh.boundsMm
        val z = rail.maxZ + trial.pose.limit
        val w = state.params.beamWidthMm
        val fixtureScale = Vector3(w*scale/.036f, w*scale/.036f, scale/.001f)
        fun placeStop(piece: ModelEntity) {
            piece.components[TransformComponent::class.java]?.apply {
                setPosition(Vector3(rail.center.x*scale, rail.minY*scale, z*scale))
                setScaleVector(fixtureScale)
            }
        }
        placeStop(rig.stop)
        placeStop(rig.stopInlay)
        // Adjacent to the exposed edge, so the stop never covers the reference marks.
        rig.gauge.forEachIndexed { i, piece ->
            val tick = (i - 1) * 3f
            piece.enabled = tick <= trial.pose.limit
            if (tick <= trial.pose.limit) piece.components[TransformComponent::class.java]?.apply {
                val base = i == 0
                val x = rail.maxX + w * .094f
                val y = rail.minY + w * (if (base) .146f else .214f)
                val mark = if (base) trial.pose.limit * .5f - 1f else tick
                setPosition(Vector3(x * scale, y * scale, (rail.maxZ + mark) * scale))
                setScaleVector(if (base) Vector3(w * .15f * scale, w * .13f * scale, (trial.pose.limit + 2f) * scale)
                    else Vector3(w * (if (tick % 6f == 0f) .15f else .08f) * scale, .26f * scale, .48f * scale))
            }
        }
        val selected = assembly.partById(state.selectedPartId.orEmpty())
        soundPoint = trial.jam?.contactCenterMm
            ?: selected?.mesh?.boundsMm?.center?.plus(when (selected.id) {
                "rail_x" -> Vec3f(trial.pose.x, 0f, 0f)
                "rail_z" -> Vec3f(0f, 0f, trial.pose.z)
                else -> Vec3f.ZERO
            }) ?: rail.center
    }
    rig.source.components[TransformComponent::class.java]?.setPosition(
        Vector3(soundPoint.x * scale, soundPoint.y * scale, soundPoint.z * scale))

    // 3. Determine Dark-Lock Diagnosis & Future-Deadlock emphasis states
    val blocked = state.blockedFeedback?.takeUnless { state.blindExamMode }
    val blockedAgeMs = blocked?.let { (nowMs - it.timestampMs).coerceAtLeast(0L) } ?: Long.MAX_VALUE
    val darkLockActive = blocked != null && !blocked.isOrderTrap && state.darkLockXrayEnabled
    val futureDeadlockSet = if (blocked != null && blocked.isOrderTrap) {
        blocked.futureBlockedPartIds.toSet()
    } else emptySet()
    val directBlockerSet = if (blocked != null && !blocked.isOrderTrap) {
        buildSet {
            blocked.blockerPartId?.let { add(it) }
            addAll(blocked.directBlockerIds)
        }
    } else emptySet()

    // 4. Position & shade each timber slot + end-grain cap + clean crease wire + hit-proxy collider
    for (i in rig.partSlots.indices) {
        val slot = rig.partSlots[i]
        if (i >= assembly.parts.size) {
            slot.solidEntity.enabled = false
            slot.capEntity.enabled = false
            slot.creaseEntity.enabled = false
            slot.hitProxyEntity.enabled = false
            continue
        }

        val part = assembly.parts[i]
        val isSelected = part.id == state.selectedPartId
        val isBlockedTarget = blocked != null && !blocked.isOrderTrap && blocked.partId == part.id
        val isDirectBlocker = part.id in directBlockerSet
        val isFutureDeadlocked = part.id in futureDeadlockSet
        val selectiveGhost = darkLockActive && !isBlockedTarget && !isDirectBlocker && part.id !in state.removedParts

        // Exploded displacement
        val expDistM = if (trial != null) 0f else part.explodeDistanceMm * scale * animExplode
        var px = part.explodeDirection.x * expDistM
        var py = part.explodeDirection.y * expDistM
        var pz = part.explodeDirection.z * expDistM

        if (trial != null) {
            if (part.id == "rail_x") px += trial.pose.x * scale
            if (part.id == "rail_z") pz += trial.pose.z * scale
        }

        // Challenge extracted / re-inserting part slide-out
        val pullAxis = state.removedParts[part.id] ?: lastKnownPullAxes[part.id]
        val slideT = removedProgress[part.id] ?: if (part.id in state.removedParts) 1f else 0f
        if (trial == null && pullAxis != null && slideT > 0.001f) {
            val ease = 1f - (1f - slideT) * (1f - slideT)
            val slideDistM = (part.explodeDistanceMm * 1.45f) * scale * ease
            px += pullAxis.dx * slideDistM
            py += pullAxis.dy * slideDistM
            pz += pullAxis.dz * slideDistM
        }

        // Continuous constrained rail live drag preview (strictly SAT-bounded)
        if (state.liveDragPartId == part.id && state.liveDragAxis != null && state.liveDragOffsetMm > 0f) {
            val dragM = state.liveDragOffsetMm * scale
            px += state.liveDragAxis.dx * dragM
            py += state.liveDragAxis.dy * dragM
            pz += state.liveDragAxis.dz * dragM
        }

        // Smooth C1-damped blocked recoil strictly clamped to SAT freeTravelMm
        if (blocked != null && isBlockedTarget && blockedAgeMs < 420L) {
            val offsetM = InterferenceEngine.computeBlockedRecoilOffsetMm(
                ageMs = blockedAgeMs,
                forwardFreeTravelMm = blocked.freeTravelMm,
                oppositeFreeTravelMm = blocked.oppositeFreeTravelMm,
            ) * scale
            px += blocked.axis.dx * offsetM
            py += blocked.axis.dy * offsetM
            pz += blocked.axis.dz * offsetM
        }

        val posVec = Vector3(px, py, pz)
        val dispSpecies = when {
            state.blindExamMode -> WoodSpecies.MAPLE
            trial != null && part.id == "rail_z" -> WoodSpecies.MAPLE
            else -> part.species
        }

        slot.solidEntity.enabled = slot.hasBodyGeometry
        if (slot.hasBodyGeometry) {
            slot.solidEntity.components[TransformComponent::class.java]?.setPosition(posVec)
            val targetMat = ProceduralMaterialLibrary.materialFor(
                species = dispSpecies,
                xrayMode = state.xrayMode,
                isSelected = isSelected,
                isBlockedTarget = isBlockedTarget,
                isDirectBlocker = isDirectBlocker,
                selectiveGhost = selectiveGhost,
                isFutureDeadlocked = isFutureDeadlocked,
            )
            slot.solidEntity.components[ModelComponent::class.java]?.materials?.set(0, targetMat)
        }

        // Live Cross-Section Concentric End-Grain Cap
        val capVisible = (trial != null || state.sliceEnabled) && slot.hasCapGeometry
        slot.capEntity.enabled = capVisible
        if (capVisible) {
            slot.capEntity.components[TransformComponent::class.java]?.setPosition(posVec)
            slot.capEntity.components[ModelComponent::class.java]?.materials?.set(
                0,
                if (trial != null) ProceduralMaterialLibrary.materialFor(dispSpecies, false, isSelected, false)
                else ProceduralMaterialLibrary.sectionCapMaterialFor(dispSpecies),
            )
        }

        // Clean Structural Crease Tubes (shown in X-Ray OR selective Dark-Lock Diagnosis!)
        val showCrease = slot.hasCreaseGeometry && (state.xrayMode || selectiveGhost || isDirectBlocker || isBlockedTarget)
        slot.creaseEntity.enabled = showCrease
        if (showCrease) {
            slot.creaseEntity.components[TransformComponent::class.java]?.setPosition(posVec)
            slot.creaseEntity.components[ModelComponent::class.java]?.materials?.set(
                0,
                ProceduralMaterialLibrary.creaseLineMaterialFor(
                    species = dispSpecies,
                    isSelected = isSelected,
                    isBlocker = isBlockedTarget || isDirectBlocker,
                ),
            )
        }

        // Update pooled part hit-proxy transform
        val bounds = part.mesh.boundsMm
        // Only the protruding handles are draggable, so a ray cannot grab the hidden shoulder.
        val pb = if (trial == null) bounds else trialHandle(part.id, assembly)
        val padding = if (trial == null) .010f else 0f
        val hitActive = when {
            !slot.hasBodyGeometry -> false
            trial != null -> part.id != "leg_y"
            state.interactionMode != StageInteractionMode.DIRECT_PULL && state.leftTab != LeftTab.CHALLENGE -> true
            state.challengeSession.phase == ChallengePhase.REASSEMBLY -> part.id in state.removedParts
            else -> part.id !in state.removedParts
        }
        slot.hitProxyEntity.enabled = hitActive
        slot.hitProxyEntity.components[TransformComponent::class.java]?.apply {
            setPosition(
                Vector3(
                    px + pb.center.x * scale,
                    py + pb.center.y * scale,
                    pz + pb.center.z * scale,
                )
            )
            setScaleVector(
                Vector3(
                    (pb.sizeX * scale + padding).coerceAtLeast(0.032f),
                    (pb.sizeY * scale + padding).coerceAtLeast(0.032f),
                    (pb.sizeZ * scale + padding).coerceAtLeast(0.032f),
                )
            )
        }
    }

    if (trial == null || state.xrayMode) {
        rig.shadeEntity.enabled = false
        rig.lastShadowPose = null
    } else if (rig.shade?.assembly !== assembly || rig.lastShadowPose != trial.pose || scaleChanged) {
        if (rig.shade?.assembly !== assembly) rig.shade = ContactShade(assembly)
        val positions = ArrayList<Vector3>()
        val uv = ArrayList<Vector2>()
        val indices = ArrayList<Int>()
        fun vertex(p: Vec3f, weight: Float) {
            positions.add(Vector3(p.x*scale,p.y*scale,p.z*scale))
            uv.add(Vector2(weight,.5f))
        }
        rig.shade!!.sample(trial.pose, ::vertex) { a,b,c,d ->
            indices.add(a); indices.add(b); indices.add(c)
            indices.add(a); indices.add(c); indices.add(d)
        }
        val radius = (assembly.boundsMm.sizeX + 48f)*scale
        rig.shadeEntity.enabled = positions.isNotEmpty() && rig.shadeMesh.replaceWithMeshModel(
            MeshModel(positions = positions, triangleIndices = indices, uv0 = uv),
            BoundingBox(Vector3.ZERO,Vector3(radius,radius,radius)))
        rig.lastShadowPose = trial.pose
    }

    // 5. Exact Clipped Vermilion Contact Polygon + Contact Normal Arrow + Contact Ring
    val contactPatch = blocked?.takeIf { !it.isOrderTrap }?.contactPatch
        ?: (trial?.jam ?: trial?.hit)?.contactPatch?.takeIf { state.xrayMode }
    if (trial != null && contactPatch != null && (scaleChanged || rig.lastPatch != contactPatch)) {
        val data = MortiseMeshBridge.createContactPolygonMeshModel(contactPatch, scale)
        rig.hasExactContactPolygon = data != null && rig.contactPolyMeshResource.replaceWithMeshModel(data.first, data.second)
        rig.lastPatch = contactPatch
    } else if (trial == null || contactPatch == null) {
        rig.lastPatch = null
    }
    if (blocked != null && !blocked.isOrderTrap && rig.appliedContactTimestampMs != blocked.timestampMs) {
        rig.appliedContactTimestampMs = blocked.timestampMs
        val polyData = contactPatch?.let { MortiseMeshBridge.createContactPolygonMeshModel(it, scale) }
        if (polyData != null) {
            rig.hasExactContactPolygon = runCatching {
                rig.contactPolyMeshResource.replaceWithMeshModel(polyData.first, polyData.second)
            }.getOrDefault(false)
        } else {
            rig.hasExactContactPolygon = false
        }
    }

    val contactCenter = contactPatch?.centroidMm ?: blocked?.contactCenterMm
    val contactNormal = contactPatch?.normal ?: blocked?.contactNormal
    val contactExtent = blocked?.contactExtentMm
    if (blocked != null && !blocked.isOrderTrap && contactCenter != null && contactNormal != null) {
        val pulse = 1.0f + 0.10f * sin((blockedAgeMs / 210f) * PI.toFloat())
        val centerM = Vector3(contactCenter.x * scale, contactCenter.y * scale, contactCenter.z * scale)

        rig.contactPolyEntity.enabled = rig.hasExactContactPolygon
        rig.contactArrowRoot.enabled = true
        rig.contactArrowRoot.components[TransformComponent::class.java]?.apply {
            setPosition(centerM)
            setQuaternion(quatAlignPlusYToVec(contactNormal))
        }

        if (contactExtent != null) {
            val orientQ = quatAlignPlusZToNormal(contactNormal)
            val ex = rotateVec3(orientQ, Vec3f(1f, 0f, 0f))
            val ey = rotateVec3(orientQ, Vec3f(0f, 1f, 0f))
            val spanU = abs(ex.x) * contactExtent.x + abs(ex.y) * contactExtent.y + abs(ex.z) * contactExtent.z
            val spanV = abs(ey.x) * contactExtent.x + abs(ey.y) * contactExtent.y + abs(ey.z) * contactExtent.z
            val ringU = (spanU * scale * 1.24f * pulse).coerceIn(0.050f, 0.28f)
            val ringV = (spanV * scale * 1.24f * pulse).coerceIn(0.050f, 0.28f)
            val ringThick = ((ringU + ringV) * 0.50f).coerceIn(0.045f, 0.15f)
            rig.contactRingEntity.enabled = true
            rig.contactRingEntity.components[TransformComponent::class.java]?.apply {
                setPosition(centerM)
                setQuaternion(orientQ)
                setScaleVector(Vector3(ringU, ringV, ringThick))
            }
            val showFallbackPatch = !rig.hasExactContactPolygon
            rig.contactPatchEntity.enabled = showFallbackPatch
            if (showFallbackPatch) {
                rig.contactPatchEntity.components[TransformComponent::class.java]?.apply {
                    setPosition(centerM)
                    setQuaternion(orientQ)
                    setScaleVector(Vector3(ringU * 0.90f, ringV * 0.90f, 0.01f))
                }
            }
        } else {
            rig.contactRingEntity.enabled = false
            rig.contactPatchEntity.enabled = false
        }
        rig.interferenceEntity.enabled = false
    } else {
        rig.contactPolyEntity.enabled = trial != null && contactPatch != null && rig.hasExactContactPolygon
        rig.contactArrowRoot.enabled = false
        rig.contactRingEntity.enabled = false
        rig.contactPatchEntity.enabled = false
        rig.interferenceEntity.enabled = false
    }

    // 6. 3D Anchored Causal Lock Callout (LookAt viewer, floats neatly above contact point)
    val lockTag = rig.lockTagEntity
    if (lockTag != null) {
        if (blocked != null) {
            val localAnchorMm = contactCenter ?: assembly.partById(blocked.partId)?.mesh?.boundsMm?.center ?: Vec3f.ZERO
            val localM = Vec3f(localAnchorMm.x * scale, localAnchorMm.y * scale, localAnchorMm.z * scale)
            val worldRot = rotateVec3(stageQuat, localM)
            lockTag.enabled = true
            lockTag.components[TransformComponent::class.java]?.setPosition(
                Vector3(
                    if (blocked.isOrderTrap) 0f else worldRot.x.coerceIn(-0.24f, 0.24f),
                    if (blocked.isOrderTrap) 0.265f else (STAGE_CENTER_Y + worldRot.y + 0.195f).coerceIn(0.04f, 0.295f),
                    if (blocked.isOrderTrap) 0.245f else (worldRot.z + 0.19f).coerceIn(0.16f, 0.34f),
                )
            )
        } else {
            lockTag.enabled = false
        }
    }

    // 7. 3D Translucent Jade Slice Plane Guide Frame
    val sliceRes = state.sliceResult
    if (state.sliceEnabled && sliceRes != null) {
        val ab = assembly.boundsMm
        val pad = 0.036f
        val sx = (ab.sizeX * scale + pad).coerceAtLeast(0.12f)
        val sy = (ab.sizeY * scale + pad).coerceAtLeast(0.12f)
        val sz = (ab.sizeZ * scale + pad).coerceAtLeast(0.12f)
        val pM = sliceRes.planeCoordMm * scale
        val cx = ab.center.x * scale
        val cy = ab.center.y * scale
        val cz = ab.center.z * scale
        rig.slicePlaneEntity.enabled = true
        rig.slicePlaneEntity.components[TransformComponent::class.java]?.apply {
            when (sliceRes.axis) {
                SliceAxis.X -> {
                    setPosition(Vector3(pM, cy, cz))
                    setScaleVector(Vector3(0.002f, sy, sz))
                }
                SliceAxis.Y -> {
                    setPosition(Vector3(cx, pM, cz))
                    setScaleVector(Vector3(sx, 0.002f, sz))
                }
                SliceAxis.Z -> {
                    setPosition(Vector3(cx, cy, pM))
                    setScaleVector(Vector3(sx, sy, 0.002f))
                }
            }
        }
    } else {
        rig.slicePlaneEntity.enabled = false
    }

    // 8. 3D Spatial Jade Guide Arrow
    val hint = state.activeHint
    val hintPart = hint?.let { assembly.partById(it.partId) }
    val hintValid = hint != null && hintPart != null && (
        (!hint.isReassembly && hint.partId !in state.removedParts) ||
            (hint.isReassembly && hint.partId in state.removedParts)
        )
    if (hintValid) {
        val b = hintPart.mesh.boundsMm
        val axis = hint.axis
        val bobM = 0.016f + 0.012f * sin(((nowMs - hint.timestampMs) / 360f) * PI.toFloat())
        var offsetX = 0f; var offsetY = 0f; var offsetZ = 0f
        if (hint.isReassembly) {
            val outAxis = state.removedParts[hint.partId]
            val t = removedProgress[hint.partId] ?: 1f
            if (outAxis != null) {
                val slideDistM = (hintPart.explodeDistanceMm * 1.45f) * scale * t
                offsetX = outAxis.dx * slideDistM
                offsetY = outAxis.dy * slideDistM
                offsetZ = outAxis.dz * slideDistM
            }
        }
        val baseX: Float; val baseY: Float; val baseZ: Float
        if (hint.isReassembly) {
            val liftY = if (axis.dy == 0) b.maxY * scale + 0.028f else (if (axis.dy < 0) b.maxY else b.minY) * scale
            baseX = offsetX + b.center.x * scale + axis.dx * bobM
            baseY = offsetY + liftY + axis.dy * bobM
            baseZ = offsetZ + b.center.z * scale + axis.dz * bobM
        } else {
            baseX = offsetX + (if (axis.dx > 0f) b.maxX else if (axis.dx < 0f) b.minX else b.center.x) * scale + axis.dx * bobM
            baseY = offsetY + (if (axis.dy > 0f) b.maxY else if (axis.dy < 0f) b.minY else b.center.y) * scale + axis.dy * bobM
            baseZ = offsetZ + (if (axis.dz > 0f) b.maxZ else if (axis.dz < 0f) b.minZ else b.center.z) * scale + axis.dz * bobM
        }
        rig.guideArrowRoot.enabled = true
        rig.guideArrowRoot.components[TransformComponent::class.java]?.apply {
            setPosition(Vector3(baseX, baseY, baseZ))
            setQuaternion(quatAlignPlusYToAxis(axis))
        }
    } else {
        rig.guideArrowRoot.enabled = false
    }

    // 9. 3D Real-Time Millimeter Outer Caliper Ruler + 3D Anchored Floating Dimension Pill
    val ruler = rig.rulerRig
    if (state.showRuler) {
        ruler.root.enabled = true
        val ab = assembly.boundsMm
        val minX = ab.minX * scale; val maxX = ab.maxX * scale
        val minY = ab.minY * scale; val maxY = ab.maxY * scale
        val minZ = ab.minZ * scale; val maxZ = ab.maxZ * scale
        val cx = (minX + maxX) * 0.5f; val cy = (minY + maxY) * 0.5f; val cz = (minZ + maxZ) * 0.5f
        val sx = (maxX - minX).coerceAtLeast(0.02f)
        val sy = (maxY - minY).coerceAtLeast(0.02f)
        val sz = (maxZ - minZ).coerceAtLeast(0.02f)
        val margin = 0.022f
        val railT = 0.0036f
        val capLen = 0.016f
        val capT = 0.0046f

        val rxY = minY - margin; val rxZ = maxZ + margin
        ruler.xRail.components[TransformComponent::class.java]?.apply { setPosition(Vector3(cx, rxY, rxZ)); setScaleVector(Vector3(sx, railT, railT)) }
        ruler.xMinCap.components[TransformComponent::class.java]?.apply { setPosition(Vector3(minX, rxY, rxZ)); setScaleVector(Vector3(capT, capLen, capT)) }
        ruler.xMaxCap.components[TransformComponent::class.java]?.apply { setPosition(Vector3(maxX, rxY, rxZ)); setScaleVector(Vector3(capT, capLen, capT)) }

        val ryX = maxX + margin; val ryZ = maxZ + margin
        ruler.yRail.components[TransformComponent::class.java]?.apply { setPosition(Vector3(ryX, cy, ryZ)); setScaleVector(Vector3(railT, sy, railT)) }
        ruler.yMinCap.components[TransformComponent::class.java]?.apply { setPosition(Vector3(ryX, minY, ryZ)); setScaleVector(Vector3(capLen, capT, capT)) }
        ruler.yMaxCap.components[TransformComponent::class.java]?.apply { setPosition(Vector3(ryX, maxY, ryZ)); setScaleVector(Vector3(capLen, capT, capT)) }

        val rzX = maxX + margin; val rzY = minY - margin
        ruler.zRail.components[TransformComponent::class.java]?.apply { setPosition(Vector3(rzX, rzY, cz)); setScaleVector(Vector3(railT, railT, sz)) }
        ruler.zMinCap.components[TransformComponent::class.java]?.apply { setPosition(Vector3(rzX, rzY, minZ)); setScaleVector(Vector3(capT, capLen, capT)) }
        ruler.zMaxCap.components[TransformComponent::class.java]?.apply { setPosition(Vector3(rzX, rzY, maxZ)); setScaleVector(Vector3(capT, capLen, capT)) }

        rig.rulerTagEntity?.apply {
            enabled = true
            components[TransformComponent::class.java]?.setPosition(Vector3(0f, -0.215f, 0.245f))
        }
    } else {
        ruler.root.enabled = false
        rig.rulerTagEntity?.enabled = false
    }
}

private fun quatAlignPlusYToAxis(axis: PullAxis): Quat = when (axis) {
    PullAxis.POS_Y -> Quat.identity()
    PullAxis.NEG_Y -> quatFromAxisDeg(1f, 0f, 0f, 180f)
    PullAxis.POS_X -> quatFromAxisDeg(0f, 0f, 1f, -90f)
    PullAxis.NEG_X -> quatFromAxisDeg(0f, 0f, 1f, 90f)
    PullAxis.POS_Z -> quatFromAxisDeg(1f, 0f, 0f, 90f)
    PullAxis.NEG_Z -> quatFromAxisDeg(1f, 0f, 0f, -90f)
}

private fun quatAlignPlusYToVec(rawDir: Vec3f): Quat {
    val n = rawDir.normalized()
    val dot = n.y.coerceIn(-1f, 1f)
    if (dot > 0.9995f) return Quat.identity()
    if (dot < -0.9995f) return quatFromAxisDeg(1f, 0f, 0f, 180f)
    val cross = Vec3f(n.z, 0f, -n.x).normalized()
    val deg = Math.toDegrees(acos(dot.toDouble())).toFloat()
    return quatFromAxisDeg(cross.x, cross.y, cross.z, deg)
}

private fun quatAlignPlusZToNormal(rawNormal: Vec3f): Quat {
    val n = rawNormal.normalized()
    val dot = n.z.coerceIn(-1f, 1f)
    if (dot > 0.9995f) return Quat.identity()
    if (dot < -0.9995f) return quatFromAxisDeg(0f, 1f, 0f, 180f)
    val cross = Vec3f(-n.y, n.x, 0f).normalized()
    val deg = Math.toDegrees(acos(dot.toDouble())).toFloat()
    return quatFromAxisDeg(cross.x, cross.y, cross.z, deg)
}

private fun rotateVec3(q: Quat, v: Vec3f): Vec3f {
    val qv = Vec3f(q.x, q.y, q.z)
    val t = qv.cross(v) * 2f
    return v + t * q.w + qv.cross(t)
}

private fun quatFromAxisDeg(ax: Float, ay: Float, az: Float, deg: Float): Quat {
    val half = deg * PI / 360.0
    val s = sin(half).toFloat()
    val c = cos(half).toFloat()
    return Quat(ax * s, ay * s, az * s, c)
}

private fun quatFromYawPitchDeg(yawDeg: Float, pitchDeg: Float): Quat {
    val pitchQ = quatFromAxisDeg(1f, 0f, 0f, pitchDeg)
    val yawQ = quatFromAxisDeg(0f, 1f, 0f, yawDeg)
    return pitchQ * yawQ
}

private fun createPlaceholderMeshModel(): Pair<MeshModel, BoundingBox> {
    val h = 0.005f
    val pos = listOf(
        Vector3(-h, -h, h), Vector3(h, -h, h), Vector3(h, h, h), Vector3(-h, h, h),
    )
    val norms = listOf(
        Vector3(0f, 0f, 1f), Vector3(0f, 0f, 1f), Vector3(0f, 0f, 1f), Vector3(0f, 0f, 1f),
    )
    val uvs = listOf(
        Vector2(0f, 0f), Vector2(1f, 0f), Vector2(1f, 1f), Vector2(0f, 1f),
    )
    val idx = listOf(0, 1, 2, 0, 2, 3)
    return MeshModel(positions = pos, triangleIndices = idx, normals = norms, uv0 = uvs) to
        BoundingBox(Vector3.ZERO, Vector3(h, h, h))
}
