package com.bykite.mortisespace.mortisecore

import org.junit.Assert.*
import org.junit.Test
import kotlin.math.abs

class MortiseCoreV11Test {
    private val engine = ChallengeEngine
    private val mapper = SpatialDragAxisMapper
    private val dovetail = MortiseJointFactory.generate(JointType.DOVETAIL)
    private val sample = MortiseBlueprintPresets.all.first().json

    @Test fun parameterGrid() {
        var count = 0
        for (type in JointType.entries)
            for (width in listOf(20f, 36f, 60f))
                for (ratio in listOf(0.45f, 0.85f, 1.15f))
                    for (angle in listOf(8f, 20f))
                        for (gap in listOf(0f, 0.2f, 0.6f)) {
                            val params = JointParams(width, ratio, angle, gap)
                            val assembly = MortiseJointFactory.generate(type, params)
                            val label = "$type $params"
                            assertEquals(label, emptyList<Pair<String, String>>(), InterferenceEngine.findInitialOverlaps(assembly))
                            for (part in assembly.parts) {
                                val report = MeshValidator.validate(part.mesh)
                                assertTrue("$label ${part.id} $report", report.isValidClosedManifold && report.signedVolumeMm3 > 0)
                            }
                            assertEquals(label, assembly.parts.size - 1, InterferenceEngine.solveDisassembly(assembly)?.size)
                            count++
                        }
        assertEquals(378, count)
    }

    @Test fun contactFields() {
        for (type in JointType.entries) {
            val a = MortiseJointFactory.generate(type)
            var hits = 0
            for (part in a.parts) for (axis in PullAxis.entries) {
                val s = InterferenceEngine.checkAxialSweep(part, a.parts, axis)
                if (s.canPullOut) {
                    assertNull(s.contactCenterMm)
                    assertNull(s.contactNormal)
                    assertNull(s.contactExtentMm)
                    assertNull(s.contactRegionMm)
                } else {
                    hits++
                    val n = s.contactNormal!!
                    val r = s.contactRegionMm!!
                    assertEquals(1f, n.length(), 1e-5f)
                    assertTrue(n.dot(axis.toVec3f()) <= 0f)
                    assertTrue(r.center.isFinite())
                    assertEquals(r.center, s.contactCenterMm)
                    assertEquals(Vec3f(r.sizeX, r.sizeY, r.sizeZ), s.contactExtentMm)
                    assertTrue(listOf(r.sizeX, r.sizeY, r.sizeZ).all { it.isFinite() && it >= 1.5f })
                }
            }
            assertTrue(type.id, hits > 0)
        }
    }

    @Test fun slopedNormal() {
        val tail = dovetail.partById("tail_board")!!
        val hit = InterferenceEngine.checkAxialSweep(tail, dovetail.parts, PullAxis.NEG_X)
        val n = hit.contactNormal!!
        assertTrue(n.x > 0f && abs(n.y) > 0.01f)
        val shifted = tail.translated(Vec3f(-hit.freeTravelMm, 0f, 0f))
        val point = hit.contactCenterMm!!
        for (part in listOf(shifted, dovetail.partById(hit.blockedByPartId!!)!!)) {
            assertEquals(part.id, mapper.pickPartAtLocalPointMm(dovetail.copy(parts = listOf(part)), point, maxSnapDistanceMm = 0.001f))
        }
    }

    @Test fun exactBoxContact() {
        val box = Aabb3f(0f, 0f, 0f, 4f, 6f, 8f)
        val p = dovetail.parts.first().copy(colliders = listOf(ConvexPolyhedron.fromAabb(box)))
        val q = p.translated(Vec3f(7f, 2f, 0f)).copy(id = "fixed")
        val s = InterferenceEngine.checkAxialSweep(p, listOf(q), PullAxis.POS_X)
        assertEquals(3f, s.freeTravelMm, 0.00001f)
        assertEquals(Vec3f(7f, 4f, 4f), s.contactCenterMm)
        assertEquals(Vec3f(1.5f, 4f, 8f), s.contactExtentMm)
    }

    @Test fun planarViews() {
        assertEquals(PullAxis.POS_Z, mapper.projectViewDragToPullAxis(1f, 0f, 90f, 0f)?.axis)
        assertEquals(PullAxis.NEG_Z, mapper.projectViewDragToPullAxis(0f, 1f, 0f, 90f)?.axis)
        assertEquals(PullAxis.POS_X, mapper.projectViewDragToPullAxis(0f, 1f, 90f, 90f)?.axis)
    }

    @Test fun spatialViews() {
        val result = mapper.projectViewDragToPullAxis(0.5f, -0.4330127f, 30f, 30f, 0.75f)!!
        assertEquals(PullAxis.POS_Z, result.axis)
        assertEquals(1f, result.alignment, 1e-5f)
        assertEquals(1f, result.dragMagnitude, 1e-5f)
    }

    @Test fun oppositeDrags() {
        for (yaw in -180..180 step 15) {
            val a = mapper.projectViewDragToPullAxis(1f, 0.3f, yaw.toFloat(), 25f, -0.5f)!!
            val b = mapper.projectViewDragToPullAxis(-1f, -0.3f, yaw.toFloat(), 25f, 0.5f)!!
            assertEquals(a.axis.opposite(), b.axis)
        }
    }

    @Test fun dragThresholds() {
        assertNull(mapper.projectViewDragToPullAxis(0f, 0.014f, 30f, 10f))
        assertNull(mapper.projectViewDragToPullAxis(1f, 1f, 0f, 0f, minAlignment = 0.8f))
        assertNull(mapper.projectViewDragToPullAxis(Float.NaN, 1f, 0f, 0f))
    }

    @Test fun explodedPick() {
        for (part in dovetail.parts) {
            val point = part.colliders.first().aabb.center + part.explodeDirection * part.explodeDistanceMm
            assertEquals(part.id, mapper.pickPartAtLocalPointMm(dovetail, point, explodeProgress = 1f, maxSnapDistanceMm = 0f))
            assertNull(mapper.pickPartAtLocalPointMm(dovetail, point, setOf(part.id), 1f, 0f))
        }
    }

    @Test fun snapLimit() {
        val box = ConvexPolyhedron.fromAabb(Aabb3f(0f, 0f, 0f, 1f, 1f, 1f))
        val p = dovetail.parts.first().copy(colliders = listOf(box))
        val a = dovetail.copy(parts = listOf(p))
        val point = Vec3f(4f, 5f, 1f)
        assertEquals(p.id, mapper.pickPartAtLocalPointMm(a, point, maxSnapDistanceMm = 5f))
        assertNull(mapper.pickPartAtLocalPointMm(a, point, maxSnapDistanceMm = 4.99f))
    }

    private fun parse(json: String) = (MortiseBlueprintImporter.importJson(json) as BlueprintImportResult.Success).blueprint
    private fun error(json: String) = (MortiseBlueprintImporter.importJson(json) as BlueprintImportResult.Failure).code

    @Test fun roundTrip() {
        for (type in JointType.entries) {
            val a = MortiseJointFactory.generate(type, JointParams(40f, 0.8f, 15f, 0.25f))
            val imported = parse(MortiseExporter.exportBlueprintJson(a))
            assertEquals(type, imported.jointType)
            assertEquals(a.params, imported.params)
        }
    }

    @Test fun presets() {
        assertEquals(4, MortiseBlueprintPresets.all.map { parse(it.json).jointType }.distinct().size)
    }

    @Test fun malformedInputs() {
        for (bad in listOf("{", "[]", "null", "{}", "[".repeat(10000), sample + "{}", "/* */$sample",
            sample.replace("beamWidthMm", "other"), sample.replace("\"params\"", "params"))) error(bad)
        for (bad in listOf("true", "null", "\"42\"", "NaN", "Infinity", "1e999", "[]", "{}")) error(sample.replace("42.0", bad))
        assertEquals(BlueprintImportErrorCode.EMPTY_INPUT, error(" "))
        assertEquals(BlueprintImportErrorCode.PAYLOAD_TOO_LARGE, error("木".repeat(90000)))
    }

    @Test fun schemaErrors() {
        assertEquals(BlueprintImportErrorCode.UNSUPPORTED_SCHEMA, error(sample.replace("mortise.v1", "mortise.v2")))
        assertEquals(BlueprintImportErrorCode.INVALID_UNITS, error(sample.replace("\"mm\"", "\"cm\"")))
        assertEquals(BlueprintImportErrorCode.UNKNOWN_JOINT_TYPE, error(sample.replace("zongjiao_corner", "other")))
    }

    @Test fun rangeErrors() {
        for (bad in listOf(sample.replace("42.0", "61"), sample.replace("0.9", "0.4"),
            sample.replace("14.0", "25"), sample.replace("0.05", "-0.01"))) {
            assertEquals(BlueprintImportErrorCode.OUT_OF_RANGE, error(bad))
        }
        assertEquals(20f, parse(sample.replace("42.0", "19.9995")).params.beamWidthMm, 0f)
    }

    private fun dismantle(a: MortiseAssembly): ChallengeSessionState {
        var s = engine.initialState()
        repeat(a.parts.size - 1) {
            val (id, axis) = engine.nextHint(a, s)!!
            val (next, result) = engine.attemptDisassemble(a, s, id, axis)
            assertTrue(result is ChallengeActionOutcome.Extracted)
            s = next
        }
        assertEquals(ChallengePhase.DISASSEMBLY_COMPLETE, s.phase)
        assertEquals(3, s.disassemblyRating?.stars)
        return engine.startReassembly(a, s)
    }

    @Test fun fullCycles() {
        for (type in JointType.entries) {
            val a = MortiseJointFactory.generate(type)
            var s = dismantle(a)
            assertEquals(a.parts.size - 1, s.removedParts.size)
            for (step in s.disassemblyHistory.reversed()) {
                val hint = engine.nextHint(a, s)!!
                assertEquals(step.partId to step.axis.opposite(), hint)
                val (next, result) = engine.attemptReassemble(a, s, hint.first, hint.second)
                assertTrue(result is ChallengeActionOutcome.Inserted)
                s = next
            }
            assertEquals(ChallengePhase.MASTER_COMPLETE, s.phase)
            assertTrue(s.removedParts.isEmpty())
            assertEquals(3, s.masterRating?.stars)
            assertNull(engine.nextHint(a, s))
        }
    }

    @Test fun orderTrap() {
        val a = MortiseJointFactory.generate(JointType.LUBAN_LOCK_6)
        val s = dismantle(a)
        val key = s.disassemblyHistory.first()
        val (next, result) = engine.attemptReassemble(a, s, key.partId, key.axis.opposite())
        val block = result as ChallengeActionOutcome.Blocked
        assertTrue(block.isOrderTrap && block.sweep.canPullOut)
        assertEquals(s.removedParts, next.removedParts)
        assertEquals(1, next.reassemblyBlocked)
    }

    @Test fun physicalBlock() {
        val s = dismantle(dovetail)
        val step = s.disassemblyHistory.single()
        val (next, result) = engine.attemptReassemble(dovetail, s, step.partId, step.axis)
        val block = result as ChallengeActionOutcome.Blocked
        assertFalse(block.isOrderTrap)
        assertNotNull(block.sweep.contactNormal)
        val done = engine.attemptReassemble(dovetail, engine.recordHintUsed(next), step.partId, step.axis.opposite()).first
        assertEquals(2, done.masterRating?.stars)
    }

    @Test fun ratingThresholds() {
        assertEquals(3, engine.computeRating(5, 5, 0, 0).stars)
        assertEquals(2, engine.computeRating(5, 7, 2, 1).stars)
        assertEquals(1, engine.computeRating(5, 8, 3, 0).stars)
        assertEquals(1, engine.computeRating(5, 5, 0, 2).stars)
    }

    @Test fun invalidPhase() {
        val s = engine.initialState()
        val result = engine.attemptReassemble(dovetail, s, "tail_board", PullAxis.POS_X)
        assertEquals(s to ChallengeActionOutcome.NoOp, result)
        assertEquals(s, engine.startReassembly(dovetail, s))
    }

    @Test fun storeDirectDragAndContactFields() {
        val store = com.bykite.mortisespace.state.MortiseStudioStore
        store.selectJoint(JointType.ZONGJIAO_CORNER)
        store.setStageAngles(0f, 0f)
        store.setInteractionMode(com.bykite.mortisespace.state.StageInteractionMode.DIRECT_PULL)
        store.selectPart("rail_x")
        val pulledAxis = store.commitDirectDragPull(dragX = 0.08f, dragY = 0f, dragZ = 0f)
        assertEquals(PullAxis.POS_X, pulledAxis)
        val fb = store.state.value.blockedFeedback
        assertNotNull("Expected blocked feedback on locked rail_x +X", fb)
        assertNotNull("Expected exact contactCenterMm", fb!!.contactCenterMm)
        assertNotNull("Expected exact contactNormal", fb.contactNormal)
        assertNotNull("Expected exact contactExtentMm", fb.contactExtentMm)
        assertFalse(fb.isOrderTrap)
    }

    @Test fun storeDisassembleAndReverseReassembleFlow() {
        val store = com.bykite.mortisespace.state.MortiseStudioStore
        // 1) Guided auto-step demonstration must NOT grant autonomous 3-star mastery (B5 fix)
        store.selectJoint(JointType.WEDGED_SCARF)
        store.executeNextSolverStep()
        store.executeNextSolverStep()
        assertEquals(ChallengePhase.DISASSEMBLY_COMPLETE, store.state.value.challengeSession.phase)
        assertEquals(0, store.state.value.challengeSession.disassemblyRating?.stars)
        assertEquals(true, store.state.value.challengeSession.disassemblyRating?.guidedDemoUsed)

        store.startReassemblyChallenge()
        assertEquals(ChallengePhase.REASSEMBLY, store.state.value.challengeSession.phase)
        assertEquals(2, store.state.value.removedParts.size)

        store.executeNextSolverStep()
        store.executeNextSolverStep()
        assertEquals(ChallengePhase.MASTER_COMPLETE, store.state.value.challengeSession.phase)
        assertTrue(store.state.value.removedParts.isEmpty())
        assertEquals(0, store.state.value.challengeSession.masterRating?.stars)
        assertEquals(true, store.state.value.challengeSession.masterRating?.guidedDemoUsed)

        // 2) Autonomous zero-mistake manual disassembly + reverse reassembly earns full 3-star mastery
        store.selectJoint(JointType.WEDGED_SCARF)
        val plan = store.state.value.solvePlan
        for (step in plan) {
            store.attemptPull(step.partId, step.axis)
        }
        assertEquals(ChallengePhase.DISASSEMBLY_COMPLETE, store.state.value.challengeSession.phase)
        assertEquals(3, store.state.value.challengeSession.disassemblyRating?.stars)
        assertEquals(false, store.state.value.challengeSession.disassemblyRating?.guidedDemoUsed)

        store.startReassemblyChallenge()
        for (step in plan.reversed()) {
            store.attemptReassemble(step.partId, step.axis.opposite())
        }
        assertEquals(ChallengePhase.MASTER_COMPLETE, store.state.value.challengeSession.phase)
        assertTrue(store.state.value.removedParts.isEmpty())
        assertEquals(3, store.state.value.challengeSession.masterRating?.stars)
        assertEquals(false, store.state.value.challengeSession.masterRating?.guidedDemoUsed)
    }

    @Test fun storeBlueprintImportAndInvalidRejection() {
        val store = com.bykite.mortisespace.state.MortiseStudioStore
        val ok = store.importBlueprintPreset("dovetail")
        assertTrue(ok is BlueprintImportResult.Success)
        assertEquals(JointType.DOVETAIL, store.state.value.jointType)
        assertTrue(store.state.value.lastImportSuccess)

        val bad = store.importBlueprintJson("{not valid json}", "测试")
        assertTrue(bad is BlueprintImportResult.Failure)
        assertFalse(store.state.value.lastImportSuccess)
        assertEquals(JointType.DOVETAIL, store.state.value.jointType)
    }

    @Test fun storeTourStepsAndRulerToggle() {
        val store = com.bykite.mortisespace.state.MortiseStudioStore
        store.toggleRuler(false)
        assertFalse(store.state.value.showRuler)
        store.applyTourStep(1)
        assertTrue(store.state.value.showRuler)
        assertNotNull(store.state.value.blockedFeedback?.contactCenterMm)
        store.applyTourStep(2)
        assertNotNull(store.state.value.activeHint)
        store.applyTourStep(5)
        assertEquals(JointType.LUBAN_LOCK_6, store.state.value.jointType)
        assertTrue(store.state.value.xrayMode)
        store.stopQuickTour()
        assertFalse(store.state.value.tourActive)
    }
}
