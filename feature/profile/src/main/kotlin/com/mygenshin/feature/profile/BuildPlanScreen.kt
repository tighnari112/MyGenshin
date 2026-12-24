package com.mygenshin.feature.profile

import androidx.compose.foundation.background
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
import androidx.compose.foundation.lazy.items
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
import com.mygenshin.core.model.BuildPlanTargetType
import com.mygenshin.core.model.ElementType
import com.mygenshin.core.model.MaterialRequirement
import com.mygenshin.core.model.Rarity
import com.mygenshin.core.ui.GsActionIcon
import com.mygenshin.core.ui.GsAvatar
import com.mygenshin.core.ui.GsAvatarSize
import com.mygenshin.core.ui.GsCard
import com.mygenshin.core.ui.GsEmptyState
import com.mygenshin.core.ui.GsNetworkImage
import com.mygenshin.core.ui.GsPage
import com.mygenshin.core.ui.GsPreviewSurface
import com.mygenshin.core.ui.GsSectionHeader
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.overlay.OverlayDialog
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
) {
    val viewModel: BuildPlanViewModel = viewModel(
        factory = BuildPlanViewModel.factory(buildPlanRepository),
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
    val aggregated = remember(state.plans) {
        BuildPlanCalculator.aggregatePlans(state.plans)
    }
    Scaffold { inner ->
        GsPage(
            title = "养成计划",
            navigationIcon = {
                GsActionIcon(
                    symbol = GsIcons.Back,
                    contentDescription = "返回",
                    onClick = { onAction(BuildPlanAction.Back) },
                )
            },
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
                item(key = "materials_header") {
                    GsSectionHeader(title = "材料需求总计")
                }
                item(key = "materials_card") {
                    GsCard {
                        if (aggregated.isEmpty()) {
                            Text(
                                text = "当前计划暂无材料需求",
                                style = MiuixTheme.textStyles.body2,
                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                            )
                        } else {
                            aggregated.forEachIndexed { index, requirement ->
                                if (index > 0) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(vertical = GsTheme.spacing.xs)
                                            .height(1.dp)
                                            .background(MiuixTheme.colorScheme.dividerLine),
                                    )
                                }
                                AggregatedMaterialRow(requirement = requirement)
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
        ) {
            val pending = state.pendingDelete
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(GsTheme.spacing.md),
            ) {
                Box(modifier = Modifier.weight(1f)) {
                    TextButton(
                        text = "取消",
                        onClick = { onAction(BuildPlanAction.DismissDelete) },
                        colors = ButtonDefaults.textButtonColorsPrimary(),
                    )
                }
                Box(modifier = Modifier.weight(1f)) {
                    TextButton(
                        text = "删除",
                        onClick = {
                            if (pending != null) {
                                onAction(BuildPlanAction.ConfirmDelete(pending.id))
                            }
                        },
                        colors = ButtonDefaults.textButtonColorsPrimary(),
                    )
                }
            }
        }
    }
}

@Composable
private fun AggregatedMaterialRow(requirement: MaterialRequirement) {
    val spacing = GsTheme.spacing
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        BuildPlanMaterialSwatch(
            icon = requirement.icon,
            rarity = requirement.rarity,
            name = requirement.name,
            size = 40.dp,
        )
        Spacer(Modifier.width(spacing.md))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = requirement.name,
                style = MiuixTheme.textStyles.main.copy(fontWeight = FontWeight.Medium),
                color = MiuixTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (requirement.category.isNotBlank()) {
                Text(
                    text = requirement.category,
                    style = MiuixTheme.textStyles.footnote2,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Spacer(Modifier.width(spacing.sm))
        Text(
            text = "× ${formatPlanMaterialCount(requirement.count)}",
            style = GsTheme.typography.numberBody,
            color = MiuixTheme.colorScheme.onSurface,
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
                                style = MiuixTheme.textStyles.title3.copy(fontWeight = FontWeight.SemiBold),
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
                    style = MiuixTheme.textStyles.main.copy(fontWeight = FontWeight.Medium),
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
