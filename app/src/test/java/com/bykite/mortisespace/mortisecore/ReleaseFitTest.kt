package com.bykite.mortisespace.mortisecore

import org.junit.Assert.*
import org.junit.Test
import com.bykite.mortisespace.render.WoodTextureBudget
import com.bykite.mortisespace.render.waitForRoom
import com.pico.spatial.core.ecs.resource.ResourceLoadingException
import kotlinx.coroutines.runBlocking

class ReleaseFitTest {
    // First deltas recorded in the 6.3 simulator, including stale targets from the other arm.
    private fun pick(hit: String?, x: Float, dx: Float, dy: Float, pose: CornerTrial = CornerTrial()) =
        chooseRail(hit,x/2475f,dx,-dy,-43f,24f,pose)

    @Test fun immediateAlternatingPullsAndReturns() {
        assertEquals("rail_z",pick("rail_x",1085f,-35f,18f))
        assertEquals("rail_x",pick("rail_z",1392f,13f,13f,CornerTrial(z=12f)))
        assertEquals("rail_x",pick("rail_x",1405f,-12f,0f,CornerTrial(25f,12f)))
        assertEquals("rail_z",pick("rail_x",1146f,36f,0f,CornerTrial(z=12f)))
        assertEquals("rail_x",pick("rail_z",1388f,12f,12f))
        assertEquals("rail_x",pick("rail_z",1388f,15f,0f))
        assertEquals("rail_z",pick("rail_z",1388f,15f,0f,CornerTrial(z=12f)))
    }

    @Test fun innerGripStillHasAnUnambiguousAxisDuringReturn() {
        assertEquals("rail_x", chooseRail(null,.50936f,-76.1f,27.7f,-43f,24f,CornerTrial(25f,12f)))
        assertEquals("rail_x", chooseRail("rail_z",.52599f,15.2f,-5.2f,-43f,24f,CornerTrial()))
        assertEquals("rail_x", chooseRail(null,.51832f,-18.7f,6.3f,-43f,24f,CornerTrial(25f,12f)))
        assertNull(chooseRail(null,.5001f,15.2f,-5.2f,-43f,24f,CornerTrial()))
    }

    @Test fun quantizedOpeningDoesNotLoseTravelOrHoldAnOrbit() {
        val p = PinchStart()
        assertTrue(p.waiting(Vec3f(13f,0f,0f),0))
        assertFalse(p.waiting(Vec3f(13f,-12f,0f),22))
        assertEquals(Vec3f(26f,-12f,0f),p.motion)
        assertEquals("rail_x",pick("rail_z",1390f,p.motion.x,-p.motion.y))
        val blank = PinchStart()
        assertTrue(blank.waiting(Vec3f(2f,0f,0f),300))
        assertFalse(blank.waiting(Vec3f(1f,0f,0f),390))
        val fast = PinchStart()
        repeat(3) { assertTrue(fast.waiting(Vec3f(5f,0f,0f),it.toLong())) }
        assertFalse(fast.waiting(Vec3f(5f,0f,0f),3))
    }

    @Test fun noHitNeedsHandAndMotionEvidence() {
        assertEquals("rail_x",pick(null,1378f,22f,9f,CornerTrial(z=12f)))
        assertEquals("rail_z",pick(null,1070f,-22f,9f))
        assertNull(pick(null,1238f,22f,9f))
        assertNull(pick(null,1370f,0f,-20f))
        assertNull(pick(null,1370f,22f,0f))
        assertEquals("rail_x",pick(null,1370f,-22f,0f,CornerTrial(25f,12f)))
        assertEquals("rail_z",pick(null,1100f,22f,0f,CornerTrial(0f,12f)))
        assertNull(pick(null,1111f,22f,9f))
        assertNull(pick(null,Float.NaN,22f,9f))
    }

    @Test fun crossingHandsAndAmbiguousProjectionKeepTheOriginalHit() {
        assertEquals("rail_z",pick("rail_z",1390f,-22f,10f))
        assertEquals("rail_x",pick("rail_x",1040f,0f,0f))
        for (yaw in listOf(0f,45f,-90f)) {
            assertEquals("rail_x",chooseRail("rail_x",.37f,-20f,-10f,yaw,24f,CornerTrial()))
        }
        assertEquals("rail_x",chooseRail("rail_x",.37f,-20f,0f,-43f,0f,CornerTrial()))
    }

    @Test fun onlyWaitForLowHeadroomDuringSmallDeviceBoot() {
        assertTrue(waitForRoom(true, 512L shl 20,0))
        assertFalse(waitForRoom(true, 512L shl 20,12_000))
        assertFalse(waitForRoom(true, 1024L shl 20,0))
        assertFalse(waitForRoom(false, 512L shl 20,0))
        assertFalse(waitForRoom(true, 0,0))
    }

    @Test fun texturePressureReducesCurrentAndSubsequentLayersOnly() = runBlocking {
        val pool = WoodTextureBudget()
        val calls = mutableListOf<Int>()
        val memory = ResourceLoadingException.ResourceErrorCode.NO_MEMORY.value
        val size = pool.upload { sample ->
            calls += sample
            if (sample == 1) throw ResourceLoadingException(memory, "12 MiB requested, 11.2 available")
            sample
        }
        assertEquals(listOf(1,4),calls)
        assertEquals(4,size)
        assertEquals(4,pool.upload { it })
        assertEquals(1,WoodTextureBudget().upload { it })
        assertEquals(2,WoodTextureBudget(bootingSmallDevice = true).upload { it })
        assertEquals(4,WoodTextureBudget(lowMemory = true, bootingSmallDevice = true).upload { it })
        try {
            pool.upload<Unit> { throw ResourceLoadingException(ResourceLoadingException.ResourceErrorCode.TIMED_OUT.value,"other") }
            fail("Unrelated failures must propagate")
        } catch (e: ResourceLoadingException) {
            assertEquals(ResourceLoadingException.ResourceErrorCode.TIMED_OUT,e.errorCode)
        }
    }

    @Test fun sensorStartsAtZeroThenReportsRealDarkness() {
        assertNull(ambientSample(null,0f))
        val day = ambientSample(null,600f)
        assertEquals(1f, day!!, 0f)
        assertEquals(day,ambientSample(day,585f))
        assertEquals(day,ambientSample(day,Float.NaN))
        assertEquals(0f,ambientSample(day,0f)!!,0f)
    }

    @Test fun dimRoomWarmsTimberWithoutChangingTheDaytimeReference() {
        assertEquals(Vec3f(1f,1f,1f), timberExposure(1f))
        val dim = timberExposure(workshopLight(3f)!!)
        val mid = timberExposure(workshopLight(90f)!!)
        assertTrue(dim.x > dim.y && dim.y > dim.z && dim.z > .4f)
        assertTrue(mid.x > dim.x && mid.y > dim.y && mid.z > dim.z)
        assertEquals(timberExposure(0f),timberExposure(-1f))
    }

    @Test fun ambientResponseIsMonotoneBoundedAndRejectsBadSamples() {
        assertNull(workshopLight(-1f))
        assertNull(workshopLight(Float.NaN))
        assertNull(workshopLight(Float.POSITIVE_INFINITY))
        val values = (0..1500).map { workshopLight(it.toFloat())!! }
        assertTrue(values.zipWithNext().all { (x,y) -> y >= x })
        assertEquals(0f, values.first(),0f)
        assertEquals(1f, values.last(),0f)
        assertTrue(values[10] < .25f && values[250] > .68f)
    }

    @Test fun slidingAgainstStopRejectsJitterWithoutStoredOvertravel() {
        val grip = TrialDrag(PullAxis.POS_X,true)
        fun pull(metres: Float) = grip.travel(metres,0f,0f,0f,0f,.004f)
        grip.pulse(true,400)
        assertEquals(0f,pull(-.0005f),0f)
        assertEquals(0f,pull(.0005f),0f)
        assertTrue(pull(.18f) > 40f)
        assertEquals(-1f,pull(-.004f),.001f)
    }
}
