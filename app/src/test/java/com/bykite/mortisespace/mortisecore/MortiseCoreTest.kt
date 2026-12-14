package com.bykite.mortisespace.mortisecore

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder

class MortiseCoreTest {

    // --- 1. Watertight Closed 2-Manifold & Outward Normals across all 5 joints ---

    @Test
    fun `01 straight tenon generates watertight closed manifolds`() {
        val assembly = MortiseJointFactory.generate(JointType.STRAIGHT_TENON)
        assertEquals(2, assembly.parts.size)
        for (part in assembly.parts) {
            val report = MeshValidator.validate(part.mesh)
            assertTrue("Part ${part.id} invalid: $report", report.isValidClosedManifold)
        }
    }

    @Test
    fun `02 half-blind dovetail generates watertight closed manifolds with sloped cheeks`() {
        val assembly = MortiseJointFactory.generate(JointType.DOVETAIL)
        assertEquals(2, assembly.parts.size)
        for (part in assembly.parts) {
            val report = MeshValidator.validate(part.mesh)
            assertTrue("Part ${part.id} invalid: $report", report.isValidClosedManifold)
        }
    }

    @Test
    fun `03 cross half-lap generates watertight closed manifolds`() {
        val assembly = MortiseJointFactory.generate(JointType.CROSS_HALF_LAP)
        assertEquals(2, assembly.parts.size)
        for (part in assembly.parts) {
            val report = MeshValidator.validate(part.mesh)
            assertTrue("Part ${part.id} invalid: $report", report.isValidClosedManifold)
        }
    }

    @Test
    fun `04 zongjiao three-way corner generates watertight manifolds at 0mm and 0_2mm tolerance`() {
        for (tol in listOf(0.0f, 0.2f, 0.6f)) {
            val assembly = MortiseJointFactory.generate(
                JointType.ZONGJIAO_CORNER,
                JointParams(toleranceMm = tol),
            )
            assertEquals(3, assembly.parts.size)
            for (part in assembly.parts) {
                val report = MeshValidator.validate(part.mesh)
                assertTrue("Zongjiao tol=$tol part=${part.id} invalid: $report", report.isValidClosedManifold)
            }
        }
    }

    @Test
    fun `05 six-piece luban lock generates 6 watertight closed manifolds across tolerances`() {
        for (tol in listOf(0.0f, 0.2f, 0.6f)) {
            val assembly = MortiseJointFactory.generate(
                JointType.LUBAN_LOCK_6,
                JointParams(toleranceMm = tol),
            )
            assertEquals(6, assembly.parts.size)
            for (part in assembly.parts) {
                val report = MeshValidator.validate(part.mesh)
                assertTrue("Luban tol=$tol part=${part.id} invalid: $report", report.isValidClosedManifold)
            }
        }
    }

    // --- 2. Zero Initial Penetration across Tolerance Range [0.0mm .. 0.6mm] ---

    @Test
    fun `06 all five joints have zero initial interpenetration at default 0_2mm tolerance`() {
        for (type in JointType.entries) {
            val assembly = MortiseJointFactory.generate(type, JointParams(toleranceMm = 0.20f))
            val overlaps = InterferenceEngine.findInitialOverlaps(assembly)
            assertTrue("Unexpected overlap in $type: $overlaps", overlaps.isEmpty())
        }
    }

    @Test
    fun `07 all five joints have zero initial interpenetration at flush 0_0mm tolerance`() {
        for (type in JointType.entries) {
            val assembly = MortiseJointFactory.generate(type, JointParams(toleranceMm = 0.0f))
            val overlaps = InterferenceEngine.findInitialOverlaps(assembly)
            assertTrue("Unexpected overlap at 0.0mm in $type: $overlaps", overlaps.isEmpty())
        }
    }

    @Test
    fun `08 all five joints have zero initial interpenetration at max 0_6mm tolerance and extreme widths`() {
        val extremeSets = listOf(
            JointParams(beamWidthMm = 20f, tenonLengthRatio = 0.45f, dovetailAngleDeg = 6f, toleranceMm = 0.60f),
            JointParams(beamWidthMm = 60f, tenonLengthRatio = 1.15f, dovetailAngleDeg = 24f, toleranceMm = 0.60f),
            JointParams(beamWidthMm = 20f, tenonLengthRatio = 1.15f, dovetailAngleDeg = 24f, toleranceMm = 0.0f),
        )
        for (params in extremeSets) {
            for (type in JointType.entries) {
                val assembly = MortiseJointFactory.generate(type, params)
                val overlaps = InterferenceEngine.findInitialOverlaps(assembly)
                assertTrue("Overlap in $type for $params: $overlaps", overlaps.isEmpty())
                for (part in assembly.parts) {
                    val report = MeshValidator.validate(part.mesh)
                    assertTrue("Invalid manifold in $type/${part.id} for $params: $report", report.isValidClosedManifold)
                }
            }
        }
    }

    // --- 3. Exact 3D Axial Sweep Interference & Unique Unlock Order ---

    @Test
    fun `09 straight tenon rail has unique +X pull axis and blocks all 5 other axes`() {
        val assembly = MortiseJointFactory.generate(JointType.STRAIGHT_TENON)
        val legal = InterferenceEngine.legalPullAxes(assembly, "rail")
        assertEquals(listOf(PullAxis.POS_X), legal)

        val blockedNegX = InterferenceEngine.checkAxialSweep(
            assembly.partById("rail")!!,
            assembly.parts,
            PullAxis.NEG_X,
        )
        assertFalse(blockedNegX.canPullOut)
        assertEquals("post", blockedNegX.blockedByPartId)
        assertNotNull(blockedNegX.contactRegionMm)
    }

    @Test
    fun `10 straight tenon through-mortise mode still locks -X via shoulders`() {
        val assembly = MortiseJointFactory.generate(
            JointType.STRAIGHT_TENON,
            JointParams(tenonLengthRatio = 1.12f, toleranceMm = 0.2f),
        )
        assertEquals(listOf(PullAxis.POS_X), InterferenceEngine.legalPullAxes(assembly, "rail"))
        assertTrue(InterferenceEngine.findInitialOverlaps(assembly).isEmpty())
    }

    @Test
    fun `11 half-blind dovetail locks reverse -X pull via sloped cheeks and allows only +Z`() {
        val assembly = MortiseJointFactory.generate(
            JointType.DOVETAIL,
            JointParams(dovetailAngleDeg = 16f, toleranceMm = 0.20f),
        )
        val legalTail = InterferenceEngine.legalPullAxes(assembly, "tail_board")
        assertEquals(listOf(PullAxis.POS_Z), legalTail)

        // Pulling tail backwards (-X) MUST jam against sloped dovetail cheeks
        val reversePull = InterferenceEngine.checkAxialSweep(
            assembly.partById("tail_board")!!,
            assembly.parts,
            PullAxis.NEG_X,
        )
        assertFalse("Dovetail tail must not pull out along -X", reversePull.canPullOut)
        assertEquals("socket_board", reversePull.blockedByPartId)
        assertTrue("Expected finite tolerance play < 3mm, got ${reversePull.freeTravelMm}", reversePull.freeTravelMm < 3.0f)
        assertNotNull(reversePull.contactRegionMm)

        // Pulling down (-Z) MUST hit the bottom blind cap
        val downPull = InterferenceEngine.checkAxialSweep(
            assembly.partById("tail_board")!!,
            assembly.parts,
            PullAxis.NEG_Z,
        )
        assertFalse(downPull.canPullOut)
        assertEquals("socket_board", downPull.blockedByPartId)
    }

    @Test
    fun `12 dovetail tolerance modulates axial free play before wedge lock`() {
        val tight = MortiseJointFactory.generate(JointType.DOVETAIL, JointParams(dovetailAngleDeg = 14f, toleranceMm = 0.0f))
        val loose = MortiseJointFactory.generate(JointType.DOVETAIL, JointParams(dovetailAngleDeg = 14f, toleranceMm = 0.50f))

        val tightPlay = InterferenceEngine.checkAxialSweep(tight.partById("tail_board")!!, tight.parts, PullAxis.NEG_X)
        val loosePlay = InterferenceEngine.checkAxialSweep(loose.partById("tail_board")!!, loose.parts, PullAxis.NEG_X)

        assertFalse(tightPlay.canPullOut)
        assertFalse(loosePlay.canPullOut)
        assertTrue(
            "Loose tolerance should allow strictly more play before wedging: tight=${tightPlay.freeTravelMm}, loose=${loosePlay.freeTravelMm}",
            loosePlay.freeTravelMm > tightPlay.freeTravelMm + 0.5f,
        )
    }

    @Test
    fun `13 cross half-lap upper beam has unique +Y lift axis and blocks horizontal pulls`() {
        val assembly = MortiseJointFactory.generate(JointType.CROSS_HALF_LAP)
        assertEquals(listOf(PullAxis.POS_Y), InterferenceEngine.legalPullAxes(assembly, "upper_beam"))
        assertEquals(listOf(PullAxis.NEG_Y), InterferenceEngine.legalPullAxes(assembly, "lower_beam"))
    }

    @Test
    fun `14 zongjiao corner locks leg and x-rail in all 6 axes until brass key z-rail pulls +Z`() {
        val assembly = MortiseJointFactory.generate(JointType.ZONGJIAO_CORNER)

        // Initial assembled state: leg_y and rail_x are 100% locked; ONLY rail_z can pull along +Z
        assertTrue("leg_y must start locked", InterferenceEngine.legalPullAxes(assembly, "leg_y").isEmpty())
        assertTrue("rail_x must start locked", InterferenceEngine.legalPullAxes(assembly, "rail_x").isEmpty())
        assertEquals(listOf(PullAxis.POS_Z), InterferenceEngine.legalPullAxes(assembly, "rail_z"))

        // Step 2: once rail_z is removed, rail_x unlocks along +X
        val afterKey = setOf("rail_z")
        val railXAxes = InterferenceEngine.legalPullAxes(assembly, "rail_x", afterKey)
        assertTrue("rail_x must unlock along +X after rail_z leaves, got $railXAxes", PullAxis.POS_X in railXAxes)
    }

    @Test
    fun `15 luban lock 6 locks all 5 wooden bars until brass key_x0 pulls along X`() {
        val assembly = MortiseJointFactory.generate(JointType.LUBAN_LOCK_6)

        val keyAxes = InterferenceEngine.legalPullAxes(assembly, "key_x0")
        assertTrue("key_x0 must pull along +X", PullAxis.POS_X in keyAxes)
        assertTrue("key_x0 must pull along -X", PullAxis.NEG_X in keyAxes)
        assertEquals(2, keyAxes.size)

        // All 5 wooden pillars MUST be completely immobilized at start
        for (lockedId in listOf("pillar_x1", "pillar_y0", "pillar_y1", "pillar_z0", "pillar_z1")) {
            val axes = InterferenceEngine.legalPullAxes(assembly, lockedId)
            assertTrue("Pillar $lockedId must start locked, got $axes", axes.isEmpty())
        }
    }

    @Test
    fun `16 luban lock 6 follows strict multi-stage cascade key_x0 to pillar_y0 to pillar_x1`() {
        val assembly = MortiseJointFactory.generate(JointType.LUBAN_LOCK_6)

        // Stage 2: remove key_x0 -> ONLY pillar_y0 unlocks
        val after1 = setOf("key_x0")
        assertTrue(PullAxis.POS_Y in InterferenceEngine.legalPullAxes(assembly, "pillar_y0", after1))
        for (stillLocked in listOf("pillar_x1", "pillar_y1", "pillar_z0", "pillar_z1")) {
            assertTrue(
                "Pillar $stillLocked should still be locked after key_x0 removal",
                InterferenceEngine.legalPullAxes(assembly, stillLocked, after1).isEmpty(),
            )
        }

        // Stage 3: remove key_x0 + pillar_y0 -> pillar_x1 unlocks along -Z
        val after2 = setOf("key_x0", "pillar_y0")
        assertTrue(PullAxis.NEG_Z in InterferenceEngine.legalPullAxes(assembly, "pillar_x1", after2))
    }

    @Test
    fun `17 disassembly solver finds complete valid step sequence for every joint`() {
        for (type in JointType.entries) {
            val assembly = MortiseJointFactory.generate(type)
            val plan = InterferenceEngine.solveDisassembly(assembly)
            assertNotNull("Joint $type must be completely solvable", plan)
            assertEquals(assembly.parts.size - 1, plan!!.size)

            // Replay every step against InterferenceEngine to prove validity
            val removed = LinkedHashSet<String>()
            for (step in plan) {
                val part = assembly.partById(step.partId)!!
                val remaining = assembly.parts.filter { it.id != step.partId && it.id !in removed }
                val sweep = InterferenceEngine.checkAxialSweep(part, remaining, step.axis)
                assertTrue("Replay step failed for $type/$step: $sweep", sweep.canPullOut)
                removed.add(step.partId)
            }
        }
    }

    // --- 4. Parameter Validation & Geometric Scaling ---

    @Test
    fun `18 out-of-range parameters are safely clamped without degeneration`() {
        val wild = JointParams(
            beamWidthMm = 500f,
            tenonLengthRatio = -2f,
            dovetailAngleDeg = 85f,
            toleranceMm = 5f,
        ).validated()

        assertEquals(JointParams.MAX_BEAM_WIDTH_MM, wild.beamWidthMm, 1e-4f)
        assertEquals(JointParams.MIN_TENON_RATIO, wild.tenonLengthRatio, 1e-4f)
        assertEquals(JointParams.MAX_DOVETAIL_DEG, wild.dovetailAngleDeg, 1e-4f)
        assertEquals(JointParams.MAX_TOLERANCE_MM, wild.toleranceMm, 1e-4f)
    }

    @Test
    fun `19 increasing beamWidthMm proportionally increases part volumes`() {
        val small = MortiseJointFactory.generate(JointType.ZONGJIAO_CORNER, JointParams(beamWidthMm = 24f))
        val large = MortiseJointFactory.generate(JointType.ZONGJIAO_CORNER, JointParams(beamWidthMm = 48f))
        val smallVol = small.parts.sumOf { MeshValidator.validate(it.mesh).signedVolumeMm3 }
        val largeVol = large.parts.sumOf { MeshValidator.validate(it.mesh).signedVolumeMm3 }
        val ratio = largeVol / smallVol
        // Volume scales roughly with cube of linear dimension (~8x), adjusted slightly for fixed 0.2mm tol
        assertTrue("Expected ~8x volume growth for 2x width, got $ratio", ratio in 7.3..8.5)
    }

    @Test
    fun `20 increasing toleranceMm monotonically reduces mating part volume while keeping outer silhouette`() {
        val tight = MortiseJointFactory.generate(JointType.ZONGJIAO_CORNER, JointParams(toleranceMm = 0.0f))
        val loose = MortiseJointFactory.generate(JointType.ZONGJIAO_CORNER, JointParams(toleranceMm = 0.6f))
        val tightVol = tight.parts.sumOf { MeshValidator.validate(it.mesh).signedVolumeMm3 }
        val looseVol = loose.parts.sumOf { MeshValidator.validate(it.mesh).signedVolumeMm3 }
        assertTrue("Loose tolerance must remove clearance material: tight=$tightVol, loose=$looseVol", looseVol < tightVol)
    }

    // --- 5. Educational Mechanics Evaluator ---

    @Test
    fun `21 mechanics evaluation carries explicit educational model tag and non-FEA disclaimer`() {
        for (type in JointType.entries) {
            val assembly = MortiseJointFactory.generate(type)
            val eval = MechanicsEvaluator.evaluate(assembly)
            assertEquals("教学简化模型", eval.modelTag)
            assertTrue(eval.disclaimerZh.contains("教学简化模型"))
            assertTrue(eval.disclaimerZh.contains("非有限元"))
            assertTrue(eval.criticalNeckAreaMm2 > 0f)
            assertTrue(eval.bearingAreaMm2 > 0f)
            assertTrue(eval.shearSectionRatio in 0.05f..1.0f)
            assertTrue(eval.tensileRetentionScore in 0.05f..1.0f)
        }
    }

    @Test
    fun `22 dovetail tensile retention score strictly exceeds straight tenon`() {
        val straight = MechanicsEvaluator.evaluate(MortiseJointFactory.generate(JointType.STRAIGHT_TENON))
        val dovetail = MechanicsEvaluator.evaluate(MortiseJointFactory.generate(JointType.DOVETAIL))
        assertTrue(
            "Dovetail (${dovetail.tensileRetentionScore}) should outscore straight tenon (${straight.tensileRetentionScore})",
            dovetail.tensileRetentionScore > straight.tensileRetentionScore + 0.25f,
        )
    }

    // --- 6. Multi-Part STL & Blueprint JSON Export ---

    @Test
    fun `23 multi-part ASCII STL export produces valid facet count and closed solid blocks`() {
        val assembly = MortiseJointFactory.generate(JointType.ZONGJIAO_CORNER)
        val files = MortiseExporter.exportAssemblyMultiPartAsciiStl(assembly)
        assertEquals(3, files.size)
        for (part in assembly.parts) {
            val key = "${assembly.type.id}_${part.id}.stl"
            val stl = files[key]
            assertNotNull("Missing STL for $key", stl)
            assertTrue(stl!!.startsWith("solid ${part.id}\n"))
            assertTrue(stl.trimEnd().endsWith("endsolid ${part.id}"))
            val facetCount = Regex("endfacet").findAll(stl).count()
            assertEquals(part.mesh.triangleCount, facetCount)
        }
    }

    @Test
    fun `24 binary STL export matches exact little-endian header and byte length specification`() {
        val assembly = MortiseJointFactory.generate(JointType.DOVETAIL)
        for (part in assembly.parts) {
            val bytes = MortiseExporter.exportPartBinaryStl(part)
            val expectedLen = 84 + part.mesh.triangleCount * 50
            assertEquals(expectedLen, bytes.size)
            val declaredFacets = ByteBuffer.wrap(bytes, 80, 4).order(ByteOrder.LITTLE_ENDIAN).int
            assertEquals(part.mesh.triangleCount, declaredFacets)
        }
    }

    @Test
    fun `25 mortise json blueprint exports schema v1 and round-trips type and params`() {
        val params = JointParams(beamWidthMm = 42f, tenonLengthRatio = 0.92f, dovetailAngleDeg = 18f, toleranceMm = 0.25f)
        val assembly = MortiseJointFactory.generate(JointType.LUBAN_LOCK_6, params)
        val json = MortiseExporter.exportBlueprintJson(assembly)

        assertTrue(json.contains("\"schema\": \"mortise.v1\""))
        assertTrue(json.contains("\"modelTag\": \"教学简化模型\""))
        assertTrue(json.contains("\"disassemblySequence\""))

        val parsed = MortiseExporter.parseBlueprintCore(json)
        assertNotNull(parsed)
        assertEquals(JointType.LUBAN_LOCK_6, parsed!!.first)
        assertEquals(params.beamWidthMm, parsed.second.beamWidthMm, 1e-2f)
        assertEquals(params.tenonLengthRatio, parsed.second.tenonLengthRatio, 1e-2f)
        assertEquals(params.dovetailAngleDeg, parsed.second.dovetailAngleDeg, 1e-2f)
        assertEquals(params.toleranceMm, parsed.second.toleranceMm, 1e-2f)
    }

    @Test
    fun `26 all assemblies are centered around origin and have valid finite UV coordinates`() {
        for (type in JointType.entries) {
            val assembly = MortiseJointFactory.generate(type)
            val c = assembly.boundsMm.center
            assertTrue("Center not near origin for $type: $c", c.length() < 1e-3f)
            for (part in assembly.parts) {
                assertEquals(part.mesh.vertexCount * 2, part.mesh.uvs.size)
                for (u in part.mesh.uvs) {
                    assertTrue("Non-finite UV in $type/${part.id}", u.isFinite())
                }
            }
        }
    }

    @Test
    fun `27 wedged scarf generates 3 watertight manifolds and locks both beams until brass wedge leaves`() {
        val assembly = MortiseJointFactory.generate(JointType.WEDGED_SCARF)
        assertEquals(3, assembly.parts.size)
        for (part in assembly.parts) {
            assertTrue("Part ${part.id} invalid", MeshValidator.validate(part.mesh).isValidClosedManifold)
        }
        assertTrue("left_beam must start locked", InterferenceEngine.legalPullAxes(assembly, "left_beam").isEmpty())
        assertTrue("right_beam must start locked", InterferenceEngine.legalPullAxes(assembly, "right_beam").isEmpty())
        val pinAxes = InterferenceEngine.legalPullAxes(assembly, "brass_wedge")
        assertEquals(setOf(PullAxis.POS_Z, PullAxis.NEG_Z), pinAxes.toSet())

        // After brass pin is pulled, left_beam unlocks uniquely along -X and right_beam uniquely along +X
        assertEquals(listOf(PullAxis.NEG_X), InterferenceEngine.legalPullAxes(assembly, "left_beam", setOf("brass_wedge")))
        assertEquals(listOf(PullAxis.POS_X), InterferenceEngine.legalPullAxes(assembly, "right_beam", setOf("brass_wedge")))
    }

    @Test
    fun `28 song dougong generates 5 watertight manifolds and locks nidaogong until upper tiers lift`() {
        val assembly = MortiseJointFactory.generate(JointType.SONG_DOUGONG)
        assertEquals(5, assembly.parts.size)
        for (part in assembly.parts) {
            assertTrue("Part ${part.id} invalid", MeshValidator.validate(part.mesh).isValidClosedManifold)
        }
        // Nidaogong is locked in all 6 axes at start
        assertTrue("nidaogong must start locked", InterferenceEngine.legalPullAxes(assembly, "nidaogong").isEmpty())
        // Huagong has unique +Y lift axis
        assertEquals(listOf(PullAxis.POS_Y), InterferenceEngine.legalPullAxes(assembly, "huagong"))
        // Once huagong + both sandou lift off, nidaogong unlocks uniquely along +Y
        val unlocked = InterferenceEngine.legalPullAxes(
            assembly,
            "nidaogong",
            setOf("huagong", "sandou_l", "sandou_r"),
        )
        assertEquals(listOf(PullAxis.POS_Y), unlocked)
    }

    @Test
    fun `29 wedged scarf and song dougong export valid multi-part STL and JSON blueprints`() {
        for (type in listOf(JointType.WEDGED_SCARF, JointType.SONG_DOUGONG)) {
            val assembly = MortiseJointFactory.generate(type)
            val stlMap = MortiseExporter.exportAssemblyMultiPartAsciiStl(assembly)
            assertEquals(assembly.parts.size, stlMap.size)
            val json = MortiseExporter.exportBlueprintJson(assembly)
            val parsed = MortiseExporter.parseBlueprintCore(json)
            assertNotNull(parsed)
            assertEquals(type, parsed!!.first)
        }
    }

    @Test
    fun `30 all 7 classic joints are registered and pass full end-to-end validation`() {
        assertEquals(7, JointType.entries.size)
        for (type in JointType.entries) {
            val assembly = MortiseJointFactory.generate(type)
            assertTrue("Overlap in $type", InterferenceEngine.findInitialOverlaps(assembly).isEmpty())
            assertNotNull("Solver failed for $type", InterferenceEngine.solveDisassembly(assembly))
        }
    }

    @Test
    fun `31 solver replay succeeds step by step with SAT clearance for all 7 joints`() {
        for (type in JointType.entries) {
            val assembly = MortiseJointFactory.generate(type)
            val plan = InterferenceEngine.solveDisassembly(assembly)
            assertNotNull("Plan missing for $type", plan)
            assertEquals("Plan length mismatch for $type", assembly.parts.size - 1, plan!!.size)
            val removed = LinkedHashSet<String>()
            for (step in plan) {
                val part = assembly.partById(step.partId)
                assertNotNull("Unknown part ${step.partId} in $type", part)
                val others = assembly.parts.filter { it.id != step.partId && it.id !in removed }
                val sweep = InterferenceEngine.checkAxialSweep(part!!, others, step.axis)
                assertTrue(
                    "Replay failed for $type step=${step.partId} axis=${step.axis.code}: blockedBy=${sweep.blockedByPartId}",
                    sweep.canPullOut,
                )
                removed.add(step.partId)
            }
            assertEquals(1, assembly.parts.size - removed.size)
        }
    }

    @Test
    fun `32 all 7 joints remain watertight with zero overlap at min and max parameter corners`() {
        val corners = listOf(
            JointParams(
                beamWidthMm = JointParams.MIN_BEAM_WIDTH_MM,
                tenonLengthRatio = JointParams.MIN_TENON_RATIO,
                dovetailAngleDeg = JointParams.MIN_DOVETAIL_DEG,
                toleranceMm = JointParams.MIN_TOLERANCE_MM,
            ),
            JointParams(
                beamWidthMm = JointParams.MAX_BEAM_WIDTH_MM,
                tenonLengthRatio = JointParams.MAX_TENON_RATIO,
                dovetailAngleDeg = JointParams.MAX_DOVETAIL_DEG,
                toleranceMm = JointParams.MAX_TOLERANCE_MM,
            ),
        )
        for (p in corners) {
            for (type in JointType.entries) {
                val assembly = MortiseJointFactory.generate(type, p)
                assertTrue("Initial overlap in $type at $p", InterferenceEngine.findInitialOverlaps(assembly).isEmpty())
                for (part in assembly.parts) {
                    val report = MeshValidator.validate(part.mesh)
                    assertTrue("Invalid manifold ${type.id}/${part.id} at $p: $report", report.isValidClosedManifold)
                }
            }
        }
    }

    @Test
    fun `33 all 7 joints export JSON blueprints with educational disclaimer and matching STL names`() {
        for (type in JointType.entries) {
            val assembly = MortiseJointFactory.generate(type)
            val json = MortiseExporter.exportBlueprintJson(assembly)
            assertTrue("Missing schema in ${type.id}", json.contains("\"schema\": \"mortise.v1\""))
            assertTrue("Missing units in ${type.id}", json.contains("\"units\": \"mm\""))
            assertTrue("Missing 教学简化模型 in ${type.id}", json.contains("\"modelTag\": \"教学简化模型\""))
            for (part in assembly.parts) {
                assertTrue("Missing STL ref for ${part.id}", json.contains("${type.id}_${part.id}.stl"))
            }
        }
    }

    @Test
    fun `34 blocked pull attempts across all 7 joints report blocker part and contact region`() {
        val blockedCases = listOf(
            Triple(JointType.STRAIGHT_TENON, "rail", PullAxis.NEG_X),
            Triple(JointType.DOVETAIL, "tail_board", PullAxis.NEG_X),
            Triple(JointType.CROSS_HALF_LAP, "upper_beam", PullAxis.POS_X),
            Triple(JointType.ZONGJIAO_CORNER, "leg_y", PullAxis.POS_Y),
            Triple(JointType.LUBAN_LOCK_6, "pillar_x1", PullAxis.POS_X),
            Triple(JointType.WEDGED_SCARF, "left_beam", PullAxis.NEG_X),
            Triple(JointType.SONG_DOUGONG, "nidaogong", PullAxis.POS_Y),
        )
        for ((type, partId, axis) in blockedCases) {
            val assembly = MortiseJointFactory.generate(type)
            val part = assembly.partById(partId)!!
            val others = assembly.parts.filter { it.id != partId }
            val sweep = InterferenceEngine.checkAxialSweep(part, others, axis)
            assertFalse("Expected $type/$partId along $axis to be blocked", sweep.canPullOut)
            assertNotNull("Expected blocker ID for $type/$partId", sweep.blockedByPartId)
            assertTrue("freeTravelMm must be >= 0", sweep.freeTravelMm >= 0f && sweep.freeTravelMm.isFinite())
            assertNotNull("Expected contactRegionMm for $type/$partId", sweep.contactRegionMm)
        }
    }

    @Test
    fun `35 mechanics evaluations for all 7 joints are bounded finite and carry educational label`() {
        for (type in JointType.entries) {
            val assembly = MortiseJointFactory.generate(type)
            val eval = MechanicsEvaluator.evaluate(assembly)
            assertEquals("教学简化模型", eval.modelTag)
            assertTrue("Disclaimer must mention 非有限元", eval.disclaimerZh.contains("非有限元"))
            assertTrue("Neck area > 0 for $type", eval.criticalNeckAreaMm2 > 0f && eval.criticalNeckAreaMm2.isFinite())
            assertTrue("Bearing area > 0 for $type", eval.bearingAreaMm2 > 0f && eval.bearingAreaMm2.isFinite())
            assertTrue("Shear ratio in (0,1]", eval.shearSectionRatio in 0.01f..1.0f)
            assertTrue("Tensile score in (0,1]", eval.tensileRetentionScore in 0.01f..1.0f)
            assertTrue("Craft advisory non-blank", eval.craftAdvisoryZh.isNotBlank())
        }
    }

    @Test
    fun `36 binary and ASCII STL exports agree on exact triangle counts across all 7 joints`() {
        for (type in JointType.entries) {
            val assembly = MortiseJointFactory.generate(type)
            val asciiMap = MortiseExporter.exportAssemblyMultiPartAsciiStl(assembly)
            for (part in assembly.parts) {
                val ascii = asciiMap["${type.id}_${part.id}.stl"]!!
                val asciiFacets = Regex("facet normal ").findAll(ascii).count()
                val bin = MortiseExporter.exportPartBinaryStl(part)
                assertEquals(part.mesh.triangleCount, asciiFacets)
                assertEquals(84 + part.mesh.triangleCount * 50, bin.size)
            }
        }
    }

    @Test
    fun `37 blocked recoil displacement strictly respects SAT freeTravelMm forward and opposite bounds`() {
        val pairs = listOf(
            0.0f to 0.0f,
            0.20f to 0.20f,
            0.20f to 20.0f,
            0.60f to 0.0f,
        )
        for ((fwd, back) in pairs) {
            for (ageMs in 0L..600L step 5L) {
                val offset = InterferenceEngine.computeBlockedRecoilOffsetMm(ageMs, fwd, back)
                assertTrue(
                    "Forward penetration detected: offset=$offset > fwd=$fwd at age=$ageMs",
                    offset <= fwd + 1e-5f,
                )
                assertTrue(
                    "Backward penetration detected: offset=$offset < -back=-$back at age=$ageMs",
                    offset >= -back - 1e-5f,
                )
            }
        }
    }

    @Test
    fun `38 dovetail reports actual clamped effectiveDovetailAngleDeg matching geometry and JSON`() {
        val params = JointParams(
            beamWidthMm = 36f,
            tenonLengthRatio = 1.15f,
            dovetailAngleDeg = 24f,
            toleranceMm = 0.20f,
        )
        val assembly = MortiseJointFactory.generate(JointType.DOVETAIL, params)
        // Clamped by safe socket wall margin (~20.60 deg < requested 24.0 deg)
        assertTrue(
            "Expected clamped effective angle < 23.0 deg, got ${assembly.effectiveDovetailAngleDeg}",
            assembly.effectiveDovetailAngleDeg in 18.0f..22.0f,
        )
        val json = MortiseExporter.exportBlueprintJson(assembly)
        assertTrue("JSON must record requested dovetailAngleDeg", json.contains("\"dovetailAngleDeg\": 24.000"))
        assertTrue("JSON must record effectiveDovetailAngleDeg", json.contains("\"effectiveDovetailAngleDeg\":"))
        val eval = MechanicsEvaluator.evaluate(assembly)
        assertTrue("Advisory should notify wall-margin clamping", eval.craftAdvisoryZh.contains("实成斜面限幅"))
    }

    @Test
    fun `39 atomic manufacturing ZIP bundles matched STL parts blueprint JSON and README`() {
        val assembly = MortiseJointFactory.generate(JointType.SONG_DOUGONG, JointParams(42f, 0.90f, 16f, 0.25f))
        val zipBytes = MortiseExporter.exportManufacturingZipBytes(assembly)
        assertTrue("ZIP must be non-empty", zipBytes.size > 4096)

        val entries = LinkedHashMap<String, String>()
        java.util.zip.ZipInputStream(java.io.ByteArrayInputStream(zipBytes)).use { zis ->
            while (true) {
                val entry = zis.nextEntry ?: break
                entries[entry.name] = zis.readBytes().toString(Charsets.UTF_8)
                zis.closeEntry()
            }
        }
        assertEquals(assembly.parts.size + 2, entries.size)
        for (part in assembly.parts) {
            val stlKey = "${assembly.type.id}_${part.id}.stl"
            assertTrue("Missing $stlKey in ZIP", stlKey in entries)
            assertTrue("Empty STL $stlKey", entries[stlKey]!!.contains("endsolid"))
        }
        val jsonKey = "${assembly.type.id}.mortise.json"
        assertTrue("Missing $jsonKey in ZIP", jsonKey in entries)
        val parsed = MortiseExporter.parseBlueprintCore(entries[jsonKey]!!)
        assertNotNull(parsed)
        assertEquals(JointType.SONG_DOUGONG, parsed!!.first)
        assertEquals(42f, parsed.second.beamWidthMm, 0.01f)
        assertTrue("Missing README_PRINT.txt", "README_PRINT.txt" in entries)
    }

    @Test
    fun `40 studio store blocks extracting the final base timber once challenge is solved`() {
        com.bykite.mortisespace.state.MortiseStudioStore.selectJoint(JointType.WEDGED_SCARF)
        com.bykite.mortisespace.state.MortiseStudioStore.executeNextSolverStep()
        com.bykite.mortisespace.state.MortiseStudioStore.executeNextSolverStep()
        val solvedState = com.bykite.mortisespace.state.MortiseStudioStore.state.value
        assertTrue("Wedged scarf must be solved after 2 steps", solvedState.challengeSolved)
        assertEquals(2, solvedState.removedParts.size)

        // Attempting to pull the remaining base timber after solve must be rejected
        com.bykite.mortisespace.state.MortiseStudioStore.attemptPull("right_beam", PullAxis.POS_X)
        val afterExtraPull = com.bykite.mortisespace.state.MortiseStudioStore.state.value
        assertEquals("Removed count must never exceed parts.size - 1", 2, afterExtraPull.removedParts.size)
        assertTrue(afterExtraPull.challengeSolved)
    }
}
