package com.bykite.mortisespace.mortisecore

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Exact 3D convex-polyhedron Static & Dynamic SAT (Separating Axis Theorem) engine.
 * Handles rectilinear boxes, sloped dovetail cheeks, and mitered shoulders identically
 * with grazing-contact tolerance so 0.0mm flush fits slide cleanly without false locks.
 */
object InterferenceEngine {

    private const val GRAZING_EPS_MM = 2e-3f
    private const val AXIS_PARALLEL_EPS = 1e-6f

    /**
     * Checks whether two solid parts strictly interpenetrate (beyond [epsMm] grazing contact).
     */
    fun partsOverlap(
        partA: MortisePart,
        partB: MortisePart,
        epsMm: Float = GRAZING_EPS_MM,
    ): Boolean {
        if (!aabbStrictlyOverlaps(partA.mesh.boundsMm, partB.mesh.boundsMm, epsMm)) {
            return false
        }
        for (ca in partA.colliders) {
            for (cb in partB.colliders) {
                if (convexStrictlyOverlaps(ca, cb, epsMm)) {
                    return true
                }
            }
        }
        return false
    }

    /**
     * Verifies that no pair of parts in [assembly] interpenetrates in its assembled rest state.
     */
    fun findInitialOverlaps(
        assembly: MortiseAssembly,
        epsMm: Float = GRAZING_EPS_MM,
    ): List<Pair<String, String>> {
        val overlaps = ArrayList<Pair<String, String>>()
        val parts = assembly.parts
        for (i in parts.indices) {
            for (j in i + 1 until parts.size) {
                if (partsOverlap(parts[i], parts[j], epsMm)) {
                    overlaps.add(parts[i].id to parts[j].id)
                }
            }
        }
        return overlaps
    }

    /**
     * Exact analytical 3D axial sweep of [part] along [axis] against [staticParts].
     * Returns whether [part] can clear all static parts completely, or the exact blocking part,
     * free play distance before contact, 3D contact bounding box, and clipped 2D [ContactPatch].
     */
    fun checkAxialSweep(
        part: MortisePart,
        staticParts: List<MortisePart>,
        axis: PullAxis,
        maxDistanceMm: Float = 500f,
    ): SweepResult {
        val dir = axis.toVec3f()
        var bestHitDist = Float.POSITIVE_INFINITY
        var blockingId: String? = null
        var closest: Hit? = null

        for (other in staticParts) {
            if (other.id == part.id) continue
            for (ca in part.colliders) {
                for (cb in other.colliders) {
                    val hit = sweepConvexAgainstConvex(ca, cb, dir, maxDistanceMm)
                    if (hit != null && hit.distance < bestHitDist) {
                        bestHitDist = hit.distance
                        blockingId = other.id
                        closest = hit
                    }
                }
            }
        }

        return if (blockingId == null) {
            SweepResult(
                partId = part.id,
                axis = axis,
                canPullOut = true,
                blockedByPartId = null,
                freeTravelMm = maxDistanceMm,
                contactRegionMm = null,
            )
        } else {
            val hit = checkNotNull(closest)
            val region = contactBounds(hit, dir)
            val travelMm = bestHitDist.coerceAtLeast(0f)
            val patch = buildContactPatch(part.id, blockingId, hit, dir, travelMm, region)
            SweepResult(
                partId = part.id,
                axis = axis,
                canPullOut = false,
                blockedByPartId = blockingId,
                freeTravelMm = travelMm,
                contactRegionMm = region,
                contactCenterMm = region.center,
                contactNormal = hit.normal,
                contactExtentMm = Vec3f(region.sizeX, region.sizeY, region.sizeZ),
                contactPatch = patch,
            )
        }
    }

    /**
     * Computes the minimum safe travel distance (in mm) along [axis] for [part] to fully clear
     * all [staticParts], guaranteed to be at least `max(part.explodeDistanceMm * 0.90f, exactClearDist + 6f)`.
     */
    fun computeDetachDistanceMm(
        part: MortisePart,
        staticParts: List<MortisePart>,
        axis: PullAxis,
    ): Float {
        var exactClearDist = 0f
        val eps = GRAZING_EPS_MM
        for (other in staticParts) {
            if (other.id == part.id) continue
            val ob = other.mesh.boundsMm
            for (ca in part.colliders) {
                val ab = ca.aabb
                val transverseOverlap = when {
                    axis.dx != 0 ->
                        ab.maxY > ob.minY + eps && ob.maxY > ab.minY + eps &&
                            ab.maxZ > ob.minZ + eps && ob.maxZ > ab.minZ + eps
                    axis.dy != 0 ->
                        ab.maxX > ob.minX + eps && ob.maxX > ab.minX + eps &&
                            ab.maxZ > ob.minZ + eps && ob.maxZ > ab.minZ + eps
                    else ->
                        ab.maxX > ob.minX + eps && ob.maxX > ab.minX + eps &&
                            ab.maxY > ob.minY + eps && ob.maxY > ab.minY + eps
                }
                if (!transverseOverlap) continue
                val clear = when (axis) {
                    PullAxis.POS_X -> ob.maxX - ab.minX
                    PullAxis.NEG_X -> ab.maxX - ob.minX
                    PullAxis.POS_Y -> ob.maxY - ab.minY
                    PullAxis.NEG_Y -> ab.maxY - ob.minY
                    PullAxis.POS_Z -> ob.maxZ - ab.minZ
                    PullAxis.NEG_Z -> ab.maxZ - ob.minZ
                }
                if (clear > exactClearDist) {
                    exactClearDist = clear
                }
            }
        }
        return maxOf(part.explodeDistanceMm * 0.90f, exactClearDist + 6f)
    }

    /**
     * Returns all axes along which [partId] can be extracted completely given [removedPartIds].
     */
    fun legalPullAxes(
        assembly: MortiseAssembly,
        partId: String,
        removedPartIds: Set<String> = emptySet(),
    ): List<PullAxis> {
        val target = assembly.partById(partId) ?: return emptyList()
        if (partId in removedPartIds) return emptyList()
        val others = assembly.parts.filter { it.id != partId && it.id !in removedPartIds }
        if (others.isEmpty()) return PullAxis.entries.toList()

        val maxDist = maxOf(
            assembly.boundsMm.sizeX,
            assembly.boundsMm.sizeY,
            assembly.boundsMm.sizeZ,
        ) * 2.5f + 20f

        return PullAxis.entries.filter { axis ->
            checkAxialSweep(target, others, axis, maxDist).canPullOut
        }
    }

    /**
     * Solves a valid step-by-step single-axis extraction sequence until 1 final anchor part remains.
     * Uses deterministic BFS over remaining-part subsets so complex multi-step interlocks are
     * always found if physically solvable.
     */
    fun solveDisassembly(assembly: MortiseAssembly): List<SolveStep>? {
        val allIds = assembly.parts.map { it.id }
        if (allIds.size <= 1) return emptyList()

        data class Node(val removed: Set<String>, val steps: List<SolveStep>)

        val queue = ArrayDeque<Node>()
        val visited = HashSet<Set<String>>()
        queue.add(Node(emptySet(), emptyList()))
        visited.add(emptySet())

        while (queue.isNotEmpty()) {
            val current = queue.removeFirst()
            val remaining = allIds.filter { it !in current.removed }
            if (remaining.size <= 1) {
                return current.steps
            }
            for (partId in remaining) {
                val axes = legalPullAxes(assembly, partId, current.removed)
                if (axes.isNotEmpty()) {
                    val part = assembly.partById(partId)!!
                    val preferredAxis = axes.maxByOrNull { axis ->
                        axis.toVec3f().dot(part.explodeDirection)
                    } ?: axes.first()

                    val nextRemoved = current.removed + partId
                    if (nextRemoved !in visited) {
                        visited.add(nextRemoved)
                        val nextSteps = current.steps + SolveStep(
                            stepIndex = current.steps.size + 1,
                            partId = partId,
                            axis = preferredAxis,
                        )
                        if (allIds.size - nextRemoved.size <= 1) {
                            return nextSteps
                        }
                        queue.add(Node(nextRemoved, nextSteps))
                    }
                }
            }
        }
        return null
    }

    private fun aabbStrictlyOverlaps(a: Aabb3f, b: Aabb3f, eps: Float): Boolean {
        return a.maxX > b.minX + eps &&
            b.maxX > a.minX + eps &&
            a.maxY > b.minY + eps &&
            b.maxY > a.minY + eps &&
            a.maxZ > b.minZ + eps &&
            b.maxZ > a.minZ + eps
    }

    private fun convexStrictlyOverlaps(
        a: ConvexPolyhedron,
        b: ConvexPolyhedron,
        eps: Float,
    ): Boolean {
        if (!aabbStrictlyOverlaps(a.aabb, b.aabb, eps)) return false
        if (a.isAxisAlignedBox && b.isAxisAlignedBox) return true

        val axes = collectSatAxes(a, b)
        for (axis in axes) {
            val (aMin, aMax) = project(a.vertices, axis)
            val (bMin, bMax) = project(b.vertices, axis)
            if (aMax <= bMin + eps || bMax <= aMin + eps) {
                return false
            }
        }
        return true
    }

    /**
     * Exact dynamic SAT sweep of convex polyhedron [a] moving along unit vector [dir]
     * from distance 0 to [maxDist] against stationary convex polyhedron [b].
     * Returns earliest genuine collision distance >= 0, or null if clear.
     */
    private data class Hit(
        val distance: Float,
        val normal: Vec3f,
        val moving: ConvexPolyhedron,
        val fixed: ConvexPolyhedron,
    )

    private fun sweepConvexAgainstConvex(
        a: ConvexPolyhedron,
        b: ConvexPolyhedron,
        dir: Vec3f,
        maxDist: Float,
    ): Hit? {
        val broad = sweepAabbAgainstAabb(a, b, dir, maxDist) ?: return null
        if (a.isAxisAlignedBox && b.isAxisAlignedBox) return broad

        var tFirst = Float.NEGATIVE_INFINITY
        var normal = -dir
        var strictStart = 0f
        var tLast = maxDist
        val axes = collectSatAxes(a, b)

        for (axis in axes) {
            val (aMin, aMax) = project(a.vertices, axis)
            val (bMin, bMax) = project(b.vertices, axis)
            val speed = dir.dot(axis)

            if (abs(speed) < AXIS_PARALLEL_EPS) {
                if (aMax <= bMin + GRAZING_EPS_MM || bMax <= aMin + GRAZING_EPS_MM) {
                    return null
                }
            } else {
                val enter = (if (speed > 0) bMin - aMax else bMax - aMin) / speed
                val exit = (if (speed > 0) bMax - aMin else bMin - aMax) / speed
                if (enter > tFirst) {
                    tFirst = enter
                    normal = if (speed > 0) -axis else axis
                }
                val margin = GRAZING_EPS_MM / abs(speed)
                strictStart = maxOf(strictStart, enter + margin)
                tLast = minOf(tLast, exit - margin)
                if (strictStart >= tLast) return null
            }
        }

        return Hit(tFirst.coerceAtLeast(0f), normal.normalized(), a, b)
    }

    private fun sweepAabbAgainstAabb(
        moving: ConvexPolyhedron,
        fixed: ConvexPolyhedron,
        dir: Vec3f,
        maxDist: Float,
    ): Hit? {
        val a = moving.aabb
        val b = fixed.aabb
        val e = GRAZING_EPS_MM
        if (dir.x == 0f && (a.maxX <= b.minX + e || b.maxX <= a.minX + e)) return null
        if (dir.y == 0f && (a.maxY <= b.minY + e || b.maxY <= a.minY + e)) return null
        if (dir.z == 0f && (a.maxZ <= b.minZ + e || b.maxZ <= a.minZ + e)) return null
        val enter = when {
            dir.x > 0 -> b.minX - a.maxX
            dir.x < 0 -> a.minX - b.maxX
            dir.y > 0 -> b.minY - a.maxY
            dir.y < 0 -> a.minY - b.maxY
            dir.z > 0 -> b.minZ - a.maxZ
            else -> a.minZ - b.maxZ
        }
        val exit = enter + when {
            dir.x != 0f -> a.sizeX + b.sizeX
            dir.y != 0f -> a.sizeY + b.sizeY
            else -> a.sizeZ + b.sizeZ
        }
        if (maxOf(0f, enter + e) >= minOf(maxDist, exit - e)) return null
        return Hit(enter.coerceAtLeast(0f), -dir, moving, fixed)
    }

    private fun collectSatAxes(a: ConvexPolyhedron, b: ConvexPolyhedron): List<Vec3f> {
        val axes = ArrayList<Vec3f>(a.faceNormals.size + b.faceNormals.size + a.edgeDirs.size * b.edgeDirs.size)
        for (n in a.faceNormals) addAxisUnique(axes, n)
        for (n in b.faceNormals) addAxisUnique(axes, n)
        for (ea in a.edgeDirs) {
            for (eb in b.edgeDirs) {
                val c = ea.cross(eb)
                val lenSq = c.lengthSquared()
                if (lenSq > 1e-6f) {
                    addAxisUnique(axes, c.normalized())
                }
            }
        }
        return axes
    }

    private fun addAxisUnique(list: MutableList<Vec3f>, n: Vec3f) {
        if (n.lengthSquared() < 1e-6f) return
        for (existing in list) {
            val d = existing.dot(n)
            if (d > 0.9995f || d < -0.9995f) return
        }
        list.add(n)
    }

    private fun project(vertices: List<Vec3f>, axis: Vec3f): Pair<Float, Float> {
        var minP = Float.POSITIVE_INFINITY
        var maxP = Float.NEGATIVE_INFINITY
        for (v in vertices) {
            val p = v.dot(axis)
            if (p < minP) minP = p
            if (p > maxP) maxP = p
        }
        return minP to maxP
    }

    private fun contactBounds(hit: Hit, dir: Vec3f): Aabb3f {
        val delta = dir * hit.distance
        val a = hit.moving
        val b = hit.fixed
        val shiftedA = a.aabb.translated(delta)
        var bounds = shiftedA.intersection(b.aabb) ?: run {
            val mid = (shiftedA.center + b.aabb.center) * 0.5f
            Aabb3f(mid.x - 1.5f, mid.y - 1.5f, mid.z - 1.5f, mid.x + 1.5f, mid.y + 1.5f, mid.z + 1.5f)
        }
        if (!a.isAxisAlignedBox || !b.isAxisAlignedBox) {
            // A contact vertex is an intersection of the support plane and two boundary planes.
            val n = hit.normal
            val height = b.vertices.maxOf { n.dot(it) }
            val planes = listOf(a.translated(delta), b).flatMap { solid ->
                solid.faceNormals.flatMap { axis ->
                    val (lo, hi) = project(solid.vertices, axis)
                    listOf(axis to hi, -axis to -lo)
                }
            }
            val points = mutableListOf<Vec3f>()
            for (i in planes.indices) for (j in 0 until i) {
                val (u, h) = planes[i]
                val (v, k) = planes[j]
                val cross = u.cross(v)
                val det = n.dot(cross)
                if (abs(det) < AXIS_PARALLEL_EPS) continue
                val p = (cross * height + v.cross(n) * h + n.cross(u) * k) * (1f / det)
                if (planes.all { (axis, limit) -> axis.dot(p) <= limit + 1e-4f }) points.add(p)
            }
            if (points.isNotEmpty()) bounds = Aabb3f.fromPoints(points)
        }
        val c = bounds.center
        val hx = maxOf(bounds.sizeX / 2, 0.75f)
        val hy = maxOf(bounds.sizeY / 2, 0.75f)
        val hz = maxOf(bounds.sizeZ / 2, 0.75f)
        return Aabb3f(c.x - hx, c.y - hy, c.z - hz, c.x + hx, c.y + hy, c.z + hz)
    }

    /**
     * Clips [hit.moving] (translated to contact distance) and [hit.fixed] onto the exact
     * support plane perpendicular to [hit.normal] via 2D Sutherland-Hodgman half-plane clipping,
     * producing a CCW contact polygon with exact area, centroid, and contact classification.
     */
    private fun buildContactPatch(
        movingPartId: String,
        fixedPartId: String,
        hit: Hit,
        dir: Vec3f,
        travelMm: Float,
        fallbackRegion: Aabb3f,
    ): ContactPatch {
        val rawN = hit.normal.normalized()
        val unitN = if (rawN.lengthSquared() > 1e-6f) rawN else (-dir).normalized()
        val n = Vec3f(
            if (unitN.x == 0f) 0f else unitN.x,
            if (unitN.y == 0f) 0f else unitN.y,
            if (unitN.z == 0f) 0f else unitN.z,
        )
        val ref = if (abs(n.z) < 0.9f) Vec3f(0f, 0f, 1f) else Vec3f(1f, 0f, 0f)
        val uAxis = ref.cross(n).normalized()
        val vAxis = n.cross(uAxis).normalized()

        val delta = dir * hit.distance
        val aShifted = hit.moving.translated(delta)
        val b = hit.fixed
        val planeD = b.vertices.maxOf { n.dot(it) }
        val origin = n * planeD

        fun to2D(p: Vec3f): Vec2f {
            val rel = p - origin
            return Vec2f(rel.dot(uAxis), rel.dot(vAxis))
        }

        val clipped2D: List<Vec2f> = if (hit.moving.isAxisAlignedBox && hit.fixed.isAxisAlignedBox) {
            val aBox = aShifted.aabb
            val bBox = b.aabb
            val corners3D = when {
                abs(n.x) > 0.5f -> {
                    val px = if (n.x > 0f) bBox.maxX else bBox.minX
                    val y0 = maxOf(aBox.minY, bBox.minY)
                    val y1 = minOf(aBox.maxY, bBox.maxY)
                    val z0 = maxOf(aBox.minZ, bBox.minZ)
                    val z1 = minOf(aBox.maxZ, bBox.maxZ)
                    val yy0 = if (y0 > y1) (y0 + y1) * 0.5f else y0
                    val yy1 = if (y0 > y1) (y0 + y1) * 0.5f else y1
                    val zz0 = if (z0 > z1) (z0 + z1) * 0.5f else z0
                    val zz1 = if (z0 > z1) (z0 + z1) * 0.5f else z1
                    listOf(
                        Vec3f(px, yy0, zz0),
                        Vec3f(px, yy1, zz0),
                        Vec3f(px, yy1, zz1),
                        Vec3f(px, yy0, zz1),
                    )
                }
                abs(n.y) > 0.5f -> {
                    val py = if (n.y > 0f) bBox.maxY else bBox.minY
                    val x0 = maxOf(aBox.minX, bBox.minX)
                    val x1 = minOf(aBox.maxX, bBox.maxX)
                    val z0 = maxOf(aBox.minZ, bBox.minZ)
                    val z1 = minOf(aBox.maxZ, bBox.maxZ)
                    val xx0 = if (x0 > x1) (x0 + x1) * 0.5f else x0
                    val xx1 = if (x0 > x1) (x0 + x1) * 0.5f else x1
                    val zz0 = if (z0 > z1) (z0 + z1) * 0.5f else z0
                    val zz1 = if (z0 > z1) (z0 + z1) * 0.5f else z1
                    listOf(
                        Vec3f(xx0, py, zz0),
                        Vec3f(xx1, py, zz0),
                        Vec3f(xx1, py, zz1),
                        Vec3f(xx0, py, zz1),
                    )
                }
                else -> {
                    val pz = if (n.z > 0f) bBox.maxZ else bBox.minZ
                    val x0 = maxOf(aBox.minX, bBox.minX)
                    val x1 = minOf(aBox.maxX, bBox.maxX)
                    val y0 = maxOf(aBox.minY, bBox.minY)
                    val y1 = minOf(aBox.maxY, bBox.maxY)
                    val xx0 = if (x0 > x1) (x0 + x1) * 0.5f else x0
                    val xx1 = if (x0 > x1) (x0 + x1) * 0.5f else x1
                    val yy0 = if (y0 > y1) (y0 + y1) * 0.5f else y0
                    val yy1 = if (y0 > y1) (y0 + y1) * 0.5f else y1
                    listOf(
                        Vec3f(xx0, yy0, pz),
                        Vec3f(xx1, yy0, pz),
                        Vec3f(xx1, yy1, pz),
                        Vec3f(xx0, yy1, pz),
                    )
                }
            }
            corners3D.map(::to2D)
        } else {
            var uMin = Float.POSITIVE_INFINITY
            var uMax = Float.NEGATIVE_INFINITY
            var vMin = Float.POSITIVE_INFINITY
            var vMax = Float.NEGATIVE_INFINITY
            for (v in b.vertices) {
                val p2 = to2D(v)
                if (p2.u < uMin) uMin = p2.u
                if (p2.u > uMax) uMax = p2.u
                if (p2.v < vMin) vMin = p2.v
                if (p2.v > vMax) vMax = p2.v
            }
            var poly = listOf(
                Vec2f(uMin - 1f, vMin - 1f),
                Vec2f(uMax + 1f, vMin - 1f),
                Vec2f(uMax + 1f, vMax + 1f),
                Vec2f(uMin - 1f, vMax + 1f),
            )
            val solids = listOf(aShifted, b)
            outer@ for (solid in solids) {
                for (axis in solid.faceNormals) {
                    val (lo, hi) = project(solid.vertices, axis)
                    poly = clipAgainstHalfSpaceOnPlane(poly, axis, hi, origin, uAxis, vAxis)
                    if (poly.isEmpty()) break@outer
                    poly = clipAgainstHalfSpaceOnPlane(poly, -axis, -lo, origin, uAxis, vAxis)
                    if (poly.isEmpty()) break@outer
                }
            }
            poly
        }

        val projectedFallback = fallbackRegion.center - n * (n.dot(fallbackRegion.center) - planeD)
        return finalizeContactPatch(
            movingPartId = movingPartId,
            fixedPartId = fixedPartId,
            normal = n,
            origin = origin,
            uAxis = uAxis,
            vAxis = vAxis,
            raw2D = clipped2D,
            travelMm = travelMm,
            fallbackPoint = projectedFallback,
        )
    }

    private fun clipAgainstHalfSpaceOnPlane(
        poly: List<Vec2f>,
        halfNormal: Vec3f,
        halfLimit: Float,
        planeOrigin: Vec3f,
        uAxis: Vec3f,
        vAxis: Vec3f,
    ): List<Vec2f> {
        val cu = halfNormal.dot(uAxis)
        val cv = halfNormal.dot(vAxis)
        val len = sqrt(cu * cu + cv * cv)
        if (len < 1e-5f) return poly
        val nu = cu / len
        val nv = cv / len
        val rhs = (halfLimit - halfNormal.dot(planeOrigin)) / len
        return clipPolygon2D(poly, nu, nv, rhs)
    }

    private fun clipPolygon2D(
        poly: List<Vec2f>,
        nu: Float,
        nv: Float,
        rhs: Float,
    ): List<Vec2f> {
        if (poly.isEmpty()) return emptyList()
        val eps = 2e-4f
        val out = ArrayList<Vec2f>(poly.size + 1)
        var prev = poly.last()
        var prevDist = nu * prev.u + nv * prev.v - rhs
        var prevIn = prevDist <= eps
        for (curr in poly) {
            val currDist = nu * curr.u + nv * curr.v - rhs
            val currIn = currDist <= eps
            if (currIn != prevIn) {
                val denom = prevDist - currDist
                val t = if (abs(denom) > 1e-9f) (prevDist / denom).coerceIn(0f, 1f) else 0.5f
                out.add(Vec2f(prev.u + (curr.u - prev.u) * t, prev.v + (curr.v - prev.v) * t))
            }
            if (currIn) {
                out.add(curr)
            }
            prev = curr
            prevDist = currDist
            prevIn = currIn
        }
        return out
    }

    private fun finalizeContactPatch(
        movingPartId: String,
        fixedPartId: String,
        normal: Vec3f,
        origin: Vec3f,
        uAxis: Vec3f,
        vAxis: Vec3f,
        raw2D: List<Vec2f>,
        travelMm: Float,
        fallbackPoint: Vec3f,
    ): ContactPatch {
        fun dist2(a: Vec2f, b: Vec2f): Float {
            val du = a.u - b.u
            val dv = a.v - b.v
            return sqrt(du * du + dv * dv)
        }

        fun to3D(p: Vec2f): Vec3f = origin + uAxis * p.u + vAxis * p.v

        val dedup = ArrayList<Vec2f>(raw2D.size)
        for (pt in raw2D) {
            if (!pt.u.isFinite() || !pt.v.isFinite()) continue
            val last = dedup.lastOrNull()
            if (last == null || dist2(pt, last) > 1e-3f) {
                dedup.add(pt)
            }
        }
        if (dedup.size > 1 && dist2(dedup.first(), dedup.last()) <= 1e-3f) {
            dedup.removeAt(dedup.lastIndex)
        }

        if (dedup.size >= 3) {
            var signedArea2 = 0.0
            for (i in dedup.indices) {
                val a = dedup[i]
                val b = dedup[(i + 1) % dedup.size]
                signedArea2 += a.u.toDouble() * b.v.toDouble() - b.u.toDouble() * a.v.toDouble()
            }
            val area = abs(signedArea2) * 0.5
            if (area > 1e-2) {
                val ordered = if (signedArea2 < 0.0) dedup.asReversed() else dedup
                val posArea2 = abs(signedArea2)
                var cx = 0.0
                var cy = 0.0
                for (i in ordered.indices) {
                    val a = ordered[i]
                    val b = ordered[(i + 1) % ordered.size]
                    val cross = a.u.toDouble() * b.v.toDouble() - b.u.toDouble() * a.v.toDouble()
                    cx += (a.u + b.u) * cross
                    cy += (a.v + b.v) * cross
                }
                val inv = 1.0 / (3.0 * posArea2)
                val centroid = to3D(Vec2f((cx * inv).toFloat(), (cy * inv).toFloat()))
                return ContactPatch(
                    movingPartId = movingPartId,
                    fixedPartId = fixedPartId,
                    normal = normal,
                    verticesMm = ordered.map(::to3D),
                    areaMm2 = area.toFloat(),
                    centroidMm = centroid,
                    travelMm = travelMm,
                    kind = ContactKind.FACE,
                )
            }
        }

        if (dedup.size >= 2) {
            var bestA = dedup[0]
            var bestB = dedup[1]
            var bestD = dist2(bestA, bestB)
            for (i in dedup.indices) {
                for (j in i + 1 until dedup.size) {
                    val d = dist2(dedup[i], dedup[j])
                    if (d > bestD) {
                        bestD = d
                        bestA = dedup[i]
                        bestB = dedup[j]
                    }
                }
            }
            if (bestD > 1e-2f) {
                val pA = to3D(bestA)
                val pB = to3D(bestB)
                return ContactPatch(
                    movingPartId = movingPartId,
                    fixedPartId = fixedPartId,
                    normal = normal,
                    verticesMm = listOf(pA, pB),
                    areaMm2 = 0f,
                    centroidMm = (pA + pB) * 0.5f,
                    travelMm = travelMm,
                    kind = ContactKind.EDGE,
                )
            }
        }

        val singlePt = if (dedup.isNotEmpty()) to3D(dedup.first()) else fallbackPoint
        return ContactPatch(
            movingPartId = movingPartId,
            fixedPartId = fixedPartId,
            normal = normal,
            verticesMm = listOf(singlePt),
            areaMm2 = 0f,
            centroidMm = singlePt,
            travelMm = travelMm,
            kind = ContactKind.POINT,
        )
    }

    /**
     * Computes physically faithful C1-smooth signed displacement along the attempted blocked pull axis (in mm).
     * Strictly guarantees:
     *   - Global C1 continuity over [0, 420ms] with zero piecewise jump at 75ms
     *   - Forward travel never exceeds SAT-computed [forwardFreeTravelMm] (zero interpenetration!)
     *   - Backward elastic rebound never exceeds [oppositeFreeTravelMm] (capped at 2.4mm for crisp feedback)
     */
    fun computeBlockedRecoilOffsetMm(
        ageMs: Long,
        forwardFreeTravelMm: Float,
        oppositeFreeTravelMm: Float,
    ): Float {
        if (ageMs <= 0L || ageMs >= 420L) return 0f
        val maxFwd = forwardFreeTravelMm.coerceIn(0f, 3.0f)
        val maxBack = oppositeFreeTravelMm.coerceIn(0f, 2.4f)
        val t = ageMs.toFloat()

        val fwdContact = smoothPulse(t, 0f, 160f)
        val backRebound = 0.72f * smoothPulse(t, 100f, 330f)
        val fwdSettle = 0.16f * smoothPulse(t, 280f, 420f)

        val offset = maxFwd * (fwdContact + fwdSettle) - maxBack * backRebound
        return offset.coerceIn(-maxBack, maxFwd)
    }

    private fun smoothPulse(t: Float, start: Float, end: Float): Float {
        if (t <= start || t >= end) return 0f
        val s = sin(PI * ((t - start) / (end - start)).toDouble()).toFloat()
        return s * s
    }
}
