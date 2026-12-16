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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.bykite.mortisespace.mortisecore.ChallengePhase
import com.bykite.mortisespace.mortisecore.CommissionId
import com.bykite.mortisespace.mortisecore.JointSpecs
import com.bykite.mortisespace.mortisecore.JointType
import com.bykite.mortisespace.mortisecore.PullAxis
import com.bykite.mortisespace.mortisecore.WoodSpecies
import com.bykite.mortisespace.state.BlockedFeedback
import com.bykite.mortisespace.state.LeftTab
import com.bykite.mortisespace.state.MortiseStudioStore
import com.bykite.mortisespace.state.MortiseStudioUiState
import com.bykite.mortisespace.state.StageInteractionMode
import com.bykite.mortisespace.ui.theme.MortisePalette
import com.pico.spatial.ui.design.Slider
import com.pico.spatial.ui.design.Switch
import com.pico.spatial.ui.design.Text
import java.util.Locale

/**
 * Left Planar Window (`catalog_challenge`):
 * Three-tab Eastern museum woodcraft console:
 * 1. `识榫` (Catalog): 7 parametric classic joints + craft origin/rule notes + explode/slice/crease controls.
 * 2. `解榫` (Challenge): SAT disassembly & reverse reassembly + Blind Exam mode + Dark-Lock & Future-Deadlock causal diagnosis.
 * 3. `造榫` (Craft Commissions): 3 real parametric engineering commissions + 5-step 3D-printing fit calibration pack.
 */
@Composable
fun CatalogChallengeWindow(modifier: Modifier = Modifier) {
    val state by MortiseStudioStore.state.collectAsState()
    if (state.trial != null) return TrialPanel(modifier, state, lesson = true)
    val scroll = rememberScrollState()
    val masteredCount = state.masteredStarsByJoint.count { it.value > 0 }

    Column(
        modifier = modifier
            .fillMaxSize()
            .clip(RoundedCornerShape(24.dp))
            .background(MortisePalette.ParchmentBg)
            .border(1.5.dp, MortisePalette.BorderStrong, RoundedCornerShape(24.dp))
            .padding(horizontal = 15.dp, vertical = 14.dp),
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
                        .clip(RoundedCornerShape(9.dp))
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
                Spacer(Modifier.width(9.dp))
                Column {
                    Text(
                        text = "榫卯工坊 · 见榫",
                        color = MortisePalette.WalnutInk,
                        fontSize = 18.5.sp,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        text = "MortiseSpace · 离线三维木构台",
                        color = MortisePalette.WalnutMuted,
                        fontSize = 12.sp,
                    )
                }
            }
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(10.dp))
                    .background(if (masteredCount > 0) MortisePalette.JadeSoft else MortisePalette.BrassSoft)
                    .border(
                        1.dp,
                        if (masteredCount > 0) MortisePalette.JadeOk.copy(alpha = 0.65f) else MortisePalette.BrassAccent.copy(alpha = 0.6f),
                        RoundedCornerShape(10.dp),
                    )
                    .padding(horizontal = 9.dp, vertical = 4.dp),
            ) {
                Text(
                    text = if (masteredCount > 0) "已通 $masteredCount/7" else "7款全参数",
                    color = if (masteredCount > 0) MortisePalette.JadeOk else MortisePalette.WalnutInk,
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.Bold,
                )
            }
        }

        Spacer(Modifier.height(10.dp))

        // Three-way segmented tab bar: 识榫 / 解榫 / 造榫
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(13.dp))
                .background(MortisePalette.ParchmentInset)
                .padding(4.dp),
            horizontalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            for (tab in LeftTab.entries) {
                val selected = state.leftTab == tab
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .semantics { contentDescription = "left_tab_${tab.name.lowercase()}" }
                        .clip(RoundedCornerShape(10.dp))
                        .background(if (selected) MortisePalette.WalnutInk else MortisePalette.ParchmentInset)
                        .clickable { MortiseStudioStore.setLeftTab(tab) }
                        .padding(vertical = 8.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = tab.labelZh,
                        color = if (selected) MortisePalette.ParchmentElevated else MortisePalette.WalnutSecondary,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold,
                    )
                }
            }
        }

        Spacer(Modifier.height(8.dp))

        // Live high-contrast status / alert banner
        val isOrderTrap = state.blockedFeedback?.isOrderTrap == true
        val isAlert = state.blockedFeedback != null
        val isSolved = state.challengeSolved
        val bannerBg = when {
            isOrderTrap -> MortisePalette.AmberSoft
            isAlert -> MortisePalette.CinnabarSoft
            isSolved -> MortisePalette.JadeSoft
            else -> MortisePalette.ParchmentCard
        }
        val bannerBorder = when {
            isOrderTrap -> MortisePalette.AmberWarn
            isAlert -> MortisePalette.CinnabarSeal
            isSolved -> MortisePalette.JadeOk
            else -> MortisePalette.BorderWarm
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(11.dp))
                .background(bannerBg)
                .border(1.5.dp, bannerBorder, RoundedCornerShape(11.dp))
                .padding(horizontal = 11.dp, vertical = 8.dp),
        ) {
            Text(
                text = if (state.blindExamMode && !state.challengeSolved)
                    "盲考 · 选一件木料，试着抽出或装回。" else state.statusBannerZh,
                color = when {
                    isOrderTrap -> MortisePalette.AmberWarn
                    isAlert -> MortisePalette.CinnabarSeal
                    isSolved -> MortisePalette.JadeOk
                    else -> MortisePalette.WalnutInk
                },
                fontSize = 13.5.sp,
                lineHeight = 18.sp,
                fontWeight = if (isAlert || isSolved) FontWeight.Bold else FontWeight.Medium,
            )
        }

        Spacer(Modifier.height(8.dp))

        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(scroll),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            when (state.leftTab) {
                LeftTab.CATALOG -> CatalogTabBody(state)
                LeftTab.CHALLENGE -> ChallengeTabBody(state)
                LeftTab.CRAFT -> CraftCommissionsTabBody(state)
            }
        }
    }
}

@Composable
private fun CatalogTabBody(state: MortiseStudioUiState) {
    // View controls: Explode slider + Live Cross-Section + Clean Crease X-Ray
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
                text = "空间爆炸分解",
                color = MortisePalette.WalnutInk,
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold,
            )
            Text(
                text = "${(state.explodeProgress * 100).toInt()}%",
                color = MortisePalette.CinnabarSeal,
                fontSize = 15.5.sp,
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
                text = "纯净折痕 X 光透视",
                color = MortisePalette.WalnutInk,
                fontSize = 14.5.sp,
                fontWeight = FontWeight.Bold,
            )
            Switch(
                checked = state.xrayMode,
                onCheckedChange = { MortiseStudioStore.toggleXray(it) },
                colors = MortisePalette.switchColors(),
                modifier = Modifier.semantics { contentDescription = "switch_xray" },
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "实体剖切（端面年轮）",
                color = MortisePalette.WalnutInk,
                fontSize = 14.5.sp,
                fontWeight = FontWeight.Bold,
            )
            Switch(
                checked = state.sliceEnabled,
                onCheckedChange = { MortiseStudioStore.toggleSlice(it) },
                colors = MortisePalette.switchColors(),
                modifier = Modifier.semantics { contentDescription = "switch_slice_left" },
            )
        }
    }

    // Joint catalog cards
    Text(
        text = "经典木构图鉴",
        color = MortisePalette.WalnutSecondary,
        fontSize = 13.5.sp,
        fontWeight = FontWeight.Bold,
    )

    for (joint in JointType.entries) {
        val active = state.jointType == joint
        val spec = JointSpecs.specFor(joint)
        val masteredStars = state.masteredStarsByJoint[joint.id] ?: 0
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .semantics { contentDescription = "joint_card_${joint.id}" }
                .clip(RoundedCornerShape(13.dp))
                .background(if (active) MortisePalette.ParchmentElevated else MortisePalette.ParchmentCard)
                .border(
                    width = if (active) 2.dp else 1.dp,
                    color = if (active) MortisePalette.CinnabarSeal else MortisePalette.BorderWarm,
                    shape = RoundedCornerShape(13.dp),
                )
                .clickable { MortiseStudioStore.selectJoint(joint) }
                .padding(horizontal = 12.dp, vertical = 9.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f),
                ) {
                    Text(
                        text = joint.displayNameZh,
                        color = MortisePalette.WalnutInk,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold,
                    )
                    if (masteredStars > 0) {
                        Spacer(Modifier.width(6.dp))
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .background(MortisePalette.JadeSoft)
                                .padding(horizontal = 6.dp, vertical = 2.dp),
                        ) {
                            Text(
                                text = "已通 ${"★".repeat(masteredStars)}",
                                color = MortisePalette.JadeOk,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                            )
                        }
                    }
                }
                Text(
                    text = "★".repeat(joint.difficultyStars),
                    color = MortisePalette.BrassAccent,
                    fontSize = 13.5.sp,
                )
            }
            Spacer(Modifier.height(2.dp))
            Text(
                text = if (spec.culturalSourceZh.isNotBlank()) {
                    "${joint.eraTag} · ${spec.culturalSourceZh}"
                } else {
                    joint.eraTag
                },
                color = MortisePalette.WalnutMuted,
                fontSize = 12.5.sp,
                fontWeight = FontWeight.Medium,
            )
            if (active) {
                Spacer(Modifier.height(5.dp))
                Text(
                    text = spec.structureRuleZh.ifBlank { joint.craftNote },
                    color = MortisePalette.WalnutSecondary,
                    fontSize = 13.sp,
                    lineHeight = 17.5.sp,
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

    // Progress header card with Blind Exam + Hint / Step-Solve / Reset
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(13.dp))
            .background(MortisePalette.ParchmentElevated)
            .border(1.dp, MortisePalette.BorderWarm, RoundedCornerShape(13.dp))
            .padding(horizontal = 11.dp, vertical = 9.dp),
        verticalArrangement = Arrangement.spacedBy(7.dp),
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
                    fontSize = 15.5.sp,
                    fontWeight = FontWeight.Bold,
                )
                Text(
                    text = progressText,
                    color = if (isReasm) MortisePalette.JadeOk else MortisePalette.WalnutSecondary,
                    fontSize = 12.5.sp,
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

        // Blind Exam toggle (素木盲考：关闭黄铜钥匙颜色提示与自动示范)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(9.dp))
                .background(if (state.blindExamMode) MortisePalette.AmberSoft else MortisePalette.ParchmentCard)
                .padding(horizontal = 9.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "素木盲考模式",
                    color = if (state.blindExamMode) MortisePalette.AmberWarn else MortisePalette.WalnutInk,
                    fontSize = 13.5.sp,
                    fontWeight = FontWeight.Bold,
                )
                Text(
                    text = if (state.blindExamMode) "隐藏黄铜色与提示 · 纯几何独立冲三星" else "常规：拉丝黄铜标识钥匙件",
                    color = MortisePalette.WalnutMuted,
                    fontSize = 11.5.sp,
                )
            }
            Switch(
                checked = state.blindExamMode,
                onCheckedChange = { MortiseStudioStore.toggleBlindExamMode(it) },
                colors = MortisePalette.switchColors(),
                modifier = Modifier.semantics { contentDescription = "switch_blind_exam" },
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
                enabled = !state.blindExamMode,
                modifier = Modifier.weight(1f),
                onClick = { MortiseStudioStore.requestSolverHint() },
            )
            SmallCraftButton(
                label = if (isReasm) "示范装回" else "示范解扣",
                semanticId = "btn_challenge_step",
                accent = false,
                jade = !state.blindExamMode,
                enabled = !state.blindExamMode,
                modifier = Modifier.weight(1f),
                onClick = { MortiseStudioStore.executeNextSolverStep() },
            )
            SmallCraftButton(
                label = "重置",
                semanticId = "btn_challenge_reset",
                accent = true,
                modifier = Modifier.weight(0.75f),
                onClick = { MortiseStudioStore.resetAssemblyView() },
            )
        }
        if (!state.blindExamMode) {
            Text(
                text = "注：使用“示范”仅作教学演练，不计入自主三星；重置后独立拆装可获三星。",
                color = MortisePalette.WalnutMuted,
                fontSize = 11.sp,
            )
        }
    }

    // Dark-Lock & Future-Deadlock Causal Diagnosis Card
    state.blockedFeedback?.let { fb ->
        BlockedDiagnosisCard(state = state, fb = fb)
    }

    // Star-Rating Victory Card: Disassembly Complete -> One-Tap Reverse Reassembly
    if (phase == ChallengePhase.DISASSEMBLY_COMPLETE) {
        val rating = session.disassemblyRating
        val isGuided = rating?.guidedDemoUsed == true
        val stars = rating?.stars ?: 0
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(if (isGuided) MortisePalette.BrassSoft else MortisePalette.JadeSoft)
                .border(2.dp, if (isGuided) MortisePalette.BrassAccent else MortisePalette.JadeOk, RoundedCornerShape(14.dp))
                .padding(11.dp),
            verticalArrangement = Arrangement.spacedBy(7.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = if (isGuided) "示范演练完成 · 不计三星" else "拆解通关 · ${rating?.gradeZh ?: "通关"}",
                    color = if (isGuided) MortisePalette.WalnutInk else MortisePalette.JadeOk,
                    fontSize = 15.5.sp,
                    fontWeight = FontWeight.Bold,
                )
                Text(
                    text = if (isGuided) "演练" else "★".repeat(stars) + "☆".repeat((3 - stars).coerceAtLeast(0)),
                    color = MortisePalette.BrassAccent,
                    fontSize = if (isGuided) 13.5.sp else 17.sp,
                    fontWeight = FontWeight.Bold,
                )
            }
            if (rating != null) {
                Text(
                    text = rating.summaryZh,
                    color = MortisePalette.WalnutInk,
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.Medium,
                )
            }
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .semantics { contentDescription = "btn_start_reassembly" }
                    .clip(RoundedCornerShape(10.dp))
                    .background(MortisePalette.JadeOk)
                    .clickable { MortiseStudioStore.startReassemblyChallenge() }
                    .padding(vertical = 10.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = "一键开启逆向重装挑战 →",
                    color = MortisePalette.ParchmentElevated,
                    fontSize = 14.5.sp,
                    fontWeight = FontWeight.Bold,
                )
            }
        }
    } else if (phase == ChallengePhase.MASTER_COMPLETE) {
        val rating = session.masterRating
        val isGuided = rating?.guidedDemoUsed == true
        val stars = rating?.stars ?: 0
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(MortisePalette.BrassSoft)
                .border(2.dp, MortisePalette.BrassAccent, RoundedCornerShape(14.dp))
                .padding(11.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = if (isGuided) "拆装演练完成 · 归位冲三星" else "拆装大师通关 · ${rating?.gradeZh ?: "匠师"}",
                    color = MortisePalette.WalnutInk,
                    fontSize = 15.5.sp,
                    fontWeight = FontWeight.Bold,
                )
                Text(
                    text = if (isGuided) "演练" else "★".repeat(stars) + "☆".repeat((3 - stars).coerceAtLeast(0)),
                    color = MortisePalette.CinnabarSeal,
                    fontSize = if (isGuided) 13.5.sp else 17.sp,
                    fontWeight = FontWeight.Bold,
                )
            }
            if (rating != null) {
                Text(
                    text = rating.summaryZh,
                    color = MortisePalette.WalnutSecondary,
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.Medium,
                )
            }
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .semantics { contentDescription = "btn_master_replay" }
                    .clip(RoundedCornerShape(10.dp))
                    .background(MortisePalette.WalnutInk)
                    .clickable { MortiseStudioStore.resetAssemblyView() }
                    .padding(vertical = 9.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = "还原合拢 · 再战一局",
                    color = MortisePalette.ParchmentElevated,
                    fontSize = 14.5.sp,
                    fontWeight = FontWeight.Bold,
                )
            }
        }
    }

    // Step 1: Compact 2-column timber component grid
    Text(
        text = if (isReasm) "1. 选择待装回构件（共 ${state.removedParts.size} 件在外）" else "1. 选择在位构件（中窗点选同步）",
        color = MortisePalette.WalnutSecondary,
        fontSize = 13.5.sp,
        fontWeight = FontWeight.Bold,
    )

    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        for (rowParts in parts.chunked(2)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                for (part in rowParts) {
                    val isOutside = part.id in state.removedParts
                    val canInteract = if (isReasm) isOutside else !isOutside
                    val isSelected = part.id == state.selectedPartId && canInteract
                    val isHinted = state.activeHint?.partId == part.id && canInteract
                    val isFutureLocked = !state.blindExamMode && state.blockedFeedback?.futureBlockedPartIds?.contains(part.id) == true
                    val isDoneBadge = if (isReasm) !isOutside else isOutside
                    val swatchSpecies = if (state.blindExamMode) {
                        WoodSpecies.MAPLE
                    } else {
                        part.species
                    }

                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .semantics { contentDescription = "part_select_${part.id}" }
                            .clip(RoundedCornerShape(11.dp))
                            .background(
                                when {
                                    isFutureLocked -> MortisePalette.AmberSoft
                                    isDoneBadge || isHinted -> MortisePalette.JadeSoft
                                    isSelected -> MortisePalette.ParchmentElevated
                                    else -> MortisePalette.ParchmentCard
                                },
                            )
                            .border(
                                width = if (isSelected || isHinted || isFutureLocked) 2.dp else 1.dp,
                                color = when {
                                    isFutureLocked -> MortisePalette.AmberWarn
                                    isDoneBadge || isHinted -> MortisePalette.JadeOk
                                    isSelected -> MortisePalette.CinnabarSeal
                                    else -> MortisePalette.BorderWarm
                                },
                                shape = RoundedCornerShape(11.dp),
                            )
                            .clickable(enabled = canInteract) { MortiseStudioStore.selectPart(part.id) }
                            .padding(horizontal = 9.dp, vertical = 7.dp),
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
                                        .size(11.dp)
                                        .clip(CircleShape)
                                        .background(MortisePalette.swatchFor(swatchSpecies))
                                        .border(1.dp, MortisePalette.WalnutInk.copy(alpha = 0.35f), CircleShape),
                                )
                                Spacer(Modifier.width(5.dp))
                                Text(
                                    text = if (state.blindExamMode) "构件 ${state.assembly.parts.indexOf(part) + 1}"
                                    else part.displayNameZh.substringAfter("·", part.displayNameZh),
                                    color = MortisePalette.WalnutInk,
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.Bold,
                                )
                            }
                            Text(
                                text = when {
                                    isFutureLocked -> "将锁死"
                                    isReasm && !isOutside -> "归位"
                                    !isReasm && isOutside -> "已解"
                                    isHinted -> "推荐"
                                    isSelected -> "选中"
                                    isReasm -> "待装"
                                    else -> "在位"
                                },
                                color = when {
                                    isFutureLocked -> MortisePalette.AmberWarn
                                    isDoneBadge || isHinted -> MortisePalette.JadeOk
                                    isSelected -> MortisePalette.CinnabarSeal
                                    else -> MortisePalette.WalnutMuted
                                },
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.Bold,
                            )
                        }
                        Spacer(Modifier.height(2.dp))
                        Text(
                            text = when {
                                !isReasm && isOutside -> "沿 ${state.removedParts[part.id]?.code} 抽出"
                                isReasm && isOutside -> "原沿 ${state.removedParts[part.id]?.code} 抽出"
                                state.blindExamMode -> "素木"
                                else -> part.species.displayNameZh
                            },
                            color = if (isDoneBadge) MortisePalette.JadeOk else MortisePalette.WalnutMuted,
                            fontSize = 11.5.sp,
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
        text = if (isReasm) "2. 沿轴推回归位（一步之后防死锁）" else "2. 六轴试抽（或中窗直手拖拉）",
        color = MortisePalette.WalnutSecondary,
        fontSize = 13.5.sp,
        fontWeight = FontWeight.Bold,
    )

    val axisPairs = listOf(
        PullAxis.NEG_X to PullAxis.POS_X,
        PullAxis.NEG_Y to PullAxis.POS_Y,
        PullAxis.NEG_Z to PullAxis.POS_Z,
    )
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        for ((neg, pos) in axisPairs) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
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
private fun BlockedDiagnosisCard(
    state: MortiseStudioUiState,
    fb: BlockedFeedback,
) {
    val accent = if (fb.isOrderTrap) MortisePalette.AmberWarn else MortisePalette.CinnabarSeal
    val bg = if (fb.isOrderTrap) MortisePalette.AmberSoft else MortisePalette.CinnabarSoft
    val patchArea = fb.contactPatch?.areaMm2 ?: 0f

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .semantics { contentDescription = "card_dark_lock_diagnosis" }
            .clip(RoundedCornerShape(13.dp))
            .background(bg)
            .border(1.5.dp, accent, RoundedCornerShape(13.dp))
            .padding(horizontal = 11.dp, vertical = 9.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = if (fb.isOrderTrap) "一步之后死锁预警" else "见榫透视 · 暗锁诊断",
                color = accent,
                fontSize = 14.sp,
                fontWeight = FontWeight.Bold,
            )
            if (patchArea > 0.5f && !fb.isOrderTrap) {
                Text(
                    text = "抵紧面 ${String.format(Locale.US, "%.0f", patchArea)} mm²",
                    color = MortisePalette.WalnutInk,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                )
            }
        }
        if (fb.isOrderTrap) {
            Text(
                text = if (state.blindExamMode) "此次装入会锁住其余构件。" else fb.futureBlockedSummaryZh,
                color = MortisePalette.WalnutInk,
                fontSize = 12.5.sp,
                lineHeight = 17.sp,
                fontWeight = FontWeight.Medium,
            )
        } else {
            val diag = fb.lockDiagnosis
            val text = if (state.blindExamMode) "沿 ${fb.axis.code} 遇阻。" else if (diag != null && diag.summaryZh.isNotBlank()) {
                diag.summaryZh
            } else {
                "沿 ${fb.axis.code} 被【${fb.blockedByNameZh}】抵紧，轴向微动 ${String.format(Locale.US, "%.2f", fb.freeTravelMm)} mm（中窗已自动半透明展示内部暗榫）"
            }
            Text(
                text = text,
                color = MortisePalette.WalnutInk,
                fontSize = 12.5.sp,
                lineHeight = 17.sp,
                fontWeight = FontWeight.Medium,
            )
            if (!state.blindExamMode && diag != null && diag.unlockChain.isNotEmpty()) {
                val stepsPreview = diag.unlockChain.take(2).joinToString(" → ") { step ->
                    val name = state.assembly.partById(step.partId)?.displayNameZh?.substringAfter("·") ?: step.partId
                    "$name(${step.axis.code})"
                }
                Text(
                    text = "建议解锁链：$stepsPreview",
                    color = MortisePalette.JadeOk,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                )
            }
        }
    }
}

@Composable
private fun CraftCommissionsTabBody(state: MortiseStudioUiState) {
    val context = LocalContext.current
    val doneCount = state.completedCommissions.size

    // Summary header card
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(13.dp))
            .background(MortisePalette.ParchmentElevated)
            .border(1.dp, MortisePalette.BorderWarm, RoundedCornerShape(13.dp))
            .padding(horizontal = 12.dp, vertical = 9.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "工程造物工单（真参数约束）",
                color = MortisePalette.WalnutInk,
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold,
            )
            Text(
                text = "达标 $doneCount/${CommissionId.entries.size}",
                color = if (doneCount == CommissionId.entries.size) MortisePalette.JadeOk else MortisePalette.BrassAccent,
                fontSize = 13.5.sp,
                fontWeight = FontWeight.Bold,
            )
        }
        Text(
            text = "选定工单后在右窗调节木料截面、倾角与打印公差，所有约束基于真实几何实时核验。",
            color = MortisePalette.WalnutMuted,
            fontSize = 12.sp,
            lineHeight = 16.5.sp,
        )
    }

    // 3 real Design Commissions
    for (report in state.commissionReports) {
        val selected = state.activeCommissionId == report.id
        val isCompletedBefore = report.id.id in state.completedCommissions
        val isPassedNow = report.passed
        val borderColor = when {
            isPassedNow -> MortisePalette.JadeOk
            selected -> MortisePalette.CinnabarSeal
            else -> MortisePalette.BorderWarm
        }
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .semantics { contentDescription = "commission_card_${report.id.id}" }
                .clip(RoundedCornerShape(13.dp))
                .background(if (isPassedNow) MortisePalette.JadeSoft else if (selected) MortisePalette.ParchmentElevated else MortisePalette.ParchmentCard)
                .border(if (selected || isPassedNow) 2.dp else 1.dp, borderColor, RoundedCornerShape(13.dp))
                .clickable { MortiseStudioStore.selectCommission(report.id) }
                .padding(horizontal = 11.dp, vertical = 9.dp),
            verticalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = report.id.titleZh,
                    color = MortisePalette.WalnutInk,
                    fontSize = 14.5.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f),
                )
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(7.dp))
                        .background(
                            when {
                                isPassedNow -> MortisePalette.JadeOk
                                isCompletedBefore -> MortisePalette.BrassSoft
                                else -> MortisePalette.ParchmentInset
                            },
                        )
                        .padding(horizontal = 7.dp, vertical = 3.dp),
                ) {
                    Text(
                        text = when {
                            isPassedNow -> "当前达标 ✓"
                            isCompletedBefore -> "曾达标"
                            state.jointType == report.id.targetJoint -> "调参中"
                            else -> "点击载入"
                        },
                        color = if (isPassedNow) MortisePalette.ParchmentElevated else MortisePalette.WalnutInk,
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.Bold,
                    )
                }
            }
            Text(
                text = report.briefZh,
                color = MortisePalette.WalnutSecondary,
                fontSize = 12.sp,
                lineHeight = 16.sp,
            )
            // Live checklist items (always expanded for active/matching joint)
            if (selected || state.jointType == report.id.targetJoint) {
                Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    for (item in report.checks) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = "${if (item.passed) "✓" else "○"} ${item.labelZh}",
                                color = if (item.passed) MortisePalette.JadeOk else MortisePalette.WalnutSecondary,
                                fontSize = 12.sp,
                                fontWeight = if (item.passed) FontWeight.Bold else FontWeight.Medium,
                                modifier = Modifier.weight(1f),
                            )
                            Text(
                                text = "${item.actualZh} / ${item.targetZh}",
                                color = if (item.passed) MortisePalette.JadeOk else MortisePalette.CinnabarSeal,
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                    }
                }
            }
        }
    }

    // 5-Step FDM Print Tolerance Calibration Pack Card
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(13.dp))
            .background(MortisePalette.ParchmentElevated)
            .border(1.5.dp, MortisePalette.BrassAccent.copy(alpha = 0.7f), RoundedCornerShape(13.dp))
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(
            text = "3D 打印 5 档公差校准套装",
            color = MortisePalette.WalnutInk,
            fontSize = 14.5.sp,
            fontWeight = FontWeight.Bold,
        )
        Text(
            text = "为当前【${state.jointType.displayNameZh}】一键打包 0.10 / 0.15 / 0.20 / 0.25 / 0.30 mm 五档全套流形 STL + calibration.csv，实机打印试配一锤定音。",
            color = MortisePalette.WalnutMuted,
            fontSize = 12.sp,
            lineHeight = 16.5.sp,
        )
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .semantics { contentDescription = "btn_craft_export_fit_pack" }
                .clip(RoundedCornerShape(10.dp))
                .background(if (state.exportInProgress) MortisePalette.WalnutMuted else MortisePalette.WalnutInk)
                .border(1.dp, MortisePalette.BrassAccent, RoundedCornerShape(10.dp))
                .clickable(enabled = !state.exportInProgress) {
                    MortiseStudioStore.exportFitCalibrationPack(context)
                }
                .padding(vertical = 9.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = if (state.exportInProgress) "后台打包中…" else "导出 5 档打印公差套装 (.ZIP)",
                color = MortisePalette.ParchmentElevated,
                fontSize = 14.sp,
                fontWeight = FontWeight.Bold,
            )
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
            .clip(RoundedCornerShape(10.dp))
            .background(bg)
            .border(if (highlighted && enabled) 2.dp else 1.dp, border, RoundedCornerShape(10.dp))
            .clickable(enabled = enabled, onClick = onClick)
            .padding(vertical = 9.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = if (highlighted && enabled) "★ ${axis.labelZh}" else axis.labelZh,
            color = fg,
            fontSize = 14.sp,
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
    enabled: Boolean = true,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val bg = when {
        !enabled -> MortisePalette.ParchmentInset
        accent -> MortisePalette.CinnabarSeal
        jade -> MortisePalette.JadeOk
        else -> MortisePalette.ParchmentInset
    }
    val fg = when {
        !enabled -> MortisePalette.WalnutMuted.copy(alpha = 0.55f)
        accent || jade -> MortisePalette.ParchmentElevated
        else -> MortisePalette.WalnutInk
    }
    Box(
        modifier = modifier
            .semantics { contentDescription = semanticId }
            .clip(RoundedCornerShape(9.dp))
            .background(bg)
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 9.dp, vertical = 7.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            color = fg,
            fontSize = 13.sp,
            fontWeight = FontWeight.Bold,
        )
    }
}
