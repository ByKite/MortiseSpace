package com.bykite.mortisespace.ui.bench

import android.util.Log
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import com.bykite.mortisespace.render.MortiseMeshBridge
import com.bykite.mortisespace.render.ProceduralMaterialLibrary
import com.bykite.mortisespace.state.LeftTab
import com.bykite.mortisespace.state.MortiseStudioStore
import com.bykite.mortisespace.ui.theme.MortisePalette
import com.pico.spatial.core.ecs.BoundingBox
import com.pico.spatial.core.ecs.DirectionalLightComponent
import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.ecs.EnvironmentLightingSettingsComponent
import com.pico.spatial.core.ecs.ModelComponent
import com.pico.spatial.core.ecs.ModelEntity
import com.pico.spatial.core.ecs.PointLightComponent
import com.pico.spatial.core.ecs.TransformComponent
import com.pico.spatial.core.ecs.resource.MeshModel
import com.pico.spatial.core.ecs.resource.MeshResource
import com.pico.spatial.core.math.Color4
import com.pico.spatial.core.math.Quat
import com.pico.spatial.core.math.Vector2
import com.pico.spatial.core.math.Vector3
import com.pico.spatial.ui.design.Text
import com.pico.spatial.ui.design.windows.Toolbar
import com.pico.spatial.ui.foundation.content.SpatialView
import com.pico.spatial.ui.foundation.gesture.detectSpatialDragGesture
import com.pico.spatial.ui.platform.containers.LocalSpatialNavigator
import com.pico.spatial.ui.platform.containers.WindowContainerScope
import kotlinx.coroutines.delay
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

private const val TAG = "MortiseSpace"
private const val MAX_PART_SLOTS = 16
private const val BLOCKED_FLASH_MS = 4500L

private class PooledPartSlot(
    val meshResource: MeshResource,
    val solidEntity: ModelEntity,
    val xrayWireEntity: ModelEntity,
)

private class BenchSceneRig(
    val stageRoot: Entity,
    val partSlots: List<PooledPartSlot>,
    val interferenceEntity: ModelEntity,
    val guideArrowRoot: Entity,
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

    // Smooth animation driver (~60 Hz when animating, ~8 Hz idle to stay lightweight)
    LaunchedEffect(Unit) {
        var lastFrameMs = System.currentTimeMillis()
        while (true) {
            val now = System.currentTimeMillis()
            val dtSec = ((now - lastFrameMs).coerceIn(1L, 80L)) / 1000f
            lastFrameMs = now

            val cur = MortiseStudioStore.state.value
            val targetExplode = cur.explodeProgress
            val explodeDiff = targetExplode - animExplode
            val explodeMoving = kotlin.math.abs(explodeDiff) > 0.002f
            if (explodeMoving) {
                animExplode += explodeDiff * (dtSec * 10f).coerceAtMost(1f)
            } else if (animExplode != targetExplode) {
                animExplode = targetExplode
            }

            var slideMoving = false
            // Clear stale removed-part entries when joint resets
            val removedKeys = cur.removedParts.keys
            val staleKeys = removedProgress.keys.filter { it !in removedKeys }
            for (k in staleKeys) removedProgress.remove(k)
            for (k in removedKeys) {
                val p = removedProgress[k] ?: 0f
                if (p < 0.998f) {
                    removedProgress[k] = (p + dtSec * 3.2f).coerceAtMost(1f)
                    slideMoving = true
                }
            }

            if (cur.autoRotate) {
                MortiseStudioStore.nudgeStageAngles(deltaYaw = dtSec * 14f, deltaPitch = 0f)
            }

            val blockedActive = cur.blockedFeedback?.let { now - it.timestampMs < BLOCKED_FLASH_MS } == true
            val hintActive = cur.activeHint != null
            if (explodeMoving || slideMoving || cur.autoRotate || blockedActive || hintActive) {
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
                    detectSpatialDragGesture(
                        context = context,
                        onDrag = { drag ->
                            MortiseStudioStore.toggleAutoRotate(false)
                            MortiseStudioStore.nudgeStageAngles(
                                deltaYaw = drag.dragAmount.x * 180f,
                                deltaPitch = -drag.dragAmount.y * 140f,
                            )
                        },
                    )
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

                // Dark charred walnut + brass inlay craft plinth floating cleanly under the sculpture
                val plinthGroup = Entity().apply {
                    setName("craft_plinth")
                    components.set(TransformComponent(Vector3(0f, -0.232f, 0f), Quat.identity(), Vector3.ONE))
                }
                // SDK 6.3.4 verified signature: createCylinder(height, radius)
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

                // Stage root hosting pooled mortise timber parts + X-ray wireframes + interference + guide arrow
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
                            species = com.bykite.mortisespace.mortisecore.WoodSpecies.BLACK_WALNUT,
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

                    stageRoot.addChild(solid)
                    stageRoot.addChild(wire)
                    PooledPartSlot(meshRes, solid, wire)
                }

                val interferenceMesh = MeshResource.createBox(Vector3(1f, 1f, 1f)).apply { toGlobal() }
                val interferenceEntity = ModelEntity(
                    interferenceMesh,
                    ProceduralMaterialLibrary.interferenceBoxMaterial,
                ).apply {
                    setName("interference_highlight")
                    enabled = false
                    components.set(TransformComponent(Vector3.ZERO, Quat.identity(), Vector3.ONE))
                }
                stageRoot.addChild(interferenceEntity)

                // 3D Spatial Jade Guide Arrow (aligned along local +Y; rotated to PullAxis on Hint)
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

                val rig = BenchSceneRig(
                    stageRoot = stageRoot,
                    partSlots = slots,
                    interferenceEntity = interferenceEntity,
                    guideArrowRoot = guideArrowRoot,
                    plinthEntity = plinthGroup,
                )
                syncRigToState(rig, MortiseStudioStore.state.value, animExplode, removedProgress, System.currentTimeMillis())
                sceneRig = rig
                Log.e(TAG, "SpatialView initialized: pooled ${slots.size} timber slots + lighting + plinth")
            },
            update = { _, _ ->
                val rig = sceneRig ?: return@SpatialView
                // Trigger recomposition dependency on animTickMs / animExplode / uiState
                syncRigToState(rig, uiState, animExplode, removedProgress, animTickMs)
            },
        )

        // Compact floating bottom dock inside the Volumetric window for instant tactile control
        Toolbar(cornerSize = 40.dp) {
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(32.dp))
                    .background(MortisePalette.DockSurface)
                    .border(1.dp, MortisePalette.BrassAccent.copy(alpha = 0.45f), RoundedCornerShape(32.dp))
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(7.dp),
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
                        text = "${uiState.jointType.displayNameZh} · ${uiState.assembly.parts.size}件",
                        color = MortisePalette.DockText,
                        fontSize = 13.5.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                }

                DockChipButton(
                    label = if (uiState.explodeProgress > 0.15f) "合拢" else "爆炸视图",
                    semanticId = "dock_toggle_explode",
                    active = uiState.explodeProgress > 0.15f,
                    onClick = {
                        MortiseStudioStore.setExplodeProgress(if (uiState.explodeProgress > 0.15f) 0f else 0.78f)
                    },
                )

                DockChipButton(
                    label = if (uiState.xrayMode) "X光:开" else "X光剖切",
                    semanticId = "dock_toggle_xray",
                    active = uiState.xrayMode,
                    onClick = { MortiseStudioStore.toggleXray() },
                )

                DockChipButton(
                    label = if (uiState.autoRotate) "停转" else "慢转",
                    semanticId = "dock_toggle_rotate",
                    active = uiState.autoRotate,
                    onClick = { MortiseStudioStore.toggleAutoRotate() },
                )

                DockChipButton(
                    label = "双侧窗",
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

@Composable
private fun DockChipButton(
    label: String,
    semanticId: String,
    active: Boolean,
    onClick: () -> Unit,
) {
    val bg = if (active) MortisePalette.CinnabarSeal else MortisePalette.DockChip
    val border = if (active) MortisePalette.BrassAccent else MortisePalette.DockMuted.copy(alpha = 0.25f)
    Box(
        modifier = Modifier
            .semantics { contentDescription = semanticId }
            .clip(RoundedCornerShape(22.dp))
            .background(bg)
            .border(1.dp, border, RoundedCornerShape(22.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 11.dp, vertical = 7.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            color = MortisePalette.DockText,
            fontSize = 13.sp,
            fontWeight = FontWeight.Medium,
        )
    }
}

private fun syncRigToState(
    rig: BenchSceneRig,
    state: com.bykite.mortisespace.state.MortiseStudioUiState,
    animExplode: Float,
    removedProgress: Map<String, Float>,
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

    // 3. Position & shade each timber slot + X-ray wireframe overlay
    val blocked = state.blockedFeedback
    val blockedAgeMs = blocked?.let { nowMs - it.timestampMs } ?: Long.MAX_VALUE
    val activeBlocked = blocked?.takeIf { blockedAgeMs in 0L until BLOCKED_FLASH_MS }

    for (i in rig.partSlots.indices) {
        val slot = rig.partSlots[i]
        if (i >= assembly.parts.size) {
            slot.solidEntity.enabled = false
            slot.xrayWireEntity.enabled = false
            continue
        }

        val part = assembly.parts[i]
        val isSelected = state.leftTab == LeftTab.CHALLENGE && part.id == state.selectedPartId
        val isBlockedPart = activeBlocked?.partId == part.id

        // Exploded displacement
        val expDistM = part.explodeDistanceMm * scale * animExplode
        var px = part.explodeDirection.x * expDistM
        var py = part.explodeDirection.y * expDistM
        var pz = part.explodeDirection.z * expDistM

        // Challenge extracted part slide-out
        val pullAxis = state.removedParts[part.id]
        if (pullAxis != null) {
            val t = removedProgress[part.id] ?: 1f
            val ease = 1f - (1f - t) * (1f - t)
            val slideDistM = (part.explodeDistanceMm * 1.45f) * scale * ease
            px += pullAxis.dx * slideDistM
            py += pullAxis.dy * slideDistM
            pz += pullAxis.dz * slideDistM
        }

        // Blocked recoil strictly clamped to SAT freeTravelMm forward & oppositeFreeTravelMm backward (zero penetration)
        if (activeBlocked != null && isBlockedPart) {
            val offsetM = com.bykite.mortisespace.mortisecore.InterferenceEngine.computeBlockedRecoilOffsetMm(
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
    }

    // 4. Interference contact red glowing box
    val region = activeBlocked?.contactRegionMm
    if (region != null) {
        rig.interferenceEntity.enabled = true
        val c = region.center
        val pulseScale = 1.0f + 0.14f * sin((blockedAgeMs / 180f) * PI.toFloat())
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
        rig.interferenceEntity.enabled = false
    }

    // 5. 3D Spatial Jade Guide Arrow for Solver Hint
    val hint = state.activeHint
    val hintPart = hint?.let { assembly.partById(it.partId) }
    if (hint != null && hintPart != null && hint.partId !in state.removedParts) {
        val b = hintPart.mesh.boundsMm
        val axis = hint.axis
        val bobM = 0.014f + 0.010f * sin(((nowMs - hint.timestampMs) / 360f) * PI.toFloat())
        val baseX = (if (axis.dx > 0f) b.maxX else if (axis.dx < 0f) b.minX else b.center.x) * scale + axis.dx * bobM
        val baseY = (if (axis.dy > 0f) b.maxY else if (axis.dy < 0f) b.minY else b.center.y) * scale + axis.dy * bobM
        val baseZ = (if (axis.dz > 0f) b.maxZ else if (axis.dz < 0f) b.minZ else b.center.z) * scale + axis.dz * bobM
        rig.guideArrowRoot.enabled = true
        rig.guideArrowRoot.components[TransformComponent::class.java]?.apply {
            setPosition(Vector3(baseX, baseY, baseZ))
            setQuaternion(quatAlignPlusYToAxis(axis))
        }
    } else {
        rig.guideArrowRoot.enabled = false
    }
}

private fun quatAlignPlusYToAxis(axis: com.bykite.mortisespace.mortisecore.PullAxis): Quat = when (axis) {
    com.bykite.mortisespace.mortisecore.PullAxis.POS_Y -> Quat.identity()
    com.bykite.mortisespace.mortisecore.PullAxis.NEG_Y -> quatFromAxisDeg(1f, 0f, 0f, 180f)
    com.bykite.mortisespace.mortisecore.PullAxis.POS_X -> quatFromAxisDeg(0f, 0f, 1f, -90f)
    com.bykite.mortisespace.mortisecore.PullAxis.NEG_X -> quatFromAxisDeg(0f, 0f, 1f, 90f)
    com.bykite.mortisespace.mortisecore.PullAxis.POS_Z -> quatFromAxisDeg(1f, 0f, 0f, 90f)
    com.bykite.mortisespace.mortisecore.PullAxis.NEG_Z -> quatFromAxisDeg(1f, 0f, 0f, -90f)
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
