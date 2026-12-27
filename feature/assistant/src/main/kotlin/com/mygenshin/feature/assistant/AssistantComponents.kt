package com.mygenshin.feature.assistant

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.itos.coui.effect.SpotlightPreset
import com.itos.coui.icon.Icon
import com.itos.coui.shape.CouiShape
import com.mygenshin.core.designsystem.effect.GsBackdrop
import com.mygenshin.core.designsystem.effect.gsFrostedSurface
import com.mygenshin.core.designsystem.effect.gsSpotlight
import com.mygenshin.core.designsystem.effect.gsSpringPress
import com.mygenshin.core.designsystem.icon.GsIcons
import com.mygenshin.core.designsystem.theme.GsTheme
import com.mygenshin.core.designsystem.theme.gsBackground
import com.mygenshin.core.designsystem.theme.gsBorder
import com.mygenshin.core.designsystem.theme.gsClip
import com.mygenshin.core.genui.action.GenUiActionDispatcher
import com.mygenshin.core.genui.protocol.AiMessageBlockMigrator
import com.mygenshin.core.genui.protocol.GenUiMarkdownExtractor
import com.mygenshin.core.genui.renderer.GenUiSurfaceHost
import com.mygenshin.core.genui.renderer.GenUiSurfaceLoadingSkeleton
import com.mygenshin.core.genui.validation.GenUiWikiIndex
import com.mygenshin.core.model.AiChatMessage
import com.mygenshin.core.model.AiChatSession
import com.mygenshin.core.model.AiContentBlock
import com.mygenshin.core.model.AiMessageSegment
import com.mygenshin.core.model.AiTeamMemberSuggestion
import com.mygenshin.core.model.AiTeamSuggestion
import com.mygenshin.core.model.AiTokenMeter
import com.mygenshin.core.model.AiToolCallTrace
import com.mygenshin.core.model.GenUiActionOutcome
import com.mygenshin.core.model.GenUiClientAction
import com.mygenshin.core.model.GenUiSurfaceRecord
import com.mygenshin.core.model.SavedTeamPlan
import com.mygenshin.core.model.WikiCharacter
import com.mygenshin.core.model.WikiWeapon
import com.mygenshin.core.ui.GsAvatar
import com.mygenshin.core.ui.GsAvatarSize
import com.mygenshin.core.ui.GsBottomSheet
import com.mygenshin.core.ui.GsButton
import com.mygenshin.core.ui.GsCard
import com.mygenshin.core.ui.GsChip
import com.mygenshin.core.ui.GsDialog
import com.mygenshin.core.ui.GsInfiniteProgressIndicator
import com.mygenshin.core.ui.GsNetworkImage
import com.mygenshin.core.ui.GsSectionHeader
import com.mygenshin.core.ui.GsText
import com.mygenshin.core.ui.GsTextButton
import com.mygenshin.core.ui.GsTextField
import com.mygenshin.core.ui.rememberGsCopyText
import com.mygenshin.feature.assistant.rich.RichCodeBlockCard
import com.mygenshin.feature.assistant.rich.RichMarkdownContent
import kotlinx.coroutines.delay
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

@Composable
private fun chatBodyTextStyle(): TextStyle = GsTheme.textStyles.body2.copy(
    fontSize = 14.sp,
    lineHeight = 21.sp,
)

@Composable
internal fun AiConfigBanner(onOpenAiSettings: () -> Unit) {
    val colorScheme = GsTheme.colorScheme
    GsCard {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                GsText(
                    text = "尚未配置 AI 服务商",
                    style = GsTheme.emphasized(GsTheme.textStyles.main, FontWeight.Medium),
                    color = colorScheme.onSurface,
                )
                Spacer(Modifier.height(2.dp))
                GsText(
                    text = "填入 API Key 即可对话，本机加密存储",
                    style = GsTheme.textStyles.footnote1,
                    color = colorScheme.onSurfaceVariantSummary,
                )
            }
            GsTextButton(
                text = "去配置",
                onClick = onOpenAiSettings,
                minHeight = 36.dp,
                insideMargin = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                primary = true,
            )
        }
    }
}

@Composable
internal fun QuickScenarioGrid(onAction: (AssistantAction) -> Unit) {
    val spacing = GsTheme.spacing
    Column(modifier = Modifier.fillMaxWidth()) {
        GsSectionHeader(title = "快捷场景")
        AssistantScenario.entries.chunked(2).forEach { rowScenarios ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = spacing.pageHorizontal)
                    .padding(bottom = spacing.cardGap),
                horizontalArrangement = Arrangement.spacedBy(spacing.cardGap),
                verticalAlignment = Alignment.Top,
            ) {
                rowScenarios.forEach { scenario ->
                    ScenarioCard(
                        scenario = scenario,
                        modifier = Modifier.weight(1f),
                        onClick = { onAction(AssistantAction.ApplyScenario(scenario)) },
                    )
                }
                if (rowScenarios.size == 1) {
                    Spacer(Modifier.weight(1f))
                }
            }
        }
    }
}

@Composable
private fun ScenarioCard(
    scenario: AssistantScenario,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val colorScheme = GsTheme.colorScheme
    Column(
        modifier = modifier
            .gsSpringPress(enabled = true, inScrollable = true)
            .gsClip(GsTheme.shapes.card)
            .gsBackground(colorScheme.surfaceContainer, GsTheme.shapes.card)
            .gsSpotlight(enabled = true, inScrollable = true, preset = SpotlightPreset.OpaqueMedium2)
            .clickable(onClick = onClick)
            .padding(GsTheme.spacing.cardInner),
    ) {
        GsText(
            text = scenario.title,
            style = GsTheme.emphasized(GsTheme.textStyles.main, FontWeight.Medium),
            color = colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Spacer(Modifier.height(GsTheme.spacing.xxs))
        GsText(
            text = scenario.description,
            modifier = Modifier.height(with(LocalDensity.current) { 20.sp.toDp() * 2 }),
            style = GsTheme.textStyles.body2.copy(lineHeight = 20.sp),
            color = colorScheme.onSurfaceVariantSummary,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun UserMessageBubble(
    message: AiChatMessage,
    canMutate: Boolean = true,
    onEdit: (() -> Unit)? = null,
    onDelete: (() -> Unit)? = null,
) {
    val colorScheme = GsTheme.colorScheme
    val shapes = GsTheme.shapes
    val spacing = GsTheme.spacing
    val copyText = rememberGsCopyText("UserMessage")
    var copied by remember(message.id) { mutableStateOf(false) }
    var showActions by remember(message.id) { mutableStateOf(false) }

    LaunchedEffect(copied) {
        if (copied) {
            delay(1_500L)
            copied = false
        }
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = spacing.pageHorizontal)
            .padding(bottom = spacing.cardGap),
        horizontalArrangement = Arrangement.End,
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(0.86f),
            horizontalAlignment = Alignment.End,
        ) {
            if (message.contextLabels.isNotEmpty()) {
                FlowRow(
                    modifier = Modifier.fillMaxWidth().padding(bottom = spacing.xxs + 2.dp),
                    horizontalArrangement = Arrangement.spacedBy(spacing.xs, Alignment.End),
                    verticalArrangement = Arrangement.spacedBy(spacing.xs),
                ) {
                    message.contextLabels.forEach { label ->
                        LabelPill(
                            text = label,
                            container = colorScheme.surfaceContainerHigh,
                            content = colorScheme.onSurfaceContainer,
                        )
                    }
                }
            }
            Box(
                modifier = Modifier
                    .gsClip(shapes.cardInner)
                    .gsBackground(colorScheme.primaryContainer, shapes.cardInner)
                    .clickable { showActions = !showActions }
                    .padding(horizontal = spacing.md, vertical = spacing.sm),
            ) {
                GsText(
                    text = message.content,
                    style = chatBodyTextStyle(),
                    color = colorScheme.onPrimaryContainer,
                )
            }
            if (showActions) {
                Row(
                    modifier = Modifier.padding(top = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    UserActionChip(
                        label = if (copied) "已复制" else "复制",
                        onClick = {
                            copyText(message.content)
                            copied = true
                        },
                    )
                    if (canMutate && onEdit != null) {
                        UserActionChip(
                            label = "编辑重发",
                            onClick = {
                                showActions = false
                                onEdit()
                            },
                        )
                    }
                    if (canMutate && onDelete != null) {
                        UserActionChip(
                            label = "删除",
                            danger = true,
                            onClick = {
                                showActions = false
                                onDelete()
                            },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun UserActionChip(
    label: String,
    danger: Boolean = false,
    onClick: () -> Unit,
) {
    val colorScheme = GsTheme.colorScheme
    Box(
        modifier = Modifier
            .heightIn(min = 34.dp)
            .gsSpringPress(enabled = true, inScrollable = true)
            .gsClip(GsTheme.shapes.tag)
            .gsBackground(colorScheme.surfaceContainerHigh, GsTheme.shapes.tag)
            .gsSpotlight(enabled = true, inScrollable = true, preset = SpotlightPreset.OpaqueSmall2)
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 4.dp),
        contentAlignment = Alignment.Center,
    ) {
        GsText(
            text = label,
            style = GsTheme.textStyles.footnote2,
            color = if (danger) colorScheme.error else colorScheme.onSurfaceVariantSummary,
            maxLines = 1,
        )
    }
}

@Composable
internal fun AssistantMessageCard(
    message: AiChatMessage,
    surfacesById: Map<String, GenUiSurfaceRecord> = emptyMap(),
    pinnedSourceIds: Set<String> = emptySet(),
    wikiCharacters: List<WikiCharacter>,
    wikiWeapons: List<WikiWeapon> = emptyList(),
    savedTeamKeys: Set<String>,
    genUiActionDispatcher: GenUiActionDispatcher? = null,
    onSaveTeam: (AiTeamSuggestion) -> Unit,
    onPinSurface: (title: String, category: String, surface: GenUiSurfaceRecord) -> Unit = { _, _, _ -> },
    onPersistSurfaceState: (String, JsonObject, Long, Long) -> Unit = { _, _, _, _ -> },
    onRegenerate: (() -> Unit)?,
    onOpenCharacterDetail: (String) -> Unit,
    onOpenWeaponDetail: (Int) -> Unit = {},
    followUpSuggestions: List<String> = emptyList(),
    onSendFollowUp: (String) -> Unit = {},
    showContinueButton: Boolean = false,
    onContinueGeneration: () -> Unit = {},
) {
    val colorScheme = GsTheme.colorScheme
    val spacing = GsTheme.spacing
    val copyText = rememberGsCopyText("AssistantMessage")
    var copied by remember(message.id) { mutableStateOf(false) }
    var showTokenDetail by remember(message.id) { mutableStateOf(false) }

    LaunchedEffect(copied) {
        if (copied) {
            delay(1_800L)
            copied = false
        }
    }

    val wikiIndex = remember(wikiCharacters, wikiWeapons) {
        GenUiWikiIndex(characters = wikiCharacters, weapons = wikiWeapons)
    }
    val (resolvedBlocks, resolvedSurfaces) = remember(message, surfacesById, wikiIndex) {
        AiMessageBlockMigrator.resolveBlocksAndSurfaces(message, surfacesById, wikiIndex)
    }
    val effectiveDispatcher = remember(genUiActionDispatcher, onOpenCharacterDetail, onSaveTeam) {
        genUiActionDispatcher ?: FallbackPreviewGenUiDispatcher(onOpenCharacterDetail)
    }
    val completedWriteKeys = remember(savedTeamKeys) {
        savedTeamKeys.map { "write.save_team:$it" }.toSet()
    }
    val mergedReasoning = remember(resolvedBlocks) {
        resolvedBlocks
            .filterIsInstance<AiContentBlock.Reasoning>()
            .map { it.text.trim() }
            .filter { it.isNotEmpty() }
            .joinToString("\n\n")
    }
    val visibleBlocks = remember(resolvedBlocks) {
        resolvedBlocks.filterNot {
            it is AiContentBlock.ToolCall ||
                it is AiContentBlock.ToolResult ||
                it is AiContentBlock.Reasoning
        }
    }

    val fallbackEstimatedCompletion = remember(message.content, message.totalTokens, message.completionTokens) {
        if (message.totalTokens == null && message.completionTokens == null) {
            AiTokenMeter.estimateTokens(message.content)
        } else {
            null
        }
    }
    val effectiveTotal = message.totalTokens ?: fallbackEstimatedCompletion
    val effectiveCompletion = message.completionTokens ?: fallbackEstimatedCompletion
    val effectiveEstimated = if (message.totalTokens == null && message.completionTokens == null) {
        true
    } else {
        message.isUsageEstimated
    }
    val compactUsage = remember(
        effectiveTotal,
        effectiveCompletion,
        effectiveEstimated,
        message.tokensPerSecond,
    ) {
        AiTokenMeter.formatCompactSummary(
            totalTokens = effectiveTotal,
            completionTokens = effectiveCompletion,
            isEstimated = effectiveEstimated,
            tokensPerSecond = message.tokensPerSecond,
        )
    }
    val detailedUsage = remember(
        message.promptTokens,
        effectiveCompletion,
        effectiveTotal,
        effectiveEstimated,
        message.tokensPerSecond,
    ) {
        AiTokenMeter.formatDetailedBreakdown(
            promptTokens = message.promptTokens,
            completionTokens = effectiveCompletion,
            totalTokens = effectiveTotal,
            isEstimated = effectiveEstimated,
            tokensPerSecond = message.tokensPerSecond,
        )
    }

    GsCard(insideMargin = PaddingValues(14.dp)) {
        if (mergedReasoning.isNotEmpty()) {
            CollapsibleReasoningSection(
                reasoning = mergedReasoning,
                isThinking = false,
                stateKey = "${message.id}_reasoning",
                defaultExpanded = false,
            )
            Spacer(Modifier.height(spacing.sm))
        }
        if (message.toolTraces.isNotEmpty()) {
            CollapsibleToolSteps(traces = message.toolTraces, stateKey = message.id)
            Spacer(Modifier.height(spacing.sm))
        }
        if (visibleBlocks.isNotEmpty()) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(spacing.sm),
            ) {
                visibleBlocks.forEach { block ->
                    when (block) {
                        is AiContentBlock.Markdown -> {
                            if (block.text.isNotBlank()) {
                                RichMarkdownContent(
                                    markdown = block.text,
                                    isStreaming = false,
                                    wikiCharacters = wikiCharacters,
                                    wikiWeapons = wikiWeapons,
                                    onOpenCharacterDetail = onOpenCharacterDetail,
                                    onOpenWeaponDetail = onOpenWeaponDetail,
                                )
                            }
                        }
                        is AiContentBlock.Reasoning -> {
                            if (block.text.isNotBlank()) {
                                GsText(
                                    text = block.text,
                                    style = GsTheme.textStyles.footnote1,
                                    color = colorScheme.onSurfaceVariantSummary,
                                )
                            }
                        }
                        is AiContentBlock.ToolCall,
                        is AiContentBlock.ToolResult -> Unit
                        is AiContentBlock.SurfaceRef -> {
                            val surfaceRecord = resolvedSurfaces[block.surfaceId]
                            if (surfaceRecord != null) {
                                val isPinned = surfaceRecord.surfaceId in pinnedSourceIds
                                Column(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalArrangement = Arrangement.spacedBy(4.dp),
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.End,
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .gsClip(GsTheme.shapes.tag)
                                                .clickable(enabled = !isPinned, role = Role.Button) {
                                                    onPinSurface(
                                                        inferDefaultToolTitle(surfaceRecord),
                                                        inferDefaultToolCategory(surfaceRecord),
                                                        surfaceRecord,
                                                    )
                                                }
                                                .heightIn(min = 40.dp)
                                                .padding(horizontal = 10.dp),
                                            contentAlignment = Alignment.Center,
                                        ) {
                                            GsText(
                                                text = if (isPinned) "已钉选" else "☆ 钉选",
                                                style = GsTheme.textStyles.footnote1,
                                                color = if (isPinned) colorScheme.onSurfaceVariantSummary else colorScheme.primary,
                                            )
                                        }
                                    }
                                    GenUiSurfaceHost(
                                        surface = surfaceRecord,
                                        wikiIndex = wikiIndex,
                                        actionDispatcher = effectiveDispatcher,
                                        completedActionKeys = completedWriteKeys,
                                        onPersistUserState = onPersistSurfaceState,
                                    )
                                }
                            }
                        }
                        is AiContentBlock.ArtifactRef -> {
                            GsText(
                                text = "交互视图：${block.title}",
                                style = GsTheme.textStyles.footnote1,
                                color = colorScheme.primary,
                            )
                        }
                    }
                }
            }
        }
        Spacer(Modifier.height(spacing.sm))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            MessageFooterIconAction(
                symbol = if (copied) GsIcons.Check else GsIcons.Copy,
                contentDescription = if (copied) "已复制" else "复制回复",
                tint = if (copied) colorScheme.primary else colorScheme.onSurfaceVariantSummary,
                onClick = {
                    copyText(message.content)
                    copied = true
                },
            )
            if (onRegenerate != null) {
                MessageFooterIconAction(
                    symbol = GsIcons.Refresh,
                    contentDescription = "重新生成",
                    tint = colorScheme.onSurfaceVariantSummary,
                    onClick = onRegenerate,
                )
            }
            Spacer(Modifier.weight(1f))
            if (compactUsage.isNotEmpty()) {
                GsText(
                    text = compactUsage,
                    modifier = Modifier
                        .gsClip(GsTheme.shapes.tag)
                        .clickable { showTokenDetail = !showTokenDetail }
                        .padding(horizontal = 8.dp, vertical = 5.dp),
                    style = GsTheme.textStyles.footnote2.copy(
                        fontFeatureSettings = "tnum",
                    ),
                    color = colorScheme.onSurfaceVariantSummary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (showTokenDetail && detailedUsage.isNotEmpty()) {
            Spacer(Modifier.height(2.dp))
            GsText(
                text = detailedUsage,
                modifier = Modifier.fillMaxWidth(),
                style = GsTheme.textStyles.footnote2.copy(
                    fontFeatureSettings = "tnum",
                ),
                color = colorScheme.onSurfaceVariantSummary,
                textAlign = TextAlign.End,
            )
        }
        if (showContinueButton || followUpSuggestions.isNotEmpty()) {
            Spacer(Modifier.height(spacing.sm))
            @OptIn(ExperimentalLayoutApi::class)
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (showContinueButton) {
                    GsChip(
                        label = "继续生成 ›",
                        selected = true,
                        onClick = onContinueGeneration,
                    )
                }
                followUpSuggestions.forEach { prompt ->
                    GsChip(
                        label = prompt,
                        selected = false,
                        onClick = { onSendFollowUp(prompt) },
                    )
                }
            }
        }
    }
}

@Composable
private fun MessageFooterIconAction(
    symbol: ImageVector,
    contentDescription: String,
    tint: Color,
    onClick: () -> Unit,
) {
    Box(
        modifier = Modifier
            .size(44.dp)
            .gsSpringPress(enabled = true, inScrollable = true)
            .gsClip(10.dp)
            .gsSpotlight(enabled = true, inScrollable = true, preset = SpotlightPreset.OpaqueSmall2)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = symbol,
            contentDescription = contentDescription,
            modifier = Modifier.size(18.dp),
            tint = tint,
        )
    }
}

@Composable
internal fun StreamingMessageCard(
    content: String,
    reasoning: String = "",
    traces: List<AiToolCallTrace>,
    streamingSurfaces: List<GenUiSurfaceRecord> = emptyList(),
    completionTokens: Int,
    tokensPerSecond: Float?,
    wikiCharacters: List<WikiCharacter>,
    wikiWeapons: List<WikiWeapon> = emptyList(),
    savedTeamKeys: Set<String>,
    genUiActionDispatcher: GenUiActionDispatcher? = null,
    onSaveTeam: (AiTeamSuggestion) -> Unit,
    onOpenCharacterDetail: (String) -> Unit,
) {
    val spacing = GsTheme.spacing
    val colorScheme = GsTheme.colorScheme
    val wikiIndex = remember(wikiCharacters, wikiWeapons) {
        GenUiWikiIndex(characters = wikiCharacters, weapons = wikiWeapons)
    }
    val mdExtracted = remember(content, wikiIndex) {
        GenUiMarkdownExtractor.extract(
            content = content,
            messageId = "streaming",
            wikiIndex = wikiIndex,
            isStreaming = true,
        )
    }
    val effectiveDispatcher = remember(genUiActionDispatcher, onOpenCharacterDetail) {
        genUiActionDispatcher ?: FallbackPreviewGenUiDispatcher(onOpenCharacterDetail)
    }
    val liveMetrics = remember(completionTokens, tokensPerSecond) {
        AiTokenMeter.formatCompactSummary(
            totalTokens = null,
            completionTokens = completionTokens.takeIf { it > 0 },
            isEstimated = true,
            tokensPerSecond = tokensPerSecond,
        )
    }
    val hasAnswerContent = mdExtracted.blocks.isNotEmpty() ||
        mdExtracted.hasPendingStreamingSurface ||
        streamingSurfaces.isNotEmpty()
    val hasReasoning = reasoning.isNotBlank()

    GsCard(insideMargin = PaddingValues(14.dp)) {
        if (hasReasoning) {
            CollapsibleReasoningSection(
                reasoning = reasoning,
                isThinking = !hasAnswerContent,
                stateKey = "streaming_reasoning",
                defaultExpanded = true,
            )
            if (traces.isNotEmpty() || hasAnswerContent) {
                Spacer(Modifier.height(spacing.sm))
            }
        }
        if (traces.isNotEmpty()) {
            CollapsibleToolSteps(traces = traces, stateKey = "streaming")
            if (hasAnswerContent || !hasReasoning) {
                Spacer(Modifier.height(spacing.sm))
            }
        }
        if (streamingSurfaces.isNotEmpty()) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(spacing.sm),
            ) {
                streamingSurfaces.forEach { surfaceRecord ->
                    GenUiSurfaceHost(
                        surface = surfaceRecord,
                        wikiIndex = wikiIndex,
                        actionDispatcher = effectiveDispatcher,
                    )
                }
            }
            Spacer(Modifier.height(spacing.sm))
        }
        if (!hasAnswerContent) {
            if (!hasReasoning) {
                ThinkingStatusBanner(
                    text = if (traces.any { it.isRunning }) "正在执行本地工具…" else "思考中…",
                )
            }
        } else {
            val mdSurfacesById = remember(mdExtracted.surfaces) {
                mdExtracted.surfaces.associateBy { it.surfaceId }
            }
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(spacing.sm),
            ) {
                mdExtracted.blocks.forEach { block ->
                    when (block) {
                        is AiContentBlock.Markdown -> if (block.text.isNotBlank()) {
                            RichMarkdownContent(markdown = block.text, isStreaming = true)
                        }
                        is AiContentBlock.SurfaceRef -> {
                            mdSurfacesById[block.surfaceId]?.let { surfaceRecord ->
                                GenUiSurfaceHost(
                                    surface = surfaceRecord,
                                    wikiIndex = wikiIndex,
                                    actionDispatcher = effectiveDispatcher,
                                )
                            }
                        }
                        else -> Unit
                    }
                }
                if (mdExtracted.hasPendingStreamingSurface) {
                    GenUiSurfaceLoadingSkeleton()
                }
            }
        }
        if (liveMetrics.isNotEmpty() && (hasAnswerContent || hasReasoning)) {
            Spacer(Modifier.height(spacing.sm))
            GsText(
                text = "生成中 · $liveMetrics",
                modifier = Modifier.fillMaxWidth(),
                style = GsTheme.textStyles.footnote2.copy(
                    fontFeatureSettings = "tnum",
                ),
                color = colorScheme.onSurfaceVariantSummary,
                textAlign = TextAlign.End,
                maxLines = 1,
            )
        }
    }
}

private class FallbackPreviewGenUiDispatcher(
    private val onOpenCharacterDetail: (String) -> Unit,
) : GenUiActionDispatcher {
    override suspend fun dispatchVerified(
        action: GenUiClientAction,
        confirmedByUser: Boolean,
    ): GenUiActionOutcome {
        if (action.name == "nav.character") {
            val id = (action.context["characterId"] as? JsonPrimitive)?.contentOrNull.orEmpty()
            if (id.isNotBlank()) onOpenCharacterDetail(id)
        }
        return GenUiActionOutcome(ok = true)
    }
}

@Composable
private fun AssistantSegments(
    segments: List<AiMessageSegment>,
    isStreaming: Boolean,
    savedTeamKeys: Set<String>,
    onSaveTeam: (AiTeamSuggestion) -> Unit,
    onOpenCharacterDetail: (String) -> Unit,
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(GsTheme.spacing.sm),
    ) {
        segments.forEach { segment ->
            when (segment) {
                is AiMessageSegment.Text -> {
                    if (segment.markdown.isNotBlank()) {
                        RichMarkdownContent(
                            markdown = segment.markdown,
                            isStreaming = isStreaming,
                        )
                    }
                }

                AiMessageSegment.TeamCardLoading -> TeamCardLoadingPlaceholder()

                is AiMessageSegment.TeamCard -> {
                    val suggestion = segment.suggestion
                    val key = remember(suggestion.title, suggestion.members) {
                        teamPlanKey(suggestion.title, suggestion.members.map { it.name })
                    }
                    TeamSuggestionSection(
                        suggestion = suggestion,
                        saved = key in savedTeamKeys,
                        onSave = { onSaveTeam(suggestion) },
                        onOpenCharacterDetail = onOpenCharacterDetail,
                    )
                }
            }
        }
    }
}

@Composable
private fun TeamCardLoadingPlaceholder() {
    val colorScheme = GsTheme.colorScheme
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .gsBackground(colorScheme.surfaceContainerHigh, GsTheme.shapes.cardInner)
            .padding(GsTheme.spacing.md),
    ) {
        GsText(
            text = "正在生成配队方案卡片…",
            style = GsTheme.textStyles.body2,
            color = colorScheme.onSurfaceVariantSummary,
        )
        Spacer(Modifier.height(GsTheme.spacing.sm))
        GsInfiniteProgressIndicator(Modifier.fillMaxWidth())
    }
}

@Composable
private fun TeamSuggestionSection(
    suggestion: AiTeamSuggestion,
    saved: Boolean,
    onSave: () -> Unit,
    onOpenCharacterDetail: (String) -> Unit,
) {
    val colorScheme = GsTheme.colorScheme
    val spacing = GsTheme.spacing
    val shapes = GsTheme.shapes

    Column(modifier = Modifier.fillMaxWidth()) {
        GsText(
            text = suggestion.title,
            style = GsTheme.emphasized(GsTheme.textStyles.main, FontWeight.Medium),
            color = colorScheme.onSurface,
        )
        if (suggestion.subtitle.isNotBlank()) {
            Spacer(Modifier.height(spacing.xxs))
            GsText(
                text = suggestion.subtitle,
                style = GsTheme.textStyles.body2,
                color = colorScheme.onSurfaceVariantSummary,
            )
        }
        if (suggestion.tags.isNotEmpty()) {
            Spacer(Modifier.height(spacing.sm))
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                suggestion.tags.take(3).forEach { tag ->
                    LabelPill(
                        text = tag,
                        container = colorScheme.surfaceContainerHigh,
                        content = colorScheme.onSurfaceContainer,
                    )
                }
            }
        }
        if (suggestion.hasUnverifiedMembers) {
            Spacer(Modifier.height(spacing.sm))
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .gsBackground(colorScheme.primaryContainer, shapes.tag)
                    .padding(horizontal = spacing.sm, vertical = spacing.xs),
            ) {
                GsText(
                    text = "含图鉴未识别角色，请以游戏实际为准",
                    style = GsTheme.textStyles.footnote2,
                    color = colorScheme.onPrimaryContainer,
                )
            }
        }

        Spacer(Modifier.height(spacing.md))
        TeamMemberSlots(
            members = suggestion.members,
            onOpenCharacterDetail = onOpenCharacterDetail,
        )

        val memberLines = suggestion.members.mapNotNull { memberSummaryLine(it) }
        if (memberLines.isNotEmpty()) {
            Spacer(Modifier.height(spacing.sm))
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                memberLines.forEach { line ->
                    GsText(
                        text = line,
                        style = GsTheme.textStyles.footnote2,
                        color = colorScheme.onSurfaceVariantSummary,
                    )
                }
            }
        }

        if (suggestion.rotation.isNotBlank()) {
            Spacer(Modifier.height(spacing.sm))
            GsText(
                text = "输出手法",
                style = GsTheme.emphasized(GsTheme.textStyles.footnote1, FontWeight.Medium),
                color = colorScheme.onSurface,
            )
            Spacer(Modifier.height(2.dp))
            GsText(
                text = suggestion.rotation,
                style = GsTheme.textStyles.footnote2,
                color = colorScheme.onSurfaceVariantSummary,
            )
        }

        if (suggestion.substitutes.isNotBlank()) {
            Spacer(Modifier.height(spacing.sm))
            GsText(
                text = "替代方案",
                style = GsTheme.emphasized(GsTheme.textStyles.footnote1, FontWeight.Medium),
                color = colorScheme.onSurface,
            )
            Spacer(Modifier.height(2.dp))
            GsText(
                text = suggestion.substitutes,
                style = GsTheme.textStyles.footnote2,
                color = colorScheme.onSurfaceVariantSummary,
            )
        }

        Spacer(Modifier.height(spacing.md))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.End),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            GsTextButton(
                text = if (saved) "已收藏" else "收藏配队",
                onClick = { if (!saved) onSave() },
                primary = !saved,
            )
        }
    }
}

@Composable
private fun TeamMemberSlots(
    members: List<AiTeamMemberSuggestion>,
    onOpenCharacterDetail: (String) -> Unit,
) {
    val colorScheme = GsTheme.colorScheme
    val spacing = GsTheme.spacing
    val shapes = GsTheme.shapes
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(spacing.sm),
        verticalAlignment = Alignment.Top,
    ) {
        for (index in 0 until 4) {
            val member = members.getOrNull(index)
            Column(
                modifier = Modifier.weight(1f),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                if (member != null) {
                    TeamMemberSlot(
                        member = member,
                        onOpenCharacterDetail = onOpenCharacterDetail,
                    )
                } else {
                    Box(
                        modifier = Modifier
                            .size(GsAvatarSize.Medium.size)
                            .gsBorder(
                                width = 1.dp,
                                color = colorScheme.outline,
                                cornerRadius = shapes.avatarMedium,
                            ),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = GsIcons.Add,
                            contentDescription = "空槽位",
                            modifier = Modifier.size(20.dp),
                        )
                    }
                    Spacer(Modifier.height(spacing.xs))
                    GsText(
                        text = "空位",
                        style = GsTheme.textStyles.footnote2,
                        color = colorScheme.onSurfaceVariantSummary,
                        maxLines = 1,
                    )
                }
            }
        }
    }
}

@Composable
private fun TeamMemberSlot(
    member: AiTeamMemberSuggestion,
    onOpenCharacterDetail: (String) -> Unit,
) {
    val colorScheme = GsTheme.colorScheme
    val spacing = GsTheme.spacing
    val verifiedCharacterId = member.verifiedCharacterId
    val clickableId = if (member.isVerified && verifiedCharacterId != null) verifiedCharacterId else null

    GsAvatar(
        name = member.name,
        rarity = member.rarity,
        element = member.element,
        size = GsAvatarSize.Medium,
        badgeText = if (member.isVerified) null else "未识别",
        image = if (member.isVerified) {
            {
                GsNetworkImage(
                    icon = member.icon,
                    contentDescription = member.name,
                    modifier = Modifier.matchParentSize(),
                    fallback = {
                        GsText(
                            text = member.name.take(1),
                            style = GsTheme.emphasized(GsTheme.textStyles.title3, FontWeight.SemiBold),
                            color = GsTheme.colors.onRarity,
                            maxLines = 1,
                        )
                    },
                )
            }
        } else {
            null
        },
        onClick = clickableId?.let { id -> { onOpenCharacterDetail(id) } },
    )
    Spacer(Modifier.height(spacing.xs))
    GsText(
        text = member.name,
        modifier = Modifier.fillMaxWidth(),
        style = GsTheme.textStyles.footnote1,
        color = colorScheme.onSurface,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        textAlign = TextAlign.Center,
    )
    if (member.roleLabel.isNotBlank()) {
        GsText(
            text = member.roleLabel,
            modifier = Modifier.fillMaxWidth(),
            style = GsTheme.textStyles.footnote2,
            color = colorScheme.onSurfaceVariantSummary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun ThinkingStatusBanner(
    text: String,
) {
    val colorScheme = GsTheme.colorScheme
    val spacing = GsTheme.spacing

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .gsClip(GsTheme.shapes.cardInner)
            .gsBackground(colorScheme.surfaceContainer, GsTheme.shapes.cardInner)
            .padding(horizontal = spacing.sm + 2.dp, vertical = spacing.sm),
    ) {
        GsText(
            text = text,
            style = GsTheme.textStyles.footnote1,
            color = colorScheme.onSurfaceVariantSummary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Spacer(Modifier.height(spacing.xs))
        GsInfiniteProgressIndicator(Modifier.fillMaxWidth())
    }
}

@Composable
private fun StepDetails(expanded: Boolean, content: @Composable () -> Unit) {
    val duration = if (GsTheme.effects.animationsEnabled) 180 else 0
    AnimatedVisibility(
        visible = expanded,
        enter = expandVertically(tween(duration), expandFrom = Alignment.Top),
        exit = shrinkVertically(tween(duration), shrinkTowards = Alignment.Top),
    ) {
        Column(modifier = Modifier.padding(bottom = GsTheme.spacing.sm)) { content() }
    }
}

@Composable
private fun CollapsibleReasoningSection(
    reasoning: String,
    isThinking: Boolean,
    stateKey: String,
    defaultExpanded: Boolean = false,
) {
    val colorScheme = GsTheme.colorScheme
    val spacing = GsTheme.spacing
    var expanded by rememberSaveable(stateKey) { mutableStateOf(defaultExpanded) }
    var userToggled by remember(stateKey) { mutableStateOf(false) }

    // Automatically collapse streaming chain-of-thought once main answer starts, unless user toggled manually.
    LaunchedEffect(isThinking) {
        if (!isThinking && defaultExpanded && !userToggled) {
            expanded = false
        }
    }

    val headerText = if (isThinking) "思考中…" else "思考过程"

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .gsClip(GsTheme.shapes.cardInner)
            .gsBackground(colorScheme.surfaceContainer, GsTheme.shapes.cardInner)
            .padding(horizontal = spacing.sm + 2.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable {
                    userToggled = true
                    expanded = !expanded
                }
                .heightIn(min = 40.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            GsText(
                text = headerText,
                modifier = Modifier.weight(1f),
                style = GsTheme.textStyles.footnote1,
                color = if (isThinking) colorScheme.primary else colorScheme.onSurfaceVariantSummary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.size(spacing.sm))
            GsText(
                text = if (expanded) "收起" else "展开",
                style = GsTheme.textStyles.footnote2,
                color = colorScheme.onSurfaceVariantSummary,
                maxLines = 1,
            )
        }
        StepDetails(expanded) {
            Spacer(Modifier.height(spacing.xs))
            if (isThinking) {
                val scrollState = rememberScrollState()
                LaunchedEffect(reasoning.length) {
                    scrollState.scrollTo(scrollState.maxValue)
                }
                SelectionContainer {
                    GsText(
                        text = reasoning.trim(),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 180.dp)
                            .verticalScroll(scrollState),
                        style = GsTheme.textStyles.footnote1.copy(lineHeight = 19.sp),
                        color = colorScheme.onSurfaceVariantSummary,
                    )
                }
            } else {
                SelectionContainer {
                    GsText(
                        text = reasoning.trim(),
                        modifier = Modifier.fillMaxWidth(),
                        style = GsTheme.textStyles.footnote1.copy(lineHeight = 19.sp),
                        color = colorScheme.onSurfaceVariantSummary,
                    )
                }
            }
        }
        if (isThinking) {
            GsInfiniteProgressIndicator(Modifier.fillMaxWidth())
        }
    }
}

@Composable
private fun CollapsibleToolSteps(
    traces: List<AiToolCallTrace>,
    stateKey: String,
) {
    val colorScheme = GsTheme.colorScheme
    val spacing = GsTheme.spacing
    var expanded by rememberSaveable(stateKey) { mutableStateOf(false) }
    val summary = remember(traces) { toolStepsSummary(traces) }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .gsClip(GsTheme.shapes.cardInner)
            .gsBackground(colorScheme.surfaceContainer, GsTheme.shapes.cardInner)
            .padding(horizontal = spacing.sm + 2.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable { expanded = !expanded }
                .heightIn(min = 40.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            GsText(
                text = summary,
                modifier = Modifier.weight(1f),
                style = GsTheme.textStyles.footnote1,
                color = colorScheme.primary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.size(spacing.sm))
            GsText(
                text = if (expanded) "收起" else "展开",
                style = GsTheme.textStyles.footnote2,
                color = colorScheme.onSurfaceVariantSummary,
                maxLines = 1,
            )
        }
        StepDetails(expanded) {
            Spacer(Modifier.height(spacing.sm))
            traces.forEachIndexed { index, trace ->
                if (index > 0) Spacer(Modifier.height(spacing.sm))
                val isPtc = trace.toolName == "run_script"
                var showScript by remember(trace.id) { mutableStateOf(false) }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    GsText(
                        text = trace.displayTitle.ifBlank { trace.toolName },
                        modifier = Modifier.weight(1f),
                        style = GsTheme.emphasized(GsTheme.textStyles.footnote1, FontWeight.Medium),
                        color = if (trace.isError) colorScheme.error else colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (isPtc && trace.argumentsSummary.isNotBlank()) {
                        Spacer(Modifier.size(spacing.xs))
                        GsText(
                            text = if (showScript) "隐藏脚本" else "查看脚本",
                            modifier = Modifier
                                .gsClip(GsTheme.shapes.tag)
                                .clickable { showScript = !showScript }
                                .padding(horizontal = 6.dp, vertical = 2.dp),
                            style = GsTheme.textStyles.footnote2,
                            color = colorScheme.primary,
                            maxLines = 1,
                        )
                    }
                }
                GsText(
                    text = when {
                        trace.isRunning -> if (isPtc) "正在 QuickJS 沙盒中执行…" else "正在调用…"
                        trace.isError && trace.resultSummary.isBlank() -> "调用失败"
                        trace.resultSummary.isNotBlank() -> trace.resultSummary
                        else -> "已完成"
                    },
                    style = GsTheme.textStyles.footnote2,
                    color = if (trace.isError) colorScheme.error else colorScheme.onSurfaceVariantSummary,
                    maxLines = 4,
                    overflow = TextOverflow.Ellipsis,
                )
                if (isPtc && showScript && trace.argumentsSummary.isNotBlank()) {
                    Spacer(Modifier.height(spacing.xs))
                    RichCodeBlockCard(
                        language = "js",
                        code = trace.argumentsSummary,
                    )
                }
            }
        }
    }
}

@Composable
internal fun AssistantErrorCard(
    message: String,
    onDismiss: () -> Unit,
) {
    val colorScheme = GsTheme.colorScheme
    val spacing = GsTheme.spacing
    val copyText = rememberGsCopyText("AssistantError")
    var copied by remember(message) { mutableStateOf(false) }

    GsCard {
        SelectionContainer {
            GsText(
                text = message,
                modifier = Modifier.fillMaxWidth(),
                style = GsTheme.textStyles.body2,
                color = colorScheme.error,
            )
        }
        Spacer(Modifier.height(spacing.sm))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.End),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            GsTextButton(
                text = if (copied) "已复制" else "复制错误",
                onClick = {
                    copyText(message)
                    copied = true
                },
                minHeight = 34.dp,
                insideMargin = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
            )
            GsTextButton(
                text = "关闭",
                onClick = onDismiss,
                minHeight = 34.dp,
                insideMargin = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                primary = true,
            )
        }
    }
}

@Composable
internal fun AssistantInputBar(
    state: AssistantUiState,
    onAction: (AssistantAction) -> Unit,
    backdrop: GsBackdrop,
    contentPadding: PaddingValues,
    modifier: Modifier = Modifier,
) {
    val colorScheme = GsTheme.colorScheme
    val spacing = GsTheme.spacing
    val controlHeight = with(LocalDensity.current) { maxOf(48.dp, 22.sp.toDp() + 24.dp) }
    val hasInput = state.input.isNotBlank()
    val actionCorner = 24.dp
    val glassShape = CouiShape(actionCorner)
    val inputTextStyle = GsTheme.textStyles.body1.copy(
        fontSize = 15.sp,
        lineHeight = 22.sp,
        color = colorScheme.onSurface,
    )
    val imeBottom = WindowInsets.ime.asPaddingValues().calculateBottomPadding()
    val barBottom = contentPadding.calculateBottomPadding()
    val effectiveBottomPadding = maxOf(imeBottom, (barBottom - 4.dp).coerceAtLeast(0.dp))
    val fadeScrim = Brush.verticalGradient(
        0.0f to Color.Transparent,
        0.35f to colorScheme.background.copy(alpha = 0.80f),
        1.0f to colorScheme.background.copy(alpha = 0.96f),
    )
    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(fadeScrim)
            .padding(top = 10.dp, bottom = effectiveBottomPadding),
    ) {
        if (state.editingMessageId != null) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = spacing.pageHorizontal)
                    .padding(bottom = 6.dp)
                    .gsBackground(colorScheme.primaryContainer, GsTheme.shapes.tag)
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                GsText(
                    text = "正在编辑历史消息 · 发送后将从此轮重新生成",
                    style = GsTheme.textStyles.footnote2,
                    color = colorScheme.onPrimaryContainer,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                GsText(
                    text = "取消",
                    modifier = Modifier
                        .gsClip(GsTheme.shapes.tag)
                        .clickable { onAction(AssistantAction.CancelEditMessage) }
                        .padding(horizontal = 8.dp, vertical = 2.dp),
                    style = GsTheme.emphasized(GsTheme.textStyles.footnote2, FontWeight.SemiBold),
                    color = colorScheme.primary,
                )
            }
        }
        if (state.selectedContextChips.isNotEmpty()) {
            AttachedContextChipRow(state = state, backdrop = backdrop, onAction = onAction)
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = spacing.pageHorizontal, vertical = spacing.sm),
            verticalAlignment = Alignment.Bottom,
            horizontalArrangement = Arrangement.spacedBy(spacing.sm),
        ) {
            val inputState = rememberTextFieldState(initialText = state.input)
            val latestInput by rememberUpdatedState(state.input)
            val latestOnAction by rememberUpdatedState(onAction)
            LaunchedEffect(inputState) {
                snapshotFlow { inputState.text.toString() }.collect { current ->
                    if (current != latestInput) {
                        latestOnAction(AssistantAction.UpdateInput(current))
                    }
                }
            }
            LaunchedEffect(state.input) {
                if (inputState.text.toString() != state.input) {
                    inputState.setTextAndPlaceCursorAtEnd(state.input)
                }
            }
            Box(
                modifier = Modifier
                    .weight(1f)
                    .gsSpringPress(enabled = true, inScrollable = false)
                    .gsFrostedSurface(backdrop, shape = glassShape, cornerRadius = actionCorner, withGlassRim = true),
                contentAlignment = Alignment.CenterStart,
            ) {
                BasicTextField(
                    state = inputState,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = controlHeight),
                    textStyle = inputTextStyle,
                    lineLimits = TextFieldLineLimits.MultiLine(minHeightInLines = 1, maxHeightInLines = 4),
                    cursorBrush = SolidColor(colorScheme.primary),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                    onKeyboardAction = {
                        if (!state.isStreaming && inputState.text.isNotBlank()) {
                            latestOnAction(AssistantAction.Send)
                        }
                    },
                    decorator = { innerTextField ->
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = controlHeight)
                                .padding(horizontal = 16.dp, vertical = 12.dp),
                            contentAlignment = Alignment.CenterStart,
                        ) {
                            if (inputState.text.isEmpty()) {
                                GsText(
                                    text = "问问配队、养成或机制…",
                                    style = inputTextStyle,
                                    color = colorScheme.onSurfaceVariantSummary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            innerTextField()
                        }
                    },
                )
            }
            val hasCustomQuickParams = state.generationOptions.detailedOutput ||
                state.generationOptions.reasoningEffort != com.mygenshin.core.model.AiReasoningEffort.DEFAULT
            GsButton(
                onClick = { onAction(AssistantAction.OpenQuickParamsSheet) },
                modifier = Modifier
                    .size(controlHeight)
                    .then(
                        if (hasCustomQuickParams) {
                            Modifier.border(
                                width = 1.25.dp,
                                color = colorScheme.primary.copy(alpha = 0.75f),
                                shape = glassShape,
                            )
                        } else {
                            Modifier
                        },
                    ),
                backdrop = backdrop,
                contentPadding = PaddingValues(0.dp),
            ) {
                Icon(
                    imageVector = GsIcons.Filter,
                    contentDescription = "快捷调整模型与参数",
                    tint = if (hasCustomQuickParams) colorScheme.primary else colorScheme.onSurface,
                    modifier = Modifier.size(19.dp),
                )
            }
            GsButton(
                onClick = {
                    if (state.isStreaming) {
                        onAction(AssistantAction.Stop)
                    } else {
                        onAction(AssistantAction.Send)
                    }
                },
                modifier = Modifier
                    .height(controlHeight)
                    .widthIn(min = 72.dp),
                enabled = state.isStreaming || hasInput,
                primary = state.isStreaming || hasInput,
                danger = state.isStreaming,
                backdrop = backdrop,
                contentPadding = PaddingValues(horizontal = 18.dp, vertical = 0.dp),
            ) {
                GsText(
                    text = if (state.isStreaming) "停止" else "发送",
                    style = GsTheme.emphasized(GsTheme.textStyles.button, FontWeight.SemiBold),
                    color = when {
                        state.isStreaming -> colorScheme.onPrimary
                        hasInput -> colorScheme.onPrimary
                        else -> colorScheme.onSurfaceVariantSummary
                    },
                    maxLines = 1,
                    softWrap = false,
                )
            }
        }
    }
}

@Composable
private fun AttachedContextChipRow(
    state: AssistantUiState,
    backdrop: GsBackdrop,
    onAction: (AssistantAction) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = GsTheme.spacing.pageHorizontal),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        state.selectedContextChips.forEach { chip ->
            ContextChipPill(
                label = "${chip.label} ×",
                selected = true,
                backdrop = backdrop,
                onClick = { onAction(AssistantAction.RemoveContextChip(chip)) },
            )
        }
    }
}

@Composable
private fun ContextChipPill(
    label: String,
    selected: Boolean,
    backdrop: GsBackdrop,
    onClick: () -> Unit,
) {
    val colorScheme = GsTheme.colorScheme
    val corner = GsTheme.shapes.chip
    val glassShape = CouiShape(corner)
    Box(
        modifier = Modifier
            .heightIn(min = 34.dp)
            .gsSpringPress(enabled = true, inScrollable = true)
            .then(
                if (selected) {
                    Modifier
                        .gsClip(corner)
                        .gsBackground(colorScheme.primary, corner)
                        .gsSpotlight(enabled = true, inScrollable = true, preset = SpotlightPreset.OpaqueSmall1)
                } else {
                    Modifier
                        .gsFrostedSurface(backdrop, shape = glassShape, cornerRadius = corner)
                        .border(
                            width = 0.75.dp,
                            color = colorScheme.outline.copy(alpha = 0.45f),
                            shape = glassShape,
                        )
                        .gsClip(corner)
                        .gsSpotlight(enabled = true, inScrollable = true, preset = SpotlightPreset.OpaqueSmall2)
                },
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 7.dp),
        contentAlignment = Alignment.Center,
    ) {
        GsText(
            text = label,
            style = GsTheme.textStyles.footnote1.copy(
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
            ),
            color = if (selected) colorScheme.onPrimary else colorScheme.onSurface,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun LabelPill(
    text: String,
    container: Color,
    content: Color,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .gsBackground(container, GsTheme.shapes.tag)
            .padding(horizontal = 8.dp, vertical = 2.dp),
        contentAlignment = Alignment.Center,
    ) {
        GsText(
            text = text,
            style = GsTheme.textStyles.footnote2,
            color = content,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
internal fun HistorySheet(
    state: AssistantUiState,
    onAction: (AssistantAction) -> Unit,
) {
    val spacing = GsTheme.spacing
    var pendingDelete by remember(state.showHistorySheet) { mutableStateOf<AiChatSession?>(null) }
    var renamingSession by remember(state.showHistorySheet) { mutableStateOf<AiChatSession?>(null) }
    var renameDraft by remember(renamingSession?.id) { mutableStateOf(renamingSession?.title.orEmpty()) }
    val displayedSessions = state.historySearchResults ?: state.sessions

    GsBottomSheet(
        show = state.showHistorySheet,
        title = "历史会话",
        onDismissRequest = { onAction(AssistantAction.DismissHistorySheet) },
        scrollableContent = false,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 540.dp)
                .navigationBarsPadding(),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = spacing.sm),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(spacing.sm),
            ) {
                GsText(
                    text = "共 ${state.sessions.size} 个会话",
                    modifier = Modifier.weight(1f),
                    style = GsTheme.textStyles.footnote1,
                    color = GsTheme.colorScheme.onSurfaceVariantSummary,
                )
                GsTextButton(
                    text = "新建对话",
                    onClick = { onAction(AssistantAction.NewConversation) },
                    minHeight = 40.dp,
                    insideMargin = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                    primary = true,
                )
            }
            if (state.sessions.size > 1 || state.historySearchQuery.isNotEmpty()) {
                GsTextField(
                    value = state.historySearchQuery,
                    onValueChange = { onAction(AssistantAction.UpdateHistorySearch(it)) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = spacing.sm),
                    insideMargin = DpSize(12.dp, 9.dp),
                    cornerRadius = 12.dp,
                    label = "搜索历史会话标题或内容…",
                    useLabelAsPlaceholder = true,
                    singleLine = true,
                )
            }
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f, fill = false)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(spacing.sm),
            ) {
                if (displayedSessions.isEmpty()) {
                    GsText(
                        text = if (state.historySearchQuery.isNotBlank()) {
                            "没有匹配「${state.historySearchQuery}」的会话"
                        } else {
                            "暂无历史会话，发送一条消息即可自动保存。"
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = spacing.lg),
                        style = GsTheme.textStyles.body2,
                        color = GsTheme.colorScheme.onSurfaceVariantSummary,
                        textAlign = TextAlign.Center,
                    )
                } else {
                    displayedSessions.forEach { session ->
                        HistorySessionRow(
                            session = session,
                            selected = session.id == state.currentSessionId,
                            onSelect = { onAction(AssistantAction.SelectSession(session.id)) },
                            onRename = {
                                renamingSession = session
                                renameDraft = session.title
                            },
                            onDelete = { pendingDelete = session },
                        )
                    }
                }
                Spacer(Modifier.height(spacing.md))
            }
        }
    }
    GsDialog(
        show = renamingSession != null,
        title = "重命名会话",
        onDismissRequest = { renamingSession = null },
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(spacing.md),
        ) {
            GsTextField(
                value = renameDraft,
                onValueChange = { renameDraft = it },
                modifier = Modifier.fillMaxWidth(),
                label = "输入会话名称",
                useLabelAsPlaceholder = true,
                singleLine = true,
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                GsTextButton(
                    text = "取消",
                    modifier = Modifier.weight(1f).heightIn(min = 44.dp),
                    onClick = { renamingSession = null },
                )
                GsTextButton(
                    text = "保存",
                    modifier = Modifier.weight(1f).heightIn(min = 44.dp),
                    enabled = renameDraft.isNotBlank(),
                    primary = true,
                    onClick = {
                        renamingSession?.let { onAction(AssistantAction.RenameSession(it.id, renameDraft)) }
                        renamingSession = null
                    },
                )
            }
        }
    }
    AssistantDeleteDialog(
        kind = "会话",
        name = pendingDelete?.title,
        onDismiss = { pendingDelete = null },
        onConfirm = {
            pendingDelete?.let { onAction(AssistantAction.DeleteSession(it.id)) }
            pendingDelete = null
        },
    )
}

@Composable
internal fun AssistantDeleteDialog(
    kind: String,
    name: String?,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
) {
    GsDialog(
        show = name != null,
        title = "删除$kind",
        summary = "确定删除$kind「" + name.orEmpty().ifBlank { "未命名$kind" } + "」吗？删除后无法恢复。",
        onDismissRequest = onDismiss,
    ) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            GsTextButton(
                text = "取消",
                modifier = Modifier.weight(1f).heightIn(min = 44.dp),
                onClick = onDismiss,
            )
            AssistantDeleteButton(onConfirm, Modifier.weight(1f))
        }
    }
}

@Composable
internal fun AssistantDeleteButton(onClick: () -> Unit, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .gsClip(GsTheme.shapes.tag)
            .clickable(role = Role.Button, onClick = onClick)
            .heightIn(min = 44.dp)
            .widthIn(min = 44.dp)
            .padding(horizontal = 8.dp),
        contentAlignment = Alignment.Center,
    ) {
        GsText(text = "删除", style = GsTheme.textStyles.body2, color = GsTheme.colorScheme.error)
    }
}

@Composable
private fun HistorySessionRow(
    session: AiChatSession,
    selected: Boolean,
    onSelect: () -> Unit,
    onRename: () -> Unit,
    onDelete: () -> Unit,
) {
    val colorScheme = GsTheme.colorScheme
    val spacing = GsTheme.spacing
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .gsClip(GsTheme.shapes.cardInner)
            .gsBackground(
                color = if (selected) colorScheme.primaryContainer else colorScheme.surfaceContainerHigh,
                cornerRadius = GsTheme.shapes.cardInner,
            ),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(
            modifier = Modifier
                .weight(1f)
                .clickable(onClick = onSelect)
                .heightIn(min = 44.dp)
                .padding(horizontal = spacing.md, vertical = spacing.sm + 2.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                GsText(
                    text = session.title,
                    modifier = Modifier.weight(1f),
                    style = GsTheme.emphasized(GsTheme.textStyles.main, FontWeight.Medium),
                    color = if (selected) colorScheme.onPrimaryContainer else colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (selected) {
                    Spacer(Modifier.size(spacing.sm))
                    LabelPill(
                        text = "当前",
                        container = colorScheme.primary,
                        content = colorScheme.onPrimary,
                    )
                }
            }
            if (session.lastMessagePreview.isNotBlank()) {
                Spacer(Modifier.height(2.dp))
                GsText(
                    text = session.lastMessagePreview,
                    style = GsTheme.textStyles.footnote2,
                    color = if (selected) colorScheme.onPrimaryContainer else colorScheme.onSurfaceVariantSummary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Box(
            modifier = Modifier
                .gsClip(GsTheme.shapes.tag)
                .clickable(role = Role.Button, onClick = onRename)
                .heightIn(min = 44.dp)
                .widthIn(min = 44.dp)
                .padding(horizontal = 8.dp),
            contentAlignment = Alignment.Center,
        ) {
            GsText(
                text = "改名",
                style = GsTheme.textStyles.body2,
                color = if (selected) colorScheme.onPrimaryContainer else colorScheme.primary,
            )
        }
        AssistantDeleteButton(onDelete)
    }
}

@Composable
internal fun SavedTeamsSheet(
    state: AssistantUiState,
    onAction: (AssistantAction) -> Unit,
    onOpenCharacterDetail: (String) -> Unit,
) {
    GsBottomSheet(
        show = state.showSavedTeamsSheet,
        title = "配队收藏",
        onDismissRequest = { onAction(AssistantAction.DismissSavedTeamsSheet) },
        scrollableContent = false,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 480.dp)
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding(),
        ) {
            if (state.savedTeams.isEmpty()) {
                GsText(
                    text = "暂无收藏配队。与 AI 对话生成配队卡片后，点击卡片下方「收藏配队」即可保存到这里。",
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = GsTheme.spacing.lg),
                    style = GsTheme.textStyles.body2,
                    color = GsTheme.colorScheme.onSurfaceVariantSummary,
                    textAlign = TextAlign.Center,
                )
            } else {
                state.savedTeams.forEach { plan ->
                    SavedTeamRow(
                        plan = plan,
                        onDelete = { onAction(AssistantAction.DeleteSavedTeam(plan.id)) },
                        onOpenCharacterDetail = onOpenCharacterDetail,
                    )
                    Spacer(Modifier.height(GsTheme.spacing.sm))
                }
            }
            Spacer(Modifier.height(GsTheme.spacing.md))
        }
    }
}

@Composable
private fun SavedTeamRow(
    plan: SavedTeamPlan,
    onDelete: () -> Unit,
    onOpenCharacterDetail: (String) -> Unit,
) {
    val colorScheme = GsTheme.colorScheme
    val spacing = GsTheme.spacing
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .gsBackground(colorScheme.surfaceContainerHigh, GsTheme.shapes.cardInner)
            .padding(spacing.md),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.Top,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                GsText(
                    text = plan.title,
                    style = GsTheme.emphasized(GsTheme.textStyles.main, FontWeight.Medium),
                    color = colorScheme.onSurface,
                )
                if (plan.subtitle.isNotBlank()) {
                    Spacer(Modifier.height(spacing.xxs))
                    GsText(
                        text = plan.subtitle,
                        style = GsTheme.textStyles.body2,
                        color = colorScheme.onSurfaceVariantSummary,
                    )
                }
            }
            GsTextButton(
                text = "删除",
                onClick = onDelete,
            )
        }
        if (plan.members.isNotEmpty()) {
            Spacer(Modifier.height(spacing.sm))
            TeamMemberSlots(
                members = plan.members,
                onOpenCharacterDetail = onOpenCharacterDetail,
            )
            val memberLines = plan.members.mapNotNull { memberSummaryLine(it) }
            if (memberLines.isNotEmpty()) {
                Spacer(Modifier.height(spacing.sm))
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    memberLines.forEach { line ->
                        GsText(
                            text = line,
                            style = GsTheme.textStyles.footnote2,
                            color = colorScheme.onSurfaceVariantSummary,
                        )
                    }
                }
            }
        }
        if (plan.tags.isNotEmpty()) {
            Spacer(Modifier.height(spacing.sm))
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                plan.tags.take(3).forEach { tag ->
                    LabelPill(
                        text = tag,
                        container = colorScheme.surfaceContainerHigh,
                        content = colorScheme.onSurfaceContainer,
                    )
                }
            }
        }
        if (plan.rotation.isNotBlank()) {
            Spacer(Modifier.height(spacing.sm))
            GsText(
                text = "输出手法",
                style = GsTheme.emphasized(GsTheme.textStyles.footnote1, FontWeight.Medium),
                color = colorScheme.onSurface,
            )
            Spacer(Modifier.height(2.dp))
            GsText(
                text = plan.rotation,
                style = GsTheme.textStyles.footnote2,
                color = colorScheme.onSurfaceVariantSummary,
            )
        }
        if (plan.substitutes.isNotBlank()) {
            Spacer(Modifier.height(spacing.sm))
            GsText(
                text = "替代方案",
                style = GsTheme.emphasized(GsTheme.textStyles.footnote1, FontWeight.Medium),
                color = colorScheme.onSurface,
            )
            Spacer(Modifier.height(2.dp))
            GsText(
                text = plan.substitutes,
                style = GsTheme.textStyles.footnote2,
                color = colorScheme.onSurfaceVariantSummary,
            )
        }
    }
}
