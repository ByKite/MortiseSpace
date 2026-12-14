package com.bykite.mortisespace.mortisecore

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.util.zip.ZipInputStream
import kotlin.math.abs

class MortiseCoreV20Test {

    // 1. Song Dougong upright sandou_l / sandou_r (+Y U-mouth) + watertight manifold + Test 28 lock chain
    @Test
    fun songDougongSandouUprightMouthAndLockChain() {
        val dougong = MortiseJointFactory.generate(JointType.SONG_DOUGONG)
        assertEquals(5, dougong.parts.size)
        assertEquals(emptyList<Pair<String, String>>(), InterferenceEngine.findInitialOverlaps(dougong))

        for (part in dougong.parts) {
            val report = MeshValidator.validate(part.mesh)
            assertTrue("Part ${part.id} must be closed 2-manifold: $report", report.isValidClosedManifold)
            assertTrue("Part ${part.id} must have positive volume", report.signedVolumeMm3 > 0.0)
        }

        for (sandouId in listOf("sandou_l", "sandou_r")) {
            val sandou = dougong.partById(sandouId)!!
            val single = dougong.copy(parts = listOf(sandou))
            val b = sandou.mesh.boundsMm
            val topY = b.minY + b.sizeY * 0.84f
            val midY = b.minY + b.sizeY * 0.50f
            val botY = b.minY + b.sizeY * 0.16f
            val backZ = b.minZ + b.sizeZ * 0.16f
            val frontZ = b.maxZ - b.sizeZ * 0.16f

            // Top tier (+Y mouth): center slot open upward, both ears solid
            assertNull(
                "$sandouId top U-mouth center must be open toward +Y",
                SpatialDragAxisMapper.pickPartAtLocalPointMm(
                    single,
                    Vec3f(b.center.x, topY, b.center.z),
                    maxSnapDistanceMm = 0f,
                ),
            )
            assertEquals(
                sandouId,
                SpatialDragAxisMapper.pickPartAtLocalPointMm(
                    single,
                    Vec3f(b.center.x, topY, backZ),
                    maxSnapDistanceMm = 0f,
                ),
            )
            assertEquals(
                sandouId,
                SpatialDragAxisMapper.pickPartAtLocalPointMm(
                    single,
                    Vec3f(b.center.x, topY, frontZ),
                    maxSnapDistanceMm = 0f,
                ),
            )

            // Middle floor solid across center
            assertEquals(
                sandouId,
                SpatialDragAxisMapper.pickPartAtLocalPointMm(
                    single,
                    Vec3f(b.center.x, midY, b.center.z),
                    maxSnapDistanceMm = 0f,
                ),
            )

            // Lower cheeks straddle nidaogong wing peg
            assertNull(
                SpatialDragAxisMapper.pickPartAtLocalPointMm(
                    single,
                    Vec3f(b.center.x, botY, b.center.z),
                    maxSnapDistanceMm = 0f,
                ),
            )
            assertEquals(
                sandouId,
                SpatialDragAxisMapper.pickPartAtLocalPointMm(
                    single,
                    Vec3f(b.center.x, botY, backZ),
                    maxSnapDistanceMm = 0f,
                ),
            )
            assertEquals(
                sandouId,
                SpatialDragAxisMapper.pickPartAtLocalPointMm(
                    single,
                    Vec3f(b.center.x, botY, frontZ),
                    maxSnapDistanceMm = 0f,
                ),
            )
        }

        // Preserve Test 28 vertical lock chain (sandou_l/r sit on wing tips so each lifts +Y or slides outward off tip)
        assertTrue(InterferenceEngine.legalPullAxes(dougong, "nidaogong").isEmpty())
        assertEquals(listOf(PullAxis.POS_Y), InterferenceEngine.legalPullAxes(dougong, "huagong"))
        assertEquals(setOf(PullAxis.POS_Y, PullAxis.NEG_X), InterferenceEngine.legalPullAxes(dougong, "sandou_l").toSet())
        assertEquals(setOf(PullAxis.POS_Y, PullAxis.POS_X), InterferenceEngine.legalPullAxes(dougong, "sandou_r").toSet())
        assertEquals(
            listOf(PullAxis.POS_Y),
            InterferenceEngine.legalPullAxes(dougong, "nidaogong", setOf("huagong", "sandou_l", "sandou_r")),
        )
    }

    // 2. Half-Blind Dovetail strictly parallel sloped cheeks, exact perpendicular clearance, safe min wall
    @Test
    fun dovetailParallelSlopedCheeksExactClearanceAndMinWall() {
        val cases = listOf(
            JointParams(),
            JointParams(36f, 1.15f, 24f, 0.20f),
            JointParams(44f, 1.00f, 22f, 0.25f),
        )

        for (params in cases) {
            val assembly = MortiseJointFactory.generate(JointType.DOVETAIL, params)
            val label = "dovetail $params"
            assertTrue("$label zero initial overlaps", InterferenceEngine.findInitialOverlaps(assembly).isEmpty())
            assertTrue(
                "$label effective angle <= requested",
                assembly.effectiveDovetailAngleDeg <= assembly.params.dovetailAngleDeg + 1e-4f,
            )
            assertTrue(
                "$label minWallThicknessMm (${assembly.minWallThicknessMm}) >= w*0.16 - 0.05",
                assembly.minWallThicknessMm >= assembly.params.beamWidthMm * 0.16f - 0.05f,
            )

            val tail = assembly.partById("tail_board")!!
            val socket = assembly.partById("socket_board")!!
            val isSloped = { n: Vec3f -> abs(n.x) > 0.05f && abs(n.y) > 0.05f && abs(n.z) < 1e-4f }

            val tailCheek = tail.colliders.first { c -> c.faceNormals.any(isSloped) }
            val tailSlopedNormals = tailCheek.faceNormals.filter(isSloped)
            assertEquals("$label tail must have 2 sloped cheeks", 2, tailSlopedNormals.size)

            val sockSlopedColliders = socket.colliders.filter { c -> c.faceNormals.any(isSloped) }
            assertTrue("$label socket must have >= 2 sloped wall colliders", sockSlopedColliders.size >= 2)

            // Orient each tail cheek normal outward from the tail (+Y cheek has n.y > 0 & n.x < 0; -Y cheek has n.y < 0 & n.x < 0)
            for (signY in listOf(1f, -1f)) {
                val rawTailN = tailSlopedNormals.first { n ->
                    val oriented = if (n.x > 0f) -n else n
                    oriented.y * signY > 0f
                }
                val nOut = (if (rawTailN.x > 0f) -rawTailN else rawTailN).normalized()

                val matchingSock = sockSlopedColliders.first { c ->
                    (c.aabb.center.y - assembly.boundsMm.center.y) * signY > 5f
                }
                val sockNormal = matchingSock.faceNormals
                    .filter(isSloped)
                    .maxBy { n -> abs(nOut.dot(n.normalized())) }
                    .normalized()
                assertTrue(
                    "$label sloped cheeks must be strictly parallel (dot=${abs(nOut.dot(sockNormal))})",
                    abs(nOut.dot(sockNormal)) > 0.9995f,
                )

                val maxTail = tailCheek.vertices.maxOf { it.dot(nOut) }
                val minSock = matchingSock.vertices.minOf { it.dot(nOut) }
                val perpClearance = minSock - maxTail
                assertEquals(
                    "$label perpendicular clearance along cheek (signY=$signY) must equal toleranceMm",
                    assembly.params.toleranceMm,
                    perpClearance,
                    0.02f,
                )
            }
        }

        // Verify extreme clamped case matches expected clamp window & mechanics advisory
        val extreme = MortiseJointFactory.generate(JointType.DOVETAIL, JointParams(36f, 1.15f, 24f, 0.20f))
        assertTrue(
            "Extreme angle clamp expected in 18..22 deg, got ${extreme.effectiveDovetailAngleDeg}",
            extreme.effectiveDovetailAngleDeg in 18.0f..22.0f,
        )
        assertTrue(MechanicsEvaluator.evaluate(extreme).craftAdvisoryZh.contains("实成斜面限幅"))
    }

    // 3. JointSpecs.specFor enables supportsDovetailAngle ONLY for DOVETAIL
    @Test
    fun jointSpecsOnlyDovetailSupportsAngle() {
        var enabledCount = 0
        for (type in JointType.entries) {
            val spec = JointSpecs.specFor(type)
            assertEquals(type, spec.jointType)
            assertEquals(type == JointType.DOVETAIL, spec.supportsDovetailAngle)
            if (spec.supportsDovetailAngle) enabledCount++
            assertTrue(spec.beamWidthLabelZh.isNotBlank())
            assertTrue(spec.tenonRatioLabelZh.isNotBlank())
            assertTrue(spec.culturalSourceZh.isNotBlank())
            assertTrue(spec.structureRuleZh.isNotBlank())
        }
        assertEquals(1, enabledCount)
    }

    // 4. ContactPatch across all 7 joints + exact box & sloped patches + detach distance + smooth C1 recoil
    @Test
    fun contactPatchAcrossAllSevenJointsDetachDistanceAndSmoothRecoil() {
        for (type in JointType.entries) {
            val assembly = MortiseJointFactory.generate(type)
            var facePatches = 0
            for (part in assembly.parts) {
                for (axis in PullAxis.entries) {
                    val sweep = InterferenceEngine.checkAxialSweep(part, assembly.parts, axis)
                    if (sweep.canPullOut) {
                        assertNull("${type.id}/${part.id}/$axis clear sweep has null contactPatch", sweep.contactPatch)
                    } else {
                        val patch = sweep.contactPatch
                        assertNotNull("${type.id}/${part.id}/$axis blocked sweep must have contactPatch", patch)
                        patch!!
                        assertEquals(part.id, patch.movingPartId)
                        assertEquals(sweep.blockedByPartId, patch.fixedPartId)
                        assertTrue(patch.areaMm2.isFinite() && patch.areaMm2 >= 0f)
                        assertTrue(patch.verticesMm.isNotEmpty() && patch.verticesMm.all { it.isFinite() })
                        assertEquals(1f, patch.normal.length(), 1e-4f)
                        assertTrue(patch.normal.dot(axis.toVec3f()) <= 1e-4f)
                        assertTrue(patch.centroidMm.isFinite())
                        assertEquals(sweep.freeTravelMm, patch.travelMm, 1e-4f)
                        if (patch.kind == ContactKind.FACE && patch.areaMm2 > 1f) {
                            facePatches++
                        }
                    }
                }
            }
            assertTrue("${type.id} should have face contact patches", facePatches > 0)

            // Verify computeDetachDistanceMm on first legal solve step
            val firstStep = InterferenceEngine.solveDisassembly(assembly)!!.first()
            val moving = assembly.partById(firstStep.partId)!!
            val statics = assembly.parts.filter { it.id != moving.id }
            val detachDist = InterferenceEngine.computeDetachDistanceMm(moving, statics, firstStep.axis)
            assertTrue(detachDist.isFinite() && detachDist >= moving.explodeDistanceMm * 0.90f - 1e-3f)
            val detached = moving.translated(firstStep.axis.toVec3f() * detachDist)
            for (other in statics) {
                assertFalse(
                    "${type.id} detached part must not overlap ${other.id}",
                    InterferenceEngine.partsOverlap(detached, other),
                )
            }
        }

        // Exact box-box ContactPatch: 4x8 rectangle = 32 mm^2 on x = 7
        val basePart = MortiseJointFactory.generate(JointType.STRAIGHT_TENON).parts.first()
        val p = basePart.copy(id = "moving", colliders = listOf(ConvexPolyhedron.fromAabb(Aabb3f(0f, 0f, 0f, 4f, 6f, 8f))))
        val q = p.translated(Vec3f(7f, 2f, 0f)).copy(id = "fixed")
        val boxSweep = InterferenceEngine.checkAxialSweep(p, listOf(q), PullAxis.POS_X)
        val boxPatch = boxSweep.contactPatch!!
        assertEquals(ContactKind.FACE, boxPatch.kind)
        assertEquals(4, boxPatch.verticesMm.size)
        assertEquals(32f, boxPatch.areaMm2, 1e-2f)
        assertEquals(3f, boxPatch.travelMm, 1e-4f)
        assertEquals(-1f, boxPatch.normal.x, 1e-4f)
        assertEquals(0f, boxPatch.normal.y, 1e-4f)
        assertEquals(0f, boxPatch.normal.z, 1e-4f)
        assertEquals(7f, boxPatch.centroidMm.x, 1e-3f)
        assertEquals(4f, boxPatch.centroidMm.y, 1e-3f)
        assertEquals(4f, boxPatch.centroidMm.z, 1e-3f)

        // Dovetail sloped cheek ContactPatch
        val dovetail = MortiseJointFactory.generate(JointType.DOVETAIL)
        val tail = dovetail.partById("tail_board")!!
        val slopedSweep = InterferenceEngine.checkAxialSweep(tail, dovetail.parts, PullAxis.NEG_X)
        val slopedPatch = slopedSweep.contactPatch!!
        assertEquals(ContactKind.FACE, slopedPatch.kind)
        assertTrue("Sloped cheek area should be > 10mm^2, got ${slopedPatch.areaMm2}", slopedPatch.areaMm2 > 10f)
        assertTrue(slopedPatch.verticesMm.size >= 4)
        assertTrue(slopedPatch.normal.x > 0f && abs(slopedPatch.normal.y) > 0.05f)

        // Smooth C1 recoil strictly bounded in [-back, +fwd] and continuous around 75ms
        val recoilCases = listOf(3.0f to 2.4f, 0.15f to 10.0f, 10.0f to 0.15f, 0f to 0f, 1.2f to 1.8f)
        for ((fwd, back) in recoilCases) {
            assertEquals(0f, InterferenceEngine.computeBlockedRecoilOffsetMm(0L, fwd, back), 1e-6f)
            assertEquals(0f, InterferenceEngine.computeBlockedRecoilOffsetMm(-10L, fwd, back), 1e-6f)
            assertEquals(0f, InterferenceEngine.computeBlockedRecoilOffsetMm(420L, fwd, back), 1e-6f)
            assertEquals(0f, InterferenceEngine.computeBlockedRecoilOffsetMm(600L, fwd, back), 1e-6f)
            for (t in 0L..420L) {
                val off = InterferenceEngine.computeBlockedRecoilOffsetMm(t, fwd, back)
                assertTrue("t=$t off=$off must be finite", off.isFinite())
                assertTrue("t=$t off=$off must be <= fwd=$fwd", off <= fwd + 1e-5f)
                assertTrue("t=$t off=$off must be >= -back=-$back", off >= -back - 1e-5f)
            }
        }
        var maxStepAround75 = 0f
        for (t in 65L..85L) {
            val a = InterferenceEngine.computeBlockedRecoilOffsetMm(t, 3.0f, 2.4f)
            val b = InterferenceEngine.computeBlockedRecoilOffsetMm(t + 1L, 3.0f, 2.4f)
            maxStepAround75 = maxOf(maxStepAround75, abs(b - a))
        }
        assertTrue("No piecewise jump around 75ms (max 1ms delta=$maxStepAround75)", maxStepAround75 < 0.12f)
    }

    // 5. AssemblyConstraintGraph equivalence, shortest unlock chain, and future-deadlock detection
    @Test
    fun constraintGraphMatchesLegalAxesExplainsLocksAndDetectsFutureDeadlocks() {
        for (type in JointType.entries) {
            val assembly = MortiseJointFactory.generate(type)
            val graph = AssemblyConstraintGraph.build(assembly)
            val steps = InterferenceEngine.solveDisassembly(assembly)!!
            val removed = linkedSetOf<String>()

            // Check initial state + every intermediate disassembly subset
            for (stepIdx in 0..steps.size) {
                for (part in assembly.parts) {
                    val expected = InterferenceEngine.legalPullAxes(assembly, part.id, removed)
                    val actual = graph.legalAxes(part.id, removed)
                    assertEquals("${type.id} step=$stepIdx part=${part.id} legalAxes", expected, actual)
                    if (part.id !in removed) {
                        for (axis in PullAxis.entries) {
                            val blockers = graph.blockersFor(part.id, axis, removed)
                            assertEquals(
                                "${type.id} step=$stepIdx part=${part.id} axis=$axis blockers/legal consistency",
                                axis in expected,
                                blockers.isEmpty(),
                            )
                        }
                    }
                }
                if (stepIdx < steps.size) {
                    removed.add(steps[stepIdx].partId)
                }
            }
        }

        // explainLock unlockChain actually unlocks locked targets across multi-step assemblies
        val lockTargets = listOf(
            JointType.ZONGJIAO_CORNER to "leg_y",
            JointType.LUBAN_LOCK_6 to "pillar_x1",
            JointType.LUBAN_LOCK_6 to "pillar_y1",
            JointType.SONG_DOUGONG to "nidaogong",
            JointType.WEDGED_SCARF to "left_beam",
        )
        for ((type, targetId) in lockTargets) {
            val assembly = MortiseJointFactory.generate(type)
            val graph = AssemblyConstraintGraph.build(assembly)
            val diag = graph.explainLock(targetId)
            assertFalse("${type.id}/$targetId must start locked", diag.isUnlocked)
            assertTrue(diag.freeAxes.isEmpty())
            assertTrue(diag.directBlockerIds.isNotEmpty())
            assertNotNull(diag.primaryBlockerId)
            assertTrue("${type.id}/$targetId unlockChain must be non-empty", diag.unlockChain.isNotEmpty())
            assertTrue(diag.summaryZh.isNotBlank())

            val replayed = linkedSetOf<String>()
            for (step in diag.unlockChain) {
                assertTrue(
                    "Unlock step ${step.partId}/${step.axis} must be legal at that point",
                    step.axis in graph.legalAxes(step.partId, replayed),
                )
                replayed.add(step.partId)
            }
            assertTrue(
                "${type.id}/$targetId must be unlocked after replaying unlockChain",
                graph.legalAxes(targetId, replayed).isNotEmpty(),
            )
        }

        // Luban Lock 6 reverse-reassembly order trap: inserting key_x0 first deadlocks all 4 wooden pillars
        val luban = MortiseJointFactory.generate(JointType.LUBAN_LOCK_6)
        val lubanGraph = AssemblyConstraintGraph.build(luban)
        val lubanOutside = setOf("key_x0", "pillar_y0", "pillar_x1", "pillar_z0", "pillar_z1")
        assertTrue(lubanGraph.canFinishReassembly(lubanOutside))
        assertFalse(lubanGraph.canFinishReassembly(lubanOutside - "key_x0"))
        val lubanDeadlocked = lubanGraph.findFutureDeadlockedParts("key_x0", lubanOutside)
        assertEquals(
            setOf("pillar_y0", "pillar_x1", "pillar_z0", "pillar_z1"),
            lubanDeadlocked.toSet(),
        )

        // Zongjiao Corner: inserting rail_z before rail_x deadlocks rail_x
        val zongjiao = MortiseJointFactory.generate(JointType.ZONGJIAO_CORNER)
        val zongjiaoGraph = AssemblyConstraintGraph.build(zongjiao)
        val zongjiaoOutside = setOf("rail_z", "rail_x")
        assertEquals(listOf("rail_x"), zongjiaoGraph.findFutureDeadlockedParts("rail_z", zongjiaoOutside))
        assertTrue(zongjiaoGraph.findFutureDeadlockedParts("rail_x", zongjiaoOutside).isEmpty())
    }

    // 6. ChallengeEngine anti-cheat (autoSteps > 0 forbids 3 stars) + lock & order-trap diagnosis
    @Test
    fun challengeAntiCheatBlocksThreeStarsAndPopulatesLockAndOrderTrapDiagnosis() {
        val cleanRating = ChallengeEngine.computeRating(optimalSteps = 2, attempts = 2, blockedCount = 0, hintCount = 0, autoSteps = 0)
        assertEquals(3, cleanRating.stars)
        assertEquals("匠师", cleanRating.gradeZh)
        assertFalse(cleanRating.guidedDemoUsed)

        val demoRating = ChallengeEngine.computeRating(optimalSteps = 2, attempts = 2, blockedCount = 0, hintCount = 0, autoSteps = 1)
        assertEquals(0, demoRating.stars)
        assertEquals("示范演练", demoRating.gradeZh)
        assertTrue(demoRating.guidedDemoUsed)

        // Autonomous zero-mistake run still achieves 3 stars on both phases
        val zongjiao = MortiseJointFactory.generate(JointType.ZONGJIAO_CORNER)
        var autoFree = ChallengeEngine.initialState()
        val (d1, o1) = ChallengeEngine.attemptDisassemble(zongjiao, autoFree, "rail_z", PullAxis.POS_Z)
        assertTrue(o1 is ChallengeActionOutcome.Extracted)
        val (d2, o2) = ChallengeEngine.attemptDisassemble(zongjiao, d1, "rail_x", PullAxis.POS_X)
        assertTrue(o2 is ChallengeActionOutcome.Extracted)
        assertEquals(ChallengePhase.DISASSEMBLY_COMPLETE, d2.phase)
        assertEquals(3, d2.disassemblyRating!!.stars)
        assertFalse(d2.disassemblyRating!!.guidedDemoUsed)

        autoFree = ChallengeEngine.startReassembly(zongjiao, d2)
        val (r1, ro1) = ChallengeEngine.attemptReassemble(zongjiao, autoFree, "rail_x", PullAxis.NEG_X)
        assertTrue(ro1 is ChallengeActionOutcome.Inserted)
        val (r2, ro2) = ChallengeEngine.attemptReassemble(zongjiao, r1, "rail_z", PullAxis.NEG_Z)
        assertTrue(ro2 is ChallengeActionOutcome.Inserted)
        assertEquals(ChallengePhase.MASTER_COMPLETE, r2.phase)
        assertEquals(3, r2.masterRating!!.stars)
        assertFalse(r2.masterRating!!.guidedDemoUsed)

        // Using recordAutoStepUsed during disassembly forces 0 stars & guidedDemoUsed == true
        var guided = ChallengeEngine.recordAutoStepUsed(ChallengeEngine.initialState())
        assertEquals(1, guided.disassemblyAutoSteps)
        val (gd1, _) = ChallengeEngine.attemptDisassemble(zongjiao, guided, "rail_z", PullAxis.POS_Z)
        val (gd2, _) = ChallengeEngine.attemptDisassemble(zongjiao, gd1, "rail_x", PullAxis.POS_X)
        assertEquals(0, gd2.disassemblyRating!!.stars)
        assertEquals("示范演练", gd2.disassemblyRating!!.gradeZh)
        assertTrue(gd2.disassemblyRating!!.guidedDemoUsed)
        val grStart = ChallengeEngine.startReassembly(zongjiao, gd2)
        val (gr1, _) = ChallengeEngine.attemptReassemble(zongjiao, grStart, "rail_x", PullAxis.NEG_X)
        val (gr2, _) = ChallengeEngine.attemptReassemble(zongjiao, gr1, "rail_z", PullAxis.NEG_Z)
        assertEquals(0, gr2.masterRating!!.stars)
        assertTrue(gr2.masterRating!!.guidedDemoUsed)

        // Using recordAutoStepUsed only during reassembly keeps disassembly 3★ but caps master rating to 0★
        var reassemblyGuided = ChallengeEngine.startReassembly(zongjiao, d2)
        reassemblyGuided = ChallengeEngine.recordAutoStepUsed(reassemblyGuided)
        assertEquals(1, reassemblyGuided.reassemblyAutoSteps)
        val (rg1, _) = ChallengeEngine.attemptReassemble(zongjiao, reassemblyGuided, "rail_x", PullAxis.NEG_X)
        val (rg2, _) = ChallengeEngine.attemptReassemble(zongjiao, rg1, "rail_z", PullAxis.NEG_Z)
        assertEquals(3, rg2.disassemblyRating!!.stars)
        assertEquals(0, rg2.masterRating!!.stars)
        assertTrue(rg2.masterRating!!.guidedDemoUsed)

        // Blocked disassembly populates lockDiagnosis
        val (_, blockedDis) = ChallengeEngine.attemptDisassemble(zongjiao, ChallengeEngine.initialState(), "rail_x", PullAxis.POS_X)
        assertTrue(blockedDis is ChallengeActionOutcome.Blocked)
        val bDis = blockedDis as ChallengeActionOutcome.Blocked
        assertFalse(bDis.isOrderTrap)
        assertNotNull(bDis.lockDiagnosis)
        assertFalse(bDis.lockDiagnosis!!.isUnlocked)
        assertTrue(bDis.lockDiagnosis!!.unlockChain.isNotEmpty())

        // Reassembly order trap on Luban Lock 6 populates futureBlockedPartIds & futureBlockedSummaryZh
        val luban = MortiseJointFactory.generate(JointType.LUBAN_LOCK_6)
        var lubanState = ChallengeEngine.initialState()
        for (step in InterferenceEngine.solveDisassembly(luban)!!) {
            val (next, out) = ChallengeEngine.attemptDisassemble(luban, lubanState, step.partId, step.axis)
            assertTrue(out is ChallengeActionOutcome.Extracted)
            lubanState = next
        }
        lubanState = ChallengeEngine.startReassembly(luban, lubanState)
        val (_, trapOut) = ChallengeEngine.attemptReassemble(luban, lubanState, "key_x0", PullAxis.NEG_X)
        assertTrue(trapOut is ChallengeActionOutcome.Blocked)
        val trap = trapOut as ChallengeActionOutcome.Blocked
        assertTrue(trap.isOrderTrap)
        assertEquals(
            setOf("pillar_y0", "pillar_x1", "pillar_z0", "pillar_z1"),
            trap.futureBlockedPartIds.toSet(),
        )
        assertTrue(trap.futureBlockedSummaryZh.isNotBlank())
    }

    // 7. Continuous rail drag rejects diagonals, preserves lock hysteresis, converts mm; pickPart supports offsets
    @Test
    fun continuousRailDragRejectsDiagonalsPreservesLockAndPickSupportsOffsets() {
        val mapper = SpatialDragAxisMapper
        val scale = 0.002f // 1 mm = 0.002 m

        // Reject 45-degree diagonal, near-diagonal (margin < 0.14), sub-threshold, and non-finite inputs
        assertNull(mapper.projectContinuousRailDrag(0.05f, 0.05f, 0f, 0f, 0f, scale))
        assertNull(mapper.projectContinuousRailDrag(0.05f, 0.042f, 0f, 0f, 0f, scale))
        assertNull(mapper.projectContinuousRailDrag(0.005f, 0f, 0f, 0f, 0f, scale))
        assertNull(mapper.projectContinuousRailDrag(Float.NaN, 0.02f, 0f, 0f, 0f, scale))
        assertNull(mapper.projectContinuousRailDrag(0.02f, 0f, 0f, 0f, 0f, 0f))

        // Lock dominant axis and restore exact millimeter travel
        val acquired = mapper.projectContinuousRailDrag(0.040f, 0.004f, 0f, 0f, 0f, scale)!!
        assertEquals(PullAxis.POS_X, acquired.axis)
        assertEquals(20f, acquired.axialDisplacementMm, 1e-3f)
        assertTrue(acquired.alignment > 0.99f)
        assertTrue(acquired.secondBestAlignment < 0.11f)

        // Axis-lock hysteresis keeps tracking lockedAxis even through angled or reverse drags
        val angledLocked = mapper.projectContinuousRailDrag(
            dragXMeters = 0.020f,
            dragYMeters = 0.020f,
            dragZMeters = 0f,
            stageYawDeg = 0f,
            stagePitchDeg = 0f,
            displayScaleMetersPerMm = scale,
            lockedAxis = PullAxis.POS_X,
        )!!
        assertEquals(PullAxis.POS_X, angledLocked.axis)
        assertEquals(10f, angledLocked.axialDisplacementMm, 1e-3f)

        val reversedLocked = mapper.projectContinuousRailDrag(
            dragXMeters = -0.010f,
            dragYMeters = 0f,
            dragZMeters = 0f,
            stageYawDeg = 0f,
            stagePitchDeg = 0f,
            displayScaleMetersPerMm = scale,
            lockedAxis = PullAxis.POS_X,
        )!!
        assertEquals(PullAxis.POS_X, reversedLocked.axis)
        assertEquals(-5f, reversedLocked.axialDisplacementMm, 1e-3f)

        // Stage yaw rotation (90 deg): view +X maps to local +Z
        val rotated = mapper.projectContinuousRailDrag(0.030f, 0f, 0f, 90f, 0f, scale)!!
        assertEquals(PullAxis.POS_Z, rotated.axis)
        assertEquals(15f, rotated.axialDisplacementMm, 1e-3f)

        // pickPartAtLocalPointMm honors partOffsetsMm (shift cleanly beyond rail's own full X span)
        val straight = MortiseJointFactory.generate(JointType.STRAIGHT_TENON)
        val rail = straight.partById("rail")!!
        val shift = Vec3f(rail.mesh.boundsMm.sizeX + 30f, 0f, 0f)
        val shiftedProbe = rail.mesh.boundsMm.center + shift
        assertNull(mapper.pickPartAtLocalPointMm(straight, shiftedProbe, maxSnapDistanceMm = 0f))
        assertEquals(
            "rail",
            mapper.pickPartAtLocalPointMm(
                assembly = straight,
                pointLocalMm = shiftedProbe,
                maxSnapDistanceMm = 0f,
                partOffsetsMm = mapOf("rail" to shift),
            ),
        )
    }

    // 8. SectionAnalyzer across all 7 joints x X/Y/Z axes, dovetail sloped cheeks, and critical neck slice
    @Test
    fun sectionSlicerAllJointsAxesDovetailCheeksAndCriticalNeck() {
        val positions = listOf(0.25f, 0.50f, 0.75f)
        for (type in JointType.entries) {
            val assembly = MortiseJointFactory.generate(type)
            for (axis in SliceAxis.entries) {
                for (pos in positions) {
                    val res = SectionAnalyzer.sliceAssembly(assembly, axis, pos)
                    assertEquals(axis, res.axis)
                    assertEquals(assembly.parts.size, res.parts.size)
                    assertTrue(res.planeCoordMm.isFinite())
                    assertTrue(res.totalSectionAreaMm2.isFinite() && res.totalSectionAreaMm2 >= 0f)
                    val summed = res.parts.sumOf { it.sectionAreaMm2.toDouble() }.toFloat()
                    assertEquals(summed, res.totalSectionAreaMm2, 1e-2f)

                    if (pos == 0.50f) {
                        assertTrue(
                            "${type.id}/$axis mid-plane area must be > 0, got ${res.totalSectionAreaMm2}",
                            res.totalSectionAreaMm2 > 10f,
                        )
                        assertTrue(res.parts.any { it.capMesh != null })
                        assertTrue(res.parts.any { it.bodyMesh != null })
                    }
                    for (sp in res.parts) {
                        sp.capMesh?.let { cap ->
                            assertTrue(cap.triangleCount > 0)
                            assertTrue(cap.positions.all { it.isFinite() })
                            assertTrue(cap.normals.all { it.isFinite() })
                        }
                        sp.bodyMesh?.let { body ->
                            assertTrue(body.triangleCount > 0)
                            assertTrue(body.positions.all { it.isFinite() })
                        }
                    }
                }
            }
        }

        // Dovetail Z-slice at 0.70 intersects both sloped tail and socket boards cleanly
        val dovetail = MortiseJointFactory.generate(JointType.DOVETAIL)
        val doveSlice = SectionAnalyzer.sliceAssembly(dovetail, SliceAxis.Z, 0.70f)
        val tailSlice = doveSlice.parts.first { it.partId == "tail_board" }
        val sockSlice = doveSlice.parts.first { it.partId == "socket_board" }
        assertTrue("Dovetail tail cap area > 50mm^2", tailSlice.sectionAreaMm2 > 50f)
        assertTrue("Dovetail socket cap area > 50mm^2", sockSlice.sectionAreaMm2 > 50f)
        assertNotNull(tailSlice.capMesh)
        assertNotNull(sockSlice.capMesh)

        // findCriticalNeckSlice returns valid minimum cross-section within [0.18, 0.82]
        for ((type, axis) in listOf(
            JointType.STRAIGHT_TENON to SliceAxis.X,
            JointType.DOVETAIL to SliceAxis.X,
            JointType.ZONGJIAO_CORNER to SliceAxis.Y,
        )) {
            val assembly = MortiseJointFactory.generate(type)
            val (bestNorm, minArea) = SectionAnalyzer.findCriticalNeckSlice(assembly, axis, samples = 25)
            assertTrue("${type.id}/$axis bestNorm=$bestNorm in 0.18..0.82", bestNorm in 0.18f..0.82f)
            assertTrue("${type.id}/$axis minArea=$minArea > 1f", minArea.isFinite() && minArea > 1f)
            val midArea = SectionAnalyzer.sliceAssembly(assembly, axis, 0.50f).totalSectionAreaMm2
            if (midArea > 1f) {
                assertTrue(minArea <= midArea + 1f)
            }
        }
    }

    // 9. CreaseEdgeExtractor extracts clean structural outlines far sparser than raw mesh triangle edges
    @Test
    fun creaseEdgeExtractorProducesCleanOutlineFewerThanRawMeshEdges() {
        for (type in listOf(JointType.STRAIGHT_TENON, JointType.ZONGJIAO_CORNER, JointType.DOVETAIL)) {
            val assembly = MortiseJointFactory.generate(type)
            for (part in assembly.parts) {
                val creases = CreaseEdgeExtractor.extractFeatureEdges(part.mesh, dihedralThresholdDeg = 25f)
                assertTrue("${type.id}/${part.id} must have crease segments", creases.segmentCount > 0)
                assertEquals(creases.segmentCount * 3, creases.startsMm.size)
                assertEquals(creases.segmentCount * 3, creases.endsMm.size)

                val rawUndirectedEdges = part.mesh.triangleCount * 3 / 2
                assertTrue(
                    "${type.id}/${part.id} creases (${creases.segmentCount}) must be far fewer than raw edges ($rawUndirectedEdges)",
                    creases.segmentCount < rawUndirectedEdges,
                )

                val tube = CreaseEdgeExtractor.buildEdgeTubeMesh(creases, radiusMm = 0.35f)
                assertNotNull("${type.id}/${part.id} tube mesh must be built", tube)
                tube!!
                assertTrue(tube.triangleCount > 0)
                assertTrue(tube.positions.all { it.isFinite() })
                assertTrue(tube.normals.all { it.isFinite() })
            }
        }
    }

    // 10. DesignCommissionEvaluator validates all 3 real engineering commissions (pass & fail cases)
    @Test
    fun designCommissionEvaluatorPassAndFailBoundaries() {
        // Commission 1: Straight Tenon load limit
        val straightPass = MortiseJointFactory.generate(JointType.STRAIGHT_TENON, JointParams(44f, 0.90f, 14f, 0.20f))
        val c1Pass = DesignCommissionEvaluator.evaluate(CommissionId.STRAIGHT_LOAD_LIMIT, straightPass)
        assertTrue("Commission 1 should pass: ${c1Pass.checks}", c1Pass.passed)
        assertTrue(c1Pass.briefZh.isNotBlank())
        assertEquals(5, c1Pass.checks.size)

        val straightFailSmall = MortiseJointFactory.generate(JointType.STRAIGHT_TENON, JointParams(32f, 0.85f, 14f, 0.20f))
        assertFalse(DesignCommissionEvaluator.evaluate(CommissionId.STRAIGHT_LOAD_LIMIT, straightFailSmall).passed)

        // Commission 2: Half-Blind Dovetail wall + lock
        val dovePass = MortiseJointFactory.generate(JointType.DOVETAIL, JointParams(36f, 0.85f, 15f, 0.20f))
        val c2Pass = DesignCommissionEvaluator.evaluate(CommissionId.DOVETAIL_WALL_LOCK, dovePass)
        assertTrue("Commission 2 should pass: ${c2Pass.checks}", c2Pass.passed)

        val doveFailShallow = MortiseJointFactory.generate(JointType.DOVETAIL, JointParams(36f, 0.85f, 10f, 0.20f))
        assertFalse(DesignCommissionEvaluator.evaluate(CommissionId.DOVETAIL_WALL_LOCK, doveFailShallow).passed)
        val doveFailThinWall = MortiseJointFactory.generate(JointType.DOVETAIL, JointParams(20f, 1.15f, 24f, 0.20f))
        assertFalse(DesignCommissionEvaluator.evaluate(CommissionId.DOVETAIL_WALL_LOCK, doveFailThinWall).passed)

        // Commission 3: FDM-printable Zongjiao Corner
        val fdmPass = MortiseJointFactory.generate(JointType.ZONGJIAO_CORNER, JointParams(36f, 0.85f, 14f, 0.22f))
        val c3Pass = DesignCommissionEvaluator.evaluate(CommissionId.FDM_FIT_CALIBRATION, fdmPass)
        assertTrue("Commission 3 should pass: ${c3Pass.checks}", c3Pass.passed)

        val fdmFailTight = MortiseJointFactory.generate(JointType.ZONGJIAO_CORNER, JointParams(36f, 0.85f, 14f, 0.10f))
        assertFalse(DesignCommissionEvaluator.evaluate(CommissionId.FDM_FIT_CALIBRATION, fdmFailTight).passed)
        val fdmFailOversized = MortiseJointFactory.generate(JointType.ZONGJIAO_CORNER, JointParams(52f, 1.10f, 14f, 0.22f))
        assertFalse(DesignCommissionEvaluator.evaluate(CommissionId.FDM_FIT_CALIBRATION, fdmFailOversized).passed)

        // Wrong joint type always fails and evaluateAll returns all 3 reports
        val allReports = DesignCommissionEvaluator.evaluateAll(straightPass)
        assertEquals(CommissionId.entries.size, allReports.size)
        assertTrue(allReports.first { it.id == CommissionId.STRAIGHT_LOAD_LIMIT }.passed)
        assertFalse(allReports.first { it.id == CommissionId.DOVETAIL_WALL_LOCK }.passed)
        assertFalse(allReports.first { it.id == CommissionId.FDM_FIT_CALIBRATION }.passed)
    }

    // 11. MortiseWoodSynth 48 kHz PCM16 cues: non-empty, bounded peak <= 28000, clean fade-in/out, variants
    @Test
    fun woodSynthAllCuesSampleRatePeakFadeAndVariants() {
        assertEquals(48_000, MortiseWoodSynth.SAMPLE_RATE_HZ)

        for (cue in MortiseSoundCue.entries) {
            val v0 = MortiseWoodSynth.synthesize(cue, 0)
            val v0Repeat = MortiseWoodSynth.synthesize(cue, 0)
            val v1 = MortiseWoodSynth.synthesize(cue, 1)
            assertTrue("$cue synthesis must be deterministic", v0.contentEquals(v0Repeat))
            assertFalse("$cue variants 0 and 1 should differ", v0.contentEquals(v1))

            for (variant in 0..3) {
                val pcm = MortiseWoodSynth.synthesize(cue, variant)
                assertTrue("$cue/$variant length must be >= 1500 samples", pcm.size >= 1500)
                val peak = pcm.maxOf { abs(it.toInt()) }
                assertTrue("$cue/$variant peak=$peak must be in 5000..28000", peak in 5_000..28_000)
                assertEquals("$cue/$variant first sample faded to 0", 0, pcm.first().toInt())
                assertEquals("$cue/$variant last sample faded to 0", 0, pcm.last().toInt())
                assertTrue("$cue/$variant smooth fade-in", abs(pcm[2].toInt()) < 2_500)
                assertTrue("$cue/$variant smooth fade-out", abs(pcm[pcm.size - 3].toInt()) < 2_500)
            }
        }
    }

    // 12. Single-pass bundle, 1:1 section SVG, 5-step Fit Calibration pack, and JointRegistry custom joint E2E
    @Test
    fun exporterBundleSvgFitCalibrationPackAndJointRegistryEndToEnd() {
        val dovetail = MortiseJointFactory.generate(JointType.DOVETAIL)

        // Single-pass bundle with section_1to1.svg
        val bundle = MortiseExporter.buildManufacturingBundle(dovetail, includeSectionSvg = true)
        assertEquals(dovetail.parts.size, bundle.stlFiles.size)
        assertTrue(bundle.totalStlBytes > 2_000L)
        assertTrue(bundle.blueprintJson.contains("\"jointType\": \"dovetail\""))
        val bundleEntries = readZipEntries(bundle.zipBytes)
        assertEquals(dovetail.parts.size + 3, bundleEntries.size)
        assertTrue("dovetail.mortise.json" in bundleEntries)
        assertTrue("README_PRINT.txt" in bundleEntries)
        val embeddedSvg = bundleEntries["section_1to1.svg"]
        assertNotNull(embeddedSvg)
        assertTrue(embeddedSvg!!.contains("<svg") && embeddedSvg.contains("viewBox=") && embeddedSvg.contains("</svg>"))

        // Legacy exportManufacturingZipBytes retains exact parts.size + 2 entries
        val legacyEntries = readZipEntries(MortiseExporter.exportManufacturingZipBytes(dovetail))
        assertEquals(dovetail.parts.size + 2, legacyEntries.size)
        assertFalse("section_1to1.svg" in legacyEntries)

        // exportSectionSvg across all 3 axes
        for (axis in SliceAxis.entries) {
            val slice = SectionAnalyzer.sliceAssembly(dovetail, axis, 0.50f)
            val svg = MortiseExporter.exportSectionSvg(dovetail, slice)
            assertTrue(svg.contains("<svg"))
            assertTrue(svg.contains("viewBox="))
            assertTrue(svg.contains("<polygon"))
            assertTrue(svg.contains("mm²"))
            assertTrue(svg.contains("</svg>"))
        }

        // 5-step Fit Calibration ZIP pack
        val zongjiaoBase = JointParams(36f, 0.85f, 14f, 0.20f)
        val fitZip = MortiseExporter.exportFitCalibrationZipBytes(JointType.ZONGJIAO_CORNER, zongjiaoBase)
        val fitEntries = readZipEntries(fitZip)
        val expectedFolders = listOf("tol_010mm", "tol_015mm", "tol_020mm", "tol_025mm", "tol_030mm")
        assertEquals(expectedFolders.size * (3 + 1) + 2, fitEntries.size)
        for (folder in expectedFolders) {
            assertTrue("$folder/zongjiao_corner_leg_y.stl" in fitEntries)
            assertTrue("$folder/zongjiao_corner_rail_x.stl" in fitEntries)
            assertTrue("$folder/zongjiao_corner_rail_z.stl" in fitEntries)
            assertTrue("$folder/zongjiao_corner.mortise.json" in fitEntries)
        }
        val csv = fitEntries["calibration.csv"]!!
        val csvLines = csv.trim().lines()
        assertEquals(6, csvLines.size)
        for (folder in expectedFolders) {
            assertTrue("calibration.csv must include $folder", csv.contains(folder))
        }
        val calReadme = fitEntries["README_CALIBRATION.txt"]!!
        assertTrue(calReadme.contains("5-Step") && calReadme.contains("tol_010mm"))

        // JointRegistry built-ins + custom mortiseGrid end-to-end
        assertTrue(JointRegistry.allIds().containsAll(JointType.entries.map { it.id }))
        assertFalse(JointRegistry.unregister(JointType.DOVETAIL.id))

        val customId = "custom_u_notch_v20_test"
        val descriptor = CustomJointDescriptor(
            id = customId,
            displayNameZh = "自定义测试槽榫",
            displayNameEn = "Custom Notched Lap",
            eraTag = "开源扩展示例",
            craftNote = "基于公开 mortiseGrid 体素原语构造的端到端测试构件。",
            builder = { p ->
                val w = p.beamWidthMm
                val coarseXs = floatArrayOf(-w, -w * 0.35f, w * 0.35f, w)
                val coarseYs = floatArrayOf(-w * 0.5f, 0f, w * 0.5f)
                val coarseZs = floatArrayOf(-w * 0.5f, w * 0.5f)
                val grid = mortiseGrid(coarseXs, coarseYs, coarseZs, p.toleranceMm) { ix, iy, _ ->
                    when {
                        iy == 0 -> 1
                        iy == 1 && (ix == 0 || ix == 2) -> 1
                        iy == 1 && ix == 1 -> 2
                        else -> 0
                    }
                }
                val basePart = grid.buildPart(
                    ownerId = 1,
                    id = "base_bar",
                    displayNameZh = "黑胡桃·开槽底梁",
                    roleZh = "槽口底座",
                    species = WoodSpecies.BLACK_WALNUT,
                    grainAxis = GrainAxis.X,
                    explodeDirection = Vec3f(0f, -1f, 0f),
                    explodeDistanceMm = w * 1.1f,
                )
                val keyPart = grid.buildPart(
                    ownerId = 2,
                    id = "insert_key",
                    displayNameZh = "拉丝黄铜·测试楔块",
                    roleZh = "可抽出顶楔",
                    species = WoodSpecies.BRUSHED_BRASS,
                    grainAxis = GrainAxis.Y,
                    explodeDirection = Vec3f(0f, 1f, 0f),
                    explodeDistanceMm = w * 1.4f,
                )
                grid.buildAssembly(listOf(basePart, keyPart), params = p)
            },
        )

        try {
            assertTrue(JointRegistry.register(descriptor))
            assertFalse("Duplicate id registration must fail", JointRegistry.register(descriptor))
            assertNotNull(JointRegistry.find(customId))
            assertTrue(customId in JointRegistry.allIds())

            val custom = JointRegistry.generate(customId, JointParams(36f, 0.85f, 14f, 0.20f))!!
            assertEquals(2, custom.parts.size)
            for (part in custom.parts) {
                assertTrue(MeshValidator.validate(part.mesh).isValidClosedManifold)
            }
            assertTrue(InterferenceEngine.findInitialOverlaps(custom).isEmpty())
            val solve = InterferenceEngine.solveDisassembly(custom)
            assertNotNull(solve)
            assertEquals(1, solve!!.size)
            assertTrue(SectionAnalyzer.sliceAssembly(custom, SliceAxis.Z, 0.50f).totalSectionAreaMm2 > 10f)
            val stls = MortiseExporter.exportAssemblyMultiPartAsciiStl(custom)
            assertEquals(2, stls.size)
            assertTrue(stls.values.all { it.startsWith("solid ") && it.trimEnd().endsWith("endsolid " + it.lines().first().removePrefix("solid ")) })
        } finally {
            assertTrue(JointRegistry.unregister(customId))
            assertNull(JointRegistry.find(customId))
        }
    }

    @Test
    fun exportAllJointsAndFitPacksForExternalTopologyAudit() {
        val auditDirProp = System.getProperty("mortise.stl.audit.dir")
        val params = JointParams(beamWidthMm = 36f, tenonLengthRatio = 0.85f, dovetailAngleDeg = 14f, toleranceMm = 0.20f)
        val outDir = auditDirProp?.let { java.io.File(it).apply { mkdirs() } }
        var totalBundles = 0
        for (type in JointType.entries) {
            val asm = MortiseJointFactory.generate(type, params)
            val bundle = MortiseExporter.buildManufacturingBundle(asm, includeSectionSvg = true)
            assertTrue("ZIP empty for ${type.id}", bundle.zipBytes.isNotEmpty())
            assertEquals(asm.parts.size, bundle.stlFiles.size)
            outDir?.let { dir ->
                java.io.File(dir, "${type.id}_bundle.zip").writeBytes(bundle.zipBytes)
            }
            totalBundles++
        }
        // Also verify 5-step FDM fit calibration packs for Zongjiao & Dovetail
        for (type in listOf(JointType.ZONGJIAO_CORNER, JointType.DOVETAIL)) {
            val fitZip = MortiseExporter.exportFitCalibrationZipBytes(type, params)
            assertTrue("Fit pack empty for ${type.id}", fitZip.isNotEmpty())
            outDir?.let { dir ->
                java.io.File(dir, "${type.id}_fit_gauge_5step.zip").writeBytes(fitZip)
            }
        }
        assertEquals(7, totalBundles)
    }

    private fun readZipEntries(zipBytes: ByteArray): Map<String, String> {
        val result = LinkedHashMap<String, String>()
        ZipInputStream(ByteArrayInputStream(zipBytes)).use { zis ->
            var entry = zis.nextEntry
            while (entry != null) {
                if (!entry.isDirectory) {
                    result[entry.name] = zis.readBytes().toString(Charsets.UTF_8)
                }
                zis.closeEntry()
                entry = zis.nextEntry
            }
        }
        return result
    }
}
