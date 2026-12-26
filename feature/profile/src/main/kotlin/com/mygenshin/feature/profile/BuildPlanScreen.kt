package com.mygenshin.feature.profile

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.mygenshin.core.designsystem.icon.GsIcons
import com.mygenshin.core.designsystem.theme.GsTheme
import com.mygenshin.core.designsystem.theme.GsThemeConfig
import com.mygenshin.core.designsystem.theme.GsThemeMode
import com.mygenshin.core.model.BuildPlan
import com.mygenshin.core.model.BuildPlanCalculator
import com.mygenshin.core.model.BuildPlanRepository
import com.mygenshin.core.model.BuildPlanResinSchedule
import com.mygenshin.core.model.BuildPlanResinScheduler
import com.mygenshin.core.model.BuildPlanTargetType
import com.mygenshin.core.model.DayOfWeekKey
import com.mygenshin.core.model.ElementType
import com.mygenshin.core.model.MaterialDeficit
import com.mygenshin.core.model.MaterialRequirement
import com.mygenshin.core.model.Rarity
import com.mygenshin.core.model.WikiRepository
import com.mygenshin.core.ui.GsActionIcon
import com.mygenshin.core.ui.GsAvatar
import com.mygenshin.core.ui.GsAvatarSize
import com.mygenshin.core.ui.GsCard
import com.mygenshin.core.ui.GsChip
import com.mygenshin.core.ui.GsEmptyState
import com.mygenshin.core.ui.GsNetworkImage
import com.mygenshin.core.ui.GsPage
import com.mygenshin.core.ui.GsPreviewSurface
import com.mygenshin.core.ui.GsSectionHeader
import com.mygenshin.core.ui.gsDialogSurface
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.overlay.OverlayDialog
import top.yukonga.miuix.kmp.squircle.squircleBackground
import top.yukonga.miuix.kmp.squircle.squircleClip
import top.yukonga.miuix.kmp.theme.MiuixTheme
import java.text.NumberFormat
import java.util.Locale

@Composable
fun BuildPlanRoute(
    buildPlanRepository: BuildPlanRepository,
    onBack: () -> Unit,
    onOpenCharacter: (String) -> Unit,
    onOpenWeapon: (Int) -> Unit,
    wikiRepository: WikiRepository? = null,
    ownedInventoryFlow: Flow<Map<Int, Int>> = flowOf(emptyMap()),
    onUpdateOwnedCount: suspend (materialId: Int, count: Int) -> Unit = { _, _ -> },
    onClearInventory: suspend () -> Unit = {},
) {
    val viewModel: BuildPlanViewModel = viewModel(
        factory = BuildPlanViewModel.factory(
            buildPlanRepository = buildPlanRepository,
            wikiRepository = wikiRepository,
            ownedInventoryFlow = ownedInventoryFlow,
            onUpdateOwnedCount = onUpdateOwnedCount,
            onClearInventory = onClearInventory,
        ),
    )
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    BuildPlanScreen(
        state = state,
        onAction = { action ->
            when (action) {
                is BuildPlanAction.OpenCharacter -> onOpenCharacter(action.characterId)
                is BuildPlanAction.OpenWeapon -> onOpenWeapon(action.weaponId)
                BuildPlanAction.Back -> onBack()
                else -> viewModel.onAction(action)
            }
        },
    )
}

@Composable
fun BuildPlanScreen(
    state: BuildPlanUiState,
    onAction: (BuildPlanAction) -> Unit,
) {
    val schedule = remember(state.plans, state.schedule, state.ownedInventory) {
        state.schedule ?: if (state.plans.isEmpty()) {
            null
        } else {
            BuildPlanResinScheduler.computeSchedule(
                plans = state.plans,
                dailyDomains = emptyList(),
                materialsById = emptyMap(),
                ownedInventory = state.ownedInventory,
            )
        }
    }
    Scaffold(containerColor = MiuixTheme.colorScheme.surface) { inner ->
        GsPage(
            title = "养成计划",
            contentPadding = inner,
        ) {
            if (state.plans.isEmpty()) {
                item(key = "empty") {
                    GsCard {
                        GsEmptyState(
                            title = "暂无养成计划",
                            description = "在图鉴角色或武器详情页点击「加入养成计划」即可自动汇总材料",
                            icon = GsIcons.Bookmark,
                        )
                    }
                }
            } else {
                if (schedule != null) {
                    item(key = "resin_summary") {
                        ResinScheduleSummaryCard(schedule = schedule)
                    }
                    item(key = "weekly_roadmap_header") {
                        GsSectionHeader(title = "每周清体路线图")
                    }
                    item(key = "weekly_roadmap_card") {
                        WeeklyResinRoadmapCard(
                            schedule = schedule,
                            selectedDay = state.selectedDay,
                            onSelectDay = { onAction(BuildPlanAction.SelectDay(it)) },
                        )
                    }
                }
                item(key = "materials_header") {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(end = GsTheme.spacing.pageHorizontal),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(modifier = Modifier.weight(1f)) {
                            GsSectionHeader(title = "材料缺口与 3合1 合成")
                        }
                        if (state.ownedInventory.isNotEmpty()) {
                            Text(
                                text = "清空库存",
                                modifier = Modifier
                                    .squircleClip(GsTheme.shapes.tag)
                                    .clickable { onAction(BuildPlanAction.ClearInventory) }
                                    .padding(horizontal = 8.dp, vertical = 4.dp),
                                style = MiuixTheme.textStyles.footnote2,
                                color = MiuixTheme.colorScheme.primary,
                            )
                        }
                    }
                }
                item(key = "materials_card") {
                    GsCard {
                        val deficits = schedule?.materials.orEmpty()
                        if (deficits.isEmpty()) {
                            Text(
                                text = "当前计划暂无材料需求",
                                style = MiuixTheme.textStyles.body2,
                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                            )
                        } else {
                            deficits.forEachIndexed { index, deficit ->
                                if (index > 0) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(vertical = GsTheme.spacing.xs)
                                            .height(1.dp)
                                            .background(MiuixTheme.colorScheme.dividerLine),
                                    )
                                }
                                MaterialDeficitRow(
                                    deficit = deficit,
                                    onUpdateOwned = { nextCount ->
                                        onAction(
                                            BuildPlanAction.UpdateOwnedCount(
                                                materialId = deficit.materialId,
                                                count = nextCount,
                                            ),
                                        )
                                    },
                                )
                            }
                        }
                    }
                }
                item(key = "plans_header") {
                    GsSectionHeader(title = "进行中计划 (${state.plans.size})")
                }
                items(state.plans, key = { "plan_${it.id}" }) { plan ->
                    BuildPlanCard(
                        plan = plan,
                        onClick = {
                            when (plan.targetType) {
                                BuildPlanTargetType.CHARACTER ->
                                    onAction(BuildPlanAction.OpenCharacter(plan.targetId))
                                BuildPlanTargetType.WEAPON ->
                                    plan.targetId.toIntOrNull()?.let {
                                        onAction(BuildPlanAction.OpenWeapon(it))
                                    }
                            }
                        },
                        onDelete = { onAction(BuildPlanAction.RequestDelete(plan)) },
                    )
                }
            }
        }

        OverlayDialog(
            show = state.pendingDelete != null,
            title = "删除养成计划",
            summary = state.pendingDelete?.let { "确认删除「${it.targetName}」的养成计划？" }.orEmpty(),
            onDismissRequest = { onAction(BuildPlanAction.DismissDelete) },
            surface = gsDialogSurface(),
        ) {
            val pending = state.pendingDelete
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(GsTheme.spacing.md),
            ) {
                TextButton(
                    text = "取消",
                    onClick = { onAction(BuildPlanAction.DismissDelete) },
                    modifier = Modifier.weight(1f),
                    colors = ButtonDefaults.textButtonColors(),
                )
                TextButton(
                    text = "删除",
                    onClick = {
                        if (pending != null) {
                            onAction(BuildPlanAction.ConfirmDelete(pending.id))
                        }
                    },
                    modifier = Modifier.weight(1f),
                    colors = ButtonDefaults.textButtonColorsPrimary(),
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ResinScheduleSummaryCard(schedule: BuildPlanResinSchedule) {
    val colorScheme = MiuixTheme.colorScheme
    val spacing = GsTheme.spacing
    GsCard {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "剩余体力与清体估算",
                    style = MiuixTheme.textStyles.footnote1,
                    color = colorScheme.onSurfaceVariantSummary,
                )
                Text(
                    text = if (schedule.totalResinNeeded == 0) {
                        "已全部凑齐"
                    } else {
                        "${formatPlanMaterialCount(schedule.totalResinNeeded)} 树脂 · 约 ${schedule.estimatedDays} 天"
                    },
                    style = GsTheme.emphasized(MiuixTheme.textStyles.title3, FontWeight.Bold).copy(
                        fontFeatureSettings = "tnum",
                    ),
                    color = if (schedule.totalResinNeeded == 0) colorScheme.primary else colorScheme.onSurface,
                )
            }
            Box(
                modifier = Modifier
                    .squircleBackground(colorScheme.primaryContainer, GsTheme.shapes.tag)
                    .padding(horizontal = 10.dp, vertical = 4.dp),
            ) {
                Text(
                    text = "180 体力/天",
                    style = MiuixTheme.textStyles.footnote2,
                    color = colorScheme.onPrimaryContainer,
                )
            }
        }
        if (schedule.resinBreakdown.isNotEmpty()) {
            Spacer(Modifier.height(spacing.sm))
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                schedule.resinBreakdown.forEach { item ->
                    Box(
                        modifier = Modifier
                            .squircleBackground(colorScheme.surfaceContainerHigh, GsTheme.shapes.tag)
                            .padding(horizontal = 10.dp, vertical = 4.dp),
                    ) {
                        Text(
                            text = "${item.source.displayName} ${formatPlanMaterialCount(item.resin)}",
                            style = MiuixTheme.textStyles.footnote2.copy(fontFeatureSettings = "tnum"),
                            color = colorScheme.onSurface,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun WeeklyResinRoadmapCard(
    schedule: BuildPlanResinSchedule,
    selectedDay: DayOfWeekKey,
    onSelectDay: (DayOfWeekKey) -> Unit,
) {
    val colorScheme = MiuixTheme.colorScheme
    val spacing = GsTheme.spacing
    val today = remember { currentGenshinDayOfWeek() }
    val dayPlan = remember(schedule, selectedDay) {
        schedule.weeklySchedule.firstOrNull { it.dayOfWeek == selectedDay }
    }

    GsCard {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            DayOfWeekKey.entries.forEach { day ->
                val count = schedule.weeklySchedule
                    .firstOrNull { it.dayOfWeek == day }
                    ?.domains
                    ?.size
                    ?: 0
                val label = buildString {
                    append(day.displayName)
                    if (day == today) append("·今")
                    if (count > 0) append(" ($count)")
                }
                GsChip(
                    label = label,
                    selected = day == selectedDay,
                    onClick = { onSelectDay(day) },
                )
            }
        }
        Spacer(Modifier.height(spacing.md))
        val domains = dayPlan?.domains.orEmpty()
        if (domains.isEmpty()) {
            Text(
                text = dayPlan?.fallback?.ifBlank { "当日无必刷秘境，建议优先清理世界 Boss、周本或地脉花。" }
                    ?: "当日无必刷秘境，建议优先清理世界 Boss、周本或地脉花。",
                style = MiuixTheme.textStyles.body2,
                color = colorScheme.onSurfaceVariantSummary,
            )
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                domains.forEach { domain ->
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .squircleBackground(colorScheme.surfaceContainerHigh, GsTheme.shapes.cardInner)
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = domain.domainName,
                                style = GsTheme.emphasized(MiuixTheme.textStyles.main, FontWeight.SemiBold),
                                color = colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                            Text(
                                text = domain.targetNames.joinToString(" · "),
                                style = MiuixTheme.textStyles.footnote2,
                                color = colorScheme.primary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        Text(
                            text = domain.deficits.joinToString("  ·  ") {
                                "${it.name} 缺 ${formatPlanMaterialCount(it.remainingDeficit)}"
                            },
                            style = MiuixTheme.textStyles.footnote2.copy(fontFeatureSettings = "tnum"),
                            color = colorScheme.onSurfaceVariantSummary,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun MaterialDeficitRow(
    deficit: MaterialDeficit,
    onUpdateOwned: (Int) -> Unit,
) {
    val spacing = GsTheme.spacing
    val colorScheme = MiuixTheme.colorScheme
    val step = when {
        deficit.materialId == BuildPlanCalculator.MORA_ITEM_ID -> 50_000
        deficit.requiredCount >= 100 -> 10
        else -> 1
    }
    val done = deficit.remainingDeficit == 0

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            BuildPlanMaterialSwatch(
                icon = deficit.icon,
                rarity = deficit.rarity,
                name = deficit.name,
                size = 40.dp,
            )
            Spacer(Modifier.width(spacing.md))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = deficit.name,
                    style = GsTheme.emphasized(MiuixTheme.textStyles.main, FontWeight.Medium),
                    color = if (done) colorScheme.onSurfaceVariantSummary else colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "需 ${formatPlanMaterialCount(deficit.requiredCount)}",
                        style = MiuixTheme.textStyles.footnote2.copy(fontFeatureSettings = "tnum"),
                        color = colorScheme.onSurfaceVariantSummary,
                    )
                    if (deficit.craftedFromLowerCount > 0) {
                        Text(
                            text = "3合1 +${formatPlanMaterialCount(deficit.craftedFromLowerCount)}",
                            style = MiuixTheme.textStyles.footnote2.copy(fontFeatureSettings = "tnum"),
                            color = colorScheme.primary,
                        )
                    }
                    if (deficit.targetNames.isNotEmpty()) {
                        Text(
                            text = deficit.targetNames.take(2).joinToString("·"),
                            style = MiuixTheme.textStyles.footnote2,
                            color = colorScheme.onSurfaceVariantSummary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
            Spacer(Modifier.width(spacing.sm))
            Text(
                text = if (done) "已齐" else "缺 ${formatPlanMaterialCount(deficit.remainingDeficit)}",
                style = GsTheme.emphasized(MiuixTheme.textStyles.footnote1, FontWeight.SemiBold).copy(
                    fontFeatureSettings = "tnum",
                ),
                color = if (done) colorScheme.primary else colorScheme.onSurface,
                maxLines = 1,
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "已有 ${formatPlanMaterialCount(deficit.ownedCount)}",
                style = MiuixTheme.textStyles.footnote2.copy(fontFeatureSettings = "tnum"),
                color = colorScheme.onSurfaceVariantSummary,
            )
            InventoryActionPill(
                label = "−${if (step >= 10_000) "${step / 10_000}万" else "$step"}",
                enabled = deficit.ownedCount > 0,
                onClick = { onUpdateOwned((deficit.ownedCount - step).coerceAtLeast(0)) },
            )
            InventoryActionPill(
                label = "+${if (step >= 10_000) "${step / 10_000}万" else "$step"}",
                enabled = true,
                onClick = { onUpdateOwned(deficit.ownedCount + step) },
            )
            if (!done) {
                InventoryActionPill(
                    label = "凑齐",
                    highlighted = true,
                    enabled = true,
                    onClick = {
                        val neededOwned = (deficit.requiredCount - deficit.craftedFromLowerCount).coerceAtLeast(0)
                        onUpdateOwned(neededOwned)
                    },
                )
            }
        }
    }
}

@Composable
private fun InventoryActionPill(
    label: String,
    enabled: Boolean,
    highlighted: Boolean = false,
    onClick: () -> Unit,
) {
    val colorScheme = MiuixTheme.colorScheme
    Box(
        modifier = Modifier
            .squircleClip(GsTheme.shapes.tag)
            .squircleBackground(
                color = if (highlighted) colorScheme.primaryContainer else colorScheme.surfaceContainerHigh,
                cornerRadius = GsTheme.shapes.tag,
            )
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 9.dp, vertical = 4.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            style = MiuixTheme.textStyles.footnote2.copy(fontFeatureSettings = "tnum"),
            color = when {
                !enabled -> colorScheme.onSurfaceVariantSummary.copy(alpha = 0.45f)
                highlighted -> colorScheme.onPrimaryContainer
                else -> colorScheme.onSurface
            },
            maxLines = 1,
        )
    }
}

@Composable
private fun BuildPlanCard(
    plan: BuildPlan,
    onClick: () -> Unit,
    onDelete: () -> Unit,
) {
    val spacing = GsTheme.spacing
    GsCard(onClick = onClick) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            GsAvatar(
                name = plan.targetName,
                rarity = plan.rarity,
                element = if (plan.targetType == BuildPlanTargetType.CHARACTER) plan.element else null,
                size = GsAvatarSize.Medium,
                image = {
                    GsNetworkImage(
                        icon = plan.targetIcon,
                        contentDescription = plan.targetName,
                        modifier = Modifier.fillMaxSize(),
                        fallback = {
                            Text(
                                text = plan.targetName.take(1),
                                style = GsTheme.emphasized(MiuixTheme.textStyles.title3, FontWeight.SemiBold),
                                color = GsTheme.colors.onRarity,
                                maxLines = 1,
                            )
                        },
                    )
                },
            )
            Spacer(Modifier.width(spacing.md))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = plan.targetName,
                    style = GsTheme.emphasized(MiuixTheme.textStyles.main, FontWeight.Medium),
                    color = MiuixTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = buildPlanSummary(plan),
                    style = MiuixTheme.textStyles.body2,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            GsActionIcon(
                symbol = GsIcons.Close,
                contentDescription = "删除计划",
                onClick = onDelete,
            )
        }
    }
}

private fun buildPlanSummary(plan: BuildPlan): String = when (plan.targetType) {
    BuildPlanTargetType.CHARACTER ->
        "Lv.${plan.currentLevel} → ${plan.targetLevel} · 天赋 " +
            "${plan.currentNormalLevel}/${plan.currentSkillLevel}/${plan.currentBurstLevel} → " +
            "${plan.targetNormalLevel}/${plan.targetSkillLevel}/${plan.targetBurstLevel}"
    BuildPlanTargetType.WEAPON ->
        "Lv.${plan.currentLevel} → ${plan.targetLevel}"
}

@Composable
private fun BuildPlanMaterialSwatch(
    icon: String,
    rarity: Rarity,
    name: String,
    size: androidx.compose.ui.unit.Dp,
) {
    val large = size >= 40.dp
    val radius = if (large) GsTheme.shapes.cardInner else GsTheme.shapes.tag
    Box(
        modifier = Modifier
            .size(size)
            .squircleClip(cornerRadius = radius)
            .background(GsTheme.colors.rarity(rarity).brush())
            .padding(if (large) 4.dp else 2.dp),
        contentAlignment = Alignment.Center,
    ) {
        GsNetworkImage(
            icon = icon,
            contentDescription = name,
            modifier = Modifier.fillMaxSize(),
            fallback = {
                Text(
                    text = name.take(1),
                    style = if (large) MiuixTheme.textStyles.footnote1 else MiuixTheme.textStyles.footnote2,
                    color = GsTheme.colors.onRarity,
                    maxLines = 1,
                )
            },
        )
    }
}

private fun formatPlanMaterialCount(count: Int): String =
    NumberFormat.getIntegerInstance(Locale.US).format(count)

private val previewPlans = listOf(
    BuildPlan(
        id = 1L,
        targetType = BuildPlanTargetType.CHARACTER,
        targetId = "10000052",
        targetName = "雷电将军",
        targetIcon = "UI_AvatarIcon_Shougun",
        rarity = Rarity.FIVE,
        element = ElementType.ELECTRO,
        currentLevel = 80,
        targetLevel = 90,
        currentNormalLevel = 6,
        targetNormalLevel = 9,
        currentSkillLevel = 8,
        targetSkillLevel = 9,
        currentBurstLevel = 8,
        targetBurstLevel = 10,
        requirements = listOf(
            MaterialRequirement(
                materialId = BuildPlanCalculator.MORA_ITEM_ID,
                name = "摩拉",
                icon = "UI_ItemIcon_202",
                rarity = Rarity.THREE,
                count = 420_000,
                category = "货币",
            ),
            MaterialRequirement(
                materialId = BuildPlanCalculator.HERO_WIT_ITEM_ID,
                name = "大英雄的经验",
                icon = "UI_ItemIcon_104003",
                rarity = Rarity.FOUR,
                count = 42,
                category = "经验书",
            ),
            MaterialRequirement(
                materialId = 104326,
                name = "「天光」的教导",
                icon = "UI_ItemIcon_104326",
                rarity = Rarity.FOUR,
                count = 3,
                category = "天赋培养素材",
            ),
        ),
    ),
    BuildPlan(
        id = 2L,
        targetType = BuildPlanTargetType.WEAPON,
        targetId = "11509",
        targetName = "薙草之稻光",
        targetIcon = "UI_EquipIcon_Pole_Narukami",
        rarity = Rarity.FIVE,
        currentLevel = 1,
        targetLevel = 90,
        requirements = listOf(
            MaterialRequirement(
                materialId = BuildPlanCalculator.MORA_ITEM_ID,
                name = "摩拉",
                icon = "UI_ItemIcon_202",
                rarity = Rarity.THREE,
                count = 907_000,
                category = "货币",
            ),
            MaterialRequirement(
                materialId = 114501,
                name = "狮牙斗士的枷锁",
                icon = "UI_ItemIcon_114501",
                rarity = Rarity.FOUR,
                count = 4,
                category = "武器突破素材",
            ),
        ),
    ),
)

@Preview(name = "BuildPlan Light", showBackground = true)
@Composable
private fun BuildPlanLightPreview() {
    GsPreviewSurface(dark = false) {
        BuildPlanScreen(
            state = BuildPlanUiState(plans = previewPlans),
            onAction = {},
        )
    }
}

@Preview(name = "BuildPlan Dark", showBackground = true)
@Composable
private fun BuildPlanDarkPreview() {
    GsTheme(GsThemeConfig(mode = GsThemeMode.Dark)) {
        BuildPlanScreen(
            state = BuildPlanUiState(plans = previewPlans),
            onAction = {},
        )
    }
}

@Preview(name = "BuildPlan Empty Light", showBackground = true)
@Composable
private fun BuildPlanEmptyPreview() {
    GsPreviewSurface(dark = false) {
        BuildPlanScreen(
            state = BuildPlanUiState(),
            onAction = {},
        )
    }
}
