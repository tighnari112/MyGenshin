package com.mygenshin.feature.wiki

import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.itos.coui.backdrop.rememberCouiBackdrop
import com.itos.coui.effect.SpotlightPreset
import com.itos.coui.icon.Icon as CouiIcon
import com.itos.coui.search.SearchBar as CouiSearchBar
import com.itos.coui.search.rememberCouiSearchBarState
import com.mygenshin.core.designsystem.effect.GsBackdrop
import com.mygenshin.core.designsystem.effect.gsFrostedSurface
import com.mygenshin.core.designsystem.effect.gsSpotlight
import com.mygenshin.core.designsystem.effect.gsSpringPress
import com.mygenshin.core.designsystem.icon.GsIcons
import com.mygenshin.core.designsystem.theme.GsTheme
import com.mygenshin.core.designsystem.theme.gsClip
import com.mygenshin.core.designsystem.theme.gsBackground
import com.mygenshin.core.designsystem.theme.gsBorder
import com.mygenshin.core.ui.GsTextButton
import com.mygenshin.core.ui.GsInfiniteProgressIndicator
import com.mygenshin.core.ui.GsIconButton
import com.mygenshin.core.ui.GsBottomSheet
import com.mygenshin.core.designsystem.theme.GsThemeConfig
import com.mygenshin.core.designsystem.theme.GsThemeMode
import com.mygenshin.core.model.DayOfWeekKey
import com.mygenshin.core.model.DailyDomain
import com.mygenshin.core.model.ElementType
import com.mygenshin.core.model.GenshinTextFormatter
import com.mygenshin.core.model.Rarity
import com.mygenshin.core.model.WeaponType
import com.mygenshin.core.model.WikiArtifact
import com.mygenshin.core.model.WikiCharacter
import com.mygenshin.core.model.WikiMaterial
import com.mygenshin.core.model.WikiMechanicIndex
import com.mygenshin.core.model.WikiRepository
import com.mygenshin.core.model.WikiSyncStatus
import com.mygenshin.core.model.WikiWeapon
import com.mygenshin.core.ui.GsActionIcon
import com.mygenshin.core.ui.GsAvatar
import com.mygenshin.core.ui.GsAvatarSize
import com.mygenshin.core.ui.GsCard
import com.mygenshin.core.ui.GsElementChip
import com.mygenshin.core.ui.GsEmptyState
import com.mygenshin.core.ui.GsNetworkImage
import com.mygenshin.core.ui.GsPage
import com.mygenshin.core.ui.GsPreviewSurface
import com.mygenshin.core.ui.GsSegmentedTabs
import com.mygenshin.core.ui.GsText
import com.mygenshin.core.ui.GsTextField

@Composable
fun WikiRoute(
    wikiRepository: WikiRepository,
    contentPadding: PaddingValues,
    onOpenCharacter: (String) -> Unit,
    onOpenWeapon: (Int) -> Unit,
) {
    val viewModel: WikiViewModel = viewModel(factory = WikiViewModel.factory(wikiRepository))
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    WikiScreen(
        state = state,
        onAction = { action ->
            when (action) {
                is WikiAction.OpenCharacter -> onOpenCharacter(action.id)
                is WikiAction.OpenWeapon -> onOpenWeapon(action.id)
                else -> viewModel.onAction(action)
            }
        },
        contentPadding = contentPadding,
    )
}

@Composable
fun WikiScreen(
    state: WikiUiState,
    onAction: (WikiAction) -> Unit,
    contentPadding: PaddingValues,
) {
    val charMechanicIds = remember(state.mechanicMatches) {
        state.mechanicMatches.filter { it.entityType == "character" }.mapTo(HashSet()) { it.id }
    }
    val weaponMechanicIds = remember(state.mechanicMatches) {
        state.mechanicMatches.filter { it.entityType == "weapon" }.mapTo(HashSet()) { it.id }
    }
    val artifactMechanicIds = remember(state.mechanicMatches) {
        state.mechanicMatches.filter { it.entityType == "artifact" }.mapTo(HashSet()) { it.id }
    }

    val filteredCharacters = remember(state.selectedTab, state.characters, state.query, state.filter, charMechanicIds) {
        if (state.selectedTab == WikiTab.CHARACTER) {
            filterCharacters(state.characters, state.query, state.filter, charMechanicIds)
        } else {
            emptyList()
        }
    }
    val filteredWeapons = remember(state.selectedTab, state.weapons, state.query, state.filter, weaponMechanicIds) {
        if (state.selectedTab == WikiTab.WEAPON) {
            filterWeapons(state.weapons, state.query, state.filter, weaponMechanicIds)
        } else {
            emptyList()
        }
    }
    val filteredArtifacts = remember(state.selectedTab, state.artifacts, state.query, state.filter, artifactMechanicIds) {
        if (state.selectedTab == WikiTab.ARTIFACT) {
            filterArtifacts(state.artifacts, state.query, state.filter, artifactMechanicIds)
        } else {
            emptyList()
        }
    }
    val filteredMaterials = remember(state.selectedTab, state.materials, state.query, state.filter) {
        if (state.selectedTab == WikiTab.MATERIAL) {
            filterMaterials(state.materials, state.query, state.filter)
        } else {
            emptyList()
        }
    }
    val allRawEmpty = state.characters.isEmpty() &&
        state.weapons.isEmpty() &&
        state.artifacts.isEmpty() &&
        state.materials.isEmpty()
    val hasActiveQueryOrFilter = state.query.isNotBlank() || state.filter.activeCountFor(state.selectedTab) > 0
    val selectedCount = state.selectedCharacterIds.size + state.selectedWeaponIds.size
    var searchExpanded by rememberSaveable { mutableStateOf(false) }
    val searchBarState = rememberCouiSearchBarState(expanded = searchExpanded)

    BackHandler(enabled = searchExpanded) {
        searchExpanded = false
    }

    GsPage(
        title = "图鉴",
        actions = {
            GsActionIcon(
                symbol = GsIcons.Refresh,
                contentDescription = "同步图鉴数据",
                onClick = { onAction(WikiAction.Refresh) },
            )
            GsActionIcon(
                symbol = GsIcons.Filter,
                contentDescription = "高级筛选与排序",
                onClick = { onAction(WikiAction.OpenFilterSheet) },
            )
        },
        searchBar = { backdrop, collapseFraction ->
            WikiSearchBar(
                query = state.query,
                searchBarState = searchBarState,
                backdrop = backdrop,
                collapseFraction = collapseFraction,
                onQueryChange = { onAction(WikiAction.UpdateQuery(it)) },
                onExpandedChange = { expanded ->
                    searchExpanded = expanded
                    if (!expanded && state.query.isNotEmpty()) {
                        onAction(WikiAction.UpdateQuery(""))
                    }
                },
            )
        },
        contentPadding = contentPadding,
        floatingOverlay = { backdrop ->
            if (state.compareMode) {
                FloatingCompareBar(
                    count = selectedCount,
                    backdrop = backdrop,
                    contentPadding = contentPadding,
                    onAction = onAction,
                    modifier = Modifier.align(Alignment.BottomCenter),
                )
            }
        },
    ) {
        val trimmedQuery = state.query.trim()
        val showMechanicChips = state.selectedTab != WikiTab.MATERIAL &&
            (trimmedQuery.isEmpty() || trimmedQuery in WikiMechanicIndex.suggestedMechanicTags)
        if (showMechanicChips) {
            item(key = "mechanic_quick_chips") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 12.dp)
                        .padding(bottom = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    WikiMechanicIndex.suggestedMechanicTags.forEach { tag ->
                        val isSelected = trimmedQuery == tag
                        WikiChip(
                            label = tag,
                            selected = isSelected,
                            onClick = {
                                onAction(WikiAction.UpdateQuery(if (isSelected) "" else tag))
                            },
                        )
                    }
                }
            }
        }
        val activeTabMechanicCount = when (state.selectedTab) {
            WikiTab.CHARACTER -> charMechanicIds.size
            WikiTab.WEAPON -> weaponMechanicIds.size
            WikiTab.ARTIFACT -> artifactMechanicIds.size
            WikiTab.MATERIAL -> 0
        }
        if (trimmedQuery.isNotEmpty() && activeTabMechanicCount > 0) {
            item(key = "mechanic_match_hint") {
                GsText(
                    text = "机制检索命中 $activeTabMechanicCount 项（基于已缓存图鉴详情）",
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp)
                        .padding(bottom = 8.dp),
                    style = GsTheme.textStyles.footnote2,
                    color = GsTheme.colorScheme.primary,
                )
            }
        }
        item(key = "wiki_tabs") {
            Box(
                modifier = Modifier
                    .padding(horizontal = 12.dp)
                    .padding(bottom = GsTheme.spacing.cardGap),
            ) {
                GsSegmentedTabs(
                    tabs = WikiTab.entries.map { it.label },
                    selectedIndex = state.selectedTab.ordinal,
                    onSelect = { index ->
                        onAction(WikiAction.SelectTab(WikiTab.entries[index]))
                    },
                )
            }
        }
        item(key = "quick_filters") {
            QuickFilterRow(
                state = state,
                onAction = onAction,
            )
        }

        when {
            allRawEmpty && state.syncStatus is WikiSyncStatus.Syncing -> {
                item(key = "sync_loading") {
                    LoadingCard(
                        message = state.syncStatus.message,
                    )
                }
            }

            allRawEmpty && state.syncStatus is WikiSyncStatus.Error -> {
                val error = state.syncStatus
                item(key = "sync_error") {
                    GsCard {
                        GsEmptyState(
                            title = "图鉴同步失败",
                            description = error.message,
                            icon = GsIcons.TabWiki,
                            actionText = "重试",
                            onAction = { onAction(WikiAction.RetrySync) },
                        )
                    }
                }
            }

            allRawEmpty && state.syncStatus is WikiSyncStatus.Idle -> {
                item(key = "sync_idle") {
                    LoadingCard(message = "正在准备图鉴数据…")
                }
            }

            else -> {
                if (state.syncStatus is WikiSyncStatus.Syncing) {
                    item(key = "sync_banner") {
                        LoadingCard(
                            message = state.syncStatus.message,
                        )
                    }
                }
                when (state.selectedTab) {
                    WikiTab.CHARACTER -> {
                        if (filteredCharacters.isEmpty()) {
                            item(key = "characters_empty") {
                                TabEmptyState(
                                    tab = state.selectedTab,
                                    hasActiveQueryOrFilter = hasActiveQueryOrFilter,
                                    onAction = onAction,
                                )
                            }
                        } else {
                            characterGrid(
                                characters = filteredCharacters,
                                state = state,
                                onAction = onAction,
                            )
                        }
                    }

                    WikiTab.WEAPON -> {
                        if (filteredWeapons.isEmpty()) {
                            item(key = "weapons_empty") {
                                TabEmptyState(
                                    tab = state.selectedTab,
                                    hasActiveQueryOrFilter = hasActiveQueryOrFilter,
                                    onAction = onAction,
                                )
                            }
                        } else {
                            weaponGrid(
                                weapons = filteredWeapons,
                                state = state,
                                onAction = onAction,
                            )
                        }
                    }

                    WikiTab.ARTIFACT -> {
                        if (filteredArtifacts.isEmpty()) {
                            item(key = "artifacts_empty") {
                                TabEmptyState(
                                    tab = state.selectedTab,
                                    hasActiveQueryOrFilter = hasActiveQueryOrFilter,
                                    onAction = onAction,
                                )
                            }
                        } else {
                            artifactList(
                                artifacts = filteredArtifacts,
                                onAction = onAction,
                            )
                        }
                    }

                    WikiTab.MATERIAL -> {
                        if (filteredMaterials.isEmpty()) {
                            item(key = "materials_empty") {
                                TabEmptyState(
                                    tab = state.selectedTab,
                                    hasActiveQueryOrFilter = hasActiveQueryOrFilter,
                                    onAction = onAction,
                                )
                            }
                        } else {
                            materialList(
                                materials = filteredMaterials,
                                onAction = onAction,
                            )
                        }
                    }
                }
            }
        }
        if (state.compareMode) {
            item(key = "compare_bottom_spacer") {
                Spacer(modifier = Modifier.height(76.dp))
            }
        }
    }

    WikiFilterSheet(state = state, onAction = onAction)
    WikiCompareSheet(state = state, onAction = onAction)
    ArtifactDetailSheet(state = state, onAction = onAction)
    MaterialDetailSheet(state = state, onAction = onAction)
}

@Composable
private fun WikiSearchBar(
    query: String,
    searchBarState: com.itos.coui.search.CouiSearchBarState,
    backdrop: GsBackdrop,
    collapseFraction: Float,
    onQueryChange: (String) -> Unit,
    onExpandedChange: (Boolean) -> Unit,
) {
    val couiBackdrop = backdrop.coui
    val canUseNativeSearchBar = couiBackdrop != null || Build.VERSION.SDK_INT < 34
    if (canUseNativeSearchBar) {
        val effectiveBackdrop = couiBackdrop ?: rememberCouiBackdrop()
        CouiSearchBar(
            state = searchBarState,
            query = query,
            onQueryChange = onQueryChange,
            onExpandedChange = onExpandedChange,
            placeholder = "搜索名称、拼音、别名或机制",
            cancelText = "取消",
            clearDescription = "清空搜索",
            dark = GsTheme.isDark,
            backdrop = effectiveBackdrop,
            shadowProgress = maxOf(0.85f, collapseFraction),
        )
    } else {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = GsTheme.spacing.pageHorizontal)
                .padding(bottom = 6.dp)
                .gsSpringPress(enabled = true, inScrollable = false),
        ) {
            GsTextField(
                value = query,
                onValueChange = onQueryChange,
                modifier = Modifier.fillMaxWidth(),
                insideMargin = DpSize(14.dp, 12.dp),
                cornerRadius = 24.dp,
                label = "搜索名称、拼音、别名或机制",
                useLabelAsPlaceholder = true,
                singleLine = true,
                leadingIcon = {
                    CouiIcon(
                        modifier = Modifier
                            .padding(start = 12.dp, end = 4.dp)
                            .size(18.dp),
                        imageVector = GsIcons.Search,
                        contentDescription = "搜索",
                        tint = GsTheme.colorScheme.onSurfaceVariantSummary,
                    )
                },
                trailingIcon = if (query.isNotEmpty()) {
                    {
                        GsIconButton(onClick = { onQueryChange("") }) {
                            CouiIcon(
                                modifier = Modifier.size(16.dp),
                                imageVector = GsIcons.Close,
                                contentDescription = "清空搜索",
                            )
                        }
                    }
                } else {
                    null
                },
            )
        }
    }
}

@Composable
private fun FloatingCompareBar(
    count: Int,
    backdrop: GsBackdrop,
    contentPadding: PaddingValues,
    onAction: (WikiAction) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colorScheme = GsTheme.colorScheme
    val barCorner = 22.dp
    val barShape = RoundedCornerShape(barCorner)
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp)
            .padding(bottom = contentPadding.calculateBottomPadding() + 8.dp)
            .gsFrostedSurface(backdrop, shape = barShape, cornerRadius = barCorner, withGlassRim = true)
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Column(modifier = Modifier.weight(1f)) {
            GsText(
                text = "已选 $count / $MAX_COMPARE_SELECTION",
                style = GsTheme.emphasized(GsTheme.textStyles.main, FontWeight.SemiBold).copy(
                    fontFeatureSettings = "tnum",
                ),
                color = colorScheme.onSurface,
                maxLines = 1,
            )
            GsText(
                text = when {
                    count >= MAX_COMPARE_SELECTION -> "已达上限，请开始对比或取消已选项"
                    count < 2 -> "再选 ${2 - count} 个同类条目即可对比"
                    else -> "点击同类条目加入对比"
                },
                style = GsTheme.textStyles.footnote2,
                color = colorScheme.onSurfaceVariantSummary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        GsTextButton(
            text = "取消",
            onClick = { onAction(WikiAction.ExitCompareMode) },
            minHeight = 40.dp,
            insideMargin = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
        )
        GsTextButton(
            text = "对比",
            onClick = { onAction(WikiAction.OpenCompareSheet) },
            enabled = count >= 2,
            minHeight = 40.dp,
            insideMargin = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
            primary = true,
        )
    }
}

@Composable
private fun QuickFilterRow(
    state: WikiUiState,
    onAction: (WikiAction) -> Unit,
) {
    val filter = state.filter
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp)
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        when (state.selectedTab) {
            WikiTab.CHARACTER -> {
                ElementType.entries.forEach { element ->
                    GsElementChip(
                        element = element,
                        selected = element in filter.selectedElements,
                        onClick = { onAction(WikiAction.ToggleElementFilter(element)) },
                    )
                }
                listOf(Rarity.FIVE, Rarity.FOUR).forEach { rarity ->
                    WikiChip(
                        label = "${rarity.stars}★",
                        selected = rarity in filter.selectedRarities,
                        onClick = { onAction(WikiAction.ToggleRarityFilter(rarity)) },
                    )
                }
                WikiChip(
                    label = if (filter.activeCount > 0) "筛选 (${filter.activeCount})" else "筛选",
                    selected = filter.activeCount > 0,
                    onClick = { onAction(WikiAction.OpenFilterSheet) },
                )
            }

            WikiTab.WEAPON -> {
                WeaponType.entries.forEach { weaponType ->
                    WikiChip(
                        label = weaponType.displayName,
                        selected = weaponType in filter.selectedWeaponTypes,
                        onClick = { onAction(WikiAction.ToggleWeaponTypeFilter(weaponType)) },
                    )
                }
                listOf(Rarity.FIVE, Rarity.FOUR, Rarity.THREE).forEach { rarity ->
                    WikiChip(
                        label = "${rarity.stars}★",
                        selected = rarity in filter.selectedRarities,
                        onClick = { onAction(WikiAction.ToggleRarityFilter(rarity)) },
                    )
                }
                WikiChip(
                    label = if (filter.activeCount > 0) "筛选 (${filter.activeCount})" else "筛选",
                    selected = filter.activeCount > 0,
                    onClick = { onAction(WikiAction.OpenFilterSheet) },
                )
            }

            WikiTab.ARTIFACT -> {
                listOf(Rarity.FIVE, Rarity.FOUR).forEach { rarity ->
                    WikiChip(
                        label = "${rarity.stars}★",
                        selected = rarity in filter.selectedRarities,
                        onClick = { onAction(WikiAction.ToggleRarityFilter(rarity)) },
                    )
                }
                WikiChip(
                    label = if (filter.activeCount > 0) "筛选 (${filter.activeCount})" else "筛选",
                    selected = filter.activeCount > 0,
                    onClick = { onAction(WikiAction.OpenFilterSheet) },
                )
            }

            WikiTab.MATERIAL -> {
                WikiChip(
                    label = "全部",
                    selected = filter.selectedMaterialCategories.isEmpty(),
                    onClick = { onAction(WikiAction.ClearMaterialCategories) },
                )
                MaterialCategoryFilters.forEach { category ->
                    WikiChip(
                        label = category,
                        selected = category in filter.selectedMaterialCategories,
                        onClick = { onAction(WikiAction.ToggleMaterialCategory(category)) },
                    )
                }
                WikiChip(
                    label = if (filter.activeCount > 0) "筛选 (${filter.activeCount})" else "筛选",
                    selected = filter.activeCount > 0,
                    onClick = { onAction(WikiAction.OpenFilterSheet) },
                )
            }
        }
    }
}

private fun LazyListScope.characterGrid(
    characters: List<WikiCharacter>,
    state: WikiUiState,
    onAction: (WikiAction) -> Unit,
) {
    val rows = characters.chunked(3)
    items(
        items = rows,
        key = { row -> "character_row_${row.first().id}" },
    ) { row ->
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp)
                .padding(bottom = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            row.forEach { item ->
                CharacterGridCard(
                    item = item,
                    selected = item.id in state.selectedCharacterIds,
                    compareMode = state.compareMode,
                    modifier = Modifier.weight(1f),
                    onClick = {
                        if (state.compareMode) {
                            onAction(WikiAction.ToggleCharacterSelection(item.id))
                        } else {
                            onAction(WikiAction.OpenCharacter(item.id))
                        }
                    },
                    onLongClick = {
                        onAction(WikiAction.EnterCompareWithCharacter(item.id))
                    },
                )
            }
            repeat(3 - row.size) {
                Spacer(modifier = Modifier.weight(1f))
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun CharacterGridCard(
    item: WikiCharacter,
    selected: Boolean,
    compareMode: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
) {
    val colorScheme = GsTheme.colorScheme
    val shapes = GsTheme.shapes
    val colors = GsTheme.colors
    Column(
        modifier = modifier
            .gsSpringPress(enabled = true, inScrollable = true)
            .gsClip(shapes.card)
            .gsBackground(colorScheme.surfaceContainer, shapes.card)
            .gsBorder(
                width = if (selected) 1.5.dp else 1.dp,
                color = if (selected) colorScheme.primary else colorScheme.outline,
                cornerRadius = shapes.card,
            )
            .gsSpotlight(enabled = true, inScrollable = true, preset = SpotlightPreset.OpaqueMedium2)
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
            .padding(horizontal = 6.dp, vertical = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        GsAvatar(
            name = item.name,
            rarity = item.rarity,
            element = item.element,
            size = GsAvatarSize.Medium,
            badgeText = if (compareMode && selected) "已选" else null,
            image = {
                GsNetworkImage(
                    icon = item.icon,
                    contentDescription = item.name,
                    modifier = Modifier.matchParentSize(),
                    fallback = {
                        GsText(
                            text = item.name.take(1),
                            style = GsTheme.emphasized(GsTheme.textStyles.title3, FontWeight.SemiBold),
                            color = colors.onRarity,
                        )
                    },
                )
            },
        )
        Spacer(modifier = Modifier.height(6.dp))
        GsText(
            text = item.name,
            style = GsTheme.textStyles.footnote1,
            color = colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        GsText(
            text = "${item.rarity.stars}★ · ${item.element?.displayName ?: "无"} · ${item.weaponType.displayName}",
            style = GsTheme.textStyles.footnote2,
            color = colorScheme.onSurfaceVariantSummary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

private fun LazyListScope.weaponGrid(
    weapons: List<WikiWeapon>,
    state: WikiUiState,
    onAction: (WikiAction) -> Unit,
) {
    val rows = weapons.chunked(3)
    items(
        items = rows,
        key = { row -> "weapon_row_${row.first().id}" },
    ) { row ->
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp)
                .padding(bottom = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            row.forEach { item ->
                WeaponGridCard(
                    item = item,
                    selected = item.id in state.selectedWeaponIds,
                    compareMode = state.compareMode,
                    modifier = Modifier.weight(1f),
                    onClick = {
                        if (state.compareMode) {
                            onAction(WikiAction.ToggleWeaponSelection(item.id))
                        } else {
                            onAction(WikiAction.OpenWeapon(item.id))
                        }
                    },
                    onLongClick = {
                        onAction(WikiAction.EnterCompareWithWeapon(item.id))
                    },
                )
            }
            repeat(3 - row.size) {
                Spacer(modifier = Modifier.weight(1f))
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun WeaponGridCard(
    item: WikiWeapon,
    selected: Boolean,
    compareMode: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
) {
    val colorScheme = GsTheme.colorScheme
    val shapes = GsTheme.shapes
    val colors = GsTheme.colors
    Column(
        modifier = modifier
            .gsSpringPress(enabled = true, inScrollable = true)
            .gsClip(shapes.card)
            .gsBackground(colorScheme.surfaceContainer, shapes.card)
            .gsBorder(
                width = if (selected) 1.5.dp else 1.dp,
                color = if (selected) colorScheme.primary else colorScheme.outline,
                cornerRadius = shapes.card,
            )
            .gsSpotlight(enabled = true, inScrollable = true, preset = SpotlightPreset.OpaqueMedium2)
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
            .padding(horizontal = 6.dp, vertical = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        GsAvatar(
            name = item.name,
            rarity = item.rarity,
            size = GsAvatarSize.Medium,
            badgeText = if (compareMode && selected) "已选" else null,
            image = {
                GsNetworkImage(
                    icon = item.icon,
                    contentDescription = item.name,
                    modifier = Modifier.matchParentSize(),
                    fallback = {
                        GsText(
                            text = item.name.take(1),
                            style = GsTheme.emphasized(GsTheme.textStyles.title3, FontWeight.SemiBold),
                            color = colors.onRarity,
                        )
                    },
                )
            },
        )
        Spacer(modifier = Modifier.height(6.dp))
        GsText(
            text = item.name,
            style = GsTheme.textStyles.footnote1,
            color = colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        GsText(
            text = "${item.rarity.stars}★ · ${item.weaponType.displayName} · ${item.specialPropName}",
            style = GsTheme.textStyles.footnote2,
            color = colorScheme.onSurfaceVariantSummary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

private fun LazyListScope.artifactList(
    artifacts: List<WikiArtifact>,
    onAction: (WikiAction) -> Unit,
) {
    items(
        items = artifacts,
        key = { item -> "artifact_${item.id}" },
    ) { item ->
        GsCard(onClick = { onAction(WikiAction.OpenArtifact(item.id)) }) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                MaterialIconBox(
                    icon = item.icon,
                    contentDescription = item.name,
                    rarity = item.maxRarity,
                    size = 48.dp,
                )
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .padding(start = 12.dp),
                ) {
                    GsText(
                        text = item.name,
                        style = GsTheme.emphasized(GsTheme.textStyles.main, FontWeight.Medium),
                        color = GsTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    StarsText(rarity = item.maxRarity)
                    Spacer(modifier = Modifier.height(2.dp))
                    GsText(
                        text = GenshinTextFormatter.cleanDescription(item.twoPieceBonus)
                            .ifBlank { "暂无 2 件套效果描述" },
                        style = GsTheme.textStyles.body2,
                        color = GsTheme.colorScheme.onSurfaceVariantSummary,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

private fun LazyListScope.materialList(
    materials: List<WikiMaterial>,
    onAction: (WikiAction) -> Unit,
) {
    items(
        items = materials,
        key = { item -> "material_${item.id}" },
    ) { item ->
        GsCard(onClick = { onAction(WikiAction.OpenMaterial(item.id)) }) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                MaterialIconBox(
                    icon = item.icon,
                    contentDescription = item.name,
                    rarity = item.rarity,
                    size = 44.dp,
                )
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .padding(start = 12.dp),
                ) {
                    GsText(
                        text = item.name,
                        style = GsTheme.emphasized(GsTheme.textStyles.main, FontWeight.Medium),
                        color = GsTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    GsText(
                        text = "${item.rarity.stars}★ · ${item.typeDisplayName}",
                        style = GsTheme.textStyles.body2,
                        color = GsTheme.colorScheme.onSurfaceVariantSummary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

@Composable
private fun TabEmptyState(
    tab: WikiTab,
    hasActiveQueryOrFilter: Boolean,
    onAction: (WikiAction) -> Unit,
) {
    val title = when (tab) {
        WikiTab.CHARACTER -> if (hasActiveQueryOrFilter) "没有符合条件的角色" else "暂无角色图鉴数据"
        WikiTab.WEAPON -> if (hasActiveQueryOrFilter) "没有符合条件的武器" else "暂无武器图鉴数据"
        WikiTab.ARTIFACT -> if (hasActiveQueryOrFilter) "没有符合条件的圣遗物" else "暂无圣遗物图鉴数据"
        WikiTab.MATERIAL -> if (hasActiveQueryOrFilter) "没有符合条件的材料" else "暂无材料图鉴数据"
    }
    GsCard {
        GsEmptyState(
            title = title,
            description = if (hasActiveQueryOrFilter) {
                "试试清除搜索词或筛选条件"
            } else {
                "同步图鉴元数据后即可在此浏览"
            },
            icon = GsIcons.TabWiki,
            actionText = if (hasActiveQueryOrFilter) "清除筛选" else "立即同步",
            onAction = {
                onAction(
                    if (hasActiveQueryOrFilter) WikiAction.ClearQueryAndFilters else WikiAction.Refresh,
                )
            },
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun WikiFilterSheet(
    state: WikiUiState,
    onAction: (WikiAction) -> Unit,
) {
    GsBottomSheet(
        show = state.showFilterSheet,
        title = "高级筛选与排序",
        onDismissRequest = { onAction(WikiAction.DismissFilterSheet) },
    ) {
        val filter = state.filter
        val regions = remember(state.characters) {
            state.characters
                .map { it.regionDisplayName }
                .filter { it.isNotBlank() }
                .distinct()
        }
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 480.dp)
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding(),
        ) {
            if (state.selectedTab == WikiTab.CHARACTER) {
                CardSubtitle("元素")
                Spacer(modifier = Modifier.height(8.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    ElementType.entries.forEach { element ->
                        GsElementChip(
                            element = element,
                            selected = element in filter.selectedElements,
                            onClick = { onAction(WikiAction.ToggleElementFilter(element)) },
                        )
                    }
                }
                Spacer(modifier = Modifier.height(16.dp))
            }

            if (state.selectedTab == WikiTab.WEAPON) {
                CardSubtitle("武器类型")
                Spacer(modifier = Modifier.height(8.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    WeaponType.entries.forEach { weaponType ->
                        WikiChip(
                            label = weaponType.displayName,
                            selected = weaponType in filter.selectedWeaponTypes,
                            onClick = { onAction(WikiAction.ToggleWeaponTypeFilter(weaponType)) },
                        )
                    }
                }
                Spacer(modifier = Modifier.height(16.dp))
            }

            if (state.selectedTab != WikiTab.MATERIAL) {
                CardSubtitle("星级")
                Spacer(modifier = Modifier.height(8.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    val rarityOptions = if (state.selectedTab == WikiTab.CHARACTER) {
                        listOf(Rarity.FIVE, Rarity.FOUR)
                    } else {
                        listOf(Rarity.FIVE, Rarity.FOUR, Rarity.THREE)
                    }
                    rarityOptions.forEach { rarity ->
                        WikiChip(
                            label = "${rarity.stars}★",
                            selected = rarity in filter.selectedRarities,
                            onClick = { onAction(WikiAction.ToggleRarityFilter(rarity)) },
                        )
                    }
                }
                Spacer(modifier = Modifier.height(16.dp))
            }

            if (state.selectedTab == WikiTab.CHARACTER && regions.isNotEmpty()) {
                CardSubtitle("地区")
                Spacer(modifier = Modifier.height(8.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    regions.forEach { region ->
                        WikiChip(
                            label = region,
                            selected = region in filter.selectedRegions,
                            onClick = { onAction(WikiAction.ToggleRegionFilter(region)) },
                        )
                    }
                }
                Spacer(modifier = Modifier.height(16.dp))
            }

            if (state.selectedTab == WikiTab.MATERIAL) {
                CardSubtitle("材料分类")
                Spacer(modifier = Modifier.height(8.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    MaterialCategoryFilters.forEach { category ->
                        WikiChip(
                            label = category,
                            selected = category in filter.selectedMaterialCategories,
                            onClick = { onAction(WikiAction.ToggleMaterialCategory(category)) },
                        )
                    }
                }
                Spacer(modifier = Modifier.height(16.dp))
            }

            CardSubtitle("排序方式")
            Spacer(modifier = Modifier.height(8.dp))
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                WikiSortMode.entries.forEach { mode ->
                    WikiChip(
                        label = mode.label,
                        selected = filter.sortMode == mode,
                        onClick = { onAction(WikiAction.SetSortMode(mode)) },
                    )
                }
            }

            Spacer(modifier = Modifier.height(16.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.End),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                GsTextButton(
                    text = "重置",
                    onClick = { onAction(WikiAction.ResetFilters) },
                )
                GsTextButton(
                    text = "完成",
                    onClick = { onAction(WikiAction.DismissFilterSheet) },
                    primary = true,
                )
            }
        }
    }
}

@Composable
private fun WikiCompareSheet(
    state: WikiUiState,
    onAction: (WikiAction) -> Unit,
) {
    GsBottomSheet(
        show = state.showCompareSheet,
        title = "横向对比",
        onDismissRequest = { onAction(WikiAction.DismissCompareSheet) },
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 480.dp)
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding(),
        ) {
            val characters = state.selectedCharacterIds.mapNotNull { id ->
                state.characters.firstOrNull { it.id == id }
            }
            val weapons = state.selectedWeaponIds.mapNotNull { id ->
                state.weapons.firstOrNull { it.id == id }
            }
            val compareWeapons = weapons.isNotEmpty() && characters.isEmpty()
            if ((compareWeapons && weapons.isEmpty()) || (!compareWeapons && characters.isEmpty())) {
                GsText(
                    text = "请先选择要对比的条目",
                    style = GsTheme.textStyles.body2,
                    color = GsTheme.colorScheme.onSurfaceVariantSummary,
                )
            } else if (compareWeapons) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    weapons.forEach { item ->
                        CompareColumn(
                            name = item.name,
                            icon = item.icon,
                            rarity = item.rarity,
                            element = null,
                            rows = listOf(
                                "星级" to "★".repeat(item.rarity.stars),
                                "武器类型" to item.weaponType.displayName,
                                "副属性" to item.specialPropName.ifBlank { "—" },
                            ),
                        )
                    }
                }
            } else {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    characters.forEach { item ->
                        CompareColumn(
                            name = item.name,
                            icon = item.icon,
                            rarity = item.rarity,
                            element = item.element,
                            rows = listOf(
                                "星级" to "★".repeat(item.rarity.stars),
                                "元素" to (item.element?.displayName ?: "—"),
                                "武器类型" to item.weaponType.displayName,
                                "地区" to item.regionDisplayName.ifBlank { "—" },
                                "突破属性" to item.specialPropName.ifBlank { "—" },
                            ),
                        )
                    }
                }
            }
            Spacer(modifier = Modifier.height(12.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
            ) {
                GsTextButton(
                    text = "关闭",
                    onClick = { onAction(WikiAction.DismissCompareSheet) },
                )
            }
        }
    }
}

@Composable
private fun CompareColumn(
    name: String,
    icon: String,
    rarity: Rarity,
    element: ElementType?,
    rows: List<Pair<String, String>>,
) {
    val colorScheme = GsTheme.colorScheme
    val colors = GsTheme.colors
    Column(
        modifier = Modifier
            .width(142.dp)
            .gsBackground(colorScheme.surfaceContainerHigh, GsTheme.shapes.card)
            .padding(12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        GsAvatar(
            name = name,
            rarity = rarity,
            element = element,
            size = GsAvatarSize.Medium,
            image = {
                GsNetworkImage(
                    icon = icon,
                    contentDescription = name,
                    modifier = Modifier.matchParentSize(),
                    fallback = {
                        GsText(
                            text = name.take(1),
                            style = GsTheme.emphasized(GsTheme.textStyles.title3, FontWeight.SemiBold),
                            color = colors.onRarity,
                        )
                    },
                )
            },
        )
        Spacer(modifier = Modifier.height(8.dp))
        GsText(
            text = name,
            style = GsTheme.emphasized(GsTheme.textStyles.footnote1, FontWeight.Medium),
            color = colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
        )
        Spacer(modifier = Modifier.height(4.dp))
        rows.forEach { (label, value) ->
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 3.dp),
            ) {
                GsText(
                    text = label,
                    style = GsTheme.textStyles.footnote2,
                    color = colorScheme.onSurfaceVariantSummary,
                    maxLines = 1,
                )
                GsText(
                    text = value,
                    style = GsTheme.textStyles.footnote1,
                    color = colorScheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun ArtifactDetailSheet(
    state: WikiUiState,
    onAction: (WikiAction) -> Unit,
) {
    val artifact = state.selectedArtifact
    GsBottomSheet(
        show = artifact != null,
        title = artifact?.name ?: "圣遗物",
        onDismissRequest = { onAction(WikiAction.DismissArtifactSheet) },
    ) {
        if (artifact != null) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 480.dp)
                    .verticalScroll(rememberScrollState())
                    .navigationBarsPadding(),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    MaterialIconBox(
                        icon = artifact.icon,
                        contentDescription = artifact.name,
                        rarity = artifact.maxRarity,
                        size = 56.dp,
                    )
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .padding(start = 12.dp),
                    ) {
                        GsText(
                            text = artifact.name,
                            style = GsTheme.emphasized(GsTheme.textStyles.main, FontWeight.Medium),
                            color = GsTheme.colorScheme.onSurface,
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        StarsText(rarity = artifact.maxRarity)
                    }
                }
                Spacer(modifier = Modifier.height(12.dp))
                when {
                    state.artifactDetailLoading -> {
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            GsInfiniteProgressIndicator(Modifier.fillMaxWidth())
                            Spacer(modifier = Modifier.height(8.dp))
                            GsText(
                                text = "正在加载圣遗物详情…",
                                style = GsTheme.textStyles.body2,
                                color = GsTheme.colorScheme.onSurfaceVariantSummary,
                            )
                        }
                    }

                    state.artifactDetailError != null -> {
                        Column(modifier = Modifier.fillMaxWidth()) {
                            GsText(
                                text = "详情加载失败：${state.artifactDetailError}",
                                style = GsTheme.textStyles.body2,
                                color = GsTheme.colorScheme.error,
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.End,
                            ) {
                                GsTextButton(
                                    text = "重试",
                                    onClick = { onAction(WikiAction.RetryArtifactDetail(artifact.id)) },
                                    primary = true,
                                )
                            }
                        }
                    }

                    state.artifactDetail != null -> {
                        val detail = state.artifactDetail
                        val twoPiece = GenshinTextFormatter.cleanDescription(
                            detail.summary.twoPieceBonus.ifBlank { artifact.twoPieceBonus },
                        ).ifBlank { "暂无描述" }
                        val fourPiece = GenshinTextFormatter.cleanDescription(
                            detail.summary.fourPieceBonus.ifBlank { artifact.fourPieceBonus },
                        ).ifBlank { "暂无描述" }
                        CardSubtitle("2 件套效果")
                        Spacer(modifier = Modifier.height(4.dp))
                        GsText(
                            text = twoPiece,
                            style = GsTheme.textStyles.body2,
                            color = GsTheme.colorScheme.onSurfaceVariantSummary,
                        )
                        Spacer(modifier = Modifier.height(12.dp))
                        CardSubtitle("4 件套效果")
                        Spacer(modifier = Modifier.height(4.dp))
                        GsText(
                            text = fourPiece,
                            style = GsTheme.textStyles.body2,
                            color = GsTheme.colorScheme.onSurfaceVariantSummary,
                        )
                        Spacer(modifier = Modifier.height(12.dp))
                        CardSubtitle("部位列表")
                        Spacer(modifier = Modifier.height(8.dp))
                        if (detail.pieces.isEmpty()) {
                            GsText(
                                text = "暂无部位信息",
                                style = GsTheme.textStyles.body2,
                                color = GsTheme.colorScheme.onSurfaceVariantSummary,
                            )
                        } else {
                            detail.pieces.forEach { piece ->
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    MaterialIconBox(
                                        icon = piece.icon,
                                        contentDescription = piece.name,
                                        rarity = artifact.maxRarity,
                                        size = 40.dp,
                                    )
                                    Column(
                                        modifier = Modifier
                                            .weight(1f)
                                            .padding(start = 10.dp),
                                    ) {
                                        GsText(
                                            text = "${piece.slotName} · ${piece.name}",
                                            style = GsTheme.textStyles.body2,
                                            color = GsTheme.colorScheme.onSurface,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        GsText(
                                            text = GenshinTextFormatter.cleanDescription(piece.description),
                                            style = GsTheme.textStyles.footnote2,
                                            color = GsTheme.colorScheme.onSurfaceVariantSummary,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                }
                            }
                        }
                    }

                    else -> Unit
                }
                Spacer(modifier = Modifier.height(12.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                ) {
                    GsTextButton(
                        text = "关闭",
                        onClick = { onAction(WikiAction.DismissArtifactSheet) },
                    )
                }
            }
        }
    }
}

@Composable
private fun MaterialDetailSheet(
    state: WikiUiState,
    onAction: (WikiAction) -> Unit,
) {
    val material = state.selectedMaterial
    GsBottomSheet(
        show = material != null,
        title = material?.name ?: "材料",
        onDismissRequest = { onAction(WikiAction.DismissMaterialSheet) },
    ) {
        if (material != null) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 480.dp)
                    .verticalScroll(rememberScrollState())
                    .navigationBarsPadding(),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    MaterialIconBox(
                        icon = material.icon,
                        contentDescription = material.name,
                        rarity = material.rarity,
                        size = 56.dp,
                    )
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .padding(start = 12.dp),
                    ) {
                        GsText(
                            text = material.name,
                            style = GsTheme.emphasized(GsTheme.textStyles.main, FontWeight.Medium),
                            color = GsTheme.colorScheme.onSurface,
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        StarsText(rarity = material.rarity)
                        Spacer(modifier = Modifier.height(2.dp))
                        GsText(
                            text = material.typeDisplayName,
                            style = GsTheme.textStyles.body2,
                            color = GsTheme.colorScheme.onSurfaceVariantSummary,
                        )
                    }
                }
                Spacer(modifier = Modifier.height(12.dp))
                CardSubtitle("掉落秘境")
                Spacer(modifier = Modifier.height(6.dp))
                val matched = state.allDailyDomains.filter { material.id in it.rewardMaterialIds }
                if (matched.isEmpty()) {
                    GsText(
                        text = if (state.syncStatus is WikiSyncStatus.Syncing) {
                            "正在同步掉落秘境信息…"
                        } else {
                            "暂未查询到掉落秘境"
                        },
                        style = GsTheme.textStyles.body2,
                        color = GsTheme.colorScheme.onSurfaceVariantSummary,
                    )
                } else {
                    matched.groupBy { it.id }.values.forEach { entries ->
                        val first = entries.first()
                        val days = entries.map { it.dayOfWeek.displayName }.distinct().joinToString(" / ")
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 4.dp)
                                .gsBackground(
                                    color = GsTheme.colorScheme.surfaceContainerHigh,
                                    cornerRadius = GsTheme.shapes.cardInner,
                                )
                                .padding(10.dp),
                        ) {
                            GsText(
                                text = first.name,
                                style = GsTheme.emphasized(GsTheme.textStyles.main, FontWeight.Medium),
                                color = GsTheme.colorScheme.onSurface,
                            )
                            GsText(
                                text = "${first.cityName} · $days",
                                style = GsTheme.textStyles.body2,
                                color = GsTheme.colorScheme.onSurfaceVariantSummary,
                            )
                        }
                    }
                }
                Spacer(modifier = Modifier.height(12.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                ) {
                    GsTextButton(
                        text = "关闭",
                        onClick = { onAction(WikiAction.DismissMaterialSheet) },
                    )
                }
            }
        }
    }
}

private val PreviewCharacters = listOf(
    WikiCharacter(
        id = "10000052",
        name = "雷电将军",
        element = ElementType.ELECTRO,
        weaponType = WeaponType.POLEARM,
        rarity = Rarity.FIVE,
        region = "INAZUMA",
        regionDisplayName = "稻妻",
        specialProp = "FIGHT_PROP_CHARGE_EFFICIENCY",
        specialPropName = "元素充能效率",
        icon = "UI_AvatarIcon_Shougun",
        route = "Raiden Shogun",
        releaseTimestamp = 1_632_374_400_000L,
    ),
    WikiCharacter(
        id = "10000025",
        name = "行秋",
        element = ElementType.HYDRO,
        weaponType = WeaponType.SWORD,
        rarity = Rarity.FOUR,
        region = "LIYUE",
        regionDisplayName = "璃月",
        specialProp = "FIGHT_PROP_ATTACK_PERCENT",
        specialPropName = "攻击力%",
        icon = "UI_AvatarIcon_Xingqiu",
        route = "Xingqiu",
        releaseTimestamp = 1_600_000_000_000L,
    ),
    WikiCharacter(
        id = "10000073",
        name = "纳西妲",
        element = ElementType.DENDRO,
        weaponType = WeaponType.CATALYST,
        rarity = Rarity.FIVE,
        region = "SUMERU",
        regionDisplayName = "须弥",
        specialProp = "FIGHT_PROP_ELEMENT_MASTERY",
        specialPropName = "元素精通",
        icon = "UI_AvatarIcon_Nahida",
        route = "Nahida",
        releaseTimestamp = 1_666_000_000_000L,
    ),
)

private val PreviewWeapons = listOf(
    WikiWeapon(
        id = 13401,
        name = "薙草之稻光",
        weaponType = WeaponType.POLEARM,
        rarity = Rarity.FIVE,
        specialProp = "FIGHT_PROP_CHARGE_EFFICIENCY",
        specialPropName = "元素充能效率",
        icon = "UI_EquipIcon_Pole_Narukami",
        route = "Engulfing Lightning",
    ),
    WikiWeapon(
        id = 11302,
        name = "天空之刃",
        weaponType = WeaponType.SWORD,
        rarity = Rarity.FIVE,
        specialProp = "FIGHT_PROP_CHARGE_EFFICIENCY",
        specialPropName = "元素充能效率",
        icon = "UI_EquipIcon_Sword_Dvalin",
        route = "Skyward Blade",
    ),
)

private val PreviewArtifacts = listOf(
    WikiArtifact(
        id = 15001,
        name = "绝缘之旗印",
        maxRarity = Rarity.FIVE,
        twoPieceBonus = "元素充能效率提高 20%。",
        fourPieceBonus = "基于元素充能效率的 25%，提高元素爆发造成的伤害。至多通过这种方式获得 75% 提升。",
        icon = "UI_RelicIcon_15005_4",
        route = "Emblem of Severed Fate",
        sortOrder = 10,
    ),
)

private val PreviewMaterials = listOf(
    WikiMaterial(
        id = 104326,
        name = "天光教导",
        type = "characterTalentMaterial",
        typeDisplayName = "天赋培养素材",
        rarity = Rarity.TWO,
        icon = "UI_ItemIcon_104326",
        route = "Teachings of Light",
    ),
    WikiMaterial(
        id = 104141,
        name = "混沌机关",
        type = "weaponAscensionMaterial",
        typeDisplayName = "武器突破素材",
        rarity = Rarity.TWO,
        icon = "UI_ItemIcon_104141",
        route = "Chaos Device",
    ),
)

private val PreviewState = WikiUiState(
    selectedTab = WikiTab.CHARACTER,
    characters = PreviewCharacters,
    weapons = PreviewWeapons,
    artifacts = PreviewArtifacts,
    materials = PreviewMaterials,
    allDailyDomains = listOf(
        DailyDomain(
            id = 1,
            dayOfWeek = DayOfWeekKey.MONDAY,
            name = "昏识塔",
            cityId = 3,
            cityName = "稻妻",
            rewardMaterialIds = listOf(104326),
        ),
    ),
    syncStatus = WikiSyncStatus.Success(1_700_000_000_000L),
)

@Preview(name = "Wiki Light", showBackground = true)
@Composable
private fun WikiLightPreview() {
    GsPreviewSurface(dark = false) {
        WikiScreen(
            state = PreviewState,
            onAction = {},
            contentPadding = PaddingValues(0.dp),
        )
    }
}

@Preview(name = "Wiki Dark", showBackground = true)
@Composable
private fun WikiDarkPreview() {
    GsTheme(GsThemeConfig(mode = GsThemeMode.Dark)) {
        WikiScreen(
            state = PreviewState,
            onAction = {},
            contentPadding = PaddingValues(0.dp),
        )
    }
}
