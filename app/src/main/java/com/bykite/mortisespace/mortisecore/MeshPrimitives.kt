package com.bykite.mortisespace.mortisecore

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.roundToLong

/**
 * Pure-Kotlin geometry builders guaranteeing watertight closed 2-manifold meshes
 * with outward-facing normals, grain-aligned UVs, and exact convex collision shapes.
 */
internal class TriangleMeshAccumulator(
    private val grainAxis: GrainAxis,
    private val uvScaleMm: Float = 72f,
) {
    private val pos = ArrayList<Float>(512)
    private val norm = ArrayList<Float>(512)
    private val uv = ArrayList<Float>(384)
    private val uv1 = ArrayList<Float>(384)
    private val idx = ArrayList<Int>(512)

    private val grainDir: Vec3f = when (grainAxis) {
        GrainAxis.X -> Vec3f(1f, 0f, 0f)
        GrainAxis.Y -> Vec3f(0f, 1f, 0f)
        GrainAxis.Z -> Vec3f(0f, 0f, 1f)
    }

    private var minX = Float.POSITIVE_INFINITY
    private var minY = Float.POSITIVE_INFINITY
    private var minZ = Float.POSITIVE_INFINITY
    private var maxX = Float.NEGATIVE_INFINITY
    private var maxY = Float.NEGATIVE_INFINITY
    private var maxZ = Float.NEGATIVE_INFINITY

    fun addQuad(p0: Vec3f, p1: Vec3f, p2: Vec3f, p3: Vec3f, normal: Vec3f, ao: Float = 1f) {
        val n = normal.normalized()
        val base = pos.size / 3
        addVertex(p0, n, ao)
        addVertex(p1, n, ao)
        addVertex(p2, n, ao)
        addVertex(p3, n, ao)
        // Two CCW triangles: (0, 1, 2) and (0, 2, 3)
        idx.add(base)
        idx.add(base + 1)
        idx.add(base + 2)
        idx.add(base)
        idx.add(base + 2)
        idx.add(base + 3)
    }

    fun addTriangle(p0: Vec3f, p1: Vec3f, p2: Vec3f, normal: Vec3f, ao: Float = 1f) {
        val n = normal.normalized()
        val base = pos.size / 3
        addVertex(p0, n, ao)
        addVertex(p1, n, ao)
        addVertex(p2, n, ao)
        idx.add(base)
        idx.add(base + 1)
        idx.add(base + 2)
    }

    private fun addVertex(p: Vec3f, n: Vec3f, ao: Float) {
        pos.add(p.x)
        pos.add(p.y)
        pos.add(p.z)
        norm.add(n.x)
        norm.add(n.y)
        norm.add(n.z)
        val mapped = projectWoodUv(p, n)
        uv.add(mapped.u)
        uv.add(mapped.v)
        uv1.add(ao.coerceIn(0.42f, 1.0f))
        uv1.add(if (abs(n.dot(grainDir)) > 0.707f) 1f else 0f)

        if (p.x < minX) minX = p.x
        if (p.y < minY) minY = p.y
        if (p.z < minZ) minZ = p.z
        if (p.x > maxX) maxX = p.x
        if (p.y > maxY) maxY = p.y
        if (p.z > maxZ) maxZ = p.z
    }

    /**
     * Maps U along the timber grain axis (long growth fibers) and V across the ring axis,
     * so procedural wood grain flows naturally along every timber member and end-grain faces.
     */
    private fun projectWoodUv(p: Vec3f, n: Vec3f): Vec2f {
        val ax = abs(n.x)
        val ay = abs(n.y)
        val az = abs(n.z)
        val inv = 1f / uvScaleMm
        return when (grainAxis) {
            GrainAxis.X -> when {
                ax >= ay && ax >= az -> Vec2f(p.y * inv * 1.4f, p.z * inv * 1.4f) // end grain
                ay >= az -> Vec2f(p.x * inv, p.z * inv * 1.35f)
                else -> Vec2f(p.x * inv, p.y * inv * 1.35f)
            }
            GrainAxis.Y -> when {
                ay >= ax && ay >= az -> Vec2f(p.x * inv * 1.4f, p.z * inv * 1.4f) // end grain
                ax >= az -> Vec2f(p.y * inv, p.z * inv * 1.35f)
                else -> Vec2f(p.y * inv, p.x * inv * 1.35f)
            }
            GrainAxis.Z -> when {
                az >= ax && az >= ay -> Vec2f(p.x * inv * 1.4f, p.y * inv * 1.4f) // end grain
                ax >= ay -> Vec2f(p.z * inv, p.y * inv * 1.35f)
                else -> Vec2f(p.z * inv, p.x * inv * 1.35f)
            }
        }
    }

    fun build(): PartMesh {
        require(idx.isNotEmpty()) { "Generated part mesh has zero triangles" }
        return PartMesh(
            positions = pos.toFloatArray(),
            normals = norm.toFloatArray(),
            uvs = uv.toFloatArray(),
            indices = idx.toIntArray(),
            boundsMm = Aabb3f(minX, minY, minZ, maxX, maxY, maxZ),
            uv1 = uv1.toFloatArray(),
        )
    }
}

/**
 * Non-uniform 3D rectilinear grid solid. Adjacent occupied cells suppress internal faces
 * automatically, guaranteeing zero T-junctions and watertight 2-manifold geometry.
 */
internal class RectGridPart(
    val xs: FloatArray,
    val ys: FloatArray,
    val zs: FloatArray,
) {
    val nx: Int = xs.size - 1
    val ny: Int = ys.size - 1
    val nz: Int = zs.size - 1
    private val occ = BooleanArray(nx * ny * nz)

    private fun index(ix: Int, iy: Int, iz: Int): Int = (ix * ny + iy) * nz + iz

    fun set(ix: Int, iy: Int, iz: Int, value: Boolean) {
        if (ix in 0 until nx && iy in 0 until ny && iz in 0 until nz) {
            occ[index(ix, iy, iz)] = value
        }
    }

    fun get(ix: Int, iy: Int, iz: Int): Boolean {
        if (ix !in 0 until nx || iy !in 0 until ny || iz !in 0 until nz) return false
        return occ[index(ix, iy, iz)]
    }

    fun buildMesh(grainAxis: GrainAxis): PartMesh {
        var bMinX = Float.POSITIVE_INFINITY
        var bMinY = Float.POSITIVE_INFINITY
        var bMinZ = Float.POSITIVE_INFINITY
        var bMaxX = Float.NEGATIVE_INFINITY
        var bMaxY = Float.NEGATIVE_INFINITY
        var bMaxZ = Float.NEGATIVE_INFINITY
        for (ix in 0 until nx) {
            val x0 = xs[ix]
            val x1 = xs[ix + 1]
            if (x1 - x0 <= 1e-5f) continue
            for (iy in 0 until ny) {
                val y0 = ys[iy]
                val y1 = ys[iy + 1]
                if (y1 - y0 <= 1e-5f) continue
                for (iz in 0 until nz) {
                    if (!get(ix, iy, iz)) continue
                    val z0 = zs[iz]
                    val z1 = zs[iz + 1]
                    if (z1 - z0 <= 1e-5f) continue
                    if (x0 < bMinX) bMinX = x0
                    if (x1 > bMaxX) bMaxX = x1
                    if (y0 < bMinY) bMinY = y0
                    if (y1 > bMaxY) bMaxY = y1
                    if (z0 < bMinZ) bMinZ = z0
                    if (z1 > bMaxZ) bMaxZ = z1
                }
            }
        }
        val spanX = (bMaxX - bMinX).coerceAtLeast(1e-3f)
        val spanY = (bMaxY - bMinY).coerceAtLeast(1e-3f)
        val spanZ = (bMaxZ - bMinZ).coerceAtLeast(1e-3f)

        fun hasWallStep(px: Int, py: Int, pz: Int, tx: Int, ty: Int, tz: Int): Boolean {
            val x1 = px + tx
            val y1 = py + ty
            val z1 = pz + tz
            if (x1 !in 0 until nx || y1 !in 0 until ny || z1 !in 0 until nz) return false
            if (get(x1, y1, z1)) return true
            val thin = when {
                tx != 0 -> xs[x1 + 1] - xs[x1] < 1.0f
                ty != 0 -> ys[y1 + 1] - ys[y1] < 1.0f
                else -> zs[z1 + 1] - zs[z1] < 1.0f
            }
            return thin && get(px + 2 * tx, py + 2 * ty, pz + 2 * tz)
        }

        fun computeFaceAo(ix: Int, iy: Int, iz: Int, dx: Int, dy: Int, dz: Int): Float {
            val isOuter = when {
                dx < 0 -> xs[ix] <= bMinX + 1e-3f
                dx > 0 -> xs[ix + 1] >= bMaxX - 1e-3f
                dy < 0 -> ys[iy] <= bMinY + 1e-3f
                dy > 0 -> ys[iy + 1] >= bMaxY - 1e-3f
                dz < 0 -> zs[iz] <= bMinZ + 1e-3f
                else -> zs[iz + 1] >= bMaxZ - 1e-3f
            }
            if (isOuter) return 1.0f

            var hasCeiling = false
            var sx = ix + dx
            var sy = iy + dy
            var sz = iz + dz
            while (sx in 0 until nx && sy in 0 until ny && sz in 0 until nz) {
                if (get(sx, sy, sz)) {
                    hasCeiling = true
                    break
                }
                sx += dx
                sy += dy
                sz += dz
            }

            val fx = ix + dx
            val fy = iy + dy
            val fz = iz + dz
            val hasSecondProbe = if (fx in 0 until nx && fy in 0 until ny && fz in 0 until nz) {
                val frontThin = when {
                    dx != 0 -> xs[fx + 1] - xs[fx] < 1.0f
                    dy != 0 -> ys[fy + 1] - ys[fy] < 1.0f
                    else -> zs[fz + 1] - zs[fz] < 1.0f
                }
                val fx2 = fx + dx
                val fy2 = fy + dy
                val fz2 = fz + dz
                frontThin && fx2 in 0 until nx && fy2 in 0 until ny && fz2 in 0 until nz && !get(fx2, fy2, fz2)
            } else {
                false
            }

            fun walled(tx: Int, ty: Int, tz: Int): Boolean {
                if (hasWallStep(fx, fy, fz, tx, ty, tz)) return true
                if (hasSecondProbe && hasWallStep(fx + dx, fy + dy, fz + dz, tx, ty, tz)) return true
                return false
            }

            var wallCount = 0
            if (dx != 0) {
                if (walled(0, -1, 0)) wallCount++
                if (walled(0, 1, 0)) wallCount++
                if (walled(0, 0, -1)) wallCount++
                if (walled(0, 0, 1)) wallCount++
            } else if (dy != 0) {
                if (walled(-1, 0, 0)) wallCount++
                if (walled(1, 0, 0)) wallCount++
                if (walled(0, 0, -1)) wallCount++
                if (walled(0, 0, 1)) wallCount++
            } else {
                if (walled(-1, 0, 0)) wallCount++
                if (walled(1, 0, 0)) wallCount++
                if (walled(0, -1, 0)) wallCount++
                if (walled(0, 1, 0)) wallCount++
            }

            val depthRatio = when {
                dx < 0 -> (xs[ix] - bMinX) / spanX
                dx > 0 -> (bMaxX - xs[ix + 1]) / spanX
                dy < 0 -> (ys[iy] - bMinY) / spanY
                dy > 0 -> (bMaxY - ys[iy + 1]) / spanY
                dz < 0 -> (zs[iz] - bMinZ) / spanZ
                else -> (bMaxZ - zs[iz + 1]) / spanZ
            }.coerceIn(0f, 1f)

            var ao = 1.0f
            if (hasCeiling) ao -= 0.24f
            ao -= wallCount * 0.10f
            ao -= depthRatio * 0.14f
            return ao.coerceIn(0.42f, 0.92f)
        }

        val acc = TriangleMeshAccumulator(grainAxis)
        for (ix in 0 until nx) {
            val x0 = xs[ix]
            val x1 = xs[ix + 1]
            if (x1 - x0 <= 1e-5f) continue
            for (iy in 0 until ny) {
                val y0 = ys[iy]
                val y1 = ys[iy + 1]
                if (y1 - y0 <= 1e-5f) continue
                for (iz in 0 until nz) {
                    if (!get(ix, iy, iz)) continue
                    val z0 = zs[iz]
                    val z1 = zs[iz + 1]
                    if (z1 - z0 <= 1e-5f) continue

                    // -X face (normal -1, 0, 0), CCW looking from -X
                    if (!get(ix - 1, iy, iz)) {
                        acc.addQuad(
                            Vec3f(x0, y0, z0),
                            Vec3f(x0, y0, z1),
                            Vec3f(x0, y1, z1),
                            Vec3f(x0, y1, z0),
                            Vec3f(-1f, 0f, 0f),
                            computeFaceAo(ix, iy, iz, -1, 0, 0),
                        )
                    }
                    // +X face (normal +1, 0, 0), CCW looking from +X
                    if (!get(ix + 1, iy, iz)) {
                        acc.addQuad(
                            Vec3f(x1, y0, z1),
                            Vec3f(x1, y0, z0),
                            Vec3f(x1, y1, z0),
                            Vec3f(x1, y1, z1),
                            Vec3f(1f, 0f, 0f),
                            computeFaceAo(ix, iy, iz, 1, 0, 0),
                        )
                    }
                    // -Y face (normal 0, -1, 0), CCW looking from -Y
                    if (!get(ix, iy - 1, iz)) {
                        acc.addQuad(
                            Vec3f(x0, y0, z0),
                            Vec3f(x1, y0, z0),
                            Vec3f(x1, y0, z1),
                            Vec3f(x0, y0, z1),
                            Vec3f(0f, -1f, 0f),
                            computeFaceAo(ix, iy, iz, 0, -1, 0),
                        )
                    }
                    // +Y face (normal 0, +1, 0), CCW looking from +Y
                    if (!get(ix, iy + 1, iz)) {
                        acc.addQuad(
                            Vec3f(x0, y1, z1),
                            Vec3f(x1, y1, z1),
                            Vec3f(x1, y1, z0),
                            Vec3f(x0, y1, z0),
                            Vec3f(0f, 1f, 0f),
                            computeFaceAo(ix, iy, iz, 0, 1, 0),
                        )
                    }
                    // -Z face (normal 0, 0, -1), CCW looking from -Z
                    if (!get(ix, iy, iz - 1)) {
                        acc.addQuad(
                            Vec3f(x1, y0, z0),
                            Vec3f(x0, y0, z0),
                            Vec3f(x0, y1, z0),
                            Vec3f(x1, y1, z0),
                            Vec3f(0f, 0f, -1f),
                            computeFaceAo(ix, iy, iz, 0, 0, -1),
                        )
                    }
                    // +Z face (normal 0, 0, +1), CCW looking from +Z
                    if (!get(ix, iy, iz + 1)) {
                        acc.addQuad(
                            Vec3f(x0, y0, z1),
                            Vec3f(x1, y0, z1),
                            Vec3f(x1, y1, z1),
                            Vec3f(x0, y1, z1),
                            Vec3f(0f, 0f, 1f),
                            computeFaceAo(ix, iy, iz, 0, 0, 1),
                        )
                    }
                }
            }
        }
        return acc.build()
    }

    /**
     * Greedily merges occupied grid cells into maximal axis-aligned convex boxes
     * to keep 3D sweep collision tests fast while preserving exact solid volume.
     */
    fun buildMergedColliders(): List<ConvexPolyhedron> {
        val visited = BooleanArray(nx * ny * nz)
        val result = ArrayList<ConvexPolyhedron>()

        fun isFreeOcc(ix: Int, iy: Int, iz: Int): Boolean {
            val k = index(ix, iy, iz)
            return occ[k] && !visited[k]
        }

        for (ix in 0 until nx) {
            for (iy in 0 until ny) {
                for (iz in 0 until nz) {
                    if (!isFreeOcc(ix, iy, iz)) continue

                    var endZ = iz + 1
                    while (endZ < nz && isFreeOcc(ix, iy, endZ)) endZ++

                    var endY = iy + 1
                    outerY@ while (endY < ny) {
                        for (z in iz until endZ) {
                            if (!isFreeOcc(ix, endY, z)) break@outerY
                        }
                        endY++
                    }

                    var endX = ix + 1
                    outerX@ while (endX < nx) {
                        for (y in iy until endY) {
                            for (z in iz until endZ) {
                                if (!isFreeOcc(endX, y, z)) break@outerX
                            }
                        }
                        endX++
                    }

                    for (x in ix until endX) {
                        for (y in iy until endY) {
                            for (z in iz until endZ) {
                                visited[index(x, y, z)] = true
                            }
                        }
                    }

                    val box = Aabb3f(xs[ix], ys[iy], zs[iz], xs[endX], ys[endY], zs[endZ])
                    if (box.sizeX > 1e-5f && box.sizeY > 1e-5f && box.sizeZ > 1e-5f) {
                        result.add(ConvexPolyhedron.fromAabb(box))
                    }
                }
            }
        }
        return result
    }
}

/**
 * Splits a multi-part coarse voxel assignment into per-part [RectGridPart] solids with
 * exact [toleranceMm] clearance between distinct parts while preserving full internal
 * continuity within each part and outer silhouette dimensions.
 */
internal object ToleranceVoxelGridBuilder {

    private data class AxisExpansion(
        val fineCoords: FloatArray,
        val coarseRanges: Array<IntRange>,
    )

    private fun expandAxis(coarse: FloatArray, halfTol: Float): AxisExpansion {
        val count = coarse.size - 1
        if (halfTol <= 1e-5f) {
            return AxisExpansion(
                fineCoords = coarse.copyOf(),
                coarseRanges = Array(count) { i -> i..i },
            )
        }
        // Each interior plane c[i] (1..count-1) becomes [c[i]-halfTol, c[i]+halfTol].
        // Outer planes c[0] and c[count] stay exact so outer timber profile does not shrink.
        val coords = ArrayList<Float>(count * 2 + 1)
        val ranges = ArrayList<IntRange>(count * 2 - 1)
        coords.add(coarse[0])
        for (i in 0 until count) {
            val lo = if (i == 0) coarse[0] else coarse[i] + halfTol
            val hi = if (i == count - 1) coarse[count] else coarse[i + 1] - halfTol
            require(hi > lo + 1e-4f) {
                "Tolerance ${halfTol * 2f}mm exceeds coarse voxel span ${coarse[i + 1] - coarse[i]}mm"
            }
            if (i > 0) {
                // Bridge strip spanning [coarse[i] - halfTol, coarse[i] + halfTol], touches coarse i-1 and i
                coords.add(lo)
                ranges.add((i - 1)..i)
            }
            coords.add(hi)
            ranges.add(i..i)
        }
        return AxisExpansion(coords.toFloatArray(), ranges.toTypedArray())
    }

    fun buildPartGrid(
        coarseXs: FloatArray,
        coarseYs: FloatArray,
        coarseZs: FloatArray,
        ownerAt: (ix: Int, iy: Int, iz: Int) -> Int,
        targetOwner: Int,
        toleranceMm: Float,
    ): RectGridPart {
        val halfTol = (toleranceMm * 0.5f).coerceAtLeast(0f)
        val ex = expandAxis(coarseXs, halfTol)
        val ey = expandAxis(coarseYs, halfTol)
        val ez = expandAxis(coarseZs, halfTol)
        val grid = RectGridPart(ex.fineCoords, ey.fineCoords, ez.fineCoords)

        for (fx in 0 until grid.nx) {
            val rx = ex.coarseRanges[fx]
            for (fy in 0 until grid.ny) {
                val ry = ey.coarseRanges[fy]
                for (fz in 0 until grid.nz) {
                    val rz = ez.coarseRanges[fz]
                    var allMatch = true
                    loop@ for (cx in rx) {
                        for (cy in ry) {
                            for (cz in rz) {
                                if (ownerAt(cx, cy, cz) != targetOwner) {
                                    allMatch = false
                                    break@loop
                                }
                            }
                        }
                    }
                    if (allMatch) {
                        grid.set(fx, fy, fz, true)
                    }
                }
            }
        }
        return grid
    }
}

/**
 * Structured 2.5D grid of convex XY quads extruded across Z layers.
 * Supports sloped cheeks (dovetails, tapered tenons) with zero T-junctions and
 * exact watertight closed 2-manifold geometry.
 */
internal class StructuredQuadComplexZ(
    private val cols: Int,
    private val rows: Int,
    private val verticesXY: Array<Array<Vec2f>>, // [cols + 1][rows + 1]
    private val zSlices: FloatArray,             // [layers + 1]
) {
    private val layers: Int = zSlices.size - 1
    private val occ = BooleanArray(cols * rows * layers)

    private fun index(c: Int, r: Int, l: Int): Int = (c * rows + r) * layers + l

    fun setOccupied(c: Int, r: Int, l: Int, value: Boolean) {
        if (c in 0 until cols && r in 0 until rows && l in 0 until layers) {
            occ[index(c, r, l)] = value
        }
    }

    fun isOccupied(c: Int, r: Int, l: Int): Boolean {
        if (c !in 0 until cols || r !in 0 until rows || l !in 0 until layers) return false
        return occ[index(c, r, l)]
    }

    fun buildMesh(grainAxis: GrainAxis): PartMesh {
        val zMin = zSlices.first()
        val zMax = zSlices.last()
        val zSpan = (zMax - zMin).coerceAtLeast(1e-3f)

        fun computeCellFaceAo(c: Int, r: Int, l: Int, dc: Int, dr: Int, dl: Int): Float {
            val isOuter = (dc < 0 && c == 0) ||
                (dc > 0 && c == cols - 1) ||
                (dr < 0 && r == 0) ||
                (dr > 0 && r == rows - 1) ||
                (dl < 0 && l == 0) ||
                (dl > 0 && l == layers - 1)
            if (isOuter) return 1.0f

            var hasCeiling = false
            var sc = c + dc
            var sr = r + dr
            var sl = l + dl
            while (sc in 0 until cols && sr in 0 until rows && sl in 0 until layers) {
                if (isOccupied(sc, sr, sl)) {
                    hasCeiling = true
                    break
                }
                sc += dc
                sr += dr
                sl += dl
            }

            val fc = c + dc
            val fr = r + dr
            val fl = l + dl
            var wallCount = 0
            if (dc != 0) {
                if (isOccupied(fc, fr - 1, fl)) wallCount++
                if (isOccupied(fc, fr + 1, fl)) wallCount++
                if (isOccupied(fc, fr, fl - 1)) wallCount++
                if (isOccupied(fc, fr, fl + 1)) wallCount++
            } else if (dr != 0) {
                if (isOccupied(fc - 1, fr, fl)) wallCount++
                if (isOccupied(fc + 1, fr, fl)) wallCount++
                if (isOccupied(fc, fr, fl - 1)) wallCount++
                if (isOccupied(fc, fr, fl + 1)) wallCount++
            } else {
                if (isOccupied(fc - 1, fr, fl)) wallCount++
                if (isOccupied(fc + 1, fr, fl)) wallCount++
                if (isOccupied(fc, fr - 1, fl)) wallCount++
                if (isOccupied(fc, fr + 1, fl)) wallCount++
            }

            val depthRatio = when {
                dl < 0 -> (zSlices[l] - zMin) / zSpan
                dl > 0 -> (zMax - zSlices[l + 1]) / zSpan
                else -> 0.35f
            }.coerceIn(0f, 1f)

            var ao = 1.0f
            if (hasCeiling) ao -= 0.24f
            ao -= wallCount * 0.10f
            ao -= depthRatio * 0.14f
            return ao.coerceIn(0.42f, 0.92f)
        }

        val acc = TriangleMeshAccumulator(grainAxis)
        for (c in 0 until cols) {
            for (r in 0 until rows) {
                val p00 = verticesXY[c][r]
                val p10 = verticesXY[c + 1][r]
                val p11 = verticesXY[c + 1][r + 1]
                val p01 = verticesXY[c][r + 1]

                for (l in 0 until layers) {
                    if (!isOccupied(c, r, l)) continue
                    val z0 = zSlices[l]
                    val z1 = zSlices[l + 1]
                    if (z1 - z0 <= 1e-5f) continue

                    val b00 = Vec3f(p00.u, p00.v, z0)
                    val b10 = Vec3f(p10.u, p10.v, z0)
                    val b11 = Vec3f(p11.u, p11.v, z0)
                    val b01 = Vec3f(p01.u, p01.v, z0)

                    val t00 = Vec3f(p00.u, p00.v, z1)
                    val t10 = Vec3f(p10.u, p10.v, z1)
                    val t11 = Vec3f(p11.u, p11.v, z1)
                    val t01 = Vec3f(p01.u, p01.v, z1)

                    // Bottom (-Z): CCW looking from -Z is (b00, b01, b11, b10)
                    if (!isOccupied(c, r, l - 1)) {
                        acc.addQuad(b00, b01, b11, b10, Vec3f(0f, 0f, -1f), computeCellFaceAo(c, r, l, 0, 0, -1))
                    }
                    // Top (+Z): CCW looking from +Z is (t00, t10, t11, t01)
                    if (!isOccupied(c, r, l + 1)) {
                        acc.addQuad(t00, t10, t11, t01, Vec3f(0f, 0f, 1f), computeCellFaceAo(c, r, l, 0, 0, 1))
                    }
                    // South edge (r - 1): p00 -> p10, outward normal points toward -Y side
                    if (!isOccupied(c, r - 1, l)) {
                        val edge = b10 - b00
                        val n = edge.cross(Vec3f(0f, 0f, 1f)).normalized()
                        acc.addQuad(b00, b10, t10, t00, n, computeCellFaceAo(c, r, l, 0, -1, 0))
                    }
                    // East edge (c + 1): p10 -> p11
                    if (!isOccupied(c + 1, r, l)) {
                        val edge = b11 - b10
                        val n = edge.cross(Vec3f(0f, 0f, 1f)).normalized()
                        acc.addQuad(b10, b11, t11, t10, n, computeCellFaceAo(c, r, l, 1, 0, 0))
                    }
                    // North edge (r + 1): p11 -> p01
                    if (!isOccupied(c, r + 1, l)) {
                        val edge = b01 - b11
                        val n = edge.cross(Vec3f(0f, 0f, 1f)).normalized()
                        acc.addQuad(b11, b01, t01, t11, n, computeCellFaceAo(c, r, l, 0, 1, 0))
                    }
                    // West edge (c - 1): p01 -> p00
                    if (!isOccupied(c - 1, r, l)) {
                        val edge = b00 - b01
                        val n = edge.cross(Vec3f(0f, 0f, 1f)).normalized()
                        acc.addQuad(b01, b00, t00, t01, n, computeCellFaceAo(c, r, l, -1, 0, 0))
                    }
                }
            }
        }
        return acc.build()
    }

    fun buildColliders(): List<ConvexPolyhedron> {
        val result = ArrayList<ConvexPolyhedron>()
        for (c in 0 until cols) {
            for (r in 0 until rows) {
                val quad = listOf(
                    verticesXY[c][r],
                    verticesXY[c + 1][r],
                    verticesXY[c + 1][r + 1],
                    verticesXY[c][r + 1],
                )
                // Merge contiguous vertical layers for the same quad cell
                var l = 0
                while (l < layers) {
                    if (!isOccupied(c, r, l)) {
                        l++
                        continue
                    }
                    val startL = l
                    while (l + 1 < layers && isOccupied(c, r, l + 1)) l++
                    val z0 = zSlices[startL]
                    val z1 = zSlices[l + 1]
                    if (z1 - z0 > 1e-5f) {
                        result.add(ConvexPolyhedron.fromExtrudedQuadZ(quad, z0, z1))
                    }
                    l++
                }
            }
        }
        return result
    }
}

object MeshValidator {

    private data class QuantizedVertex(val qx: Long, val qy: Long, val qz: Long)
    private data class DirectedEdge(val a: QuantizedVertex, val b: QuantizedVertex)

    fun validate(mesh: PartMesh): MeshValidationReport {
        val positions = mesh.positions
        val normals = mesh.normals
        val indices = mesh.indices

        var allFinite = positions.isNotEmpty() && indices.isNotEmpty() && indices.size % 3 == 0
        for (v in positions) if (!v.isFinite()) { allFinite = false; break }
        if (allFinite) {
            for (n in normals) if (!n.isFinite()) { allFinite = false; break }
        }

        val edgeCounts = HashMap<DirectedEdge, Int>(indices.size)
        var signedVol6 = 0.0
        var degenerateCount = 0
        var normalMismatchCount = 0

        fun readPos(vi: Int): Vec3f = Vec3f(
            positions[vi * 3],
            positions[vi * 3 + 1],
            positions[vi * 3 + 2],
        )

        fun readNorm(vi: Int): Vec3f = Vec3f(
            normals[vi * 3],
            normals[vi * 3 + 1],
            normals[vi * 3 + 2],
        )

        fun quantize(p: Vec3f): QuantizedVertex = QuantizedVertex(
            (p.x * 10000.0).roundToLong(),
            (p.y * 10000.0).roundToLong(),
            (p.z * 10000.0).roundToLong(),
        )

        var t = 0
        while (t < indices.size) {
            val i0 = indices[t]
            val i1 = indices[t + 1]
            val i2 = indices[t + 2]
            t += 3

            val p0 = readPos(i0)
            val p1 = readPos(i1)
            val p2 = readPos(i2)

            val e1 = p1 - p0
            val e2 = p2 - p0
            val cross = e1.cross(e2)
            val area2 = cross.length()
            if (area2 < 1e-6f) {
                degenerateCount++
                continue
            }

            val geomN = cross * (1f / area2)
            val avgStoredN = (readNorm(i0) + readNorm(i1) + readNorm(i2)).normalized()
            if (geomN.dot(avgStoredN) < 0.9f) {
                normalMismatchCount++
            }

            // Signed volume contribution: p0 . (p1 x p2) / 6
            signedVol6 += p0.x.toDouble() * (p1.y.toDouble() * p2.z.toDouble() - p1.z.toDouble() * p2.y.toDouble()) +
                p0.y.toDouble() * (p1.z.toDouble() * p2.x.toDouble() - p1.x.toDouble() * p2.z.toDouble()) +
                p0.z.toDouble() * (p1.x.toDouble() * p2.y.toDouble() - p1.y.toDouble() * p2.x.toDouble())

            val q0 = quantize(p0)
            val q1 = quantize(p1)
            val q2 = quantize(p2)

            edgeCounts[DirectedEdge(q0, q1)] = (edgeCounts[DirectedEdge(q0, q1)] ?: 0) + 1
            edgeCounts[DirectedEdge(q1, q2)] = (edgeCounts[DirectedEdge(q1, q2)] ?: 0) + 1
            edgeCounts[DirectedEdge(q2, q0)] = (edgeCounts[DirectedEdge(q2, q0)] ?: 0) + 1
        }

        var openEdges = 0
        var nonManifoldEdges = 0
        for ((edge, count) in edgeCounts) {
            val revCount = edgeCounts[DirectedEdge(edge.b, edge.a)] ?: 0
            if (count != 1 || revCount != 1) {
                if (revCount == 0) openEdges++
                else nonManifoldEdges++
            }
        }

        val volume = signedVol6 / 6.0
        return MeshValidationReport(
            isWatertight = openEdges == 0 && nonManifoldEdges == 0,
            hasOutwardNormals = volume > 0.0 && normalMismatchCount == 0,
            signedVolumeMm3 = volume,
            openEdgeCount = openEdges,
            nonManifoldEdgeCount = nonManifoldEdges,
            degenerateTriangleCount = degenerateCount,
            allFinite = allFinite,
        )
    }
}

data class CreaseSegments(
    val startsMm: FloatArray,
    val endsMm: FloatArray,
) {
    val segmentCount: Int get() = startsMm.size / 3

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is CreaseSegments) return false
        return startsMm.contentEquals(other.startsMm) && endsMm.contentEquals(other.endsMm)
    }

    override fun hashCode(): Int = 31 * startsMm.contentHashCode() + endsMm.contentHashCode()
}

/**
 * Extracts crisp structural crease edges (dihedral angle > threshold or boundary seams),
 * filtering out coplanar voxel tessellation splits and quad diagonals, merging collinear
 * chains, and optionally extruding them into clean engineering outline tubes.
 */
object CreaseEdgeExtractor {

    private data class QuantizedPos(val qx: Long, val qy: Long, val qz: Long)
    private class MergeSeg(var a: Int, var b: Int, val dir: Vec3f, var active: Boolean = true)

    fun extractFeatureEdges(
        mesh: PartMesh,
        dihedralThresholdDeg: Float = 25f,
    ): CreaseSegments {
        val positions = mesh.positions
        val indices = mesh.indices
        if (positions.isEmpty() || indices.size < 3) {
            return CreaseSegments(FloatArray(0), FloatArray(0))
        }

        val vertexMap = HashMap<QuantizedPos, Int>(mesh.vertexCount)
        val weldedPositions = ArrayList<Vec3f>(mesh.vertexCount / 2 + 1)

        fun weldVertex(vi: Int): Int {
            val base = vi * 3
            val px = positions[base]
            val py = positions[base + 1]
            val pz = positions[base + 2]
            val key = QuantizedPos(
                (px * 100.0).roundToLong(),
                (py * 100.0).roundToLong(),
                (pz * 100.0).roundToLong(),
            )
            return vertexMap.getOrPut(key) {
                val id = weldedPositions.size
                weldedPositions.add(Vec3f(px, py, pz))
                id
            }
        }

        val edgeFaces = HashMap<Long, MutableList<Vec3f>>(indices.size)
        fun recordEdge(u: Int, v: Int, normal: Vec3f) {
            if (u == v) return
            val lo = if (u < v) u else v
            val hi = if (u < v) v else u
            val key = (lo.toLong() shl 32) or (hi.toLong() and 0xFFFFFFFFL)
            val list = edgeFaces.getOrPut(key) { ArrayList(2) }
            list.add(normal)
        }

        var t = 0
        while (t + 2 < indices.size) {
            val i0 = indices[t]
            val i1 = indices[t + 1]
            val i2 = indices[t + 2]
            t += 3

            val p0 = Vec3f(positions[i0 * 3], positions[i0 * 3 + 1], positions[i0 * 3 + 2])
            val p1 = Vec3f(positions[i1 * 3], positions[i1 * 3 + 1], positions[i1 * 3 + 2])
            val p2 = Vec3f(positions[i2 * 3], positions[i2 * 3 + 1], positions[i2 * 3 + 2])
            val cross = (p1 - p0).cross(p2 - p0)
            if (cross.lengthSquared() < 1e-10f) continue
            val faceNormal = cross.normalized()

            val w0 = weldVertex(i0)
            val w1 = weldVertex(i1)
            val w2 = weldVertex(i2)
            recordEdge(w0, w1, faceNormal)
            recordEdge(w1, w2, faceNormal)
            recordEdge(w2, w0, faceNormal)
        }

        val cosThreshold = cos(dihedralThresholdDeg.coerceIn(0f, 180f) * PI / 180.0).toFloat()
        val segments = ArrayList<MergeSeg>(edgeFaces.size / 4 + 1)

        for ((edgeKey, normals) in edgeFaces) {
            val isFeature = when (normals.size) {
                1 -> true
                2 -> normals[0].dot(normals[1]) < cosThreshold
                else -> true
            }
            if (!isFeature) continue
            val a = (edgeKey ushr 32).toInt()
            val b = (edgeKey and 0xFFFFFFFFL).toInt()
            val delta = weldedPositions[b] - weldedPositions[a]
            if (delta.lengthSquared() < 1e-8f) continue
            segments.add(MergeSeg(a, b, canonicalDir(delta)))
        }

        if (segments.isEmpty()) {
            return CreaseSegments(FloatArray(0), FloatArray(0))
        }

        val adj = Array(weldedPositions.size) { ArrayList<Int>(4) }
        for (si in segments.indices) {
            val seg = segments[si]
            adj[seg.a].add(si)
            adj[seg.b].add(si)
        }

        for (w in adj.indices) {
            var merged = true
            while (merged) {
                merged = false
                val list = adj[w]
                outer@ for (i in 0 until list.size) {
                    val s1Idx = list[i]
                    val s1 = segments[s1Idx]
                    if (!s1.active) continue
                    for (j in i + 1 until list.size) {
                        val s2Idx = list[j]
                        val s2 = segments[s2Idx]
                        if (!s2.active) continue
                        if (abs(s1.dir.dot(s2.dir)) <= 0.9995f) continue

                        val other1 = if (s1.a == w) s1.b else s1.a
                        val other2 = if (s2.a == w) s2.b else s2.a
                        if (other1 == other2) {
                            s2.active = false
                            list.removeAt(j)
                            merged = true
                            break@outer
                        }
                        val pw = weldedPositions[w]
                        val p1 = weldedPositions[other1]
                        val p2 = weldedPositions[other2]
                        if ((pw - p1).dot(p2 - pw) > 0f) {
                            s1.a = other1
                            s1.b = other2
                            s2.active = false
                            list.removeAt(j)
                            list.removeAt(i)
                            val other2List = adj[other2]
                            val posInOther2 = other2List.indexOf(s2Idx)
                            if (posInOther2 >= 0) {
                                other2List[posInOther2] = s1Idx
                            } else {
                                other2List.add(s1Idx)
                            }
                            merged = true
                            break@outer
                        }
                    }
                }
            }
        }

        var activeCount = 0
        for (seg in segments) if (seg.active) activeCount++
        val starts = FloatArray(activeCount * 3)
        val ends = FloatArray(activeCount * 3)
        var out = 0
        for (seg in segments) {
            if (!seg.active) continue
            val pa = weldedPositions[seg.a]
            val pb = weldedPositions[seg.b]
            starts[out] = pa.x
            starts[out + 1] = pa.y
            starts[out + 2] = pa.z
            ends[out] = pb.x
            ends[out + 1] = pb.y
            ends[out + 2] = pb.z
            out += 3
        }
        return CreaseSegments(starts, ends)
    }

    fun buildEdgeTubeMesh(
        segments: CreaseSegments,
        radiusMm: Float = 0.35f,
    ): PartMesh? {
        val count = segments.segmentCount
        if (count <= 0 || !radiusMm.isFinite() || radiusMm <= 1e-5f) return null

        val pos = ArrayList<Float>(count * 24 * 3)
        val norm = ArrayList<Float>(count * 24 * 3)
        val uv = ArrayList<Float>(count * 24 * 2)
        val uv1 = ArrayList<Float>(count * 24 * 2)
        val idx = ArrayList<Int>(count * 36)

        var minX = Float.POSITIVE_INFINITY
        var minY = Float.POSITIVE_INFINITY
        var minZ = Float.POSITIVE_INFINITY
        var maxX = Float.NEGATIVE_INFINITY
        var maxY = Float.NEGATIVE_INFINITY
        var maxZ = Float.NEGATIVE_INFINITY

        fun emitVertex(p: Vec3f, n: Vec3f, u: Float, v: Float) {
            pos.add(p.x)
            pos.add(p.y)
            pos.add(p.z)
            norm.add(n.x)
            norm.add(n.y)
            norm.add(n.z)
            uv.add(u)
            uv.add(v)
            uv1.add(1f)
            uv1.add(0f)
            if (p.x < minX) minX = p.x
            if (p.y < minY) minY = p.y
            if (p.z < minZ) minZ = p.z
            if (p.x > maxX) maxX = p.x
            if (p.y > maxY) maxY = p.y
            if (p.z > maxZ) maxZ = p.z
        }

        fun emitQuad(p0: Vec3f, p1: Vec3f, p2: Vec3f, p3: Vec3f, n: Vec3f) {
            val base = pos.size / 3
            emitVertex(p0, n, 0f, 0f)
            emitVertex(p1, n, 1f, 0f)
            emitVertex(p2, n, 1f, 1f)
            emitVertex(p3, n, 0f, 1f)
            idx.add(base)
            idx.add(base + 1)
            idx.add(base + 2)
            idx.add(base)
            idx.add(base + 2)
            idx.add(base + 3)
        }

        val starts = segments.startsMm
        val ends = segments.endsMm
        for (i in 0 until count) {
            val o = i * 3
            val a = Vec3f(starts[o], starts[o + 1], starts[o + 2])
            val b = Vec3f(ends[o], ends[o + 1], ends[o + 2])
            val axis = b - a
            val len = axis.length()
            if (!len.isFinite() || len < 1e-4f) continue
            val dir = axis * (1f / len)

            val ref = if (abs(dir.y) < 0.9f) Vec3f(0f, 1f, 0f) else Vec3f(1f, 0f, 0f)
            val u = dir.cross(ref).normalized()
            val v = dir.cross(u).normalized()

            val off0 = u * radiusMm
            val off1 = v * radiusMm
            val off2 = -off0
            val off3 = -off1

            val a0 = a + off0
            val a1 = a + off1
            val a2 = a + off2
            val a3 = a + off3
            val b0 = b + off0
            val b1 = b + off1
            val b2 = b + off2
            val b3 = b + off3

            val aRing = arrayOf(a0, a1, a2, a3)
            val bRing = arrayOf(b0, b1, b2, b3)
            for (k in 0 until 4) {
                val k1 = (k + 1) and 3
                val sideN = (aRing[k1] - aRing[k]).cross(dir).normalized()
                emitQuad(aRing[k], aRing[k1], bRing[k1], bRing[k], sideN)
            }
            emitQuad(a0, a3, a2, a1, -dir)
            emitQuad(b0, b1, b2, b3, dir)
        }

        if (idx.isEmpty()) return null
        return PartMesh(
            positions = pos.toFloatArray(),
            normals = norm.toFloatArray(),
            uvs = uv.toFloatArray(),
            indices = idx.toIntArray(),
            boundsMm = Aabb3f(minX, minY, minZ, maxX, maxY, maxZ),
            uv1 = uv1.toFloatArray(),
        )
    }

    private fun canonicalDir(v: Vec3f): Vec3f {
        val n = v.normalized()
        return when {
            n.x < -1e-4f -> -n
            abs(n.x) <= 1e-4f && n.y < -1e-4f -> -n
            abs(n.x) <= 1e-4f && abs(n.y) <= 1e-4f && n.z < 0f -> -n
            else -> n
        }
    }
}
