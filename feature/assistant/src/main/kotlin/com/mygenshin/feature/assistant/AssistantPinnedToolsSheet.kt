package com.mygenshin.feature.assistant

import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.itos.coui.icon.Icon
import com.mygenshin.core.designsystem.icon.GsIcons
import com.mygenshin.core.designsystem.theme.GsTheme
import com.mygenshin.core.designsystem.theme.gsBackground
import com.mygenshin.core.designsystem.theme.gsClip
import com.mygenshin.core.genui.action.GenUiActionDispatcher
import com.mygenshin.core.genui.renderer.GenUiSurfaceHost
import com.mygenshin.core.genui.validation.GenUiWikiIndex
import com.mygenshin.core.model.GenUiSurfaceRecord
import com.mygenshin.core.model.PinnedGenUiTool
import com.mygenshin.core.ui.GsBottomSheet
import com.mygenshin.core.ui.GsEmptyState
import com.mygenshin.core.ui.GsText
import com.mygenshin.core.ui.GsTextButton
import com.mygenshin.core.ui.GsTextField
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

@Composable
internal fun AssistantPinnedToolsSheet(
    state: AssistantUiState,
    onAction: (AssistantAction) -> Unit,
    genUiActionDispatcher: GenUiActionDispatcher?,
    onOpenCharacterDetail: (String) -> Unit,
    onOpenFullScreenTool: ((String) -> Unit)? = null,
) {
    val colorScheme = GsTheme.colorScheme
    val spacing = GsTheme.spacing
    val activeTool = remember(state.pinnedTools, state.activePinnedToolId) {
        state.pinnedTools.firstOrNull { it.id == state.activePinnedToolId }
    }
    val wikiIndex = remember(state.wikiCharacters, state.wikiWeapons) {
        GenUiWikiIndex(characters = state.wikiCharacters, weapons = state.wikiWeapons)
    }
    val effectiveDispatcher = remember(genUiActionDispatcher, onOpenCharacterDetail) {
        genUiActionDispatcher ?: FallbackPinnedToolDispatcher(onOpenCharacterDetail)
    }

    var pendingDelete by remember(state.showPinnedToolsSheet) { mutableStateOf<PinnedGenUiTool?>(null) }
    var renamingTool by remember(state.showPinnedToolsSheet, state.activePinnedToolId) { mutableStateOf<PinnedGenUiTool?>(null) }
    var renameDraft by remember(renamingTool?.id) { mutableStateOf(renamingTool?.title.orEmpty()) }

    GsBottomSheet(
        show = state.showPinnedToolsSheet,
        title = activeTool?.title ?: "我的工具箱 (${state.pinnedTools.size})",
        onDismissRequest = { onAction(AssistantAction.DismissPinnedToolsSheet) },
        scrollableContent = false,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 560.dp)
                .padding(horizontal = spacing.lg, vertical = spacing.sm)
                .navigationBarsPadding(),
            verticalArrangement = Arrangement.spacedBy(spacing.md),
        ) {
            if (activeTool != null) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(spacing.sm),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    GsTextButton(
                        text = "全部工具",
                        onClick = { onAction(AssistantAction.SelectPinnedTool(null)) },
                        insideMargin = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                    )
                    Spacer(Modifier.weight(1f))
                    if (onOpenFullScreenTool != null) {
                        GsTextButton(
                            text = "全屏",
                            onClick = {
                                onAction(AssistantAction.DismissPinnedToolsSheet)
                                onOpenFullScreenTool(activeTool.id)
                            },
                            primary = true,
                            insideMargin = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                        )
                    }
                    GsTextButton(
                        text = "重命名",
                        onClick = {
                            renamingTool = activeTool
                            renameDraft = activeTool.title
                        },
                        insideMargin = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                    )
                    AssistantDeleteButton(onClick = { pendingDelete = activeTool })
                }

                if (renamingTool?.id == activeTool.id) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(spacing.sm),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        GsTextField(
                            value = renameDraft,
                            onValueChange = { renameDraft = it },
                            modifier = Modifier.weight(1f),
                            label = "输入新工具名称",
                            useLabelAsPlaceholder = true,
                            singleLine = true,
                        )
                        GsTextButton(
                            text = "保存",
                            onClick = {
                                onAction(AssistantAction.RenamePinnedTool(activeTool.id, renameDraft))
                                renamingTool = null
                            },
                            enabled = renameDraft.isNotBlank(),
                            primary = true,
                            insideMargin = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
                        )
                    }
                }

                Column(
                    modifier = Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()),
                ) {
                    GenUiSurfaceHost(
                        surface = activeTool.surface,
                        wikiIndex = wikiIndex,
                        actionDispatcher = effectiveDispatcher,
                        onPersistUserState = { _, userModel, rev, compRev ->
                            onAction(
                                AssistantAction.UpdatePinnedToolState(
                                    toolId = activeTool.id,
                                    userDataModel = userModel,
                                    stateRevision = rev,
                                    computedRevision = compRev,
                                ),
                            )
                        },
                    )
                }
            } else if (state.pinnedTools.isEmpty()) {
                GsEmptyState(
                    title = "工具箱还是空的",
                    description = "点击卡片上方的「☆ 钉选」，即可保存到工具箱离线使用。",
                    icon = GsIcons.TabBox,
                )
            } else {
                Column(
                    modifier = Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(spacing.md),
                ) {
                    state.pinnedTools.forEach { tool ->
                        PinnedToolListRow(
                            tool = tool,
                            onOpen = { onAction(AssistantAction.SelectPinnedTool(tool.id)) },
                            onDelete = { pendingDelete = tool },
                        )
                    }
                }
            }
            Spacer(Modifier.height(spacing.md))
        }
    }
    AssistantDeleteDialog(
        kind = "工具",
        name = pendingDelete?.title,
        onDismiss = { pendingDelete = null },
        onConfirm = {
            pendingDelete?.let { onAction(AssistantAction.DeletePinnedTool(it.id)) }
            pendingDelete = null
        },
    )
}

@Composable
private fun PinnedToolListRow(
    tool: PinnedGenUiTool,
    onOpen: () -> Unit,
    onDelete: () -> Unit,
) {
    val colorScheme = GsTheme.colorScheme
    val spacing = GsTheme.spacing
    val dateLabel = remember(tool.updatedAtMillis) {
        SimpleDateFormat("MM-dd HH:mm", Locale.getDefault()).format(Date(tool.updatedAtMillis))
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .gsClip(GsTheme.shapes.cardInner)
            .gsBackground(colorScheme.surfaceContainerHigh, GsTheme.shapes.cardInner),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            modifier = Modifier.weight(1f).clickable(onClick = onOpen).padding(spacing.md),
            horizontalArrangement = Arrangement.spacedBy(spacing.sm),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(38.dp)
                    .gsBackground(colorScheme.primaryContainer, 12.dp),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = GsIcons.TabBox,
                    contentDescription = null,
                    modifier = Modifier.size(20.dp),
                    tint = colorScheme.onPrimaryContainer,
                )
            }
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                GsText(
                    text = tool.title,
                    style = GsTheme.emphasized(GsTheme.textStyles.main, FontWeight.SemiBold),
                    color = colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    GsText(
                        text = tool.category,
                        style = GsTheme.textStyles.footnote2,
                        color = colorScheme.primary,
                        maxLines = 1,
                    )
                    GsText(
                        text = "· 更新于 $dateLabel",
                        style = GsTheme.textStyles.footnote2,
                        color = colorScheme.onSurfaceVariantSummary,
                        maxLines = 1,
                    )
                }
            }
        }
        AssistantDeleteButton(onDelete)
    }
}

internal fun inferDefaultToolTitle(surface: GenUiSurfaceRecord): String {
    val root = surface.components.firstOrNull { it.id == "root" }
        ?: surface.components.firstOrNull()
    val rootTitle = (root?.props?.get("title") as? JsonPrimitive)?.contentOrNull?.trim()
    if (!rootTitle.isNullOrBlank()) return rootTitle.take(32)
    val firstText = surface.components.firstNotNullOfOrNull { node ->
        val pTitle = (node.props["title"] as? JsonPrimitive)?.contentOrNull?.trim()
        if (!pTitle.isNullOrBlank()) return@firstNotNullOfOrNull pTitle
        val raw = node.props["text"]
        val lit = (raw as? JsonPrimitive)?.contentOrNull
            ?: (raw as? JsonObject)?.get("literalString")?.let { (it as? JsonPrimitive)?.contentOrNull }
        lit?.trim()?.takeIf { it.length in 2..28 }
    }
    return firstText?.take(32) ?: "AI 交互工具"
}

internal fun inferDefaultToolCategory(surface: GenUiSurfaceRecord): String = when {
    surface.components.any { it.component == "CanvasView" } -> "可视化分析"
    surface.extensionMeta?.logic != null -> "交互计算器"
    surface.components.any { it.component == "GsTeamRoster" } -> "配队方案"
    else -> "实用卡片"
}

internal class FallbackPinnedToolDispatcher(
    private val onOpenCharacterDetail: (String) -> Unit,
) : GenUiActionDispatcher {
    override suspend fun dispatchVerified(
        action: com.mygenshin.core.model.GenUiClientAction,
        confirmedByUser: Boolean,
    ): com.mygenshin.core.model.GenUiActionOutcome = when (action.name) {
        "nav.character_detail" -> {
            val id = (action.context["characterId"] as? JsonPrimitive)?.contentOrNull
                ?: (action.context["id"] as? JsonPrimitive)?.contentOrNull
            if (!id.isNullOrBlank()) {
                onOpenCharacterDetail(id)
                com.mygenshin.core.model.GenUiActionOutcome(ok = true, message = "正在打开角色详情")
            } else {
                com.mygenshin.core.model.GenUiActionOutcome(ok = false, message = "缺少角色 ID")
            }
        }
        else -> com.mygenshin.core.model.GenUiActionOutcome(ok = false, message = "当前工具箱模式不支持该操作")
    }
}
