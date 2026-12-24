package com.mygenshin.feature.today

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.mygenshin.core.designsystem.icon.GsIcons
import com.mygenshin.core.designsystem.theme.GsTheme
import com.mygenshin.core.designsystem.theme.GsThemeConfig
import com.mygenshin.core.designsystem.theme.GsThemeMode
import com.mygenshin.core.model.BuildPlan
import com.mygenshin.core.model.BuildPlanRepository
import com.mygenshin.core.model.BuildPlanTargetType
import com.mygenshin.core.model.DailyDomain
import com.mygenshin.core.model.DayOfWeekKey
import com.mygenshin.core.model.ElementType
import com.mygenshin.core.model.MaterialRequirement
import com.mygenshin.core.model.Rarity
import com.mygenshin.core.model.WikiMaterial
import com.mygenshin.core.model.WikiRepository
import com.mygenshin.core.ui.GsActionIcon
import com.mygenshin.core.ui.GsCard
import com.mygenshin.core.ui.GsEmptyState
import com.mygenshin.core.ui.GsNetworkImage
import com.mygenshin.core.ui.GsPage
import com.mygenshin.core.ui.GsPreviewSurface
import com.mygenshin.core.ui.GsSectionHeader
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.squircle.squircleBackground
import top.yukonga.miuix.kmp.squircle.squircleClip
import top.yukonga.miuix.kmp.theme.MiuixTheme
import java.text.NumberFormat
import java.util.Locale

@Composable
fun TodayRoute(
    wikiRepository: WikiRepository,
    buildPlanRepository: BuildPlanRepository,
    contentPadding: PaddingValues,
    onOpenWiki: () -> Unit,
    onOpenBuildPlans: () -> Unit,
    onOpenCharacter: (String) -> Unit,
    onOpenWeapon: (Int) -> Unit,
) {
    val viewModel: TodayViewModel = viewModel(
        factory = TodayViewModel.factory(wikiRepository, buildPlanRepository),
    )
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    TodayScreen(
        state = state,
        onAction = { action ->
            when (action) {
                is TodayAction.OpenCharacter -> onOpenCharacter(action.characterId)
                is TodayAction.OpenWeapon -> onOpenWeapon(action.weaponId)
                TodayAction.OpenWiki -> onOpenWiki()
                TodayAction.OpenBuildPlans -> onOpenBuildPlans()
                else -> viewModel.onAction(action)
            }
        },
        contentPadding = contentPadding,
    )
}

@Composable
fun TodayScreen(
    state: TodayUiState,
    onAction: (TodayAction) -> Unit,
    contentPadding: PaddingValues,
) {
    GsPage(
        title = "今日",
        actions = {
            GsActionIcon(
                symbol = GsIcons.Refresh,
                contentDescription = "刷新",
                onClick = { onAction(TodayAction.Refresh) },
            )
        },
        contentPadding = contentPadding,
    ) {
        item(key = "resin_header") {
            GsSectionHeader(title = "实时便笺")
        }
        item(key = "resin_card") {
            GsCard {
                GsEmptyState(
                    title = "尚未绑定米游社账号",
                    description = "登录后查看树脂、委托与派遣",
                    icon = GsIcons.ResinTimer,
                    actionText = "去登录",
                    onAction = { onAction(TodayAction.Login) },
                )
            }
        }
        item(key = "materials_header") {
            GsSectionHeader(title = "今日可刷材料")
        }
        item(key = "materials_card") {
            TodayMaterialsCard(
                state = state,
                onAction = onAction,
            )
        }
        item(key = "events_header") {
            GsSectionHeader(title = "活动日历")
        }
        item(key = "events_card") {
            GsCard {
                Text(
                    text = "Phase 1 接入",
                    style = MiuixTheme.textStyles.body2,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                )
            }
        }
    }
}

@Composable
private fun TodayMaterialsCard(
    state: TodayUiState,
    onAction: (TodayAction) -> Unit,
) {
    val spacing = GsTheme.spacing
    GsCard {
        Text(
            text = "选择星期",
            style = MiuixTheme.textStyles.footnote2,
            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
        )
        Spacer(Modifier.height(spacing.xs))
        DaySwitcherRow(
            selectedDay = state.selectedDay,
            today = state.today,
            onSelectDay = { onAction(TodayAction.SelectDay(it)) },
        )
        Spacer(Modifier.height(spacing.md))

        if (state.isSyncing) {
            Text(
                text = state.syncMessage ?: "正在同步中文图鉴…",
                style = MiuixTheme.textStyles.body2,
                color = MiuixTheme.colorScheme.primary,
            )
            Spacer(Modifier.height(spacing.sm))
        }

        if (!state.hasDomainData) {
            if (!state.isSyncing) {
                Text(
                    text = "尚未同步图鉴与秘境数据",
                    style = MiuixTheme.textStyles.main.copy(fontWeight = FontWeight.Medium),
                    color = MiuixTheme.colorScheme.onSurface,
                )
                Spacer(Modifier.height(spacing.xs))
                Text(
                    text = "同步一次中文图鉴数据后，即可按星期查看今日开放的秘境与养成计划待刷材料。",
                    style = MiuixTheme.textStyles.body2,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                )
                if (state.errorMessage != null) {
                    Spacer(Modifier.height(spacing.xs))
                    Text(
                        text = state.errorMessage,
                        style = MiuixTheme.textStyles.body2,
                        color = MiuixTheme.colorScheme.error,
                    )
                }
                Spacer(Modifier.height(spacing.sm))
                TextButton(
                    text = "同步图鉴数据",
                    onClick = { onAction(TodayAction.SyncWiki) },
                    colors = ButtonDefaults.textButtonColorsPrimary(),
                )
            }
        } else {
        val match = state.match
        if (match.matchedMaterials.isNotEmpty()) {
            Text(
                text = "养成计划待刷材料",
                style = MiuixTheme.textStyles.main.copy(fontWeight = FontWeight.Medium),
                color = MiuixTheme.colorScheme.onSurface,
            )
            Spacer(Modifier.height(spacing.xs))
            match.matchedMaterials.forEachIndexed { index, material ->
                if (index > 0) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = spacing.xs)
                            .height(1.dp)
                            .background(MiuixTheme.colorScheme.dividerLine),
                    )
                }
                MatchedMaterialRow(
                    material = material,
                    onClick = {
                        val targets = material.targets
                        val action = if (targets.size == 1) {
                            val target = targets.first()
                            when (target.targetType) {
                                com.mygenshin.core.model.BuildPlanTargetType.CHARACTER ->
                                    TodayAction.OpenCharacter(target.targetId)
                                com.mygenshin.core.model.BuildPlanTargetType.WEAPON ->
                                    target.targetId.toIntOrNull()?.let { TodayAction.OpenWeapon(it) }
                                        ?: TodayAction.OpenBuildPlans
                            }
                        } else {
                            TodayAction.OpenBuildPlans
                        }
                        onAction(action)
                    },
                )
            }
        } else {
            Text(
                text = if (state.hasPlans) {
                    "${state.selectedDay.displayName}暂无计划所需材料"
                } else {
                    "还没有养成计划"
                },
                style = MiuixTheme.textStyles.main.copy(fontWeight = FontWeight.Medium),
                color = MiuixTheme.colorScheme.onSurface,
            )
            Spacer(Modifier.height(spacing.xs))
            Text(
                text = if (state.hasPlans) {
                    "当前所选星期开放的秘境未包含养成计划所需材料，可切换其他星期或查看下方秘境一览。"
                } else {
                    "去图鉴为想培养的角色或武器添加养成计划，这里会自动匹配当日可刷材料。"
                },
                style = MiuixTheme.textStyles.body2,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            )
        }

        if (match.openDomains.isNotEmpty()) {
            if (match.matchedMaterials.isNotEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = spacing.md)
                        .height(1.dp)
                        .background(MiuixTheme.colorScheme.dividerLine),
                )
            } else {
                Spacer(Modifier.height(spacing.md))
            }
            Text(
                text = "当日开放秘境",
                style = MiuixTheme.textStyles.main.copy(fontWeight = FontWeight.Medium),
                color = MiuixTheme.colorScheme.onSurface,
            )
            Text(
                text = "${state.selectedDay.displayName} · 共 ${match.openDomains.size} 个秘境",
                style = MiuixTheme.textStyles.footnote2,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            )
            Spacer(Modifier.height(spacing.sm))
            TodayDomainCategory.entries.forEach { category ->
                val domains = match.openDomains.filter { it.category == category }
                if (domains.isNotEmpty()) {
                    Text(
                        text = category.displayName,
                        style = MiuixTheme.textStyles.footnote1.copy(fontWeight = FontWeight.Medium),
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    )
                    Spacer(Modifier.height(spacing.xs))
                    domains.forEach { openDomain ->
                        OpenDomainRow(openDomain = openDomain)
                    }
                    Spacer(Modifier.height(spacing.sm))
                }
            }
        }

        if (state.errorMessage != null && match.matchedMaterials.isEmpty()) {
            Text(
                text = state.errorMessage,
                style = MiuixTheme.textStyles.body2,
                color = MiuixTheme.colorScheme.error,
            )
            Spacer(Modifier.height(spacing.xs))
        }

        TextButton(
            text = if (state.hasPlans) "管理养成计划" else "去图鉴添加",
            onClick = {
                if (state.hasPlans) {
                    onAction(TodayAction.OpenBuildPlans)
                } else {
                    onAction(TodayAction.OpenWiki)
                }
            },
            colors = ButtonDefaults.textButtonColorsPrimary(),
        )
        }
    }
}

@Composable
private fun DaySwitcherRow(
    selectedDay: DayOfWeekKey,
    today: DayOfWeekKey,
    onSelectDay: (DayOfWeekKey) -> Unit,
) {
    val spacing = GsTheme.spacing
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(spacing.sm),
    ) {
        DayOfWeekKey.entries.forEach { day ->
            val selected = day == selectedDay
            Column(
                modifier = Modifier
                    .squircleBackground(
                        color = if (selected) {
                            MiuixTheme.colorScheme.primary
                        } else {
                            MiuixTheme.colorScheme.surfaceContainerHigh
                        },
                        cornerRadius = GsTheme.shapes.chip,
                    )
                    .clickable { onSelectDay(day) }
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(
                    text = day.displayName,
                    style = MiuixTheme.textStyles.footnote1,
                    color = if (selected) {
                        MiuixTheme.colorScheme.onPrimary
                    } else {
                        MiuixTheme.colorScheme.onSurface
                    },
                    maxLines = 1,
                )
                if (day == today) {
                    Text(
                        text = "今日",
                        style = MiuixTheme.textStyles.footnote2,
                        color = if (selected) {
                            MiuixTheme.colorScheme.onPrimary
                        } else {
                            MiuixTheme.colorScheme.primary
                        },
                        maxLines = 1,
                    )
                }
            }
        }
    }
}

@Composable
private fun MatchedMaterialRow(
    material: TodayMatchedMaterial,
    onClick: () -> Unit,
) {
    val spacing = GsTheme.spacing
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        MaterialSwatch(
            icon = material.icon,
            rarity = material.rarity,
            name = material.name,
            size = 44.dp,
        )
        Spacer(Modifier.width(spacing.md))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = material.name,
                style = MiuixTheme.textStyles.main.copy(fontWeight = FontWeight.Medium),
                color = MiuixTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (material.targets.isNotEmpty()) {
                Text(
                    text = "用于 " + material.targets.joinToString("、") { it.targetName },
                    style = MiuixTheme.textStyles.footnote1,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (material.domains.isNotEmpty()) {
                Text(
                    text = material.domains.joinToString(" / ") { "${it.name} · ${it.cityName}" },
                    style = MiuixTheme.textStyles.footnote2,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Spacer(Modifier.width(spacing.sm))
        Text(
            text = "× ${formatMaterialCount(material.totalCount)}",
            style = GsTheme.typography.numberBody,
            color = MiuixTheme.colorScheme.onSurface,
            maxLines = 1,
        )
    }
}

@Composable
private fun OpenDomainRow(openDomain: TodayOpenDomain) {
    val spacing = GsTheme.spacing
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = openDomain.domain.name,
                style = MiuixTheme.textStyles.body1,
                color = MiuixTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = openDomain.domain.cityName,
                style = MiuixTheme.textStyles.footnote2,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                maxLines = 1,
            )
        }
        Spacer(Modifier.width(spacing.sm))
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            openDomain.materials.take(4).forEach { material ->
                MaterialSwatch(
                    icon = material.icon,
                    rarity = material.rarity,
                    name = material.name,
                    size = 24.dp,
                )
            }
            if (openDomain.materials.size > 4) {
                Text(
                    text = "+${openDomain.materials.size - 4}",
                    style = MiuixTheme.textStyles.footnote2,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    modifier = Modifier.align(Alignment.CenterVertically),
                )
            }
        }
    }
}

@Composable
private fun MaterialSwatch(
    icon: String,
    rarity: Rarity,
    name: String,
    size: Dp,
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

private fun formatMaterialCount(count: Int): String =
    NumberFormat.getIntegerInstance(Locale.US).format(count)

private val previewMaterials = listOf(
    WikiMaterial(
        id = 104326,
        name = "「天光」的教导",
        type = "characterTalentMaterial",
        typeDisplayName = "天赋培养素材",
        rarity = Rarity.FOUR,
        icon = "UI_ItemIcon_104326",
        route = "Teachings of Light",
    ),
    WikiMaterial(
        id = 114501,
        name = "狮牙斗士的枷锁",
        type = "weaponAscensionMaterial",
        typeDisplayName = "武器突破素材",
        rarity = Rarity.FOUR,
        icon = "UI_ItemIcon_114501",
        route = "Lion's Fetters",
    ),
)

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
        requirements = listOf(
            MaterialRequirement(
                materialId = 104326,
                name = "「天光」的教导",
                icon = "UI_ItemIcon_104326",
                rarity = Rarity.FOUR,
                count = 3,
                category = "天赋培养素材",
            ),
            MaterialRequirement(
                materialId = 114501,
                name = "狮牙斗士的枷锁",
                icon = "UI_ItemIcon_114501",
                rarity = Rarity.FOUR,
                count = 2,
                category = "武器突破素材",
            ),
        ),
    ),
)

private val previewState = TodayUiState(
    today = DayOfWeekKey.WEDNESDAY,
    selectedDay = DayOfWeekKey.WEDNESDAY,
    hasDomainData = true,
    hasPlans = true,
    match = TodayDomainMatcher.match(
        day = DayOfWeekKey.WEDNESDAY,
        domains = listOf(
            DailyDomain(
                id = 1,
                dayOfWeek = DayOfWeekKey.WEDNESDAY,
                name = "忘却之峡",
                cityId = 1,
                cityName = "蒙德",
                rewardMaterialIds = listOf(104326),
            ),
            DailyDomain(
                id = 2,
                dayOfWeek = DayOfWeekKey.WEDNESDAY,
                name = "塞西莉亚苗圃",
                cityId = 1,
                cityName = "蒙德",
                rewardMaterialIds = listOf(114501),
            ),
        ),
        plans = previewPlans,
        materials = previewMaterials,
    ),
)

@Preview(name = "Today Light", showBackground = true)
@Composable
private fun TodayLightPreview() {
    GsPreviewSurface(dark = false) {
        TodayScreen(
            state = previewState,
            onAction = {},
            contentPadding = PaddingValues(0.dp),
        )
    }
}

@Preview(name = "Today Dark", showBackground = true)
@Composable
private fun TodayDarkPreview() {
    GsTheme(GsThemeConfig(mode = GsThemeMode.Dark)) {
        TodayScreen(
            state = previewState,
            onAction = {},
            contentPadding = PaddingValues(0.dp),
        )
    }
}

@Preview(name = "Today Empty Wiki Light", showBackground = true)
@Composable
private fun TodayEmptyWikiPreview() {
    GsPreviewSurface(dark = false) {
        TodayScreen(
            state = TodayUiState(hasDomainData = false),
            onAction = {},
            contentPadding = PaddingValues(0.dp),
        )
    }
}
