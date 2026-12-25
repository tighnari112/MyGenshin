package com.mygenshin.feature.profile

import android.os.Build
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
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.mygenshin.core.designsystem.effect.gsBackdropSource
import com.mygenshin.core.designsystem.effect.gsFrostedSurface
import com.mygenshin.core.designsystem.effect.rememberGsBackdrop
import com.mygenshin.core.designsystem.icon.GsIcons
import com.mygenshin.core.designsystem.theme.GsResinState
import com.mygenshin.core.designsystem.theme.GsTheme
import com.mygenshin.core.designsystem.theme.GsThemeConfig
import com.mygenshin.core.designsystem.theme.GsThemeMode
import com.mygenshin.core.designsystem.theme.gsResinStateOf
import com.mygenshin.core.genui.action.GenUiActionDispatcher
import com.mygenshin.core.genui.renderer.GenUiSurfaceHost
import com.mygenshin.core.genui.showcase.GenUiShowcasePresets
import com.mygenshin.core.model.ElementType
import com.mygenshin.core.model.GenUiActionOutcome
import com.mygenshin.core.model.GenUiClientAction
import com.mygenshin.core.model.Rarity
import com.mygenshin.core.ui.GsActionIcon
import com.mygenshin.core.ui.GsAvatar
import com.mygenshin.core.ui.GsAvatarSize
import com.mygenshin.core.ui.GsCard
import com.mygenshin.core.ui.GsElementChip
import com.mygenshin.core.ui.GsEmptyState
import com.mygenshin.core.ui.GsPage
import com.mygenshin.core.ui.GsResinRing
import com.mygenshin.core.ui.GsSectionHeader
import com.mygenshin.core.ui.GsTeamCard
import com.mygenshin.core.ui.GsTeamMember
import com.mygenshin.core.ui.gsBottomSheetSurface
import com.mygenshin.core.ui.gsDialogSurface
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.overlay.OverlayBottomSheet
import top.yukonga.miuix.kmp.overlay.OverlayDialog
import top.yukonga.miuix.kmp.preference.OverlayDropdownPreference
import top.yukonga.miuix.kmp.preference.SwitchPreference
import top.yukonga.miuix.kmp.squircle.squircleBackground
import top.yukonga.miuix.kmp.squircle.squircleClip
import top.yukonga.miuix.kmp.theme.MiuixTheme

private val ThemeModeOptions = listOf("跟随系统", "浅色", "深色")
private val AccentOptions = listOf("无", "火", "水", "风", "雷", "草", "冰", "岩")

@Composable
fun CatalogRoute(
    themeConfig: GsThemeConfig,
    onThemeConfigChange: (GsThemeConfig) -> Unit,
    onBack: () -> Unit,
) {
    val viewModel: CatalogViewModel = viewModel()
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    CatalogScreen(
        themeConfig = themeConfig,
        state = state,
        onAction = { action ->
            when (action) {
                is CatalogAction.SetThemeMode ->
                    onThemeConfigChange(themeConfig.copy(mode = action.mode))
                is CatalogAction.SetMonet ->
                    onThemeConfigChange(themeConfig.copy(monet = action.on))
                is CatalogAction.SetAccent ->
                    onThemeConfigChange(themeConfig.copy(accentElement = action.element))
                is CatalogAction.SetReduceEffects ->
                    onThemeConfigChange(themeConfig.copy(reduceEffects = action.on))
                CatalogAction.Back -> onBack()
                else -> viewModel.onAction(action)
            }
        },
    )
}

@Composable
fun CatalogScreen(
    themeConfig: GsThemeConfig,
    state: CatalogUiState,
    onAction: (CatalogAction) -> Unit,
) {
    val spacing = GsTheme.spacing
    Scaffold(containerColor = MiuixTheme.colorScheme.surface) { inner ->
        GsPage(
            title = "设计系统",
            contentPadding = inner,
        ) {
            item(key = "theme_header") { GsSectionHeader(title = "主题") }
            item(key = "theme") {
                ThemeSectionCard(
                    themeConfig = themeConfig,
                    onAction = onAction,
                )
            }
            item(key = "palette_header") { GsSectionHeader(title = "色板") }
            item(key = "palette") { PaletteCard() }
            item(key = "badge_header") { GsSectionHeader(title = "元素徽章") }
            item(key = "badges") {
                BadgesCard(
                    selectedElements = state.selectedElements,
                    onAction = onAction,
                )
            }
            item(key = "avatar_header") { GsSectionHeader(title = "头像") }
            item(key = "avatars") { AvatarsCard() }
            item(key = "resin_header") { GsSectionHeader(title = "树脂环") }
            item(key = "resin") {
                ResinCard(
                    current = state.resinCurrent,
                    onAction = onAction,
                )
            }
            item(key = "team_header") { GsSectionHeader(title = "配队卡") }
            item(key = "team_full") {
                GsTeamCard(
                    title = "国家队",
                    subtitle = "四人满编",
                    members = listOf(
                        GsTeamMember("雷神", ElementType.ELECTRO, Rarity.FIVE, "C0"),
                        GsTeamMember("行秋", ElementType.HYDRO, Rarity.FOUR, "Lv.90"),
                        GsTeamMember("香菱", ElementType.PYRO, Rarity.FOUR, "Lv.90"),
                        GsTeamMember("班尼特", ElementType.PYRO, Rarity.FOUR, "Lv.90"),
                    ),
                    tags = listOf("国家队", "雷九万班"),
                    onClick = {},
                )
            }
            item(key = "team_partial") {
                GsTeamCard(
                    title = "三人示例",
                    subtitle = "缺少一名成员",
                    members = listOf(
                        GsTeamMember("雷神", ElementType.ELECTRO, Rarity.FIVE, "C0"),
                        GsTeamMember("行秋", ElementType.HYDRO, Rarity.FOUR, "Lv.90"),
                        GsTeamMember("香菱", ElementType.PYRO, Rarity.FOUR, "Lv.90"),
                    ),
                    tags = listOf("示例"),
                )
            }
            item(key = "empty_header") { GsSectionHeader(title = "空状态") }
            item(key = "empty") {
                GsCard {
                    GsEmptyState(
                        title = "暂无内容",
                        description = "点击下方操作可打开 Dialog",
                        actionText = "打开 Dialog",
                        onAction = { onAction(CatalogAction.OpenDialog) },
                    )
                }
            }
            item(key = "overlay_header") { GsSectionHeader(title = "浮层") }
            item(key = "overlay_buttons") {
                GsCard {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(spacing.sm),
                    ) {
                        Button(onClick = { onAction(CatalogAction.OpenSheet) }) {
                            Text(text = "打开 BottomSheet")
                        }
                        Button(onClick = { onAction(CatalogAction.OpenDialog) }) {
                            Text(text = "打开 Dialog")
                        }
                    }
                }
            }
            item(key = "blur_header") { GsSectionHeader(title = "模糊演示") }
            item(key = "blur") { BlurDemoCard() }
            item(key = "typography_header") { GsSectionHeader(title = "排版") }
            item(key = "typography") { TypographyCard() }
            item(key = "genui_header") { GsSectionHeader(title = "生成式 UI 引擎 (L1–L4)") }
            item(key = "genui_showcase") { GenUiShowcaseSection() }
        }

        OverlayBottomSheet(
            show = state.showSheet,
            title = "筛选",
            onDismissRequest = { onAction(CatalogAction.DismissSheet) },
            surface = gsBottomSheetSurface(),
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                ElementChipFlow(
                    selectedElements = state.selectedElements,
                    onAction = onAction,
                )
                Spacer(Modifier.height(GsTheme.spacing.md))
                Box(
                    modifier = Modifier.fillMaxWidth(),
                    contentAlignment = Alignment.CenterEnd,
                ) {
                    TextButton(
                        text = "完成",
                        onClick = { onAction(CatalogAction.DismissSheet) },
                        colors = ButtonDefaults.textButtonColorsPrimary(),
                    )
                }
            }
        }

        OverlayDialog(
            show = state.showDialog,
            title = "提示",
            summary = "确认执行此操作？",
            onDismissRequest = { onAction(CatalogAction.DismissDialog) },
            surface = gsDialogSurface(),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(GsTheme.spacing.sm),
            ) {
                Box(modifier = Modifier.weight(1f)) {
                    TextButton(
                        text = "取消",
                        onClick = { onAction(CatalogAction.DismissDialog) },
                        colors = ButtonDefaults.textButtonColors(),
                    )
                }
                Box(modifier = Modifier.weight(1f)) {
                    TextButton(
                        text = "确认",
                        onClick = { onAction(CatalogAction.DismissDialog) },
                        colors = ButtonDefaults.textButtonColorsPrimary(),
                    )
                }
            }
        }
    }
}

@Composable
private fun ThemeSectionCard(
    themeConfig: GsThemeConfig,
    onAction: (CatalogAction) -> Unit,
) {
    GsCard(insideMargin = PaddingValues(0.dp)) {
        OverlayDropdownPreference(
            items = ThemeModeOptions,
            selectedIndex = themeConfig.mode.ordinal,
            title = "主题模式",
            onSelectedIndexChange = { index ->
                onAction(CatalogAction.SetThemeMode(GsThemeMode.entries[index]))
            },
        )
        SwitchPreference(
            checked = themeConfig.monet,
            onCheckedChange = { onAction(CatalogAction.SetMonet(it)) },
            title = "Monet 动态取色",
            summary = if (themeConfig.accentElement != null) {
                "已被元素强调色覆盖"
            } else {
                "跟随壁纸取色"
            },
        )
        OverlayDropdownPreference(
            items = AccentOptions,
            selectedIndex = themeConfig.accentElement?.let { it.ordinal + 1 } ?: 0,
            title = "元素强调色",
            onSelectedIndexChange = { index ->
                onAction(
                    CatalogAction.SetAccent(
                        if (index == 0) null else ElementType.entries[index - 1],
                    ),
                )
            },
        )
        SwitchPreference(
            checked = themeConfig.reduceEffects,
            onCheckedChange = { onAction(CatalogAction.SetReduceEffects(it)) },
            title = "降低视觉特效",
            summary = if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
                "当前设备不支持实时模糊（需 Android 13+）"
            } else {
                "关闭实时模糊与动画"
            },
        )
    }
}

@Composable
private fun PaletteCard() {
    val colors = GsTheme.colors
    val shapes = GsTheme.shapes
    val spacing = GsTheme.spacing
    val typography = GsTheme.typography
    val colorScheme = MiuixTheme.colorScheme
    GsCard {
        Column(verticalArrangement = Arrangement.spacedBy(spacing.sm)) {
            ElementType.entries.forEach { element ->
                val elementColors = colors.element(element)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(spacing.xs),
                ) {
                    Text(
                        text = element.displayName,
                        modifier = Modifier.width(20.dp),
                        style = MiuixTheme.textStyles.body2,
                        color = colorScheme.onSurface,
                    )
                    Box(
                        modifier = Modifier
                            .size(24.dp)
                            .clip(RoundedCornerShape(shapes.swatch))
                            .background(elementColors.primary),
                    )
                    Text(
                        text = "%08X".format(elementColors.primary.toArgb()),
                        style = typography.numberCaption,
                        color = colorScheme.onSurfaceVariantSummary,
                    )
                    Box(
                        modifier = Modifier
                            .size(24.dp)
                            .clip(RoundedCornerShape(shapes.swatch))
                            .background(elementColors.container),
                    )
                    Text(
                        text = "%08X".format(elementColors.container.toArgb()),
                        style = typography.numberCaption,
                        color = colorScheme.onSurfaceVariantSummary,
                    )
                }
            }
            Spacer(Modifier.height(spacing.xs))
            listOf(
                "5★" to colors.rarity5,
                "4★" to colors.rarity4,
                "3★" to colors.rarity3,
                "1–2★" to colors.rarityLow,
            ).forEach { (label, gradient) ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(spacing.sm),
                ) {
                    Text(
                        text = label,
                        modifier = Modifier.width(36.dp),
                        style = MiuixTheme.textStyles.footnote1,
                        color = colorScheme.onSurface,
                    )
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(14.dp)
                            .clip(RoundedCornerShape(shapes.swatch))
                            .background(gradient.brush()),
                    )
                }
            }
            Spacer(Modifier.height(spacing.xs))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(spacing.md),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                listOf(
                    "正常" to colors.resinNormal,
                    "即将回满" to colors.resinNearFull,
                    "已满" to colors.resinFull,
                ).forEach { (label, color) ->
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(spacing.xs),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(24.dp)
                                .clip(RoundedCornerShape(shapes.swatch))
                                .background(color),
                        )
                        Text(
                            text = label,
                            style = MiuixTheme.textStyles.footnote2,
                            color = colorScheme.onSurfaceVariantSummary,
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ElementChipFlow(
    selectedElements: Set<ElementType>,
    onAction: (CatalogAction) -> Unit,
) {
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(GsTheme.spacing.sm),
        verticalArrangement = Arrangement.spacedBy(GsTheme.spacing.sm),
    ) {
        ElementType.entries.forEach { element ->
            GsElementChip(
                element = element,
                selected = element in selectedElements,
                onClick = { onAction(CatalogAction.ToggleElement(element)) },
            )
        }
    }
}

@Composable
private fun BadgesCard(
    selectedElements: Set<ElementType>,
    onAction: (CatalogAction) -> Unit,
) {
    GsCard {
        ElementChipFlow(
            selectedElements = selectedElements,
            onAction = onAction,
        )
        Spacer(Modifier.height(GsTheme.spacing.md))
        Row(
            horizontalArrangement = Arrangement.spacedBy(GsTheme.spacing.md),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ElementType.entries.forEach { element ->
                GsElementChip(element = element, showLabel = false)
            }
        }
    }
}

@Composable
private fun AvatarsCard() {
    val spacing = GsTheme.spacing
    GsCard {
        Column(verticalArrangement = Arrangement.spacedBy(spacing.md)) {
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(spacing.sm),
            ) {
                ElementType.entries.forEachIndexed { index, element ->
                    GsAvatar(
                        name = element.displayName,
                        rarity = Rarity.FIVE,
                        element = element,
                        size = GsAvatarSize.Medium,
                        badgeText = "C$index",
                    )
                }
            }
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(spacing.sm),
            ) {
                ElementType.entries.forEach { element ->
                    GsAvatar(
                        name = element.displayName,
                        rarity = Rarity.FOUR,
                        element = element,
                        size = GsAvatarSize.Medium,
                        badgeText = "Lv.90",
                    )
                }
            }
            Row(
                horizontalArrangement = Arrangement.spacedBy(spacing.md),
                verticalAlignment = Alignment.Bottom,
            ) {
                GsAvatar(
                    name = "小",
                    rarity = Rarity.FIVE,
                    element = ElementType.ANEMO,
                    size = GsAvatarSize.Small,
                    badgeText = "C0",
                )
                GsAvatar(
                    name = "中",
                    rarity = Rarity.FIVE,
                    element = ElementType.ANEMO,
                    size = GsAvatarSize.Medium,
                    badgeText = "C0",
                )
                GsAvatar(
                    name = "大",
                    rarity = Rarity.FIVE,
                    element = ElementType.ANEMO,
                    size = GsAvatarSize.Large,
                    badgeText = "C0",
                )
            }
            Row(
                horizontalArrangement = Arrangement.spacedBy(spacing.md),
            ) {
                GsAvatar(
                    name = "三",
                    rarity = Rarity.THREE,
                    element = ElementType.CRYO,
                    badgeText = "Lv.1",
                )
                GsAvatar(
                    name = "一",
                    rarity = Rarity.ONE,
                    element = ElementType.GEO,
                    badgeText = "Lv.1",
                )
            }
        }
    }
}

@Composable
private fun ResinCard(
    current: Int,
    onAction: (CatalogAction) -> Unit,
) {
    val spacing = GsTheme.spacing
    GsCard {
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                GsResinRing(current = 60, size = 84.dp, strokeWidth = 6.dp)
                GsResinRing(current = 172, size = 84.dp, strokeWidth = 6.dp)
                GsResinRing(current = 200, size = 84.dp, strokeWidth = 6.dp)
            }
            Spacer(Modifier.height(spacing.lg))
            GsResinRing(
                current = current,
                caption = when (gsResinStateOf(current, 200)) {
                    GsResinState.Normal -> "正常恢复中"
                    GsResinState.NearFull -> "即将回满"
                    GsResinState.Full -> "已回满"
                },
            )
            Spacer(Modifier.height(spacing.md))
            Row(horizontalArrangement = Arrangement.spacedBy(spacing.md)) {
                Button(onClick = { onAction(CatalogAction.AdjustResin(-20)) }) {
                    Text(text = "−20")
                }
                Button(onClick = { onAction(CatalogAction.AdjustResin(20)) }) {
                    Text(text = "+20")
                }
            }
        }
    }
}

@Composable
private fun BlurDemoCard() {
    val backdrop = rememberGsBackdrop()
    val effects = GsTheme.effects
    val shapes = GsTheme.shapes
    GsCard {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(160.dp),
        ) {
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .gsBackdropSource(backdrop)
                    .background(
                        Brush.linearGradient(
                            ElementType.entries.map { GsTheme.colors.element(it).primary },
                        ),
                    ),
            )
            Box(
                modifier = Modifier
                    .align(Alignment.Center)
                    .size(width = 220.dp, height = 72.dp)
                    .gsFrostedSurface(backdrop, RoundedCornerShape(shapes.card)),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = if (effects.blurEnabled) {
                        "实时模糊"
                    } else {
                        "半透明降级（API ${Build.VERSION.SDK_INT} / 已降低特效）"
                    },
                    modifier = Modifier.padding(horizontal = 8.dp),
                    style = MiuixTheme.textStyles.body2,
                    color = MiuixTheme.colorScheme.onSurface,
                    textAlign = TextAlign.Center,
                )
            }
        }
    }
}

@Composable
private fun TypographyCard() {
    val styles = MiuixTheme.textStyles
    val color = MiuixTheme.colorScheme.onSurface
    val spacing = GsTheme.spacing
    GsCard {
        Column(verticalArrangement = Arrangement.spacedBy(spacing.xxs)) {
            Text(text = "Title 1 标题", style = styles.title1, color = color)
            Text(text = "Title 2 标题", style = styles.title2, color = color)
            Text(text = "Title 3 标题", style = styles.title3, color = color)
            Text(text = "Title 4 标题", style = styles.title4, color = color)
            Text(text = "Headline 1 标题", style = styles.headline1, color = color)
            Text(text = "Headline 2 标题", style = styles.headline2, color = color)
            Text(text = "Subtitle 副标题", style = styles.subtitle, color = color)
            Text(text = "Main 正文", style = styles.main, color = color)
            Text(text = "Body 1 正文", style = styles.body1, color = color)
            Text(text = "Body 2 正文", style = styles.body2, color = color)
            Text(text = "Paragraph 段落", style = styles.paragraph, color = color)
            Text(text = "Button 按钮", style = styles.button, color = color)
            Text(text = "Footnote 1 注释", style = styles.footnote1, color = color)
            Text(text = "Footnote 2 注释", style = styles.footnote2, color = color)
            Spacer(Modifier.height(spacing.sm))
            Text(
                text = "1111 / 8888",
                style = GsTheme.typography.numberBody,
                color = color,
            )
            Text(
                text = "1111 / 8888",
                style = styles.body1,
                color = color,
            )
        }
    }
}

/**
 * Phase G5A interactive showcase section: lets the user switch between all six L1–L4 presets
 * and exercise live controls, QuickJS reactive compute, Canvas tooltips/panZoom, write
 * confirmation dialogs, and the isolated L4 artifact sheet directly inside Catalog.
 */
@Composable
private fun GenUiShowcaseSection() {
    val presets = remember { GenUiShowcasePresets.all() }
    val wikiIndex = remember { GenUiShowcasePresets.sampleWikiIndex() }
    var selectedIndex by remember { mutableIntStateOf(0) }
    val safeIndex = selectedIndex.coerceIn(0, presets.lastIndex)
    val selected = presets[safeIndex]
    val colorScheme = MiuixTheme.colorScheme
    val shapes = GsTheme.shapes
    val spacing = GsTheme.spacing

    GsCard {
        Column(verticalArrangement = Arrangement.spacedBy(spacing.sm)) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(spacing.xs),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                presets.forEachIndexed { index, preset ->
                    val active = index == safeIndex
                    Text(
                        text = preset.label,
                        style = MiuixTheme.textStyles.footnote1,
                        color = if (active) colorScheme.onPrimary else colorScheme.onSurface,
                        modifier = Modifier
                            .squircleClip(shapes.chip)
                            .squircleBackground(
                                if (active) colorScheme.primary else colorScheme.surfaceContainerHigh,
                                shapes.chip,
                            )
                            .clickable { selectedIndex = index }
                            .padding(horizontal = 12.dp, vertical = 6.dp),
                    )
                }
            }
            Text(
                text = "${selected.tierLabel} · ${selected.label}",
                style = MiuixTheme.textStyles.footnote1,
                color = colorScheme.primary,
            )
            GenUiSurfaceHost(
                surface = selected.surface,
                wikiIndex = wikiIndex,
                actionDispatcher = CatalogShowcaseActionDispatcher,
            )
        }
    }
}

private object CatalogShowcaseActionDispatcher : GenUiActionDispatcher {
    override suspend fun dispatchVerified(
        action: GenUiClientAction,
        confirmedByUser: Boolean,
    ): GenUiActionOutcome = GenUiActionOutcome(
        ok = true,
        message = if (confirmedByUser) {
            "Catalog 演练：已确认执行 ${action.name}"
        } else {
            "Catalog 演练：已记录 ${action.name}"
        },
    )
}

@Preview(name = "Catalog Light", showBackground = true)
@Composable
private fun CatalogLightPreview() {
    GsTheme(GsThemeConfig(mode = GsThemeMode.Light)) {
        CatalogScreen(
            themeConfig = GsThemeConfig(mode = GsThemeMode.Light),
            state = CatalogUiState(),
            onAction = {},
        )
    }
}

@Preview(name = "Catalog Dark", showBackground = true)
@Composable
private fun CatalogDarkPreview() {
    GsTheme(GsThemeConfig(mode = GsThemeMode.Dark)) {
        CatalogScreen(
            themeConfig = GsThemeConfig(mode = GsThemeMode.Dark),
            state = CatalogUiState(),
            onAction = {},
        )
    }
}
