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
import com.bykite.mortisespace.mortisecore.ChallengePhase
import com.bykite.mortisespace.mortisecore.JointType
import com.bykite.mortisespace.mortisecore.PullAxis
import com.bykite.mortisespace.state.LeftTab
import com.bykite.mortisespace.state.MortiseStudioStore
import com.bykite.mortisespace.state.MortiseStudioUiState
import com.bykite.mortisespace.state.StageInteractionMode
import com.bykite.mortisespace.ui.theme.MortisePalette
import com.pico.spatial.ui.design.Slider
import com.pico.spatial.ui.design.Switch
import com.pico.spatial.ui.design.Text

/**
 * Left Planar Window (`catalog_challenge`):
 * High-contrast Eastern woodcraft catalog (7 parametric joints) + interactive 3D
 * Disassembly & Reverse Reassembly star-rated challenge console.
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
            .padding(18.dp),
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
                        .size(36.dp)
                        .clip(RoundedCornerShape(9.dp))
                        .background(MortisePalette.CinnabarSeal),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = "榫",
                        color = MortisePalette.ParchmentElevated,
                        fontSize = 19.sp,
                        fontWeight = FontWeight.Bold,
                    )
                }
                Spacer(Modifier.width(10.dp))
                Column {
                    Text(
                        text = "榫卯工坊 · MortiseSpace",
                        color = MortisePalette.WalnutInk,
                        fontSize = 20.sp,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        text = "参数化木构与三维拆装台",
                        color = MortisePalette.WalnutMuted,
                        fontSize = 13.sp,
                    )
                }
            }
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(10.dp))
                    .background(MortisePalette.BrassSoft)
                    .border(1.dp, MortisePalette.BrassAccent.copy(alpha = 0.6f), RoundedCornerShape(10.dp))
                    .padding(horizontal = 10.dp, vertical = 5.dp),
            ) {
                Text(
                    text = "7款全参数",
                    color = MortisePalette.WalnutInk,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                )
            }
        }

        Spacer(Modifier.height(12.dp))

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
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold,
                    )
                }
            }
        }

        Spacer(Modifier.height(10.dp))

        // Live high-contrast status / alert banner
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
                .border(1.5.dp, bannerBorder, RoundedCornerShape(12.dp))
                .padding(horizontal = 12.dp, vertical = 9.dp),
        ) {
            Text(
                text = state.statusBannerZh,
                color = when {
                    isAlert -> MortisePalette.CinnabarSeal
                    isSolved -> MortisePalette.JadeOk
                    else -> MortisePalette.WalnutInk
                },
                fontSize = 14.5.sp,
                lineHeight = 19.5.sp,
                fontWeight = if (isAlert || isSolved) FontWeight.Bold else FontWeight.Medium,
            )
        }

        Spacer(Modifier.height(10.dp))

        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(scroll),
            verticalArrangement = Arrangement.spacedBy(10.dp),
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
private fun CatalogTabBody(state: MortiseStudioUiState) {
    // View controls: Explode slider + X-Ray switch
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(MortisePalette.ParchmentElevated)
            .border(1.dp, MortisePalette.BorderWarm, RoundedCornerShape(16.dp))
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "空间爆炸分解",
                color = MortisePalette.WalnutInk,
                fontSize = 16.sp,
                fontWeight = FontWeight.Bold,
            )
            Text(
                text = "${(state.explodeProgress * 100).toInt()}%",
                color = MortisePalette.CinnabarSeal,
                fontSize = 16.5.sp,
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
            Text(
                text = "分材色 X 光剖切",
                color = MortisePalette.WalnutInk,
                fontSize = 16.sp,
                fontWeight = FontWeight.Bold,
            )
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
        fontSize = 14.sp,
        fontWeight = FontWeight.Bold,
    )

    for (joint in JointType.entries) {
        val active = state.jointType == joint
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .semantics { contentDescription = "joint_card_${joint.id}" }
                .clip(RoundedCornerShape(14.dp))
                .background(if (active) MortisePalette.ParchmentElevated else MortisePalette.ParchmentCard)
                .border(
                    width = if (active) 2.dp else 1.dp,
                    color = if (active) MortisePalette.CinnabarSeal else MortisePalette.BorderWarm,
                    shape = RoundedCornerShape(14.dp),
                )
                .clickable { MortiseStudioStore.selectJoint(joint) }
                .padding(horizontal = 13.dp, vertical = 10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = joint.displayNameZh,
                    color = MortisePalette.WalnutInk,
                    fontSize = 17.sp,
                    fontWeight = FontWeight.Bold,
                )
                Text(
                    text = "★".repeat(joint.difficultyStars),
                    color = MortisePalette.BrassAccent,
                    fontSize = 14.5.sp,
                )
            }
            Spacer(Modifier.height(2.dp))
            Text(
                text = joint.eraTag,
                color = MortisePalette.WalnutMuted,
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium,
            )
            if (active) {
                Spacer(Modifier.height(5.dp))
                Text(
                    text = joint.craftNote,
                    color = MortisePalette.WalnutSecondary,
                    fontSize = 13.5.sp,
                    lineHeight = 18.5.sp,
                )
            }
        }
    }
}

@Composable
private fun ChallengeTabBody(state: MortiseStudioUiState) {
    val parts = state.assembly.parts
    val session = state.challengeSession
    val phase = session.phase
    val totalSteps = (parts.size - 1).coerceAtLeast(1)
    val isReasm = phase == ChallengePhase.REASSEMBLY
    val progressText = when (phase) {
        ChallengePhase.DISASSEMBLY -> "拆解 ${state.removedParts.size}/$totalSteps · 受阻 ${session.disassemblyBlocked}"
        ChallengePhase.DISASSEMBLY_COMPLETE -> "拆解通关 · 待开启逆向重装"
        ChallengePhase.REASSEMBLY -> "重装 ${totalSteps - state.removedParts.size}/$totalSteps · 受阻 ${session.reassemblyBlocked}"
        ChallengePhase.MASTER_COMPLETE -> "拆装全通 · 零死局双阶完成"
    }

    // Progress header card with Hint / Step-Solve / Reset
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(MortisePalette.ParchmentElevated)
            .border(1.dp, MortisePalette.BorderWarm, RoundedCornerShape(14.dp))
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = state.jointType.displayNameZh,
                    color = MortisePalette.WalnutInk,
                    fontSize = 16.5.sp,
                    fontWeight = FontWeight.Bold,
                )
                Text(
                    text = progressText,
                    color = if (isReasm) MortisePalette.JadeOk else MortisePalette.WalnutSecondary,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                )
            }
            val directOn = state.interactionMode == StageInteractionMode.DIRECT_PULL
            SmallCraftButton(
                label = if (directOn) "直手:开" else "切直手",
                semanticId = "btn_challenge_direct_mode",
                accent = false,
                jade = directOn,
                onClick = { MortiseStudioStore.toggleInteractionMode() },
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            SmallCraftButton(
                label = "3D提示",
                semanticId = "btn_challenge_hint",
                accent = false,
                modifier = Modifier.weight(1f),
                onClick = { MortiseStudioStore.requestSolverHint() },
            )
            SmallCraftButton(
                label = if (isReasm) "示范装回" else "示范解扣",
                semanticId = "btn_challenge_step",
                accent = false,
                jade = true,
                modifier = Modifier.weight(1f),
                onClick = { MortiseStudioStore.executeNextSolverStep() },
            )
            SmallCraftButton(
                label = "重置",
                semanticId = "btn_challenge_reset",
                accent = true,
                modifier = Modifier.weight(0.8f),
                onClick = { MortiseStudioStore.resetAssemblyView() },
            )
        }
    }

    // Star-Rating Victory Card: Disassembly Complete -> One-Tap Reverse Reassembly
    if (phase == ChallengePhase.DISASSEMBLY_COMPLETE) {
        val rating = session.disassemblyRating
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(15.dp))
                .background(MortisePalette.JadeSoft)
                .border(2.dp, MortisePalette.JadeOk, RoundedCornerShape(15.dp))
                .padding(13.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "拆解通关 · ${rating?.gradeZh ?: "通关"}",
                    color = MortisePalette.JadeOk,
                    fontSize = 16.5.sp,
                    fontWeight = FontWeight.Bold,
                )
                Text(
                    text = "★".repeat(rating?.stars ?: 3) + "☆".repeat((3 - (rating?.stars ?: 3)).coerceAtLeast(0)),
                    color = MortisePalette.BrassAccent,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold,
                )
            }
            if (rating != null) {
                Text(
                    text = rating.summaryZh,
                    color = MortisePalette.WalnutInk,
                    fontSize = 13.5.sp,
                    fontWeight = FontWeight.Medium,
                )
            }
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .semantics { contentDescription = "btn_start_reassembly" }
                    .clip(RoundedCornerShape(11.dp))
                    .background(MortisePalette.JadeOk)
                    .clickable { MortiseStudioStore.startReassemblyChallenge() }
                    .padding(vertical = 11.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = "一键开启逆向重装挑战 →",
                    color = MortisePalette.ParchmentElevated,
                    fontSize = 15.5.sp,
                    fontWeight = FontWeight.Bold,
                )
            }
        }
    } else if (phase == ChallengePhase.MASTER_COMPLETE) {
        val rating = session.masterRating
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(15.dp))
                .background(MortisePalette.BrassSoft)
                .border(2.dp, MortisePalette.BrassAccent, RoundedCornerShape(15.dp))
                .padding(13.dp),
            verticalArrangement = Arrangement.spacedBy(7.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "拆装大师通关 · ${rating?.gradeZh ?: "匠师"}",
                    color = MortisePalette.WalnutInk,
                    fontSize = 16.5.sp,
                    fontWeight = FontWeight.Bold,
                )
                Text(
                    text = "★".repeat(rating?.stars ?: 3) + "☆".repeat((3 - (rating?.stars ?: 3)).coerceAtLeast(0)),
                    color = MortisePalette.CinnabarSeal,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold,
                )
            }
            if (rating != null) {
                Text(
                    text = rating.summaryZh,
                    color = MortisePalette.WalnutSecondary,
                    fontSize = 13.5.sp,
                    fontWeight = FontWeight.Medium,
                )
            }
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .semantics { contentDescription = "btn_master_replay" }
                    .clip(RoundedCornerShape(11.dp))
                    .background(MortisePalette.WalnutInk)
                    .clickable { MortiseStudioStore.resetAssemblyView() }
                    .padding(vertical = 10.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = "还原合拢 · 再战一局",
                    color = MortisePalette.ParchmentElevated,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                )
            }
        }
    }

    // Step 1: Compact 2-column timber component grid (bidirectional sync with 3D bench & right panel)
    Text(
        text = if (isReasm) "1. 选择待装回构件（共 ${state.removedParts.size} 件在外）" else "1. 选择在位构件（中窗点选同步）",
        color = MortisePalette.WalnutSecondary,
        fontSize = 14.sp,
        fontWeight = FontWeight.Bold,
    )

    Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
        for (rowParts in parts.chunked(2)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(7.dp),
            ) {
                for (part in rowParts) {
                    val isOutside = part.id in state.removedParts
                    val canInteract = if (isReasm) isOutside else !isOutside
                    val isSelected = part.id == state.selectedPartId && canInteract
                    val isHinted = state.activeHint?.partId == part.id && canInteract
                    val isDoneBadge = if (isReasm) !isOutside else isOutside

                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .semantics { contentDescription = "part_select_${part.id}" }
                            .clip(RoundedCornerShape(12.dp))
                            .background(
                                when {
                                    isDoneBadge -> MortisePalette.JadeSoft
                                    isHinted -> MortisePalette.JadeSoft
                                    isSelected -> MortisePalette.ParchmentElevated
                                    else -> MortisePalette.ParchmentCard
                                }
                            )
                            .border(
                                width = if (isSelected || isHinted) 2.dp else 1.dp,
                                color = when {
                                    isDoneBadge || isHinted -> MortisePalette.JadeOk
                                    isSelected -> MortisePalette.CinnabarSeal
                                    else -> MortisePalette.BorderWarm
                                },
                                shape = RoundedCornerShape(12.dp),
                            )
                            .clickable(enabled = canInteract) { MortiseStudioStore.selectPart(part.id) }
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.weight(1f),
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(12.dp)
                                        .clip(CircleShape)
                                        .background(MortisePalette.swatchFor(part.species))
                                        .border(1.dp, MortisePalette.WalnutInk.copy(alpha = 0.35f), CircleShape),
                                )
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    text = part.displayNameZh.substringAfter("·", part.displayNameZh),
                                    color = MortisePalette.WalnutInk,
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.Bold,
                                )
                            }
                            Text(
                                text = when {
                                    isReasm && !isOutside -> "归位"
                                    !isReasm && isOutside -> "已解"
                                    isHinted -> "推荐"
                                    isSelected -> "选中"
                                    isReasm -> "待装"
                                    else -> "在位"
                                },
                                color = when {
                                    isDoneBadge || isHinted -> MortisePalette.JadeOk
                                    isSelected -> MortisePalette.CinnabarSeal
                                    else -> MortisePalette.WalnutMuted
                                },
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.Bold,
                            )
                        }
                        Spacer(Modifier.height(2.dp))
                        Text(
                            text = when {
                                !isReasm && isOutside -> "沿 ${state.removedParts[part.id]?.code} 抽出"
                                isReasm && isOutside -> "原沿 ${state.removedParts[part.id]?.code} 抽出"
                                else -> part.species.displayNameZh
                            },
                            color = if (isDoneBadge) MortisePalette.JadeOk else MortisePalette.WalnutMuted,
                            fontSize = 12.5.sp,
                        )
                    }
                }
                if (rowParts.size == 1) {
                    Spacer(Modifier.weight(1f))
                }
            }
        }
    }

    // Step 2: 6-axis physical pull / insert controls
    val actionEnabled = phase == ChallengePhase.DISASSEMBLY || phase == ChallengePhase.REASSEMBLY
    Text(
        text = if (isReasm) "2. 沿轴推回归位（SAT 防死锁）" else "2. 六轴试抽（或中窗直手拖拉）",
        color = MortisePalette.WalnutSecondary,
        fontSize = 14.sp,
        fontWeight = FontWeight.Bold,
    )

    val axisPairs = listOf(
        PullAxis.NEG_X to PullAxis.POS_X,
        PullAxis.NEG_Y to PullAxis.POS_Y,
        PullAxis.NEG_Z to PullAxis.POS_Z,
    )
    Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
        for ((neg, pos) in axisPairs) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(7.dp),
            ) {
                AxisPullButton(
                    axis = neg,
                    highlighted = state.activeHint?.axis == neg,
                    enabled = actionEnabled,
                    isReassembly = isReasm,
                    modifier = Modifier.weight(1f),
                    onClick = { MortiseStudioStore.attemptPullSelected(neg) },
                )
                AxisPullButton(
                    axis = pos,
                    highlighted = state.activeHint?.axis == pos,
                    enabled = actionEnabled,
                    isReassembly = isReasm,
                    modifier = Modifier.weight(1f),
                    onClick = { MortiseStudioStore.attemptPullSelected(pos) },
                )
            }
        }
    }
}

@Composable
private fun AxisPullButton(
    axis: PullAxis,
    highlighted: Boolean,
    enabled: Boolean,
    isReassembly: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val bg = when {
        !enabled -> MortisePalette.ParchmentInset
        highlighted -> MortisePalette.JadeOk
        isReassembly -> MortisePalette.WalnutSecondary
        else -> MortisePalette.WalnutInk
    }
    val fg = if (!enabled) MortisePalette.WalnutMuted else MortisePalette.ParchmentElevated
    val border = when {
        !enabled -> MortisePalette.BorderWarm
        highlighted -> MortisePalette.ParchmentElevated
        else -> MortisePalette.BrassAccent.copy(alpha = 0.72f)
    }
    Box(
        modifier = modifier
            .semantics { contentDescription = "btn_pull_${axis.name.lowercase()}" }
            .clip(RoundedCornerShape(11.dp))
            .background(bg)
            .border(if (highlighted && enabled) 2.dp else 1.dp, border, RoundedCornerShape(11.dp))
            .clickable(enabled = enabled, onClick = onClick)
            .padding(vertical = 10.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = if (highlighted && enabled) "★ ${axis.labelZh}" else axis.labelZh,
            color = fg,
            fontSize = 15.sp,
            fontWeight = FontWeight.Bold,
        )
    }
}

@Composable
private fun SmallCraftButton(
    label: String,
    semanticId: String,
    accent: Boolean,
    jade: Boolean = false,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val bg = when {
        accent -> MortisePalette.CinnabarSeal
        jade -> MortisePalette.JadeOk
        else -> MortisePalette.ParchmentInset
    }
    val fg = if (accent || jade) MortisePalette.ParchmentElevated else MortisePalette.WalnutInk
    Box(
        modifier = modifier
            .semantics { contentDescription = semanticId }
            .clip(RoundedCornerShape(9.dp))
            .background(bg)
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 7.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            color = fg,
            fontSize = 13.5.sp,
            fontWeight = FontWeight.Bold,
        )
    }
}
