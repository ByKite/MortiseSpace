package com.bykite.mortisespace.mortisecore

import com.bykite.mortisespace.render.stopMesh
import com.bykite.mortisespace.render.timberSurface
import org.junit.Assert.*
import org.junit.Test
import kotlin.math.abs

class CornerFinishTest {
    @Test fun resetReusesOnlyMatchingCornerGeometry() {
        val store = com.bykite.mortisespace.state.MortiseStudioStore
        val initial = store.state.value
        try {
            store.startTrial()
            val first = store.state.value
            assertSame(initial.assembly,first.assembly)
            store.startTrial(limit=18f)
            val next = store.state.value
            assertEquals(first.meshRevision,next.meshRevision)
            assertSame(first.assembly,next.assembly)
            assertEquals(18f,next.trial!!.pose.limit,0f)
            store.startTrial(width=42f)
            assertNotSame(first.assembly,store.state.value.assembly)
            assertTrue(store.state.value.meshRevision > first.meshRevision)
        } finally {
            store.leaveTrial()
        }
    }

    @Test fun visibleStopAndRailsFitEvenAtFullTravel() {
        val half = Vec3f(.51f,.43f,.51f)
        for (width in listOf(36f,42f,48f)) {
            val a = MortiseJointFactory.generate(JointType.ZONGJIAO_CORNER,JointParams(beamWidthMm=width))
            for (yaw in -180..180 step 15) for (pitch in listOf(-45,0,24,70)) {
                val frame = trialFrame(a,18f,yaw.toFloat(),pitch.toFloat(),.008f,half)
                assertTrue(frame.scale in .002f.. .008f)
                val boxes = a.parts.map { part ->
                    val b = part.mesh.boundsMm
                    when(part.id) {
                        "rail_x" -> b.translated(Vec3f(45f,0f,0f))
                        "rail_z" -> b.translated(Vec3f(0f,0f,18f))
                        else -> b
                    }
                } + stopBounds(a.partById("rail_z")!!.mesh.boundsMm,width,18f)
                for (box in boxes) for (point in listOf(box.center-box.halfExtent,box.center+box.halfExtent)) {
                    val y = Math.toRadians(yaw.toDouble())
                    val p = Math.toRadians(pitch.toDouble())
                    val depth = kotlin.math.cos(y)*point.z-kotlin.math.sin(y)*point.x
                    val world = Vec3f((kotlin.math.cos(y)*point.x+kotlin.math.sin(y)*point.z).toFloat(),
                        (kotlin.math.cos(p)*point.y-kotlin.math.sin(p)*depth).toFloat(),
                        (kotlin.math.sin(p)*point.y+kotlin.math.cos(p)*depth).toFloat()) * frame.scale + frame.offset
                    assertTrue(abs(world.x)<=half.x+.0001f && abs(world.y)<=half.y+.0001f && abs(world.z)<=half.z+.0001f)
                }
            }
        }
    }

    @Test fun handlesIncludeFullExposedShoulderButNeverOverlap() {
        for (width in listOf(36f,42f,48f)) {
            val a = MortiseJointFactory.generate(JointType.ZONGJIAO_CORNER, JointParams(beamWidthMm=width))
            val x = a.partById("rail_x")!!.mesh.boundsMm
            val z = a.partById("rail_z")!!.mesh.boundsMm
            val hx = trialHandle("rail_x",a)
            val hz = trialHandle("rail_z",a)
            assertTrue(hx.minX < x.maxX - width*1.55f)
            assertTrue(hz.minZ < z.maxZ - width*1.55f)
            assertTrue(hx.minX > hz.maxX && hz.minZ > hx.maxZ)
            assertTrue(hx.maxX >= x.maxX && hz.maxZ >= z.maxZ)
            assertTrue(hx.minY < x.minY && hz.maxY > z.maxY)
        }
    }

    @Test fun brassAndInlayHaveConsistentWindingAndTheBackIsTheTrueStop() {
        for (inlay in listOf(false,true)) {
            val mesh = stopMesh(inlay)
            assertTrue(mesh.triangleCount in 12..600)
            assertTrue(mesh.positions.all { it.isFinite() })
            assertTrue(mesh.uvs.all { it in 0f..1f })
            fun v(a: FloatArray,i: Int) = Vec3f(a[i*3],a[i*3+1],a[i*3+2])
            val zs = (0 until mesh.vertexCount).map { v(mesh.positions,it).z }
            assertTrue(zs.min() >= 0f && zs.max() <= 6f)
            if (!inlay) assertEquals(0f,zs.min(),0f)
            for (i in mesh.indices.indices step 3) {
                val j = mesh.indices[i]
                val a = v(mesh.positions,j)
                val b = v(mesh.positions,mesh.indices[i+1])
                val c = v(mesh.positions,mesh.indices[i+2])
                assertTrue((b-a).cross(c-a).dot(v(mesh.normals,j)) > 0f)
            }
        }
    }

    @Test fun rolledEdgesHaveIntermediateNormalsOnAllThreeWoods() {
        for (part in MortiseJointFactory.generate(JointType.ZONGJIAO_CORNER).parts) {
            val mesh = timberSurface(part,part.mesh,true)
            assertTrue(mesh.normals.any { abs(it) in .25f.. .49f })
            assertEquals(part.mesh.boundsMm,mesh.boundsMm)
        }
    }
}
