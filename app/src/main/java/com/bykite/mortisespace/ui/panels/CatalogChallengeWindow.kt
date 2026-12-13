package com.bykite.mortisespace.ui.panels

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.bykite.mortisespace.mortisecore.JointType
import com.bykite.mortisespace.mortisecore.PullAxis
import com.bykite.mortisespace.state.LeftTab
import com.bykite.mortisespace.state.MortiseStudioStore
import com.bykite.mortisespace.ui.theme.MortisePalette
import com.pico.spatial.ui.design.Slider
import com.pico.spatial.ui.design.Switch
import com.pico.spatial.ui.design.Text

/**
 * Left Planar Window (`catalog_challenge`):
 * Eastern woodcraft catalog (7 parametric joints) + interactive 3D interference-checked
 * disassembly challenge console.
 */
@Composable
fun CatalogChallengeWindow(modifier: Modifier = Modifier) {
    val state by MortiseStudioStore.state.collectAsState()
    val scroll = rememberScrollState()

    Column(
        modifier = modifier
            .fillMaxSize()
            .clip(RoundedCornerShape(26.dp))
            .background(MortisePalette.ParchmentBg)
            .border(1.5.dp, MortisePalette.BorderStrong, RoundedCornerShape(26.dp))
            .padding(20.dp),
    ) {
        // Header with cinnabar craft seal
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(MortisePalette.CinnabarSeal),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = "榫",
                        color = MortisePalette.ParchmentElevated,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold,
                    )
                }
                Spacer(Modifier.width(10.dp))
                Column {
                    Text(
                        text = "榫卯工坊 · MortiseSpace",
                        color = MortisePalette.WalnutInk,
                        fontSize = 19.sp,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        text = "东方参数化木构与空间拆装台",
                        color = MortisePalette.WalnutMuted,
                        fontSize = 12.sp,
                    )
                }
            }
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(10.dp))
                    .background(MortisePalette.BrassSoft)
                    .padding(horizontal = 10.dp, vertical = 4.dp),
            ) {
                Text(
                    text = "7款全参数",
                    color = MortisePalette.WalnutInk,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                )
            }
        }

        Spacer(Modifier.height(14.dp))

        // Segmented tab bar: Catalog vs Challenge
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(MortisePalette.ParchmentInset)
                .padding(4.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            for (tab in LeftTab.entries) {
                val selected = state.leftTab == tab
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .semantics { contentDescription = "left_tab_${tab.name.lowercase()}" }
                        .clip(RoundedCornerShape(11.dp))
                        .background(if (selected) MortisePalette.WalnutInk else MortisePalette.ParchmentInset)
                        .clickable { MortiseStudioStore.setLeftTab(tab) }
                        .padding(vertical = 10.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = tab.labelZh,
                        color = if (selected) MortisePalette.ParchmentElevated else MortisePalette.WalnutSecondary,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }
        }

        Spacer(Modifier.height(12.dp))

        // Live craft status banner
        val isAlert = state.blockedFeedback != null
        val isSolved = state.challengeSolved
        val bannerBg = when {
            isAlert -> MortisePalette.CinnabarSoft
            isSolved -> MortisePalette.JadeSoft
            else -> MortisePalette.ParchmentCard
        }
        val bannerBorder = when {
            isAlert -> MortisePalette.CinnabarSeal
            isSolved -> MortisePalette.JadeOk
            else -> MortisePalette.BorderWarm
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(bannerBg)
                .border(1.dp, bannerBorder, RoundedCornerShape(12.dp))
                .padding(horizontal = 12.dp, vertical = 9.dp),
        ) {
            Text(
                text = state.statusBannerZh,
                color = if (isAlert) MortisePalette.CinnabarSeal else MortisePalette.WalnutInk,
                fontSize = 13.sp,
                lineHeight = 18.sp,
                fontWeight = if (isAlert || isSolved) FontWeight.SemiBold else FontWeight.Normal,
            )
        }

        Spacer(Modifier.height(12.dp))

        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(scroll),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (state.leftTab == LeftTab.CATALOG) {
                CatalogTabBody(state)
            } else {
                ChallengeTabBody(state)
            }
        }
    }
}

@Composable
private fun CatalogTabBody(state: com.bykite.mortisespace.state.MortiseStudioUiState) {
    // View controls: Explode slider + X-Ray switch
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(MortisePalette.ParchmentElevated)
            .border(1.dp, MortisePalette.BorderWarm, RoundedCornerShape(16.dp))
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "空间爆炸分解",
                color = MortisePalette.WalnutInk,
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
            )
            Text(
                text = "${(state.explodeProgress * 100).toInt()}%",
                color = MortisePalette.CinnabarSeal,
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold,
            )
        }
        Slider(
            value = state.explodeProgress,
            onValueChange = { MortiseStudioStore.setExplodeProgress(it) },
            valueRange = 0f..1f,
            colors = MortisePalette.sliderColors(),
            modifier = Modifier
                .fillMaxWidth()
                .semantics { contentDescription = "slider_explode" },
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column {
                Text(
                    text = "X 光暗槽剖切",
                    color = MortisePalette.WalnutInk,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    text = "半透木壳 + 金线透视内部咬合",
                    color = MortisePalette.WalnutMuted,
                    fontSize = 12.sp,
                )
            }
            Switch(
                checked = state.xrayMode,
                onCheckedChange = { MortiseStudioStore.toggleXray(it) },
                colors = MortisePalette.switchColors(),
                modifier = Modifier.semantics { contentDescription = "switch_xray" },
            )
        }
    }

    // Joint catalog cards
    Text(
        text = "经典木构图鉴",
        color = MortisePalette.WalnutSecondary,
        fontSize = 13.sp,
        fontWeight = FontWeight.SemiBold,
    )

    for (joint in JointType.entries) {
        val active = state.jointType == joint
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .semantics { contentDescription = "joint_card_${joint.id}" }
                .clip(RoundedCornerShape(15.dp))
                .background(if (active) MortisePalette.ParchmentElevated else MortisePalette.ParchmentCard)
                .border(
                    width = if (active) 2.dp else 1.dp,
                    color = if (active) MortisePalette.CinnabarSeal else MortisePalette.BorderWarm,
                    shape = RoundedCornerShape(15.dp),
                )
                .clickable { MortiseStudioStore.selectJoint(joint) }
                .padding(13.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = joint.displayNameZh,
                    color = MortisePalette.WalnutInk,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold,
                )
                Text(
                    text = "★".repeat(joint.difficultyStars),
                    color = MortisePalette.BrassAccent,
                    fontSize = 13.sp,
                )
            }
            Spacer(Modifier.height(3.dp))
            Text(
                text = "${joint.eraTag} · ${joint.displayNameEn}",
                color = MortisePalette.WalnutMuted,
                fontSize = 12.sp,
            )
            if (active) {
                Spacer(Modifier.height(6.dp))
                Text(
                    text = joint.craftNote,
                    color = MortisePalette.WalnutSecondary,
                    fontSize = 12.5.sp,
                    lineHeight = 17.sp,
                )
            }
        }
    }
}

@Composable
private fun ChallengeTabBody(state: com.bykite.mortisespace.state.MortiseStudioUiState) {
    val parts = state.assembly.parts
    val removedCount = state.removedParts.size
    val totalToRemove = (parts.size - 1).coerceAtLeast(1)

    // Progress header card
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(MortisePalette.ParchmentElevated)
            .border(1.dp, MortisePalette.BorderWarm, RoundedCornerShape(14.dp))
            .padding(12.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column {
            Text(
                text = "当前机关：${state.jointType.displayNameZh}",
                color = MortisePalette.WalnutInk,
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold,
            )
            Text(
                text = "已抽出 $removedCount / $totalToRemove 件 · 受阻 ${state.blockedCount} 次",
                color = MortisePalette.WalnutMuted,
                fontSize = 12.sp,
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SmallCraftButton(
                label = "提示",
                semanticId = "btn_challenge_hint",
                accent = false,
                onClick = { MortiseStudioStore.requestSolverHint() },
            )
            SmallCraftButton(
                label = "重置",
                semanticId = "btn_challenge_reset",
                accent = true,
                onClick = { MortiseStudioStore.resetAssemblyView() },
            )
        }
    }

    // Step 1: Select a timber component
    Text(
        text = "1. 选择在位木构件",
        color = MortisePalette.WalnutSecondary,
        fontSize = 13.sp,
        fontWeight = FontWeight.SemiBold,
    )

    for (part in parts) {
        val isRemoved = part.id in state.removedParts
        val isSelected = part.id == state.selectedPartId && !isRemoved
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .semantics { contentDescription = "part_select_${part.id}" }
                .clip(RoundedCornerShape(12.dp))
                .background(
                    when {
                        isRemoved -> MortisePalette.JadeSoft
                        isSelected -> MortisePalette.ParchmentElevated
                        else -> MortisePalette.ParchmentCard
                    }
                )
                .border(
                    width = if (isSelected) 2.dp else 1.dp,
                    color = when {
                        isRemoved -> MortisePalette.JadeOk
                        isSelected -> MortisePalette.CinnabarSeal
                        else -> MortisePalette.BorderWarm
                    },
                    shape = RoundedCornerShape(12.dp),
                )
                .clickable(enabled = !isRemoved) { MortiseStudioStore.selectPart(part.id) }
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(16.dp)
                        .clip(CircleShape)
                        .background(MortisePalette.swatchFor(part.species))
                        .border(1.dp, MortisePalette.WalnutInk.copy(alpha = 0.3f), CircleShape),
                )
                Spacer(Modifier.width(10.dp))
                Column {
                    Text(
                        text = part.displayNameZh,
                        color = MortisePalette.WalnutInk,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        text = if (isRemoved) "已沿 ${state.removedParts[part.id]?.code} 抽出" else part.roleZh,
                        color = if (isRemoved) MortisePalette.JadeOk else MortisePalette.WalnutMuted,
                        fontSize = 11.5.sp,
                    )
                }
            }
            Text(
                text = when {
                    isRemoved -> "已解"
                    isSelected -> "选中"
                    else -> "在位"
                },
                color = when {
                    isRemoved -> MortisePalette.JadeOk
                    isSelected -> MortisePalette.CinnabarSeal
                    else -> MortisePalette.WalnutMuted
                },
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
            )
        }
    }

    // Step 2: 6-axis physical pull test controls
    Text(
        text = "2. 沿三维轴向试抽（实时 SAT 防干涉校验）",
        color = MortisePalette.WalnutSecondary,
        fontSize = 13.sp,
        fontWeight = FontWeight.SemiBold,
    )

    val axisPairs = listOf(
        PullAxis.NEG_X to PullAxis.POS_X,
        PullAxis.NEG_Y to PullAxis.POS_Y,
        PullAxis.NEG_Z to PullAxis.POS_Z,
    )
    for ((neg, pos) in axisPairs) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            AxisPullButton(
                axis = neg,
                modifier = Modifier.weight(1f),
                onClick = { MortiseStudioStore.attemptPullSelected(neg) },
            )
            AxisPullButton(
                axis = pos,
                modifier = Modifier.weight(1f),
                onClick = { MortiseStudioStore.attemptPullSelected(pos) },
            )
        }
    }
}

@Composable
private fun AxisPullButton(
    axis: PullAxis,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    Box(
        modifier = modifier
            .semantics { contentDescription = "btn_pull_${axis.name.lowercase()}" }
            .clip(RoundedCornerShape(12.dp))
            .background(MortisePalette.WalnutInk)
            .border(1.dp, MortisePalette.BrassAccent.copy(alpha = 0.65f), RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 11.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = axis.labelZh,
            color = MortisePalette.ParchmentElevated,
            fontSize = 14.sp,
            fontWeight = FontWeight.SemiBold,
        )
    }
}

@Composable
private fun SmallCraftButton(
    label: String,
    semanticId: String,
    accent: Boolean,
    onClick: () -> Unit,
) {
    Box(
        modifier = Modifier
            .semantics { contentDescription = semanticId }
            .clip(RoundedCornerShape(10.dp))
            .background(if (accent) MortisePalette.CinnabarSeal else MortisePalette.ParchmentInset)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 7.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            color = if (accent) MortisePalette.ParchmentElevated else MortisePalette.WalnutInk,
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
        )
    }
}
