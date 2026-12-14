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
        var blockingContact: Aabb3f? = null

        for (other in staticParts) {
            if (other.id == part.id) continue
            for (ca in part.colliders) {
                for (cb in other.colliders) {
                    val hitDist = sweepConvexAgainstConvex(ca, cb, dir, maxDistanceMm)
                    if (hitDist != null && hitDist < bestHitDist) {
                        bestHitDist = hitDist
                        blockingId = other.id
                        val shiftedAabb = ca.aabb.translated(dir * hitDist)
                        blockingContact = computeContactHighlightBox(shiftedAabb, cb.aabb)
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
            SweepResult(
                partId = part.id,
                axis = axis,
                canPullOut = false,
                blockedByPartId = blockingId,
                freeTravelMm = bestHitDist.coerceAtLeast(0f),
                contactRegionMm = blockingContact,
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
    private fun sweepConvexAgainstConvex(
        a: ConvexPolyhedron,
        b: ConvexPolyhedron,
        dir: Vec3f,
        maxDist: Float,
    ): Float? {
        if (a.isAxisAlignedBox && b.isAxisAlignedBox) {
            return sweepAabbAgainstAabb(a.aabb, b.aabb, dir, maxDist)
        }

        // Broad-phase AABB sweep rejection
        if (sweepAabbAgainstAabb(a.aabb, b.aabb, dir, maxDist) == null) {
            return null
        }

        var tFirst = 0f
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
            } else if (speed > 0f) {
                // a moves in +axis direction; shrink interval slightly by GRAZING_EPS_MM to ignore pure tangent slides
                val tEnter = (bMin + GRAZING_EPS_MM - aMax) / speed
                val tExit = (bMax - GRAZING_EPS_MM - aMin) / speed
                if (tEnter > tFirst) tFirst = tEnter
                if (tExit < tLast) tLast = tExit
                if (tFirst >= tLast) return null
            } else {
                // speed < 0f: a moves in -axis direction
                val tEnter = (bMax - GRAZING_EPS_MM - aMin) / speed
                val tExit = (bMin + GRAZING_EPS_MM - aMax) / speed
                if (tEnter > tFirst) tFirst = tEnter
                if (tExit < tLast) tLast = tExit
                if (tFirst >= tLast) return null
            }
        }

        return if (tFirst < tLast && tFirst <= maxDist) tFirst.coerceAtLeast(0f) else null
    }

    private fun sweepAabbAgainstAabb(
        a: Aabb3f,
        b: Aabb3f,
        dir: Vec3f,
        maxDist: Float,
    ): Float? {
        var tFirst = 0f
        var tLast = maxDist

        // X slab
        if (abs(dir.x) < AXIS_PARALLEL_EPS) {
            if (a.maxX <= b.minX + GRAZING_EPS_MM || b.maxX <= a.minX + GRAZING_EPS_MM) return null
        } else if (dir.x > 0f) {
            tFirst = maxOf(tFirst, (b.minX + GRAZING_EPS_MM - a.maxX) / dir.x)
            tLast = minOf(tLast, (b.maxX - GRAZING_EPS_MM - a.minX) / dir.x)
            if (tFirst >= tLast) return null
        } else {
            tFirst = maxOf(tFirst, (b.maxX - GRAZING_EPS_MM - a.minX) / dir.x)
            tLast = minOf(tLast, (b.minX + GRAZING_EPS_MM - a.maxX) / dir.x)
            if (tFirst >= tLast) return null
        }

        // Y slab
        if (abs(dir.y) < AXIS_PARALLEL_EPS) {
            if (a.maxY <= b.minY + GRAZING_EPS_MM || b.maxY <= a.minY + GRAZING_EPS_MM) return null
        } else if (dir.y > 0f) {
            tFirst = maxOf(tFirst, (b.minY + GRAZING_EPS_MM - a.maxY) / dir.y)
            tLast = minOf(tLast, (b.maxY - GRAZING_EPS_MM - a.minY) / dir.y)
            if (tFirst >= tLast) return null
        } else {
            tFirst = maxOf(tFirst, (b.maxY - GRAZING_EPS_MM - a.minY) / dir.y)
            tLast = minOf(tLast, (b.minY + GRAZING_EPS_MM - a.maxY) / dir.y)
            if (tFirst >= tLast) return null
        }

        // Z slab
        if (abs(dir.z) < AXIS_PARALLEL_EPS) {
            if (a.maxZ <= b.minZ + GRAZING_EPS_MM || b.maxZ <= a.minZ + GRAZING_EPS_MM) return null
        } else if (dir.z > 0f) {
            tFirst = maxOf(tFirst, (b.minZ + GRAZING_EPS_MM - a.maxZ) / dir.z)
            tLast = minOf(tLast, (b.maxZ - GRAZING_EPS_MM - a.minZ) / dir.z)
            if (tFirst >= tLast) return null
        } else {
            tFirst = maxOf(tFirst, (b.maxZ - GRAZING_EPS_MM - a.minZ) / dir.z)
            tLast = minOf(tLast, (b.minZ + GRAZING_EPS_MM - a.maxZ) / dir.z)
            if (tFirst >= tLast) return null
        }

        return if (tFirst < tLast && tFirst <= maxDist) tFirst.coerceAtLeast(0f) else null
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

    private fun computeContactHighlightBox(a: Aabb3f, b: Aabb3f): Aabb3f {
        val pad = 1.5f
        val expandedA = Aabb3f(a.minX - pad, a.minY - pad, a.minZ - pad, a.maxX + pad, a.maxY + pad, a.maxZ + pad)
        val expandedB = Aabb3f(b.minX - pad, b.minY - pad, b.minZ - pad, b.maxX + pad, b.maxY + pad, b.maxZ + pad)
        val overlap = expandedA.intersection(expandedB)
        if (overlap != null) {
            val cx = (overlap.minX + overlap.maxX) * 0.5f
            val cy = (overlap.minY + overlap.maxY) * 0.5f
            val cz = (overlap.minZ + overlap.maxZ) * 0.5f
            val hx = maxOf(overlap.sizeX * 0.5f, 3.0f)
            val hy = maxOf(overlap.sizeY * 0.5f, 3.0f)
            val hz = maxOf(overlap.sizeZ * 0.5f, 3.0f)
            return Aabb3f(cx - hx, cy - hy, cz - hz, cx + hx, cy + hy, cz + hz)
        }
        val mid = (a.center + b.center) * 0.5f
        return Aabb3f(mid.x - 4f, mid.y - 4f, mid.z - 4f, mid.x + 4f, mid.y + 4f, mid.z + 4f)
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
