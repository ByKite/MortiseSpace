package com.bykite.mortisespace.render

import com.bykite.mortisespace.mortisecore.*
import kotlin.math.abs

// Display mesh only. Use the uncut blank's frame so moving a section never slides the grain.
internal fun timberSurface(part: MortisePart, mesh: PartMesh, roundEdges: Boolean, outer: ((PartMesh) -> Unit)? = null): PartMesh {
    val box = part.mesh.boundsMm
    val c = box.center
    val grain = when (part.grainAxis) {
        GrainAxis.X -> Vec3f(1f, 0f, 0f)
        GrainAxis.Y -> Vec3f(0f, 1f, 0f)
        GrainAxis.Z -> Vec3f(0f, 0f, 1f)
    }
    val endSpan = maxOf(62f, 1.25f * when (part.grainAxis) {
        GrainAxis.X -> maxOf(box.sizeY, box.sizeZ)
        GrainAxis.Y -> maxOf(box.sizeX, box.sizeZ)
        GrainAxis.Z -> maxOf(box.sizeX, box.sizeY)
    })
    val offset = (part.id.hashCode() and 255) / 256f
    val uvs = FloatArray(mesh.vertexCount * 2)
    fun vector(a: FloatArray, i: Int) = Vec3f(a[3*i], a[3*i+1], a[3*i+2])
    for (i in 0 until mesh.vertexCount) {
        val p = vector(mesh.positions, i) - c
        val n = vector(mesh.normals, i)
        val end = abs(n.dot(grain)) > 0.707f
        if (end) {
            uvs[2*i] = .5f + (if (grain.x == 1f) p.y else p.x) / endSpan
            uvs[2*i+1] = .875f + (if (grain.z == 1f) p.y else p.z) * .25f / endSpan
        } else {
            val tangent = grain.cross(n).normalized()
            val run = maxOf(135f, tangent.let { abs(it.x)*box.sizeX + abs(it.y)*box.sizeY + abs(it.z)*box.sizeZ } * 1.24f)
            uvs[2*i] = p.dot(grain) / 182f + offset
            uvs[2*i+1] = .375f + p.dot(tangent) * .75f / run + (offset - .5f) * .085f
        }
    }
    if (!roundEdges) return PartMesh(mesh.positions, mesh.normals, uvs, mesh.indices, mesh.boundsMm, mesh.uv1)

    // Split at the six inset planes before projecting the outermost band onto a rounded box.
    val radius = .62f
    val h = box.halfExtent - Vec3f(radius, radius, radius)
    val planes = listOf(Vec3f(1f,0f,0f), Vec3f(0f,1f,0f), Vec3f(0f,0f,1f))
    // The three trial pieces point away from the joint. Separate the exposed handles
    // at a common shoulder plane to keep them opaque during inspection.
    val outward = if (part.grainAxis == GrainAxis.Y) grain * -1f else grain
    val length = outward.dot(box.halfExtent).let { abs(it) } * 2f
    val cut = length * .5f - minOf(box.sizeX, box.sizeY, box.sizeZ) * 1.48f
    val cuts = planes.flatMap { listOf(it to it.dot(h), it to -it.dot(h)) } +
        if (outer == null) emptyList() else listOf(outward to cut)
    val handle = ArrayList<Int>()
    data class V(val p: Vec3f, val u: Float, val v: Float, val ao: Float)
    val pos = ArrayList<Float>()
    val norms = ArrayList<Float>()
    val uv = ArrayList<Float>()
    val ao = ArrayList<Float>()
    val idx = ArrayList<Int>()
    for (t in mesh.indices.indices step 3) {
        val n = vector(mesh.normals, mesh.indices[t])
        var faces = listOf((t..t+2).map {
            val i = mesh.indices[it]
            V(vector(mesh.positions,i) - c, uvs[2*i], uvs[2*i+1], mesh.uv1[2*i])
        })
        for ((axis, edge) in cuts) {
            faces = faces.flatMap { face ->
                if (face.none { it.p.dot(axis) < edge } || face.none { it.p.dot(axis) > edge }) return@flatMap listOf(face)
                val low = ArrayList<V>()
                val high = ArrayList<V>()
                var a = face.last()
                for (b in face) {
                    val da = a.p.dot(axis) - edge
                    val db = b.p.dot(axis) - edge
                    if (da * db < 0f) {
                        val f = da / (da - db)
                        val mid = V(a.p + (b.p - a.p)*f, a.u+(b.u-a.u)*f, a.v+(b.v-a.v)*f, a.ao+(b.ao-a.ao)*f)
                        low.add(mid)
                        high.add(mid)
                    }
                    if (db <= 0) low.add(b)
                    if (db >= 0) high.add(b)
                    a = b
                }
                listOf(low, high)
            }
        }
        for (face in faces) {
            val base = pos.size/3
            for (v in face) {
                val p = v.p
                val q = Vec3f(p.x.coerceIn(-h.x,h.x), p.y.coerceIn(-h.y,h.y), p.z.coerceIn(-h.z,h.z))
                val delta = p - q
                val corner = delta.length() > radius + .0001f
                val normal = if (corner) delta.normalized() else n
                val out = c + if (corner) q + normal*radius else p
                pos.add(out.x); pos.add(out.y); pos.add(out.z)
                norms.add(normal.x); norms.add(normal.y); norms.add(normal.z)
                uv.add(v.u); uv.add(v.v)
                ao.add(v.ao); ao.add(0f)
            }
            val indices = if (outer != null && face.all { it.p.dot(outward) >= cut - .0001f }) handle else idx
            for (j in 2 until face.size) {
                indices.add(base); indices.add(base+j-1); indices.add(base+j)
            }
        }
    }
    val inner = PartMesh(pos.toFloatArray(), norms.toFloatArray(), uv.toFloatArray(), idx.toIntArray(), box, ao.toFloatArray())
    outer?.invoke(PartMesh(inner.positions, inner.normals, inner.uvs, handle.toIntArray(), box, inner.uv1))
    return inner
}
