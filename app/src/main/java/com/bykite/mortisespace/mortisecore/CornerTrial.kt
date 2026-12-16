package com.bykite.mortisespace.mortisecore

import kotlin.math.abs

data class CornerTrial(val x: Float = 0f, val z: Float = 0f, val limit: Float = 12f) {
    init {
        require(limit.isFinite() && x in 0f..45f && z in 0f..limit)
    }

    fun move(assembly: MortiseAssembly, id: String, targetMm: Float): CornerTrial {
        require(assembly.type == JointType.ZONGJIAO_CORNER)
        if (!targetMm.isFinite()) return this
        val axis = when (id) {
            "rail_x" -> PullAxis.POS_X
            "rail_z" -> PullAxis.POS_Z
            else -> return this
        }
        val alongX = axis == PullAxis.POS_X
        val current = if (alongX) x else z
        val target = targetMm.coerceIn(0f, if (alongX) 45f else limit)
        if (target == current) return this

        val direction = if (target > current) axis else axis.opposite()
        // Probe beyond the frame target so SAT's grazing tolerance cannot hide first contact.
        val free = sweep(assembly, direction, maxOf(500f, abs(target - current))).freeTravelMm
        val next = if (target > current) minOf(target, current + free) else maxOf(target, current - free)
        return if (alongX) copy(x = next) else copy(z = next)
    }

    fun obstruction(assembly: MortiseAssembly, axis: PullAxis = PullAxis.POS_X): SweepResult {
        require(assembly.type == JointType.ZONGJIAO_CORNER)
        return sweep(assembly, axis, 500f)
    }

    private fun sweep(assembly: MortiseAssembly, axis: PullAxis, distance: Float): SweepResult {
        val leg = requireNotNull(assembly.partById("leg_y"))
        // checkAxialSweep only reads part IDs and colliders. Leave render vertices in the blank frame.
        fun rail(id: String, delta: Vec3f): MortisePart {
            val part = requireNotNull(assembly.partById(id))
            return if (delta == Vec3f.ZERO) part else part.copy(colliders = part.colliders.map { it.translated(delta) })
        }
        val railX = rail("rail_x", Vec3f(x, 0f, 0f))
        val railZ = rail("rail_z", Vec3f(0f, 0f, z))
        return if (axis.dx != 0) {
            InterferenceEngine.checkAxialSweep(railX, listOf(leg, railZ), axis, distance)
        } else {
            InterferenceEngine.checkAxialSweep(railZ, listOf(leg, railX), axis, distance)
        }
    }
}
