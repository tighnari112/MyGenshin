package com.mygenshin.feature.wiki

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.mygenshin.core.designsystem.icon.GsIcons
import com.mygenshin.core.designsystem.theme.GsTheme
import com.mygenshin.core.designsystem.theme.GsThemeConfig
import com.mygenshin.core.designsystem.theme.GsThemeMode
import com.mygenshin.core.model.BuildPlanCalculator
import com.mygenshin.core.model.BuildPlanRepository
import com.mygenshin.core.model.GenshinStatCalculator
import com.mygenshin.core.model.GenshinTextFormatter
import com.mygenshin.core.model.PromoteTier
import com.mygenshin.core.model.Rarity
import com.mygenshin.core.model.UpgradeProp
import com.mygenshin.core.model.WeaponRefinement
import com.mygenshin.core.model.WeaponType
import com.mygenshin.core.model.WikiMaterial
import com.mygenshin.core.model.WikiRepository
import com.mygenshin.core.model.WikiWeapon
import com.mygenshin.core.model.WikiWeaponDetail
import com.mygenshin.core.ui.GsActionIcon
import com.mygenshin.core.ui.GsCard
import com.mygenshin.core.ui.GsEmptyState
import com.mygenshin.core.ui.GsPage
import com.mygenshin.core.ui.gsBottomSheetSurface
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.basic.Switch
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.overlay.OverlayBottomSheet
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
fun WeaponDetailRoute(
    weaponId: Int,
    wikiRepository: WikiRepository,
    buildPlanRepository: BuildPlanRepository,
    onBack: () -> Unit,
) {
    val viewModel: WeaponDetailViewModel = viewModel(
        key = "weapon-detail-$weaponId",
        factory = WeaponDetailViewModel.factory(
            weaponId = weaponId,
            wikiRepository = wikiRepository,
            buildPlanRepository = buildPlanRepository,
        ),
    )
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    WeaponDetailScreen(
        state = state,
        onAction = { action ->
            if (action is WeaponDetailAction.Back) {
                onBack()
            } else {
                viewModel.onAction(action)
            }
        },
    )
}

@Composable
fun WeaponDetailScreen(
    state: WeaponDetailUiState,
    onAction: (WeaponDetailAction) -> Unit,
) {
    val detail = state.detail
    Scaffold(containerColor = MiuixTheme.colorScheme.surface) { innerPadding ->
        GsPage(
            title = detail?.summary?.name ?: "武器详情",
            actions = {
                GsActionIcon(
                    symbol = GsIcons.Add,
                    contentDescription = "加入养成计划",
                    onClick = { onAction(WeaponDetailAction.OpenPlanSheet) },
                )
                GsActionIcon(
                    symbol = GsIcons.Refresh,
                    contentDescription = "刷新",
                    onClick = { onAction(WeaponDetailAction.Refresh) },
                )
            },
            contentPadding = innerPadding,
        ) {
            when {
                detail == null && state.isLoading -> {
                    item(key = "weapon_detail_loading") {
                        LoadingCard(message = "正在加载武器详情…")
                    }
                }

                detail == null && state.error != null -> {
                    item(key = "weapon_detail_error") {
                        GsCard {
                            GsEmptyState(
                                title = "武器详情加载失败",
                                description = state.error,
                                icon = GsIcons.TabWiki,
                                actionText = "重试",
                                onAction = { onAction(WeaponDetailAction.Retry) },
                            )
                        }
                    }
                }

                detail != null -> {
                    item(key = "weapon_header") {
                        WeaponHeaderCard(detail = detail)
                    }
                    item(key = "weapon_stats") {
                        WeaponStatsCard(detail = detail, state = state, onAction = onAction)
                    }
                    item(key = "weapon_refinement") {
                        WeaponRefinementCard(detail = detail, state = state, onAction = onAction)
                    }
                    item(key = "weapon_materials") {
                        WeaponMaterialsCard(detail = detail, state = state, onAction = onAction)
                    }
                }

                else -> {
                    item(key = "weapon_detail_empty") {
                        GsCard {
                            GsEmptyState(
                                title = "暂无武器详情",
                                icon = GsIcons.TabWiki,
                                actionText = "重试",
                                onAction = { onAction(WeaponDetailAction.Retry) },
                            )
                        }
                    }
                }
            }
        }
        WeaponPlanSheet(state = state, onAction = onAction)
    }
}

@Composable
private fun WeaponHeaderCard(detail: WikiWeaponDetail) {
    val summary = detail.summary
    val colorScheme = MiuixTheme.colorScheme
    GsCard {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            MaterialIconBox(
                icon = summary.icon,
                contentDescription = summary.name,
                rarity = summary.rarity,
                size = 88.dp,
                cornerRadius = GsTheme.shapes.avatarLarge,
            )
            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(start = 14.dp),
            ) {
                Text(
                    text = summary.name,
                    style = MiuixTheme.textStyles.title3,
                    color = colorScheme.onSurface,
                )
                Spacer(modifier = Modifier.height(4.dp))
                StarsText(rarity = summary.rarity)
                Spacer(modifier = Modifier.height(6.dp))
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    WikiTag(text = summary.weaponType.displayName)
                    if (summary.specialPropName.isNotBlank()) {
                        WikiTag(text = summary.specialPropName)
                    }
                }
            }
        }
        if (detail.description.isNotBlank()) {
            Spacer(modifier = Modifier.height(12.dp))
            Text(
                text = GenshinTextFormatter.cleanDescription(detail.description),
                style = MiuixTheme.textStyles.body2,
                color = colorScheme.onSurfaceVariantSummary,
            )
        }
    }
}

@Composable
private fun WeaponStatsCard(
    detail: WikiWeaponDetail,
    state: WeaponDetailUiState,
    onAction: (WeaponDetailAction) -> Unit,
) {
    val colorScheme = MiuixTheme.colorScheme
    val stats = GenshinStatCalculator.calculateWeaponStats(
        detail = detail,
        level = state.selectedLevel,
        ascended = state.ascended,
        curveTable = state.curveTable,
    )
    val nodes = weaponLevelNodes(detail)
    val boundaries = weaponAscensionBoundaryLevels(detail)
    val subStatValue = if (stats.subStatType == "NONE" || stats.subStatType.isBlank()) {
        "—"
    } else {
        GenshinStatCalculator.formatPropValue(stats.subStatType, stats.subStatValue)
    }
    GsCard {
        CardSubtitle("面板属性")
        Spacer(modifier = Modifier.height(8.dp))
        LevelNodeRow(
            levels = nodes,
            selectedLevel = state.selectedLevel,
            onSelectLevel = { onAction(WeaponDetailAction.SelectLevel(it)) },
        )
        if (state.selectedLevel in boundaries) {
            Spacer(modifier = Modifier.height(12.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "突破后",
                        style = GsTheme.emphasized(MiuixTheme.textStyles.main, FontWeight.Medium),
                        color = colorScheme.onSurface,
                    )
                    Text(
                        text = "Lv.${state.selectedLevel} 突破后的面板数值",
                        style = MiuixTheme.textStyles.footnote2,
                        color = colorScheme.onSurfaceVariantSummary,
                    )
                }
                Switch(
                    state.ascended,
                    { onAction(WeaponDetailAction.SetAscended(it)) },
                )
            }
        }
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = "Lv.${stats.level}${if (stats.ascended) " · 突破后" else ""}",
            style = MiuixTheme.textStyles.footnote2,
            color = colorScheme.onSurfaceVariantSummary,
        )
        Spacer(modifier = Modifier.height(10.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            StatTile(
                label = "基础攻击力",
                value = GenshinStatCalculator.formatPropValue("FIGHT_PROP_BASE_ATTACK", stats.baseAtk),
                modifier = Modifier.weight(1f),
            )
            StatTile(
                label = stats.subStatName.ifBlank { "副属性" },
                value = subStatValue,
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun WeaponRefinementCard(
    detail: WikiWeaponDetail,
    state: WeaponDetailUiState,
    onAction: (WeaponDetailAction) -> Unit,
) {
    val colorScheme = MiuixTheme.colorScheme
    val refinement = detail.refinements.firstOrNull { it.level == state.selectedRefinement }
    GsCard {
        CardSubtitle("精炼特效")
        Spacer(modifier = Modifier.height(8.dp))
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            (1..5).forEach { level ->
                WikiChip(
                    label = "R$level",
                    selected = state.selectedRefinement == level,
                    onClick = { onAction(WeaponDetailAction.SelectRefinement(level)) },
                )
            }
        }
        Spacer(modifier = Modifier.height(10.dp))
        Text(
            text = detail.affixName.ifBlank { "武器特效" },
            style = GsTheme.emphasized(MiuixTheme.textStyles.main, FontWeight.Medium),
            color = colorScheme.onSurface,
        )
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = refinement?.description
                ?.let { GenshinTextFormatter.cleanDescription(it) }
                ?.ifBlank { null }
                ?: "暂无该精炼阶级的特效描述",
            style = MiuixTheme.textStyles.body2,
            color = colorScheme.onSurfaceVariantSummary,
        )
    }
}

@Composable
private fun WeaponMaterialsCard(
    detail: WikiWeaponDetail,
    state: WeaponDetailUiState,
    onAction: (WeaponDetailAction) -> Unit,
) {
    val colorScheme = MiuixTheme.colorScheme
    val materials = detail.ascensionMaterialIds
        .distinct()
        .mapNotNull { id -> state.materials[id] }
    GsCard {
        CardSubtitle("突破材料")
        Spacer(modifier = Modifier.height(8.dp))
        if (materials.isEmpty()) {
            Text(
                text = "暂无突破材料信息",
                style = MiuixTheme.textStyles.body2,
                color = colorScheme.onSurfaceVariantSummary,
            )
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                materials.forEach { material ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        MaterialIconBox(
                            icon = material.icon,
                            contentDescription = material.name,
                            rarity = material.rarity,
                            size = 44.dp,
                        )
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .padding(start = 12.dp),
                        ) {
                            Text(
                                text = material.name,
                                style = GsTheme.emphasized(MiuixTheme.textStyles.main, FontWeight.Medium),
                                color = colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = "${material.rarity.stars}★ · ${material.typeDisplayName}",
                                style = MiuixTheme.textStyles.body2,
                                color = colorScheme.onSurfaceVariantSummary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
        }
        if (state.saveFeedback != null) {
            Spacer(modifier = Modifier.height(10.dp))
            Text(
                text = state.saveFeedback,
                style = MiuixTheme.textStyles.body2,
                color = colorScheme.primary,
            )
        }
        Spacer(modifier = Modifier.height(10.dp))
        Box(
            modifier = Modifier.fillMaxWidth(),
            contentAlignment = Alignment.Center,
        ) {
            TextButton(
                text = "加入养成计划",
                onClick = { onAction(WeaponDetailAction.OpenPlanSheet) },
                colors = ButtonDefaults.textButtonColorsPrimary(),
            )
        }
        Text(
            text = "选择当前与目标等级，预览突破与强化材料并保存到养成计划。",
            modifier = Modifier.fillMaxWidth(),
            style = MiuixTheme.textStyles.footnote2,
            color = colorScheme.onSurfaceVariantSummary,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun WeaponPlanSheet(
    state: WeaponDetailUiState,
    onAction: (WeaponDetailAction) -> Unit,
) {
    val detail = state.detail
    OverlayBottomSheet(
        show = state.showPlanSheet,
        title = "加入养成计划",
        onDismissRequest = { onAction(WeaponDetailAction.DismissPlanSheet) },
        surface = gsBottomSheetSurface(),
    ) {
        if (detail != null) {
            val nodes = weaponLevelNodes(detail)
            val requirements = remember(
                detail,
                state.planFromLevel,
                state.planToLevel,
                state.materials,
            ) {
                BuildPlanCalculator.calculateWeaponRequirements(
                    detail = detail,
                    fromLevel = state.planFromLevel,
                    toLevel = state.planToLevel,
                    materials = state.materials,
                )
            }
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 480.dp)
                    .verticalScroll(rememberScrollState()),
            ) {
                CardSubtitle("武器等级")
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = "当前 Lv.${state.planFromLevel}",
                    style = MiuixTheme.textStyles.footnote1,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                )
                Spacer(modifier = Modifier.height(6.dp))
                LevelNodeRow(
                    levels = nodes,
                    selectedLevel = state.planFromLevel,
                    onSelectLevel = { onAction(WeaponDetailAction.SetPlanLevel(target = false, level = it)) },
                )
                Spacer(modifier = Modifier.height(10.dp))
                Text(
                    text = "目标 Lv.${state.planToLevel}",
                    style = MiuixTheme.textStyles.footnote1,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                )
                Spacer(modifier = Modifier.height(6.dp))
                LevelNodeRow(
                    levels = nodes,
                    selectedLevel = state.planToLevel,
                    onSelectLevel = { onAction(WeaponDetailAction.SetPlanLevel(target = true, level = it)) },
                )

                Spacer(modifier = Modifier.height(16.dp))
                CardSubtitle("需求预览")
                Spacer(modifier = Modifier.height(8.dp))
                if (requirements.isEmpty()) {
                    Text(
                        text = "当前配置无需额外材料",
                        style = MiuixTheme.textStyles.body2,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    )
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        requirements.forEach { requirement ->
                            MaterialRequirementRow(requirement = requirement)
                        }
                    }
                }
                if (state.planError != null) {
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = state.planError,
                        style = MiuixTheme.textStyles.body2,
                        color = MiuixTheme.colorScheme.error,
                    )
                }
                Spacer(modifier = Modifier.height(16.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .padding(bottom = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    TextButton(
                        text = "取消",
                        onClick = { onAction(WeaponDetailAction.DismissPlanSheet) },
                        modifier = Modifier.weight(1f),
                        insideMargin = PaddingValues(horizontal = 12.dp, vertical = 12.dp),
                        colors = ButtonDefaults.textButtonColors(),
                    )
                    TextButton(
                        text = if (state.planSaving) "保存中…" else "保存到养成计划",
                        onClick = { onAction(WeaponDetailAction.SavePlan) },
                        modifier = Modifier.weight(1f),
                        insideMargin = PaddingValues(horizontal = 12.dp, vertical = 12.dp),
                        colors = ButtonDefaults.textButtonColorsPrimary(),
                    )
                }
            }
        }
    }
}

private val PreviewWeaponSummary = WikiWeapon(
    id = 13401,
    name = "薙草之稻光",
    weaponType = WeaponType.POLEARM,
    rarity = Rarity.FIVE,
    specialProp = "FIGHT_PROP_CHARGE_EFFICIENCY",
    specialPropName = "元素充能效率",
    icon = "UI_EquipIcon_Pole_Narukami",
    route = "Engulfing Lightning",
)

private val PreviewWeaponDetail = WikiWeaponDetail(
    summary = PreviewWeaponSummary,
    description = "从「一心净土」中显现的长柄武器，据说曾斩断过诸多妄念。",
    affixName = "非时之梦·常世灶食",
    refinements = (1..5).map { level ->
        WeaponRefinement(
            level = level,
            description = "攻击力获得提升，基于元素充能效率的 28% 提高攻击力。",
        )
    },
    baseProps = listOf(
        UpgradeProp("FIGHT_PROP_BASE_ATTACK", 45.9, "GROW_CURVE_ATTACK_S5"),
        UpgradeProp("FIGHT_PROP_CHARGE_EFFICIENCY", 0.12, "GROW_CURVE_CRITICAL_301"),
    ),
    promotes = listOf(
        PromoteTier(
            promoteLevel = 6,
            unlockMaxLevel = 90,
            addProps = mapOf(
                "FIGHT_PROP_BASE_ATTACK" to 608.07,
                "FIGHT_PROP_CHARGE_EFFICIENCY" to 0.55,
            ),
        ),
    ),
    ascensionMaterialIds = listOf(104141),
)

private val PreviewWeaponMaterial = WikiMaterial(
    id = 104141,
    name = "混沌机关",
    type = "weaponAscensionMaterial",
    typeDisplayName = "武器突破素材",
    rarity = Rarity.TWO,
    icon = "UI_ItemIcon_104141",
    route = "Chaos Device",
)

@Preview(name = "WeaponDetail Light", showBackground = true)
@Composable
private fun WeaponDetailLightPreview() {
    GsTheme(GsThemeConfig(mode = GsThemeMode.Light)) {
        WeaponDetailScreen(
            state = WeaponDetailUiState(
                weaponId = PreviewWeaponSummary.id,
                detail = PreviewWeaponDetail,
                materials = mapOf(PreviewWeaponMaterial.id to PreviewWeaponMaterial),
                isLoading = false,
                selectedLevel = 90,
            ),
            onAction = {},
        )
    }
}

@Preview(name = "WeaponDetail Dark", showBackground = true)
@Composable
private fun WeaponDetailDarkPreview() {
    GsTheme(GsThemeConfig(mode = GsThemeMode.Dark)) {
        WeaponDetailScreen(
            state = WeaponDetailUiState(
                weaponId = PreviewWeaponSummary.id,
                detail = PreviewWeaponDetail,
                materials = mapOf(PreviewWeaponMaterial.id to PreviewWeaponMaterial),
                isLoading = false,
                selectedLevel = 80,
                selectedRefinement = 2,
            ),
            onAction = {},
        )
    }
}
