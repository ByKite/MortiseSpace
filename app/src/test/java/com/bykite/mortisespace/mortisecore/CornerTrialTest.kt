package com.bykite.mortisespace.mortisecore

import org.junit.Assert.*
import org.junit.Test
import kotlin.random.Random

class CornerTrialTest {
    private fun corner(params: JointParams = JointParams()) =
        MortiseJointFactory.generate(JointType.ZONGJIAO_CORNER, params)

    @Test fun contactTracksBothRailsAndClearsAtUnlock() {
        val a = corner()
        val half = CornerTrial().move(a, "rail_z", 6f)
        val hit = half.obstruction(a)
        assertEquals("rail_x", hit.partId)
        assertEquals(PullAxis.POS_X, hit.axis)
        assertEquals("rail_z", hit.blockedByPartId)
        assertEquals(0.2f, hit.freeTravelMm, 0.001f)
        val patch = checkNotNull(hit.contactPatch)
        assertEquals(ContactKind.FACE, patch.kind)
        assertEquals(4, patch.verticesMm.size)
        assertEquals(68.44f, patch.areaMm2, 0.01f)

        val stopped = half.move(a, "rail_x", 45f)
        assertEquals(0.2f, stopped.x, 0.001f)
        assertEquals(0f, stopped.obstruction(a).freeTravelMm, 0.001f)
        val open = stopped.move(a, "rail_z", 11.8f)
        assertEquals(11.8f, open.z, 0f)
        val clear = open.obstruction(a)
        assertTrue(clear.canPullOut)
        assertEquals(500f, clear.freeTravelMm, 0f)
        assertNull(clear.contactPatch)
        assertEquals(45f, open.move(a, "rail_x", 100f).x, 0f)
    }

    @Test fun twelveMillimetresCannotUnlockWideCorner() {
        val a = corner(JointParams(beamWidthMm = 48f))
        val trial = CornerTrial().move(a, "rail_z", 20f)
        assertEquals(12f, trial.z, 0f)
        assertFalse(trial.obstruction(a).canPullOut)
        assertEquals(0.2f, trial.move(a, "rail_x", 45f).x, 0.001f)
    }

    @Test fun eitherRailCanBlockReinsertion() {
        val a = corner()
        val open = CornerTrial(limit = 18f).move(a, "rail_z", 14f)
        val held = open.move(a, "rail_x", 5f).move(a, "rail_z", 0f)
        assertEquals(11.8f, held.z, 0.001f)
        assertEquals(held, held.move(a, "rail_z", -1f))
        assertEquals(held, held.move(a, "rail_x", 5f))
        assertEquals(CornerTrial(limit = 18f), held.move(a, "rail_x", -1f).move(a, "rail_z", 0f))

        val closed = open.move(a, "rail_x", 45f).move(a, "rail_z", 0f)
        assertEquals(0f, closed.z, 0f)
        assertTrue(closed.move(a, "rail_x", 0f).x in 35f..36f)
    }

    @Test fun unlockThresholdAcross54Geometries() {
        for (width in listOf(20f, 36f, 60f))
            for (ratio in listOf(0.45f, 0.85f, 1.15f))
                for (angle in listOf(8f, 20f))
                    for (gap in listOf(0f, 0.2f, 0.6f)) {
                        val params = JointParams(width, ratio, angle, gap)
                        val a = corner(params)
                        val depth = width * (1f / 3f - (angle - 14f) * 0.006f) - gap
                        val before = CornerTrial(limit = 30f).move(a, "rail_z", depth - 0.01f)
                        val after = before.move(a, "rail_z", depth + 0.01f)
                        assertFalse("$params", before.obstruction(a).canPullOut)
                        assertEquals("$params", gap, before.move(a, "rail_x", 45f).x, 0.001f)
                        assertTrue("$params", after.obstruction(a).canPullOut)
                        assertEquals("$params", 45f, after.move(a, "rail_x", 45f).x, 0f)
                    }
    }

    @Test fun randomReversalsNeverInterpenetrate() {
        val a = corner()
        val random = Random(202612)
        var trial = CornerTrial(limit = 18f)
        repeat(1000) {
            val alongX = random.nextBoolean()
            val target = random.nextFloat() * (if (alongX) 55f else 28f) - 5f
            trial = trial.move(a, if (alongX) "rail_x" else "rail_z", target)
            assertTrue(trial.x in 0f..45f && trial.z in 0f..18f)
            val parts = listOf(
                a.partById("leg_y")!!,
                a.partById("rail_x")!!.translated(Vec3f(trial.x, 0f, 0f)),
                a.partById("rail_z")!!.translated(Vec3f(0f, 0f, trial.z)),
            )
            assertTrue("frame $it: $trial", InterferenceEngine.findInitialOverlaps(a.copy(parts = parts)).isEmpty())
        }
    }

    @Test fun invalidInputCannotDisplaceRails() {
        val a = corner()
        val trial = CornerTrial(z = 6f)
        assertEquals(trial, trial.move(a, "leg_y", 10f))
        assertEquals(trial, trial.move(a, "unknown", 10f))
        for (bad in listOf(Float.NaN, Float.NEGATIVE_INFINITY, Float.POSITIVE_INFINITY)) {
            assertEquals(trial, trial.move(a, "rail_z", bad))
            assertThrows(IllegalArgumentException::class.java) { trial.copy(x = bad) }
            assertThrows(IllegalArgumentException::class.java) { trial.copy(z = bad) }
            assertThrows(IllegalArgumentException::class.java) { trial.copy(limit = bad) }
        }
        val other = MortiseJointFactory.generate(JointType.DOVETAIL)
        assertThrows(IllegalArgumentException::class.java) { trial.move(other, "rail_x", 1f) }
        assertThrows(IllegalArgumentException::class.java) { trial.obstruction(other) }
    }
}
