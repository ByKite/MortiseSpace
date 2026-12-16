package com.bykite.mortisespace.mortisecore

import com.bykite.mortisespace.render.timberSurface
import org.junit.Assert.*
import org.junit.Test

class TimberSurfaceTest {
    @Test fun allSevenJointsFollowGrainOnMovingSections() {
        for (type in JointType.entries) {
            val assembly = MortiseJointFactory.generate(type)
            var count = 0
            for (axis in SliceAxis.entries) for (pos in listOf(.26f, .5f, .73f)) {
                for (cut in SectionAnalyzer.sliceAssembly(assembly, axis, pos).parts) {
                    val cap = cut.capMesh ?: continue
                    val part = assembly.partById(cut.partId)!!
                    val surface = timberSurface(part, cap, false)
                    val end = part.grainAxis.name == axis.name
                    for (i in 0 until surface.vertexCount) {
                        val row = surface.uvs[2*i + 1]
                        assertTrue("$type / $axis / $row", if (end) row in .75f..1f else row in 0f..0.75f)
                        count++
                    }
                }
            }
            assertTrue(count > 0)
        }
    }

    @Test fun handlesKeepTheirSurfaceWhenTheShoulderTurnsTransparent() {
        for (width in listOf(36f, 42f, 48f)) {
            val joint = MortiseJointFactory.generate(JointType.ZONGJIAO_CORNER, JointParams(beamWidthMm = width))
            for (part in joint.parts) {
                lateinit var handle: PartMesh
                val jointFace = timberSurface(part, part.mesh, true) { handle = it }
                assertTrue(handle.triangleCount > 0 && jointFace.triangleCount > 0)
                assertSame(jointFace.positions, handle.positions)
                assertEquals(handle.vertexCount, (jointFace.indices + handle.indices).toSet().size)
                assertTrue(handle.indices.toSet().intersect(jointFace.indices.toSet()).isEmpty())
            }
        }
    }

    @Test fun bevelIsVisualOnlyAndEndFacesUseTheirOwnAtlasRegion() {
        for (part in MortiseJointFactory.generate(JointType.ZONGJIAO_CORNER).parts) {
            val original = part.mesh.positions.copyOf()
            val surface = timberSurface(part, part.mesh, roundEdges = true)
            assertArrayEquals(original, part.mesh.positions, 0f)
            assertTrue(surface.triangleCount > part.mesh.triangleCount)
            assertTrue(surface.positions.all { it.isFinite() })
            val rows = surface.uvs.filterIndexed { i, _ -> i % 2 == 1 }
            assertTrue(rows.all { it in 0.01f..0.74f || it in 0.76f..0.99f })
            assertTrue(rows.any { it > .76f } && rows.any { it < .74f })
            assertTrue(surface.indices.all { it in 0 until surface.vertexCount })
        }
    }
}
