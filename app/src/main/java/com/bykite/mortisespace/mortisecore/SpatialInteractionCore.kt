package com.bykite.mortisespace.mortisecore

import kotlin.math.cos
import kotlin.math.sin

data class DragAxisProjection(val axis: PullAxis, val alignment: Float, val dragMagnitude: Float)

object SpatialDragAxisMapper {
    fun projectViewDragToPullAxis(
        dragX: Float, dragY: Float, stageYawDeg: Float, stagePitchDeg: Float,
        dragZ: Float = 0f, minDragMagnitude: Float = 0.015f, minAlignment: Float = 0.35f,
    ): DragAxisProjection? {
        val drag = Vec3f(dragX, dragY, dragZ)
        val length = drag.length()
        if (!length.isFinite() || length <= 0f || length < minDragMagnitude ||
            !stageYawDeg.isFinite() || !stagePitchDeg.isFinite()) return null
        val yaw = Math.toRadians(stageYawDeg.toDouble())
        val pitch = Math.toRadians(stagePitchDeg.toDouble())
        val cy = cos(yaw).toFloat()
        val sy = sin(yaw).toFloat()
        val cp = cos(pitch).toFloat()
        val sp = sin(pitch).toFloat()
        // Rᵀ drag gives the three dot products with columns of Rx(pitch) Ry(yaw).
        val z = cp * dragZ - sp * dragY
        val local = Vec3f(cy * dragX - sy * z, cp * dragY + sp * dragZ, sy * dragX + cy * z)
        val axis = PullAxis.entries.maxBy { local.dot(it.toVec3f()) }
        val alignment = (local.dot(axis.toVec3f()) / length).coerceAtMost(1f)
        return if (alignment >= minAlignment) DragAxisProjection(axis, alignment, length) else null
    }

    fun pickPartAtLocalPointMm(
        assembly: MortiseAssembly, pointLocalMm: Vec3f, removedPartIds: Set<String> = emptySet(),
        explodeProgress: Float = 0f, maxSnapDistanceMm: Float = 48f,
    ): String? {
        if (!pointLocalMm.isFinite() || !explodeProgress.isFinite() || maxSnapDistanceMm < 0f) return null
        var best = maxSnapDistanceMm * maxSnapDistanceMm
        var id: String? = null
        for (part in assembly.parts) {
            if (part.id in removedPartIds) continue
            val p = pointLocalMm - part.explodeDirection * (part.explodeDistanceMm * explodeProgress.coerceIn(0f, 1f))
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
