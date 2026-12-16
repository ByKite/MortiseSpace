package com.bykite.mortisespace.mortisecore

import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

// PICO SpatialDragValue reports container pixels with Y down. The rail solver uses metres with Y up.
internal fun stageDragMetres(dx: Float, dy: Float, dz: Float, metresPerPixel: Float) =
    Vec3f(dx * metresPerPixel, -dy * metresPerPixel, dz * metresPerPixel)

// Extend to the shoulder, leaving the interlocking cube and the other handle clear.
internal fun trialHandle(id: String, assembly: MortiseAssembly): Aabb3f {
    val pad = assembly.params.beamWidthMm * .083f
    val b = requireNotNull(assembly.partById(id)).mesh.boundsMm
    // The key rail starts inside the corner. Reference its neighbour, not its own hidden tip.
    val across = requireNotNull(assembly.partById(if (id == "rail_x") "rail_z" else "rail_x")).mesh.boundsMm
    return when (id) {
        "rail_x" -> b.copy(minX=across.maxX+pad+1f, maxX=b.maxX+pad,
            minY=b.minY-pad, maxY=b.maxY+pad, minZ=b.minZ-pad, maxZ=b.maxZ+pad)
        "rail_z" -> b.copy(minZ=across.maxZ+pad+1f, maxZ=b.maxZ+pad,
            minY=b.minY-pad, maxY=b.maxY+pad, minX=b.minX-pad, maxX=b.maxX+pad)
        else -> b
    }
}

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

// Reserve both full strokes before the first grab. The frame never chases the user's hand.
internal data class TrialFrame(val scale: Float, val offset: Vec3f)

internal fun trialFrame(assembly: MortiseAssembly, limit: Float, yaw: Float, pitch: Float,
                        requested: Float, half: Vec3f): TrialFrame {
    val y = Math.toRadians(yaw.toDouble())
    val p = Math.toRadians(pitch.toDouble())
    val cy = cos(y).toFloat(); val sy = sin(y).toFloat()
    val cp = cos(p).toFloat(); val sp = sin(p).toFloat()
    var x0 = 0f; var y0 = 0f; var z0 = 0f
    var x1 = 0f; var y1 = 0f; var z1 = 0f
    fun include(b: Aabb3f) {
        for (i in 0..7) {
            val x = if (i and 1 == 0) b.minX else b.maxX
            val yPos = if (i and 2 == 0) b.minY else b.maxY
            val z = if (i and 4 == 0) b.minZ else b.maxZ
            val d = cy*z - sy*x
            val rx = cy*x + sy*z
            val ry = cp*yPos - sp*d
            val rz = sp*yPos + cp*d
            x0 = minOf(x0,rx); x1 = maxOf(x1,rx)
            y0 = minOf(y0,ry); y1 = maxOf(y1,ry)
            z0 = minOf(z0,rz); z1 = maxOf(z1,rz)
        }
    }
    for (part in assembly.parts) {
        val b = part.mesh.boundsMm
        when (part.id) {
            "rail_x" -> include(b.copy(maxX=b.maxX+45f))
            "rail_z" -> {
                include(b.copy(maxZ=b.maxZ+limit))
                include(stopBounds(b,assembly.params.beamWidthMm,limit))
            }
            else -> include(b)
        }
    }
    val s = minOf(requested,1.98f*half.x/(x1-x0),1.98f*half.y/(y1-y0),1.98f*half.z/(z1-z0))
    return TrialFrame(s,Vec3f(
        (-.028f).coerceIn(-half.x-x0*s,half.x-x1*s),
        (-.032f).coerceIn(-half.y-y0*s,half.y-y1*s),
        (-.015f).coerceIn(-half.z-z0*s,half.z-z1*s)
    ))
}

internal fun stopBounds(rail: Aabb3f, width: Float, limit: Float): Aabb3f {
    val z = rail.maxZ+limit
    return Aabb3f(rail.center.x-width*2/3,rail.minY-width*10/36,z,
        rail.center.x+width*2/3,rail.minY+width*10/36,z+6f)
}
