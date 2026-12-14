package com.bykite.mortisespace.mortisecore

import kotlin.math.sqrt

enum class JointType(
    val id: String,
    val displayNameZh: String,
    val displayNameEn: String,
    val eraTag: String,
    val craftNote: String,
    val difficultyStars: Int,
) {
    ZONGJIAO_CORNER(
        id = "zongjiao_corner",
        displayNameZh = "三通粽角榫",
        displayNameEn = "Zongjiao Three-Way Corner",
        eraTag = "明式条案 · 角部暗榫",
        craftNote = "三根方材在直角交汇，内部错层暗榫互相咬死；必须先抽出黄铜主锁纵枨，再逐一解锁横枨与立柱。",
        difficultyStars = 4,
    ),
    DOVETAIL(
        id = "dovetail",
        displayNameZh = "半暗燕尾榫",
        displayNameEn = "Half-Blind Dovetail",
        eraTag = "传统箱柜 · 几何自锁",
        craftNote = "梯形榫头与斜壁卯口配合，背面保留暗盖；沿拉拔方向因斜面楔紧自锁，仅能沿唯一垂直轴向滑出。",
        difficultyStars = 2,
    ),
    LUBAN_LOCK_6(
        id = "luban_lock_6",
        displayNameZh = "六柱鲁班锁",
        displayNameEn = "Six-Piece Luban Burr",
        eraTag = "古法机关 · 三轴互锁",
        craftNote = "六根方柱沿 X/Y/Z 三轴正交穿插，五柱互相掣肘锁死，唯有无槽黄铜钥匙柱可率先抽出，随后逐级解扣。",
        difficultyStars = 5,
    ),
    WEDGED_SCARF(
        id = "wedged_scarf",
        displayNameZh = "楔钉榫",
        displayNameEn = "Pinned Keyed Scarf Joint",
        eraTag = "明清长材 · 穿销对接",
        craftNote = "两根长材暗榫套合，再以拉丝黄铜锁销横穿锁死全六向自由度；须先拔出黄铜销钉，方能沿轴向拉开两梁。",
        difficultyStars = 3,
    ),
    SONG_DOUGONG(
        id = "song_dougong",
        displayNameZh = "宋式微缩斗拱",
        displayNameEn = "Song Miniature Dougong",
        eraTag = "营造法式 · 一斗三升",
        craftNote = "由坐斗、泥道拱、华拱与左右黄铜散斗层叠咬合；泥道拱被华拱与散斗压锁于十字斗口，须自上而下逐层卸装。",
        difficultyStars = 4,
    ),
    CROSS_HALF_LAP(
        id = "cross_half_lap",
        displayNameZh = "十字穿榫",
        displayNameEn = "Cross Half-Lap",
        eraTag = "棂格案架 · 正交平齐",
        craftNote = "两根梁木中段各剔去互补槽口，平齐正交叠合；四向水平限位，仅能沿垂向唯一拔出。",
        difficultyStars = 1,
    ),
    STRAIGHT_TENON(
        id = "straight_tenon",
        displayNameZh = "直榫",
        displayNameEn = "Straight Mortise & Tenon",
        eraTag = "木作之母 · 方榫入卯",
        craftNote = "最经典的丁字承力节点，方榫直入立柱方卯并靠双肩抵紧；可直观对比榫长、截面与公差对承剪的影响。",
        difficultyStars = 1,
    ),
}

enum class WoodSpecies(
    val id: String,
    val displayNameZh: String,
    val baseHex: String,
) {
    BLACK_WALNUT("black_walnut", "黑胡桃木", "#4A3122"),
    ROSEWOOD("rosewood", "花梨木", "#9C4A2B"),
    MAPLE("maple", "枫木", "#D6B78D"),
    BRUSHED_BRASS("brushed_brass", "拉丝黄铜", "#D4AE5A"),
}

enum class PullAxis(
    val dx: Int,
    val dy: Int,
    val dz: Int,
    val code: String,
    val labelZh: String,
) {
    POS_X(1, 0, 0, "+X", "向右 (+X)"),
    NEG_X(-1, 0, 0, "-X", "向左 (-X)"),
    POS_Y(0, 1, 0, "+Y", "向上 (+Y)"),
    NEG_Y(0, -1, 0, "-Y", "向下 (-Y)"),
    POS_Z(0, 0, 1, "+Z", "向前 (+Z)"),
    NEG_Z(0, 0, -1, "-Z", "向后 (-Z)");

    fun toVec3f(): Vec3f = Vec3f(dx.toFloat(), dy.toFloat(), dz.toFloat())

    fun opposite(): PullAxis = when (this) {
        POS_X -> NEG_X
        NEG_X -> POS_X
        POS_Y -> NEG_Y
        NEG_Y -> POS_Y
        POS_Z -> NEG_Z
        NEG_Z -> POS_Z
    }
}

enum class GrainAxis { X, Y, Z }

data class Vec2f(val u: Float, val v: Float)

data class Vec3f(val x: Float, val y: Float, val z: Float) {
    operator fun plus(o: Vec3f): Vec3f = Vec3f(x + o.x, y + o.y, z + o.z)
    operator fun minus(o: Vec3f): Vec3f = Vec3f(x - o.x, y - o.y, z - o.z)
    operator fun times(s: Float): Vec3f = Vec3f(x * s, y * s, z * s)
    operator fun unaryMinus(): Vec3f = Vec3f(-x, -y, -z)

    fun dot(o: Vec3f): Float = x * o.x + y * o.y + z * o.z

    fun cross(o: Vec3f): Vec3f = Vec3f(
        y * o.z - z * o.y,
        z * o.x - x * o.z,
        x * o.y - y * o.x,
    )

    fun lengthSquared(): Float = x * x + y * y + z * z

    fun length(): Float = sqrt(lengthSquared())

    fun normalized(): Vec3f {
        val len = length()
        return if (len > 1e-7f) Vec3f(x / len, y / len, z / len) else Vec3f(0f, 0f, 0f)
    }

    fun isFinite(): Boolean = x.isFinite() && y.isFinite() && z.isFinite()

    companion object {
        val ZERO = Vec3f(0f, 0f, 0f)
    }
}

data class Aabb3f(
    val minX: Float,
    val minY: Float,
    val minZ: Float,
    val maxX: Float,
    val maxY: Float,
    val maxZ: Float,
) {
    val sizeX: Float get() = (maxX - minX).coerceAtLeast(0f)
    val sizeY: Float get() = (maxY - minY).coerceAtLeast(0f)
    val sizeZ: Float get() = (maxZ - minZ).coerceAtLeast(0f)
    val center: Vec3f get() = Vec3f((minX + maxX) * 0.5f, (minY + maxY) * 0.5f, (minZ + maxZ) * 0.5f)
    val halfExtent: Vec3f get() = Vec3f(sizeX * 0.5f, sizeY * 0.5f, sizeZ * 0.5f)

    fun translated(delta: Vec3f): Aabb3f = Aabb3f(
        minX + delta.x,
        minY + delta.y,
        minZ + delta.z,
        maxX + delta.x,
        maxY + delta.y,
        maxZ + delta.z,
    )

    fun union(other: Aabb3f): Aabb3f = Aabb3f(
        minOf(minX, other.minX),
        minOf(minY, other.minY),
        minOf(minZ, other.minZ),
        maxOf(maxX, other.maxX),
        maxOf(maxY, other.maxY),
        maxOf(maxZ, other.maxZ),
    )

    fun intersection(other: Aabb3f): Aabb3f? {
        val ix0 = maxOf(minX, other.minX)
        val iy0 = maxOf(minY, other.minY)
        val iz0 = maxOf(minZ, other.minZ)
        val ix1 = minOf(maxX, other.maxX)
        val iy1 = minOf(maxY, other.maxY)
        val iz1 = minOf(maxZ, other.maxZ)
        return if (ix0 <= ix1 + 1e-3f && iy0 <= iy1 + 1e-3f && iz0 <= iz1 + 1e-3f) {
            Aabb3f(
                minOf(ix0, ix1),
                minOf(iy0, iy1),
                minOf(iz0, iz1),
                maxOf(ix0, ix1),
                maxOf(iy0, iy1),
                maxOf(iz0, iz1),
            )
        } else {
            null
        }
    }

    companion object {
        fun fromPoints(points: List<Vec3f>): Aabb3f {
            require(points.isNotEmpty()) { "Cannot create Aabb3f from empty points" }
            var minX = Float.POSITIVE_INFINITY
            var minY = Float.POSITIVE_INFINITY
            var minZ = Float.POSITIVE_INFINITY
            var maxX = Float.NEGATIVE_INFINITY
            var maxY = Float.NEGATIVE_INFINITY
            var maxZ = Float.NEGATIVE_INFINITY
            for (p in points) {
                if (p.x < minX) minX = p.x
                if (p.y < minY) minY = p.y
                if (p.z < minZ) minZ = p.z
                if (p.x > maxX) maxX = p.x
                if (p.y > maxY) maxY = p.y
                if (p.z > maxZ) maxZ = p.z
            }
            return Aabb3f(minX, minY, minZ, maxX, maxY, maxZ)
        }
    }
}

data class JointParams(
    val beamWidthMm: Float = 36f,
    val tenonLengthRatio: Float = 0.85f,
    val dovetailAngleDeg: Float = 14f,
    val toleranceMm: Float = 0.20f,
) {
    fun validated(): JointParams = JointParams(
        beamWidthMm = beamWidthMm.coerceIn(MIN_BEAM_WIDTH_MM, MAX_BEAM_WIDTH_MM),
        tenonLengthRatio = tenonLengthRatio.coerceIn(MIN_TENON_RATIO, MAX_TENON_RATIO),
        dovetailAngleDeg = dovetailAngleDeg.coerceIn(MIN_DOVETAIL_DEG, MAX_DOVETAIL_DEG),
        toleranceMm = toleranceMm.coerceIn(MIN_TOLERANCE_MM, MAX_TOLERANCE_MM),
    )

    companion object {
        const val MIN_BEAM_WIDTH_MM = 20f
        const val MAX_BEAM_WIDTH_MM = 60f
        const val MIN_TENON_RATIO = 0.45f
        const val MAX_TENON_RATIO = 1.15f
        const val MIN_DOVETAIL_DEG = 6f
        const val MAX_DOVETAIL_DEG = 24f
        const val MIN_TOLERANCE_MM = 0.0f
        const val MAX_TOLERANCE_MM = 0.60f
    }
}

data class ConvexPolyhedron(
    val vertices: List<Vec3f>,
    val faceNormals: List<Vec3f>,
    val edgeDirs: List<Vec3f>,
    val aabb: Aabb3f,
    val isAxisAlignedBox: Boolean = false,
) {
    fun translated(delta: Vec3f): ConvexPolyhedron = ConvexPolyhedron(
        vertices = vertices.map { it + delta },
        faceNormals = faceNormals,
        edgeDirs = edgeDirs,
        aabb = aabb.translated(delta),
        isAxisAlignedBox = isAxisAlignedBox,
    )

    companion object {
        private val AXIS_NORMALS = listOf(
            Vec3f(1f, 0f, 0f),
            Vec3f(0f, 1f, 0f),
            Vec3f(0f, 0f, 1f),
        )

        fun fromAabb(box: Aabb3f): ConvexPolyhedron {
            val verts = listOf(
                Vec3f(box.minX, box.minY, box.minZ),
                Vec3f(box.maxX, box.minY, box.minZ),
                Vec3f(box.maxX, box.maxY, box.minZ),
                Vec3f(box.minX, box.maxY, box.minZ),
                Vec3f(box.minX, box.minY, box.maxZ),
                Vec3f(box.maxX, box.minY, box.maxZ),
                Vec3f(box.maxX, box.maxY, box.maxZ),
                Vec3f(box.minX, box.maxY, box.maxZ),
            )
            return ConvexPolyhedron(
                vertices = verts,
                faceNormals = AXIS_NORMALS,
                edgeDirs = AXIS_NORMALS,
                aabb = box,
                isAxisAlignedBox = true,
            )
        }

        fun fromExtrudedQuadZ(
            quadCcwXY: List<Vec2f>,
            zMin: Float,
            zMax: Float,
        ): ConvexPolyhedron {
            require(quadCcwXY.size >= 3)
            val verts = ArrayList<Vec3f>(quadCcwXY.size * 2)
            for (p in quadCcwXY) verts.add(Vec3f(p.u, p.v, zMin))
            for (p in quadCcwXY) verts.add(Vec3f(p.u, p.v, zMax))

            val normals = ArrayList<Vec3f>(quadCcwXY.size + 1)
            val edges = ArrayList<Vec3f>(quadCcwXY.size + 1)
            normals.add(Vec3f(0f, 0f, 1f))
            edges.add(Vec3f(0f, 0f, 1f))

            for (i in quadCcwXY.indices) {
                val a = quadCcwXY[i]
                val b = quadCcwXY[(i + 1) % quadCcwXY.size]
                val edge = Vec3f(b.u - a.u, b.v - a.v, 0f).normalized()
                if (edge.lengthSquared() > 1e-6f) {
                    val normal = Vec3f(edge.y, -edge.x, 0f).normalized()
                    addUniqueDirection(normals, normal)
                    addUniqueDirection(edges, edge)
                }
            }
            return ConvexPolyhedron(
                vertices = verts,
                faceNormals = normals,
                edgeDirs = edges,
                aabb = Aabb3f.fromPoints(verts),
                isAxisAlignedBox = false,
            )
        }

        private fun addUniqueDirection(target: MutableList<Vec3f>, candidate: Vec3f) {
            if (candidate.lengthSquared() < 1e-6f) return
            for (existing in target) {
                val d = existing.dot(candidate)
                if (d > 0.9995f || d < -0.9995f) return
            }
            target.add(candidate)
        }
    }
}

class PartMesh(
    val positions: FloatArray,
    val normals: FloatArray,
    val uvs: FloatArray,
    val indices: IntArray,
    val boundsMm: Aabb3f,
    val uv1: FloatArray = FloatArray(positions.size / 3 * 2) { i -> if (i % 2 == 0) 1f else 0f },
) {
    val vertexCount: Int get() = positions.size / 3
    val triangleCount: Int get() = indices.size / 3

    fun translated(delta: Vec3f): PartMesh {
        val shifted = FloatArray(positions.size)
        var i = 0
        while (i < positions.size) {
            shifted[i] = positions[i] + delta.x
            shifted[i + 1] = positions[i + 1] + delta.y
            shifted[i + 2] = positions[i + 2] + delta.z
            i += 3
        }
        return PartMesh(
            positions = shifted,
            normals = normals.copyOf(),
            uvs = uvs.copyOf(),
            indices = indices.copyOf(),
            boundsMm = boundsMm.translated(delta),
            uv1 = uv1.copyOf(),
        )
    }
}

data class MortisePart(
    val id: String,
    val displayNameZh: String,
    val roleZh: String,
    val species: WoodSpecies,
    val grainAxis: GrainAxis,
    val explodeDirection: Vec3f,
    val explodeDistanceMm: Float,
    val mesh: PartMesh,
    val colliders: List<ConvexPolyhedron>,
    val isKeyPart: Boolean = species == WoodSpecies.BRUSHED_BRASS,
) {
    fun translated(delta: Vec3f): MortisePart = copy(
        mesh = mesh.translated(delta),
        colliders = colliders.map { it.translated(delta) },
    )
}

data class MortiseAssembly(
    val type: JointType,
    val params: JointParams,
    val parts: List<MortisePart>,
    val boundsMm: Aabb3f,
    val effectiveDovetailAngleDeg: Float = params.dovetailAngleDeg,
    val minWallThicknessMm: Float = params.beamWidthMm * 0.16f,
) {
    fun partById(id: String): MortisePart? = parts.firstOrNull { it.id == id }
    val totalTriangles: Int get() = parts.sumOf { it.mesh.triangleCount }
    val totalVertices: Int get() = parts.sumOf { it.mesh.vertexCount }
}

data class SweepResult(
    val partId: String,
    val axis: PullAxis,
    val canPullOut: Boolean,
    val blockedByPartId: String? = null,
    val freeTravelMm: Float = 0f,
    val contactRegionMm: Aabb3f? = null,
    val contactCenterMm: Vec3f? = null,
    val contactNormal: Vec3f? = null,
    val contactExtentMm: Vec3f? = null,
    val contactPatch: ContactPatch? = null,
)

enum class ContactKind { FACE, EDGE, POINT }

data class ContactPatch(
    val movingPartId: String,
    val fixedPartId: String,
    val normal: Vec3f,
    val verticesMm: List<Vec3f>,
    val areaMm2: Float,
    val centroidMm: Vec3f,
    val travelMm: Float,
    val kind: ContactKind,
)

data class JointParamSpec(
    val jointType: JointType,
    val supportsBeamWidth: Boolean = true,
    val beamWidthLabelZh: String = "木料截面宽度",
    val supportsTenonRatio: Boolean = true,
    val tenonRatioLabelZh: String = "榫长 / 搭接比例",
    val supportsDovetailAngle: Boolean = false,
    val dovetailAngleLabelZh: String = "燕尾斜面倾角",
    val supportsTolerance: Boolean = true,
    val culturalSourceZh: String = "",
    val structureRuleZh: String = "",
)

object JointSpecs {
    fun specFor(type: JointType): JointParamSpec {
        val (ratio, source, rule) = when (type) {
            JointType.ZONGJIAO_CORNER -> Triple("榫长 / 角部搭接比例", "明式家具粽角榫工艺", "三向暗榫错层互锁，主锁件先行才能解除其余限位。")
            JointType.DOVETAIL -> Triple("燕尾榫长 / 板厚比例", "《鲁班经》及传统箱柜燕尾工艺", "斜壁形成横向楔锁，沿榫槽轴向方可抽离。")
            JointType.LUBAN_LOCK_6 -> Triple("柱长 / 核心搭接比例", "传统鲁班锁机关榫", "多轴柱体互相占位，钥匙柱先退才能逐级解扣。")
            JointType.WEDGED_SCARF -> Triple("搭接长度 / 梁宽比例", "明清长材楔钉榫工艺", "横销承剪并贯穿双颊，拔销后梁端才可分离。")
            JointType.SONG_DOUGONG -> Triple("出挑长度 / 斗口比例", "《营造法式》斗拱构造", "十字斗口层层承托，覆盖层卸除后下层才释放。")
            JointType.CROSS_HALF_LAP -> Triple("半槽深度 / 梁宽比例", "传统棂格与案架半搭工艺", "互补半槽限制水平滑移，垂向分离解除搭接。")
            JointType.STRAIGHT_TENON -> Triple("榫长 / 入卯深度比例", "《营造法式》及传统方榫工艺", "双肩承压并由榫颈传递剪力，沿榫轴可直线拔出。")
        }
        return JointParamSpec(type, tenonRatioLabelZh = ratio, supportsDovetailAngle = type == JointType.DOVETAIL,
            culturalSourceZh = source, structureRuleZh = rule)
    }
}

data class SolveStep(
    val stepIndex: Int,
    val partId: String,
    val axis: PullAxis,
)

data class MechanicsEvaluation(
    val modelTag: String = "教学简化模型",
    val disclaimerZh: String = "教学简化模型（基于名义颈部截面与承压几何比值估算，非有限元 FEA 仿真）",
    val nominalSectionAreaMm2: Float,
    val criticalNeckAreaMm2: Float,
    val bearingAreaMm2: Float,
    val shearSectionRatio: Float,
    val tensileRetentionScore: Float,
    val fitQualityZh: String,
    val craftAdvisoryZh: String,
)

data class MeshValidationReport(
    val isWatertight: Boolean,
    val hasOutwardNormals: Boolean,
    val signedVolumeMm3: Double,
    val openEdgeCount: Int,
    val nonManifoldEdgeCount: Int,
    val degenerateTriangleCount: Int,
    val allFinite: Boolean,
) {
    val isValidClosedManifold: Boolean
        get() = isWatertight &&
            hasOutwardNormals &&
            signedVolumeMm3 > 1e-3 &&
            openEdgeCount == 0 &&
            nonManifoldEdgeCount == 0 &&
            degenerateTriangleCount == 0 &&
            allFinite
}
