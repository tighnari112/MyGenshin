package com.mygenshin.feature.box

import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.itos.coui.effect.SpotlightPreset
import com.itos.coui.icon.Icon
import com.itos.coui.scroll.couiVerticalScroll
import com.itos.coui.shape.CouiShape
import com.mygenshin.core.designsystem.effect.gsFrostedSurface
import com.mygenshin.core.designsystem.effect.gsSpotlight
import com.mygenshin.core.designsystem.effect.gsSpringPress
import com.mygenshin.core.designsystem.icon.GsIcons
import com.mygenshin.core.designsystem.theme.GsTheme
import com.mygenshin.core.designsystem.theme.GsThemeConfig
import com.mygenshin.core.designsystem.theme.GsThemeMode
import com.mygenshin.core.designsystem.theme.gsBackground
import com.mygenshin.core.designsystem.theme.gsBorder
import com.mygenshin.core.designsystem.theme.gsClip
import com.mygenshin.core.model.AccountRepository
import com.mygenshin.core.model.ElementType
import com.mygenshin.core.model.MiyousheAccount
import com.mygenshin.core.model.OwnedCharacter
import com.mygenshin.core.model.OwnedWeapon
import com.mygenshin.core.model.PlayerDataRepository
import com.mygenshin.core.model.Rarity
import com.mygenshin.core.model.WeaponType
import com.mygenshin.core.ui.GsActionIcon
import com.mygenshin.core.ui.GsAvatar
import com.mygenshin.core.ui.GsAvatarSize
import com.mygenshin.core.ui.GsBottomSheet
import com.mygenshin.core.ui.GsCard
import com.mygenshin.core.ui.GsChip
import com.mygenshin.core.ui.GsControlSurface
import com.mygenshin.core.ui.GsChipStrip
import com.mygenshin.core.ui.GsElementChip
import com.mygenshin.core.ui.GsEmptyState
import com.mygenshin.core.ui.GsGeetestVerifySheet
import com.mygenshin.core.ui.GsInfiniteProgressIndicator
import com.mygenshin.core.ui.GsNetworkImage
import com.mygenshin.core.ui.GsPage
import com.mygenshin.core.ui.GsPreviewSurface
import com.mygenshin.core.ui.GsText
import com.mygenshin.core.ui.GsTextButton

@Composable
fun BoxRoute(
    accountRepository: AccountRepository,
    playerDataRepository: PlayerDataRepository,
    contentPadding: PaddingValues,
    onOpenLogin: () -> Unit,
    onOpenCharacterDetail: (String) -> Unit,
    onOpenEnka: () -> Unit = {},
    onOpenBattleChronicle: () -> Unit = {},
    onOpenGacha: () -> Unit = {},
    onOpenTravelerDiary: () -> Unit = {},
) {
    val viewModel: BoxViewModel = viewModel(
        factory = BoxViewModel.factory(
            accountRepository = accountRepository,
            playerDataRepository = playerDataRepository,
        ),
    )
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    var showVerifySheet by remember { mutableStateOf(false) }

    BoxScreen(
        state = state,
        onAction = { action ->
            when (action) {
                BoxAction.Login -> onOpenLogin()
                is BoxAction.OpenCharacter -> onOpenCharacterDetail(action.characterId)
                else -> viewModel.onAction(action)
            }
        },
        contentPadding = contentPadding,
        onOpenEnka = onOpenEnka,
        onOpenBattleChronicle = onOpenBattleChronicle,
        onOpenGacha = onOpenGacha,
        onOpenTravelerDiary = onOpenTravelerDiary,
        onStartVerification = { showVerifySheet = true },
    )

    GsGeetestVerifySheet(
        show = showVerifySheet,
        onDismiss = { showVerifySheet = false },
        onCreateChallenge = { playerDataRepository.createVerification() },
        onSubmitValidation = { validation, useBbs ->
            playerDataRepository.verifyVerification(validation, useBbs)
        },
        onVerified = { viewModel.onAction(BoxAction.RetrySync) },
    )
}

@Composable
fun BoxScreen(
    state: BoxUiState,
    onAction: (BoxAction) -> Unit,
    contentPadding: PaddingValues,
    onOpenEnka: () -> Unit = {},
    onOpenBattleChronicle: () -> Unit = {},
    onOpenGacha: () -> Unit = {},
    onOpenTravelerDiary: () -> Unit = {},
    onStartVerification: () -> Unit = {},
) {
    val filtered = remember(state.characters, state.filter) {
        filterAndSortOwnedCharacters(state.characters, state.filter)
    }
    val summary = remember(state.characters) {
        summarizeOwnedCharacters(state.characters)
    }

    GsPage(
        title = "角色",
        actions = {
            if (state.isLoggedIn) {
                GsActionIcon(
                    symbol = GsIcons.Refresh,
                    contentDescription = "同步角色面板",
                    onClick = { onAction(BoxAction.Refresh) },
                )
                if (state.characters.isNotEmpty()) {
                    GsActionIcon(
                        symbol = GsIcons.Filter,
                        contentDescription = "筛选与排序",
                        onClick = { onAction(BoxAction.OpenFilterSheet) },
                    )
                }
            }
        },
        contentPadding = contentPadding,
    ) {
        item(key = "box_quick_hub") {
            BoxQuickHubRow(
                onOpenEnka = onOpenEnka,
                onOpenBattleChronicle = onOpenBattleChronicle,
                onOpenGacha = onOpenGacha,
                onOpenTravelerDiary = onOpenTravelerDiary,
            )
        }
        if (!state.isLoggedIn) {
            item(key = "box_not_logged_in") {
                GsCard {
                    GsEmptyState(
                        compact = true,
                        title = "尚未登录米游社",
                        description = "登录后同步角色与练度。展柜和抽卡统计可直接使用。",
                        icon = GsIcons.TabBox,
                        actionText = "去登录",
                        onAction = { onAction(BoxAction.Login) },
                    )
                }
            }
        } else {
            val hasNotice = state.verificationRequired || state.errorMessage != null
            if (hasNotice) {
                item(key = "box_sync_notice") {
                    BoxSyncNoticeCard(
                        verificationRequired = state.verificationRequired,
                        message = state.errorMessage,
                        hasCachedCharacters = state.characters.isNotEmpty(),
                        onStartVerification = onStartVerification,
                        onRetry = { onAction(BoxAction.RetrySync) },
                    )
                }
            }
            if (state.characters.isNotEmpty()) {
                item(key = "box_summary") {
                    BoxSummaryCard(summary = summary)
                }
                item(key = "box_quick_filters") {
                    BoxQuickFilterRow(state = state, onAction = onAction)
                }
            }
            when {
                state.characters.isEmpty() && hasNotice -> Unit // Already shown above.
                state.characters.isEmpty() && state.isRefreshing -> {
                    item(key = "box_loading") {
                        GsCard {
                            Column(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalAlignment = Alignment.CenterHorizontally,
                            ) {
                                GsInfiniteProgressIndicator(Modifier.fillMaxWidth())
                                Spacer(Modifier.height(12.dp))
                                GsText(
                                    text = "正在同步角色面板…",
                                    style = GsTheme.textStyles.body2,
                                    color = GsTheme.colorScheme.onSurfaceVariantSummary,
                                    textAlign = TextAlign.Center,
                                )
                            }
                        }
                    }
                }

                state.characters.isEmpty() -> {
                    item(key = "box_empty") {
                        GsCard {
                            GsEmptyState(
                                compact = true,
                                title = "角色盒子为空",
                                description = "点击刷新同步你已拥有的角色",
                                icon = GsIcons.TabBox,
                                actionText = "同步角色",
                                onAction = { onAction(BoxAction.Refresh) },
                            )
                        }
                    }
                }

                filtered.isEmpty() -> {
                    item(key = "box_filter_empty") {
                        GsCard {
                            GsEmptyState(
                                compact = true,
                                title = "没有符合筛选条件的角色",
                                description = "试试调整元素或星级筛选",
                                icon = GsIcons.Filter,
                                actionText = "清除筛选",
                                onAction = { onAction(BoxAction.ResetFilters) },
                            )
                        }
                    }
                }

                else -> {
                    val rows = filtered.chunked(3)
                    items(
                        items = rows,
                        key = { row -> "box_row_${row.first().id}" },
                    ) { row ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp)
                                .padding(bottom = 10.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            row.forEach { character ->
                                BoxCharacterCard(
                                    character = character,
                                    modifier = Modifier.weight(1f),
                                    onClick = {
                                        onAction(BoxAction.OpenCharacter(character.id.toString()))
                                    },
                                )
                            }
                            repeat(3 - row.size) {
                                Spacer(modifier = Modifier.weight(1f))
                            }
                        }
                    }
                }
            }
        }
    }

    BoxFilterSheet(state = state, onAction = onAction)
}

@Composable
private fun BoxSyncNoticeCard(
    verificationRequired: Boolean,
    message: String?,
    hasCachedCharacters: Boolean,
    onStartVerification: () -> Unit,
    onRetry: () -> Unit,
) {
    val colorScheme = GsTheme.colorScheme
    GsCard {
        if (verificationRequired) {
            Column(modifier = Modifier.fillMaxWidth()) {
                GsText(
                    text = "需要完成米游社安全验证",
                    style = GsTheme.emphasized(GsTheme.textStyles.main, FontWeight.Medium),
                    color = colorScheme.onSurface,
                )
                Spacer(Modifier.height(4.dp))
                GsText(
                    text = message ?: "点击下方按钮在应用内手动完成极验安全验证，通过后将自动同步角色",
                    style = GsTheme.textStyles.body2,
                    color = colorScheme.onSurfaceVariantSummary,
                )
                if (hasCachedCharacters) {
                    Spacer(Modifier.height(4.dp))
                    GsText(
                        text = "已保留上次同步的角色列表",
                        style = GsTheme.textStyles.footnote2,
                        color = colorScheme.onSurfaceVariantSummary,
                    )
                }
                Spacer(Modifier.height(12.dp))
                Row(
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    GsTextButton(
                        text = "完成安全验证",
                        onClick = onStartVerification,
                        primary = true,
                    )
                    GsTextButton(
                        text = "直接重试",
                        onClick = onRetry,
                    )
                }
            }
        } else {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    GsText(
                        text = "同步角色时遇到问题",
                        style = GsTheme.emphasized(GsTheme.textStyles.main, FontWeight.Medium),
                        color = colorScheme.onSurface,
                    )
                    Spacer(Modifier.height(2.dp))
                    GsText(
                        text = message ?: if (hasCachedCharacters) "已保留上次缓存，请稍后重试" else "请稍后重试",
                        style = GsTheme.textStyles.footnote1,
                        color = colorScheme.onSurfaceVariantSummary,
                    )
                }
                GsTextButton(
                    text = "重试",
                    onClick = onRetry,
                    minHeight = 36.dp,
                    insideMargin = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                    primary = true,
                )
            }
        }
    }
}

@Composable
private fun BoxQuickHubRow(
    onOpenEnka: () -> Unit,
    onOpenBattleChronicle: () -> Unit,
    onOpenGacha: () -> Unit,
    onOpenTravelerDiary: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = GsTheme.spacing.pageHorizontal)
            .padding(bottom = 12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            BoxQuickHubTile(
                title = "Enka 展柜",
                subtitle = "练度面板",
                symbol = GsIcons.Search,
                onClick = onOpenEnka,
                modifier = Modifier.weight(1f),
            )
            BoxQuickHubTile(
                title = "战绩中心",
                subtitle = "深渊探索",
                symbol = GsIcons.TabToday,
                onClick = onOpenBattleChronicle,
                modifier = Modifier.weight(1f),
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            BoxQuickHubTile(
                title = "抽卡统计",
                subtitle = "记录走势",
                symbol = GsIcons.Bookmark,
                onClick = onOpenGacha,
                modifier = Modifier.weight(1f),
            )
            BoxQuickHubTile(
                title = "旅行者札记",
                subtitle = "原石月报",
                symbol = GsIcons.TabProfile,
                onClick = onOpenTravelerDiary,
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun BoxQuickHubTile(
    title: String,
    subtitle: String,
    symbol: ImageVector,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colorScheme = GsTheme.colorScheme
    val shapes = GsTheme.shapes
    val shape = CouiShape(shapes.cardInner)
    GsControlSurface(modifier, shape) { backdrop ->
        Column(
            modifier = Modifier.fillMaxWidth()
                .gsSpringPress(enabled = true, inScrollable = true)
                .then(
                    if (backdrop != null) Modifier.gsFrostedSurface(backdrop, shape)
                    else Modifier.gsBackground(colorScheme.surfaceContainer, shapes.cardInner),
                )
                .gsClip(shapes.cardInner)
                .gsBorder(0.75.dp, colorScheme.outline.copy(alpha = 0.45f), shapes.cardInner)
                .gsSpotlight(enabled = true, inScrollable = true, preset = SpotlightPreset.OpaqueMedium2)
                .clickable(onClick = onClick)
                .padding(horizontal = 12.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Icon(
                imageVector = symbol,
                contentDescription = title,
                tint = colorScheme.primary,
                modifier = Modifier.size(18.dp),
            )
            Spacer(Modifier.height(2.dp))
            GsText(
                text = title,
                style = GsTheme.emphasized(GsTheme.textStyles.body2, FontWeight.SemiBold),
                color = colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            GsText(
                text = subtitle,
                style = GsTheme.textStyles.footnote2,
                color = colorScheme.onSurfaceVariantSummary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun BoxSummaryCard(summary: BoxSummary) {
    GsCard {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            BoxSummaryStat(
                label = "拥有总数",
                value = summary.total.toString(),
                modifier = Modifier.weight(1f),
            )
            BoxSummaryStat(
                label = "5★ 角色",
                value = summary.fiveStar.toString(),
                modifier = Modifier.weight(1f),
            )
            BoxSummaryStat(
                label = "Lv.90 满级",
                value = summary.maxLevel.toString(),
                modifier = Modifier.weight(1f),
            )
            BoxSummaryStat(
                label = "好感 Lv.10",
                value = summary.maxFetter.toString(),
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun BoxSummaryStat(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
) {
    val colorScheme = GsTheme.colorScheme
    Column(
        modifier = modifier
            .gsBackground(colorScheme.surfaceContainer, GsTheme.shapes.cardInner)
            .padding(horizontal = 4.dp, vertical = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        GsText(
            text = value,
            style = GsTheme.typography.numberTitle,
            color = colorScheme.onSurface,
            maxLines = 1,
        )
        Spacer(Modifier.height(2.dp))
        GsText(
            text = label,
            style = GsTheme.textStyles.footnote2,
            color = colorScheme.onSurfaceVariantSummary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun BoxQuickFilterRow(
    state: BoxUiState,
    onAction: (BoxAction) -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = 8.dp),
    ) {
        GsChipStrip {
            ElementType.entries.forEach { element ->
                GsElementChip(
                    element = element,
                    selected = element in state.filter.selectedElements,
                    onClick = { onAction(BoxAction.ToggleElement(element)) },
                )
            }
        }
        Spacer(Modifier.height(8.dp))
        GsChipStrip(spacing = 10.dp) {
            BoxSortMode.entries.forEach { mode ->
                BoxChip(
                    label = mode.label,
                    selected = state.filter.sortMode == mode,
                    onClick = { onAction(BoxAction.SetSortMode(mode)) },
                )
            }
            BoxChip(
                label = if (state.filter.activeCount > 0) {
                    "筛选 (${state.filter.activeCount})"
                } else {
                    "筛选"
                },
                selected = state.filter.activeCount > 0,
                onClick = { onAction(BoxAction.OpenFilterSheet) },
            )
        }
    }
}

@Composable
private fun BoxChip(
    label: String,
    selected: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    GsChip(
        label = label,
        selected = selected,
        modifier = modifier,
        onClick = onClick,
    )
}

@Composable
private fun BoxCharacterCard(
    character: OwnedCharacter,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val colorScheme = GsTheme.colorScheme
    val shapes = GsTheme.shapes
    val colors = GsTheme.colors
    Column(
        modifier = modifier
            .gsSpringPress(enabled = true, inScrollable = true)
            .gsClip(shapes.card)
            .gsBackground(colorScheme.surfaceContainer, shapes.card)
            .gsBorder(width = 1.dp, color = colorScheme.outline, cornerRadius = shapes.card)
            .gsSpotlight(enabled = true, inScrollable = true, preset = SpotlightPreset.OpaqueMedium2)
            .clickable(onClick = onClick)
            .padding(horizontal = 6.dp, vertical = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        GsAvatar(
            name = character.name,
            rarity = character.rarity,
            element = character.element,
            size = GsAvatarSize.Medium,
            badgeText = "C${character.activedConstellationNum}",
            image = {
                GsNetworkImage(
                    icon = character.icon,
                    contentDescription = character.name,
                    modifier = Modifier.matchParentSize(),
                    fallback = {
                        GsText(
                            text = character.name.take(1),
                            style = GsTheme.emphasized(GsTheme.textStyles.title3, FontWeight.SemiBold),
                            color = colors.onRarity,
                        )
                    },
                )
            },
        )
        Spacer(Modifier.height(6.dp))
        GsText(
            text = character.name,
            style = GsTheme.textStyles.footnote1,
            color = colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        GsText(
            text = "Lv.${character.level}",
            style = GsTheme.typography.numberCaption,
            color = colorScheme.onSurfaceVariantSummary,
            maxLines = 1,
        )
        GsText(
            text = character.weapon?.name.orEmpty().ifBlank { "—" },
            style = GsTheme.textStyles.footnote2,
            color = colorScheme.onSurfaceVariantSummary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun BoxFilterSheet(
    state: BoxUiState,
    onAction: (BoxAction) -> Unit,
) {
    val colorScheme = GsTheme.colorScheme
    GsBottomSheet(
        show = state.showFilterSheet,
        title = "筛选与排序",
        onDismissRequest = { onAction(BoxAction.DismissFilterSheet) },
        scrollableContent = false,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 480.dp)
                .couiVerticalScroll(rememberScrollState()),
        ) {
            GsText(
                text = "元素",
                style = GsTheme.textStyles.subtitle,
                color = colorScheme.onSurfaceVariantSummary,
            )
            Spacer(Modifier.height(8.dp))
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                ElementType.entries.forEach { element ->
                    GsElementChip(
                        element = element,
                        selected = element in state.filter.selectedElements,
                        onClick = { onAction(BoxAction.ToggleElement(element)) },
                    )
                }
            }

            Spacer(Modifier.height(16.dp))
            GsText(
                text = "星级",
                style = GsTheme.textStyles.subtitle,
                color = colorScheme.onSurfaceVariantSummary,
            )
            Spacer(Modifier.height(8.dp))
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                listOf(Rarity.FIVE, Rarity.FOUR).forEach { rarity ->
                    BoxChip(
                        label = "${rarity.stars}★",
                        selected = rarity in state.filter.selectedRarities,
                        onClick = { onAction(BoxAction.ToggleRarity(rarity)) },
                    )
                }
            }

            Spacer(Modifier.height(16.dp))
            GsText(
                text = "排序方式",
                style = GsTheme.textStyles.subtitle,
                color = colorScheme.onSurfaceVariantSummary,
            )
            Spacer(Modifier.height(8.dp))
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                BoxSortMode.entries.forEach { mode ->
                    BoxChip(
                        label = mode.label,
                        selected = state.filter.sortMode == mode,
                        onClick = { onAction(BoxAction.SetSortMode(mode)) },
                    )
                }
            }

            Spacer(Modifier.height(16.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                GsTextButton(
                    text = "重置",
                    onClick = { onAction(BoxAction.ResetFilters) },
                    modifier = Modifier.weight(1f),
                )
                GsTextButton(
                    text = "完成",
                    onClick = { onAction(BoxAction.DismissFilterSheet) },
                    modifier = Modifier.weight(1f),
                    primary = true,
                )
            }
        }
    }
}

private val PreviewAccount = MiyousheAccount(
    id = "preview",
    nickname = "旅行者",
    activeGameUid = "100000001",
    activeServer = "cn_gf01",
    activeServerName = "天空岛",
    activeRoleNickname = "旅行者",
    activeRoleLevel = 60,
    isSelected = true,
)

private val PreviewCharacters = listOf(
    OwnedCharacter(
        gameUid = "100000001",
        id = 10000052,
        name = "雷电将军",
        element = ElementType.ELECTRO,
        weaponType = WeaponType.POLEARM,
        rarity = Rarity.FIVE,
        level = 90,
        fetter = 10,
        activedConstellationNum = 2,
        icon = "UI_AvatarIcon_Shougun",
        weapon = OwnedWeapon(
            id = 13501,
            name = "薙草之稻光",
            icon = "UI_EquipIcon_Pole_Narukami",
            rarity = Rarity.FIVE,
            weaponType = WeaponType.POLEARM,
            level = 90,
            promoteLevel = 6,
            affixLevel = 1,
            mainStatLabel = "基础攻击力",
            mainStatValue = "608",
        ),
    ),
    OwnedCharacter(
        gameUid = "100000001",
        id = 10000025,
        name = "行秋",
        element = ElementType.HYDRO,
        weaponType = WeaponType.SWORD,
        rarity = Rarity.FOUR,
        level = 80,
        fetter = 10,
        activedConstellationNum = 6,
        icon = "UI_AvatarIcon_Xingqiu",
    ),
    OwnedCharacter(
        gameUid = "100000001",
        id = 10000073,
        name = "纳西妲",
        element = ElementType.DENDRO,
        weaponType = WeaponType.CATALYST,
        rarity = Rarity.FIVE,
        level = 80,
        fetter = 8,
        activedConstellationNum = 1,
        icon = "UI_AvatarIcon_Nahida",
    ),
)

@Preview(name = "Box Light", showBackground = true)
@Composable
private fun BoxLightPreview() {
    GsPreviewSurface(dark = false) {
        BoxScreen(
            state = BoxUiState(
                isLoggedIn = true,
                account = PreviewAccount,
                characters = PreviewCharacters,
            ),
            onAction = {},
            contentPadding = PaddingValues(0.dp),
        )
    }
}

@Preview(name = "Box Dark", showBackground = true)
@Composable
private fun BoxDarkPreview() {
    GsTheme(GsThemeConfig(mode = GsThemeMode.Dark)) {
        BoxScreen(
            state = BoxUiState(
                isLoggedIn = true,
                account = PreviewAccount,
                characters = PreviewCharacters,
            ),
            onAction = {},
            contentPadding = PaddingValues(0.dp),
        )
    }
}

@Preview(name = "Box Not Logged In", showBackground = true)
@Composable
private fun BoxNotLoggedInPreview() {
    GsPreviewSurface(dark = false) {
        BoxScreen(
            state = BoxUiState(),
            onAction = {},
            contentPadding = PaddingValues(0.dp),
        )
    }
}
