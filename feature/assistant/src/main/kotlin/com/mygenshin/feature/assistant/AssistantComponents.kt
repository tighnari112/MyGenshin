package com.mygenshin.feature.assistant

import android.os.Build
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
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
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.itos.coui.backdrop.CouiBackdrop
import com.itos.coui.dialog.CouiDialogAction
import com.itos.coui.dialog.CouiDialogActionStyle
import com.itos.coui.dialog.CouiDialogDefaults
import com.itos.coui.dialog.InputDialog
import com.itos.coui.effect.CouiFloatingRenderer
import com.itos.coui.effect.SpotlightPreset
import com.itos.coui.icon.Icon
import com.itos.coui.layout.Item
import com.itos.coui.layout.rememberCouiImeInsets
import com.itos.coui.menu.rememberCouiWindowBackdrop
import com.itos.coui.messageinput.CouiMessageInputAction
import com.itos.coui.messageinput.MessageInputBar
import com.itos.coui.radiobutton.RadioButton
import com.itos.coui.scroll.couiVerticalScroll
import com.itos.coui.textfield.TextField
import com.mygenshin.core.designsystem.effect.gsClickable
import com.mygenshin.core.designsystem.effect.gsSpringPress
import com.mygenshin.core.designsystem.effect.gsMessageMaskEnd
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
import com.mygenshin.core.model.AiMessageRole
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
import com.mygenshin.core.ui.GsCardSlice
import com.mygenshin.core.ui.GsChip
import com.mygenshin.core.ui.GsChipStrip
import com.mygenshin.core.ui.GsDialog
import com.mygenshin.core.ui.GsIconButton
import com.mygenshin.core.ui.GsInfiniteProgressIndicator
import com.mygenshin.core.ui.GsNetworkImage
import com.mygenshin.core.ui.GsSectionHeader
import com.mygenshin.core.ui.GsText
import com.mygenshin.core.ui.GsTextButton
import com.mygenshin.core.ui.GsTextField
import com.mygenshin.core.ui.rememberGsCopyText
import com.mygenshin.feature.assistant.rich.RichCodeBlockCard
import com.mygenshin.feature.assistant.rich.RichBlock
import com.mygenshin.feature.assistant.rich.RichMarkdownContent
import com.mygenshin.feature.assistant.rich.WikiEntityLinks
import com.mygenshin.feature.assistant.rich.parseCachedRichMarkdown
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
            .gsClickable(onClick = onClick)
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
                    .gsSpringPress()
                    .gsClip(shapes.cardInner)
                    .gsBackground(colorScheme.primaryContainer, shapes.cardInner)
                    .gsClickable { showActions = !showActions }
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
    GsTextButton(text = label, onClick = onClick, danger = danger, insideMargin = PaddingValues(horizontal = 10.dp))
}

@Immutable
internal sealed interface AssistantListRow {
    val key: String
    val contentType: String

    @Immutable
    data class UserMessage(
        val message: AiChatMessage,
    ) : AssistantListRow {
        override val key: String get() = "u:${message.id}"
        override val contentType: String get() = "user_msg"
    }

    @Immutable
    data class AssistantHeader(
        val messageId: String,
        val reasoning: String,
        val traces: List<AiToolCallTrace>,
        val isFirst: Boolean,
        val isLast: Boolean,
    ) : AssistantListRow {
        override val key: String get() = "a:$messageId:hdr"
        override val contentType: String get() = "asst_hdr"
    }

    @Immutable
    data class AssistantRichBlock(
        val messageId: String,
        val keySuffix: String,
        val block: RichBlock,
        val isFirst: Boolean,
        val isLast: Boolean,
    ) : AssistantListRow {
        override val key: String get() = "a:$messageId:rb:$keySuffix"
        override val contentType: String get() = when (block) {
            is RichBlock.Table -> "asst_table"
            is RichBlock.MathBlock -> "asst_math"
            is RichBlock.CodeBlock -> "asst_code"
            is RichBlock.MermaidBlock -> "asst_mermaid"
            else -> "asst_md"
        }
    }

    @Immutable
    data class AssistantSurface(
        val messageId: String,
        val surface: GenUiSurfaceRecord,
        val isFirst: Boolean,
        val isLast: Boolean,
    ) : AssistantListRow {
        override val key: String get() = "a:$messageId:sfc:${surface.surfaceId}"
        override val contentType: String get() = "asst_surface"
    }

    @Immutable
    data class AssistantArtifact(
        val messageId: String,
        val keySuffix: String,
        val title: String,
        val isFirst: Boolean,
        val isLast: Boolean,
    ) : AssistantListRow {
        override val key: String get() = "a:$messageId:art:$keySuffix"
        override val contentType: String get() = "asst_artifact"
    }

    @Immutable
    data class AssistantFooter(
        val message: AiChatMessage,
        val isFirst: Boolean,
        val isLast: Boolean,
    ) : AssistantListRow {
        override val key: String get() = "a:${message.id}:ftr"
        override val contentType: String get() = "asst_ftr"
    }
}

/**
 * Flattens multi-block assistant replies into independent virtualized `LazyColumn` rows so long
 * reports with GenUI surfaces, tables, and KaTeX formulas only compose/measure/draw onscreen blocks.
 */
internal fun flattenAssistantMessages(
    messages: List<AiChatMessage>,
    surfacesById: Map<String, GenUiSurfaceRecord>,
    wikiIndex: GenUiWikiIndex,
): List<AssistantListRow> {
    val rows = ArrayList<AssistantListRow>(messages.size * 4)
    for (message in messages) {
        when (message.role) {
            AiMessageRole.USER -> rows += AssistantListRow.UserMessage(message)
            AiMessageRole.SYSTEM -> Unit
            AiMessageRole.ASSISTANT -> {
                val (resolvedBlocks, resolvedSurfaces) = AiMessageBlockMigrator.resolveBlocksAndSurfaces(
                    message = message,
                    persistedSurfacesById = surfacesById,
                    wikiIndex = wikiIndex,
                )
                val mergedReasoning = resolvedBlocks
                    .filterIsInstance<AiContentBlock.Reasoning>()
                    .map { it.text.trim() }
                    .filter { it.isNotEmpty() }
                    .joinToString("\n\n")
                val interleavedBlocks = AssistantInlineBlockComposer.compose(
                    blocks = resolvedBlocks,
                    surfacesById = resolvedSurfaces,
                    messageId = message.id,
                    isStreaming = false,
                )

                val msgStartIdx = rows.size
                if (mergedReasoning.isNotEmpty() || message.toolTraces.isNotEmpty()) {
                    rows += AssistantListRow.AssistantHeader(
                        messageId = message.id,
                        reasoning = mergedReasoning,
                        traces = message.toolTraces,
                        isFirst = false,
                        isLast = false,
                    )
                }
                interleavedBlocks.forEachIndexed { blkIdx, block ->
                    when (block) {
                        is InterleavedAssistantBlock.Markdown -> {
                            if (block.text.isNotBlank()) {
                                val parsed = parseCachedRichMarkdown(block.text)
                                parsed.forEachIndexed { richIdx, richBlock ->
                                    rows += AssistantListRow.AssistantRichBlock(
                                        messageId = message.id,
                                        keySuffix = "${blkIdx}_$richIdx",
                                        block = richBlock,
                                        isFirst = false,
                                        isLast = false,
                                    )
                                }
                            }
                        }
                        is InterleavedAssistantBlock.Surface -> {
                            rows += AssistantListRow.AssistantSurface(
                                messageId = message.id,
                                surface = block.surface,
                                isFirst = false,
                                isLast = false,
                            )
                        }
                        is InterleavedAssistantBlock.Artifact -> {
                            rows += AssistantListRow.AssistantArtifact(
                                messageId = message.id,
                                keySuffix = blkIdx.toString(),
                                title = block.title,
                                isFirst = false,
                                isLast = false,
                            )
                        }
                    }
                }
                rows += AssistantListRow.AssistantFooter(
                    message = message,
                    isFirst = false,
                    isLast = false,
                )

                val msgEndIdx = rows.lastIndex
                if (msgEndIdx >= msgStartIdx) {
                    for (idx in msgStartIdx..msgEndIdx) {
                        val isFirst = idx == msgStartIdx
                        val isLast = idx == msgEndIdx
                        rows[idx] = when (val r = rows[idx]) {
                            is AssistantListRow.AssistantHeader -> r.copy(isFirst = isFirst, isLast = isLast)
                            is AssistantListRow.AssistantRichBlock -> r.copy(isFirst = isFirst, isLast = isLast)
                            is AssistantListRow.AssistantSurface -> r.copy(isFirst = isFirst, isLast = isLast)
                            is AssistantListRow.AssistantArtifact -> r.copy(isFirst = isFirst, isLast = isLast)
                            is AssistantListRow.AssistantFooter -> r.copy(isFirst = isFirst, isLast = isLast)
                            is AssistantListRow.UserMessage -> r
                        }
                    }
                }
            }
        }
    }
    return rows
}

@Composable
internal fun AssistantCardSlice(
    isFirst: Boolean,
    isLast: Boolean,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    GsCardSlice(
        isFirst = isFirst,
        isLast = isLast,
        modifier = modifier,
        content = content,
    )
}

@Composable
internal fun AssistantSurfacePinButton(
    surfaceRecord: GenUiSurfaceRecord,
    isPinned: Boolean,
    onPinSurface: (title: String, category: String, surface: GenUiSurfaceRecord) -> Unit,
) {
    val colorScheme = GsTheme.colorScheme
    Box(
        modifier = Modifier
            .size(36.dp)
            .gsSpringPress(enabled = !isPinned, inScrollable = true)
            .gsClip(GsTheme.shapes.chip)
            .gsBackground(
                color = if (isPinned) {
                    colorScheme.primaryContainer.copy(alpha = 0.90f)
                } else {
                    colorScheme.surfaceContainerHigh.copy(alpha = 0.85f)
                },
                cornerRadius = GsTheme.shapes.chip,
            )
            .gsClickable(
                enabled = !isPinned,
                spotlight = false,
                onClick = {
                    onPinSurface(
                        inferDefaultToolTitle(surfaceRecord),
                        inferDefaultToolCategory(surfaceRecord),
                        surfaceRecord,
                    )
                },
            ),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = if (isPinned) GsIcons.Favorite else GsIcons.Unfavorite,
            contentDescription = if (isPinned) "已钉选" else "钉选到工具箱",
            modifier = Modifier.size(18.dp),
            tint = if (isPinned) colorScheme.primary else colorScheme.onSurfaceVariantSummary,
        )
    }
}

@Composable
internal fun AssistantMessageHeaderSlice(
    messageId: String,
    reasoning: String,
    traces: List<AiToolCallTrace>,
    isFirst: Boolean,
    isLast: Boolean,
) {
    val spacing = GsTheme.spacing
    AssistantCardSlice(isFirst = isFirst, isLast = isLast) {
        if (reasoning.isNotEmpty()) {
            CollapsibleReasoningSection(
                reasoning = reasoning,
                isThinking = false,
                stateKey = "${messageId}_reasoning",
                defaultExpanded = false,
            )
            if (traces.isNotEmpty()) {
                Spacer(Modifier.height(spacing.sm))
            }
        }
        if (traces.isNotEmpty()) {
            CollapsibleToolSteps(traces = traces, stateKey = messageId)
        }
    }
}

@Composable
internal fun AssistantMessageFooterSlice(
    message: AiChatMessage,
    isFirst: Boolean,
    isLast: Boolean,
    onRegenerate: (() -> Unit)?,
    followUpSuggestions: List<String>,
    onSendFollowUp: (String) -> Unit,
    showContinueButton: Boolean,
    onContinueGeneration: () -> Unit,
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

    AssistantCardSlice(isFirst = isFirst, isLast = isLast) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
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
                GsTextButton(
                    text = compactUsage,
                    onClick = { showTokenDetail = !showTokenDetail },
                    transparent = false,
                    minHeight = 36.dp,
                    insideMargin = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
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
    val interleavedBlocks = remember(resolvedBlocks, resolvedSurfaces, message.id) {
        AssistantInlineBlockComposer.compose(
            blocks = resolvedBlocks,
            surfacesById = resolvedSurfaces,
            messageId = message.id,
            isStreaming = false,
        )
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
        if (interleavedBlocks.isNotEmpty()) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(spacing.md),
            ) {
                interleavedBlocks.forEach { block ->
                    when (block) {
                        is InterleavedAssistantBlock.Markdown -> {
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
                        is InterleavedAssistantBlock.Surface -> {
                            val surfaceRecord = block.surface
                            val isPinned = surfaceRecord.surfaceId in pinnedSourceIds
                            GenUiSurfaceHost(
                                surface = surfaceRecord,
                                wikiIndex = wikiIndex,
                                actionDispatcher = effectiveDispatcher,
                                completedActionKeys = completedWriteKeys,
                                onPersistUserState = onPersistSurfaceState,
                                headerAction = {
                                    Box(
                                        modifier = Modifier
                                            .size(36.dp)
                                            .gsSpringPress(enabled = !isPinned, inScrollable = true)
                                            .gsClip(GsTheme.shapes.chip)
                                            .gsBackground(
                                                color = if (isPinned) {
                                                    colorScheme.primaryContainer.copy(alpha = 0.90f)
                                                } else {
                                                    colorScheme.surfaceContainerHigh.copy(alpha = 0.85f)
                                                },
                                                cornerRadius = GsTheme.shapes.chip,
                                            )
                                            .gsClickable(
                                                enabled = !isPinned,
                                                spotlight = false,
                                                onClick = {
                                                    onPinSurface(
                                                        inferDefaultToolTitle(surfaceRecord),
                                                        inferDefaultToolCategory(surfaceRecord),
                                                        surfaceRecord,
                                                    )
                                                },
                                            ),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Icon(
                                            imageVector = if (isPinned) GsIcons.Favorite else GsIcons.Unfavorite,
                                            contentDescription = if (isPinned) "已钉选" else "钉选到工具箱",
                                            modifier = Modifier.size(18.dp),
                                            tint = if (isPinned) colorScheme.primary else colorScheme.onSurfaceVariantSummary,
                                        )
                                    }
                                },
                            )
                        }
                        is InterleavedAssistantBlock.Artifact -> {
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
                GsTextButton(
                    text = compactUsage,
                    onClick = { showTokenDetail = !showTokenDetail },
                    transparent = false,
                    minHeight = 36.dp,
                    insideMargin = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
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
    GsButton(
        modifier = Modifier.size(38.dp),
        onClick = onClick,
        transparent = false,
        contentPadding = PaddingValues(0.dp),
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
    precomputedWikiIndex: GenUiWikiIndex? = null,
    precomputedEntities: WikiEntityLinks? = null,
    onSaveTeam: (AiTeamSuggestion) -> Unit,
    onOpenCharacterDetail: (String) -> Unit,
) {
    val spacing = GsTheme.spacing
    val colorScheme = GsTheme.colorScheme
    val wikiIndex = precomputedWikiIndex ?: remember(wikiCharacters, wikiWeapons) {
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
            val interleaved = remember(mdExtracted.blocks, mdSurfacesById, streamingSurfaces) {
                AssistantInlineBlockComposer.compose(
                    blocks = mdExtracted.blocks,
                    surfacesById = mdSurfacesById,
                    messageId = null,
                    isStreaming = true,
                    extraSurfaces = streamingSurfaces,
                )
            }
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(spacing.md),
            ) {
                interleaved.forEach { block ->
                    when (block) {
                        is InterleavedAssistantBlock.Markdown -> if (block.text.isNotBlank()) {
                            RichMarkdownContent(
                                markdown = block.text,
                                isStreaming = true,
                                precomputedEntities = precomputedEntities,
                            )
                        }
                        is InterleavedAssistantBlock.Surface -> {
                            GenUiSurfaceHost(
                                surface = block.surface,
                                wikiIndex = wikiIndex,
                                actionDispatcher = effectiveDispatcher,
                            )
                        }
                        is InterleavedAssistantBlock.Artifact -> Unit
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

internal class FallbackPreviewGenUiDispatcher(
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
        Item(
            contentPadding = PaddingValues(0.dp),
            onClick = { userToggled = true; expanded = !expanded },
            title = {
                GsText(
                    text = headerText,
                    style = GsTheme.textStyles.footnote1,
                    color = if (isThinking) colorScheme.primary else colorScheme.onSurfaceVariantSummary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            },
            trailing = { GsText(if (expanded) "收起" else "展开", style = GsTheme.textStyles.footnote2) },
        )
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
        Item(
            contentPadding = PaddingValues(0.dp),
            onClick = { expanded = !expanded },
            title = {
                GsText(
                    text = summary,
                    style = GsTheme.textStyles.footnote1,
                    color = colorScheme.primary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            },
            trailing = { GsText(if (expanded) "收起" else "展开", style = GsTheme.textStyles.footnote2) },
        )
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
                        GsTextButton(
                            text = if (showScript) "隐藏脚本" else "查看脚本",
                            onClick = { showScript = !showScript },
                            transparent = true,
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
    backdrop: CouiBackdrop,
    contentPadding: PaddingValues,
    modifier: Modifier = Modifier,
) {
    val colorScheme = GsTheme.colorScheme
    val spacing = GsTheme.spacing
    val inputState = rememberTextFieldState(initialText = state.input)
    val latestInput by rememberUpdatedState(state.input)
    val latestOnAction by rememberUpdatedState(onAction)
    LaunchedEffect(inputState) {
        snapshotFlow { inputState.text.toString() }.collect { current ->
            if (current == latestInput) return@collect
            // Sync immediately on "@" trigger or empty-state transitions; otherwise let submit sync or debounce
            if (current.endsWith("@") || current.isEmpty() || latestInput.isEmpty()) {
                latestOnAction(AssistantAction.UpdateInput(current))
            } else {
                delay(180L)
                val settled = inputState.text.toString()
                if (settled != latestInput) {
                    latestOnAction(AssistantAction.UpdateInput(settled))
                }
            }
        }
    }
    LaunchedEffect(state.input) {
        if (inputState.text.toString() != state.input) inputState.setTextAndPlaceCursorAtEnd(state.input)
    }
    val canSubmit = state.isStreaming || inputState.text.isNotBlank()
    val submit: () -> Unit = {
        if (state.isStreaming) {
            onAction(AssistantAction.Stop)
        } else if (inputState.text.isNotBlank()) {
            if (inputState.text.toString() != state.input) onAction(AssistantAction.UpdateInput(inputState.text.toString()))
            onAction(AssistantAction.Send)
        }
    }
    val adjust: () -> Unit = { onAction(AssistantAction.OpenQuickParamsSheet) }
    val addContext: () -> Unit = { onAction(AssistantAction.OpenContextPickerSheet) }
    val primaryIcon = if (state.isStreaming) GsIcons.Close else GsIcons.Send
    val primaryLabel = if (state.isStreaming) "停止" else "发送"
    val hint = "问问配队、养成或机制…"
    // The app's floating tabs occupy a separate slot. Consume their space or the IME,
    // whichever is larger. MessageInputBar handles any remaining system navigation inset.
    val ime = if (LocalInspectionMode.current) WindowInsets(0, 0, 0, 0) else rememberCouiImeInsets()
    val tabs = WindowInsets(bottom = (contentPadding.calculateBottomPadding() - 16.dp).coerceAtLeast(0.dp))
    val bottom = ime.union(tabs)
    val mask = if (Build.VERSION.SDK_INT >= 34 && GsTheme.effects.blurEnabled) gsMessageMaskEnd() else colorScheme.surface
    // Continue the native surface's final color through the space reserved for the
    // floating tabs. The IME already occupies its inset, including during animation.
    Column(
        modifier = modifier.drawBehind {
            val inset = bottom.getBottom(this).toFloat()
            val gap = inset - ime.getBottom(this)
            if (gap > 0f) drawRect(mask, Offset(0f, size.height - inset), Size(size.width, gap))
        }.windowInsetsPadding(bottom),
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
                GsTextButton(
                    text = "取消",
                    onClick = { onAction(AssistantAction.CancelEditMessage) },
                    transparent = true,
                )
            }
        }
        if (state.selectedContextChips.isNotEmpty()) {
            AttachedContextChipRow(state = state, onAction = onAction)
        }
        if (Build.VERSION.SDK_INT >= 34 && GsTheme.effects.blurEnabled) {
            val renderer = remember { runCatching { CouiFloatingRenderer.standalone() }.getOrNull() }
            if (renderer != null) {
                MessageInputBar(
                    state = inputState,
                    onSubmit = submit,
                    placeholder = hint,
                    backdrop = backdrop,
                    renderer = renderer,
                    lineLimits = TextFieldLineLimits.MultiLine(maxHeightInLines = 4),
                    leadingAction = CouiMessageInputAction(rememberVectorPainter(GsIcons.Add), "添加上下文", addContext),
                    trailingAction = CouiMessageInputAction(rememberVectorPainter(GsIcons.Filter), "快捷调整模型与参数", adjust),
                    primaryAction = CouiMessageInputAction(rememberVectorPainter(primaryIcon), primaryLabel, submit, canSubmit),
                )
                return@Column
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth().background(colorScheme.surface)
                .padding(horizontal = spacing.pageHorizontal, vertical = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            GsIconButton(onClick = addContext) {
                Icon(imageVector = GsIcons.Add, contentDescription = "添加上下文")
            }
            TextField(
                modifier = Modifier.weight(1f).gsBackground(colorScheme.surfaceContainerHigh, 24.dp),
                state = inputState,
                maxLines = 4,
                placeholder = hint,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                onKeyboardAction = { submit() },
            )
            GsIconButton(onClick = adjust) {
                Icon(imageVector = GsIcons.Filter, contentDescription = "快捷调整模型与参数")
            }
            GsButton(
                onClick = submit,
                primary = true,
                enabled = canSubmit,
                danger = state.isStreaming,
                contentPadding = PaddingValues(0.dp),
                modifier = Modifier.size(44.dp),
            ) {
                Icon(imageVector = primaryIcon, contentDescription = primaryLabel)
            }
        }
    }
}

@Composable
private fun AttachedContextChipRow(
    state: AssistantUiState,
    onAction: (AssistantAction) -> Unit,
) {
    GsChipStrip {
        state.selectedContextChips.forEach { chip ->
            GsChip(
                label = "${chip.label} ×",
                selected = true,
                onClick = { onAction(AssistantAction.RemoveContextChip(chip)) },
            )
        }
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
    val renameDraft = rememberTextFieldState()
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
                .heightIn(max = 540.dp),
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
                    .couiVerticalScroll(rememberScrollState()),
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
                                renameDraft.setTextAndPlaceCursorAtEnd(session.title)
                            },
                            onDelete = { pendingDelete = session },
                        )
                    }
                }
                Spacer(Modifier.height(spacing.md))
            }
        }
    }
    AssistantRenameDialog(
        visible = renamingSession != null,
        title = "重命名会话",
        placeholder = "输入会话名称",
        draft = renameDraft,
        onDismiss = { renamingSession = null },
        onSave = { title -> renamingSession?.let { onAction(AssistantAction.RenameSession(it.id, title)) } },
    )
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
internal fun AssistantRenameDialog(
    visible: Boolean,
    title: String,
    placeholder: String,
    draft: TextFieldState,
    onDismiss: () -> Unit,
    onSave: (String) -> Unit,
) {
    val windowBackdrop = rememberCouiWindowBackdrop()
    InputDialog(
        state = draft,
        visible = visible,
        title = title,
        placeholder = placeholder,
        onDismissRequest = onDismiss,
        confirmAction = CouiDialogAction("保存", {
            onSave(draft.text.toString())
            onDismiss()
        }, enabled = draft.text.isNotBlank(), style = CouiDialogActionStyle.Primary),
        dismissAction = CouiDialogAction("取消", onDismiss),
        backdrop = windowBackdrop,
        material = if (GsTheme.effects.blurEnabled && windowBackdrop != null && CouiDialogDefaults.isMaterialSupported()) {
            CouiDialogDefaults.material(GsTheme.isDark)
        } else null,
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
        confirmText = "删除",
        confirmDanger = true,
        onConfirm = onConfirm,
    )
}

@Composable
internal fun AssistantDeleteButton(onClick: () -> Unit, modifier: Modifier = Modifier) {
    GsTextButton("删除", onClick, modifier, danger = true, minWidth = 44.dp, insideMargin = PaddingValues(6.dp))
}

@Composable
private fun HistorySessionRow(
    session: AiChatSession,
    selected: Boolean,
    onSelect: () -> Unit,
    onRename: () -> Unit,
    onDelete: () -> Unit,
) {
    Item(
        onClick = onSelect,
        icon = { RadioButton(selected = selected) },
        title = { GsText(session.title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        summary = session.lastMessagePreview.takeIf { it.isNotBlank() }?.let {
            { GsText(it, style = GsTheme.textStyles.footnote2, maxLines = 2, overflow = TextOverflow.Ellipsis) }
        },
        trailing = {
            Row {
                GsTextButton("改名", onRename, transparent = true, minWidth = 44.dp, insideMargin = PaddingValues(6.dp))
                AssistantDeleteButton(onDelete)
            }
        },
    )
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
                .couiVerticalScroll(rememberScrollState()),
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
