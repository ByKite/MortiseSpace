package com.bykite.mortisespace.mortisecore

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin
import kotlin.math.tan

/**
 * Simplified educational cross-section evaluator (教学简化模型).
 * Computes nominal neck shear area, shoulder/cheek bearing area, and intuitive geometric
 * retention ratios from active parameters. Explicitly NOT finite-element analysis (FEA).
 */
object MechanicsEvaluator {

    const val MODEL_TAG = "教学简化模型"
    const val DISCLAIMER_ZH = "教学简化模型（基于名义颈部截面与承压几何比值估算，非有限元 FEA 仿真）"

    fun evaluate(assembly: MortiseAssembly): MechanicsEvaluation {
        val p = assembly.params
        val w = p.beamWidthMm
        val tol = p.toleranceMm
        val nominalArea = w * w

        val neckArea: Float
        val bearingArea: Float
        val tensileScore: Float
        val advisory: String

        when (assembly.type) {
            JointType.STRAIGHT_TENON -> {
                val tenonH = (w * 0.60f - tol * 2f).coerceAtLeast(3f)
                val tenonT = (w * 0.36f - tol * 2f).coerceAtLeast(3f)
                neckArea = tenonH * tenonT
                bearingArea = (nominalArea - neckArea).coerceAtLeast(0f) + tenonH * (w * p.tenonLengthRatio) * 0.5f
                val depthBonus = ((p.tenonLengthRatio - 0.45f) / 0.70f).coerceIn(0f, 1f) * 0.14f
                val tolPenalty = (tol / 0.60f) * 0.10f
                tensileScore = (0.24f + depthBonus - tolPenalty).coerceIn(0.12f, 0.42f)
                advisory = when {
                    p.tenonLengthRatio < 0.60f -> "榫长偏短，抗弯支撑臂不足，建议调至 0.75× 以上。"
                    tol > 0.42f -> "打印公差偏大，直榫靠摩擦与胶合固位，建议 0.15–0.25mm。"
                    else -> "双肩承压均衡；直榫无几何倒钩，抗拉主要依赖配合紧度。"
                }
            }

            JointType.DOVETAIL -> {
                val boardB = w * 1.65f
                val effectiveH = (w * 0.76f - tol).coerceAtLeast(4f)
                val neckWidth = (boardB * 0.34f - tol * 2f).coerceAtLeast(4f)
                val effAngleDeg = assembly.effectiveDovetailAngleDeg
                val angleRad = effAngleDeg * (PI / 180.0)
                val tenonLen = w * (0.62f + 0.38f * ((p.tenonLengthRatio - 0.45f) / 0.70f).coerceIn(0f, 1f))
                neckArea = neckWidth * effectiveH
                val cheekLength = tenonLen / kotlin.math.cos(angleRad).toFloat()
                bearingArea = cheekLength * effectiveH * 2f
                val angleFactor = (sin(angleRad).toFloat() / sin(18.0 * PI / 180.0).toFloat()).coerceIn(0.35f, 1.15f)
                val cheekWallMargin = (boardB * 0.5f - (boardB * 0.17f + tenonLen * tan(angleRad).toFloat())) / (boardB * 0.5f)
                val wallPenalty = if (cheekWallMargin < 0.22f) (0.22f - cheekWallMargin) * 0.8f else 0f
                tensileScore = (0.58f + 0.30f * angleFactor - wallPenalty - (tol / 0.60f) * 0.08f).coerceIn(0.45f, 0.92f)
                advisory = when {
                    abs(effAngleDeg - p.dovetailAngleDeg) > 0.2f ->
                        "卯壁最小安全厚度已将实成斜面限幅至 ${String.format(java.util.Locale.US, "%.1f", effAngleDeg)}°。"
                    effAngleDeg > 20f -> "燕尾倾角较大，两侧卯壁相对变薄，传统木作多取 10°–16°。"
                    effAngleDeg < 9f -> "倾角偏缓，斜面自锁楔紧效果减弱，可适当增大倾角。"
                    else -> "斜面自锁区饱满，沿水平拉拔方向由双侧斜壁几何锁止。"
                }
            }

            JointType.CROSS_HALF_LAP -> {
                val shift = abs(((p.tenonLengthRatio - 0.85f) * 0.30f).coerceIn(-0.12f, 0.12f)) * w
                val minRemainH = (w * 0.5f - shift - tol * 0.5f).coerceAtLeast(3f)
                neckArea = w * minRemainH
                bearingArea = w * w + 2f * w * (w * 0.5f - tol)
                tensileScore = (0.52f - shift / w * 0.45f - (tol / 0.60f) * 0.08f).coerceIn(0.35f, 0.68f)
                advisory = when {
                    shift > w * 0.07f -> "上下半槽深度不均，较薄一侧颈部抗剪截面偏弱。"
                    else -> "上下各半互嵌，正交四向均由槽肩限位，仅垂向可脱离。"
                }
            }

            JointType.ZONGJIAO_CORNER -> {
                val sub = w / 3f
                val effectiveSub = (sub - tol).coerceAtLeast(2.5f)
                neckArea = effectiveSub * effectiveSub * 2f
                bearingArea = sub * sub * 8f
                val tolPenalty = (tol / 0.60f) * 0.09f
                tensileScore = (0.86f - tolPenalty).coerceIn(0.72f, 0.92f)
                advisory = when {
                    tol > 0.42f -> "三向咬合接触面多，公差超过 0.40mm 会累积角部微晃。"
                    else -> "三向暗榫互为锁扣，角部立柱与横枨全六向锁定，结构稳固度高。"
                }
            }

            JointType.LUBAN_LOCK_6 -> {
                val barW = w * 0.68f
                val unit = barW * 0.5f
                val spine = (unit - tol).coerceAtLeast(2.0f)
                neckArea = spine * spine * 1.6f
                bearingArea = unit * unit * 12f
                val tolPenalty = (tol / 0.60f) * 0.12f
                tensileScore = (0.91f - tolPenalty).coerceIn(0.74f, 0.95f)
                advisory = when {
                    tol < 0.08f -> "六柱接触面多达十余处，3D 打印实体建议预留 0.18–0.25mm 间隙。"
                    tol > 0.45f -> "间隙较大利于顺滑拆装教学，但整体紧实阻尼降低。"
                    else -> "五根木柱互相掣肘全六向锁定，仅黄铜钥匙柱承担末级限位。"
                }
            }

            JointType.WEDGED_SCARF -> {
                val tenonThick = (w * 0.36f - tol * 2f).coerceAtLeast(3f)
                val effectiveCheekH = (w * 0.36f - tol * 2f).coerceAtLeast(3f)
                neckArea = tenonThick * effectiveCheekH * 2f
                val pinArea = (w * 0.32f - tol * 2f).coerceAtLeast(3f) * tenonThick
                bearingArea = pinArea * 2f + w * w * 0.85f
                val tolPenalty = (tol / 0.60f) * 0.08f
                tensileScore = (0.88f - tolPenalty).coerceIn(0.70f, 0.93f)
                advisory = when {
                    tol > 0.42f -> "锁销公差偏大将引起对接微松，建议 0.15–0.25mm。"
                    else -> "黄铜楔钉横穿双颊直接承剪，沿梁轴向具备极强机械抗拉锁止。"
                }
            }

            JointType.SONG_DOUGONG -> {
                val unit = w * 0.56f
                val spine = (unit - tol).coerceAtLeast(3f)
                neckArea = spine * spine * 2.2f
                bearingArea = unit * unit * 9.5f
                val tolPenalty = (tol / 0.60f) * 0.08f
                tensileScore = (0.76f - tolPenalty).coerceIn(0.60f, 0.84f)
                advisory = when {
                    p.tenonLengthRatio > 1.05f -> "出挑臂较长，层叠悬挑杠杆增大，坐斗承压更集中。"
                    else -> "十字斗口与半搭拱臂层层递承，受压自稳，自上而下可逐层检修拆装。"
                }
            }
        }

        val shearRatio = (neckArea / nominalArea).coerceIn(0.08f, 1.0f)
        val fitQuality = when {
            tol <= 0.05f -> "紧配 / 零间隙（适合展示或手工修配）"
            tol <= 0.28f -> "推荐 3D 打印阻尼配合（${format2(tol)} mm）"
            tol <= 0.45f -> "宽松顺滑配合（${format2(tol)} mm）"
            else -> "大间隙教学拆装配合（${format2(tol)} mm）"
        }

        return MechanicsEvaluation(
            modelTag = MODEL_TAG,
            disclaimerZh = DISCLAIMER_ZH,
            nominalSectionAreaMm2 = nominalArea,
            criticalNeckAreaMm2 = neckArea,
            bearingAreaMm2 = bearingArea,
            shearSectionRatio = shearRatio,
            tensileRetentionScore = tensileScore,
            fitQualityZh = fitQuality,
            craftAdvisoryZh = advisory,
        )
    }

    private fun format2(value: Float): String = String.format(java.util.Locale.US, "%.2f", value)
}
