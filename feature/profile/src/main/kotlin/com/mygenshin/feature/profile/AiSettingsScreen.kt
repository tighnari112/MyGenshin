package com.mygenshin.feature.profile

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.mygenshin.core.designsystem.icon.GsIcons
import com.mygenshin.core.designsystem.theme.GsTheme
import com.mygenshin.core.designsystem.theme.GsThemeConfig
import com.mygenshin.core.designsystem.theme.GsThemeMode
import com.mygenshin.core.model.AiConfigRepository
import com.mygenshin.core.model.AiProviderConfig
import com.mygenshin.core.model.AiProviderPreset
import com.mygenshin.core.ui.GsActionIcon
import com.mygenshin.core.ui.GsCard
import com.mygenshin.core.ui.GsChip
import com.mygenshin.core.ui.GsEmptyState
import com.mygenshin.core.ui.GsPage
import com.mygenshin.core.ui.GsPreviewSurface
import com.mygenshin.core.ui.GsSectionHeader
import com.mygenshin.core.ui.gsBottomSheetSurface
import com.mygenshin.core.ui.gsDialogSurface
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.basic.TextField
import top.yukonga.miuix.kmp.overlay.OverlayBottomSheet
import top.yukonga.miuix.kmp.overlay.OverlayDialog
import top.yukonga.miuix.kmp.preference.SwitchPreference
import top.yukonga.miuix.kmp.squircle.squircleBackground
import top.yukonga.miuix.kmp.squircle.squircleBorder
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
fun AiSettingsRoute(
    aiConfigRepository: AiConfigRepository,
    onBack: () -> Unit,
) {
    val viewModel: AiSettingsViewModel = viewModel(
        factory = AiSettingsViewModel.factory(aiConfigRepository),
    )
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    AiSettingsScreen(
        state = state,
        onAction = { action ->
            if (action is AiSettingsAction.Back) {
                onBack()
            } else {
                viewModel.onAction(action)
            }
        },
    )
}

@Composable
fun AiSettingsScreen(
    state: AiSettingsUiState,
    onAction: (AiSettingsAction) -> Unit,
) {
    val spacing = GsTheme.spacing
    Scaffold(containerColor = MiuixTheme.colorScheme.surface) { innerPadding ->
        GsPage(
            title = "AI 服务商配置",
            actions = {
                GsActionIcon(
                    symbol = GsIcons.Add,
                    contentDescription = "新增配置",
                    onClick = { onAction(AiSettingsAction.OpenCreate) },
                )
            },
            contentPadding = innerPadding,
        ) {
            item(key = "privacy_card") {
                PrivacyNoticeCard()
            }
            if (state.configs.isEmpty()) {
                item(key = "empty_configs") {
                    GsCard {
                        GsEmptyState(
                            title = "尚未配置 AI 服务商",
                            description = "支持 DeepSeek、OpenAI、Gemini 兼容、硅基流动、Ollama 等任意 OpenAI 兼容接口",
                            icon = GsIcons.TabAssistant,
                            actionText = "添加服务商",
                            onAction = { onAction(AiSettingsAction.OpenCreate) },
                        )
                    }
                }
            } else {
                item(key = "configs_header") {
                    GsSectionHeader(title = "已保存的服务商 (${state.configs.size})")
                }
                items(
                    items = state.configs,
                    key = { config -> "ai_config_${config.id}" },
                ) { config ->
                    AiProviderConfigCard(
                        config = config,
                        isActive = config.id == state.activeConfig?.id,
                        onAction = onAction,
                    )
                }
            }
        }

        AiProviderEditorSheet(
            state = state,
            onAction = onAction,
        )

        OverlayDialog(
            show = state.pendingDelete != null,
            title = "删除服务商配置",
            summary = state.pendingDelete
                ?.let { "确认删除「${it.name}」？对应的 API Key 也会从本机安全存储中清除。" }
                .orEmpty(),
            onDismissRequest = { onAction(AiSettingsAction.DismissDelete) },
            surface = gsDialogSurface(),
        ) {
            val pending = state.pendingDelete
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(spacing.md),
            ) {
                TextButton(
                    text = "取消",
                    onClick = { onAction(AiSettingsAction.DismissDelete) },
                    modifier = Modifier.weight(1f),
                    colors = ButtonDefaults.textButtonColors(),
                )
                TextButton(
                    text = "删除",
                    onClick = {
                        if (pending != null) {
                            onAction(AiSettingsAction.ConfirmDelete(pending.id))
                        }
                    },
                    modifier = Modifier.weight(1f),
                    colors = ButtonDefaults.textButtonColorsPrimary(),
                )
            }
        }
    }
}

@Composable
private fun PrivacyNoticeCard() {
    val colorScheme = MiuixTheme.colorScheme
    GsCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = "隐私与数据安全",
                style = GsTheme.emphasized(MiuixTheme.textStyles.main, FontWeight.Medium),
                color = colorScheme.onSurface,
            )
        }
        Spacer(Modifier.height(GsTheme.spacing.sm))
        Text(
            text = "API Key 仅通过 Android Keystore AES-256-GCM 加密保存在本机，客户端直连你配置的服务商接口。",
            style = MiuixTheme.textStyles.body2,
            color = colorScheme.onSurfaceVariantSummary,
        )
        Spacer(Modifier.height(GsTheme.spacing.xs))
        Text(
            text = "对话仅发送你输入的文本、主动勾选的上下文标签或本地工具查询结果摘要，绝不会发送你的米游社 Cookie 或 SToken。",
            style = MiuixTheme.textStyles.body2,
            color = colorScheme.onSurfaceVariantSummary,
        )
    }
}

@Composable
private fun AiProviderConfigCard(
    config: AiProviderConfig,
    isActive: Boolean,
    onAction: (AiSettingsAction) -> Unit,
) {
    val spacing = GsTheme.spacing
    val colorScheme = MiuixTheme.colorScheme
    GsCard {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = config.name,
                    style = GsTheme.emphasized(MiuixTheme.textStyles.main, FontWeight.Medium),
                    color = colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = config.preset.displayName,
                    style = MiuixTheme.textStyles.footnote2,
                    color = colorScheme.onSurfaceVariantSummary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (isActive) {
                Box(
                    modifier = Modifier
                        .squircleBackground(
                            color = colorScheme.primaryContainer,
                            cornerRadius = GsTheme.shapes.chip,
                        )
                        .padding(horizontal = 10.dp, vertical = 4.dp),
                ) {
                    Text(
                        text = "当前启用",
                        style = MiuixTheme.textStyles.footnote2,
                        color = colorScheme.onPrimaryContainer,
                        maxLines = 1,
                    )
                }
            }
        }
        Spacer(Modifier.height(spacing.sm))
        AiConfigInfoLine(label = "Base URL", value = config.baseUrl)
        Spacer(Modifier.height(spacing.xs))
        AiConfigInfoLine(label = "Model", value = config.model)
        Spacer(Modifier.height(spacing.sm))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(spacing.sm),
        ) {
            AiConfigStatusTag(
                text = "Tool Calling ${if (config.enableToolCalling) "已开启" else "已关闭"}",
            )
            AiConfigStatusTag(
                text = "API Key ${if (config.hasApiKey) "已保存" else "未填写"}",
            )
        }
        Spacer(Modifier.height(spacing.md))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.End),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (!isActive) {
                TextButton(
                    text = "启用",
                    onClick = { onAction(AiSettingsAction.SelectConfig(config.id)) },
                    colors = ButtonDefaults.textButtonColorsPrimary(),
                )
            }
            TextButton(
                text = "编辑",
                onClick = { onAction(AiSettingsAction.OpenEdit(config)) },
                colors = ButtonDefaults.textButtonColors(),
            )
            TextButton(
                text = "删除",
                onClick = { onAction(AiSettingsAction.RequestDelete(config)) },
                colors = ButtonDefaults.textButtonColors(),
            )
        }
    }
}

@Composable
private fun AiConfigInfoLine(
    label: String,
    value: String,
) {
    val colorScheme = MiuixTheme.colorScheme
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            style = MiuixTheme.textStyles.footnote2,
            color = colorScheme.onSurfaceVariantSummary,
            maxLines = 1,
        )
        Spacer(Modifier.width(6.dp))
        Text(
            text = value,
            modifier = Modifier.weight(1f),
            style = MiuixTheme.textStyles.footnote2,
            color = colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun AiConfigStatusTag(text: String) {
    val colorScheme = MiuixTheme.colorScheme
    Box(
        modifier = Modifier.squircleBackground(
            color = colorScheme.surfaceContainerHigh,
            cornerRadius = GsTheme.shapes.tag,
        ).padding(horizontal = 8.dp, vertical = 3.dp),
    ) {
        Text(
            text = text,
            style = MiuixTheme.textStyles.footnote2,
            color = colorScheme.onSurfaceContainer,
            maxLines = 1,
        )
    }
}

@Composable
private fun AiProviderEditorSheet(
    state: AiSettingsUiState,
    onAction: (AiSettingsAction) -> Unit,
) {
    val spacing = GsTheme.spacing
    val colorScheme = MiuixTheme.colorScheme
    val form = state.form
    val editing = state.isEditing
    OverlayBottomSheet(
        show = state.showEditorSheet,
        title = if (editing) "编辑 AI 服务商" else "新增 AI 服务商",
        onDismissRequest = { onAction(AiSettingsAction.DismissEditor) },
        surface = gsBottomSheetSurface(),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 560.dp)
                .verticalScroll(rememberScrollState())
                .imePadding(),
        ) {
            Text(
                text = "快捷预设",
                style = GsTheme.emphasized(MiuixTheme.textStyles.footnote1, FontWeight.Medium),
                color = colorScheme.onSurface,
            )
            Spacer(Modifier.height(spacing.sm))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                AiProviderPreset.entries.forEach { preset ->
                    GsChip(
                        label = preset.displayName,
                        selected = form.preset == preset,
                        onClick = { onAction(AiSettingsAction.ApplyPreset(preset)) },
                    )
                }
            }
            Spacer(Modifier.height(spacing.lg))

            TextField(
                value = form.name,
                onValueChange = { onAction(AiSettingsAction.UpdateForm(form.copy(name = it))) },
                modifier = Modifier.fillMaxWidth(),
                label = "配置名称",
                useLabelAsPlaceholder = true,
                singleLine = true,
            )
            Spacer(Modifier.height(spacing.md))
            TextField(
                value = form.baseUrl,
                onValueChange = { onAction(AiSettingsAction.UpdateForm(form.copy(baseUrl = it))) },
                modifier = Modifier.fillMaxWidth(),
                label = "Base URL（OpenAI 兼容接口）",
                useLabelAsPlaceholder = true,
                singleLine = true,
            )
            Spacer(Modifier.height(spacing.md))
            TextField(
                value = form.model,
                onValueChange = { onAction(AiSettingsAction.UpdateForm(form.copy(model = it))) },
                modifier = Modifier.fillMaxWidth(),
                label = "Model 名称",
                useLabelAsPlaceholder = true,
                singleLine = true,
            )
            Spacer(Modifier.height(spacing.md))
            TextField(
                value = form.apiKey,
                onValueChange = { onAction(AiSettingsAction.UpdateForm(form.copy(apiKey = it))) },
                modifier = Modifier.fillMaxWidth(),
                label = if (editing && state.editingHasExistingApiKey) {
                    "API Key（留空保持现有 Key 不变）"
                } else {
                    "API Key"
                },
                useLabelAsPlaceholder = true,
                singleLine = true,
                visualTransformation = if (form.showApiKey) {
                    VisualTransformation.None
                } else {
                    PasswordVisualTransformation()
                },
            )
            Spacer(Modifier.height(spacing.sm))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
            ) {
                TextButton(
                    text = if (form.showApiKey) "隐藏 Key" else "显示 Key",
                    onClick = { onAction(AiSettingsAction.ToggleApiKeyVisibility) },
                    colors = ButtonDefaults.textButtonColors(),
                )
            }
            if (editing && state.editingHasExistingApiKey) {
                Text(
                    text = "留空表示保持现有 Key 不变；填入新值会覆盖已保存的 Key。",
                    style = MiuixTheme.textStyles.footnote2,
                    color = colorScheme.onSurfaceVariantSummary,
                )
                Spacer(Modifier.height(spacing.md))
            }

            SwitchPreference(
                checked = form.enableToolCalling,
                onCheckedChange = {
                    onAction(AiSettingsAction.UpdateForm(form.copy(enableToolCalling = it)))
                },
                title = "启用本地 Tool Calling",
                summary = "允许模型查询你的角色 Box、本期深渊与养成计划摘要",
            )
            Spacer(Modifier.height(spacing.md))
            TextField(
                value = form.customSystemPrompt,
                onValueChange = {
                    onAction(AiSettingsAction.UpdateForm(form.copy(customSystemPrompt = it)))
                },
                modifier = Modifier.fillMaxWidth(),
                label = "自定义系统提示词（可选）",
                useLabelAsPlaceholder = true,
                singleLine = false,
                minLines = 3,
                maxLines = 5,
            )
            if (state.formError != null) {
                Spacer(Modifier.height(spacing.sm))
                Text(
                    text = state.formError,
                    style = MiuixTheme.textStyles.body2,
                    color = colorScheme.error,
                )
            }
            Spacer(Modifier.height(spacing.lg))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TextButton(
                    text = "取消",
                    onClick = { onAction(AiSettingsAction.DismissEditor) },
                    modifier = Modifier.weight(1f),
                    colors = ButtonDefaults.textButtonColors(),
                )
                TextButton(
                    text = if (state.isSaving) "保存中…" else "保存",
                    onClick = { onAction(AiSettingsAction.Save) },
                    modifier = Modifier.weight(1f),
                    colors = ButtonDefaults.textButtonColorsPrimary(),
                )
            }
            Spacer(Modifier.height(spacing.lg))
        }
    }
}

@Composable
private fun AiPresetChip(
    preset: AiProviderPreset,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val colorScheme = MiuixTheme.colorScheme
    val background = if (selected) colorScheme.primaryContainer else colorScheme.surfaceContainerHigh
    val textColor = if (selected) colorScheme.onPrimaryContainer else colorScheme.onSurfaceContainer
    Box(
        modifier = Modifier
            .squircleBackground(color = background, cornerRadius = GsTheme.shapes.chip)
            .then(
                if (selected) {
                    Modifier.squircleBorder(
                        width = 1.dp,
                        color = colorScheme.primary,
                        cornerRadius = GsTheme.shapes.chip,
                    )
                } else {
                    Modifier
                },
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 6.dp),
    ) {
        Text(
            text = preset.displayName,
            style = MiuixTheme.textStyles.footnote1,
            color = textColor,
            maxLines = 1,
        )
    }
}

private val previewAiConfigs = listOf(
    AiProviderConfig(
        id = "preview-deepseek",
        name = "DeepSeek 主力",
        preset = AiProviderPreset.DEEPSEEK,
        baseUrl = "https://api.deepseek.com/v1",
        model = "deepseek-chat",
        enableToolCalling = true,
        hasApiKey = true,
        isSelected = true,
        updatedAtMillis = 1_766_000_000_000L,
    ),
    AiProviderConfig(
        id = "preview-ollama",
        name = "本地 Ollama",
        preset = AiProviderPreset.OLLAMA,
        baseUrl = "http://127.0.0.1:11434/v1",
        model = "qwen2.5:14b",
        enableToolCalling = false,
        hasApiKey = false,
        isSelected = false,
        updatedAtMillis = 1_765_000_000_000L,
    ),
)

@Preview(name = "AI Settings Empty Light", showBackground = true)
@Composable
private fun AiSettingsEmptyLightPreview() {
    GsPreviewSurface(dark = false) {
        AiSettingsScreen(
            state = AiSettingsUiState(),
            onAction = {},
        )
    }
}

@Preview(name = "AI Settings List Dark", showBackground = true)
@Composable
private fun AiSettingsListDarkPreview() {
    GsTheme(GsThemeConfig(mode = GsThemeMode.Dark)) {
        AiSettingsScreen(
            state = AiSettingsUiState(
                configs = previewAiConfigs,
                activeConfigId = "preview-deepseek",
            ),
            onAction = {},
        )
    }
}

@Preview(name = "AI Settings Editor Light", showBackground = true)
@Composable
private fun AiSettingsEditorLightPreview() {
    GsPreviewSurface(dark = false) {
        AiSettingsScreen(
            state = AiSettingsUiState(
                configs = previewAiConfigs,
                activeConfigId = "preview-deepseek",
                showEditorSheet = true,
                editingConfigId = "preview-deepseek",
                editingHasExistingApiKey = true,
                form = AiProviderForm(
                    name = "DeepSeek 主力",
                    preset = AiProviderPreset.DEEPSEEK,
                    baseUrl = "https://api.deepseek.com/v1",
                    model = "deepseek-chat",
                    enableToolCalling = true,
                ),
            ),
            onAction = {},
        )
    }
}

@Preview(name = "AI Settings Delete Dialog Dark", showBackground = true)
@Composable
private fun AiSettingsDeleteDialogDarkPreview() {
    GsPreviewSurface(dark = true) {
        AiSettingsScreen(
            state = AiSettingsUiState(
                configs = previewAiConfigs,
                activeConfigId = "preview-deepseek",
                pendingDelete = previewAiConfigs.last(),
            ),
            onAction = {},
        )
    }
}
