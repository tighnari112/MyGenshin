package com.mygenshin.feature.assistant

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mygenshin.core.designsystem.icon.GsIcons
import com.mygenshin.core.designsystem.theme.GsTheme
import com.mygenshin.core.genui.action.GenUiActionDispatcher
import com.mygenshin.core.genui.renderer.GenUiSurfaceHost
import com.mygenshin.core.genui.validation.GenUiWikiIndex
import com.mygenshin.core.model.PinnedGenUiTool
import com.mygenshin.core.model.PinnedGenUiToolRepository
import com.mygenshin.core.model.WikiCharacter
import com.mygenshin.core.model.WikiRepository
import com.mygenshin.core.model.WikiWeapon
import com.mygenshin.core.ui.GsActionIcon
import com.mygenshin.core.ui.GsCard
import com.mygenshin.core.ui.GsEmptyState
import com.mygenshin.core.ui.GsPage
import com.mygenshin.core.ui.GsTextField
import com.mygenshin.core.ui.gsDialogSurface
import com.mygenshin.core.ui.rememberGsCopyText
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonObject
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.overlay.OverlayDialog
import top.yukonga.miuix.kmp.theme.MiuixTheme
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun PinnedToolRoute(
    toolId: String,
    pinnedToolRepository: PinnedGenUiToolRepository,
    wikiRepository: WikiRepository,
    genUiActionDispatcher: GenUiActionDispatcher? = null,
    onOpenCharacterDetail: (String) -> Unit = {},
    onBack: () -> Unit,
) {
    val toolFlow = remember(pinnedToolRepository, toolId) {
        pinnedToolRepository.observeTools().map { list -> list.firstOrNull { it.id == toolId } }
    }
    val tool by toolFlow.collectAsStateWithLifecycle(initialValue = null)
    val wikiCharacters by wikiRepository.observeCharacters().collectAsStateWithLifecycle(initialValue = emptyList())
    val wikiWeapons by wikiRepository.observeWeapons().collectAsStateWithLifecycle(initialValue = emptyList())
    val scope = rememberCoroutineScope()

    PinnedToolFullScreen(
        tool = tool,
        wikiCharacters = wikiCharacters,
        wikiWeapons = wikiWeapons,
        genUiActionDispatcher = genUiActionDispatcher,
        onOpenCharacterDetail = onOpenCharacterDetail,
        onPersistState = { userDataModel, rev, compRev ->
            scope.launch {
                try {
                    pinnedToolRepository.updateToolState(
                        id = toolId,
                        userDataModel = userDataModel,
                        stateRevision = rev,
                        computedRevision = compRev,
                    )
                } catch (_: Throwable) {
                }
            }
        },
        onResetDefaults = { current ->
            scope.launch {
                try {
                    pinnedToolRepository.updateToolState(
                        id = current.id,
                        userDataModel = current.surface.initialDataModel,
                        stateRevision = current.surface.stateRevision + 1L,
                        computedRevision = 0L,
                    )
                } catch (_: Throwable) {
                }
            }
        },
        onRename = { newTitle ->
            scope.launch {
                try {
                    pinnedToolRepository.renameTool(toolId, newTitle)
                } catch (_: Throwable) {
                }
            }
        },
        onDelete = {
            scope.launch {
                try {
                    pinnedToolRepository.deleteTool(toolId)
                } catch (_: Throwable) {
                }
                onBack()
            }
        },
    )
}

@Composable
fun PinnedToolFullScreen(
    tool: PinnedGenUiTool?,
    wikiCharacters: List<WikiCharacter>,
    wikiWeapons: List<WikiWeapon>,
    genUiActionDispatcher: GenUiActionDispatcher? = null,
    onOpenCharacterDetail: (String) -> Unit = {},
    onPersistState: (userDataModel: JsonObject, stateRevision: Long, computedRevision: Long) -> Unit = { _, _, _ -> },
    onResetDefaults: (PinnedGenUiTool) -> Unit = {},
    onRename: (String) -> Unit = {},
    onDelete: () -> Unit = {},
) {
    val colorScheme = MiuixTheme.colorScheme
    val spacing = GsTheme.spacing
    val copyText = rememberGsCopyText("PinnedGenUiTool")
    val wikiIndex = remember(wikiCharacters, wikiWeapons) {
        GenUiWikiIndex(characters = wikiCharacters, weapons = wikiWeapons)
    }
    val effectiveDispatcher = remember(genUiActionDispatcher, onOpenCharacterDetail) {
        genUiActionDispatcher ?: FallbackPinnedToolDispatcher(onOpenCharacterDetail)
    }

    var showRenameDialog by remember { mutableStateOf(false) }
    var renameDraft by remember(tool?.id, showRenameDialog) { mutableStateOf(tool?.title.orEmpty()) }
    var showDeleteDialog by remember { mutableStateOf(false) }
    var copiedSnapshot by remember(tool?.id) { mutableStateOf(false) }

    Scaffold(containerColor = colorScheme.surface) { innerPadding ->
        GsPage(
            title = tool?.title ?: "钉选工具",
            actions = {
                if (tool != null) {
                    GsActionIcon(
                        symbol = GsIcons.Refresh,
                        contentDescription = "重置为默认参数",
                        onClick = { onResetDefaults(tool) },
                    )
                    GsActionIcon(
                        symbol = if (copiedSnapshot) GsIcons.Check else GsIcons.Copy,
                        contentDescription = "复制当前参数快照",
                        onClick = {
                            copyText(tool.surface.activeDataModel.toString())
                            copiedSnapshot = true
                        },
                    )
                }
            },
            contentPadding = innerPadding,
        ) {
            if (tool == null) {
                item(key = "missing") {
                    GsCard {
                        GsEmptyState(
                            title = "工具不存在或已移除",
                            description = "返回助手工具箱可重新选择其他已钉选工具。",
                            icon = GsIcons.TabBox,
                            compact = true,
                        )
                    }
                }
            } else {
                item(key = "tool_meta") {
                    val dateLabel = remember(tool.updatedAtMillis) {
                        SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault())
                            .format(Date(tool.updatedAtMillis))
                    }
                    GsCard {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(spacing.sm),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "${tool.category} · 更新于 $dateLabel",
                                    style = MiuixTheme.textStyles.footnote1,
                                    color = colorScheme.onSurfaceVariantSummary,
                                )
                                Text(
                                    text = "所有滑块与开关调整均自动持久化保存在本地",
                                    style = MiuixTheme.textStyles.footnote2,
                                    color = colorScheme.onSurfaceVariantSummary,
                                )
                            }
                            TextButton(
                                text = "重命名",
                                onClick = {
                                    renameDraft = tool.title
                                    showRenameDialog = true
                                },
                                minHeight = 40.dp,
                                insideMargin = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                colors = ButtonDefaults.textButtonColors(),
                            )
                            AssistantDeleteButton(onClick = { showDeleteDialog = true })
                        }
                    }
                }
                item(key = "tool_surface_${tool.id}_${tool.surface.stateRevision}") {
                    GsCard {
                        GenUiSurfaceHost(
                            surface = tool.surface,
                            wikiIndex = wikiIndex,
                            actionDispatcher = effectiveDispatcher,
                            onPersistUserState = { _, model, rev, compRev ->
                                onPersistState(model, rev, compRev)
                            },
                        )
                    }
                }
            }
        }

        OverlayDialog(
            show = showRenameDialog,
            title = "重命名工具",
            onDismissRequest = { showRenameDialog = false },
            surface = gsDialogSurface(),
        ) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(spacing.md),
            ) {
                GsTextField(
                    value = renameDraft,
                    onValueChange = { renameDraft = it },
                    modifier = Modifier.fillMaxWidth(),
                    label = "输入新工具名称",
                    useLabelAsPlaceholder = true,
                    singleLine = true,
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    TextButton(
                        text = "取消",
                        onClick = { showRenameDialog = false },
                        modifier = Modifier.weight(1f).heightIn(min = 44.dp),
                        colors = ButtonDefaults.textButtonColors(),
                    )
                    TextButton(
                        text = "保存",
                        onClick = {
                            onRename(renameDraft)
                            showRenameDialog = false
                        },
                        enabled = renameDraft.isNotBlank(),
                        modifier = Modifier.weight(1f).heightIn(min = 44.dp),
                        colors = ButtonDefaults.textButtonColorsPrimary(),
                    )
                }
            }
        }

        AssistantDeleteDialog(
            kind = "工具",
            name = if (showDeleteDialog) tool?.title else null,
            onDismiss = { showDeleteDialog = false },
            onConfirm = {
                showDeleteDialog = false
                onDelete()
            },
        )
    }
}
