package com.bykite.mortisespace.ui.bench

import android.os.SystemClock
import android.util.Log
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.bykite.mortisespace.WINDOW_CATALOG_ID
import com.bykite.mortisespace.WINDOW_WORKSHOP_ID
import com.bykite.mortisespace.mortisecore.ChallengePhase
import com.bykite.mortisespace.mortisecore.InterferenceEngine
import com.bykite.mortisespace.mortisecore.PullAxis
import com.bykite.mortisespace.mortisecore.SpatialDragAxisMapper
import com.bykite.mortisespace.mortisecore.Vec3f
import com.bykite.mortisespace.mortisecore.WoodSpecies
import com.bykite.mortisespace.render.MortiseMeshBridge
import com.bykite.mortisespace.render.ProceduralMaterialLibrary
import com.bykite.mortisespace.state.LeftTab
import com.bykite.mortisespace.state.MortiseStudioStore
import com.bykite.mortisespace.state.MortiseStudioUiState
import com.bykite.mortisespace.state.StageInteractionMode
import com.bykite.mortisespace.ui.theme.MortisePalette
import com.pico.spatial.core.ecs.BoundingBox
import com.pico.spatial.core.ecs.CollisionComponent
import com.pico.spatial.core.ecs.DirectionalLightComponent
import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.ecs.EnvironmentLightingSettingsComponent
import com.pico.spatial.core.ecs.InteractableComponent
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
import com.pico.spatial.ui.foundation.content.SpatialView
import com.pico.spatial.ui.foundation.gesture.detectSpatialDragGesture
import com.pico.spatial.ui.foundation.gesture.detectSpatialTapGesture
import com.pico.spatial.ui.geometry.Offset3D
import com.pico.spatial.ui.platform.containers.LocalSpatialNavigator
import com.pico.spatial.ui.platform.containers.WindowContainerScope
import kotlinx.coroutines.delay
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

private const val TAG = "MortiseSpace"
private const val MAX_PART_SLOTS = 16
private const val BLOCKED_FLASH_MS = 4500L
private const val DRAG_COMMIT_THRESHOLD_M = 0.055f
private const val DRAG_RELEASE_COMMIT_THRESHOLD_M = 0.025f

private class PooledPartSlot(
    val meshResource: MeshResource,
    val solidEntity: ModelEntity,
    val xrayWireEntity: ModelEntity,
    val hitProxyEntity: Entity,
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
    val stageRoot: Entity,
    val partSlots: List<PooledPartSlot>,
    val interferenceEntity: ModelEntity,
    val contactRingEntity: ModelEntity,
    val contactPatchEntity: ModelEntity,
    val guideArrowRoot: Entity,
    val rulerRig: PooledRulerRig,
    val plinthEntity: Entity,
    var appliedMeshRevision: Long = -1L,
)

@Composable
fun WindowContainerScope.MortiseBenchStage(modifier: Modifier = Modifier) {
    val uiState by MortiseStudioStore.state.collectAsState()
    val context = LocalContext.current
    val navigator = LocalSpatialNavigator.current

    var sceneRig by remember { mutableStateOf<BenchSceneRig?>(null) }
    var animExplode by remember { mutableFloatStateOf(uiState.explodeProgress) }
    var animTickMs by remember { mutableLongStateOf(System.currentTimeMillis()) }
    val removedProgress = remember { mutableStateMapOf<String, Float>() }
    val lastKnownPullAxes = remember { mutableStateMapOf<String, PullAxis>() }
    var pendingTapPos by remember { mutableStateOf<Offset3D?>(null) }
    var lastDragEndMs by remember { mutableLongStateOf(0L) }

    // Open left & right companion Planar windows on first launch for 3-window Shared Space
    LaunchedEffect(Unit) {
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

    // 15-second Judge Quick Tour choreographer (uses real engine calls; cancels cleanly on stop)
    LaunchedEffect(uiState.tourActive) {
        if (!uiState.tourActive) return@LaunchedEffect
        if (MortiseStudioStore.state.value.tourStepIndex != 0) return@LaunchedEffect
        MortiseStudioStore.applyTourStep(1) // 0.0s: Zongjiao blocked recoil + 3D contact ring
        delay(3200L)
        MortiseStudioStore.applyTourStep(2) // 3.2s: 3D Jade guide arrow on brass key
        delay(3000L)
        MortiseStudioStore.applyTourStep(3) // 6.2s: Extract rail_z (+Z)
        delay(2000L)
        MortiseStudioStore.applyTourStep(4) // 8.2s: Extract rail_x (+X) -> Disassembly solved!
        delay(2300L)
        MortiseStudioStore.applyTourStep(5) // 10.5s: Luban 6 exploded + color X-ray + 3D ruler
        delay(4500L)
        MortiseStudioStore.stopQuickTour("15 秒核心导览完毕：可切换「直手抽榫」亲手试抽，或调参导出造物包。")
    }

    // Smooth animation driver (~60 Hz when animating, ~10 Hz idle)
    LaunchedEffect(Unit) {
        var lastFrameMs = System.currentTimeMillis()
        var lastJointId = MortiseStudioStore.state.value.jointType.id
        while (true) {
            val now = System.currentTimeMillis()
            val dtSec = ((now - lastFrameMs).coerceIn(1L, 80L)) / 1000f
            lastFrameMs = now

            val cur = MortiseStudioStore.state.value
            if (cur.jointType.id != lastJointId) {
                removedProgress.clear()
                lastKnownPullAxes.clear()
                lastJointId = cur.jointType.id
            }

            val targetExplode = cur.explodeProgress
            val explodeDiff = targetExplode - animExplode
            val explodeMoving = abs(explodeDiff) > 0.002f
            if (explodeMoving) {
                animExplode += explodeDiff * (dtSec * 10f).coerceAtMost(1f)
            } else if (animExplode != targetExplode) {
                animExplode = targetExplode
            }

            var slideMoving = false
            // Track active pull axes so re-inserted parts animate smoothly back to 0f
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

            if (cur.autoRotate) {
                MortiseStudioStore.nudgeStageAngles(deltaYaw = dtSec * 14f, deltaPitch = 0f)
            }

            val blockedActive = cur.blockedFeedback?.let { now - it.timestampMs < BLOCKED_FLASH_MS } == true
            val hintActive = cur.activeHint != null
            val dragActive = cur.liveDragPartId != null
            if (explodeMoving || slideMoving || cur.autoRotate || blockedActive || hintActive || dragActive) {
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
                .pointerInput(Unit) {
                    var cumX = 0f
                    var cumY = 0f
                    var cumZ = 0f
                    var dragCommitted = false

                    detectSpatialDragGesture(
                        context = context,
                        onDragStart = { _, startVal ->
                            cumX = 0f
                            cumY = 0f
                            cumZ = 0f
                            dragCommitted = false
                            val st = MortiseStudioStore.state.value
                            if (st.tourActive) MortiseStudioStore.stopQuickTour()
                            if (st.interactionMode == StageInteractionMode.DIRECT_PULL) {
                                resolveHitPartId(startVal.targetEntity, st)?.let { hitId ->
                                    MortiseStudioStore.selectPart(hitId)
                                }
                            }
                        },
                        onDrag = { drag ->
                            val st = MortiseStudioStore.state.value
                            if (st.interactionMode == StageInteractionMode.ORBIT) {
                                MortiseStudioStore.toggleAutoRotate(false)
                                MortiseStudioStore.nudgeStageAngles(
                                    deltaYaw = drag.dragAmount.x * 180f,
                                    deltaPitch = -drag.dragAmount.y * 140f,
                                )
                            } else if (!dragCommitted) {
                                cumX += drag.dragAmount.x
                                cumY += drag.dragAmount.y
                                cumZ += drag.dragAmount.z
                                val mag = sqrt(cumX * cumX + cumY * cumY + cumZ * cumZ)
                                val proj = SpatialDragAxisMapper.projectViewDragToPullAxis(
                                    dragX = cumX,
                                    dragY = cumY,
                                    stageYawDeg = st.stageYawDeg,
                                    stagePitchDeg = st.stagePitchDeg,
                                    dragZ = cumZ,
                                    minDragMagnitude = 0.010f,
                                    minAlignment = 0.35f,
                                )
                                val targetId = st.selectedPartId
                                if (proj != null && targetId != null) {
                                    // Live tactile preview strictly clamped to SAT freeTravelMm (zero penetration)
                                    val previewOffset = computeSafePreviewOffsetMm(st, targetId, proj.axis, mag)
                                    MortiseStudioStore.setLiveDragPreview(targetId, proj.axis, previewOffset)
                                    if (mag >= DRAG_COMMIT_THRESHOLD_M) {
                                        dragCommitted = true
                                        MortiseStudioStore.commitDirectDragPull(cumX, cumY, cumZ)
                                    }
                                }
                            }
                        },
                        onDragEnd = {
                            lastDragEndMs = SystemClock.uptimeMillis()
                            val st = MortiseStudioStore.state.value
                            if (st.interactionMode == StageInteractionMode.DIRECT_PULL && !dragCommitted) {
                                val mag = sqrt(cumX * cumX + cumY * cumY + cumZ * cumZ)
                                if (mag >= DRAG_RELEASE_COMMIT_THRESHOLD_M) {
                                    MortiseStudioStore.commitDirectDragPull(cumX, cumY, cumZ)
                                } else {
                                    MortiseStudioStore.setLiveDragPreview(null, null, 0f)
                                }
                            } else {
                                MortiseStudioStore.setLiveDragPreview(null, null, 0f)
                            }
                        },
                        onDragCancel = {
                            lastDragEndMs = SystemClock.uptimeMillis()
                            MortiseStudioStore.setLiveDragPreview(null, null, 0f)
                        },
                    )
                }
                .pointerInput(Unit) {
                    detectSpatialTapGesture(context = context) { tap ->
                        if (SystemClock.uptimeMillis() - lastDragEndMs < 220L) return@detectSpatialTapGesture
                        val st = MortiseStudioStore.state.value
                        if (st.tourActive) MortiseStudioStore.stopQuickTour()
                        val directHit = resolveHitPartId(tap.targetEntity, st)
                        if (directHit != null) {
                            MortiseStudioStore.selectPart(directHit)
                        } else {
                            pendingTapPos = tap.position
                        }
                    }
                },
            initial = { content, _ ->
                ProceduralMaterialLibrary.ensureInitialized()

                // Warm 3-point museum studio lighting
                val envEntity = Entity().apply {
                    setName("env_light")
                    components.set(EnvironmentLightingSettingsComponent(1.30f))
                }
                content.addEntity(envEntity)

                val keyLight = Entity().apply {
                    setName("key_light")
                    components.set(
                        TransformComponent(
                            Vector3(0.55f, 0.70f, 0.65f),
                            quatFromYawPitchDeg(34f, -38f),
                            Vector3.ONE,
                        )
                    )
                    components.set(DirectionalLightComponent(Color4(1.0f, 0.95f, 0.86f, 1.0f), 2.75f, false))
                }
                content.addEntity(keyLight)

                val fillLight = Entity().apply {
                    setName("fill_light")
                    components.set(
                        TransformComponent(
                            Vector3(-0.65f, 0.30f, 0.45f),
                            quatFromYawPitchDeg(-52f, -18f),
                            Vector3.ONE,
                        )
                    )
                    components.set(DirectionalLightComponent(Color4(0.84f, 0.91f, 1.0f, 1.0f), 1.35f, false))
                }
                content.addEntity(fillLight)

                val rimLight = Entity().apply {
                    setName("rim_light")
                    components.set(
                        TransformComponent(
                            Vector3(-0.32f, 0.44f, -0.48f),
                            Quat.identity(),
                            Vector3.ONE,
                        )
                    )
                    components.set(PointLightComponent(Color4(1.0f, 0.87f, 0.64f, 1.0f), 2.3f, 2.8f))
                }
                content.addEntity(rimLight)

                // Dark charred walnut + brass inlay craft plinth
                val plinthGroup = Entity().apply {
                    setName("craft_plinth")
                    components.set(TransformComponent(Vector3(0f, -0.232f, 0f), Quat.identity(), Vector3.ONE))
                }
                val plinthWoodMesh = MeshResource.createCylinder(0.016f, 0.242f).apply { toGlobal() }
                val plinthWoodEntity = ModelEntity(plinthWoodMesh, ProceduralMaterialLibrary.plinthWoodMaterial).apply {
                    setName("plinth_disc")
                    components.set(TransformComponent(Vector3(0f, 0.002f, 0f), Quat.identity(), Vector3.ONE))
                }
                val plinthRimMesh = MeshResource.createCylinder(0.010f, 0.254f).apply { toGlobal() }
                val plinthRimEntity = ModelEntity(plinthRimMesh, ProceduralMaterialLibrary.plinthBrassRingMaterial).apply {
                    setName("plinth_brass_rim")
                    components.set(TransformComponent(Vector3(0f, -0.002f, 0f), Quat.identity(), Vector3.ONE))
                }
                plinthGroup.addChild(plinthWoodEntity)
                plinthGroup.addChild(plinthRimEntity)
                content.addEntity(plinthGroup)

                // Shared global shapes & physics material (pooled once, zero native leak across 30-min soak)
                val unitBoxShape = ShapeResource.createBox(Vector3(1f, 1f, 1f)).apply { toGlobal() }
                val backdropBoxShape = ShapeResource.createBox(Vector3(0.84f, 0.84f, 0.02f)).apply { toGlobal() }
                val sharedPhysMat = PhysicsMaterialResource().apply { toGlobal() }

                // Rear empty-space interaction catcher (sits behind the timber so front rays always hit part_hit_* first)
                val interactionBackdrop = Entity().apply {
                    setName("stage_interaction_backdrop")
                    components.set(TransformComponent(Vector3(0f, 0.008f, -0.34f), Quat.identity(), Vector3.ONE))
                    components.set(InteractableComponent())
                    components.set(CollisionComponent(collisionShape = listOf(backdropBoxShape), physicsMaterial = sharedPhysMat))
                }
                content.addEntity(interactionBackdrop)

                // Stage root hosting pooled mortise timber parts + hit proxies + contact ring + guide arrow + 3D mm ruler
                val stageRoot = Entity().apply {
                    setName("mortise_stage_root")
                    components.set(TransformComponent(Vector3(0f, 0.008f, 0f), Quat.identity(), Vector3.ONE))
                }
                content.addEntity(stageRoot)

                val placeholder = createPlaceholderMeshModel()
                val slots = List(MAX_PART_SLOTS) { idx ->
                    val meshRes = MeshResource.createWithMeshModel(
                        placeholder.first,
                        placeholder.second,
                        "mortise_part_slot_$idx",
                    ).apply { toGlobal() }

                    val solid = ModelEntity(
                        meshRes,
                        ProceduralMaterialLibrary.materialFor(
                            species = WoodSpecies.BLACK_WALNUT,
                            xrayMode = false,
                            isSelected = false,
                            isBlockedFlash = false,
                        ),
                    ).apply {
                        setName("part_solid_$idx")
                        enabled = false
                        components.set(TransformComponent(Vector3.ZERO, Quat.identity(), Vector3.ONE))
                    }

                    val wire = ModelEntity(meshRes, ProceduralMaterialLibrary.xrayWireDefaultMaterial).apply {
                        setName("part_wire_$idx")
                        enabled = false
                        components.set(TransformComponent(Vector3.ZERO, Quat.identity(), Vector3.ONE))
                    }

                    val hitProxy = Entity().apply {
                        setName("part_hit_$idx")
                        enabled = false
                        components.set(TransformComponent(Vector3.ZERO, Quat.identity(), Vector3(0.05f, 0.05f, 0.05f)))
                        components.set(InteractableComponent())
                        components.set(CollisionComponent(collisionShape = listOf(unitBoxShape), physicsMaterial = sharedPhysMat))
                    }

                    stageRoot.addChild(solid)
                    stageRoot.addChild(wire)
                    stageRoot.addChild(hitProxy)
                    PooledPartSlot(meshRes, solid, wire, hitProxy)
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

                // Exact 3D Cinnabar Collision Contact Ring + Translucent Contact Patch (pooled once)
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

                // 3D Spatial Jade Guide Arrow (local +Y; rotated to PullAxis on Hint)
                val guideArrowRoot = Entity().apply {
                    setName("guide_arrow_root")
                    enabled = false
                    components.set(TransformComponent(Vector3.ZERO, Quat.identity(), Vector3.ONE))
                }
                val shaftMesh = MeshResource.createCylinder(0.088f, 0.009f).apply { toGlobal() }
                val shaftEntity = ModelEntity(shaftMesh, ProceduralMaterialLibrary.guideArrowMaterial).apply {
                    setName("guide_arrow_shaft")
                    components.set(TransformComponent(Vector3(0f, 0.044f, 0f), Quat.identity(), Vector3.ONE))
                }
                val headMesh = MeshResource.createCone(0.046f, 0.024f).apply { toGlobal() }
                val headEntity = ModelEntity(headMesh, ProceduralMaterialLibrary.guideArrowMaterial).apply {
                    setName("guide_arrow_head")
                    components.set(TransformComponent(Vector3(0f, 0.106f, 0f), Quat.identity(), Vector3.ONE))
                }
                guideArrowRoot.addChild(shaftEntity)
                guideArrowRoot.addChild(headEntity)
                stageRoot.addChild(guideArrowRoot)

                // 3D Real-Time Millimeter Caliper Ruler Rig (all pooled sharing unitBoxMesh)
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

                val rig = BenchSceneRig(
                    stageRoot = stageRoot,
                    partSlots = slots,
                    interferenceEntity = interferenceEntity,
                    contactRingEntity = contactRingEntity,
                    contactPatchEntity = contactPatchEntity,
                    guideArrowRoot = guideArrowRoot,
                    rulerRig = rulerRig,
                    plinthEntity = plinthGroup,
                )
                syncRigToState(
                    rig = rig,
                    state = MortiseStudioStore.state.value,
                    animExplode = animExplode,
                    removedProgress = removedProgress,
                    lastKnownPullAxes = lastKnownPullAxes,
                    nowMs = System.currentTimeMillis(),
                )
                sceneRig = rig
                Log.e(TAG, "SpatialView v1.1 initialized: pooled ${slots.size} slots + hit proxies + contact ring + 3D mm ruler")
            },
            update = { content, _ ->
                val rig = sceneRig ?: return@SpatialView

                // Resolve fallback geometric tap picking when tap hit the stage envelope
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
                            val scale = MortiseMeshBridge.displayScaleFor(uiState.assembly.boundsMm)
                            if (scale > 1e-6f) {
                                val ptMm = Vec3f(unrot.x / scale, unrot.y / scale, unrot.z / scale)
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
                                )
                                if (picked != null) {
                                    MortiseStudioStore.selectPart(picked)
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
                    animExplode = animExplode,
                    removedProgress = removedProgress,
                    lastKnownPullAxes = lastKnownPullAxes,
                    nowMs = animTickMs,
                )
            },
        )

        // Bottom floating Toolbar: optional compact tour/ruler caption + crisp single-row control dock
        Toolbar(cornerSize = 36.dp) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                val showHudBadge = uiState.tourActive || uiState.showRuler ||
                    uiState.interactionMode == StageInteractionMode.DIRECT_PULL
                if (showHudBadge) {
                    val b = uiState.assembly.boundsMm
                    val hudText = when {
                        uiState.tourActive && uiState.tourCaptionZh != null -> uiState.tourCaptionZh!!
                        uiState.interactionMode == StageInteractionMode.DIRECT_PULL -> {
                            val selName = uiState.selectedPartId
                                ?.let { uiState.assembly.partById(it)?.displayNameZh?.substringAfter("·") }
                                ?: "构件"
                            val phaseTag = if (uiState.challengeSession.phase == ChallengePhase.REASSEMBLY) "逆向重装" else "直手抽榫"
                            "$phaseTag · 已选[$selName] 拖拉试抽 | 外廓 ${b.sizeX.toInt()}×${b.sizeY.toInt()}×${b.sizeZ.toInt()} mm"
                        }
                        else -> "3D 毫米标尺 · 外廓 ${b.sizeX.toInt()} × ${b.sizeY.toInt()} × ${b.sizeZ.toInt()} mm"
                    }
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(20.dp))
                            .background(if (uiState.tourActive) MortisePalette.CinnabarSeal.copy(alpha = 0.94f) else MortisePalette.DockSurface)
                            .border(
                                1.dp,
                                if (uiState.tourActive) MortisePalette.BrassAccent else MortisePalette.BrassAccent.copy(alpha = 0.50f),
                                RoundedCornerShape(20.dp),
                            )
                            .padding(horizontal = 14.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            text = hudText,
                            color = MortisePalette.DockText,
                            fontSize = 13.5.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                }

                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(30.dp))
                        .background(MortisePalette.DockSurface)
                        .border(1.2.dp, MortisePalette.BrassAccent.copy(alpha = 0.55f), RoundedCornerShape(30.dp))
                        .padding(horizontal = 11.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    // Active joint pill
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(end = 2.dp),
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
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold,
                        )
                    }

                    // Dual interaction mode toggle: 旋转观察 / 直手抽榫
                    val isDirectPull = uiState.interactionMode == StageInteractionMode.DIRECT_PULL
                    DockChipButton(
                        label = if (isDirectPull) "直手抽榫" else "旋转观察",
                        semanticId = "dock_toggle_mode",
                        active = isDirectPull,
                        jade = isDirectPull,
                        onClick = { MortiseStudioStore.toggleInteractionMode() },
                    )

                    // 15-second Judge Quick Tour
                    DockChipButton(
                        label = if (uiState.tourActive) "停导览" else "15秒导览",
                        semanticId = "dock_quick_tour",
                        active = uiState.tourActive,
                        brass = !uiState.tourActive,
                        onClick = {
                            if (uiState.tourActive) MortiseStudioStore.stopQuickTour()
                            else MortiseStudioStore.startQuickTour()
                        },
                    )

                    DockChipButton(
                        label = if (uiState.explodeProgress > 0.15f) "合拢" else "爆炸",
                        semanticId = "dock_toggle_explode",
                        active = uiState.explodeProgress > 0.15f,
                        onClick = {
                            if (uiState.tourActive) MortiseStudioStore.stopQuickTour()
                            MortiseStudioStore.setExplodeProgress(if (uiState.explodeProgress > 0.15f) 0f else 0.76f)
                        },
                    )

                    DockChipButton(
                        label = if (uiState.xrayMode) "X光:开" else "X光",
                        semanticId = "dock_toggle_xray",
                        active = uiState.xrayMode,
                        onClick = {
                            if (uiState.tourActive) MortiseStudioStore.stopQuickTour()
                            MortiseStudioStore.toggleXray()
                        },
                    )

                    DockChipButton(
                        label = if (uiState.showRuler) "标尺:开" else "标尺",
                        semanticId = "dock_toggle_ruler",
                        active = uiState.showRuler,
                        onClick = { MortiseStudioStore.toggleRuler() },
                    )

                    DockChipButton(
                        label = if (uiState.autoRotate) "停转" else "慢转",
                        semanticId = "dock_toggle_rotate",
                        active = uiState.autoRotate,
                        onClick = { MortiseStudioStore.toggleAutoRotate() },
                    )

                    DockChipButton(
                        label = "双窗",
                        semanticId = "dock_open_panels",
                        active = false,
                        onClick = {
                            runCatching { navigator.openWindowContainer(id = WINDOW_CATALOG_ID, tag = "catalog") }
                            runCatching { navigator.openWindowContainer(id = WINDOW_WORKSHOP_ID, tag = "workshop") }
                        },
                    )

                    DockChipButton(
                        label = "还原",
                        semanticId = "dock_reset",
                        active = false,
                        onClick = { MortiseStudioStore.resetAssemblyView() },
                    )
                }
            }
        }
    }
}

private fun resolveHitPartId(entity: Entity?, state: MortiseStudioUiState): String? {
    val name = entity?.getName() ?: return null
    if (!name.startsWith("part_hit_")) return null
    val idx = name.removePrefix("part_hit_").toIntOrNull() ?: return null
    return state.assembly.parts.getOrNull(idx)?.id
}

private fun computeSafePreviewOffsetMm(
    state: MortiseStudioUiState,
    partId: String,
    axis: PullAxis,
    dragMagMeters: Float,
): Float {
    val part = state.assembly.partById(partId) ?: return 0f
    val rawMm = (dragMagMeters * 320f).coerceIn(0f, 16f)
    if (state.challengeSession.phase == ChallengePhase.REASSEMBLY) {
        return rawMm.coerceAtMost(12f)
    }
    val others = state.assembly.parts.filter { it.id != partId && it.id !in state.removedParts }
    val sweep = InterferenceEngine.checkAxialSweep(part, others, axis, maxDistanceMm = 30f)
    return if (sweep.canPullOut) rawMm else rawMm.coerceAtMost(sweep.freeTravelMm.coerceAtLeast(0f))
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
        brass -> MortisePalette.BrassAccent.copy(alpha = 0.85f)
        else -> MortisePalette.DockChip
    }
    val border = when {
        active || jade -> MortisePalette.ParchmentElevated.copy(alpha = 0.70f)
        brass -> MortisePalette.ParchmentElevated.copy(alpha = 0.55f)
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
    animExplode: Float,
    removedProgress: Map<String, Float>,
    lastKnownPullAxes: Map<String, PullAxis>,
    nowMs: Long,
) {
    val assembly = state.assembly
    val scale = MortiseMeshBridge.displayScaleFor(assembly.boundsMm)

    // 1. Update geometry buffers in-place ONLY when meshRevision changes (zero destroy leaks)
    if (rig.appliedMeshRevision != state.meshRevision) {
        for (i in rig.partSlots.indices) {
            val slot = rig.partSlots[i]
            if (i < assembly.parts.size) {
                val part = assembly.parts[i]
                val (meshModel, bounds) = MortiseMeshBridge.toMeshModelAndBounds(part.mesh, scale)
                val ok = runCatching {
                    slot.meshResource.replaceWithMeshModel(meshModel, bounds)
                }.getOrElse { ex ->
                    Log.e(TAG, "replaceWithMeshModel failed for ${part.id}: ${ex.message}")
                    false
                }
                if (!ok) {
                    Log.e(TAG, "replaceWithMeshModel returned false for slot=$i part=${part.id}")
                }
            }
        }
        rig.appliedMeshRevision = state.meshRevision
    }

    // 2. Apply stage orbital rotation
    rig.stageRoot.components[TransformComponent::class.java]?.setQuaternion(
        quatFromYawPitchDeg(state.stageYawDeg, state.stagePitchDeg),
    )

    // 3. Position & shade each timber slot + X-ray wireframe + pooled hit-proxy collider
    val blocked = state.blockedFeedback
    val blockedAgeMs = blocked?.let { nowMs - it.timestampMs } ?: Long.MAX_VALUE
    val activeBlocked = blocked?.takeIf { blockedAgeMs in 0L until BLOCKED_FLASH_MS }

    for (i in rig.partSlots.indices) {
        val slot = rig.partSlots[i]
        if (i >= assembly.parts.size) {
            slot.solidEntity.enabled = false
            slot.xrayWireEntity.enabled = false
            slot.hitProxyEntity.enabled = false
            continue
        }

        val part = assembly.parts[i]
        val isSelected = (state.leftTab == LeftTab.CHALLENGE || state.interactionMode == StageInteractionMode.DIRECT_PULL) &&
            part.id == state.selectedPartId
        val isBlockedPart = activeBlocked?.partId == part.id

        // Exploded displacement
        val expDistM = part.explodeDistanceMm * scale * animExplode
        var px = part.explodeDirection.x * expDistM
        var py = part.explodeDirection.y * expDistM
        var pz = part.explodeDirection.z * expDistM

        // Challenge extracted / re-inserting part slide-out
        val pullAxis = state.removedParts[part.id] ?: lastKnownPullAxes[part.id]
        val slideT = removedProgress[part.id] ?: if (part.id in state.removedParts) 1f else 0f
        if (pullAxis != null && slideT > 0.001f) {
            val ease = 1f - (1f - slideT) * (1f - slideT)
            val slideDistM = (part.explodeDistanceMm * 1.45f) * scale * ease
            px += pullAxis.dx * slideDistM
            py += pullAxis.dy * slideDistM
            pz += pullAxis.dz * slideDistM
        }

        // Live direct-pull preview offset (strictly SAT-bounded)
        if (state.liveDragPartId == part.id && state.liveDragAxis != null && state.liveDragOffsetMm > 0f) {
            val dragM = state.liveDragOffsetMm * scale
            px += state.liveDragAxis.dx * dragM
            py += state.liveDragAxis.dy * dragM
            pz += state.liveDragAxis.dz * dragM
        }

        // Blocked recoil strictly clamped to SAT freeTravelMm forward & oppositeFreeTravelMm backward
        if (activeBlocked != null && isBlockedPart && !activeBlocked.isOrderTrap) {
            val offsetM = InterferenceEngine.computeBlockedRecoilOffsetMm(
                ageMs = blockedAgeMs,
                forwardFreeTravelMm = activeBlocked.freeTravelMm,
                oppositeFreeTravelMm = activeBlocked.oppositeFreeTravelMm,
            ) * scale
            px += activeBlocked.axis.dx * offsetM
            py += activeBlocked.axis.dy * offsetM
            pz += activeBlocked.axis.dz * offsetM
        }

        val posVec = Vector3(px, py, pz)
        slot.solidEntity.enabled = true
        slot.solidEntity.components[TransformComponent::class.java]?.setPosition(posVec)

        val targetMat = ProceduralMaterialLibrary.materialFor(
            species = part.species,
            xrayMode = state.xrayMode,
            isSelected = isSelected,
            isBlockedFlash = isBlockedPart && (blockedAgeMs < 1800L),
        )
        slot.solidEntity.components[ModelComponent::class.java]?.materials?.set(0, targetMat)

        if (state.xrayMode) {
            slot.xrayWireEntity.enabled = true
            slot.xrayWireEntity.components[TransformComponent::class.java]?.setPosition(posVec)
            slot.xrayWireEntity.components[ModelComponent::class.java]?.materials?.set(
                0,
                ProceduralMaterialLibrary.xrayWireMaterialFor(part.species, isSelected),
            )
        } else {
            slot.xrayWireEntity.enabled = false
        }

        // Update pooled part hit-proxy transform (zero ShapeResource realloc; disable non-interactable pieces in challenge)
        val pb = part.mesh.boundsMm
        val hitActive = when {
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
                    (pb.sizeX * scale + 0.008f).coerceAtLeast(0.028f),
                    (pb.sizeY * scale + 0.008f).coerceAtLeast(0.028f),
                    (pb.sizeZ * scale + 0.008f).coerceAtLeast(0.028f),
                )
            )
        }
    }

    // 4. Exact 3D Cinnabar Collision Contact Ring + Translucent Contact Patch + subtle region outline
    val contactCenter = activeBlocked?.contactCenterMm
    val contactNormal = activeBlocked?.contactNormal
    val contactExtent = activeBlocked?.contactExtentMm
    val region = activeBlocked?.contactRegionMm
    if (activeBlocked != null && contactCenter != null && contactNormal != null && contactExtent != null) {
        val pulse = 1.0f + 0.14f * sin((blockedAgeMs / 170f) * PI.toFloat())
        val orientQ = quatAlignPlusZToNormal(contactNormal)
        val ex = rotateVec3(orientQ, Vec3f(1f, 0f, 0f))
        val ey = rotateVec3(orientQ, Vec3f(0f, 1f, 0f))
        val spanU = abs(ex.x) * contactExtent.x + abs(ex.y) * contactExtent.y + abs(ex.z) * contactExtent.z
        val spanV = abs(ey.x) * contactExtent.x + abs(ey.y) * contactExtent.y + abs(ey.z) * contactExtent.z
        val ringU = (spanU * scale * 1.28f * pulse).coerceIn(0.048f, 0.25f)
        val ringV = (spanV * scale * 1.28f * pulse).coerceIn(0.048f, 0.25f)
        val ringThick = ((ringU + ringV) * 0.55f).coerceIn(0.048f, 0.16f)
        val centerM = Vector3(contactCenter.x * scale, contactCenter.y * scale, contactCenter.z * scale)

        rig.contactRingEntity.enabled = true
        rig.contactRingEntity.components[TransformComponent::class.java]?.apply {
            setPosition(centerM)
            setQuaternion(orientQ)
            setScaleVector(Vector3(ringU, ringV, ringThick))
        }

        rig.contactPatchEntity.enabled = true
        rig.contactPatchEntity.components[TransformComponent::class.java]?.apply {
            setPosition(centerM)
            setQuaternion(orientQ)
            setScaleVector(Vector3(ringU * 0.92f, ringV * 0.92f, 0.01f))
        }

        // Hide legacy AABB box when exact 3D contact ring + patch are active so the ring stays razor sharp
        rig.interferenceEntity.enabled = false
    } else if (region != null) {
        rig.contactRingEntity.enabled = false
        rig.contactPatchEntity.enabled = false
        rig.interferenceEntity.enabled = true
        val c = region.center
        val pulseScale = 1.0f + 0.12f * sin((blockedAgeMs / 180f) * PI.toFloat())
        rig.interferenceEntity.components[TransformComponent::class.java]?.apply {
            setPosition(Vector3(c.x * scale, c.y * scale, c.z * scale))
            setScaleVector(
                Vector3(
                    (region.sizeX * scale * pulseScale).coerceAtLeast(0.016f),
                    (region.sizeY * scale * pulseScale).coerceAtLeast(0.016f),
                    (region.sizeZ * scale * pulseScale).coerceAtLeast(0.016f),
                )
            )
        }
    } else {
        rig.contactRingEntity.enabled = false
        rig.contactPatchEntity.enabled = false
        rig.interferenceEntity.enabled = false
    }

    // 5. 3D Spatial Jade Guide Arrow (outward in Disassembly, inward toward socket in Reassembly)
    val hint = state.activeHint
    val hintPart = hint?.let { assembly.partById(it.partId) }
    val hintValid = hint != null && hintPart != null && (
        (!hint.isReassembly && hint.partId !in state.removedParts) ||
            (hint.isReassembly && hint.partId in state.removedParts)
        )
    if (hintValid) {
        val b = hintPart.mesh.boundsMm
        val axis = hint.axis
        val bobM = 0.014f + 0.010f * sin(((nowMs - hint.timestampMs) / 360f) * PI.toFloat())
        var offsetX = 0f
        var offsetY = 0f
        var offsetZ = 0f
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
        val baseX: Float
        val baseY: Float
        val baseZ: Float
        if (hint.isReassembly) {
            // Hover clearly above horizontal parts (or on the outer face for vertical parts) pointing into the socket
            val liftY = if (axis.dy == 0) b.maxY * scale + 0.026f else (if (axis.dy < 0) b.maxY else b.minY) * scale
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

    // 6. 3D Real-Time Millimeter Outer Caliper Ruler Lines (scales live with beamWidthMm / tenonLengthRatio)
    val ruler = rig.rulerRig
    if (state.showRuler) {
        ruler.root.enabled = true
        val ab = assembly.boundsMm
        val minX = ab.minX * scale
        val maxX = ab.maxX * scale
        val minY = ab.minY * scale
        val maxY = ab.maxY * scale
        val minZ = ab.minZ * scale
        val maxZ = ab.maxZ * scale
        val cx = (minX + maxX) * 0.5f
        val cy = (minY + maxY) * 0.5f
        val cz = (minZ + maxZ) * 0.5f
        val sx = (maxX - minX).coerceAtLeast(0.02f)
        val sy = (maxY - minY).coerceAtLeast(0.02f)
        val sz = (maxZ - minZ).coerceAtLeast(0.02f)
        val margin = 0.026f
        val railT = 0.0034f
        val capLen = 0.015f
        val capT = 0.0044f

        val rxY = minY - margin
        val rxZ = maxZ + margin
        ruler.xRail.components[TransformComponent::class.java]?.apply {
            setPosition(Vector3(cx, rxY, rxZ))
            setScaleVector(Vector3(sx, railT, railT))
        }
        ruler.xMinCap.components[TransformComponent::class.java]?.apply {
            setPosition(Vector3(minX, rxY, rxZ))
            setScaleVector(Vector3(capT, capLen, capT))
        }
        ruler.xMaxCap.components[TransformComponent::class.java]?.apply {
            setPosition(Vector3(maxX, rxY, rxZ))
            setScaleVector(Vector3(capT, capLen, capT))
        }

        val ryX = maxX + margin
        val ryZ = maxZ + margin
        ruler.yRail.components[TransformComponent::class.java]?.apply {
            setPosition(Vector3(ryX, cy, ryZ))
            setScaleVector(Vector3(railT, sy, railT))
        }
        ruler.yMinCap.components[TransformComponent::class.java]?.apply {
            setPosition(Vector3(ryX, minY, ryZ))
            setScaleVector(Vector3(capLen, capT, capT))
        }
        ruler.yMaxCap.components[TransformComponent::class.java]?.apply {
            setPosition(Vector3(ryX, maxY, ryZ))
            setScaleVector(Vector3(capLen, capT, capT))
        }

        val rzX = maxX + margin
        val rzY = minY - margin
        ruler.zRail.components[TransformComponent::class.java]?.apply {
            setPosition(Vector3(rzX, rzY, cz))
            setScaleVector(Vector3(railT, railT, sz))
        }
        ruler.zMinCap.components[TransformComponent::class.java]?.apply {
            setPosition(Vector3(rzX, rzY, minZ))
            setScaleVector(Vector3(capT, capLen, capT))
        }
        ruler.zMaxCap.components[TransformComponent::class.java]?.apply {
            setPosition(Vector3(rzX, rzY, maxZ))
            setScaleVector(Vector3(capT, capLen, capT))
        }
    } else {
        ruler.root.enabled = false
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
    val half = (deg * PI / 360.0)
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
