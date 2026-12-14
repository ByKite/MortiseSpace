package com.bykite.mortisespace.mortisecore

import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

data class DragAxisProjection(val axis: PullAxis, val alignment: Float, val dragMagnitude: Float)

data class ContinuousRailDrag(
    val axis: PullAxis,
    val alignment: Float,
    val secondBestAlignment: Float,
    val axialDisplacementMm: Float,
    val dragMagnitudeMeters: Float,
)

object SpatialDragAxisMapper {
    fun projectViewDragToPullAxis(
        dragX: Float, dragY: Float, stageYawDeg: Float, stagePitchDeg: Float,
        dragZ: Float = 0f, minDragMagnitude: Float = 0.015f, minAlignment: Float = 0.35f,
    ): DragAxisProjection? {
        val drag = Vec3f(dragX, dragY, dragZ)
        val length = drag.length()
        if (!length.isFinite() || length <= 0f || length < minDragMagnitude ||
            !stageYawDeg.isFinite() || !stagePitchDeg.isFinite()) return null
        val local = viewToLocal(drag, stageYawDeg, stagePitchDeg)
        val axis = PullAxis.entries.maxBy { local.dot(it.toVec3f()) }
        val alignment = (local.dot(axis.toVec3f()) / length).coerceAtMost(1f)
        return if (alignment >= minAlignment) DragAxisProjection(axis, alignment, length) else null
    }

    /**
     * Projects a continuous view-space drag gesture (in meters) onto a constrained joint pull rail.
     * Rejects ambiguous diagonal drags unless dominant alignment >= [minAlignment] AND beats the
     * runner-up orthogonal axis by at least [minAxisMargin]. Once [lockedAxis] is acquired, keeps
     * tracking signed millimeter travel along that axis with hysteresis.
     */
    fun projectContinuousRailDrag(
        dragXMeters: Float,
        dragYMeters: Float,
        dragZMeters: Float,
        stageYawDeg: Float,
        stagePitchDeg: Float,
        displayScaleMetersPerMm: Float,
        lockedAxis: PullAxis? = null,
        minDragMeters: Float = 0.008f,
        minAlignment: Float = 0.72f,
        minAxisMargin: Float = 0.14f,
    ): ContinuousRailDrag? {
        val drag = Vec3f(dragXMeters, dragYMeters, dragZMeters)
        val length = drag.length()
        if (!drag.isFinite() || !length.isFinite() ||
            !stageYawDeg.isFinite() || !stagePitchDeg.isFinite() ||
            !displayScaleMetersPerMm.isFinite() || displayScaleMetersPerMm <= 1e-6f
        ) {
            return null
        }

        val localM = viewToLocal(drag, stageYawDeg, stagePitchDeg)
        if (lockedAxis != null) {
            val axialM = localM.dot(lockedAxis.toVec3f())
            val axialMm = axialM / displayScaleMetersPerMm
            val alignment: Float
            val secondBest: Float
            if (length > 1e-6f) {
                alignment = (axialM / length).coerceIn(-1f, 1f)
                val ax = abs(localM.x) / length
                val ay = abs(localM.y) / length
                val az = abs(localM.z) / length
                secondBest = when {
                    lockedAxis.dx != 0 -> maxOf(ay, az)
                    lockedAxis.dy != 0 -> maxOf(ax, az)
                    else -> maxOf(ax, ay)
                }.coerceIn(0f, 1f)
            } else {
                alignment = 0f
                secondBest = 0f
            }
            return ContinuousRailDrag(
                axis = lockedAxis,
                alignment = alignment,
                secondBestAlignment = secondBest,
                axialDisplacementMm = axialMm,
                dragMagnitudeMeters = length,
            )
        }

        if (length <= 0f || length < minDragMeters) return null
        val ux = localM.x / length
        val uy = localM.y / length
        val uz = localM.z / length
        val ax = abs(ux)
        val ay = abs(uy)
        val az = abs(uz)

        val axis: PullAxis
        val alignment: Float
        val secondBest: Float
        if (ax >= ay && ax >= az) {
            axis = if (ux >= 0f) PullAxis.POS_X else PullAxis.NEG_X
            alignment = ax.coerceAtMost(1f)
            secondBest = maxOf(ay, az).coerceAtMost(1f)
        } else if (ay >= ax && ay >= az) {
            axis = if (uy >= 0f) PullAxis.POS_Y else PullAxis.NEG_Y
            alignment = ay.coerceAtMost(1f)
            secondBest = maxOf(ax, az).coerceAtMost(1f)
        } else {
            axis = if (uz >= 0f) PullAxis.POS_Z else PullAxis.NEG_Z
            alignment = az.coerceAtMost(1f)
            secondBest = maxOf(ax, ay).coerceAtMost(1f)
        }

        if (alignment < minAlignment || (alignment - secondBest) < minAxisMargin) {
            return null
        }

        val axialMm = localM.dot(axis.toVec3f()) / displayScaleMetersPerMm
        return ContinuousRailDrag(
            axis = axis,
            alignment = alignment,
            secondBestAlignment = secondBest,
            axialDisplacementMm = axialMm,
            dragMagnitudeMeters = length,
        )
    }

    fun pickPartAtLocalPointMm(
        assembly: MortiseAssembly,
        pointLocalMm: Vec3f,
        removedPartIds: Set<String> = emptySet(),
        explodeProgress: Float = 0f,
        maxSnapDistanceMm: Float = 48f,
        partOffsetsMm: Map<String, Vec3f> = emptyMap(),
    ): String? {
        if (!pointLocalMm.isFinite() || !explodeProgress.isFinite() || maxSnapDistanceMm < 0f) return null
        var best = maxSnapDistanceMm * maxSnapDistanceMm
        var id: String? = null
        val clampedExplode = explodeProgress.coerceIn(0f, 1f)
        for (part in assembly.parts) {
            if (part.id in removedPartIds) continue
            val extraOffset = partOffsetsMm[part.id] ?: Vec3f.ZERO
            if (!extraOffset.isFinite()) continue
            val p = pointLocalMm - extraOffset - part.explodeDirection * (part.explodeDistanceMm * clampedExplode)
            for (solid in part.colliders) {
                val distance = distanceSquared(p, solid)
                if (distance == 0f) return part.id
                if (distance <= best && (id == null || distance < best)) {
                    best = distance
                    id = part.id
                }
            }
        }
        return id
    }

    // Rᵀ drag gives the three dot products with columns of Rx(pitch) Ry(yaw).
    private fun viewToLocal(drag: Vec3f, stageYawDeg: Float, stagePitchDeg: Float): Vec3f {
        val yaw = Math.toRadians(stageYawDeg.toDouble())
        val pitch = Math.toRadians(stagePitchDeg.toDouble())
        val cy = cos(yaw).toFloat()
        val sy = sin(yaw).toFloat()
        val cp = cos(pitch).toFloat()
        val sp = sin(pitch).toFloat()
        val z = cp * drag.z - sp * drag.y
        return Vec3f(cy * drag.x - sy * z, cp * drag.y + sp * drag.z, sy * drag.x + cy * z)
    }

    // Both factory collider types are CCW XY polygons extruded along Z.
    private fun distanceSquared(p: Vec3f, solid: ConvexPolyhedron): Float {
        val box = solid.aabb
        val dz = p.z - p.z.coerceIn(box.minZ, box.maxZ)
        val count = solid.vertices.size / 2
        var inside = true
        var nearest = Float.POSITIVE_INFINITY
        for (i in 0 until count) {
            val a = solid.vertices[i]
            val edge = solid.vertices[(i + 1) % count] - a
            if (edge.lengthSquared() == 0f) continue
            val offset = Vec3f(p.x - a.x, p.y - a.y, 0f)
            if (edge.cross(offset).z < 0f) inside = false
            val t = (offset.dot(edge) / edge.lengthSquared()).coerceIn(0f, 1f)
            nearest = minOf(nearest, (offset - edge * t).lengthSquared())
        }
        return dz * dz + if (inside) 0f else nearest
    }
}
