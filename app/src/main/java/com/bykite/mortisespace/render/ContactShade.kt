package com.bykite.mortisespace.render

import com.bykite.mortisespace.mortisecore.*
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.sqrt

// Local occlusion term for the axis-aligned corner only. The receiver grid stays on
// the exposed wooden faces, never on a screen-aligned billboard or the room.
internal class ContactShade(val assembly: MortiseAssembly) {
    private class Face(val normal: Vec3f, val cols: Int, val points: Array<Vec3f>) {
        val weights = FloatArray(points.size)
        val indices = IntArray(points.size)
        private val bounds = Aabb3f.fromPoints(listOf(points.first(),points.last()))
        fun near(b: Aabb3f) = b.minX <= bounds.maxX+8 && b.maxX >= bounds.minX-8 &&
            b.minY <= bounds.maxY+8 && b.maxY >= bounds.minY-8 &&
            b.minZ <= bounds.maxZ+8 && b.maxZ >= bounds.minZ-8
    }

    private val faces = assembly.parts.map { part ->
        val mesh = part.mesh
        val box = mesh.boundsMm
        fun read(a: FloatArray, i: Int) = Vec3f(a[i*3], a[i*3+1], a[i*3+2])
        // RectGridPart emits independent CCW quads. Stay inside the display bevel.
        (0 until mesh.vertexCount step 4).mapNotNull { i ->
            val n = read(mesh.normals, i)
            val origin = read(mesh.positions, i)
            val u = read(mesh.positions, i+1) - origin
            val v = read(mesh.positions, i+3) - origin
            if (u.length() < .25f || v.length() < .25f) return@mapNotNull null
            val w = ceil(u.length()/2.4f).toInt()
            val h = ceil(v.length()/2.4f).toInt()
            val points = Array((w+1)*(h+1)) { j ->
                val p = origin + u*((j%(w+1)).toFloat()/w) + v*((j/(w+1)).toFloat()/h)
                fun edge(x: Float, lo: Float, hi: Float, normal: Float) =
                    if (normal != 0f) x + .045f*normal else x.coerceIn(lo+.62f, hi-.62f)
                Vec3f(edge(p.x,box.minX,box.maxX,n.x),edge(p.y,box.minY,box.maxY,n.y),
                    edge(p.z,box.minZ,box.maxZ,n.z))
            }
            Face(n,w+1,points)
        }
    }
    private fun offset(part: MortisePart, pose: CornerTrial) = when (part.id) {
        "rail_x" -> Vec3f(pose.x,0f,0f)
        "rail_z" -> Vec3f(0f,0f,pose.z)
        else -> Vec3f.ZERO
    }

    fun sample(pose: CornerTrial, vertex: (Vec3f, Float) -> Unit, quad: (Int, Int, Int, Int) -> Unit) {
        var count = 0
        val candidates = ArrayList<Aabb3f>()
        val parts = assembly.parts
        val dz = requireNotNull(assembly.partById("rail_z")).mesh.boundsMm
        val z = dz.maxZ + pose.limit
        val w = assembly.params.beamWidthMm
        val stop = Aabb3f(dz.center.x-w*.69f, dz.minY-w*.28f,z,dz.center.x+w*.69f,dz.minY+w*.32f,z+5f)
        for ((index,part) in parts.withIndex()) {
            val delta = offset(part,pose)
            val boxes = buildList {
                for (other in parts) if (other != part) {
                    val rel = offset(other,pose)-delta
                    other.colliders.forEach { add(it.aabb.translated(rel)) }
                }
                add(stop.translated(Vec3f.ZERO-delta))
            }
            for (face in faces[index]) {
                candidates.clear()
                for (box in boxes) if (face.near(box)) candidates.add(box)
                if (candidates.isEmpty()) continue
                val p = face.points
                val shade = face.weights
                for (i in p.indices) {
                    var weight = 0f
                    for (k in candidates.indices) weight = max(weight, contactWeight(p[i],face.normal,candidates[k]))
                    shade[i] = weight
                }
                val indices = face.indices
                indices.fill(-1)
                fun index(k: Int): Int {
                    if (indices[k] < 0) {
                        vertex(p[k]+delta, shade[k])
                        indices[k] = count++
                    }
                    return indices[k]
                }
                for (i in 0 until p.size-face.cols) {
                    if ((i+1)%face.cols == 0) continue
                    val j = i+face.cols
                    if (shade[i]+shade[i+1]+shade[j]+shade[j+1] < .015f) continue
                    quad(index(i),index(i+1),index(j+1),index(j))
                }
            }
        }
    }
}

// Near coplanar gaps get a fine seam. A protruding shoulder casts a wider soft band.
internal fun contactWeight(p: Vec3f,n: Vec3f,b: Aabb3f): Float {
    val dx = max(0f,max(b.minX-p.x,p.x-b.maxX))
    val dy = max(0f,max(b.minY-p.y,p.y-b.maxY))
    val dz = max(0f,max(b.minZ-p.z,p.z-b.maxZ))
    val d2 = dx*dx+dy*dy+dz*dz
    if (d2 >= 64f) return 0f
    val height = when {
        n.x > 0f -> b.maxX-p.x
        n.x < 0f -> p.x-b.minX
        n.y > 0f -> b.maxY-p.y
        n.y < 0f -> p.y-b.minY
        n.z > 0f -> b.maxZ-p.z
        else -> p.z-b.minZ
    }
    if (height < -.25f) return 0f
    val extent = (height*.25f).coerceIn(0f,1f)
    val f = (1f-sqrt(d2)/(2.4f+5.6f*extent)).coerceAtLeast(0f)
    return f*f*(.47f+.53f*extent)
}
