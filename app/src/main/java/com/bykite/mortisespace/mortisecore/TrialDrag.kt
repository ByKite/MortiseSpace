package com.bykite.mortisespace.mortisecore

import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

// PICO SpatialDragValue reports container pixels with Y down. The rail solver uses metres with Y up.
internal fun stageDragMetres(dx: Float, dy: Float, dz: Float, metresPerPixel: Float) =
    Vec3f(dx * metresPerPixel, -dy * metresPerPixel, dz * metresPerPixel)

/** One instance per grab. No spring or accumulated overtravel after collision. */
internal class TrialDrag(val axis: PullAxis, private val planar: Boolean) {
    private var pendingMm = 0f
    private var lastPulse = -1000L
    private var contact = false

    fun travel(dx: Float, dy: Float, dz: Float, yaw: Float, pitch: Float, scale: Float): Float {
        val step = SpatialDragAxisMapper.projectContinuousRailDrag(
            dx, dy, if (planar) 0f else dz, yaw, pitch, scale, axis
        ) ?: return 0f
        var mm = step.axialDisplacementMm
        if (planar) {
            // Least-squares travel on the visible rail. Cap gain for a nearly end-on rail.
            val angle = Math.toRadians(yaw.toDouble())
            val depth = (if (axis == PullAxis.POS_X) -sin(angle) else cos(angle)) *
                cos(Math.toRadians(pitch.toDouble()))
            mm /= (1.0 - depth*depth).coerceAtLeast(.50).toFloat()
        }
        if (!mm.isFinite()) return 0f
        pendingMm += mm
        // Accumulate slow deliberate travel, cancel sub-millimetre hand tremor.
        val threshold = (if (planar) .00031f else .00053f) / scale
        if (abs(pendingMm) < threshold) return 0f
        val result = pendingMm
        pendingMm = 0f
        return result
    }

    fun pulse(atContact: Boolean, nowMs: Long): Boolean {
        val fire = atContact && !contact && nowMs-lastPulse >= 130
        contact = atContact
        if (fire) lastPulse = nowMs
        return fire
    }
}
