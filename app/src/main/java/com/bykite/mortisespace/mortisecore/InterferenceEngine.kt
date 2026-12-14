package com.bykite.mortisespace.mortisecore

import kotlin.math.abs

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
     * free play distance before contact, and 3D contact bounding box for visual red highlight.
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
            SweepResult(
                partId = part.id,
                axis = axis,
                canPullOut = false,
                blockedByPartId = blockingId,
                freeTravelMm = bestHitDist.coerceAtLeast(0f),
                contactRegionMm = region,
                contactCenterMm = region.center,
                contactNormal = hit.normal,
                contactExtentMm = Vec3f(region.sizeX, region.sizeY, region.sizeZ),
            )
        }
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
                    // Prefer the part's nominal explode axis when legal for intuitive guidance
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
    private data class Hit(val distance: Float, val normal: Vec3f, val moving: ConvexPolyhedron, val fixed: ConvexPolyhedron)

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
                // No relative motion along this axis: grazing or separated means clear forever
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
                // Only the grazing test uses shrunken intervals; report the actual support plane.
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
     * Computes physically faithful signed displacement along the attempted blocked pull axis (in mm).
     * Strictly guarantees:
     *   - Forward travel never exceeds SAT-computed [forwardFreeTravelMm] (zero interpenetration!)
     *   - Backward elastic rebound never exceeds [oppositeFreeTravelMm] (capped at 2.4mm for crisp feedback)
     */
    fun computeBlockedRecoilOffsetMm(
        ageMs: Long,
        forwardFreeTravelMm: Float,
        oppositeFreeTravelMm: Float,
    ): Float {
        if (ageMs < 0L || ageMs >= 420L) return 0f
        val maxFwd = forwardFreeTravelMm.coerceIn(0f, 3.0f)
        val maxBack = oppositeFreeTravelMm.coerceIn(0f, 2.4f)
        return when {
            ageMs < 75L -> {
                // Smoothly advance strictly up to the exact SAT contact boundary
                val u = ageMs / 75f
                maxFwd * kotlin.math.sin(u * (kotlin.math.PI * 0.5)).toFloat()
            }
            else -> {
                // Crisp damped recoil away from the solid wall, strictly within [-maxBack, +maxFwd]
                val u = ((ageMs - 75f) / 345f).coerceIn(0f, 1f)
                val decay = (1f - u) * (1f - u)
                val wave = -kotlin.math.sin(u * kotlin.math.PI * 2.0).toFloat()
                val raw = if (wave >= 0f) wave * maxFwd * decay else wave * maxBack * decay
                raw.coerceIn(-maxBack, maxFwd)
            }
        }
    }
}
