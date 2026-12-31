package com.mygenshin.feature.wiki

import android.content.Intent
import android.graphics.Bitmap
import androidx.compose.foundation.Image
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withLink
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.itos.coui.layout.Scaffold
import com.itos.coui.scroll.couiVerticalScroll
import com.mygenshin.core.designsystem.icon.GsIcons
import com.mygenshin.core.designsystem.theme.GsTheme
import com.mygenshin.core.designsystem.theme.GsThemeConfig
import com.mygenshin.core.designsystem.theme.GsThemeMode
import com.mygenshin.core.designsystem.theme.gsBackground
import com.mygenshin.core.designsystem.theme.gsClip
import com.mygenshin.core.model.AccountRepository
import com.mygenshin.core.model.ArtifactBuildEvaluator
import com.mygenshin.core.model.ArtifactPieceEvalInput
import com.mygenshin.core.model.ArtifactSubstatEvalInput
import com.mygenshin.core.model.BuildPlanCalculator
import com.mygenshin.core.model.BuildPlanRepository
import com.mygenshin.core.model.CharacterConstellation
import com.mygenshin.core.model.CharacterShareCardData
import com.mygenshin.core.model.CharacterTalent
import com.mygenshin.core.model.ElementType
import com.mygenshin.core.model.GenshinStatCalculator
import com.mygenshin.core.model.GenshinTextFormatter
import com.mygenshin.core.model.LinkedTextSegment
import com.mygenshin.core.model.OwnedArtifact
import com.mygenshin.core.model.OwnedCharacter
import com.mygenshin.core.model.OwnedWeapon
import com.mygenshin.core.model.PlayerDataRepository
import com.mygenshin.core.model.PromoteTier
import com.mygenshin.core.model.Rarity
import com.mygenshin.core.model.ShareCardArtifactItem
import com.mygenshin.core.model.ShareCardSubstatItem
import com.mygenshin.core.model.ShareCardTemplate
import com.mygenshin.core.model.StatCurveTable
import com.mygenshin.core.model.SubstatKind
import com.mygenshin.core.model.TalentLevelData
import com.mygenshin.core.model.UpgradeProp
import com.mygenshin.core.model.WeaponType
import com.mygenshin.core.model.WikiCharacter
import com.mygenshin.core.model.WikiCharacterDetail
import com.mygenshin.core.model.WikiLinkDefinition
import com.mygenshin.core.model.WikiMaterial
import com.mygenshin.core.model.WikiRepository
import com.mygenshin.core.ui.CharacterCardExporter
import com.mygenshin.core.ui.GsActionIcon
import com.mygenshin.core.ui.GsAvatar
import com.mygenshin.core.ui.GsAvatarSize
import com.mygenshin.core.ui.GsBottomSheet
import com.mygenshin.core.ui.GsCard
import com.mygenshin.core.ui.GsChipTabs
import com.mygenshin.core.ui.GsElementChip
import com.mygenshin.core.ui.GsEmptyState
import com.mygenshin.core.ui.GsInfiniteProgressIndicator
import com.mygenshin.core.ui.GsNetworkImage
import com.mygenshin.core.ui.GsPage
import com.mygenshin.core.ui.GsSegmentedTabs
import com.mygenshin.core.ui.GsSwitch
import com.mygenshin.core.ui.GsSwitchPreference
import com.mygenshin.core.ui.GsText
import com.mygenshin.core.ui.GsTextButton
import kotlinx.coroutines.launch

private val CharacterDetailTabs = listOf("概览", "天赋", "命座", "材料")
private const val OwnedCharacterDetailTabLabel = "我的练度"

@Composable
fun CharacterDetailRoute(
    characterId: String,
    wikiRepository: WikiRepository,
    buildPlanRepository: BuildPlanRepository,
    themeConfig: GsThemeConfig,
    onBack: () -> Unit,
    initialTab: Int = 0,
    accountRepository: AccountRepository? = null,
    playerDataRepository: PlayerDataRepository? = null,
    onAskAssistant: ((characterId: String, characterName: String) -> Unit)? = null,
) {
    val viewModel: CharacterDetailViewModel = viewModel(
        key = "character-detail-$characterId-$initialTab",
        factory = CharacterDetailViewModel.factory(
            characterId = characterId,
            wikiRepository = wikiRepository,
            buildPlanRepository = buildPlanRepository,
            initialTab = initialTab,
            accountRepository = accountRepository,
            playerDataRepository = playerDataRepository,
        ),
    )
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val accentElement = state.detail?.summary?.element
        ?: state.ownedCharacter?.element
        ?: themeConfig.accentElement
    GsTheme(config = themeConfig.copy(accentElement = accentElement)) {
        CharacterDetailScreen(
            state = state,
            onAction = { action ->
                if (action is CharacterDetailAction.Back) {
                    onBack()
                } else {
                    viewModel.onAction(action)
                }
            },
            onAskAssistant = onAskAssistant,
        )
    }
}

@Composable
fun CharacterDetailScreen(
    state: CharacterDetailUiState,
    onAction: (CharacterDetailAction) -> Unit,
    onAskAssistant: ((characterId: String, characterName: String) -> Unit)? = null,
) {
    val detail = state.detail
    val displayName = detail?.summary?.name?.ifBlank { null }
        ?: state.ownedCharacter?.name?.ifBlank { null }
        ?: "角色详情"
    val displayElement = detail?.summary?.element ?: state.ownedCharacter?.element
    val tabs = if (state.ownedCharacter != null) {
        CharacterDetailTabs + OwnedCharacterDetailTabLabel
    } else {
        CharacterDetailTabs
    }
    val selectedTab = state.selectedTab.coerceIn(0, tabs.lastIndex)
    var showShareSheet by remember { mutableStateOf(false) }
    var activeLinkDefinition by remember { mutableStateOf<WikiLinkDefinition?>(null) }
    Scaffold(containerColor = GsTheme.colorScheme.surface) { innerPadding ->
        GsPage(
            title = displayName,
            actions = {
                if (onAskAssistant != null && detail != null) {
                    GsActionIcon(
                        symbol = GsIcons.TabAssistant,
                        contentDescription = "问问助手",
                        onClick = { onAskAssistant(detail.summary.id, detail.summary.name) },
                    )
                }
                GsActionIcon(
                    symbol = GsIcons.Add,
                    contentDescription = "加入养成计划",
                    onClick = { onAction(CharacterDetailAction.OpenPlanSheet) },
                )
                GsActionIcon(
                    symbol = GsIcons.Refresh,
                    contentDescription = "刷新",
                    onClick = { onAction(CharacterDetailAction.Refresh) },
                )
            },
            contentPadding = innerPadding,
        ) {
            when {
                detail == null && state.isLoading -> {
                    item(key = "character_detail_loading") {
                        LoadingCard(message = "正在加载角色详情…")
                    }
                }

                detail == null && state.error != null -> {
                    item(key = "character_detail_error") {
                        GsCard {
                            GsEmptyState(
                                title = "角色详情加载失败",
                                description = state.error,
                                icon = GsIcons.TabWiki,
                                actionText = "重试",
                                onAction = { onAction(CharacterDetailAction.Retry) },
                            )
                        }
                    }
                }

                detail != null -> {
                    item(key = "character_header") {
                        CharacterHeaderCard(detail = detail)
                    }
                    item(key = "character_tabs") {
                        CharacterDetailTabBar(
                            tabs = tabs,
                            selectedIndex = selectedTab,
                            onSelect = { index ->
                                onAction(CharacterDetailAction.SelectTab(index))
                            },
                        )
                    }
                    when (selectedTab) {
                        0 -> characterOverviewItems(detail, state, onAction)
                        1 -> characterTalentItems(
                            detail = detail,
                            element = displayElement,
                            state = state,
                            onAction = onAction,
                            onOpenLink = { activeLinkDefinition = it },
                        )
                        2 -> characterConstellationItems(
                            detail = detail,
                            element = displayElement,
                            onOpenLink = { activeLinkDefinition = it },
                        )
                        3 -> characterMaterialItems(detail, state, onAction)
                        else -> characterOwnedProgressionItems(
                            state = state,
                            onAction = onAction,
                            onOpenShareSheet = { showShareSheet = true },
                        )
                    }
                }

                else -> {
                    item(key = "character_detail_empty") {
                        GsCard {
                            GsEmptyState(
                                title = "暂无角色详情",
                                icon = GsIcons.TabWiki,
                                actionText = "重试",
                                onAction = { onAction(CharacterDetailAction.Retry) },
                            )
                        }
                    }
                }
            }
        }
        CharacterPlanSheet(state = state, onAction = onAction)
        val ownedCharacter = state.ownedCharacter
        CharacterShareSheet(
            show = showShareSheet && detail != null && ownedCharacter != null,
            owned = ownedCharacter,
            detail = detail,
            curveTable = state.curveTable,
            onDismiss = { showShareSheet = false },
        )
        GsBottomSheet(
            scrollableContent = false,
            show = activeLinkDefinition != null,
            title = activeLinkDefinition?.name ?: "术语说明",
            onDismissRequest = { activeLinkDefinition = null },
        ) {
            val def = activeLinkDefinition
            if (def != null) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 420.dp)
                        .couiVerticalScroll(rememberScrollState())
                        .padding(bottom = 16.dp),
                ) {
                    GsText(
                        text = def.description.ifBlank { "暂无该词条的详细说明" },
                        style = GsTheme.textStyles.body1,
                        color = GsTheme.colorScheme.onSurface,
                    )
                }
            }
        }
    }
}

@Composable
private fun CharacterDetailTabBar(
    tabs: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
) {
    GsChipTabs(tabs, selectedIndex, onSelect, Modifier.padding(bottom = GsTheme.spacing.cardGap))
}

@Composable
private fun CharacterHeaderCard(detail: WikiCharacterDetail) {
    val summary = detail.summary
    val colorScheme = GsTheme.colorScheme
    val colors = GsTheme.colors
    GsCard {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            GsAvatar(
                name = summary.name,
                rarity = summary.rarity,
                element = summary.element,
                size = GsAvatarSize.Large,
                image = {
                    GsNetworkImage(
                        icon = summary.icon,
                        contentDescription = summary.name,
                        modifier = Modifier.matchParentSize(),
                        fallback = {
                            GsText(
                                text = summary.name.take(1),
                                style = GsTheme.emphasized(GsTheme.textStyles.title3, FontWeight.SemiBold),
                                color = colors.onRarity,
                            )
                        },
                    )
                },
            )
            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(start = 12.dp),
            ) {
                GsText(
                    text = summary.name,
                    style = GsTheme.textStyles.title3,
                    color = colorScheme.onSurface,
                )
                if (detail.title.isNotBlank()) {
                    GsText(
                        text = detail.title,
                        style = GsTheme.textStyles.body2,
                        color = colorScheme.onSurfaceVariantSummary,
                    )
                }
                Spacer(modifier = Modifier.height(4.dp))
                StarsText(rarity = summary.rarity)
                Spacer(modifier = Modifier.height(6.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    val element = summary.element
                    if (element != null) {
                        GsElementChip(element = element)
                    }
                    WikiTag(text = summary.weaponType.displayName)
                    if (summary.regionDisplayName.isNotBlank()) {
                        WikiTag(text = summary.regionDisplayName)
                    }
                }
            }
        }
        val infoLines = buildList {
            if (detail.constellationName.isNotBlank()) add("命之座：${detail.constellationName}")
            if (detail.affiliation.isNotBlank()) add("所属：${detail.affiliation}")
            if (detail.birthdayMonth > 0 && detail.birthdayDay > 0) {
                add("生日：${detail.birthdayMonth}月${detail.birthdayDay}日")
            }
            val cvParts = buildList {
                if (detail.cvChinese.isNotBlank()) add("中 ${detail.cvChinese}")
                if (detail.cvJapanese.isNotBlank()) add("日 ${detail.cvJapanese}")
            }
            if (cvParts.isNotEmpty()) add("CV：${cvParts.joinToString(" / ")}")
        }
        val cleanedBio = remember(detail.detail) { GenshinTextFormatter.cleanDescription(detail.detail) }
        if (cleanedBio.isNotBlank() || infoLines.isNotEmpty()) {
            var bioExpanded by remember(summary.id) { mutableStateOf(false) }
            Spacer(modifier = Modifier.height(10.dp))
            if (cleanedBio.isNotBlank()) {
                GsText(
                    text = cleanedBio,
                    style = GsTheme.textStyles.body2,
                    color = colorScheme.onSurfaceVariantSummary,
                    maxLines = if (bioExpanded) Int.MAX_VALUE else 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (bioExpanded && infoLines.isNotEmpty()) {
                Spacer(modifier = Modifier.height(8.dp))
                infoLines.forEach { line ->
                    GsText(
                        text = line,
                        style = GsTheme.textStyles.footnote1,
                        color = colorScheme.onSurfaceVariantSummary,
                        modifier = Modifier.padding(vertical = 1.dp),
                    )
                }
            }
            if (infoLines.isNotEmpty() || cleanedBio.length > 48) {
                Spacer(modifier = Modifier.height(6.dp))
                GsTextButton(
                    text = if (bioExpanded) "收起资料" else "展开档案与配音",
                    onClick = { bioExpanded = !bioExpanded },
                    transparent = true,
                )
            }
        }
    }
}

private fun LazyListScope.characterOverviewItems(
    detail: WikiCharacterDetail,
    state: CharacterDetailUiState,
    onAction: (CharacterDetailAction) -> Unit,
) {
    item(key = "character_level") {
        GsCard {
            CardSubtitle("等级与突破")
            Spacer(modifier = Modifier.height(8.dp))
            LevelNodeRow(
                levels = CharacterLevelNodes,
                selectedLevel = state.selectedLevel,
                onSelectLevel = { onAction(CharacterDetailAction.SelectLevel(it)) },
            )
            if (state.selectedLevel in CharacterAscensionBoundaryLevels) {
                Spacer(modifier = Modifier.height(12.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        GsText(
                            text = "突破后",
                            style = GsTheme.emphasized(GsTheme.textStyles.main, FontWeight.Medium),
                            color = GsTheme.colorScheme.onSurface,
                        )
                        GsText(
                            text = "Lv.${state.selectedLevel} 突破后的面板数值",
                            style = GsTheme.textStyles.footnote2,
                            color = GsTheme.colorScheme.onSurfaceVariantSummary,
                        )
                    }
                    GsSwitch(
                        state.ascended,
                        { onAction(CharacterDetailAction.SetAscended(it)) },
                    )
                }
            }
        }
    }
    item(key = "character_stats") {
        val stats = GenshinStatCalculator.calculateCharacterStats(
            detail = detail,
            level = state.selectedLevel,
            ascended = state.ascended,
            curveTable = state.curveTable,
        )
        GsCard {
            CardSubtitle("实时属性")
            Spacer(modifier = Modifier.height(4.dp))
            GsText(
                text = "Lv.${stats.level}${if (stats.ascended) " · 突破后" else ""}",
                style = GsTheme.textStyles.footnote2,
                color = GsTheme.colorScheme.onSurfaceVariantSummary,
            )
            Spacer(modifier = Modifier.height(10.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                StatTile(
                    label = "生命值",
                    value = GenshinStatCalculator.formatPropValue("FIGHT_PROP_BASE_HP", stats.maxHp),
                    modifier = Modifier.weight(1f),
                )
                StatTile(
                    label = "攻击力",
                    value = GenshinStatCalculator.formatPropValue("FIGHT_PROP_BASE_ATTACK", stats.atk),
                    modifier = Modifier.weight(1f),
                )
            }
            Spacer(modifier = Modifier.height(10.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                StatTile(
                    label = "防御力",
                    value = GenshinStatCalculator.formatPropValue("FIGHT_PROP_BASE_DEFENSE", stats.def),
                    modifier = Modifier.weight(1f),
                )
                StatTile(
                    label = stats.specialPropName.ifBlank { "突破属性" },
                    value = GenshinStatCalculator.formatPropValue(stats.specialPropType, stats.specialPropValue),
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

private fun LazyListScope.characterTalentItems(
    detail: WikiCharacterDetail,
    element: ElementType?,
    state: CharacterDetailUiState,
    onAction: (CharacterDetailAction) -> Unit,
    onOpenLink: (WikiLinkDefinition) -> Unit,
) {
    if (detail.talents.isEmpty()) {
        item(key = "character_talents_empty") {
            GsCard {
                GsEmptyState(title = "暂无天赋数据", icon = GsIcons.TabWiki)
            }
        }
    } else {
        items(
            items = detail.talents,
            key = { talent -> "talent_${talent.key}" },
        ) { talent ->
            CharacterTalentCard(
                talent = talent,
                element = element,
                linkDefinitions = detail.linkDefinitions,
                state = state,
                onAction = onAction,
                onOpenLink = onOpenLink,
            )
        }
    }
}

@Composable
private fun LinkedDescriptionText(
    rawText: String,
    linkDefinitions: Map<String, WikiLinkDefinition>,
    onOpenLink: (WikiLinkDefinition) -> Unit,
) {
    val colorScheme = GsTheme.colorScheme
    val segments = remember(rawText) { GenshinTextFormatter.parseLinkedText(rawText) }
    val hasAnyLink = remember(segments) { segments.any { it is LinkedTextSegment.Link } }
    if (!hasAnyLink) {
        GsText(
            text = GenshinTextFormatter.cleanDescription(rawText),
            style = GsTheme.textStyles.body2,
            color = colorScheme.onSurfaceVariantSummary,
        )
        return
    }
    val linkStyle = TextLinkStyles(
        style = SpanStyle(
            color = colorScheme.primary,
            fontWeight = FontWeight.Medium,
            textDecoration = TextDecoration.Underline,
        ),
    )
    val annotated = remember(segments, linkDefinitions, colorScheme.primary) {
        buildAnnotatedString {
            segments.forEach { segment ->
                when (segment) {
                    is LinkedTextSegment.Plain -> append(segment.text)
                    is LinkedTextSegment.Link -> {
                        val def = linkDefinitions[segment.key] ?: WikiLinkDefinition(
                            key = segment.key,
                            name = segment.label,
                            description = "该机制词条暂无额外展开释义。",
                        )
                        withLink(
                            LinkAnnotation.Clickable(
                                tag = segment.key,
                                styles = linkStyle,
                                linkInteractionListener = { onOpenLink(def) },
                            ),
                        ) {
                            append(segment.label)
                        }
                    }
                }
            }
        }
    }
    GsText(
        text = annotated,
        style = GsTheme.textStyles.body2,
        color = colorScheme.onSurfaceVariantSummary,
    )
}

@Composable
private fun CharacterTalentCard(
    talent: CharacterTalent,
    element: ElementType?,
    linkDefinitions: Map<String, WikiLinkDefinition>,
    state: CharacterDetailUiState,
    onAction: (CharacterDetailAction) -> Unit,
    onOpenLink: (WikiLinkDefinition) -> Unit,
) {
    val colorScheme = GsTheme.colorScheme
    val combat = talent.type != 2 && talent.levels.size >= 2
    val expanded = talent.key in state.expandedTalentKeys
    val previewLevel = state.talentLevels[talent.key] ?: 1
    GsCard {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            FlatIconBox(
                icon = talent.icon,
                contentDescription = talent.name,
                size = 44.dp,
                element = element,
            )
            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(start = 12.dp),
            ) {
                GsText(
                    text = talent.name,
                    style = GsTheme.emphasized(GsTheme.textStyles.main, FontWeight.Medium),
                    color = colorScheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                GsText(
                    text = if (combat) "战斗天赋" else "固有天赋",
                    style = GsTheme.textStyles.footnote2,
                    color = colorScheme.onSurfaceVariantSummary,
                )
            }
            if (combat) {
                Spacer(modifier = Modifier.width(10.dp))
                GsTextButton(
                    text = if (expanded) "收起倍率" else "展开倍率",
                    onClick = { onAction(CharacterDetailAction.ToggleTalentExpanded(talent.key)) },
                    minHeight = 36.dp,
                    insideMargin = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                )
            }
        }
        if (talent.description.isNotBlank()) {
            Spacer(modifier = Modifier.height(10.dp))
            LinkedDescriptionText(
                rawText = talent.description,
                linkDefinitions = linkDefinitions,
                onOpenLink = onOpenLink,
            )
        }
        if (combat && expanded) {
            Spacer(modifier = Modifier.height(10.dp))
            GsText(
                text = "倍率详情 · Lv.$previewLevel",
                style = GsTheme.textStyles.footnote1,
                color = colorScheme.onSurface,
            )
            Spacer(modifier = Modifier.height(6.dp))
            LevelNodeRow(
                levels = listOf(1, 6, 8, 9, 10),
                selectedLevel = previewLevel,
                onSelectLevel = { onAction(CharacterDetailAction.SetTalentLevel(talent.key, it)) },
                label = { "Lv.$it" },
            )
            Spacer(modifier = Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                StepButton(
                    label = "−",
                    onClick = { onAction(CharacterDetailAction.AdjustTalentLevel(talent.key, -1)) },
                )
                GsText(
                    text = "Lv.$previewLevel",
                    style = GsTheme.typography.numberTitle,
                    color = colorScheme.onSurface,
                )
                StepButton(
                    label = "+",
                    onClick = { onAction(CharacterDetailAction.AdjustTalentLevel(talent.key, 1)) },
                )
            }
            val levelData = talent.levels.firstOrNull { it.level == previewLevel }
                ?: talent.levels.lastOrNull { it.level <= previewLevel }
                ?: talent.levels.firstOrNull()
            if (levelData != null) {
                val rows = levelData.descriptions.mapNotNull { template ->
                    GenshinTextFormatter.formatTalentRow(template, levelData.params)
                }
                Spacer(modifier = Modifier.height(10.dp))
                if (rows.isEmpty()) {
                    val fallback = levelData.descriptions
                        .map { GenshinTextFormatter.cleanDescription(it) }
                        .filter { it.isNotBlank() }
                        .joinToString("\n")
                    if (fallback.isNotBlank()) {
                        GsText(
                            text = fallback,
                            style = GsTheme.textStyles.body2,
                            color = colorScheme.onSurfaceVariantSummary,
                        )
                    }
                } else {
                    rows.forEach { (label, value) ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 3.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            GsText(
                                text = label,
                                modifier = Modifier.weight(1f),
                                style = GsTheme.textStyles.body2,
                                color = colorScheme.onSurfaceVariantSummary,
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            GsText(
                                text = value,
                                style = GsTheme.typography.numberBody,
                                color = colorScheme.onSurface,
                                maxLines = 1,
                            )
                        }
                    }
                }
            }
        }
    }
}

private fun LazyListScope.characterConstellationItems(
    detail: WikiCharacterDetail,
    element: ElementType?,
    onOpenLink: (WikiLinkDefinition) -> Unit,
) {
    if (detail.constellations.isEmpty()) {
        item(key = "character_constellations_empty") {
            GsCard {
                GsEmptyState(title = "暂无命之座数据", icon = GsIcons.TabWiki)
            }
        }
    } else {
        items(
            items = detail.constellations.sortedBy { it.index },
            key = { constellation -> "constellation_${constellation.index}" },
        ) { constellation ->
            GsCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.Top,
                ) {
                    if (constellation.icon.isNotBlank()) {
                        FlatIconBox(
                            icon = constellation.icon,
                            contentDescription = constellation.name,
                            size = 42.dp,
                            element = element,
                        )
                    } else {
                        Box(
                            modifier = Modifier
                                .gsBackground(
                                    color = GsTheme.colorScheme.primaryContainer,
                                    cornerRadius = GsTheme.shapes.chip,
                                )
                                .padding(horizontal = 10.dp, vertical = 4.dp),
                        ) {
                            GsText(
                                text = "C${constellation.index}",
                                style = GsTheme.typography.badge,
                                color = GsTheme.colorScheme.onPrimaryContainer,
                                maxLines = 1,
                            )
                        }
                    }
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .padding(start = 12.dp),
                    ) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Box(
                                modifier = Modifier
                                    .gsBackground(
                                        color = GsTheme.colorScheme.primaryContainer,
                                        cornerRadius = GsTheme.shapes.tag,
                                    )
                                    .padding(horizontal = 7.dp, vertical = 2.dp),
                            ) {
                                GsText(
                                    text = "C${constellation.index}",
                                    style = GsTheme.typography.badge,
                                    color = GsTheme.colorScheme.onPrimaryContainer,
                                    maxLines = 1,
                                )
                            }
                            GsText(
                                text = constellation.name,
                                modifier = Modifier.weight(1f),
                                style = GsTheme.emphasized(GsTheme.textStyles.main, FontWeight.Medium),
                                color = GsTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        Spacer(modifier = Modifier.height(6.dp))
                        LinkedDescriptionText(
                            rawText = constellation.description,
                            linkDefinitions = detail.linkDefinitions,
                            onOpenLink = onOpenLink,
                        )
                    }
                }
            }
        }
    }
}

private fun LazyListScope.characterMaterialItems(
    detail: WikiCharacterDetail,
    state: CharacterDetailUiState,
    onAction: (CharacterDetailAction) -> Unit,
) {
    item(key = "character_ascension_materials") {
        val materials = detail.ascensionMaterialIds
            .distinct()
            .mapNotNull { id -> state.materials[id] }
        GsCard {
            CardSubtitle("突破材料")
            Spacer(modifier = Modifier.height(8.dp))
            if (materials.isEmpty()) {
                GsText(
                    text = "暂无突破材料信息",
                    style = GsTheme.textStyles.body2,
                    color = GsTheme.colorScheme.onSurfaceVariantSummary,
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
                                GsText(
                                    text = material.name,
                                    style = GsTheme.emphasized(GsTheme.textStyles.main, FontWeight.Medium),
                                    color = GsTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                GsText(
                                    text = "${material.rarity.stars}★ · ${material.typeDisplayName}",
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
        }
    }
    item(key = "character_plan_action") {
        GsCard {
            if (state.saveFeedback != null) {
                GsText(
                    text = state.saveFeedback,
                    style = GsTheme.textStyles.body2,
                    color = GsTheme.colorScheme.primary,
                )
                Spacer(modifier = Modifier.height(8.dp))
            }
            Box(
                modifier = Modifier.fillMaxWidth(),
                contentAlignment = Alignment.Center,
            ) {
                GsTextButton(
                    text = "加入养成计划",
                    onClick = { onAction(CharacterDetailAction.OpenPlanSheet) },
                    primary = true,
                )
            }
            Spacer(modifier = Modifier.height(10.dp))
            GsText(
                text = "自定义当前与目标等级，自动统计所需材料",
                modifier = Modifier.fillMaxWidth(),
                style = GsTheme.textStyles.footnote2,
                color = GsTheme.colorScheme.onSurfaceVariantSummary,
                textAlign = TextAlign.Center,
            )
        }
    }
}

private fun LazyListScope.characterOwnedProgressionItems(
    state: CharacterDetailUiState,
    onAction: (CharacterDetailAction) -> Unit,
    onOpenShareSheet: () -> Unit,
) {
    val owned = state.ownedCharacter ?: return
    item(key = "owned_overview") {
        OwnedOverviewCard(owned = owned, state = state, onAction = onAction)
    }
    item(key = "owned_weapon") {
        OwnedWeaponCard(weapon = owned.weapon, owned = owned, state = state)
    }
    if (owned.artifacts.isEmpty()) {
        item(key = "owned_artifacts_empty") {
            GsCard {
                CardSubtitle("圣遗物")
                Spacer(modifier = Modifier.height(8.dp))
                if (state.ownedDetailLoading) {
                    GsInfiniteProgressIndicator(Modifier.fillMaxWidth())
                    Spacer(modifier = Modifier.height(8.dp))
                    GsText(
                        text = "正在同步圣遗物数据…",
                        style = GsTheme.textStyles.body2,
                        color = GsTheme.colorScheme.onSurfaceVariantSummary,
                    )
                } else {
                    GsText(
                        text = if (owned.hasFullDetail) {
                            "未检测到已装备的圣遗物"
                        } else {
                            "尚未同步圣遗物，点击「刷新练度」获取完整 5 部位数据"
                        },
                        style = GsTheme.textStyles.body2,
                        color = GsTheme.colorScheme.onSurfaceVariantSummary,
                    )
                }
            }
        }
    } else {
        items(
            items = owned.artifacts.sortedBy { it.pos },
            key = { artifact -> "owned_artifact_${artifact.pos}_${artifact.id}" },
        ) { artifact ->
            OwnedArtifactCard(artifact = artifact)
        }
    }
    item(key = "owned_plan_action") {
        GsCard {
            if (state.saveFeedback != null) {
                GsText(
                    text = state.saveFeedback,
                    style = GsTheme.textStyles.body2,
                    color = GsTheme.colorScheme.primary,
                )
                Spacer(modifier = Modifier.height(8.dp))
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                GsTextButton(
                    text = "导出练度卡",
                    onClick = onOpenShareSheet,
                    modifier = Modifier.weight(1f),
                    insideMargin = PaddingValues(horizontal = 12.dp, vertical = 12.dp),
                )
                GsTextButton(
                    text = "加入养成计划",
                    onClick = { onAction(CharacterDetailAction.OpenPlanSheetFromOwned) },
                    modifier = Modifier.weight(1f),
                    insideMargin = PaddingValues(horizontal = 12.dp, vertical = 12.dp),
                    primary = true,
                )
            }
            Spacer(modifier = Modifier.height(10.dp))
            GsText(
                text = "将按当前 Lv.${owned.level} 与已同步天赋预填计划",
                modifier = Modifier.fillMaxWidth(),
                style = GsTheme.textStyles.footnote2,
                color = GsTheme.colorScheme.onSurfaceVariantSummary,
                textAlign = TextAlign.Center,
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun OwnedOverviewCard(
    owned: OwnedCharacter,
    state: CharacterDetailUiState,
    onAction: (CharacterDetailAction) -> Unit,
) {
    val colorScheme = GsTheme.colorScheme
    GsCard {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            CardSubtitle("实装面板", Modifier.weight(1f))
            Spacer(modifier = Modifier.width(10.dp))
            GsTextButton(
                text = if (state.ownedDetailLoading) "同步中…" else "刷新练度",
                onClick = { onAction(CharacterDetailAction.RefreshOwnedDetail) },
                minHeight = 36.dp,
                insideMargin = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                primary = true,
            )
        }
        if (state.ownedDetailLoading) {
            Spacer(modifier = Modifier.height(4.dp))
            GsInfiniteProgressIndicator(Modifier.fillMaxWidth())
        }
        Spacer(modifier = Modifier.height(10.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            StatTile(
                label = "等级",
                value = "Lv.${owned.level}",
                modifier = Modifier.weight(1f),
            )
            StatTile(
                label = "命座",
                value = "C${owned.activedConstellationNum}",
                modifier = Modifier.weight(1f),
            )
            StatTile(
                label = "好感度",
                value = "Lv.${owned.fetter}",
                modifier = Modifier.weight(1f),
            )
        }
        val passiveSkillIds = remember(state.detail) {
            state.detail?.talents.orEmpty()
                .filter { it.type == 2 || it.levels.size < 2 }
                .map { it.skillId }
                .toSet()
        }
        val combatSkills = remember(owned.skills, passiveSkillIds) {
            owned.skills.filter { skill ->
                skill.isActive && skill.skillId !in passiveSkillIds && skill.level > 0
            }
        }
        if (combatSkills.isNotEmpty()) {
            Spacer(modifier = Modifier.height(12.dp))
            CardSubtitle("技能等级")
            Spacer(modifier = Modifier.height(8.dp))
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                combatSkills.forEach { skill ->
                    OwnedValueTag(text = "${skill.name} Lv.${skill.level}")
                }
            }
        } else {
            Spacer(modifier = Modifier.height(10.dp))
            GsText(
                text = if (owned.hasFullDetail) {
                    "暂无技能等级数据"
                } else {
                    "尚未同步详细面板，点击「刷新练度」获取武器、圣遗物与技能等级"
                },
                style = GsTheme.textStyles.footnote2,
                color = colorScheme.onSurfaceVariantSummary,
            )
        }
        if (state.ownedDetailError != null) {
            Spacer(modifier = Modifier.height(8.dp))
            GsText(
                text = state.ownedDetailError,
                style = GsTheme.textStyles.body2,
                color = colorScheme.error,
            )
        }
    }
}

@Composable
private fun OwnedValueTag(
    text: String,
    modifier: Modifier = Modifier,
) {
    val colorScheme = GsTheme.colorScheme
    Box(
        modifier = modifier
            .gsBackground(colorScheme.surfaceContainerHigh, GsTheme.shapes.tag)
            .padding(horizontal = 8.dp, vertical = 3.dp),
        contentAlignment = Alignment.Center,
    ) {
        GsText(
            text = text,
            style = GsTheme.typography.numberCaption,
            color = colorScheme.onSurfaceContainer,
            maxLines = 1,
        )
    }
}

@Composable
private fun OwnedWeaponCard(
    weapon: OwnedWeapon?,
    owned: OwnedCharacter,
    state: CharacterDetailUiState,
) {
    val colorScheme = GsTheme.colorScheme
    GsCard {
        CardSubtitle("当前武器")
        Spacer(modifier = Modifier.height(8.dp))
        if (weapon != null) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                MaterialIconBox(
                    icon = weapon.icon,
                    contentDescription = weapon.name,
                    rarity = weapon.rarity,
                    size = 56.dp,
                )
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .padding(start = 12.dp),
                ) {
                    GsText(
                        text = weapon.name,
                        style = GsTheme.emphasized(GsTheme.textStyles.main, FontWeight.Medium),
                        color = colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        OwnedValueTag(text = "Lv.${weapon.level}")
                        OwnedValueTag(text = "R${weapon.affixLevel}")
                    }
                    Spacer(modifier = Modifier.height(4.dp))
                    GsText(
                        text = "${weapon.rarity.stars}★ · ${weapon.weaponType.displayName}",
                        style = GsTheme.textStyles.footnote2,
                        color = colorScheme.onSurfaceVariantSummary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            if (weapon.mainStatLabel.isNotBlank() || weapon.mainStatValue.isNotBlank()) {
                Spacer(modifier = Modifier.height(12.dp))
                OwnedPropRow(
                    label = buildString {
                        append("主属性")
                        if (weapon.mainStatLabel.isNotBlank()) append(" · ${weapon.mainStatLabel}")
                    },
                    value = weapon.mainStatValue.ifBlank { "—" },
                )
            }
            if (weapon.subStatLabel.isNotBlank() || weapon.subStatValue.isNotBlank()) {
                Spacer(modifier = Modifier.height(6.dp))
                OwnedPropRow(
                    label = buildString {
                        append("副属性")
                        if (weapon.subStatLabel.isNotBlank()) append(" · ${weapon.subStatLabel}")
                    },
                    value = weapon.subStatValue.ifBlank { "—" },
                )
            }
        } else if (state.ownedDetailLoading) {
            GsInfiniteProgressIndicator(Modifier.fillMaxWidth())
            Spacer(modifier = Modifier.height(8.dp))
            GsText(
                text = "正在同步武器数据…",
                style = GsTheme.textStyles.body2,
                color = colorScheme.onSurfaceVariantSummary,
            )
        } else {
            GsText(
                text = if (owned.hasFullDetail) {
                    "未检测到已装备武器"
                } else {
                    "尚未同步武器信息，点击「刷新练度」获取"
                },
                style = GsTheme.textStyles.body2,
                color = colorScheme.onSurfaceVariantSummary,
            )
        }
    }
}

@Composable
private fun OwnedPropRow(
    label: String,
    value: String,
) {
    val colorScheme = GsTheme.colorScheme
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        GsText(
            text = label,
            modifier = Modifier.weight(1f),
            style = GsTheme.textStyles.body2,
            color = colorScheme.onSurfaceVariantSummary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Spacer(modifier = Modifier.width(8.dp))
        GsText(
            text = value,
            style = GsTheme.typography.numberBody,
            color = colorScheme.onSurface,
            maxLines = 1,
        )
    }
}

@Composable
private fun OwnedArtifactCard(artifact: OwnedArtifact) {
    val colorScheme = GsTheme.colorScheme
    val slotName = ownedArtifactSlotName(artifact)
    GsCard {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            MaterialIconBox(
                icon = artifact.icon,
                contentDescription = artifact.name.ifBlank { slotName },
                rarity = artifact.rarity,
                size = 48.dp,
            )
            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(start = 10.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    GsText(
                        text = slotName,
                        modifier = Modifier.weight(1f),
                        style = GsTheme.emphasized(GsTheme.textStyles.main, FontWeight.Medium),
                        color = colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    OwnedValueTag(text = "+${artifact.level}")
                }
                Spacer(modifier = Modifier.height(2.dp))
                GsText(
                    text = artifact.setName.ifBlank { artifact.name },
                    style = GsTheme.textStyles.footnote2,
                    color = colorScheme.onSurfaceVariantSummary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Spacer(modifier = Modifier.height(10.dp))
        OwnedPropRow(
            label = "主词条 · ${artifact.mainPropName.ifBlank { "未同步" }}",
            value = artifact.mainPropValue.ifBlank { "—" },
        )
        if (artifact.subStats.isNotEmpty()) {
            Spacer(modifier = Modifier.height(8.dp))
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                artifact.subStats.forEach { subStat ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        GsText(
                            text = subStat.propName.ifBlank { "副属性" },
                            modifier = Modifier.weight(1f),
                            style = GsTheme.textStyles.body2,
                            color = colorScheme.onSurfaceVariantSummary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        GsText(
                            text = subStat.value,
                            style = GsTheme.typography.numberBody,
                            color = colorScheme.onSurface,
                            maxLines = 1,
                        )
                    }
                }
            }
        } else {
            Spacer(modifier = Modifier.height(6.dp))
            GsText(
                text = "暂无副词条",
                style = GsTheme.textStyles.footnote2,
                color = colorScheme.onSurfaceVariantSummary,
            )
        }
    }
}

@Composable
private fun CharacterPlanSheet(
    state: CharacterDetailUiState,
    onAction: (CharacterDetailAction) -> Unit,
) {
    val detail = state.detail
    GsBottomSheet(
        scrollableContent = false,
        show = state.showPlanSheet,
        title = "加入养成计划",
        onDismissRequest = { onAction(CharacterDetailAction.DismissPlanSheet) },
    ) {
        if (detail != null) {
            val requirements = remember(
                detail,
                state.planFromLevel,
                state.planToLevel,
                state.planFromNormal,
                state.planToNormal,
                state.planFromSkill,
                state.planToSkill,
                state.planFromBurst,
                state.planToBurst,
                state.materials,
            ) {
                BuildPlanCalculator.calculateCharacterRequirements(
                    detail = detail,
                    fromLevel = state.planFromLevel,
                    toLevel = state.planToLevel,
                    fromNormal = state.planFromNormal,
                    toNormal = state.planToNormal,
                    fromSkill = state.planFromSkill,
                    toSkill = state.planToSkill,
                    fromBurst = state.planFromBurst,
                    toBurst = state.planToBurst,
                    materials = state.materials,
                )
            }
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 480.dp)
                    .couiVerticalScroll(rememberScrollState()),
            ) {
                CardSubtitle("角色等级")
                Spacer(modifier = Modifier.height(6.dp))
                GsText(
                    text = "当前 Lv.${state.planFromLevel}",
                    style = GsTheme.textStyles.footnote1,
                    color = GsTheme.colorScheme.onSurfaceVariantSummary,
                )
                Spacer(modifier = Modifier.height(6.dp))
                LevelNodeRow(
                    levels = CharacterLevelNodes,
                    selectedLevel = state.planFromLevel,
                    onSelectLevel = { onAction(CharacterDetailAction.SetPlanLevel(target = false, level = it)) },
                )
                Spacer(modifier = Modifier.height(10.dp))
                GsText(
                    text = "目标 Lv.${state.planToLevel}",
                    style = GsTheme.textStyles.footnote1,
                    color = GsTheme.colorScheme.onSurfaceVariantSummary,
                )
                Spacer(modifier = Modifier.height(6.dp))
                LevelNodeRow(
                    levels = CharacterLevelNodes,
                    selectedLevel = state.planToLevel,
                    onSelectLevel = { onAction(CharacterDetailAction.SetPlanLevel(target = true, level = it)) },
                )

                Spacer(modifier = Modifier.height(16.dp))
                CardSubtitle("天赋等级（当前 → 目标）")
                Spacer(modifier = Modifier.height(8.dp))
                PlanTalentRow(
                    label = "普通攻击",
                    fromLevel = state.planFromNormal,
                    toLevel = state.planToNormal,
                    onAdjustFrom = { onAction(CharacterDetailAction.AdjustPlanTalent(PlanTalentSlot.NORMAL, false, it)) },
                    onAdjustTo = { onAction(CharacterDetailAction.AdjustPlanTalent(PlanTalentSlot.NORMAL, true, it)) },
                )
                Spacer(modifier = Modifier.height(8.dp))
                PlanTalentRow(
                    label = "元素战技",
                    fromLevel = state.planFromSkill,
                    toLevel = state.planToSkill,
                    onAdjustFrom = { onAction(CharacterDetailAction.AdjustPlanTalent(PlanTalentSlot.SKILL, false, it)) },
                    onAdjustTo = { onAction(CharacterDetailAction.AdjustPlanTalent(PlanTalentSlot.SKILL, true, it)) },
                )
                Spacer(modifier = Modifier.height(8.dp))
                PlanTalentRow(
                    label = "元素爆发",
                    fromLevel = state.planFromBurst,
                    toLevel = state.planToBurst,
                    onAdjustFrom = { onAction(CharacterDetailAction.AdjustPlanTalent(PlanTalentSlot.BURST, false, it)) },
                    onAdjustTo = { onAction(CharacterDetailAction.AdjustPlanTalent(PlanTalentSlot.BURST, true, it)) },
                )

                Spacer(modifier = Modifier.height(16.dp))
                CardSubtitle("需求预览")
                Spacer(modifier = Modifier.height(8.dp))
                if (requirements.isEmpty()) {
                    GsText(
                        text = "当前配置无需额外材料",
                        style = GsTheme.textStyles.body2,
                        color = GsTheme.colorScheme.onSurfaceVariantSummary,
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
                    GsText(
                        text = state.planError,
                        style = GsTheme.textStyles.body2,
                        color = GsTheme.colorScheme.error,
                    )
                }
                Spacer(modifier = Modifier.height(16.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    GsTextButton(
                        text = "取消",
                        onClick = { onAction(CharacterDetailAction.DismissPlanSheet) },
                        modifier = Modifier.weight(1f),
                        insideMargin = PaddingValues(horizontal = 12.dp, vertical = 12.dp),
                    )
                    GsTextButton(
                        text = if (state.planSaving) "保存中…" else "保存到养成计划",
                        onClick = { onAction(CharacterDetailAction.SavePlan) },
                        modifier = Modifier.weight(1f),
                        insideMargin = PaddingValues(horizontal = 12.dp, vertical = 12.dp),
                        primary = true,
                    )
                }
            }
        }
    }
}

@Composable
private fun PlanTalentRow(
    label: String,
    fromLevel: Int,
    toLevel: Int,
    onAdjustFrom: (Int) -> Unit,
    onAdjustTo: (Int) -> Unit,
) {
    val colorScheme = GsTheme.colorScheme
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        GsText(
            text = label,
            modifier = Modifier.weight(1f),
            style = GsTheme.textStyles.body2,
            color = colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        StepButton(label = "−", onClick = { onAdjustFrom(-1) })
        GsText(
            text = fromLevel.toString(),
            modifier = Modifier
                .widthIn(min = 24.dp)
                .padding(horizontal = 2.dp),
            style = GsTheme.typography.numberBody,
            color = colorScheme.onSurface,
            textAlign = TextAlign.Center,
            maxLines = 1,
        )
        StepButton(label = "+", onClick = { onAdjustFrom(1) })
        GsText(
            text = "→",
            modifier = Modifier.padding(horizontal = 4.dp),
            style = GsTheme.textStyles.body2,
            color = colorScheme.onSurfaceVariantSummary,
            maxLines = 1,
        )
        StepButton(label = "−", onClick = { onAdjustTo(-1) })
        GsText(
            text = toLevel.toString(),
            modifier = Modifier
                .widthIn(min = 24.dp)
                .padding(horizontal = 2.dp),
            style = GsTheme.typography.numberBody,
            color = colorScheme.onSurface,
            textAlign = TextAlign.Center,
            maxLines = 1,
        )
        StepButton(label = "+", onClick = { onAdjustTo(1) })
    }
}

private val SHARE_PERCENT_NUMBER_REGEX = Regex("""([0-9]+(?:\.[0-9]+)?)""")

private fun ownedArtifactCritValue(artifact: OwnedArtifact): Double {
    return artifact.subStats.sumOf { sub ->
        val name = sub.propName
        val value = SHARE_PERCENT_NUMBER_REGEX.find(sub.value)
            ?.groupValues
            ?.getOrNull(1)
            ?.toDoubleOrNull()
            ?: return@sumOf 0.0
        when {
            name.contains("暴击率") -> value * 2.0
            name.contains("暴击伤害") || name.contains("暴伤") -> value
            else -> 0.0
        }
    }
}

private fun buildOwnedShareCardData(
    owned: OwnedCharacter,
    detail: WikiCharacterDetail,
    curveTable: StatCurveTable?,
): CharacterShareCardData {
    val stats = GenshinStatCalculator.calculateCharacterStats(
        detail = detail,
        level = owned.level,
        ascended = false,
        curveTable = curveTable,
    )
    val weapon = owned.weapon
    val primaryStats = buildList {
        add("生命值" to GenshinStatCalculator.formatPropValue("FIGHT_PROP_BASE_HP", stats.maxHp))
        add("攻击力" to GenshinStatCalculator.formatPropValue("FIGHT_PROP_BASE_ATTACK", stats.atk))
        add("防御力" to GenshinStatCalculator.formatPropValue("FIGHT_PROP_BASE_DEFENSE", stats.def))
        if (stats.specialPropName.isNotBlank()) {
            add(
                stats.specialPropName to GenshinStatCalculator.formatPropValue(
                    stats.specialPropType,
                    stats.specialPropValue,
                ),
            )
        }
        if (weapon != null && weapon.mainStatValue.isNotBlank()) {
            add(
                "武器 · ${weapon.mainStatLabel.ifBlank { "主属性" }}" to weapon.mainStatValue,
            )
        }
        if (weapon != null && weapon.subStatValue.isNotBlank()) {
            add(
                "武器 · ${weapon.subStatLabel.ifBlank { "副属性" }}" to weapon.subStatValue,
            )
        }
    }
    val talents = ownedTalentLevels(owned)
    val skillSummary = listOfNotNull(
        talents.normal?.let { "A $it" },
        talents.skill?.let { "E $it" },
        talents.burst?.let { "Q $it" },
    ).joinToString(" / ")
    val sortedArtifacts = owned.artifacts.sortedBy { it.pos }.take(5)
    val evalInputs = sortedArtifacts.map { artifact ->
        ArtifactPieceEvalInput(
            slotName = ownedArtifactSlotName(artifact),
            setName = artifact.setName,
            mainStatName = artifact.mainPropName,
            subStats = artifact.subStats.map { sub ->
                ArtifactSubstatEvalInput(
                    propId = "",
                    propName = sub.propName,
                    valueText = sub.value,
                )
            },
        )
    }
    val buildEval = if (evalInputs.isNotEmpty()) {
        val archetype = ArtifactBuildEvaluator.inferArchetype(
            characterName = detail.summary.name.ifBlank { owned.name },
            artifacts = evalInputs,
        )
        ArtifactBuildEvaluator.evaluatePieces(evalInputs, archetype)
    } else {
        null
    }
    val effectiveWeights = buildEval?.archetype?.weights.orEmpty()
    val artifactSummaries = sortedArtifacts.map { artifact ->
        val slot = buildString {
            append(ownedArtifactSlotName(artifact))
            append(" +${artifact.level}")
        }
        val main = "${artifact.mainPropName.ifBlank { "主词条" }} ${artifact.mainPropValue}".trim()
        val subs = artifact.subStats.joinToString(" · ") { sub ->
            "${sub.propName.ifBlank { "副属性" }} ${sub.value}".trim()
        }
        Triple(slot, main, subs)
    }
    val artifactCards = sortedArtifacts.mapIndexed { idx, artifact ->
        val pieceEval = buildEval?.pieces?.getOrNull(idx)
        ShareCardArtifactItem(
            slotName = ownedArtifactSlotName(artifact),
            setName = artifact.setName,
            level = artifact.level,
            mainStatName = artifact.mainPropName.ifBlank { "主词条" },
            mainStatValue = artifact.mainPropValue,
            icon = artifact.icon,
            gradeCode = pieceEval?.grade?.code.orEmpty(),
            effectiveRolls = pieceEval?.effectiveRolls,
            critValue = ownedArtifactCritValue(artifact).takeIf { it > 0.0 } ?: pieceEval?.critValue,
            subStats = artifact.subStats.take(4).map { sub ->
                val kind = SubstatKind.fromPropIdOrName("", sub.propName, sub.value)
                val highlighted = kind != null && (
                    kind == SubstatKind.CRIT_RATE ||
                        kind == SubstatKind.CRIT_DMG ||
                        (effectiveWeights[kind] ?: 0.0) >= 0.7
                    )
                ShareCardSubstatItem(
                    label = sub.propName.ifBlank { "副属性" },
                    value = sub.value,
                    isHighlighted = highlighted,
                )
            },
        )
    }
    val totalCv = owned.artifacts.sumOf { artifact -> ownedArtifactCritValue(artifact) }
    val weaponDetail = weapon?.let {
        "Lv.${it.level} · 精${it.affixLevel} · " +
            "${it.mainStatLabel.ifBlank { "主属性" }} ${it.mainStatValue.ifBlank { "—" }}"
    }.orEmpty()
    val weaponSubStat = weapon?.let {
        if (it.subStatLabel.isNotBlank() && it.subStatValue.isNotBlank()) {
            "${it.subStatLabel} ${it.subStatValue}"
        } else {
            ""
        }
    }.orEmpty()
    return CharacterShareCardData(
        characterName = detail.summary.name.ifBlank { owned.name },
        uid = owned.gameUid,
        element = owned.element ?: detail.summary.element,
        rarity = owned.rarity,
        level = owned.level,
        constellation = owned.activedConstellationNum,
        friendship = owned.fetter,
        weaponName = weapon?.name.orEmpty(),
        weaponDetail = weaponDetail,
        primaryStats = primaryStats,
        skillSummary = skillSummary,
        artifactSummaries = artifactSummaries,
        totalCritValue = totalCv.takeIf { it > 0.0 },
        effectiveRollsSummary = buildEval?.compactSummary.orEmpty(),
        portraitIcon = detail.summary.icon.ifBlank { owned.icon },
        weaponIcon = weapon?.icon.orEmpty(),
        weaponRarity = weapon?.rarity ?: Rarity.FIVE,
        weaponSubStat = weaponSubStat,
        buildGradeCode = buildEval?.grade?.code.orEmpty(),
        buildGradeLabel = buildEval?.grade?.label.orEmpty(),
        buildArchetype = buildEval?.archetype?.displayName.orEmpty(),
        totalEffectiveRolls = buildEval?.totalEffectiveRolls,
        artifactCards = artifactCards,
    )
}

@Composable
private fun CharacterShareSheet(
    show: Boolean,
    owned: OwnedCharacter?,
    detail: WikiCharacterDetail?,
    curveTable: StatCurveTable?,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val appDark = GsTheme.isDark
    val colorScheme = GsTheme.colorScheme
    var template by remember { mutableStateOf(ShareCardTemplate.DETAILED) }
    var cardDark by remember(appDark) { mutableStateOf(appDark) }
    var hideUid by remember { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }
    var rendering by remember { mutableStateOf(false) }
    var bitmap by remember { mutableStateOf<Bitmap?>(null) }
    var feedback by remember { mutableStateOf<String?>(null) }
    val cardData = remember(owned, detail, curveTable) {
        if (owned != null && detail != null) {
            buildOwnedShareCardData(owned = owned, detail = detail, curveTable = curveTable)
        } else {
            null
        }
    }

    LaunchedEffect(show, cardData, template, hideUid, cardDark) {
        if (!show || cardData == null) {
            bitmap = null
            rendering = false
            return@LaunchedEffect
        }
        rendering = true
        feedback = null
        bitmap = try {
            CharacterCardExporter.renderCardBitmapAsync(
                context = context,
                data = cardData,
                template = template,
                hideUid = hideUid,
                darkTheme = cardDark,
            )
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            feedback = "渲染失败：${e.message ?: "未知错误"}"
            null
        } finally {
            rendering = false
        }
    }

    GsBottomSheet(
        scrollableContent = false,
        show = show,
        title = "导出角色面板卡",
        onDismissRequest = onDismiss,
    ) {
        val activeOwned = owned ?: return@GsBottomSheet
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 580.dp)
                .couiVerticalScroll(rememberScrollState()),
        ) {
            GsSegmentedTabs(
                tabs = ShareCardTemplate.entries.map { it.displayName },
                selectedIndex = template.ordinal,
                onSelect = { index ->
                    template = ShareCardTemplate.entries[
                        index.coerceIn(0, ShareCardTemplate.entries.lastIndex),
                    ]
                    feedback = null
                },
            )
            Spacer(modifier = Modifier.height(10.dp))
            GsSwitchPreference(
                checked = cardDark,
                onCheckedChange = {
                    cardDark = it
                    feedback = null
                },
                title = "深色典藏风格",
                summary = "关闭后切换为清透浅色卡片",
            )
            Spacer(modifier = Modifier.height(6.dp))
            GsSwitchPreference(
                checked = hideUid,
                onCheckedChange = {
                    hideUid = it
                    feedback = null
                },
                title = "隐藏 UID",
                summary = "导出图片中隐藏玩家 UID",
            )
            Spacer(modifier = Modifier.height(10.dp))
            val previewBitmap = bitmap
            if (previewBitmap != null) {
                Box(
                    modifier = Modifier.fillMaxWidth(),
                    contentAlignment = Alignment.Center,
                ) {
                    Image(
                        bitmap = previewBitmap.asImageBitmap(),
                        contentDescription = "练度卡预览",
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 340.dp)
                            .gsClip(GsTheme.shapes.cardInner),
                        contentScale = ContentScale.Fit,
                    )
                }
            } else {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(220.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        GsInfiniteProgressIndicator()
                        GsText(
                            text = "正在渲染高清面板卡…",
                            style = GsTheme.textStyles.footnote1,
                            color = colorScheme.onSurfaceVariantSummary,
                        )
                    }
                }
            }
            if (feedback != null) {
                Spacer(modifier = Modifier.height(8.dp))
                val message = feedback.orEmpty()
                GsText(
                    text = message,
                    style = GsTheme.textStyles.body2,
                    color = if (message.contains("失败")) colorScheme.error else colorScheme.primary,
                )
            }
            Spacer(modifier = Modifier.height(12.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.Center) {
                    GsTextButton(
                        text = if (saving) "保存中…" else "保存到相册",
                        enabled = !saving && !rendering && previewBitmap != null,
                        onClick = {
                            val target = previewBitmap ?: return@GsTextButton
                            if (!saving) {
                                saving = true
                                feedback = null
                                scope.launch {
                                    val result = CharacterCardExporter.saveToGallery(
                                        context = context,
                                        bitmap = target,
                                        fileNamePrefix = "character_${activeOwned.id}",
                                    )
                                    feedback = result.fold(
                                        onSuccess = { "已保存到相册：$it" },
                                        onFailure = { "保存失败：${it.message ?: "未知错误"}" },
                                    )
                                    saving = false
                                }
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                        insideMargin = PaddingValues(horizontal = 12.dp, vertical = 12.dp),
                        primary = true,
                    )
                }
                Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.Center) {
                    GsTextButton(
                        text = "系统分享",
                        enabled = !saving && !rendering && previewBitmap != null,
                        onClick = {
                            val target = previewBitmap ?: return@GsTextButton
                            if (saving) return@GsTextButton
                            saving = true
                            feedback = null
                            scope.launch {
                                try {
                                    val result = CharacterCardExporter.createShareIntent(
                                        context = context,
                                        bitmap = target,
                                        fileNamePrefix = "character_${activeOwned.id}",
                                    )
                                    result.onSuccess { intent ->
                                        runCatching {
                                            context.startActivity(
                                                Intent.createChooser(intent, "分享角色练度卡"),
                                            )
                                        }.onFailure { error ->
                                            feedback = "分享失败：${error.message ?: "无法调起系统分享"}"
                                        }
                                    }.onFailure { error ->
                                        feedback = "分享失败：${error.message ?: "未知错误"}"
                                    }
                                } finally {
                                    saving = false
                                }
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                        insideMargin = PaddingValues(horizontal = 12.dp, vertical = 12.dp),
                    )
                }
            }
            Spacer(modifier = Modifier.height(8.dp))
        }
    }
}

private val PreviewCharacterSummary = WikiCharacter(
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
)

private val PreviewCharacterDetail = WikiCharacterDetail(
    summary = PreviewCharacterSummary,
    title = "一心净土",
    detail = "其身为御建鸣神主尊大御所大人，许稻妻人民以亘古不变之「永恒」。",
    constellationName = "天下人",
    affiliation = "鸣神大社",
    cvChinese = "菊花花",
    cvJapanese = "泽城美雪",
    birthdayMonth = 6,
    birthdayDay = 26,
    baseProps = listOf(
        UpgradeProp("FIGHT_PROP_BASE_HP", 1004.8, "GROW_CURVE_HP_S5"),
        UpgradeProp("FIGHT_PROP_BASE_ATTACK", 26.25, "GROW_CURVE_ATTACK_S5"),
        UpgradeProp("FIGHT_PROP_BASE_DEFENSE", 61.45, "GROW_CURVE_HP_S5"),
    ),
    promotes = listOf(
        PromoteTier(
            promoteLevel = 6,
            unlockMaxLevel = 90,
            addProps = mapOf(
                "FIGHT_PROP_BASE_HP" to 4126.13,
                "FIGHT_PROP_BASE_ATTACK" to 107.8,
                "FIGHT_PROP_BASE_DEFENSE" to 252.31,
                "FIGHT_PROP_CHARGE_EFFICIENCY" to 0.32,
            ),
        ),
    ),
    talents = listOf(
        CharacterTalent(
            key = "0",
            skillId = 1,
            type = 0,
            name = "普通攻击·源流",
            description = "进行至多五段的连续枪击。",
            icon = "UI_Talent_S_Shougun_01",
            levels = (1..10).map { level ->
                TalentLevelData(
                    level = level,
                    descriptions = listOf("一段伤害|{param1:F1P}"),
                    params = listOf(0.396 + level * 0.02),
                )
            },
        ),
        CharacterTalent(
            key = "2",
            skillId = 2,
            type = 2,
            name = "诸愿百眼之轮",
            description = "附近角色获得元素微粒或元素晶球时，为雷电将军积攒愿力。",
            icon = "UI_Talent_S_Shougun_02",
        ),
    ),
    constellations = (1..6).map { index ->
        CharacterConstellation(
            index = index,
            name = "命座 $index",
            description = "命之座效果描述 $index。",
            icon = "UI_Talent_S_Shougun_0$index",
        )
    },
    ascensionMaterialIds = listOf(104141),
)

private val PreviewCharacterMaterial = WikiMaterial(
    id = 104141,
    name = "混沌机关",
    type = "weaponAscensionMaterial",
    typeDisplayName = "武器突破素材",
    rarity = Rarity.TWO,
    icon = "UI_ItemIcon_104141",
    route = "Chaos Device",
)

@Preview(name = "CharacterDetail Light", showBackground = true)
@Composable
private fun CharacterDetailLightPreview() {
    GsTheme(GsThemeConfig(mode = GsThemeMode.Light, accentElement = ElementType.ELECTRO)) {
        CharacterDetailScreen(
            state = CharacterDetailUiState(
                characterId = PreviewCharacterSummary.id,
                detail = PreviewCharacterDetail,
                materials = mapOf(PreviewCharacterMaterial.id to PreviewCharacterMaterial),
                isLoading = false,
                selectedTab = 0,
            ),
            onAction = {},
        )
    }
}

@Preview(name = "CharacterDetail Dark", showBackground = true)
@Composable
private fun CharacterDetailDarkPreview() {
    GsTheme(GsThemeConfig(mode = GsThemeMode.Dark, accentElement = ElementType.ELECTRO)) {
        CharacterDetailScreen(
            state = CharacterDetailUiState(
                characterId = PreviewCharacterSummary.id,
                detail = PreviewCharacterDetail,
                materials = mapOf(PreviewCharacterMaterial.id to PreviewCharacterMaterial),
                isLoading = false,
                selectedTab = 1,
                expandedTalentKeys = setOf("0"),
            ),
            onAction = {},
        )
    }
}
