package com.bykite.mortisespace.ui.panels

import android.content.ClipboardManager
import android.content.Context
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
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
import com.bykite.mortisespace.mortisecore.JointSpecs
import com.bykite.mortisespace.mortisecore.JointType
import com.bykite.mortisespace.mortisecore.MortiseBlueprintPresets
import com.bykite.mortisespace.mortisecore.SliceAxis
import com.bykite.mortisespace.state.MortiseStudioStore
import com.bykite.mortisespace.ui.theme.MortisePalette
import com.pico.spatial.ui.design.Slider
import com.pico.spatial.ui.design.Switch
import com.pico.spatial.ui.design.Text
import java.util.Locale

/**
 * Right Planar Window (`param_workshop`):
 * Dynamic joint-aware parametric sliders (governed by [JointSpecs]), Live X/Y/Z Solid Cross-Section
 * with measured area & critical-neck jump, simplified educational mechanics evaluation
 * (explicitly labeled 教学简化模型), async STL/JSON/SVG/5-step-fit-pack exporter, and strict blueprint importer.
 */
@Composable
fun ParamWorkshopWindow(modifier: Modifier = Modifier) {
    val state by MortiseStudioStore.state.collectAsState()
    if (state.trial != null) return TrialPanel(modifier, state, lesson = false)
    val context = LocalContext.current
    val scroll = rememberScrollState()
    val params = state.params
    val eval = state.evaluation
    val spec = JointSpecs.specFor(state.jointType)
    val selectedPart = state.selectedPartId?.let { state.assembly.partById(it) } ?: state.assembly.parts.firstOrNull()

    Column(
        modifier = modifier
            .fillMaxSize()
            .clip(RoundedCornerShape(24.dp))
            .background(MortisePalette.ParchmentBg)
            .border(1.5.dp, MortisePalette.BorderStrong, RoundedCornerShape(24.dp))
            .padding(horizontal = 14.dp, vertical = 13.dp),
    ) {
        // Header
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "参数工坊 · 剖切与造物",
                    color = MortisePalette.WalnutInk,
                    fontSize = 18.5.sp,
                    fontWeight = FontWeight.Bold,
                )
                Text(
                    text = "${state.assembly.parts.size} 件流形 · ${state.assembly.totalTriangles} 面 · 最小壁厚 ${String.format(Locale.US, "%.1f", state.assembly.minWallThicknessMm)}mm",
                    color = MortisePalette.WalnutMuted,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                )
            }
            Box(
                modifier = Modifier
                    .semantics { contentDescription = "btn_reset_params" }
                    .clip(RoundedCornerShape(9.dp))
                    .background(MortisePalette.ParchmentInset)
                    .border(1.dp, MortisePalette.BorderWarm, RoundedCornerShape(9.dp))
                    .clickable { MortiseStudioStore.resetParams() }
                    .padding(horizontal = 10.dp, vertical = 5.dp),
            ) {
                Text(
                    text = "恢复默认",
                    color = MortisePalette.WalnutInk,
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.Bold,
                )
            }
        }

        Spacer(Modifier.height(6.dp))

        // Real-time Selected-Part Dimension Strip
        if (selectedPart != null && !state.blindExamMode) {
            val pb = selectedPart.mesh.boundsMm
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(MortisePalette.ParchmentCard)
                    .border(1.dp, MortisePalette.BrassAccent.copy(alpha = 0.65f), RoundedCornerShape(10.dp))
                    .padding(horizontal = 10.dp, vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f),
                ) {
                    Box(
                        modifier = Modifier
                            .size(10.dp)
                            .clip(CircleShape)
                            .background(MortisePalette.swatchFor(selectedPart.species))
                            .border(1.dp, MortisePalette.WalnutInk.copy(alpha = 0.35f), CircleShape),
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = "单件：${selectedPart.displayNameZh.substringAfter("·", selectedPart.displayNameZh)}",
                        color = MortisePalette.WalnutInk,
                        fontSize = 13.5.sp,
                        fontWeight = FontWeight.Bold,
                    )
                }
                Text(
                    text = "${pb.sizeX.toInt()}×${pb.sizeY.toInt()}×${pb.sizeZ.toInt()} mm",
                    color = MortisePalette.CinnabarSeal,
                    fontSize = 13.5.sp,
                    fontWeight = FontWeight.Bold,
                )
            }
            Spacer(Modifier.height(6.dp))
        }

        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(scroll),
            verticalArrangement = Arrangement.spacedBy(7.dp),
        ) {
            // Section 1: Joint-aware Parametric Sliders (only effective parameters shown!)
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(13.dp))
                    .background(MortisePalette.ParchmentElevated)
                    .border(1.dp, MortisePalette.BorderWarm, RoundedCornerShape(13.dp))
                    .padding(horizontal = 11.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                if (spec.supportsBeamWidth) {
                    ParamSliderRow(
                        title = spec.beamWidthLabelZh,
                        valueText = "${String.format(Locale.US, "%.0f", params.beamWidthMm)} mm",
                        value = params.beamWidthMm,
                        range = JointParams.MIN_BEAM_WIDTH_MM..JointParams.MAX_BEAM_WIDTH_MM,
                        semanticId = "slider_beam_width",
                        onChange = { v -> MortiseStudioStore.updateParams { it.copy(beamWidthMm = v) } },
                    )
                }

                if (spec.supportsTenonRatio) {
                    ParamSliderRow(
                        title = spec.tenonRatioLabelZh,
                        valueText = "${String.format(Locale.US, "%.2f", params.tenonLengthRatio)}×",
                        value = params.tenonLengthRatio,
                        range = JointParams.MIN_TENON_RATIO..JointParams.MAX_TENON_RATIO,
                        semanticId = "slider_tenon_ratio",
                        onChange = { v -> MortiseStudioStore.updateParams { it.copy(tenonLengthRatio = v) } },
                    )
                }

                // Only rendered on joints where dovetail/bevel angle has real geometric effect (DOVETAIL)
                if (spec.supportsDovetailAngle) {
                    val reqDeg = params.dovetailAngleDeg
                    val effDeg = state.assembly.effectiveDovetailAngleDeg
                    val angleLabel = if (
                        state.jointType == JointType.DOVETAIL &&
                        kotlin.math.abs(effDeg - reqDeg) > 0.15f
                    ) {
                        "${String.format(Locale.US, "%.1f", reqDeg)}° (实成 ${String.format(Locale.US, "%.1f", effDeg)}°)"
                    } else {
                        "${String.format(Locale.US, "%.1f", reqDeg)}°"
                    }
                    ParamSliderRow(
                        title = spec.dovetailAngleLabelZh,
                        valueText = angleLabel,
                        value = params.dovetailAngleDeg,
                        range = JointParams.MIN_DOVETAIL_DEG..JointParams.MAX_DOVETAIL_DEG,
                        semanticId = "slider_dovetail_angle",
                        onChange = { v -> MortiseStudioStore.updateParams { it.copy(dovetailAngleDeg = v) } },
                    )
                }

                if (spec.supportsTolerance) {
                    ParamSliderRow(
                        title = "3D 打印公差",
                        valueText = "${String.format(Locale.US, "%.2f", params.toleranceMm)} mm",
                        value = params.toleranceMm,
                        range = JointParams.MIN_TOLERANCE_MM..JointParams.MAX_TOLERANCE_MM,
                        semanticId = "slider_tolerance",
                        onChange = { v -> MortiseStudioStore.updateParams { it.copy(toleranceMm = v) } },
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                    ) {
                        val presets = listOf(
                            Triple("紧配 0.00", 0.00f, "preset_tol_00"),
                            Triple("FDM 0.20", 0.20f, "preset_tol_20"),
                            Triple("教学 0.50", 0.50f, "preset_tol_50"),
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
                                    color = if (isMatch) MortisePalette.ParchmentElevated else MortisePalette.WalnutInk,
                                    fontSize = 12.5.sp,
                                    fontWeight = FontWeight.Bold,
                                )
                            }
                        }
                    }
                }
            }

            // Section 2: Live Solid X/Y/Z Cross-Section (real convex end-grain caps + measured area)
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(13.dp))
                    .background(MortisePalette.ParchmentElevated)
                    .border(
                        width = if (state.sliceEnabled) 1.5.dp else 1.dp,
                        color = if (state.sliceEnabled) MortisePalette.JadeOk else MortisePalette.BorderWarm,
                        shape = RoundedCornerShape(13.dp),
                    )
                    .padding(horizontal = 11.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "实体剖切与截面计算",
                            color = MortisePalette.WalnutInk,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold,
                        )
                        val sliceRes = state.sliceResult
                        Text(
                            text = if (state.sliceEnabled && sliceRes != null) {
                                "总截面积 ${String.format(Locale.US, "%.0f", sliceRes.totalSectionAreaMm2)} mm² · ${state.sliceAxis.code}=${String.format(Locale.US, "%.1f", sliceRes.planeCoordMm)}mm"
                            } else {
                                "切开实木显年轮端面，直观验证暗榫咬合"
                            },
                            color = if (state.sliceEnabled) MortisePalette.JadeOk else MortisePalette.WalnutMuted,
                            fontSize = 12.sp,
                            fontWeight = if (state.sliceEnabled) FontWeight.Bold else FontWeight.Normal,
                        )
                    }
                    Switch(
                        checked = state.sliceEnabled,
                        onCheckedChange = { MortiseStudioStore.toggleSlice(it) },
                        colors = MortisePalette.switchColors(),
                        modifier = Modifier.semantics { contentDescription = "switch_slice" },
                    )
                }

                // Axis chips + one-tap Critical Neck Jump
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                    for (axis in SliceAxis.entries) {
                        val activeAxis = state.sliceEnabled && state.sliceAxis == axis
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .semantics { contentDescription = "btn_slice_axis_${axis.code.lowercase()}" }
                                .clip(RoundedCornerShape(8.dp))
                                .background(if (activeAxis) MortisePalette.JadeOk else MortisePalette.ParchmentInset)
                                .clickable { MortiseStudioStore.setSliceAxis(axis) }
                                .padding(vertical = 6.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = axis.labelZh,
                                color = if (activeAxis) MortisePalette.ParchmentElevated else MortisePalette.WalnutInk,
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.Bold,
                            )
                        }
                    }
                    Box(
                        modifier = Modifier
                            .weight(1.25f)
                            .semantics { contentDescription = "btn_slice_neck" }
                            .clip(RoundedCornerShape(8.dp))
                            .background(MortisePalette.WalnutInk)
                            .border(1.dp, MortisePalette.BrassAccent.copy(alpha = 0.7f), RoundedCornerShape(8.dp))
                            .clickable { MortiseStudioStore.jumpToCriticalNeckSlice() }
                            .padding(vertical = 6.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = "采样最小",
                            color = MortisePalette.ParchmentElevated,
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                }

                if (state.sliceEnabled) {
                    ParamSliderRow(
                        title = "剖面位置 (${state.sliceAxis.code} 轴)",
                        valueText = "${(state.sliceNormalizedPos * 100f).toInt()}%",
                        value = state.sliceNormalizedPos,
                        range = 0.08f..0.92f,
                        semanticId = "slider_slice_pos",
                        onChange = { MortiseStudioStore.setSlicePosition(it) },
                    )
                }
            }

            // Section 3: Simplified educational mechanics evaluation (MANDATORY label: 教学简化模型)
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(13.dp))
                    .background(MortisePalette.ParchmentElevated)
                    .border(1.dp, MortisePalette.BorderWarm, RoundedCornerShape(13.dp))
                    .padding(horizontal = 11.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "截面力学评估",
                        color = MortisePalette.WalnutInk,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold,
                    )
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(7.dp))
                            .background(MortisePalette.BrassSoft)
                            .border(1.dp, MortisePalette.BrassAccent, RoundedCornerShape(7.dp))
                            .padding(horizontal = 7.dp, vertical = 2.dp),
                    ) {
                        Text(
                            text = eval.modelTag,
                            color = MortisePalette.WalnutInk,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                }

                Text(
                    text = "教学简化模型（几何截面比估算，非有限元 FEA）",
                    color = MortisePalette.WalnutMuted,
                    fontSize = 11.5.sp,
                    lineHeight = 15.sp,
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(7.dp),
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
                        .clip(RoundedCornerShape(8.dp))
                        .background(MortisePalette.ParchmentCard)
                        .padding(horizontal = 8.dp, vertical = 5.dp),
                ) {
                    Text(
                        text = "${eval.fitQualityZh} · ${eval.craftAdvisoryZh}",
                        color = MortisePalette.WalnutSecondary,
                        fontSize = 12.sp,
                        lineHeight = 16.sp,
                        fontWeight = FontWeight.Medium,
                    )
                }
            }

            // Section 4: Async Multi-part STL + .mortise.json + 1:1 Section SVG + 5-step Fit Pack Export
            val b = state.assembly.boundsMm
            val dimText = "${b.sizeX.toInt()}×${b.sizeY.toInt()}×${b.sizeZ.toInt()} mm"
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(13.dp))
                    .background(MortisePalette.ParchmentElevated)
                    .border(1.dp, MortisePalette.BorderWarm, RoundedCornerShape(13.dp))
                    .padding(horizontal = 11.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "造物包导出 (.ZIP)",
                        color = MortisePalette.WalnutInk,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        text = "外廓 $dimText",
                        color = MortisePalette.CinnabarSeal,
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.Bold,
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .weight(1.15f)
                            .semantics { contentDescription = "btn_export_zip" }
                            .clip(RoundedCornerShape(10.dp))
                            .background(if (state.exportInProgress) MortisePalette.WalnutMuted else MortisePalette.CinnabarSeal)
                            .clickable(enabled = !state.exportInProgress) {
                                MortiseStudioStore.exportManufacturingBundle(context)
                            }
                            .padding(vertical = 9.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = if (state.exportInProgress) "打包中…" else "打包导出 .ZIP",
                            color = MortisePalette.ParchmentElevated,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                    Box(
                        modifier = Modifier
                            .weight(0.85f)
                            .semantics { contentDescription = "btn_share_zip" }
                            .clip(RoundedCornerShape(10.dp))
                            .background(if (state.exportInProgress) MortisePalette.WalnutMuted else MortisePalette.WalnutInk)
                            .border(1.dp, MortisePalette.BrassAccent, RoundedCornerShape(10.dp))
                            .clickable(enabled = !state.exportInProgress) {
                                MortiseStudioStore.shareManufacturingBundle(context)
                            }
                            .padding(vertical = 9.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = "分享 / 另存",
                            color = MortisePalette.ParchmentElevated,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                }

                // Secondary row: one-tap 5-step FDM fit gauge calibration pack
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .semantics { contentDescription = "btn_export_fit_pack" }
                        .clip(RoundedCornerShape(9.dp))
                        .background(MortisePalette.ParchmentCard)
                        .border(1.dp, MortisePalette.BrassAccent.copy(alpha = 0.75f), RoundedCornerShape(9.dp))
                        .clickable(enabled = !state.exportInProgress) {
                            MortiseStudioStore.exportFitCalibrationPack(context)
                        }
                        .padding(vertical = 7.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = "导出 5 档打印公差校准包 (0.10–0.30 mm + CSV)",
                        color = MortisePalette.WalnutInk,
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.Bold,
                    )
                }

                state.lastExport?.let { rep ->
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(9.dp))
                            .background(if (rep.succeeded) MortisePalette.JadeSoft else MortisePalette.CinnabarSoft)
                            .border(
                                1.dp,
                                if (rep.succeeded) MortisePalette.JadeOk else MortisePalette.CinnabarSeal,
                                RoundedCornerShape(9.dp),
                            )
                            .padding(horizontal = 9.dp, vertical = 5.dp),
                    ) {
                        Text(
                            text = rep.messageZh,
                            color = if (rep.succeeded) MortisePalette.JadeOk else MortisePalette.CinnabarSeal,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                }
            }

            // Section 5: Bidirectional `.mortise.json` Blueprint Importer
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(13.dp))
                    .background(MortisePalette.ParchmentElevated)
                    .border(1.dp, MortisePalette.BorderWarm, RoundedCornerShape(13.dp))
                    .padding(horizontal = 11.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "导入蓝图 (.mortise.json)",
                        color = MortisePalette.WalnutInk,
                        fontSize = 14.5.sp,
                        fontWeight = FontWeight.Bold,
                    )
                    Box(
                        modifier = Modifier
                            .semantics { contentDescription = "btn_import_clipboard" }
                            .clip(RoundedCornerShape(8.dp))
                            .background(MortisePalette.WalnutInk)
                            .clickable {
                                val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                val clipText = cm?.primaryClip?.getItemAt(0)?.coerceToText(context)?.toString().orEmpty()
                                MortiseStudioStore.importBlueprintJson(clipText, "剪贴板")
                            }
                            .padding(horizontal = 9.dp, vertical = 5.dp),
                    ) {
                        Text(
                            text = "剪贴板导入",
                            color = MortisePalette.ParchmentElevated,
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                }

                val shortLabels = mapOf(
                    "zongjiao_corner" to "明式粽角",
                    "dovetail" to "FDM燕尾",
                    "song_dougong" to "宋式斗拱",
                    "luban_lock_6" to "六柱鲁班",
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                    for (preset in MortiseBlueprintPresets.all) {
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .semantics { contentDescription = "btn_preset_${preset.id}" }
                                .clip(RoundedCornerShape(8.dp))
                                .background(MortisePalette.ParchmentCard)
                                .border(1.dp, MortisePalette.BorderWarm, RoundedCornerShape(8.dp))
                                .clickable { MortiseStudioStore.importBlueprintPreset(preset.id) }
                                .padding(vertical = 6.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = shortLabels[preset.id] ?: preset.titleZh,
                                color = MortisePalette.WalnutInk,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                            )
                        }
                    }
                }

                state.lastImportMessageZh?.let { msg ->
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(9.dp))
                            .background(if (state.lastImportSuccess) MortisePalette.JadeSoft else MortisePalette.CinnabarSoft)
                            .border(
                                1.dp,
                                if (state.lastImportSuccess) MortisePalette.JadeOk else MortisePalette.CinnabarSeal,
                                RoundedCornerShape(9.dp),
                            )
                            .padding(horizontal = 9.dp, vertical = 5.dp),
                    ) {
                        Text(
                            text = msg,
                            color = if (state.lastImportSuccess) MortisePalette.JadeOk else MortisePalette.CinnabarSeal,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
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
    Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = title,
                color = MortisePalette.WalnutInk,
                fontSize = 14.sp,
                fontWeight = FontWeight.Bold,
            )
            Text(
                text = valueText,
                color = MortisePalette.CinnabarSeal,
                fontSize = 14.5.sp,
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
            .clip(RoundedCornerShape(8.dp))
            .background(MortisePalette.ParchmentCard)
            .padding(horizontal = 8.dp, vertical = 5.dp),
    ) {
        Text(
            text = label,
            color = MortisePalette.WalnutSecondary,
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium,
        )
        Text(
            text = value,
            color = MortisePalette.WalnutInk,
            fontSize = 15.5.sp,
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
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = label,
                color = MortisePalette.WalnutSecondary,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
            )
            Text(
                text = "$pct%",
                color = MortisePalette.WalnutInk,
                fontSize = 14.sp,
                fontWeight = FontWeight.Bold,
            )
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(6.dp)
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
