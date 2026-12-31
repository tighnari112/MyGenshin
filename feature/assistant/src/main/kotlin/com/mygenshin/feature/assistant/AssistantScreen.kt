package com.mygenshin.feature.assistant

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.itos.coui.backdrop.couiBackdrop
import com.itos.coui.backdrop.rememberCouiBackdrop
import com.itos.coui.icon.Icon
import com.itos.coui.scroll.rememberCouiOverscrollEffect
import com.itos.coui.topappbar.CouiTopAppBarDefaults
import com.itos.coui.topappbar.TopAppBar
import com.itos.coui.topappbar.TopAppBarButtonGroup
import com.mygenshin.core.designsystem.icon.GsIcons
import com.mygenshin.core.designsystem.theme.GsTheme
import com.mygenshin.core.genui.action.GenUiActionDispatcher
import com.mygenshin.core.genui.renderer.GenUiSurfaceHost
import com.mygenshin.core.genui.validation.GenUiWikiIndex
import com.mygenshin.core.model.AiChatGenerationOptions
import com.mygenshin.core.model.AiChatMessage
import com.mygenshin.core.model.AiChatRepository
import com.mygenshin.core.model.AiConfigRepository
import com.mygenshin.core.model.AiContextChip
import com.mygenshin.core.model.AiMessageRole
import com.mygenshin.core.model.AiProviderConfig
import com.mygenshin.core.model.AiProviderPreset
import com.mygenshin.core.model.AiToolCallTrace
import com.mygenshin.core.model.ElementType
import com.mygenshin.core.model.PinnedGenUiToolRepository
import com.mygenshin.core.model.Rarity
import com.mygenshin.core.model.WeaponType
import com.mygenshin.core.model.WikiCharacter
import com.mygenshin.core.model.WikiRepository
import com.mygenshin.core.ui.GsActionIcon
import com.mygenshin.core.ui.GsButton
import com.mygenshin.core.ui.GsControlSurface
import com.mygenshin.core.ui.GsPreviewSurface
import com.mygenshin.core.ui.GsTextButton
import com.mygenshin.core.ui.GsToolbarBackdrop
import com.mygenshin.core.ui.GsToolbarTitle
import com.mygenshin.feature.assistant.rich.RichBlockView
import com.mygenshin.feature.assistant.rich.rememberWikiEntityLinks
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
fun AssistantRoute(
    aiConfigRepository: AiConfigRepository,
    aiChatRepository: AiChatRepository,
    wikiRepository: WikiRepository,
    pinnedToolRepository: PinnedGenUiToolRepository? = null,
    contentPadding: PaddingValues,
    pendingCharacterContext: Pair<String, String>? = null,
    onConsumeCharacterContext: () -> Unit = {},
    onOpenAiSettings: () -> Unit,
    onOpenCharacterDetail: (characterId: String) -> Unit,
    onOpenWeaponDetail: (weaponId: Int) -> Unit = {},
    onOpenPinnedToolFullScreen: ((toolId: String) -> Unit)? = null,
    genUiActionDispatcherFactory: ((onSendFollowUpPrompt: (String) -> Unit) -> GenUiActionDispatcher)? = null,
    generationOptions: AiChatGenerationOptions = AiChatGenerationOptions(),
    onSaveGenerationOptions: (AiChatGenerationOptions) -> Unit = {},
) {
    val viewModel: AssistantViewModel = viewModel(
        factory = AssistantViewModel.factory(
            aiConfigRepository = aiConfigRepository,
            aiChatRepository = aiChatRepository,
            wikiRepository = wikiRepository,
            pinnedToolRepository = pinnedToolRepository,
        ),
    )
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val genUiActionDispatcher = remember(genUiActionDispatcherFactory, viewModel) {
        genUiActionDispatcherFactory?.invoke { prompt ->
            viewModel.onAction(AssistantAction.SendFollowUpPrompt(prompt))
        }
    }

    LaunchedEffect(generationOptions) {
        viewModel.syncExternalGenerationOptions(generationOptions)
    }

    LaunchedEffect(pendingCharacterContext) {
        val pending = pendingCharacterContext ?: return@LaunchedEffect
        viewModel.onAction(AssistantAction.AddCharacterContext(pending.first, pending.second))
        onConsumeCharacterContext()
    }

    AssistantScreen(
        state = state,
        onAction = { action ->
            viewModel.onAction(action)
            when (action) {
                AssistantAction.ToggleDetailedOutput -> onSaveGenerationOptions(
                    state.generationOptions.copy(detailedOutput = !state.generationOptions.detailedOutput),
                )
                is AssistantAction.SetDetailedOutput -> onSaveGenerationOptions(
                    state.generationOptions.copy(detailedOutput = action.enabled),
                )
                is AssistantAction.SetReasoningEffort -> onSaveGenerationOptions(
                    state.generationOptions.copy(reasoningEffort = action.effort),
                )
                else -> Unit
            }
        },
        contentPadding = contentPadding,
        onOpenAiSettings = onOpenAiSettings,
        onOpenCharacterDetail = onOpenCharacterDetail,
        onOpenWeaponDetail = onOpenWeaponDetail,
        onOpenPinnedToolFullScreen = onOpenPinnedToolFullScreen,
        genUiActionDispatcher = genUiActionDispatcher,
    )
}

@Composable
fun AssistantScreen(
    state: AssistantUiState,
    onAction: (AssistantAction) -> Unit,
    contentPadding: PaddingValues,
    onOpenAiSettings: () -> Unit = {},
    onOpenCharacterDetail: (String) -> Unit = {},
    onOpenWeaponDetail: (Int) -> Unit = {},
    onOpenPinnedToolFullScreen: ((String) -> Unit)? = null,
    genUiActionDispatcher: GenUiActionDispatcher? = null,
) {
    val colorScheme = GsTheme.colorScheme
    val spacing = GsTheme.spacing
    val listState = rememberLazyListState()
    val coroutineScope = rememberCoroutineScope()
    var visibleMessageLimit by rememberSaveable(state.currentSessionId) { mutableIntStateOf(30) }
    var pendingDeleteMessage by remember(state.currentSessionId) { mutableStateOf<AiChatMessage?>(null) }
    val showEmptyState = !state.isLoadingMessages && state.messages.isEmpty() && !state.isStreaming
    val errorMessage = state.errorMessage
    val regenerateId = state.regeneratableReplyId()
    val hostView = LocalView.current
    val showScrollToBottom by remember {
        derivedStateOf {
            val total = listState.layoutInfo.totalItemsCount
            val lastVisible = listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
            total > 2 && lastVisible < total - 2
        }
    }
    val lastAssistantId = remember(state.messages, state.isStreaming) {
        if (state.isStreaming) null else state.messages.lastOrNull { it.role == AiMessageRole.ASSISTANT }?.id
    }
    val latestFollowUps = remember(state.messages, lastAssistantId, state.lastFinishReason) {
        val reply = state.messages.lastOrNull { it.id == lastAssistantId } ?: return@remember emptyList()
        val lastUser = state.messages.lastOrNull { it.role == AiMessageRole.USER }?.content.orEmpty()
        AssistantFollowUpAdvisor.suggestFollowUps(
            lastUserText = lastUser,
            lastAssistantMessage = reply,
            finishReason = state.lastFinishReason,
        )
    }

    val sharedWikiIndex = remember(state.wikiCharacters, state.wikiWeapons) {
        GenUiWikiIndex(characters = state.wikiCharacters, weapons = state.wikiWeapons)
    }
    val sharedWikiEntities = rememberWikiEntityLinks(
        wikiCharacters = state.wikiCharacters,
        wikiWeapons = state.wikiWeapons,
        onOpenCharacterDetail = onOpenCharacterDetail,
        onOpenWeaponDetail = onOpenWeaponDetail,
    )
    val pinnedSourceIds = remember(state.pinnedTools) {
        state.pinnedTools.mapTo(HashSet()) { it.sourceMessageId }
    }
    val completedWriteKeys = remember(state.savedTeamKeys) {
        state.savedTeamKeys.mapTo(HashSet()) { "write.save_team:$it" }
    }
    val effectiveDispatcher = remember(genUiActionDispatcher, onOpenCharacterDetail) {
        genUiActionDispatcher ?: FallbackPreviewGenUiDispatcher(onOpenCharacterDetail)
    }
    val totalMessageCount = state.messages.size
    val hiddenEarlierCount = (totalMessageCount - visibleMessageLimit).coerceAtLeast(0)
    val displayedMessages = remember(state.messages, hiddenEarlierCount) {
        if (hiddenEarlierCount > 0) state.messages.drop(hiddenEarlierCount) else state.messages
    }
    val flattenedRows = remember(displayedMessages, state.surfacesById, sharedWikiIndex) {
        flattenAssistantMessages(
            messages = displayedMessages,
            surfacesById = state.surfacesById,
            wikiIndex = sharedWikiIndex,
        )
    }

    // Keep screen awake while actively streaming to prevent aggressive OEM screen-off socket freezes
    DisposableEffect(hostView, state.isStreaming) {
        if (state.isStreaming) {
            hostView.keepScreenOn = true
        }
        onDispose {
            hostView.keepScreenOn = false
        }
    }

    LaunchedEffect(state.currentSessionId, state.messages.size, errorMessage) {
        if (state.messages.isEmpty() && !state.isStreaming) return@LaunchedEffect
        val total = listState.layoutInfo.totalItemsCount
        if (total == 0) return@LaunchedEffect
        val lastVisible = listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: -1
        if (lastVisible >= total - 4 || state.messages.size <= 2) {
            listState.scrollToItem(total - 1, scrollOffset = Int.MAX_VALUE / 2)
        }
    }

    var followStreamingBottom by remember(state.currentSessionId) { mutableStateOf(true) }
    LaunchedEffect(state.isStreaming) {
        if (!state.isStreaming) {
            followStreamingBottom = true
            return@LaunchedEffect
        }
        followStreamingBottom = !listState.canScrollForward
        while (true) {
            delay(140L)
            if (listState.isScrollInProgress) {
                followStreamingBottom = !listState.canScrollForward
            } else if (followStreamingBottom) {
                val total = listState.layoutInfo.totalItemsCount
                if (total > 0) {
                    listState.scrollToItem(total - 1, scrollOffset = Int.MAX_VALUE / 2)
                }
            } else if (!listState.canScrollForward) {
                followStreamingBottom = true
            }
        }
    }

    val backdrop = rememberCouiBackdrop()
    val density = LocalDensity.current
    val statusBarTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val topContentPadding = statusBarTop + CouiTopAppBarDefaults.height
    var inputBarHeightPx by remember { mutableIntStateOf(0) }
    val bottomListPadding = if (inputBarHeightPx > 0) {
        with(density) { inputBarHeightPx.toDp() } + spacing.sm
    } else {
        contentPadding.calculateBottomPadding() + 120.dp
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(colorScheme.surface),
    ) {
        LazyColumn(
            state = listState,
            modifier = Modifier
                .fillMaxSize()
                .couiBackdrop(backdrop)
                .background(colorScheme.surface),
            overscrollEffect = rememberCouiOverscrollEffect(),
            contentPadding = PaddingValues(
                top = topContentPadding + spacing.xs,
                bottom = bottomListPadding,
            ),
        ) {
            if (state.activeConfig == null) {
                item(key = "ai_config_banner") {
                    AiConfigBanner(onOpenAiSettings = onOpenAiSettings)
                }
            }
            if (showEmptyState) {
                item(key = "quick_scenarios") {
                    QuickScenarioGrid(onAction = onAction)
                }
            }
            if (hiddenEarlierCount > 0) {
                item(key = "load_earlier_messages", contentType = "load_earlier") {
                    Box(
                        modifier = Modifier.fillMaxWidth(),
                        contentAlignment = Alignment.Center,
                    ) {
                        GsTextButton(
                            text = "加载更早的 ${minOf(hiddenEarlierCount, 30)} 条消息（共 $hiddenEarlierCount 条）",
                            onClick = { visibleMessageLimit += 30 },
                        )
                    }
                }
            }
            items(
                items = flattenedRows,
                key = { row -> row.key },
                contentType = { row -> row.contentType },
            ) { row ->
                when (row) {
                    is AssistantListRow.UserMessage -> UserMessageBubble(
                        message = row.message,
                        canMutate = !state.isStreaming,
                        onEdit = { onAction(AssistantAction.BeginEditMessage(row.message)) },
                        onDelete = { pendingDeleteMessage = row.message },
                    )
                    is AssistantListRow.AssistantHeader -> AssistantMessageHeaderSlice(
                        messageId = row.messageId,
                        reasoning = row.reasoning,
                        traces = row.traces,
                        isFirst = row.isFirst,
                        isLast = row.isLast,
                    )
                    is AssistantListRow.AssistantRichBlock -> AssistantCardSlice(
                        isFirst = row.isFirst,
                        isLast = row.isLast,
                    ) {
                        RichBlockView(
                            block = row.block,
                            entities = sharedWikiEntities,
                            isStreaming = false,
                        )
                    }
                    is AssistantListRow.AssistantSurface -> AssistantCardSlice(
                        isFirst = row.isFirst,
                        isLast = row.isLast,
                    ) {
                        val surfaceRecord = row.surface
                        val isPinned = surfaceRecord.surfaceId in pinnedSourceIds
                        GenUiSurfaceHost(
                            surface = surfaceRecord,
                            wikiIndex = sharedWikiIndex,
                            actionDispatcher = effectiveDispatcher,
                            completedActionKeys = completedWriteKeys,
                            onPersistUserState = { sid, model, rev, compRev ->
                                onAction(AssistantAction.PersistSurfaceState(sid, model, rev, compRev))
                            },
                            headerAction = {
                                AssistantSurfacePinButton(
                                    surfaceRecord = surfaceRecord,
                                    isPinned = isPinned,
                                    onPinSurface = { title, category, surface ->
                                        onAction(AssistantAction.PinSurface(title, category, surface))
                                    },
                                )
                            },
                        )
                    }
                    is AssistantListRow.AssistantArtifact -> AssistantCardSlice(
                        isFirst = row.isFirst,
                        isLast = row.isLast,
                    ) {
                        com.mygenshin.core.ui.GsText(
                            text = "交互视图：${row.title}",
                            style = GsTheme.textStyles.footnote1,
                            color = colorScheme.primary,
                        )
                    }
                    is AssistantListRow.AssistantFooter -> {
                        val message = row.message
                        val isLatestReply = message.id == lastAssistantId
                        val showContinue = isLatestReply && state.lastFinishReason == "length"
                        val cardFollowUps = if (isLatestReply) {
                            if (showContinue) {
                                latestFollowUps.filterNot { it.contains("继续输出") }
                            } else {
                                latestFollowUps
                            }
                        } else {
                            emptyList()
                        }
                        AssistantMessageFooterSlice(
                            message = message,
                            isFirst = row.isFirst,
                            isLast = row.isLast,
                            onRegenerate = if (message.id == regenerateId) {
                                { onAction(AssistantAction.Regenerate(message.id)) }
                            } else {
                                null
                            },
                            followUpSuggestions = cardFollowUps,
                            onSendFollowUp = { prompt -> onAction(AssistantAction.SendFollowUpPrompt(prompt)) },
                            showContinueButton = showContinue,
                            onContinueGeneration = { onAction(AssistantAction.ContinueLastResponse) },
                        )
                    }
                }
            }
            if (state.isStreaming) {
                item(key = "streaming_message", contentType = "streaming") {
                    StreamingMessageCard(
                        content = state.streamingText,
                        reasoning = state.streamingReasoning,
                        traces = state.streamingTraces,
                        streamingSurfaces = state.streamingSurfaces,
                        completionTokens = state.streamingCompletionTokens,
                        tokensPerSecond = state.streamingTokensPerSecond,
                        wikiCharacters = state.wikiCharacters,
                        wikiWeapons = state.wikiWeapons,
                        savedTeamKeys = state.savedTeamKeys,
                        genUiActionDispatcher = effectiveDispatcher,
                        precomputedWikiIndex = sharedWikiIndex,
                        precomputedEntities = sharedWikiEntities,
                        onSaveTeam = { suggestion -> onAction(AssistantAction.SaveTeamPlan(suggestion)) },
                        onOpenCharacterDetail = onOpenCharacterDetail,
                    )
                }
            }
            if (errorMessage != null) {
                item(key = "assistant_error") {
                    AssistantErrorCard(
                        message = errorMessage,
                        onDismiss = { onAction(AssistantAction.DismissError) },
                    )
                }
            }
        }
        GsToolbarBackdrop(backdrop) {
            TopAppBar(
                title = { GsToolbarTitle("助手") },
                actions = {
                    TopAppBarButtonGroup {
                        GsActionIcon(
                            symbol = GsIcons.TabBox,
                            contentDescription = "我的工具箱",
                            onClick = { onAction(AssistantAction.OpenPinnedToolsSheet) },
                        )
                        GsActionIcon(
                            symbol = GsIcons.Messages,
                            contentDescription = "历史会话与新建对话",
                            onClick = { onAction(AssistantAction.OpenHistorySheet) },
                        )
                        GsActionIcon(
                            symbol = GsIcons.Bookmark,
                            contentDescription = "配队收藏",
                            onClick = { onAction(AssistantAction.OpenSavedTeamsSheet) },
                        )
                    }
                },
            )
        }
        if (showScrollToBottom) {
            val position = Modifier.align(Alignment.BottomEnd)
                .padding(end = spacing.pageHorizontal, bottom = bottomListPadding + 8.dp)
            val scrollToBottom: () -> Unit = {
                coroutineScope.launch {
                    listState.animateScrollToItem((listState.layoutInfo.totalItemsCount - 1).coerceAtLeast(0))
                }
            }
            GsControlSurface(position) { btnBackdrop ->
                GsButton(
                    onClick = scrollToBottom,
                    modifier = Modifier.size(40.dp),
                    primary = false,
                    backdrop = btnBackdrop,
                    contentPadding = PaddingValues(0.dp),
                ) {
                    Icon(
                        modifier = Modifier.size(18.dp).rotate(90f),
                        imageVector = GsIcons.Forward,
                        contentDescription = "回到底部",
                        tint = GsTheme.colorScheme.onSurface,
                    )
                }
            }
        }
        AssistantInputBar(
            state = state,
            onAction = onAction,
            backdrop = backdrop,
            contentPadding = contentPadding,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .onSizeChanged { inputBarHeightPx = it.height },
        )
    }

    HistorySheet(state = state, onAction = onAction)
    SavedTeamsSheet(
        state = state,
        onAction = onAction,
        onOpenCharacterDetail = onOpenCharacterDetail,
    )
    AssistantPinnedToolsSheet(
        state = state,
        onAction = onAction,
        genUiActionDispatcher = genUiActionDispatcher,
        onOpenCharacterDetail = onOpenCharacterDetail,
        onOpenFullScreenTool = onOpenPinnedToolFullScreen,
    )
    AssistantQuickParamsSheet(
        state = state,
        onAction = onAction,
        onOpenAiSettings = onOpenAiSettings,
    )
    AssistantContextPickerSheet(
        show = state.showContextPickerSheet,
        state = state,
        onDismiss = { onAction(AssistantAction.DismissContextPickerSheet) },
        onAction = onAction,
    )
    AssistantDeleteDialog(
        kind = "消息",
        name = pendingDeleteMessage?.content?.take(20),
        onDismiss = { pendingDeleteMessage = null },
        onConfirm = {
            pendingDeleteMessage?.let { onAction(AssistantAction.DeleteMessage(it.id)) }
            pendingDeleteMessage = null
        },
    )
}

private val previewWikiCharacters = listOf(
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
    ),
    WikiCharacter(
        id = "10000023",
        name = "香菱",
        element = ElementType.PYRO,
        weaponType = WeaponType.POLEARM,
        rarity = Rarity.FOUR,
        region = "LIYUE",
        regionDisplayName = "璃月",
        specialProp = "FIGHT_PROP_ATTACK_PERCENT",
        specialPropName = "攻击力%",
        icon = "UI_AvatarIcon_Xiangling",
        route = "Xiangling",
    ),
    WikiCharacter(
        id = "10000032",
        name = "班尼特",
        element = ElementType.PYRO,
        weaponType = WeaponType.SWORD,
        rarity = Rarity.FOUR,
        region = "MONDSTADT",
        regionDisplayName = "蒙德",
        specialProp = "FIGHT_PROP_CHARGE_EFFICIENCY",
        specialPropName = "元素充能效率",
        icon = "UI_AvatarIcon_Bennett",
        route = "Bennett",
    ),
)

private val previewAssistantContent = """
### 配队思路
**核心**：雷神充能站场，香菱与行秋后台持续挂火挂水，班尼特提供增伤与治疗。

```gs-team
{
  "title": "雷国变体",
  "subtitle": "循环顺滑、低金高上限",
  "members": [
    {"name": "雷电将军", "role": "主C/充能", "weapon": "薙草之稻光", "artifact": "绝缘之旗印 4件套"},
    {"name": "行秋", "role": "后台挂水", "weapon": "祭礼剑", "artifact": "绝缘之旗印 4件套"},
    {"name": "香菱", "role": "后台副C", "weapon": "渔获", "artifact": "绝缘之旗印 4件套"},
    {"name": "班尼特", "role": "增伤/治疗", "weapon": "天空之刃", "artifact": "宗室 4件套"}
  ],
  "rotation": "雷神E -> 班尼特Q -> 香菱QE -> 行秋QE -> 雷神Q站场",
  "substitutes": "行秋可换夜兰，班尼特可换迪奥娜",
  "tags": ["深渊", "国家队"]
}
```

祝顺利满星。
""".trimIndent()

private fun previewAssistantState(): AssistantUiState = AssistantUiState(
    activeConfig = AiProviderConfig(
        id = "preview",
        name = "DeepSeek",
        preset = AiProviderPreset.DEEPSEEK,
        baseUrl = "https://api.deepseek.com/v1",
        model = "deepseek-chat",
        hasApiKey = true,
        isSelected = true,
    ),
    currentSessionId = "preview-session",
    wikiCharacters = previewWikiCharacters,
    selectedContextChips = listOf(AiContextChip.MyBox, AiContextChip.CurrentAbyss),
    messages = listOf(
        AiChatMessage(
            id = "preview-user",
            sessionId = "preview-session",
            role = AiMessageRole.USER,
            content = "结合我的角色 Box 和本期深渊记录，推荐两队适合通关 12 层的配队方案",
            contextLabels = listOf("@我的Box", "@本期深渊"),
        ),
        AiChatMessage(
            id = "preview-assistant",
            sessionId = "preview-session",
            role = AiMessageRole.ASSISTANT,
            content = previewAssistantContent,
            toolTraces = listOf(
                AiToolCallTrace(
                    id = "trace-1",
                    toolName = "get_user_box",
                    displayTitle = "查询我的角色 Box",
                    resultSummary = "共找到 14 名已同步角色",
                ),
                AiToolCallTrace(
                    id = "trace-2",
                    toolName = "get_abyss_record",
                    displayTitle = "查询深渊与战绩",
                    resultSummary = "本期深渊 12 层记录已同步",
                ),
            ),
        ),
        AiChatMessage(
            id = "preview-user-2",
            sessionId = "preview-session",
            role = AiMessageRole.USER,
            content = "香菱武器如果只有渔获够用吗？",
            contextLabels = listOf(AiContextChip.Character("10000023", "香菱").label),
        ),
    ),
)

@Preview(name = "Assistant Light", showBackground = true)
@Composable
private fun AssistantLightPreview() {
    GsPreviewSurface(dark = false) {
        AssistantScreen(
            state = previewAssistantState(),
            onAction = {},
            contentPadding = PaddingValues(0.dp),
        )
    }
}

@Preview(name = "Assistant Dark", showBackground = true)
@Composable
private fun AssistantDarkPreview() {
    GsPreviewSurface(dark = true) {
        AssistantScreen(
            state = previewAssistantState(),
            onAction = {},
            contentPadding = PaddingValues(0.dp),
        )
    }
}

@Preview(name = "Assistant Empty Light", showBackground = true)
@Composable
private fun AssistantEmptyLightPreview() {
    GsPreviewSurface(dark = false) {
        AssistantScreen(
            state = AssistantUiState(isLoadingMessages = false),
            onAction = {},
            contentPadding = PaddingValues(0.dp),
        )
    }
}
