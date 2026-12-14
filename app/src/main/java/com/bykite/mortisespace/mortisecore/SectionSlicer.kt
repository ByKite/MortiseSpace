package com.bykite.mortisespace.mortisecore

enum class SliceAxis(val code: String, val labelZh: String) {
    X("X", "X 纵剖"),
    Y("Y", "Y 横剖"),
    Z("Z", "Z 垂剖"),
}

data class SlicedPartResult(
    val partId: String,
    val bodyMesh: PartMesh?,
    val capMesh: PartMesh?,
    val sectionAreaMm2: Float,
)

data class AssemblySliceResult(
    val axis: SliceAxis,
    val normalizedPosition: Float,
    val planeCoordMm: Float,
    val totalSectionAreaMm2: Float,
    val parts: List<SlicedPartResult>,
)

/**
 * Exact solid cross-section slicer keeping the half-space `coord <= planeCoordMm`.
 * - Clips each part's surface mesh triangle-by-triangle with attribute interpolation (pos/normal/uv/uv1).
 * - Intersects each disjoint convex collider (AABB or arbitrary convex polyhedron such as sloped dovetail
 *   prisms) with the slicing plane via exact 2D half-space clipping to generate watertight, leak-free
 *   end-grain cap polygons and true cross-sectional areas in mm^2.
 */
object SectionAnalyzer {

    private const val UV_SCALE_MM = 72f
    private const val PLANE_EPS = 1e-5f
    private const val BOUNDARY_EPS = 1e-4f
    private const val SEAM_PROBE_MM = 1e-3f

    private data class ClipVertex(
        val pos: Vec3f,
        val norm: Vec3f,
        val uv: Vec2f,
        val uv1: Vec2f,
    )

    private data class PlaneFrame(
        val normal: Vec3f,
        val uAxis: Vec3f,
        val vAxis: Vec3f,
    )

    fun sliceAssembly(
        assembly: MortiseAssembly,
        axis: SliceAxis,
        normalizedPosition: Float,
    ): AssemblySliceResult {
        val normPos = normalizedPosition.coerceIn(0f, 1f)
        val minCoord = axisMin(assembly.boundsMm, axis)
        val maxCoord = axisMax(assembly.boundsMm, axis)
        val planeCoord = minCoord + (maxCoord - minCoord) * normPos

        val slicedParts = ArrayList<SlicedPartResult>(assembly.parts.size)
        var totalArea = 0.0
        for (part in assembly.parts) {
            val bodyMesh = clipBodyMesh(part.mesh, axis, planeCoord)
            val (capMesh, areaMm2) = buildPartCap(part, axis, planeCoord, minCoord, maxCoord)
            totalArea += areaMm2.toDouble()
            slicedParts.add(
                SlicedPartResult(
                    partId = part.id,
                    bodyMesh = bodyMesh,
                    capMesh = capMesh,
                    sectionAreaMm2 = areaMm2,
                ),
            )
        }

        return AssemblySliceResult(
            axis = axis,
            normalizedPosition = normPos,
            planeCoordMm = planeCoord,
            totalSectionAreaMm2 = totalArea.toFloat(),
            parts = slicedParts,
        )
    }

    fun findCriticalNeckSlice(
        assembly: MortiseAssembly,
        axis: SliceAxis,
        samples: Int = 25,
    ): Pair<Float, Float> {
        val count = samples.coerceAtLeast(1)
        var bestNorm = 0.5f
        var bestArea = Float.POSITIVE_INFINITY
        for (i in 0 until count) {
            val t = if (count == 1) 0.5f else 0.18f + (0.82f - 0.18f) * i.toFloat() / (count - 1).toFloat()
            val area = sliceAssembly(assembly, axis, t).totalSectionAreaMm2
            if (area > 1f && area < bestArea) {
                bestArea = area
                bestNorm = t
            }
        }
        if (!bestArea.isFinite()) {
            val fallback = sliceAssembly(assembly, axis, 0.5f).totalSectionAreaMm2
            return 0.5f to fallback
        }
        return bestNorm to bestArea
    }

    private fun clipBodyMesh(
        mesh: PartMesh,
        axis: SliceAxis,
        planeCoord: Float,
    ): PartMesh? {
        val bMin = axisMin(mesh.boundsMm, axis)
        val bMax = axisMax(mesh.boundsMm, axis)
        if (bMin >= planeCoord + BOUNDARY_EPS) return null
        if (bMax <= planeCoord - BOUNDARY_EPS) return mesh

        val srcPos = mesh.positions
        val srcNorm = mesh.normals
        val srcUv = mesh.uvs
        val srcUv1 = mesh.uv1
        val srcIdx = mesh.indices
        val hasUv1 = srcUv1.size >= mesh.vertexCount * 2

        val outPos = ArrayList<Float>(srcPos.size)
        val outNorm = ArrayList<Float>(srcNorm.size)
        val outUv = ArrayList<Float>(srcUv.size)
        val outUv1 = ArrayList<Float>(srcUv.size)
        val outIdx = ArrayList<Int>(srcIdx.size)

        var minX = Float.POSITIVE_INFINITY
        var minY = Float.POSITIVE_INFINITY
        var minZ = Float.POSITIVE_INFINITY
        var maxX = Float.NEGATIVE_INFINITY
        var maxY = Float.NEGATIVE_INFINITY
        var maxZ = Float.NEGATIVE_INFINITY

        fun readVertex(vi: Int): ClipVertex {
            val p3 = vi * 3
            val p2 = vi * 2
            return ClipVertex(
                pos = Vec3f(srcPos[p3], srcPos[p3 + 1], srcPos[p3 + 2]),
                norm = Vec3f(srcNorm[p3], srcNorm[p3 + 1], srcNorm[p3 + 2]),
                uv = Vec2f(srcUv[p2], srcUv[p2 + 1]),
                uv1 = if (hasUv1) Vec2f(srcUv1[p2], srcUv1[p2 + 1]) else Vec2f(1f, 0f),
            )
        }

        fun emitVertex(v: ClipVertex): Int {
            val idx = outPos.size / 3
            val p = v.pos
            outPos.add(p.x)
            outPos.add(p.y)
            outPos.add(p.z)
            outNorm.add(v.norm.x)
            outNorm.add(v.norm.y)
            outNorm.add(v.norm.z)
            outUv.add(v.uv.u)
            outUv.add(v.uv.v)
            outUv1.add(v.uv1.u)
            outUv1.add(v.uv1.v)
            if (p.x < minX) minX = p.x
            if (p.y < minY) minY = p.y
            if (p.z < minZ) minZ = p.z
            if (p.x > maxX) maxX = p.x
            if (p.y > maxY) maxY = p.y
            if (p.z > maxZ) maxZ = p.z
            return idx
        }

        fun emitTriangle(v0: ClipVertex, v1: ClipVertex, v2: ClipVertex) {
            val cross = (v1.pos - v0.pos).cross(v2.pos - v0.pos)
            if (cross.lengthSquared() < 1e-12f) return
            val i0 = emitVertex(v0)
            val i1 = emitVertex(v1)
            val i2 = emitVertex(v2)
            outIdx.add(i0)
            outIdx.add(i1)
            outIdx.add(i2)
        }

        fun interpolate(a: ClipVertex, b: ClipVertex, t: Float): ClipVertex {
            val rawPos = a.pos + (b.pos - a.pos) * t
            val snappedPos = when (axis) {
                SliceAxis.X -> Vec3f(planeCoord, rawPos.y, rawPos.z)
                SliceAxis.Y -> Vec3f(rawPos.x, planeCoord, rawPos.z)
                SliceAxis.Z -> Vec3f(rawPos.x, rawPos.y, planeCoord)
            }
            val interpN = a.norm + (b.norm - a.norm) * t
            val norm = if (interpN.lengthSquared() > 1e-10f) interpN.normalized() else a.norm
            return ClipVertex(
                pos = snappedPos,
                norm = norm,
                uv = Vec2f(a.uv.u + (b.uv.u - a.uv.u) * t, a.uv.v + (b.uv.v - a.uv.v) * t),
                uv1 = Vec2f(a.uv1.u + (b.uv1.u - a.uv1.u) * t, a.uv1.v + (b.uv1.v - a.uv1.v) * t),
            )
        }

        val polyBuf = ArrayList<ClipVertex>(4)
        var t = 0
        while (t + 2 < srcIdx.size) {
            val v0 = readVertex(srcIdx[t])
            val v1 = readVertex(srcIdx[t + 1])
            val v2 = readVertex(srcIdx[t + 2])
            t += 3

            val d0 = coord(v0.pos, axis) - planeCoord
            val d1 = coord(v1.pos, axis) - planeCoord
            val d2 = coord(v2.pos, axis) - planeCoord

            if (d0 > PLANE_EPS && d1 > PLANE_EPS && d2 > PLANE_EPS) continue
            if (d0 <= PLANE_EPS && d1 <= PLANE_EPS && d2 <= PLANE_EPS) {
                emitTriangle(v0, v1, v2)
                continue
            }

            polyBuf.clear()
            val verts = arrayOf(v0, v1, v2)
            val dists = floatArrayOf(d0, d1, d2)
            for (edge in 0 until 3) {
                val next = (edge + 1) % 3
                val a = verts[edge]
                val b = verts[next]
                val da = dists[edge]
                val db = dists[next]
                val aIn = da <= 0f
                val bIn = db <= 0f
                if (aIn) polyBuf.add(a)
                if (aIn != bIn) {
                    val denom = da - db
                    val frac = if (denom != 0f) (da / denom).coerceIn(0f, 1f) else 0.5f
                    polyBuf.add(interpolate(a, b, frac))
                }
            }

            if (polyBuf.size >= 3) {
                val anchor = polyBuf[0]
                for (k in 1 until polyBuf.size - 1) {
                    emitTriangle(anchor, polyBuf[k], polyBuf[k + 1])
                }
            }
        }

        if (outIdx.isEmpty()) return null
        return PartMesh(
            positions = outPos.toFloatArray(),
            normals = outNorm.toFloatArray(),
            uvs = outUv.toFloatArray(),
            indices = outIdx.toIntArray(),
            boundsMm = Aabb3f(minX, minY, minZ, maxX, maxY, maxZ),
            uv1 = outUv1.toFloatArray(),
        )
    }

    private fun buildPartCap(
        part: MortisePart,
        axis: SliceAxis,
        planeCoord: Float,
        assemblyMin: Float,
        assemblyMax: Float,
    ): Pair<PartMesh?, Float> {
        if (planeCoord <= assemblyMin + BOUNDARY_EPS || planeCoord >= assemblyMax - BOUNDARY_EPS) {
            return null to 0f
        }
        val partMin = axisMin(part.mesh.boundsMm, axis)
        val partMax = axisMax(part.mesh.boundsMm, axis)
        if (planeCoord <= partMin + BOUNDARY_EPS || planeCoord > partMax + BOUNDARY_EPS) {
            return null to 0f
        }

        // If planeCoord sits right on an internal seam between two adjacent merged colliders,
        // probe 1 micron inside the kept half-space (coord <= planeCoord) to prevent zero-area cracks.
        var hitsColliderSeam = false
        for (solid in part.colliders) {
            val cMin = axisMin(solid.aabb, axis)
            val cMax = axisMax(solid.aabb, axis)
            if (kotlin.math.abs(planeCoord - cMin) <= SEAM_PROBE_MM ||
                kotlin.math.abs(planeCoord - cMax) <= SEAM_PROBE_MM
            ) {
                hitsColliderSeam = true
                break
            }
        }
        val evalCoord = if (hitsColliderSeam) planeCoord - SEAM_PROBE_MM else planeCoord
        if (evalCoord <= partMin + PLANE_EPS) return null to 0f

        val frame = frameFor(axis)
        val n = frame.normal
        val uAxis = frame.uAxis
        val vAxis = frame.vAxis

        val capPos = ArrayList<Float>(128)
        val capNorm = ArrayList<Float>(128)
        val capUv = ArrayList<Float>(96)
        val capUv1 = ArrayList<Float>(96)
        val capIdx = ArrayList<Int>(128)

        var minX = Float.POSITIVE_INFINITY
        var minY = Float.POSITIVE_INFINITY
        var minZ = Float.POSITIVE_INFINITY
        var maxX = Float.NEGATIVE_INFINITY
        var maxY = Float.NEGATIVE_INFINITY
        var maxZ = Float.NEGATIVE_INFINITY
        var totalArea = 0.0

        for (solid in part.colliders) {
            val poly2d = intersectConvexWithPlane(solid, axis, evalCoord, frame)
            if (poly2d.size < 3) continue
            val area = polygonArea2dCcw(poly2d)
            if (area <= 1e-4f) continue
            totalArea += area.toDouble()

            val base = capPos.size / 3
            for (pt in poly2d) {
                val p3 = n * planeCoord + uAxis * pt.u + vAxis * pt.v
                capPos.add(p3.x)
                capPos.add(p3.y)
                capPos.add(p3.z)
                capNorm.add(n.x)
                capNorm.add(n.y)
                capNorm.add(n.z)
                capUv.add(pt.u / UV_SCALE_MM)
                capUv.add(pt.v / UV_SCALE_MM)
                capUv1.add(1f)
                capUv1.add(1f)
                if (p3.x < minX) minX = p3.x
                if (p3.y < minY) minY = p3.y
                if (p3.z < minZ) minZ = p3.z
                if (p3.x > maxX) maxX = p3.x
                if (p3.y > maxY) maxY = p3.y
                if (p3.z > maxZ) maxZ = p3.z
            }
            for (k in 1 until poly2d.size - 1) {
                capIdx.add(base)
                capIdx.add(base + k)
                capIdx.add(base + k + 1)
            }
        }

        if (capIdx.isEmpty() || totalArea <= 1e-4) {
            return null to 0f
        }
        val mesh = PartMesh(
            positions = capPos.toFloatArray(),
            normals = capNorm.toFloatArray(),
            uvs = capUv.toFloatArray(),
            indices = capIdx.toIntArray(),
            boundsMm = Aabb3f(minX, minY, minZ, maxX, maxY, maxZ),
            uv1 = capUv1.toFloatArray(),
        )
        return mesh to totalArea.toFloat()
    }

    /**
     * Exact convex-polyhedron / plane intersection in 2D right-handed plane coordinates (U, V)
     * where U x V = +sliceAxis. Uses the exact supporting half-spaces derived from `solid.faceNormals`
     * and `solid.vertices`, guaranteeing a strictly convex CCW polygon for boxes, sloped dovetail
     * prisms, and arbitrary convex polyhedra alike.
     */
    private fun intersectConvexWithPlane(
        solid: ConvexPolyhedron,
        axis: SliceAxis,
        evalCoord: Float,
        frame: PlaneFrame,
    ): List<Vec2f> {
        val box = solid.aabb
        val cMin = axisMin(box, axis)
        val cMax = axisMax(box, axis)
        if (evalCoord <= cMin + PLANE_EPS || evalCoord >= cMax - PLANE_EPS) {
            return emptyList()
        }

        val uMin: Float
        val uMax: Float
        val vMin: Float
        val vMax: Float
        when (axis) {
            SliceAxis.X -> {
                uMin = box.minY; uMax = box.maxY
                vMin = box.minZ; vMax = box.maxZ
            }
            SliceAxis.Y -> {
                uMin = box.minZ; uMax = box.maxZ
                vMin = box.minX; vMax = box.maxX
            }
            SliceAxis.Z -> {
                uMin = box.minX; uMax = box.maxX
                vMin = box.minY; vMax = box.maxY
            }
        }
        if (uMax - uMin <= PLANE_EPS || vMax - vMin <= PLANE_EPS) {
            return emptyList()
        }

        // Initial CCW rectangle in (U, V)
        var poly: List<Vec2f> = listOf(
            Vec2f(uMin, vMin),
            Vec2f(uMax, vMin),
            Vec2f(uMax, vMax),
            Vec2f(uMin, vMax),
        )
        if (solid.isAxisAlignedBox) return poly

        val n = frame.normal
        val uAxis = frame.uAxis
        val vAxis = frame.vAxis

        for (faceAxis in solid.faceNormals) {
            var lo = Float.POSITIVE_INFINITY
            var hi = Float.NEGATIVE_INFINITY
            for (v in solid.vertices) {
                val p = faceAxis.dot(v)
                if (p < lo) lo = p
                if (p > hi) hi = p
            }

            // Half-space 1: faceAxis . (n*evalCoord + uAxis*u + vAxis*v) <= hi
            val ku = faceAxis.dot(uAxis)
            val kv = faceAxis.dot(vAxis)
            val kn = faceAxis.dot(n)
            val rhsHi = hi - kn * evalCoord
            val rhsLo = -lo + kn * evalCoord

            if (ku * ku + kv * kv < 1e-10f) {
                if (rhsHi < -PLANE_EPS || rhsLo < -PLANE_EPS) return emptyList()
                continue
            }

            poly = clipPolygon2dHalfSpace(poly, ku, kv, rhsHi)
            if (poly.size < 3) return emptyList()
            poly = clipPolygon2dHalfSpace(poly, -ku, -kv, rhsLo)
            if (poly.size < 3) return emptyList()
        }

        return poly
    }

    /**
     * Sutherland-Hodgman 2D convex polygon clip keeping `ku * u + kv * v <= rhs`.
     */
    private fun clipPolygon2dHalfSpace(
        input: List<Vec2f>,
        ku: Float,
        kv: Float,
        rhs: Float,
    ): List<Vec2f> {
        val n = input.size
        if (n < 3) return emptyList()
        val out = ArrayList<Vec2f>(n + 1)
        for (i in 0 until n) {
            val a = input[i]
            val b = input[(i + 1) % n]
            val da = ku * a.u + kv * a.v - rhs
            val db = ku * b.u + kv * b.v - rhs
            val aIn = da <= PLANE_EPS
            val bIn = db <= PLANE_EPS
            if (aIn) out.add(a)
            if (aIn != bIn) {
                val denom = da - db
                val t = if (denom != 0f) (da / denom).coerceIn(0f, 1f) else 0.5f
                out.add(Vec2f(a.u + (b.u - a.u) * t, a.v + (b.v - a.v) * t))
            }
        }
        return deduplicatePolygon2d(out)
    }

    private fun deduplicatePolygon2d(points: List<Vec2f>): List<Vec2f> {
        if (points.size < 3) return emptyList()
        val cleaned = ArrayList<Vec2f>(points.size)
        for (p in points) {
            val prev = cleaned.lastOrNull()
            if (prev == null || distSq2d(prev, p) > 1e-8f) {
                cleaned.add(p)
            }
        }
        if (cleaned.size >= 2 && distSq2d(cleaned.first(), cleaned.last()) <= 1e-8f) {
            cleaned.removeAt(cleaned.lastIndex)
        }
        return if (cleaned.size >= 3) cleaned else emptyList()
    }

    private fun distSq2d(a: Vec2f, b: Vec2f): Float {
        val du = a.u - b.u
        val dv = a.v - b.v
        return du * du + dv * dv
    }

    private fun polygonArea2dCcw(poly: List<Vec2f>): Float {
        var doubleArea = 0.0
        val count = poly.size
        for (i in 0 until count) {
            val a = poly[i]
            val b = poly[(i + 1) % count]
            doubleArea += a.u.toDouble() * b.v.toDouble() - b.u.toDouble() * a.v.toDouble()
        }
        return (doubleArea * 0.5).toFloat().coerceAtLeast(0f)
    }

    private fun frameFor(axis: SliceAxis): PlaneFrame = when (axis) {
        SliceAxis.X -> PlaneFrame(
            normal = Vec3f(1f, 0f, 0f),
            uAxis = Vec3f(0f, 1f, 0f),
            vAxis = Vec3f(0f, 0f, 1f),
        )
        SliceAxis.Y -> PlaneFrame(
            normal = Vec3f(0f, 1f, 0f),
            uAxis = Vec3f(0f, 0f, 1f),
            vAxis = Vec3f(1f, 0f, 0f),
        )
        SliceAxis.Z -> PlaneFrame(
            normal = Vec3f(0f, 0f, 1f),
            uAxis = Vec3f(1f, 0f, 0f),
            vAxis = Vec3f(0f, 1f, 0f),
        )
    }

    private fun axisMin(box: Aabb3f, axis: SliceAxis): Float = when (axis) {
        SliceAxis.X -> box.minX
        SliceAxis.Y -> box.minY
        SliceAxis.Z -> box.minZ
    }

    private fun axisMax(box: Aabb3f, axis: SliceAxis): Float = when (axis) {
        SliceAxis.X -> box.maxX
        SliceAxis.Y -> box.maxY
        SliceAxis.Z -> box.maxZ
    }

    private fun coord(p: Vec3f, axis: SliceAxis): Float = when (axis) {
        SliceAxis.X -> p.x
        SliceAxis.Y -> p.y
        SliceAxis.Z -> p.z
    }
}
