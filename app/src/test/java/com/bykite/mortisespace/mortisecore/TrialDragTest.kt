package com.bykite.mortisespace.mortisecore

import org.junit.Assert.*
import org.junit.Test
import kotlin.math.*

class TrialDragTest {
    @Test fun picoPixelTraceDoesNotInstantlyExhaustTheRail() {
        val drag = TrialDrag(PullAxis.POS_X, true)
        // Replayed PICO pointer deltas with an explicit test density and the observed model scale.
        val trace = listOf(13 to 0, 50 to 25, 12 to 0, 12 to 12)
        var travel = 0f
        for ((dx,dy) in trace) {
            val p = stageDragMetres(dx.toFloat(),dy.toFloat(),0f,.0005f)
            travel += drag.travel(p.x,p.y,p.z,-43f,24f,.005236f)
        }
        assertEquals(11.52f,travel,.1f)
        assertTrue((stageDragMetres(1000f,2000f,3000f,.001f) - Vec3f(1f,-2f,3f)).length() < 1e-6f)
    }

    @Test fun sameDisplayedDragReachesTheSamePointInDepthAndOnThePointerPlane() {
        var oldError = 0f
        var newError = 0f
        var count = 0
        for (yaw in listOf(-43f,-50f,37f)) for (scale in listOf(.003f,.00407f,.0055f))
            for (axis in listOf(PullAxis.POS_X, PullAxis.POS_Z)) {
                val angle = Math.toRadians(yaw.toDouble())
                val pitch = Math.toRadians(24.0)
                val depth = if (axis == PullAxis.POS_X) -sin(angle) else cos(angle)
                val x = (if (axis == PullAxis.POS_X) cos(angle) else sin(angle)).toFloat()*scale*12
                val y = (-depth*sin(pitch)).toFloat()*scale*12
                val z = (depth*cos(pitch)).toFloat()*scale*12
                val direct = TrialDrag(axis, false).travel(x,y,z,yaw,24f,scale)
                assertEquals(12f,direct,.0001f)
                val old = SpatialDragAxisMapper.projectContinuousRailDrag(x,y,0f,yaw,24f,scale,axis)!!
                val projected = TrialDrag(axis, true).travel(x,y,0f,yaw,24f,scale)
                oldError += abs(old.axialDisplacementMm-12f)
                newError += abs(projected-12f)
                count++
            }
        println("12mm projected pull cases=$count meanAbsoluteErrorMm before=${oldError/count} after=${newError/count}")
        assertTrue(newError < oldError * .1f)
    }

    @Test fun tremorCancelsButSlowMovementAndReversalArePreserved() {
        val hand = TrialDrag(PullAxis.POS_X, false)
        fun move(x: Float) = hand.travel(x,0f,0f,0f,0f,.004f)
        repeat(100) {
            assertEquals(0f,move(.00032f),0f)
            assertEquals(0f,move(-.00032f),0f)
        }
        var total = 0f
        repeat(100) { total += move(.00008f) }
        assertEquals(2f,total,.14f)
        assertEquals(0f,move(Float.NaN),0f)
        assertTrue(move(.4f)>45f)
        assertEquals(-1f,move(-.004f),.001f)
    }

    @Test fun sustainedAndBouncingContactOnlyPulseOnce() {
        val hand = TrialDrag(PullAxis.POS_Z, true)
        assertTrue(hand.pulse(true,10))
        assertFalse(hand.pulse(true,50))
        assertFalse(hand.pulse(false,65))
        assertFalse(hand.pulse(true,90))
        assertFalse(hand.pulse(true,500))
        assertFalse(hand.pulse(false,501))
        assertTrue(hand.pulse(true,502))
    }
}
