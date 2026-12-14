package com.bykite.mortisespace.ui.panels

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.bykite.mortisespace.mortisecore.JointParams
import com.bykite.mortisespace.state.MortiseStudioStore
import com.bykite.mortisespace.ui.theme.MortisePalette
import com.pico.spatial.ui.design.Slider
import com.pico.spatial.ui.design.Text
import java.util.Locale

/**
 * Right Planar Window (`param_workshop`):
 * Real-time parametric timber sliders, simplified educational cross-section evaluation
 * (explicitly labeled 教学简化模型), and multi-part STL / `.mortise.json` exporter.
 */
@Composable
fun ParamWorkshopWindow(modifier: Modifier = Modifier) {
    val state by MortiseStudioStore.state.collectAsState()
    val context = LocalContext.current
    val scroll = rememberScrollState()
    val params = state.params
    val eval = state.evaluation

    Column(
        modifier = modifier
            .fillMaxSize()
            .clip(RoundedCornerShape(24.dp))
            .background(MortisePalette.ParchmentBg)
            .border(1.5.dp, MortisePalette.BorderStrong, RoundedCornerShape(24.dp))
            .padding(16.dp),
    ) {
        // Header
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Column {
                Text(
                    text = "参数工坊 · 造物与导出",
                    color = MortisePalette.WalnutInk,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold,
                )
                Text(
                    text = "实时重生成封闭流形 · ${state.assembly.totalTriangles} 三角面",
                    color = MortisePalette.WalnutMuted,
                    fontSize = 11.5.sp,
                )
            }
            Box(
                modifier = Modifier
                    .semantics { contentDescription = "btn_reset_params" }
                    .clip(RoundedCornerShape(10.dp))
                    .background(MortisePalette.ParchmentInset)
                    .clickable { MortiseStudioStore.resetParams() }
                    .padding(horizontal = 11.dp, vertical = 6.dp),
            ) {
                Text(
                    text = "恢复默认",
                    color = MortisePalette.WalnutInk,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                )
            }
        }

        Spacer(Modifier.height(10.dp))

        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(scroll),
            verticalArrangement = Arrangement.spacedBy(9.dp),
        ) {
            // Section 1: Parametric sliders + 3 one-tap tolerance presets
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(MortisePalette.ParchmentElevated)
                    .border(1.dp, MortisePalette.BorderWarm, RoundedCornerShape(14.dp))
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                ParamSliderRow(
                    title = "木料截面宽度",
                    valueText = "${String.format(Locale.US, "%.0f", params.beamWidthMm)} mm",
                    value = params.beamWidthMm,
                    range = JointParams.MIN_BEAM_WIDTH_MM..JointParams.MAX_BEAM_WIDTH_MM,
                    semanticId = "slider_beam_width",
                    onChange = { v -> MortiseStudioStore.updateParams { it.copy(beamWidthMm = v) } },
                )

                ParamSliderRow(
                    title = "榫长 / 搭接比例",
                    valueText = "${String.format(Locale.US, "%.2f", params.tenonLengthRatio)}×",
                    value = params.tenonLengthRatio,
                    range = JointParams.MIN_TENON_RATIO..JointParams.MAX_TENON_RATIO,
                    semanticId = "slider_tenon_ratio",
                    onChange = { v -> MortiseStudioStore.updateParams { it.copy(tenonLengthRatio = v) } },
                )

                val reqDeg = params.dovetailAngleDeg
                val effDeg = state.assembly.effectiveDovetailAngleDeg
                val angleLabel = if (
                    state.jointType == com.bykite.mortisespace.mortisecore.JointType.DOVETAIL &&
                    kotlin.math.abs(effDeg - reqDeg) > 0.15f
                ) {
                    "${String.format(Locale.US, "%.1f", reqDeg)}° (实成 ${String.format(Locale.US, "%.1f", effDeg)}°)"
                } else {
                    "${String.format(Locale.US, "%.1f", reqDeg)}°"
                }
                ParamSliderRow(
                    title = "燕尾 / 斜肩倾角",
                    valueText = angleLabel,
                    value = params.dovetailAngleDeg,
                    range = JointParams.MIN_DOVETAIL_DEG..JointParams.MAX_DOVETAIL_DEG,
                    semanticId = "slider_dovetail_angle",
                    onChange = { v -> MortiseStudioStore.updateParams { it.copy(dovetailAngleDeg = v) } },
                )

                ParamSliderRow(
                    title = "3D 打印配合公差",
                    valueText = "${String.format(Locale.US, "%.2f", params.toleranceMm)} mm",
                    value = params.toleranceMm,
                    range = JointParams.MIN_TOLERANCE_MM..JointParams.MAX_TOLERANCE_MM,
                    semanticId = "slider_tolerance",
                    onChange = { v -> MortiseStudioStore.updateParams { it.copy(toleranceMm = v) } },
                )

                // Quick tolerance preset pills
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    val presets = listOf(
                        Triple("紧配 0.00", 0.00f, "preset_tol_00"),
                        Triple("FDM打印 0.20", 0.20f, "preset_tol_20"),
                        Triple("松动教学 0.50", 0.50f, "preset_tol_50"),
                    )
                    for ((label, tolVal, semId) in presets) {
                        val isMatch = kotlin.math.abs(params.toleranceMm - tolVal) < 0.03f
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .semantics { contentDescription = semId }
                                .clip(RoundedCornerShape(8.dp))
                                .background(if (isMatch) MortisePalette.WalnutInk else MortisePalette.ParchmentInset)
                                .clickable { MortiseStudioStore.updateParams { it.copy(toleranceMm = tolVal) } }
                                .padding(vertical = 5.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = label,
                                color = if (isMatch) MortisePalette.ParchmentElevated else MortisePalette.WalnutSecondary,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                    }
                }
            }

            // Section 2: Simplified educational mechanics evaluation (MANDATORY label: 教学简化模型)
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(MortisePalette.ParchmentElevated)
                    .border(1.dp, MortisePalette.BorderWarm, RoundedCornerShape(14.dp))
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "截面力学评估",
                        color = MortisePalette.WalnutInk,
                        fontSize = 14.5.sp,
                        fontWeight = FontWeight.Bold,
                    )
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(MortisePalette.BrassSoft)
                            .border(1.dp, MortisePalette.BrassAccent, RoundedCornerShape(8.dp))
                            .padding(horizontal = 8.dp, vertical = 2.dp),
                    ) {
                        Text(
                            text = eval.modelTag,
                            color = MortisePalette.WalnutInk,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                }

                Text(
                    text = eval.disclaimerZh,
                    color = MortisePalette.WalnutMuted,
                    fontSize = 11.sp,
                    lineHeight = 14.5.sp,
                )

                // Quantitative section readouts
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    MetricTile(
                        label = "最小颈部截面",
                        value = "${String.format(Locale.US, "%.0f", eval.criticalNeckAreaMm2)} mm²",
                        modifier = Modifier.weight(1f),
                    )
                    MetricTile(
                        label = "承压咬合面",
                        value = "${String.format(Locale.US, "%.0f", eval.bearingAreaMm2)} mm²",
                        modifier = Modifier.weight(1f),
                    )
                }

                RatioBar(
                    label = "简化抗剪截面比",
                    ratio = eval.shearSectionRatio,
                    barColor = MortisePalette.BrassAccent,
                )
                RatioBar(
                    label = "简化抗拉锁止系数",
                    ratio = eval.tensileRetentionScore,
                    barColor = MortisePalette.JadeOk,
                )

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(9.dp))
                        .background(MortisePalette.ParchmentCard)
                        .padding(horizontal = 9.dp, vertical = 7.dp),
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = "公差配合：${eval.fitQualityZh}",
                            color = MortisePalette.WalnutInk,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Text(
                            text = eval.craftAdvisoryZh,
                            color = MortisePalette.WalnutSecondary,
                            fontSize = 11.5.sp,
                            lineHeight = 15.sp,
                        )
                    }
                }
            }

            // Section 3: Multi-part STL & Open `.mortise.json` Export
            val b = state.assembly.boundsMm
            val dimText = "${b.sizeX.toInt()}×${b.sizeY.toInt()}×${b.sizeZ.toInt()} mm"
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(MortisePalette.ParchmentElevated)
                    .border(1.dp, MortisePalette.BorderWarm, RoundedCornerShape(14.dp))
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(7.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "实物 3D 打印与蓝图导出",
                        color = MortisePalette.WalnutInk,
                        fontSize = 14.5.sp,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        text = dimText,
                        color = MortisePalette.CinnabarSeal,
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
                Text(
                    text = "按同快照打包 ${state.assembly.parts.size} 件 STL + 匹配蓝图至 Downloads/MortiseSpace。",
                    color = MortisePalette.WalnutMuted,
                    fontSize = 11.5.sp,
                    lineHeight = 15.sp,
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .weight(1.15f)
                            .semantics { contentDescription = "btn_export_zip" }
                            .clip(RoundedCornerShape(11.dp))
                            .background(MortisePalette.CinnabarSeal)
                            .clickable { MortiseStudioStore.exportManufacturingBundle(context) }
                            .padding(vertical = 10.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = "打包导出 .ZIP",
                            color = MortisePalette.ParchmentElevated,
                            fontSize = 13.5.sp,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                    Box(
                        modifier = Modifier
                            .weight(0.85f)
                            .semantics { contentDescription = "btn_share_zip" }
                            .clip(RoundedCornerShape(11.dp))
                            .background(MortisePalette.WalnutInk)
                            .border(1.dp, MortisePalette.BrassAccent, RoundedCornerShape(11.dp))
                            .clickable { MortiseStudioStore.shareManufacturingBundle(context) }
                            .padding(vertical = 10.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = "分享 / 另存",
                            color = MortisePalette.ParchmentElevated,
                            fontSize = 13.5.sp,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                }

                state.lastExport?.let { rep ->
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(9.dp))
                            .background(MortisePalette.JadeSoft)
                            .border(1.dp, MortisePalette.JadeOk, RoundedCornerShape(9.dp))
                            .padding(horizontal = 9.dp, vertical = 6.dp),
                    ) {
                        Text(
                            text = rep.messageZh,
                            color = MortisePalette.JadeOk,
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ParamSliderRow(
    title: String,
    valueText: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    semanticId: String,
    onChange: (Float) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = title,
                color = MortisePalette.WalnutInk,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
            )
            Text(
                text = valueText,
                color = MortisePalette.CinnabarSeal,
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold,
            )
        }
        Slider(
            value = value,
            onValueChange = onChange,
            valueRange = range,
            colors = MortisePalette.sliderColors(),
            modifier = Modifier
                .fillMaxWidth()
                .semantics { contentDescription = semanticId },
        )
    }
}

@Composable
private fun MetricTile(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(9.dp))
            .background(MortisePalette.ParchmentCard)
            .padding(horizontal = 9.dp, vertical = 6.dp),
    ) {
        Text(text = label, color = MortisePalette.WalnutMuted, fontSize = 11.sp)
        Text(
            text = value,
            color = MortisePalette.WalnutInk,
            fontSize = 14.sp,
            fontWeight = FontWeight.Bold,
        )
    }
}

@Composable
private fun RatioBar(
    label: String,
    ratio: Float,
    barColor: Color,
) {
    val pct = (ratio.coerceIn(0f, 1f) * 100f).toInt()
    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(text = label, color = MortisePalette.WalnutSecondary, fontSize = 12.sp)
            Text(
                text = "$pct%",
                color = MortisePalette.WalnutInk,
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
            )
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(7.dp)
                .clip(RoundedCornerShape(4.dp))
                .background(MortisePalette.ParchmentInset),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(ratio.coerceIn(0.05f, 1f))
                    .fillMaxHeight()
                    .clip(RoundedCornerShape(4.dp))
                    .background(barColor),
            )
        }
    }
}
