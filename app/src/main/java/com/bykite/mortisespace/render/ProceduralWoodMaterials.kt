package com.bykite.mortisespace.render

import android.graphics.Bitmap
import android.graphics.Color
import android.util.Log
import com.bykite.mortisespace.mortisecore.Aabb3f
import com.bykite.mortisespace.mortisecore.PartMesh
import com.bykite.mortisespace.mortisecore.WoodSpecies
import com.pico.spatial.core.ecs.BoundingBox
import com.pico.spatial.core.ecs.resource.BlendingMode
import com.pico.spatial.core.ecs.resource.Material
import com.pico.spatial.core.ecs.resource.MaterialCullingMode
import com.pico.spatial.core.ecs.resource.MaterialTextureParameter
import com.pico.spatial.core.ecs.resource.MaterialTextureSampler
import com.pico.spatial.core.ecs.resource.MeshModel
import com.pico.spatial.core.ecs.resource.PhysicallyBasedMaterial
import com.pico.spatial.core.ecs.resource.PolygonFillMode
import com.pico.spatial.core.ecs.resource.SamplerWrapMode
import com.pico.spatial.core.ecs.resource.TextureColorSpace
import com.pico.spatial.core.ecs.resource.TextureCreateOption
import com.pico.spatial.core.ecs.resource.TextureMipmapMode
import com.pico.spatial.core.ecs.resource.TextureResource
import com.pico.spatial.core.ecs.resource.UnlitMaterial
import com.pico.spatial.core.math.Color4
import com.pico.spatial.core.math.Vector2
import com.pico.spatial.core.math.Vector3
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.sin

/**
 * Pure-Kotlin procedural PBR wood-grain & brushed-brass texture generator and global material cache.
 * All SDK resources are marked `.toGlobal()` once at creation and reused across entity pools.
 */
object ProceduralMaterialLibrary {

    private const val TAG = "MortiseSpace"
    private const val TEX_SIZE = 256

    @Volatile
    private var initialized = false

    private val textures = HashMap<String, TextureResource>()
    private val solidMaterials = HashMap<WoodSpecies, PhysicallyBasedMaterial>()
    private val selectedMaterials = HashMap<WoodSpecies, PhysicallyBasedMaterial>()
    private val xrayGhostMaterials = HashMap<WoodSpecies, PhysicallyBasedMaterial>()
    private val xrayWireMaterials = HashMap<WoodSpecies, UnlitMaterial>()

    lateinit var blockedSolidMaterial: PhysicallyBasedMaterial
        private set
    lateinit var xrayWireDefaultMaterial: UnlitMaterial
        private set
    lateinit var xrayWireSelectedMaterial: UnlitMaterial
        private set
    lateinit var interferenceBoxMaterial: UnlitMaterial
        private set
    lateinit var contactRingMaterial: UnlitMaterial
        private set
    lateinit var contactPatchMaterial: UnlitMaterial
        private set
    lateinit var rulerRailMaterial: UnlitMaterial
        private set
    lateinit var rulerTickMaterial: UnlitMaterial
        private set
    lateinit var plinthWoodMaterial: PhysicallyBasedMaterial
        private set
    lateinit var plinthBrassRingMaterial: PhysicallyBasedMaterial
        private set
    lateinit var guideArrowMaterial: PhysicallyBasedMaterial
        private set

    @Synchronized
    fun ensureInitialized() {
        if (initialized) return
        val startMs = System.currentTimeMillis()
        val repeatSampler = MaterialTextureSampler().apply {
            sWrapMode = SamplerWrapMode.REPEAT
            tWrapMode = SamplerWrapMode.REPEAT
        }

        for (species in WoodSpecies.entries) {
            val bitmap = generateSpeciesBitmap(species)
            val tex = createGlobalTexture("tex_${species.id}", bitmap)
            bitmap.recycle()
            textures[species.id] = tex

            val (rough, metal, tint) = when (species) {
                WoodSpecies.BLACK_WALNUT -> Triple(0.48f, 0.04f, Color4(1.0f, 0.97f, 0.93f, 1.0f))
                WoodSpecies.ROSEWOOD -> Triple(0.38f, 0.05f, Color4(1.0f, 0.96f, 0.91f, 1.0f))
                WoodSpecies.MAPLE -> Triple(0.45f, 0.03f, Color4(1.0f, 0.99f, 0.95f, 1.0f))
                WoodSpecies.BRUSHED_BRASS -> Triple(0.28f, 0.64f, Color4(1.0f, 0.96f, 0.84f, 1.0f))
            }

            solidMaterials[species] = PhysicallyBasedMaterial.create(BlendingMode.OPAQUE).apply {
                setBaseColor(tint)
                setBaseColorTextureParameter(MaterialTextureParameter(tex, repeatSampler, 0))
                setRoughness(rough)
                setMetallic(metal)
                setCullingMode(MaterialCullingMode.BACK)
                toGlobal()
            }

            selectedMaterials[species] = PhysicallyBasedMaterial.create(BlendingMode.OPAQUE).apply {
                setBaseColor(tint)
                setBaseColorTextureParameter(MaterialTextureParameter(tex, repeatSampler, 0))
                setRoughness((rough - 0.10f).coerceAtLeast(0.16f))
                setMetallic(metal)
                setEmissiveColor(Color4(0.085f, 0.062f, 0.022f, 1.0f))
                setCullingMode(MaterialCullingMode.BACK)
                toGlobal()
            }

            val xrayColor = when (species) {
                WoodSpecies.BLACK_WALNUT -> Color4(0.55f, 0.42f, 0.34f, 0.30f)
                WoodSpecies.ROSEWOOD -> Color4(0.92f, 0.48f, 0.30f, 0.32f)
                WoodSpecies.MAPLE -> Color4(0.96f, 0.86f, 0.68f, 0.30f)
                WoodSpecies.BRUSHED_BRASS -> Color4(0.98f, 0.82f, 0.38f, 0.44f)
            }
            xrayGhostMaterials[species] = PhysicallyBasedMaterial.create(BlendingMode.TRANSPARENT).apply {
                setBaseColor(xrayColor)
                setBaseColorTextureParameter(MaterialTextureParameter(tex, repeatSampler, 0))
                setOpacity(xrayColor.alpha)
                setRoughness(0.25f)
                setMetallic(if (species == WoodSpecies.BRUSHED_BRASS) 0.55f else 0.05f)
                setEmissiveColor(Color4(xrayColor.red * 0.26f, xrayColor.green * 0.24f, xrayColor.blue * 0.20f, 1.0f))
                setDepthWrite(false)
                setCullingMode(MaterialCullingMode.BACK)
                toGlobal()
            }
        }

        blockedSolidMaterial = PhysicallyBasedMaterial.create(BlendingMode.OPAQUE).apply {
            setBaseColor(Color4(0.88f, 0.22f, 0.16f, 1.0f))
            setEmissiveColor(Color4(0.58f, 0.09f, 0.06f, 1.0f))
            setRoughness(0.40f)
            setMetallic(0.08f)
            toGlobal()
        }

        xrayWireDefaultMaterial = UnlitMaterial.create(BlendingMode.TRANSPARENT).apply {
            setBaseColor(Color4(0.96f, 0.82f, 0.48f, 0.54f))
            setOpacity(0.54f)
            setPolygonFillMode(PolygonFillMode.LINE)
            setDepthWrite(false)
            setCullingMode(MaterialCullingMode.NONE)
            toGlobal()
        }

        // Distinct per-species X-ray edge hues so overlapping hidden mortise cavities stay legible
        val wireHueMap = mapOf(
            WoodSpecies.BLACK_WALNUT to Color4(0.96f, 0.80f, 0.42f, 0.56f),   // Warm antique gold
            WoodSpecies.ROSEWOOD to Color4(0.98f, 0.48f, 0.34f, 0.58f),       // Cinnabar coral
            WoodSpecies.MAPLE to Color4(0.94f, 0.96f, 0.98f, 0.52f),          // Pale silver-ivory
            WoodSpecies.BRUSHED_BRASS to Color4(0.30f, 0.92f, 0.78f, 0.72f),  // Celadon-jade key highlight
        )
        for ((species, wireColor) in wireHueMap) {
            xrayWireMaterials[species] = UnlitMaterial.create(BlendingMode.TRANSPARENT).apply {
                setBaseColor(wireColor)
                setOpacity(wireColor.alpha)
                setPolygonFillMode(PolygonFillMode.LINE)
                setDepthWrite(false)
                setCullingMode(MaterialCullingMode.NONE)
                toGlobal()
            }
        }

        xrayWireSelectedMaterial = UnlitMaterial.create(BlendingMode.TRANSPARENT).apply {
            setBaseColor(Color4(0.32f, 0.94f, 0.82f, 0.92f))
            setOpacity(0.92f)
            setPolygonFillMode(PolygonFillMode.LINE)
            setDepthWrite(false)
            setCullingMode(MaterialCullingMode.NONE)
            toGlobal()
        }

        interferenceBoxMaterial = UnlitMaterial.create(BlendingMode.TRANSPARENT).apply {
            setBaseColor(Color4(0.98f, 0.22f, 0.15f, 0.28f))
            setOpacity(0.28f)
            setPolygonFillMode(PolygonFillMode.LINE)
            setDepthWrite(false)
            setDepthTest(false)
            setCullingMode(MaterialCullingMode.NONE)
            toGlobal()
        }

        contactRingMaterial = UnlitMaterial.create(BlendingMode.TRANSPARENT).apply {
            setBaseColor(Color4(1.0f, 0.22f, 0.13f, 0.96f))
            setOpacity(0.96f)
            setDepthWrite(false)
            setDepthTest(false)
            setCullingMode(MaterialCullingMode.NONE)
            toGlobal()
        }

        contactPatchMaterial = UnlitMaterial.create(BlendingMode.TRANSPARENT).apply {
            setBaseColor(Color4(0.98f, 0.26f, 0.16f, 0.36f))
            setOpacity(0.36f)
            setDepthWrite(false)
            setDepthTest(false)
            setCullingMode(MaterialCullingMode.NONE)
            toGlobal()
        }

        rulerRailMaterial = UnlitMaterial.create(BlendingMode.TRANSPARENT).apply {
            setBaseColor(Color4(0.94f, 0.78f, 0.42f, 0.88f))
            setOpacity(0.88f)
            setDepthWrite(true)
            setCullingMode(MaterialCullingMode.NONE)
            toGlobal()
        }

        rulerTickMaterial = UnlitMaterial.create(BlendingMode.OPAQUE).apply {
            setBaseColor(Color4(0.88f, 0.34f, 0.22f, 1.0f))
            setCullingMode(MaterialCullingMode.NONE)
            toGlobal()
        }

        val plinthBitmap = generatePlinthBitmap()
        val plinthTex = createGlobalTexture("tex_plinth", plinthBitmap)
        plinthBitmap.recycle()
        textures["plinth"] = plinthTex

        plinthWoodMaterial = PhysicallyBasedMaterial.create(BlendingMode.OPAQUE).apply {
            setBaseColor(Color4(1.0f, 0.98f, 0.95f, 1.0f))
            setBaseColorTextureParameter(MaterialTextureParameter(plinthTex, repeatSampler, 0))
            setRoughness(0.68f)
            setMetallic(0.06f)
            toGlobal()
        }

        plinthBrassRingMaterial = PhysicallyBasedMaterial.create(BlendingMode.OPAQUE).apply {
            setBaseColor(Color4(0.84f, 0.67f, 0.34f, 1.0f))
            setRoughness(0.28f)
            setMetallic(0.88f)
            toGlobal()
        }

        guideArrowMaterial = PhysicallyBasedMaterial.create(BlendingMode.OPAQUE).apply {
            setBaseColor(Color4(0.16f, 0.78f, 0.58f, 1.0f))
            setEmissiveColor(Color4(0.08f, 0.34f, 0.24f, 1.0f))
            setRoughness(0.32f)
            setMetallic(0.18f)
            toGlobal()
        }

        initialized = true
        Log.e(TAG, "ProceduralMaterialLibrary initialized in ${System.currentTimeMillis() - startMs}ms (4 species PBR + X-ray + interference)")
    }

    fun materialFor(
        species: WoodSpecies,
        xrayMode: Boolean,
        isSelected: Boolean,
        isBlockedFlash: Boolean,
    ): Material {
        ensureInitialized()
        if (isBlockedFlash) return blockedSolidMaterial
        if (xrayMode) return xrayGhostMaterials[species]!!
        return if (isSelected) selectedMaterials[species]!! else solidMaterials[species]!!
    }

    fun xrayWireMaterialFor(species: WoodSpecies, isSelected: Boolean): UnlitMaterial {
        ensureInitialized()
        if (isSelected) return xrayWireSelectedMaterial
        return xrayWireMaterials[species] ?: xrayWireDefaultMaterial
    }

    private fun createGlobalTexture(name: String, bitmap: Bitmap): TextureResource {
        val opt = TextureCreateOption().apply {
            this.name = name
            colorSpace = TextureColorSpace.SRGB
            mipmapMode = TextureMipmapMode.GENERATE_ALL
        }
        return TextureResource.create(bitmap, opt).apply { toGlobal() }
    }

    private fun generateSpeciesBitmap(species: WoodSpecies): Bitmap {
        val bmp = Bitmap.createBitmap(TEX_SIZE, TEX_SIZE, Bitmap.Config.ARGB_8888)
        val pixels = IntArray(TEX_SIZE * TEX_SIZE)

        when (species) {
            WoodSpecies.BLACK_WALNUT -> fillWoodPixels(
                pixels = pixels,
                seed = 101,
                cLight = floatArrayOf(138f, 96f, 66f),
                cDark = floatArrayOf(68f, 42f, 26f),
                cPore = floatArrayOf(42f, 24f, 15f),
                ringFreq = 9.0f,
                warpAmp = 1.65f,
                poreStrength = 0.24f,
            )
            WoodSpecies.ROSEWOOD -> fillWoodPixels(
                pixels = pixels,
                seed = 202,
                cLight = floatArrayOf(206f, 118f, 64f),
                cDark = floatArrayOf(122f, 48f, 26f),
                cPore = floatArrayOf(78f, 26f, 15f),
                ringFreq = 11.0f,
                warpAmp = 1.95f,
                poreStrength = 0.22f,
            )
            WoodSpecies.MAPLE -> fillWoodPixels(
                pixels = pixels,
                seed = 303,
                cLight = floatArrayOf(234f, 206f, 164f),
                cDark = floatArrayOf(194f, 158f, 112f),
                cPore = floatArrayOf(166f, 128f, 84f),
                ringFreq = 8.0f,
                warpAmp = 1.25f,
                poreStrength = 0.12f,
            )
            WoodSpecies.BRUSHED_BRASS -> fillBrushedBrassPixels(pixels, seed = 404)
        }

        bmp.setPixels(pixels, 0, TEX_SIZE, 0, 0, TEX_SIZE, TEX_SIZE)
        return bmp
    }

    private fun generatePlinthBitmap(): Bitmap {
        val bmp = Bitmap.createBitmap(TEX_SIZE, TEX_SIZE, Bitmap.Config.ARGB_8888)
        val pixels = IntArray(TEX_SIZE * TEX_SIZE)
        fillWoodPixels(
            pixels = pixels,
            seed = 505,
            cLight = floatArrayOf(58f, 44f, 36f),
            cDark = floatArrayOf(30f, 22f, 18f),
            cPore = floatArrayOf(20f, 14f, 12f),
            ringFreq = 7.0f,
            warpAmp = 1.3f,
            poreStrength = 0.18f,
        )
        bmp.setPixels(pixels, 0, TEX_SIZE, 0, 0, TEX_SIZE, TEX_SIZE)
        return bmp
    }

    /**
     * Generates seamlessly tileable organic wood grain (U = along fiber, V = across growth rings).
     */
    private fun fillWoodPixels(
        pixels: IntArray,
        seed: Int,
        cLight: FloatArray,
        cDark: FloatArray,
        cPore: FloatArray,
        ringFreq: Float,
        warpAmp: Float,
        poreStrength: Float,
    ) {
        val twoPi = (2.0 * PI).toFloat()
        for (py in 0 until TEX_SIZE) {
            val v = py.toFloat() / TEX_SIZE
            for (px in 0 until TEX_SIZE) {
                val u = px.toFloat() / TEX_SIZE

                // Periodic fBm domain warp so U and V wrap cleanly with zero tile seams
                val nLow = periodicNoise(u, v, 2, 6, seed)
                val nMid = periodicNoise(u, v, 4, 12, seed + 17)
                val nFine = periodicNoise(u, v, 16, 48, seed + 31)

                val cathedral = sin(u * twoPi) * 0.22f + sin(u * twoPi * 2f + 1.1f) * 0.08f
                val ringPhase = (v * ringFreq + cathedral + (nLow - 0.5f) * warpAmp + (nMid - 0.5f) * 0.45f) * twoPi
                val rawRing = 0.5f + 0.5f * sin(ringPhase)
                // Asymmetric latewood band sharpening typical of hardwood growth rings
                val ringBlend = (rawRing * rawRing * (3f - 2f * rawRing))

                var r = lerp(cDark[0], cLight[0], ringBlend)
                var g = lerp(cDark[1], cLight[1], ringBlend)
                var b = lerp(cDark[2], cLight[2], ringBlend)

                // Fine longitudinal vessel pores along U
                val poreMask = ((nFine - 0.52f).coerceAtLeast(0f) * 2.1f).coerceIn(0f, 1f) * poreStrength
                r = lerp(r, cPore[0], poreMask)
                g = lerp(g, cPore[1], poreMask)
                b = lerp(b, cPore[2], poreMask)

                // Subtle medullary ray sheen
                val sheen = (nMid - 0.5f) * 14f
                pixels[py * TEX_SIZE + px] = Color.rgb(
                    (r + sheen).toInt().coerceIn(0, 255),
                    (g + sheen * 0.85f).toInt().coerceIn(0, 255),
                    (b + sheen * 0.70f).toInt().coerceIn(0, 255),
                )
            }
        }
    }

    private fun fillBrushedBrassPixels(pixels: IntArray, seed: Int) {
        val twoPi = (2.0 * PI).toFloat()
        for (py in 0 until TEX_SIZE) {
            val v = py.toFloat() / TEX_SIZE
            for (px in 0 until TEX_SIZE) {
                val u = px.toFloat() / TEX_SIZE
                // Long directional anisotropic brush lines along U
                val brushFine = periodicNoise(u, v, 3, 64, seed)
                val brushMicro = periodicNoise(u, v, 6, 128, seed + 23)
                val patina = periodicNoise(u, v, 4, 4, seed + 41)
                val sheenBand = 0.5f + 0.5f * cos((v * 2f + patina * 0.35f) * twoPi)

                val lum = 0.78f + (brushFine - 0.5f) * 0.22f + (brushMicro - 0.5f) * 0.12f + (sheenBand - 0.5f) * 0.10f
                val r = (238f * lum).toInt().coerceIn(130, 255)
                val g = (198f * lum).toInt().coerceIn(104, 232)
                val b = (102f * lum).toInt().coerceIn(52, 148)
                pixels[py * TEX_SIZE + px] = Color.rgb(r, g, b)
            }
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

    private fun lerp(a: Float, b: Float, t: Float): Float = a + (b - a) * t
}

/**
 * Converts pure-Kotlin millimeter meshes from `mortisecore` into PICO Spatial SDK meters.
 */
object MortiseMeshBridge {

    // Default tabletop scale: 1mm -> 2.55mm (0.00255m), commanding museum presence in center volume.
    const val BASE_MM_TO_METERS = 0.00255f

    fun displayScaleFor(assemblyBoundsMm: Aabb3f): Float {
        val maxSpan = maxOf(assemblyBoundsMm.sizeX, assemblyBoundsMm.sizeY, assemblyBoundsMm.sizeZ).coerceAtLeast(40f)
        val desiredMaxM = 0.54f
        return minOf(BASE_MM_TO_METERS, desiredMaxM / maxSpan)
    }

    fun toMeshModelAndBounds(mesh: PartMesh, scaleMetersPerMm: Float): Pair<MeshModel, BoundingBox> {
        val vCount = mesh.vertexCount
        val positions = ArrayList<Vector3>(vCount)
        val normals = ArrayList<Vector3>(vCount)
        val uv0 = ArrayList<Vector2>(vCount)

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
        }

        val indices = ArrayList<Int>(mesh.indices.size)
        for (idx in mesh.indices) indices.add(idx)

        val model = MeshModel(
            positions = positions,
            triangleIndices = indices,
            normals = normals,
            uv0 = uv0,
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
     * Generates a deterministic unit torus ring in the XY plane (normal along +Z) with outer diameter ~1.0.
     * Pooled once with `.toGlobal()` and oriented to `SweepResult.contactNormal` on collision.
     */
    fun createContactRingMeshModel(
        majorSegments: Int = 32,
        minorSegments: Int = 10,
        majorRadius: Float = 0.46f,
        tubeRadius: Float = 0.068f,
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

    /**
     * Generates a thin circular contact patch in the XY plane (normal along +Z) with radius 0.44.
     */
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
