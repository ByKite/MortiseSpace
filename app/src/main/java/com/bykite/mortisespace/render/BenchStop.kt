package com.bykite.mortisespace.render

import com.bykite.mortisespace.mortisecore.*
import kotlin.math.cos
import kotlin.math.sin

// The rear face is z=0 in the stop frame. Only X/Y scale with the beam width.
internal fun stopMesh(inlay: Boolean): PartMesh {
    val pos = ArrayList<Float>()
    val norms = ArrayList<Float>()
    val uv = ArrayList<Float>()
    val idx = ArrayList<Int>()
    fun triangle(a: Vec3f, b: Vec3f, c: Vec3f) {
        val n = (b-a).cross(c-a).normalized()
        for (v in listOf(a,b,c)) {
            idx.add(idx.size)
            pos.add(v.x); pos.add(v.y); pos.add(v.z)
            norms.add(n.x); norms.add(n.y); norms.add(n.z)
            // Sample a single longitudinal walnut cut, including around the chamfer.
            uv.add(.25f + v.x*.009f); uv.add(.094f + v.y*.007f)
        }
    }
    fun plate(cx: Float, w: Float, h: Float, r: Float, z0: Float, z1: Float, bevel: Float) {
        fun outline(z: Float,d: Float) = List(20) { i ->
            val t = (i/5 + (i%5)/4.0)*Math.PI/2
            val x = if (i/5 in 1..2) r-w else w-r
            val y = if (i/5 < 2) h-r else r-h
            Vec3f(cx+x+(r-d)*cos(t).toFloat(), y+(r-d)*sin(t).toFloat(), z)
        }
        val base = outline(z0,0f)
        val side = outline(z1-bevel,0f)
        val front = outline(z1,bevel)
        for (i in base.indices) {
            val j = (i+1)%base.size
            triangle(Vec3f(cx,0f,z0),base[j],base[i])
            triangle(Vec3f(cx,0f,z1),front[i],front[j])
            fun strip(a: List<Vec3f>, b: List<Vec3f>) {
                triangle(a[i],a[j],b[j])
                triangle(a[i],b[j],b[i])
            }
            strip(base,side)
            strip(side,front)
        }
    }
    if (inlay) {
        plate(0f,20.6f,6.8f,3.2f,4.3f,5.1f,.45f)
    } else {
        plate(0f,24f,10f,5f,0f,4.5f,1.25f)
        for (x in listOf(-15f,15f)) plate(x,1.95f,1.95f,1.9f,4.95f,5.9f,.6f)
    }
    return PartMesh(pos.toFloatArray(),norms.toFloatArray(),uv.toFloatArray(),idx.toIntArray(),
        Aabb3f(-24f,-10f,0f,24f,10f,6f))
}
