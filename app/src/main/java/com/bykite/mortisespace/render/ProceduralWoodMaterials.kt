package com.bykite.mortisespace.render

import android.app.ActivityManager
import android.content.Context
import android.os.SystemClock
import android.graphics.BitmapFactory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import android.graphics.Bitmap
import android.util.Log
import com.bykite.mortisespace.mortisecore.Aabb3f
import com.bykite.mortisespace.mortisecore.ContactKind
import com.bykite.mortisespace.mortisecore.ContactPatch
import com.bykite.mortisespace.mortisecore.PartMesh
import com.bykite.mortisespace.mortisecore.Vec3f
import com.bykite.mortisespace.mortisecore.WoodSpecies
import com.pico.spatial.core.ecs.BoundingBox
import com.pico.spatial.core.ecs.resource.BlendingMode
import com.pico.spatial.core.ecs.resource.Material
import com.pico.spatial.core.ecs.resource.MaterialCullingMode
import com.pico.spatial.core.ecs.resource.MaterialTextureParameter
import com.pico.spatial.core.ecs.resource.MaterialTextureSampler
import com.pico.spatial.core.ecs.resource.MeshModel
import com.pico.spatial.core.ecs.resource.PhysicallyBasedMaterial
import com.pico.spatial.core.ecs.resource.ResourceLoadingException
import com.pico.spatial.core.ecs.resource.SamplerMagFilter
import com.pico.spatial.core.ecs.resource.SamplerMinFilter
import com.pico.spatial.core.ecs.resource.SamplerWrapMode
import com.pico.spatial.core.ecs.resource.TextureColorSpace
import com.pico.spatial.core.ecs.resource.TextureCreateOption
import com.pico.spatial.core.ecs.resource.TextureMipmapMode
import com.pico.spatial.core.ecs.resource.TextureResource
import com.pico.spatial.core.ecs.resource.UnlitMaterial
import com.pico.spatial.core.math.Color4
import com.pico.spatial.core.math.Vector2
import com.pico.spatial.core.math.Vector3
import com.pico.spatial.core.math.Vector4
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.sin
import kotlin.math.sqrt

// During device boot the compositor and app share a small memory pool. Yield while headroom is low.
internal fun waitForRoom(smallBoot: Boolean, freeBytes: Long, waitedMs: Long): Boolean =
    smallBoot && freeBytes in 1L until (900L shl 20) && waitedMs < 12_000L

// A cold restart can briefly leave less than one full mip chain in the shared texture pool.
internal class WoodTextureBudget(lowMemory: Boolean = false, bootingSmallDevice: Boolean = false) {
    private var sample = when {
        lowMemory -> 4
        bootingSmallDevice -> 2
        else -> 1
    }

    suspend fun <T> upload(layer: suspend (Int) -> T): T {
        while (true) {
            try {
                return layer(sample)
            } catch (e: ResourceLoadingException) {
                if (e.errorCode != ResourceLoadingException.ResourceErrorCode.NO_MEMORY || sample >= 8) throw e
                sample = if (sample == 1) 4 else 8
                delay(650L)
            }
        }
    }
}

/**
 * Offline PBR woodcraft material library (albedo + micro-relief tangent normal +
 * per-pore roughness + cavity AO LUT + concentric end-grain caps + brushed brass).
 *
 * All GPU resources are created once and marked `.toGlobal()`.
 */
object ProceduralMaterialLibrary {

    private const val TAG = "MortiseSpace"
    private const val TEX_SIZE = 128

    @Volatile
    private var initialized = false

    private val textures = HashMap<String, TextureResource>()
    private val solidMaterials = HashMap<WoodSpecies, PhysicallyBasedMaterial>()
    private val selectedMaterials = HashMap<WoodSpecies, PhysicallyBasedMaterial>()
    private val blockedTimberMaterials = HashMap<WoodSpecies, PhysicallyBasedMaterial>()
    private val blockerGlowMaterials = HashMap<WoodSpecies, PhysicallyBasedMaterial>()
    private val xrayGhostMaterials = HashMap<WoodSpecies, PhysicallyBasedMaterial>()
    private val sectionCapMaterials = HashMap<WoodSpecies, PhysicallyBasedMaterial>()
    private val creaseLineMaterials = HashMap<WoodSpecies, UnlitMaterial>()

    lateinit var shadeMaterial: UnlitMaterial
        private set
    lateinit var creaseLineDefaultMaterial: UnlitMaterial
        private set
    lateinit var creaseLineSelectedMaterial: UnlitMaterial
        private set
    lateinit var creaseLineBlockerMaterial: UnlitMaterial
        private set
    lateinit var futureDeadlockGhostMaterial: PhysicallyBasedMaterial
        private set
    lateinit var interferenceBoxMaterial: UnlitMaterial
        private set
    lateinit var contactRingMaterial: UnlitMaterial
        private set
    lateinit var contactPatchMaterial: UnlitMaterial
        private set
    lateinit var contactArrowMaterial: UnlitMaterial
        private set
    lateinit var slicePlaneFrameMaterial: UnlitMaterial
        private set
    lateinit var rulerRailMaterial: UnlitMaterial
        private set
    lateinit var rulerTickMaterial: UnlitMaterial
        private set
    lateinit var plinthWoodMaterial: PhysicallyBasedMaterial
        private set
    lateinit var stopBrass: PhysicallyBasedMaterial
        private set
    lateinit var plinthBrassRingMaterial: PhysicallyBasedMaterial
        private set
    lateinit var guideArrowMaterial: PhysicallyBasedMaterial
        private set

    // The room probe can dominate the small task lights. Apply local exposure to the original tint,
    // never to the previous frame. Leave the contact overlay and diagnostic glass legible.
    private val finishes = mutableListOf<Pair<PhysicallyBasedMaterial, Color4>>()

    private fun PhysicallyBasedMaterial.finish(tint: Color4) {
        setBaseColor(tint)
        finishes.add(this to tint)
    }

    fun exposeTimber(day: Float) {
        val gain = com.bykite.mortisespace.mortisecore.timberExposure(day)
        for ((material, original) in finishes) {
            material.setBaseColor(Color4(original.red*gain.x, original.green*gain.y, original.blue*gain.z, original.alpha))
        }
    }

    private val uploadLock = Mutex()

    suspend fun ensureInitialized(context: Context) = uploadLock.withLock {
        if (initialized) return@withLock
        val startMs = System.currentTimeMillis()

        val repeatSampler = MaterialTextureSampler().apply {
            sWrapMode = SamplerWrapMode.REPEAT
            tWrapMode = SamplerWrapMode.REPEAT
            magFilter = SamplerMagFilter.LINEAR
            minFilter = SamplerMinFilter.LINEAR_MIPMAP_LINEAR
        }
        val clampLinearSampler = MaterialTextureSampler().apply {
            sWrapMode = SamplerWrapMode.CLAMP_TO_EDGE
            tWrapMode = SamplerWrapMode.CLAMP_TO_EDGE
            magFilter = SamplerMagFilter.LINEAR
            minFilter = SamplerMinFilter.LINEAR
        }

        var peakBitmapBytes = 0
        val assets = context.assets
        val memory = ActivityManager.MemoryInfo()
        val manager = context.getSystemService(ActivityManager::class.java)
        manager?.getMemoryInfo(memory)
        val smallBoot = memory.totalMem in 1L..(4L shl 30) && SystemClock.elapsedRealtime() < 120_000L
        val start = SystemClock.elapsedRealtime()
        while (manager != null && waitForRoom(smallBoot, memory.availMem, SystemClock.elapsedRealtime()-start)) {
            delay(500)
            manager.getMemoryInfo(memory)
        }
        val budget = WoodTextureBudget(memory.lowMemory, smallBoot)
        finishes.clear()
        Log.i(TAG, "Wood startup lowMemory=${memory.lowMemory} smallBoot=$smallBoot waitMs=${SystemClock.elapsedRealtime()-start}")

        val aoLutTex = createGlobalTexture("tex_cavity_ao_lut", generateAoLutBitmap(), srgb = false, mipmaps = false)
        textures["ao_lut"] = aoLutTex
        val aoParam = MaterialTextureParameter(aoLutTex, clampLinearSampler, 1)

        for (species in WoodSpecies.entries) {
            // Upload and recycle one wood layer before decoding the next. No textures at process start.
            val brass = if (species == WoodSpecies.BRUSHED_BRASS) generateBrassMaps() else null
            suspend fun layer(file: String, key: String, generated: Bitmap? = null): TextureResource {
                val name = "tex_${species.id}_$key"
                if (generated != null) return createGlobalTexture(name, generated, key == "albedo", true)
                return budget.upload { sample ->
                    val bitmap = withContext(Dispatchers.IO) {
                        val options = BitmapFactory.Options().apply { inSampleSize = sample }
                        assets.open("wood/${species.id}_$file.png").use {
                            checkNotNull(BitmapFactory.decodeStream(it, null, options)) { "Cannot decode ${species.id}_$file" }
                        }
                    }
                    if (sample > 1) Log.w(TAG, "$name downsample=$sample (memory budget)")
                    peakBitmapBytes = maxOf(peakBitmapBytes, bitmap.allocationByteCount)
                    createGlobalTexture(name, bitmap, srgb = key == "albedo", mipmaps = true)
                }
            }
            val albedoTex = layer("Diffuse", "albedo", brass?.albedo)
            val normalTex = layer("nor_gl", "normal", brass?.normal)
            val roughTex = layer("Rough", "rough", brass?.roughness)
            textures["${species.id}_albedo"] = albedoTex
            textures["${species.id}_normal"] = normalTex
            textures["${species.id}_rough"] = roughTex

            val albedoParam = MaterialTextureParameter(albedoTex, repeatSampler, 0)
            val normalParam = MaterialTextureParameter(normalTex, repeatSampler, 0)
            val roughParam = MaterialTextureParameter(roughTex, repeatSampler, 0)

            delay(1)
            val (roughScalar, metalScalar, normalScale, tint) = when (species) {
                WoodSpecies.BLACK_WALNUT -> Quadruple(0.94f, 0f, 0.62f, Color4(1.0f, 0.68f, 0.46f, 1f))
                WoodSpecies.ROSEWOOD -> Quadruple(0.96f, 0f, 0.64f, Color4(1.0f, 0.84f, 0.73f, 1f))
                WoodSpecies.MAPLE -> Quadruple(0.97f, 0f, 0.47f, Color4(0.84f, 0.72f, 0.56f, 1f))
                WoodSpecies.BRUSHED_BRASS -> Quadruple(0.26f, 0.72f, 0.62f, Color4(1.0f, 0.96f, 0.84f, 1.0f))
            }

            fun configureBasePbr(mat: PhysicallyBasedMaterial) {
                mat.setBaseColorTextureParameter(albedoParam)
                // A small diffuse floor retains the grain against dim passthrough backgrounds.
                if (species != WoodSpecies.BRUSHED_BRASS) {
                    mat.setEmissiveTextureParameter(albedoParam)
                    mat.setEmissiveColor(Color4(.031f, .026f, .020f, 1f))
                }
                mat.setNormalTextureParameter(normalParam)
                mat.setRoughnessTextureParameter(roughParam)
                mat.setAmbientOcclusionTextureParameter(aoParam)
                mat.setAmbientOcclusion(1.0f)
                mat.setNormalScale(normalScale)
                mat.setSpecularAntiAliasingVariance(0.12f)
                mat.setSpecularAntiAliasingThreshold(0.15f)
                mat.setCullingMode(MaterialCullingMode.BACK)
            }

            // 1. Default museum finish
            solidMaterials[species] = PhysicallyBasedMaterial.create(BlendingMode.OPAQUE).apply {
                configureBasePbr(this)
                finish(tint)
                setRoughness(roughScalar)
                setMetallic(metalScalar)
                toGlobal()
            }

            // 2. Selected part: subtle warm oiled champagne sheen (preserves full wood grain)
            selectedMaterials[species] = PhysicallyBasedMaterial.create(BlendingMode.OPAQUE).apply {
                configureBasePbr(this)
                finish(tint)
                setRoughness((roughScalar - 0.025f).coerceAtLeast(0.15f))
                setMetallic(metalScalar)
                setEmissiveColor(Color4(.18f, .122f, .068f, 1.0f))
                toGlobal()
            }

            // 3. Wood-preserving blocked timber highlight (NO flat salmon slab; keeps grain & pores sharp!)
            blockedTimberMaterials[species] = PhysicallyBasedMaterial.create(BlendingMode.OPAQUE).apply {
                configureBasePbr(this)
                finish(Color4(1.0f, 0.74f, 0.66f, 1.0f))
                setRoughness((roughScalar - 0.025f).coerceAtLeast(0.18f))
                setMetallic(metalScalar)
                setEmissiveColor(Color4(0.28f, 0.055f, 0.028f, 1.0f))
                toGlobal()
            }

            // 4. Blocking part emphasis during Dark-Lock Diagnosis ("是谁卡住了我")
            blockerGlowMaterials[species] = PhysicallyBasedMaterial.create(BlendingMode.OPAQUE).apply {
                configureBasePbr(this)
                finish(Color4(1.0f, 0.88f, 0.72f, 1.0f))
                setRoughness((roughScalar - 0.025f).coerceAtLeast(0.16f))
                setMetallic(metalScalar)
                setEmissiveColor(Color4(0.24f, 0.12f, 0.03f, 1.0f))
                toGlobal()
            }

            // 5. Selective-transparency & X-ray glass-amber timber
            val xrayColor = when (species) {
                WoodSpecies.BLACK_WALNUT -> Color4(0.60f, 0.45f, 0.36f, 0.52f)
                WoodSpecies.ROSEWOOD -> Color4(0.92f, 0.50f, 0.32f, 0.49f)
                WoodSpecies.MAPLE -> Color4(0.96f, 0.87f, 0.70f, 0.46f)
                WoodSpecies.BRUSHED_BRASS -> Color4(0.98f, 0.83f, 0.40f, 0.36f)
            }
            xrayGhostMaterials[species] = PhysicallyBasedMaterial.create(BlendingMode.TRANSPARENT).apply {
                setBaseColor(xrayColor)
                setBaseColorTextureParameter(albedoParam)
                setOpacity(xrayColor.alpha)
                setRoughness(0.24f)
                setMetallic(if (species == WoodSpecies.BRUSHED_BRASS) 0.55f else 0.04f)
                setEmissiveColor(Color4(xrayColor.red * 0.22f, xrayColor.green * 0.20f, xrayColor.blue * 0.16f, 1.0f))
                setDepthWrite(false)
                setCullingMode(MaterialCullingMode.BACK)
                toGlobal()
            }

            // 6. Live cross-section concentric end-grain cap material
            sectionCapMaterials[species] = PhysicallyBasedMaterial.create(BlendingMode.OPAQUE).apply {
                finish(tint)
                setBaseColorTextureParameter(albedoParam)
                setNormalTextureParameter(normalParam)
                setNormalScale(0.26f)
                setRoughness(if (species == WoodSpecies.BRUSHED_BRASS) 0.26f else 0.54f)
                setMetallic(metalScalar)
                setSpecularAntiAliasingVariance(0.18f)
                setSpecularAntiAliasingThreshold(0.15f)
                setEmissiveColor(Color4(0.045f, 0.032f, 0.018f, 1.0f))
                setCullingMode(MaterialCullingMode.NONE)
                toGlobal()
            }
        }

        // Clean technical blueprint crease-tube materials (filled thin tubes, zero noisy voxel diagonals!)
        creaseLineDefaultMaterial = UnlitMaterial.create(BlendingMode.TRANSPARENT).apply {
            setBaseColor(Color4(0.95f, 0.83f, 0.54f, 0.78f))
            setOpacity(0.78f)
            setDepthWrite(false)
            setCullingMode(MaterialCullingMode.NONE)
            toGlobal()
        }
        val creaseHueMap = mapOf(
            WoodSpecies.BLACK_WALNUT to Color4(0.96f, 0.82f, 0.48f, 0.80f),
            WoodSpecies.ROSEWOOD to Color4(0.98f, 0.54f, 0.36f, 0.82f),
            WoodSpecies.MAPLE to Color4(0.95f, 0.96f, 0.98f, 0.76f),
            WoodSpecies.BRUSHED_BRASS to Color4(0.28f, 0.94f, 0.78f, 0.88f),
        )
        for ((species, col) in creaseHueMap) {
            creaseLineMaterials[species] = UnlitMaterial.create(BlendingMode.TRANSPARENT).apply {
                setBaseColor(col)
                setOpacity(col.alpha)
                setDepthWrite(false)
                setCullingMode(MaterialCullingMode.NONE)
                toGlobal()
            }
        }
        delay(1)
        creaseLineSelectedMaterial = UnlitMaterial.create(BlendingMode.TRANSPARENT).apply {
            setBaseColor(Color4(0.28f, 0.96f, 0.82f, 0.95f))
            setOpacity(0.95f)
            setDepthWrite(false)
            setCullingMode(MaterialCullingMode.NONE)
            toGlobal()
        }
        creaseLineBlockerMaterial = UnlitMaterial.create(BlendingMode.TRANSPARENT).apply {
            setBaseColor(Color4(1.0f, 0.34f, 0.22f, 0.96f))
            setOpacity(0.96f)
            setDepthWrite(false)
            setDepthTest(false)
            setCullingMode(MaterialCullingMode.NONE)
            toGlobal()
        }

        // "一步之后" Future-Deadlock Amber Ghost material
        futureDeadlockGhostMaterial = PhysicallyBasedMaterial.create(BlendingMode.TRANSPARENT).apply {
            setBaseColor(Color4(1.0f, 0.66f, 0.18f, 0.46f))
            setOpacity(0.46f)
            setRoughness(0.22f)
            setMetallic(0.12f)
            setEmissiveColor(Color4(0.75f, 0.38f, 0.06f, 1.0f))
            setDepthWrite(false)
            setCullingMode(MaterialCullingMode.BACK)
            toGlobal()
        }

        val ramp = Bitmap.createBitmap(128,1,Bitmap.Config.ARGB_8888)
        for (i in 0..127) ramp.setPixel(i,0,(i shl 24) or 0x0c0704)
        val shadeTex = createGlobalTexture("joint_penumbra", ramp, srgb = true, mipmaps = false)
        textures["shade"] = shadeTex
        shadeMaterial = UnlitMaterial.create(BlendingMode.TRANSPARENT).apply {
            setBaseColor(Color4(1f,1f,1f,1f))
            setBaseColorTextureParameter(MaterialTextureParameter(shadeTex, clampLinearSampler, 0))
            setOpacity(1f)
            setDepthWrite(false)
            setDepthTest(true)
            setCullingMode(MaterialCullingMode.BACK)
            toGlobal()
        }
        interferenceBoxMaterial = UnlitMaterial.create(BlendingMode.TRANSPARENT).apply {
            setBaseColor(Color4(0.98f, 0.24f, 0.16f, 0.32f))
            setOpacity(0.32f)
            setDepthWrite(false)
            setDepthTest(false)
            setCullingMode(MaterialCullingMode.NONE)
            toGlobal()
        }

        contactRingMaterial = UnlitMaterial.create(BlendingMode.TRANSPARENT).apply {
            setBaseColor(Color4(1.0f, 0.24f, 0.14f, 0.96f))
            setOpacity(0.96f)
            setDepthWrite(false)
            setDepthTest(false)
            setCullingMode(MaterialCullingMode.NONE)
            toGlobal()
        }

        contactPatchMaterial = UnlitMaterial.create(BlendingMode.TRANSPARENT).apply {
            setBaseColor(Color4(1.0f, 0.085f, 0.028f, 1f))
            setOpacity(1f)
            setDepthWrite(false)
            setDepthTest(false)
            setCullingMode(MaterialCullingMode.NONE)
            toGlobal()
        }

        contactArrowMaterial = UnlitMaterial.create(BlendingMode.OPAQUE).apply {
            setBaseColor(Color4(1.0f, 0.34f, 0.20f, 1.0f))
            setDepthTest(false)
            setCullingMode(MaterialCullingMode.NONE)
            toGlobal()
        }

        slicePlaneFrameMaterial = UnlitMaterial.create(BlendingMode.TRANSPARENT).apply {
            setBaseColor(Color4(0.26f, 0.86f, 0.68f, 0.09f))
            setOpacity(0.09f)
            setDepthWrite(false)
            setCullingMode(MaterialCullingMode.NONE)
            toGlobal()
        }

        rulerRailMaterial = UnlitMaterial.create(BlendingMode.TRANSPARENT).apply {
            setBaseColor(Color4(0.94f, 0.78f, 0.42f, 0.90f))
            setOpacity(0.90f)
            setDepthWrite(true)
            setCullingMode(MaterialCullingMode.NONE)
            toGlobal()
        }

        rulerTickMaterial = UnlitMaterial.create(BlendingMode.OPAQUE).apply {
            setBaseColor(Color4(0.88f, 0.34f, 0.22f, 1.0f))
            setCullingMode(MaterialCullingMode.NONE)
            toGlobal()
        }

        val plinthMaps = withContext(Dispatchers.Default) { generatePlinthMaps() }
        val plinthAlbedoTex = createGlobalTexture("tex_plinth_albedo", plinthMaps.albedo, srgb = true, mipmaps = true)
        val plinthNormalTex = createGlobalTexture("tex_plinth_normal", plinthMaps.normal, srgb = false, mipmaps = true)
        textures["plinth_albedo"] = plinthAlbedoTex
        textures["plinth_normal"] = plinthNormalTex

        plinthWoodMaterial = PhysicallyBasedMaterial.create(BlendingMode.OPAQUE).apply {
            setBaseColor(Color4(1.0f, 0.98f, 0.95f, 1.0f))
            setBaseColorTextureParameter(MaterialTextureParameter(plinthAlbedoTex, repeatSampler, 0))
            setNormalTextureParameter(MaterialTextureParameter(plinthNormalTex, repeatSampler, 0))
            setNormalScale(0.45f)
            setRoughness(0.64f)
            setMetallic(0.05f)
            setSpecularAntiAliasingVariance(0.18f)
            setSpecularAntiAliasingThreshold(0.15f)
            toGlobal()
        }

        stopBrass = PhysicallyBasedMaterial.create(BlendingMode.OPAQUE).apply {
            setBaseColor(Color4(.94f,.63f,.27f,1f))
            setMetallic(.52f)
            setRoughness(.32f)
            toGlobal()
        }

        plinthBrassRingMaterial = PhysicallyBasedMaterial.create(BlendingMode.OPAQUE).apply {
            setBaseColor(Color4(0.86f, 0.69f, 0.35f, 1.0f))
            setRoughness(0.26f)
            setMetallic(0.88f)
            setSpecularAntiAliasingVariance(0.18f)
            setSpecularAntiAliasingThreshold(0.15f)
            toGlobal()
        }

        guideArrowMaterial = PhysicallyBasedMaterial.create(BlendingMode.OPAQUE).apply {
            setBaseColor(Color4(0.16f, 0.82f, 0.60f, 1.0f))
            setEmissiveColor(Color4(0.08f, 0.36f, 0.25f, 1.0f))
            setRoughness(0.30f)
            setMetallic(0.18f)
            toGlobal()
        }

        initialized = true
        val nowMs = System.currentTimeMillis()
        Log.e(
            TAG,
            "ProceduralMaterialLibrary v3.0 initialized in ${nowMs - startMs}ms (largest bitmap=$peakBitmapBytes bytes, wood atlas 1536px)",
        )
    }

    fun materialFor(
        species: WoodSpecies,
        xrayMode: Boolean,
        isSelected: Boolean,
        isBlockedTarget: Boolean,
        isDirectBlocker: Boolean = false,
        selectiveGhost: Boolean = false,
        isFutureDeadlocked: Boolean = false,
    ): Material {
        check(initialized)
        if (isFutureDeadlocked) return futureDeadlockGhostMaterial
        if (isBlockedTarget) return blockedTimberMaterials[species]!!
        if (isDirectBlocker) return blockerGlowMaterials[species]!!
        if (xrayMode || selectiveGhost) return xrayGhostMaterials[species]!!
        return if (isSelected) selectedMaterials[species]!! else solidMaterials[species]!!
    }

    fun sectionCapMaterialFor(species: WoodSpecies): PhysicallyBasedMaterial {
        check(initialized)
        return sectionCapMaterials[species]!!
    }

    fun creaseLineMaterialFor(
        species: WoodSpecies,
        isSelected: Boolean,
        isBlocker: Boolean = false,
    ): UnlitMaterial {
        check(initialized)
        if (isBlocker) return creaseLineBlockerMaterial
        if (isSelected) return creaseLineSelectedMaterial
        return creaseLineMaterials[species] ?: creaseLineDefaultMaterial
    }

    private data class Quadruple<A, B, C, D>(val first: A, val second: B, val third: C, val fourth: D)
    private data class PbrMapTriple(val albedo: Bitmap, val normal: Bitmap, val roughness: Bitmap)

    private fun createGlobalTexture(
        name: String,
        bitmap: Bitmap,
        srgb: Boolean,
        mipmaps: Boolean,
    ): TextureResource {
        val opt = TextureCreateOption().apply {
            this.name = name
            colorSpace = if (srgb) TextureColorSpace.SRGB else TextureColorSpace.RAW
            mipmapMode = if (mipmaps) TextureMipmapMode.GENERATE_ALL else TextureMipmapMode.NONE
        }
        return try {
            TextureResource.create(bitmap, opt).apply { toGlobal() }
        } finally {
            if (!bitmap.isRecycled) bitmap.recycle()
        }
    }

    private fun generateBrassMaps(): PbrMapTriple {
        val albedoPx = IntArray(TEX_SIZE * TEX_SIZE)
        val roughPx = IntArray(TEX_SIZE * TEX_SIZE)
        val height = FloatArray(TEX_SIZE * TEX_SIZE)
        val normalStrength = 1.95f
        fillBrushedBrassMaps(albedoPx, roughPx, height, seed = 808)

        val albedoBmp = Bitmap.createBitmap(TEX_SIZE, TEX_SIZE, Bitmap.Config.ARGB_8888).apply {
            setPixels(albedoPx, 0, TEX_SIZE, 0, 0, TEX_SIZE, TEX_SIZE)
        }
        val roughBmp = Bitmap.createBitmap(TEX_SIZE, TEX_SIZE, Bitmap.Config.ARGB_8888).apply {
            setPixels(roughPx, 0, TEX_SIZE, 0, 0, TEX_SIZE, TEX_SIZE)
        }
        val normalBmp = heightFieldToNormalBitmap(height, TEX_SIZE, normalStrength)
        return PbrMapTriple(albedoBmp, normalBmp, roughBmp)
    }

    private fun generatePlinthMaps(): PbrMapTriple {
        val albedoPx = IntArray(TEX_SIZE * TEX_SIZE)
        val roughPx = IntArray(TEX_SIZE * TEX_SIZE)
        val height = FloatArray(TEX_SIZE * TEX_SIZE)
        fillWoodMaps(
            albedoPx, roughPx, height,
            seed = 505,
            cLight = floatArrayOf(62f, 47f, 38f),
            cDark = floatArrayOf(30f, 22f, 18f),
            cPore = floatArrayOf(18f, 13f, 10f),
            ringFreq = 7.0f,
            warpAmp = 1.3f,
            poreStrength = 0.20f,
            baseRough = 0.62f,
        )
        val albedoBmp = Bitmap.createBitmap(TEX_SIZE, TEX_SIZE, Bitmap.Config.ARGB_8888).apply {
            setPixels(albedoPx, 0, TEX_SIZE, 0, 0, TEX_SIZE, TEX_SIZE)
        }
        val roughBmp = Bitmap.createBitmap(TEX_SIZE, TEX_SIZE, Bitmap.Config.ARGB_8888).apply {
            setPixels(roughPx, 0, TEX_SIZE, 0, 0, TEX_SIZE, TEX_SIZE)
        }
        val normalBmp = heightFieldToNormalBitmap(height, TEX_SIZE, 1.4f)
        return PbrMapTriple(albedoBmp, normalBmp, roughBmp)
    }

    private fun generateAoLutBitmap(): Bitmap {
        val w = 64
        val h = 4
        val pixels = IntArray(w * h)
        for (y in 0 until h) {
            for (x in 0 until w) {
                val u = x.toFloat() / (w - 1)
                val lum = ((0.30f + u * 0.70f) * 255f).toInt().coerceIn(0, 255)
                pixels[y * w + x] = packRgb(lum, lum, lum)
            }
        }
        return Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).apply {
            setPixels(pixels, 0, w, 0, 0, w, h)
        }
    }

    private fun fillWoodMaps(
        albedoPx: IntArray,
        roughPx: IntArray,
        height: FloatArray,
        seed: Int,
        cLight: FloatArray,
        cDark: FloatArray,
        cPore: FloatArray,
        ringFreq: Float,
        warpAmp: Float,
        poreStrength: Float,
        baseRough: Float,
    ) {
        val twoPi = (2.0 * PI).toFloat()
        for (py in 0 until TEX_SIZE) {
            val v = py.toFloat() / TEX_SIZE
            for (px in 0 until TEX_SIZE) {
                val u = px.toFloat() / TEX_SIZE
                val idx = py * TEX_SIZE + px

                val nLow = periodicNoise(u, v, 2, 6, seed)
                val nMid = periodicNoise(u, v, 4, 12, seed + 17)
                val nFine = periodicNoise(u, v, 16, 48, seed + 31)

                val cathedral = sin(u * twoPi) * 0.22f + sin(u * twoPi * 2f + 1.1f) * 0.08f
                val ringPhase = (v * ringFreq + cathedral + (nLow - 0.5f) * warpAmp + (nMid - 0.5f) * 0.45f) * twoPi
                val rawRing = 0.5f + 0.5f * sin(ringPhase)
                val ringBlend = rawRing * rawRing * (3f - 2f * rawRing)

                var r = lerp(cDark[0], cLight[0], ringBlend)
                var g = lerp(cDark[1], cLight[1], ringBlend)
                var b = lerp(cDark[2], cLight[2], ringBlend)

                val poreMask = ((nFine - 0.52f).coerceAtLeast(0f) * 2.1f).coerceIn(0f, 1f) * poreStrength
                r = lerp(r, cPore[0], poreMask)
                g = lerp(g, cPore[1], poreMask)
                b = lerp(b, cPore[2], poreMask)

                val sheen = (nMid - 0.5f) * 14f
                albedoPx[idx] = packRgb(
                    (r + sheen).toInt().coerceIn(0, 255),
                    (g + sheen * 0.85f).toInt().coerceIn(0, 255),
                    (b + sheen * 0.70f).toInt().coerceIn(0, 255),
                )

                val rough = (baseRough + (1f - ringBlend) * 0.14f + poreMask * 0.36f + (nMid - 0.5f) * 0.06f)
                    .coerceIn(0.18f, 0.88f)
                val rv = (rough * 255f).toInt().coerceIn(0, 255)
                roughPx[idx] = packRgb(rv, rv, rv)
                height[idx] = 0.55f + (ringBlend - 0.5f) * 0.24f - poreMask * 0.65f + (nMid - 0.5f) * 0.08f
            }
        }
    }

    private fun fillBrushedBrassMaps(
        albedoPx: IntArray,
        roughPx: IntArray,
        height: FloatArray,
        seed: Int,
    ) {
        val twoPi = (2.0 * PI).toFloat()
        for (py in 0 until TEX_SIZE) {
            val v = py.toFloat() / TEX_SIZE
            for (px in 0 until TEX_SIZE) {
                val u = px.toFloat() / TEX_SIZE
                val idx = py * TEX_SIZE + px
                val brushFine = periodicNoise(u, v, 3, 64, seed)
                val brushMicro = periodicNoise(u, v, 6, 128, seed + 23)
                val patina = periodicNoise(u, v, 4, 4, seed + 41)
                val sheenBand = 0.5f + 0.5f * cos((v * 2f + patina * 0.35f) * twoPi)

                val lum = 0.79f + (brushFine - 0.5f) * 0.22f + (brushMicro - 0.5f) * 0.12f + (sheenBand - 0.5f) * 0.10f
                val r = (240f * lum).toInt().coerceIn(132, 255)
                val g = (200f * lum).toInt().coerceIn(106, 234)
                val b = (104f * lum).toInt().coerceIn(54, 150)
                albedoPx[idx] = packRgb(r, g, b)

                val rough = (0.20f + (1f - brushFine) * 0.16f + patina * 0.12f).coerceIn(0.14f, 0.48f)
                val rv = (rough * 255f).toInt().coerceIn(0, 255)
                roughPx[idx] = packRgb(rv, rv, rv)
                height[idx] = 0.5f + (brushFine - 0.5f) * 0.30f + (brushMicro - 0.5f) * 0.18f
            }
        }
    }

    private fun heightFieldToNormalBitmap(heights: FloatArray, n: Int, strength: Float): Bitmap {
        val pixels = IntArray(n * n)
        for (y in 0 until n) {
            val ym = (y - 1 + n) % n
            val yp = (y + 1) % n
            for (x in 0 until n) {
                val xm = (x - 1 + n) % n
                val xp = (x + 1) % n
                val dx = (heights[y * n + xp] - heights[y * n + xm]) * strength
                val dy = (heights[yp * n + x] - heights[ym * n + x]) * strength
                val invLen = 1f / sqrt(dx * dx + dy * dy + 1f)
                val nx = ((-dx * invLen) * 0.5f + 0.5f) * 255f
                val ny = ((-dy * invLen) * 0.5f + 0.5f) * 255f
                val nz = (invLen * 0.5f + 0.5f) * 255f
                pixels[y * n + x] = packRgb(
                    nx.toInt().coerceIn(0, 255),
                    ny.toInt().coerceIn(0, 255),
                    nz.toInt().coerceIn(0, 255),
                )
            }
        }
        return Bitmap.createBitmap(n, n, Bitmap.Config.ARGB_8888).apply {
            setPixels(pixels, 0, n, 0, 0, n, n)
        }
    }

    private fun periodicNoise(u: Float, v: Float, periodX: Int, periodY: Int, seed: Int): Float {
        val fx = u * periodX
        val fy = v * periodY
        val x0 = floor(fx).toInt()
        val y0 = floor(fy).toInt()
        val tx = fx - x0
        val ty = fy - y0
        val sx = tx * tx * (3f - 2f * tx)
        val sy = ty * ty * (3f - 2f * ty)

        val ix0 = ((x0 % periodX) + periodX) % periodX
        val iy0 = ((y0 % periodY) + periodY) % periodY
        val ix1 = (ix0 + 1) % periodX
        val iy1 = (iy0 + 1) % periodY

        val n00 = hash01(ix0, iy0, seed)
        val n10 = hash01(ix1, iy0, seed)
        val n01 = hash01(ix0, iy1, seed)
        val n11 = hash01(ix1, iy1, seed)

        val nx0 = lerp(n00, n10, sx)
        val nx1 = lerp(n01, n11, sx)
        return lerp(nx0, nx1, sy)
    }

    private fun hash01(x: Int, y: Int, seed: Int): Float {
        var h = x * 374761393 + y * 668265263 + seed * 1442695041
        h = (h xor (h ushr 13)) * 1274126177
        h = h xor (h ushr 16)
        return (abs(h) % 10000) / 10000f
    }

    private fun packRgb(r: Int, g: Int, b: Int): Int =
        (0xFF shl 24) or ((r and 0xFF) shl 16) or ((g and 0xFF) shl 8) or (b and 0xFF)

    private fun lerp(a: Float, b: Float, t: Float): Float = a + (b - a) * t
}

/**
 * Converts pure-Kotlin millimeter meshes from `mortisecore` into PICO Spatial SDK meters,
 * including tangent-space basis vectors (for normal maps) and uv1 cavity AO coordinates.
 */
object MortiseMeshBridge {

    // v2.0 Hero framing: normalize every joint to ~0.48m diameter on the center workbench
    // (nearly 2x visual presence over v1.1 for compact corner/dovetail joints), modulated by user pinch scale.
    private const val HERO_TARGET_MAX_M = 0.48f
    private const val MIN_MM_TO_METERS = 0.0021f
    private const val MAX_MM_TO_METERS = 0.0044f

    fun displayScaleFor(assemblyBoundsMm: Aabb3f, userScale: Float = 1.0f): Float {
        val maxSpan = maxOf(assemblyBoundsMm.sizeX, assemblyBoundsMm.sizeY, assemblyBoundsMm.sizeZ).coerceAtLeast(40f)
        val base = (HERO_TARGET_MAX_M / maxSpan).coerceIn(MIN_MM_TO_METERS, MAX_MM_TO_METERS)
        return base * userScale.coerceIn(0.65f, 1.85f)
    }

    fun toMeshModelAndBounds(mesh: PartMesh, scaleMetersPerMm: Float): Pair<MeshModel, BoundingBox> {
        val vCount = mesh.vertexCount
        val positions = ArrayList<Vector3>(vCount)
        val normals = ArrayList<Vector3>(vCount)
        val uv0 = ArrayList<Vector2>(vCount)
        val uv1 = ArrayList<Vector2>(vCount)
        val tanX = FloatArray(vCount)
        val tanY = FloatArray(vCount)
        val tanZ = FloatArray(vCount)
        val hasUv1 = mesh.uv1.size == vCount * 2

        for (i in 0 until vCount) {
            val i3 = i * 3
            val i2 = i * 2
            positions.add(
                Vector3(
                    mesh.positions[i3] * scaleMetersPerMm,
                    mesh.positions[i3 + 1] * scaleMetersPerMm,
                    mesh.positions[i3 + 2] * scaleMetersPerMm,
                )
            )
            normals.add(
                Vector3(
                    mesh.normals[i3],
                    mesh.normals[i3 + 1],
                    mesh.normals[i3 + 2],
                )
            )
            uv0.add(Vector2(mesh.uvs[i2], mesh.uvs[i2 + 1]))
            if (hasUv1) {
                uv1.add(Vector2(mesh.uv1[i2].coerceIn(0f, 1f), mesh.uv1[i2 + 1].coerceIn(0f, 1f)))
            } else {
                uv1.add(Vector2(1f, 0f))
            }
        }

        // Accumulate smooth-free per-triangle UV tangents for crisp tangent-space wood micro-relief
        var t = 0
        val idxArr = mesh.indices
        while (t + 2 < idxArr.size) {
            val i0 = idxArr[t]
            val i1 = idxArr[t + 1]
            val i2 = idxArr[t + 2]
            t += 3

            val p0 = positions[i0]
            val p1 = positions[i1]
            val p2 = positions[i2]
            val e1x = p1.x - p0.x; val e1y = p1.y - p0.y; val e1z = p1.z - p0.z
            val e2x = p2.x - p0.x; val e2y = p2.y - p0.y; val e2z = p2.z - p0.z

            val du1 = uv0[i1].x - uv0[i0].x
            val dv1 = uv0[i1].y - uv0[i0].y
            val du2 = uv0[i2].x - uv0[i0].x
            val dv2 = uv0[i2].y - uv0[i0].y
            val det = du1 * dv2 - du2 * dv1
            if (abs(det) > 1e-8f) {
                val invDet = 1f / det
                val tx = (e1x * dv2 - e2x * dv1) * invDet
                val ty = (e1y * dv2 - e2y * dv1) * invDet
                val tz = (e1z * dv2 - e2z * dv1) * invDet
                tanX[i0] += tx; tanY[i0] += ty; tanZ[i0] += tz
                tanX[i1] += tx; tanY[i1] += ty; tanZ[i1] += tz
                tanX[i2] += tx; tanY[i2] += ty; tanZ[i2] += tz
            }
        }

        val tangents = ArrayList<Vector4>(vCount)
        for (i in 0 until vCount) {
            val n = normals[i]
            var tx = tanX[i]
            var ty = tanY[i]
            var tz = tanZ[i]
            // Gram-Schmidt orthogonalize T against N
            val dot = tx * n.x + ty * n.y + tz * n.z
            tx -= n.x * dot
            ty -= n.y * dot
            tz -= n.z * dot
            val len = sqrt(tx * tx + ty * ty + tz * tz)
            if (len > 1e-6f && len.isFinite()) {
                tangents.add(Vector4(tx / len, ty / len, tz / len, 1f))
            } else {
                // Deterministic orthonormal fallback when triangle UV is degenerate
                val fallback = if (abs(n.y) < 0.9f) {
                    val fx = n.z; val fy = 0f; val fz = -n.x
                    val fl = sqrt(fx * fx + fz * fz).coerceAtLeast(1e-5f)
                    Vector4(fx / fl, fy, fz / fl, 1f)
                } else {
                    Vector4(1f, 0f, 0f, 1f)
                }
                tangents.add(fallback)
            }
        }

        val indices = ArrayList<Int>(idxArr.size)
        for (idx in idxArr) indices.add(idx)

        val model = MeshModel(
            positions = positions,
            triangleIndices = indices,
            normals = normals,
            tangents = tangents,
            uv0 = uv0,
            uv1 = uv1,
        )

        val b = mesh.boundsMm
        val center = Vector3(
            b.center.x * scaleMetersPerMm,
            b.center.y * scaleMetersPerMm,
            b.center.z * scaleMetersPerMm,
        )
        val halfExtent = Vector3(
            (b.halfExtent.x * scaleMetersPerMm).coerceAtLeast(0.002f),
            (b.halfExtent.y * scaleMetersPerMm).coerceAtLeast(0.002f),
            (b.halfExtent.z * scaleMetersPerMm).coerceAtLeast(0.002f),
        )
        return model to BoundingBox(center, halfExtent)
    }

    /**
     * Converts an exact 2D clipped [ContactPatch] polygon into a double-sided world-accurate
     * vermilion patch mesh in stage-local meters. Returns null if patch has no finite vertices.
     */
    fun createContactPolygonMeshModel(
        patch: ContactPatch,
        scaleMetersPerMm: Float,
    ): Pair<MeshModel, BoundingBox>? {
        val verts = patch.verticesMm
        if (verts.isEmpty()) return null

        val n = patch.normal.normalized().let { if (it.lengthSquared() < 1e-6f) Vec3f(0f, 0f, 1f) else it }
        // Build orthonormal basis (u, v) on contact plane for edge/point fallback ribbons
        val ref = if (abs(n.y) < 0.9f) Vec3f(0f, 1f, 0f) else Vec3f(1f, 0f, 0f)
        val uAxis = ref.cross(n).normalized()
        val vAxis = n.cross(uAxis).normalized()
        val biasM = 0.0012f

        val polyPtsMm: List<Vec3f> = when {
            patch.kind == ContactKind.FACE && verts.size >= 3 -> verts
            verts.size == 2 -> {
                val a = verts[0]; val b = verts[1]
                val dir = (b - a).normalized()
                val side = n.cross(dir).normalized() * 1.4f
                listOf(a - side, b - side, b + side, a + side)
            }
            else -> {
                val c = patch.centroidMm
                val r = 2.6f
                List(12) { k ->
                    val ang = (2.0 * PI * k / 12).toFloat()
                    c + uAxis * (cos(ang) * r) + vAxis * (sin(ang) * r)
                }
            }
        }
        if (polyPtsMm.size < 3) return null

        val positions = ArrayList<Vector3>(polyPtsMm.size)
        val normals = ArrayList<Vector3>(polyPtsMm.size)
        val uvs = ArrayList<Vector2>(polyPtsMm.size)
        var minX = Float.POSITIVE_INFINITY; var minY = Float.POSITIVE_INFINITY; var minZ = Float.POSITIVE_INFINITY
        var maxX = Float.NEGATIVE_INFINITY; var maxY = Float.NEGATIVE_INFINITY; var maxZ = Float.NEGATIVE_INFINITY

        for ((idx, p) in polyPtsMm.withIndex()) {
            val x = p.x * scaleMetersPerMm + n.x * biasM
            val y = p.y * scaleMetersPerMm + n.y * biasM
            val z = p.z * scaleMetersPerMm + n.z * biasM
            positions.add(Vector3(x, y, z))
            normals.add(Vector3(n.x, n.y, n.z))
            uvs.add(Vector2(idx.toFloat() / polyPtsMm.size, 0.5f))
            if (x < minX) minX = x; if (y < minY) minY = y; if (z < minZ) minZ = z
            if (x > maxX) maxX = x; if (y > maxY) maxY = y; if (z > maxZ) maxZ = z
        }

        val indices = ArrayList<Int>((polyPtsMm.size - 2) * 3)
        for (i in 1 until polyPtsMm.size - 1) {
            indices.add(0); indices.add(i); indices.add(i + 1)
        }
        val center = Vector3((minX + maxX) * 0.5f, (minY + maxY) * 0.5f, (minZ + maxZ) * 0.5f)
        val half = Vector3(
            ((maxX - minX) * 0.5f).coerceAtLeast(0.004f),
            ((maxY - minY) * 0.5f).coerceAtLeast(0.004f),
            ((maxZ - minZ) * 0.5f).coerceAtLeast(0.004f),
        )
        return MeshModel(positions = positions, triangleIndices = indices, normals = normals, uv0 = uvs) to
            BoundingBox(center, half)
    }

    /**
     * Deterministic unit torus ring in XY plane (normal +Z) with outer diameter ~1.0.
     */
    fun createContactRingMeshModel(
        majorSegments: Int = 32,
        minorSegments: Int = 10,
        majorRadius: Float = 0.46f,
        tubeRadius: Float = 0.056f,
    ): Pair<MeshModel, BoundingBox> {
        val positions = ArrayList<Vector3>(majorSegments * minorSegments)
        val normals = ArrayList<Vector3>(majorSegments * minorSegments)
        val uvs = ArrayList<Vector2>(majorSegments * minorSegments)
        val indices = ArrayList<Int>(majorSegments * minorSegments * 6)

        for (i in 0 until majorSegments) {
            val u = (2.0 * PI * i / majorSegments).toFloat()
            val cu = cos(u)
            val su = sin(u)
            for (j in 0 until minorSegments) {
                val v = (2.0 * PI * j / minorSegments).toFloat()
                val cv = cos(v)
                val sv = sin(v)
                val r = majorRadius + tubeRadius * cv
                positions.add(Vector3(r * cu, r * su, tubeRadius * sv))
                normals.add(Vector3(cv * cu, cv * su, sv))
                uvs.add(Vector2(i.toFloat() / majorSegments, j.toFloat() / minorSegments))
            }
        }
        for (i in 0 until majorSegments) {
            val ni = (i + 1) % majorSegments
            for (j in 0 until minorSegments) {
                val nj = (j + 1) % minorSegments
                val a = i * minorSegments + j
                val b = ni * minorSegments + j
                val c = ni * minorSegments + nj
                val d = i * minorSegments + nj
                indices.add(a); indices.add(b); indices.add(c)
                indices.add(a); indices.add(c); indices.add(d)
            }
        }
        val half = majorRadius + tubeRadius
        return MeshModel(positions = positions, triangleIndices = indices, normals = normals, uv0 = uvs) to
            BoundingBox(Vector3.ZERO, Vector3(half, half, tubeRadius))
    }

    fun createContactPatchMeshModel(segments: Int = 28, radius: Float = 0.44f): Pair<MeshModel, BoundingBox> {
        val positions = ArrayList<Vector3>(segments + 1)
        val normals = ArrayList<Vector3>(segments + 1)
        val uvs = ArrayList<Vector2>(segments + 1)
        val indices = ArrayList<Int>(segments * 3)

        positions.add(Vector3(0f, 0f, 0f))
        normals.add(Vector3(0f, 0f, 1f))
        uvs.add(Vector2(0.5f, 0.5f))
        for (i in 0 until segments) {
            val a = (2.0 * PI * i / segments).toFloat()
            val cx = cos(a) * radius
            val cy = sin(a) * radius
            positions.add(Vector3(cx, cy, 0f))
            normals.add(Vector3(0f, 0f, 1f))
            uvs.add(Vector2(0.5f + 0.5f * cos(a), 0.5f + 0.5f * sin(a)))
        }
        for (i in 0 until segments) {
            val next = if (i + 1 < segments) i + 2 else 1
            indices.add(0); indices.add(i + 1); indices.add(next)
        }
        return MeshModel(positions = positions, triangleIndices = indices, normals = normals, uv0 = uvs) to
            BoundingBox(Vector3.ZERO, Vector3(radius, radius, 0.01f))
    }
}
