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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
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
import com.mygenshin.core.designsystem.theme.gsClip
import com.mygenshin.core.designsystem.theme.gsBackground
import com.mygenshin.core.ui.GsText
import com.mygenshin.core.ui.GsTextButton
import com.mygenshin.core.ui.GsDialog
import com.itos.coui.layout.Scaffold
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
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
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
    var showClearInventoryDialog by remember { mutableStateOf(false) }
    var showCompletedMaterials by remember { mutableStateOf(false) }
    var expandedMaterialId by remember { mutableStateOf<Int?>(null) }

    Scaffold(containerColor = GsTheme.colorScheme.surface) { inner ->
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
                            Box(
                                modifier = Modifier
                                    .heightIn(min = 40.dp)
                                    .gsClip(GsTheme.shapes.tag)
                                    .clickable { showClearInventoryDialog = true }
                                    .padding(horizontal = 10.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                GsText(
                                    text = "清空库存",
                                    style = GsTheme.textStyles.footnote1,
                                    color = GsTheme.colorScheme.error,
                                )
                            }
                        }
                    }
                }
                item(key = "materials_card") {
                    GsCard {
                        val deficits = schedule?.materials.orEmpty()
                        val remainingItems = deficits.filter { it.remainingDeficit > 0 }
                        val completedItems = deficits.filter { it.remainingDeficit == 0 }
                        if (deficits.isEmpty()) {
                            GsText(
                                text = "当前计划暂无材料需求",
                                style = GsTheme.textStyles.body2,
                                color = GsTheme.colorScheme.onSurfaceVariantSummary,
                            )
                        } else {
                            remainingItems.forEachIndexed { index, deficit ->
                                if (index > 0) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(vertical = GsTheme.spacing.xs)
                                            .height(1.dp)
                                            .background(GsTheme.colorScheme.dividerLine),
                                    )
                                }
                                MaterialDeficitRow(
                                    deficit = deficit,
                                    expanded = expandedMaterialId == deficit.materialId,
                                    onToggleExpand = {
                                        expandedMaterialId = if (expandedMaterialId == deficit.materialId) {
                                            null
                                        } else {
                                            deficit.materialId
                                        }
                                    },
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
                            if (completedItems.isNotEmpty()) {
                                if (remainingItems.isNotEmpty()) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(vertical = GsTheme.spacing.sm)
                                            .height(1.dp)
                                            .background(GsTheme.colorScheme.dividerLine),
                                    )
                                }
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(min = 44.dp)
                                        .gsClip(GsTheme.shapes.tag)
                                        .clickable { showCompletedMaterials = !showCompletedMaterials }
                                        .padding(horizontal = 4.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    GsText(
                                        text = "已备齐 ${completedItems.size} 种材料",
                                        style = GsTheme.emphasized(GsTheme.textStyles.footnote1, FontWeight.Medium),
                                        color = GsTheme.colorScheme.primary,
                                    )
                                    GsText(
                                        text = if (showCompletedMaterials) "收起" else "展开",
                                        style = GsTheme.textStyles.footnote2,
                                        color = GsTheme.colorScheme.onSurfaceVariantSummary,
                                    )
                                }
                                if (showCompletedMaterials) {
                                    completedItems.forEachIndexed { idx, deficit ->
                                        if (idx > 0) {
                                            Box(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .padding(vertical = GsTheme.spacing.xs)
                                                    .height(1.dp)
                                                    .background(GsTheme.colorScheme.dividerLine),
                                            )
                                        }
                                        MaterialDeficitRow(
                                            deficit = deficit,
                                            expanded = expandedMaterialId == deficit.materialId,
                                            onToggleExpand = {
                                                expandedMaterialId = if (expandedMaterialId == deficit.materialId) {
                                                    null
                                                } else {
                                                    deficit.materialId
                                                }
                                            },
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

        GsDialog(
            show = showClearInventoryDialog,
            title = "清空已记录库存",
            summary = "将清空已记录的 ${state.ownedInventory.size} 项材料库存数量，所有养成计划本身不会被删除。",
            onDismissRequest = { showClearInventoryDialog = false },
            confirmText = "清空",
            confirmDanger = true,
            onConfirm = {
                showClearInventoryDialog = false
                onAction(BuildPlanAction.ClearInventory)
            },
            dismissText = "取消",
        )

        val pendingPlanDelete = state.pendingDelete
        GsDialog(
            show = pendingPlanDelete != null,
            title = "删除养成计划",
            summary = pendingPlanDelete?.let { "确认删除「${it.targetName}」的养成计划？" }.orEmpty(),
            onDismissRequest = { onAction(BuildPlanAction.DismissDelete) },
            confirmText = "删除",
            confirmDanger = true,
            onConfirm = {
                if (pendingPlanDelete != null) {
                    onAction(BuildPlanAction.ConfirmDelete(pendingPlanDelete.id))
                }
            },
            dismissText = "取消",
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ResinScheduleSummaryCard(schedule: BuildPlanResinSchedule) {
    val colorScheme = GsTheme.colorScheme
    val spacing = GsTheme.spacing
    val missingCount = schedule.materials.count { it.remainingDeficit > 0 }
    val allSatisfied = schedule.materials.all { it.remainingDeficit == 0 }
    val headline = when {
        allSatisfied -> "材料已全部凑齐"
        schedule.totalResinNeeded == 0 -> "树脂需求已满足 · 尚缺 $missingCount 种非树脂材料"
        else -> "${formatPlanMaterialCount(schedule.totalResinNeeded)} 树脂 · 约 ${schedule.estimatedDays} 天"
    }

    GsCard {
        GsText(
            text = "剩余体力与清体估算",
            style = GsTheme.textStyles.footnote1,
            color = colorScheme.onSurfaceVariantSummary,
        )
        Spacer(Modifier.height(2.dp))
        GsText(
            text = headline,
            style = GsTheme.emphasized(GsTheme.textStyles.title3, FontWeight.Bold).copy(
                fontFeatureSettings = "tnum",
            ),
            color = if (allSatisfied) colorScheme.primary else colorScheme.onSurface,
        )
        if (!allSatisfied && schedule.totalResinNeeded > 0) {
            Spacer(Modifier.height(2.dp))
            GsText(
                text = "按每日自然恢复 180 树脂估算 · 含 3合1 低阶合成折算",
                style = GsTheme.textStyles.footnote2,
                color = colorScheme.onSurfaceVariantSummary,
            )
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
                            .gsBackground(colorScheme.surfaceContainerHigh, GsTheme.shapes.tag)
                            .padding(horizontal = 10.dp, vertical = 4.dp),
                    ) {
                        GsText(
                            text = "${item.source.displayName} ${formatPlanMaterialCount(item.resin)}",
                            style = GsTheme.typography.numberCaption,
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
    val colorScheme = GsTheme.colorScheme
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
                val selected = day == selectedDay
                Column(
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .widthIn(min = 52.dp)
                        .gsClip(GsTheme.shapes.chip)
                        .gsBackground(
                            color = if (selected) colorScheme.primaryContainer else colorScheme.surfaceContainerHigh,
                            cornerRadius = GsTheme.shapes.chip,
                        )
                        .clickable { onSelectDay(day) }
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    GsText(
                        text = if (count > 0) "${day.displayName} ($count)" else day.displayName,
                        style = GsTheme.emphasized(
                            GsTheme.textStyles.footnote1,
                            if (selected) FontWeight.SemiBold else FontWeight.Normal,
                        ),
                        color = if (selected) colorScheme.onPrimaryContainer else colorScheme.onSurface,
                        maxLines = 1,
                    )
                    if (day == today) {
                        Spacer(Modifier.height(3.dp))
                        Box(
                            modifier = Modifier
                                .size(4.dp)
                                .background(
                                    color = if (selected) colorScheme.onPrimaryContainer else colorScheme.primary,
                                    shape = CircleShape,
                                ),
                        )
                    }
                }
            }
        }
        Spacer(Modifier.height(spacing.md))
        val domains = dayPlan?.domains.orEmpty()
        if (domains.isEmpty()) {
            GsText(
                text = dayPlan?.fallback?.ifBlank { "当日无必刷秘境，建议优先清理世界 Boss、周本或地脉花。" }
                    ?: "当日无必刷秘境，建议优先清理世界 Boss、周本或地脉花。",
                style = GsTheme.textStyles.body2,
                color = colorScheme.onSurfaceVariantSummary,
            )
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                domains.forEach { domain ->
                    val targetSummary = when {
                        domain.targetNames.isEmpty() -> ""
                        domain.targetNames.size == 1 -> domain.targetNames.first()
                        else -> "${domain.targetNames.first()} 等 ${domain.targetNames.size} 项"
                    }
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .gsBackground(colorScheme.surfaceContainerHigh, GsTheme.shapes.cardInner)
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            GsText(
                                text = domain.domainName,
                                style = GsTheme.emphasized(GsTheme.textStyles.main, FontWeight.SemiBold),
                                color = colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                            if (targetSummary.isNotEmpty()) {
                                GsText(
                                    text = targetSummary,
                                    style = GsTheme.textStyles.footnote2,
                                    color = colorScheme.primary,
                                    maxLines = 1,
                                )
                            }
                        }
                        GsText(
                            text = domain.deficits.joinToString("  ·  ") {
                                "${it.name} 缺 ${formatPlanMaterialCount(it.remainingDeficit)}"
                            },
                            style = GsTheme.typography.numberCaption,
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
    expanded: Boolean,
    onToggleExpand: () -> Unit,
    onUpdateOwned: (Int) -> Unit,
) {
    val spacing = GsTheme.spacing
    val colorScheme = GsTheme.colorScheme
    val step = when {
        deficit.materialId == BuildPlanCalculator.MORA_ITEM_ID -> 50_000
        deficit.requiredCount >= 100 -> 10
        else -> 1
    }
    val done = deficit.remainingDeficit == 0
    val subLine = buildString {
        append("需要 ${formatPlanMaterialCount(deficit.requiredCount)}")
        append(" · 已有 ${formatPlanMaterialCount(deficit.ownedCount)}")
        if (deficit.craftedFromLowerCount > 0) {
            append(" · 可合成 ${formatPlanMaterialCount(deficit.craftedFromLowerCount)}")
        }
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .gsClip(GsTheme.shapes.cardInner)
            .clickable(onClick = onToggleExpand)
            .padding(vertical = 8.dp, horizontal = 2.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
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
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                GsText(
                    text = deficit.name,
                    style = GsTheme.emphasized(GsTheme.textStyles.main, FontWeight.Medium),
                    color = if (done) colorScheme.onSurfaceVariantSummary else colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                GsText(
                    text = subLine,
                    style = GsTheme.typography.numberCaption,
                    color = if (deficit.craftedFromLowerCount > 0) {
                        colorScheme.primary
                    } else {
                        colorScheme.onSurfaceVariantSummary
                    },
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(Modifier.width(spacing.sm))
            GsText(
                text = if (done) "已齐" else "缺 ${formatPlanMaterialCount(deficit.remainingDeficit)}",
                style = GsTheme.typography.numberBody,
                color = if (done) colorScheme.primary else colorScheme.onSurface,
                maxLines = 1,
            )
        }
        if (expanded) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                InventoryActionPill(
                    label = "−${if (step >= 10_000) "${step / 10_000}万" else "$step"}",
                    enabled = deficit.ownedCount > 0,
                    onClick = { onUpdateOwned((deficit.ownedCount - step).coerceAtLeast(0)) },
                    modifier = Modifier.weight(1f),
                )
                GsText(
                    text = formatPlanMaterialCount(deficit.ownedCount),
                    style = GsTheme.typography.numberBody,
                    color = colorScheme.onSurface,
                    modifier = Modifier.padding(horizontal = 4.dp),
                )
                InventoryActionPill(
                    label = "+${if (step >= 10_000) "${step / 10_000}万" else "$step"}",
                    enabled = true,
                    onClick = { onUpdateOwned(deficit.ownedCount + step) },
                    modifier = Modifier.weight(1f),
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
                        modifier = Modifier.weight(1f),
                    )
                }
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
    modifier: Modifier = Modifier,
) {
    val colorScheme = GsTheme.colorScheme
    Box(
        modifier = modifier
            .heightIn(min = 42.dp)
            .gsClip(GsTheme.shapes.tag)
            .gsBackground(
                color = if (highlighted) colorScheme.primaryContainer else colorScheme.surfaceContainerHigh,
                cornerRadius = GsTheme.shapes.tag,
            )
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 6.dp),
        contentAlignment = Alignment.Center,
    ) {
        GsText(
            text = label,
            style = GsTheme.typography.numberCaption,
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
                            GsText(
                                text = plan.targetName.take(1),
                                style = GsTheme.emphasized(GsTheme.textStyles.title3, FontWeight.SemiBold),
                                color = GsTheme.colors.onRarity,
                                maxLines = 1,
                            )
                        },
                    )
                },
            )
            Spacer(Modifier.width(spacing.md))
            Column(modifier = Modifier.weight(1f)) {
                GsText(
                    text = plan.targetName,
                    style = GsTheme.emphasized(GsTheme.textStyles.main, FontWeight.Medium),
                    color = GsTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                GsText(
                    text = buildPlanSummary(plan),
                    style = GsTheme.textStyles.body2,
                    color = GsTheme.colorScheme.onSurfaceVariantSummary,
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
            .gsClip(cornerRadius = radius)
            .background(GsTheme.colors.rarity(rarity).brush())
            .padding(if (large) 4.dp else 2.dp),
        contentAlignment = Alignment.Center,
    ) {
        GsNetworkImage(
            icon = icon,
            contentDescription = name,
            modifier = Modifier.fillMaxSize(),
            fallback = {
                GsText(
                    text = name.take(1),
                    style = if (large) GsTheme.textStyles.footnote1 else GsTheme.textStyles.footnote2,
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
