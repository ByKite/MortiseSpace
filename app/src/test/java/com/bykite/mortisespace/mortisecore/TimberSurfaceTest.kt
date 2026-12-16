package com.bykite.mortisespace.mortisecore

import com.bykite.mortisespace.render.timberSurface
import org.junit.Assert.*
import org.junit.Test

class TimberSurfaceTest {
    @Test fun adjacentFacesSampleTheSameFibreAtSharedEdges() {
        // Sample the actual factory surface before the sub-mm cosmetic bevel.
        for (part in MortiseJointFactory.generate(JointType.ZONGJIAO_CORNER).parts) {
            val species = if (part.id == "rail_z") WoodSpecies.MAPLE else part.species
            // JVM desktop decoder is available at test runtime only, outside the Android bootclasspath.
            val png = java.io.File("src/main/assets/wood/${species.id}_Diffuse.png")
            val atlas = Class.forName("javax.imageio.ImageIO").getMethod("read", java.io.File::class.java).invoke(null, png)
            val pixel = atlas.javaClass.getMethod("getRGB", Integer.TYPE, Integer.TYPE)
            val surface = timberSurface(part,part.mesh,false)
            val groups = (0 until surface.vertexCount).groupBy {
                Vec3f(surface.positions[it*3],surface.positions[it*3+1],surface.positions[it*3+2])
            }
            fun color(i: Int): Int {
                val x = (surface.uvs[2*i]*1536).toInt()
                val y = 1535-(surface.uvs[2*i+1]*1536).toInt()
                return pixel.invoke(atlas,x,y) as Int
            }
            var error = 0L
            var pairs = 0
            for (ids in groups.values) {
                val end = ids.firstOrNull { surface.uvs[2*it+1] > .75f } ?: continue
                for (side in ids.filter { surface.uvs[2*it+1] < .75f }) {
                    for (shift in listOf(0,8,16)) {
                        error += kotlin.math.abs(((color(side) shr shift) and 255)-((color(end) shr shift) and 255))
                    }
                    pairs++
                }
            }
            val mean = error.toDouble() / (3*pairs)
            println("${part.id} shared end/side UV pairs=$pairs channelMAE=$mean")
            assertTrue(pairs>=8 && mean<10)
        }
    }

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
            assertTrue(rows.all { it in .004f..0.746f || it in .754f..0.996f })
            assertTrue(rows.any { it > .76f } && rows.any { it < .74f })
            assertTrue(surface.indices.all { it in 0 until surface.vertexCount })
        }
    }
}
