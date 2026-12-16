package com.bykite.mortisespace.mortisecore

import com.bykite.mortisespace.render.ContactShade
import com.bykite.mortisespace.render.contactWeight
import org.junit.Assert.*
import org.junit.Test

class ContactShadeTest {
    @Test fun seamFadesAndCannotBleedThroughTheBack() {
        val box = Aabb3f(0f,-5f,-4f,12f,5f,14f)
        val n = Vec3f(0f,0f,1f)
        fun weight(delta: Float) = contactWeight(Vec3f(-delta,0f,0f), n, box)
        assertTrue(weight(.2f)>weight(2f) && weight(2f)>weight(4f))
        assertEquals(0f,weight(9f),0f)
        assertEquals(0f,contactWeight(Vec3f(0f,0f,15f),n,box),0f)
    }

    @Test fun contactGridCostDuringACompletePull() {
        val assembly = MortiseJointFactory.generate(JointType.ZONGJIAO_CORNER)
        val shade = ContactShade(assembly)
        var peak = 0
        var vertices = 0
        val times = LongArray(160)
        repeat(200) { i ->
            val pose = CornerTrial((i%40).toFloat(),12f)
            var count = 0
            val start = System.nanoTime()
            var points = 0
            shade.sample(pose, { _, _ -> points++ }) { _,_,_,_ -> count++ }
            vertices = maxOf(vertices,points)
            if (i>=40) times[i-40] = System.nanoTime()-start
            peak = maxOf(peak,count)
        }
        times.sort()
        println("Contact grid JVM only p50Us=${times[80]/1000} p95Us=${times[151]/1000} maxQuads=$peak maxVertices=$vertices")
        assertTrue(peak in 1..8192)
    }

    @Test fun geometryAndPoseDriveTheShadow() {
        for (width in listOf(36f,42f,48f)) {
            val assembly = MortiseJointFactory.generate(JointType.ZONGJIAO_CORNER, JointParams(beamWidthMm = width))
            val shade = ContactShade(assembly)
            fun weight(pose: CornerTrial): Float {
                var sum = 0f
                var count = 0
                shade.sample(pose, { p,w ->
                    assertTrue(p.isFinite() && w in 0f..1f)
                    count++
                    sum += w
                }) { a,b,c,d ->
                    assertTrue(listOf(a,b,c,d).all { it in 0 until count })
                }
                return sum
            }
            val closed = weight(CornerTrial())
            assertTrue(closed > 0f)
            assertTrue(weight(CornerTrial(45f,18f,18f)) < closed)
            assertEquals(closed,weight(CornerTrial()),0f)
        }
    }
}
