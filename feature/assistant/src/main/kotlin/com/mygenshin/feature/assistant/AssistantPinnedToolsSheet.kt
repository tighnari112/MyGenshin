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
import com.mygenshin.core.designsystem.icon.GsIcons
import com.mygenshin.core.designsystem.theme.GsTheme
import com.mygenshin.core.genui.action.GenUiActionDispatcher
import com.mygenshin.core.genui.renderer.GenUiSurfaceHost
import com.mygenshin.core.genui.validation.GenUiWikiIndex
import com.mygenshin.core.model.GenUiSurfaceRecord
import com.mygenshin.core.model.PinnedGenUiTool
import com.mygenshin.core.ui.GsEmptyState
import com.mygenshin.core.ui.GsTextField
import com.mygenshin.core.ui.gsBottomSheetSurface
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.overlay.OverlayBottomSheet
import top.yukonga.miuix.kmp.squircle.squircleBackground
import top.yukonga.miuix.kmp.squircle.squircleClip
import top.yukonga.miuix.kmp.symbol.SymbolWeights
import top.yukonga.miuix.kmp.symbol.rememberSymbolPainter
import top.yukonga.miuix.kmp.theme.MiuixTheme
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
internal fun AssistantPinnedToolsSheet(
    state: AssistantUiState,
    onAction: (AssistantAction) -> Unit,
    genUiActionDispatcher: GenUiActionDispatcher?,
    onOpenCharacterDetail: (String) -> Unit,
) {
    val colorScheme = MiuixTheme.colorScheme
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

    var renamingTool by remember(state.showPinnedToolsSheet) { mutableStateOf<PinnedGenUiTool?>(null) }
    var renameDraft by remember(renamingTool?.id) { mutableStateOf(renamingTool?.title.orEmpty()) }

    OverlayBottomSheet(
        show = state.showPinnedToolsSheet,
        title = activeTool?.title ?: "我的工具箱 (${state.pinnedTools.size})",
        onDismissRequest = { onAction(AssistantAction.DismissPinnedToolsSheet) },
        surface = gsBottomSheetSurface(),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 560.dp)
                .verticalScroll(rememberScrollState())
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
                    TextButton(
                        text = "← 全部工具",
                        onClick = { onAction(AssistantAction.SelectPinnedTool(null)) },
                        colors = ButtonDefaults.textButtonColors(),
                        insideMargin = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                    )
                    Spacer(Modifier.weight(1f))
                    TextButton(
                        text = "重命名",
                        onClick = {
                            renamingTool = activeTool
                            renameDraft = activeTool.title
                        },
                        colors = ButtonDefaults.textButtonColors(),
                        insideMargin = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                    )
                    TextButton(
                        text = "移除",
                        onClick = {
                            onAction(AssistantAction.DeletePinnedTool(activeTool.id))
                        },
                        colors = ButtonDefaults.textButtonColors(),
                        insideMargin = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                    )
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
                        TextButton(
                            text = "保存",
                            onClick = {
                                onAction(AssistantAction.RenamePinnedTool(activeTool.id, renameDraft))
                                renamingTool = null
                            },
                            enabled = renameDraft.isNotBlank(),
                            colors = ButtonDefaults.textButtonColorsPrimary(),
                            insideMargin = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
                        )
                    }
                }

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
            } else if (state.pinnedTools.isEmpty()) {
                GsEmptyState(
                    title = "工具箱还是空的",
                    description = "让 AI 生成伤害计算器、词条收益模拟器或配队卡片后，点击卡片右上角「钉选到工具箱」即可离线永久复用。",
                    icon = GsIcons.TabBox,
                )
            } else {
                Text(
                    text = "已保存的生成式 UI 工具会独立持久保存滑块与输入状态，点击即可离线即时运行。",
                    style = MiuixTheme.textStyles.footnote1,
                    color = colorScheme.onSurfaceVariantSummary,
                )
                state.pinnedTools.forEach { tool ->
                    PinnedToolListRow(
                        tool = tool,
                        onOpen = { onAction(AssistantAction.SelectPinnedTool(tool.id)) },
                        onDelete = { onAction(AssistantAction.DeletePinnedTool(tool.id)) },
                    )
                }
            }
            Spacer(Modifier.height(spacing.md))
        }
    }
}

@Composable
private fun PinnedToolListRow(
    tool: PinnedGenUiTool,
    onOpen: () -> Unit,
    onDelete: () -> Unit,
) {
    val colorScheme = MiuixTheme.colorScheme
    val spacing = GsTheme.spacing
    val tierTag = remember(tool.surface) {
        buildString {
            append("L1")
            if (tool.surface.extensionMeta?.logic != null) append("·L2")
            if (tool.surface.components.any { it.component == "CanvasView" }) append("·L3")
        }
    }
    val dateLabel = remember(tool.updatedAtMillis) {
        SimpleDateFormat("MM-dd HH:mm", Locale.getDefault()).format(Date(tool.updatedAtMillis))
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .squircleClip(GsTheme.shapes.cardInner)
            .squircleBackground(colorScheme.surfaceContainerHigh, GsTheme.shapes.cardInner)
            .clickable(onClick = onOpen)
            .padding(horizontal = spacing.md, vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(spacing.sm),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(38.dp)
                .squircleBackground(colorScheme.primaryContainer, 12.dp),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                painter = rememberSymbolPainter(GsIcons.TabBox, weight = SymbolWeights.Medium),
                contentDescription = null,
                modifier = Modifier.size(20.dp),
                tint = colorScheme.onPrimaryContainer,
            )
        }
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(
                text = tool.title,
                style = GsTheme.emphasized(MiuixTheme.textStyles.main, FontWeight.SemiBold),
                color = colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "${tool.category} · $tierTag",
                    style = MiuixTheme.textStyles.footnote2,
                    color = colorScheme.primary,
                    maxLines = 1,
                )
                Text(
                    text = "· 更新于 $dateLabel",
                    style = MiuixTheme.textStyles.footnote2,
                    color = colorScheme.onSurfaceVariantSummary,
                    maxLines = 1,
                )
            }
        }
        Box(
            modifier = Modifier
                .size(32.dp)
                .squircleClip(10.dp)
                .clickable(onClick = onDelete),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                painter = rememberSymbolPainter(GsIcons.Close, weight = SymbolWeights.Regular),
                contentDescription = "删除钉选工具",
                modifier = Modifier.size(16.dp),
                tint = colorScheme.onSurfaceVariantSummary,
            )
        }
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

private class FallbackPinnedToolDispatcher(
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
