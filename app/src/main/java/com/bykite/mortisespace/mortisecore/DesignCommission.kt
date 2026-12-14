package com.bykite.mortisespace.mortisecore

import java.util.Locale

enum class CommissionId(val id: String, val titleZh: String, val targetJoint: JointType) {
    STRAIGHT_LOAD_LIMIT("commission_straight_limit", "工单①：承剪直榫达标", JointType.STRAIGHT_TENON),
    DOVETAIL_WALL_LOCK("commission_dovetail_wall", "工单②：高锁止厚壁燕尾", JointType.DOVETAIL),
    FDM_FIT_CALIBRATION("commission_fdm_fit", "工单③：FDM 可打印粽角", JointType.ZONGJIAO_CORNER),
}

data class CommissionCheckItem(
    val labelZh: String,
    val passed: Boolean,
    val actualZh: String,
    val targetZh: String,
)

data class DesignCommissionReport(
    val id: CommissionId,
    val briefZh: String,
    val passed: Boolean,
    val checks: List<CommissionCheckItem>,
)

object DesignCommissionEvaluator {

    private const val EPS = 1e-4f

    fun evaluate(commissionId: CommissionId, assembly: MortiseAssembly): DesignCommissionReport {
        val p = assembly.params
        val eval = MechanicsEvaluator.evaluate(assembly)

        return when (commissionId) {
            CommissionId.STRAIGHT_LOAD_LIMIT -> {
                val checks = listOf(
                    CommissionCheckItem(
                        labelZh = "木构类型",
                        passed = assembly.type == JointType.STRAIGHT_TENON,
                        actualZh = assembly.type.displayNameZh,
                        targetZh = JointType.STRAIGHT_TENON.displayNameZh,
                    ),
                    CommissionCheckItem(
                        labelZh = "颈部承剪截面",
                        passed = eval.criticalNeckAreaMm2 >= 360f - EPS,
                        actualZh = "${f0(eval.criticalNeckAreaMm2)} mm²",
                        targetZh = "≥ 360 mm²",
                    ),
                    CommissionCheckItem(
                        labelZh = "木料截面宽度",
                        passed = p.beamWidthMm <= 46f + EPS,
                        actualZh = "${f1(p.beamWidthMm)} mm",
                        targetZh = "≤ 46 mm",
                    ),
                    CommissionCheckItem(
                        labelZh = "榫长比例",
                        passed = p.tenonLengthRatio >= 0.85f - EPS,
                        actualZh = "${f2(p.tenonLengthRatio)}×",
                        targetZh = "≥ 0.85×",
                    ),
                    CommissionCheckItem(
                        labelZh = "打印公差",
                        passed = p.toleranceMm >= 0.15f - EPS && p.toleranceMm <= 0.30f + EPS,
                        actualZh = "${f2(p.toleranceMm)} mm",
                        targetZh = "0.15–0.30 mm",
                    ),
                )
                DesignCommissionReport(
                    id = commissionId,
                    briefZh = "在梁宽 ≤ 46 mm 限制内调优直榫截面与入卯深度，使颈部承剪截面 ≥ 360 mm² 且适配常规打印间隙。",
                    passed = checks.all { it.passed },
                    checks = checks,
                )
            }

            CommissionId.DOVETAIL_WALL_LOCK -> {
                val checks = listOf(
                    CommissionCheckItem(
                        labelZh = "木构类型",
                        passed = assembly.type == JointType.DOVETAIL,
                        actualZh = assembly.type.displayNameZh,
                        targetZh = JointType.DOVETAIL.displayNameZh,
                    ),
                    CommissionCheckItem(
                        labelZh = "实成燕尾倾角",
                        passed = assembly.effectiveDovetailAngleDeg >= 13.5f - EPS,
                        actualZh = "${f1(assembly.effectiveDovetailAngleDeg)}°",
                        targetZh = "≥ 13.5°",
                    ),
                    CommissionCheckItem(
                        labelZh = "最小卯壁厚度",
                        passed = assembly.minWallThicknessMm >= 6.0f - EPS,
                        actualZh = "${f1(assembly.minWallThicknessMm)} mm",
                        targetZh = "≥ 6.0 mm",
                    ),
                    CommissionCheckItem(
                        labelZh = "抗拉锁止系数",
                        passed = eval.tensileRetentionScore >= 0.72f - EPS,
                        actualZh = "${(eval.tensileRetentionScore * 100f).toInt()}%",
                        targetZh = "≥ 72%",
                    ),
                    CommissionCheckItem(
                        labelZh = "打印公差",
                        passed = p.toleranceMm >= 0.15f - EPS && p.toleranceMm <= 0.30f + EPS,
                        actualZh = "${f2(p.toleranceMm)} mm",
                        targetZh = "0.15–0.30 mm",
                    ),
                )
                DesignCommissionReport(
                    id = commissionId,
                    briefZh = "平衡半暗燕尾斜角与剩余卯壁厚度：实成角 ≥ 13.5°、最小卯壁 ≥ 6.0 mm、抗拉系数 ≥ 72%。",
                    passed = checks.all { it.passed },
                    checks = checks,
                )
            }

            CommissionId.FDM_FIT_CALIBRATION -> {
                val overlaps = InterferenceEngine.findInitialOverlaps(assembly)
                val solvable = InterferenceEngine.solveDisassembly(assembly) != null
                val checks = listOf(
                    CommissionCheckItem(
                        labelZh = "木构类型",
                        passed = assembly.type == JointType.ZONGJIAO_CORNER,
                        actualZh = assembly.type.displayNameZh,
                        targetZh = JointType.ZONGJIAO_CORNER.displayNameZh,
                    ),
                    CommissionCheckItem(
                        labelZh = "FDM 打印间隙",
                        passed = p.toleranceMm >= 0.18f - EPS && p.toleranceMm <= 0.28f + EPS,
                        actualZh = "${f2(p.toleranceMm)} mm",
                        targetZh = "0.18–0.28 mm",
                    ),
                    CommissionCheckItem(
                        labelZh = "X 向外廓尺寸",
                        passed = assembly.boundsMm.sizeX <= 125f + EPS,
                        actualZh = "${f1(assembly.boundsMm.sizeX)} mm",
                        targetZh = "≤ 125 mm",
                    ),
                    CommissionCheckItem(
                        labelZh = "初始零穿透校验",
                        passed = overlaps.isEmpty(),
                        actualZh = if (overlaps.isEmpty()) "0 处干涉" else "${overlaps.size} 处穿透",
                        targetZh = "0 处干涉",
                    ),
                    CommissionCheckItem(
                        labelZh = "完整单轴拆解性",
                        passed = solvable,
                        actualZh = if (solvable) "可完整拆解" else "存在死锁",
                        targetZh = "可完整拆解",
                    ),
                )
                DesignCommissionReport(
                    id = commissionId,
                    briefZh = "配置桌面 FDM 打印机友好的三通粽角榫：间隙 0.18–0.28 mm、单向跨度 ≤ 125 mm 且零干涉可拆装。",
                    passed = checks.all { it.passed },
                    checks = checks,
                )
            }
        }
    }

    fun evaluateAll(assembly: MortiseAssembly): List<DesignCommissionReport> =
        CommissionId.entries.map { evaluate(it, assembly) }

    private fun f0(v: Float): String = String.format(Locale.US, "%.0f", v)
    private fun f1(v: Float): String = String.format(Locale.US, "%.1f", v)
    private fun f2(v: Float): String = String.format(Locale.US, "%.2f", v)
}
