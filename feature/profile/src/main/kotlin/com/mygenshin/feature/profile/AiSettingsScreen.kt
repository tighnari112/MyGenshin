package com.mygenshin.feature.profile

import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.mygenshin.core.designsystem.icon.GsIcons
import com.mygenshin.core.designsystem.theme.GsTheme
import com.mygenshin.core.designsystem.theme.GsThemeConfig
import com.mygenshin.core.designsystem.theme.GsThemeMode
import com.mygenshin.core.model.AiConfigRepository
import com.mygenshin.core.model.AiDiscoveredModel
import com.mygenshin.core.model.AiModelMetadataCatalog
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
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.InfiniteProgressIndicator
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.basic.Slider
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.basic.TextField
import top.yukonga.miuix.kmp.overlay.OverlayBottomSheet
import top.yukonga.miuix.kmp.overlay.OverlayDialog
import top.yukonga.miuix.kmp.preference.SwitchPreference
import top.yukonga.miuix.kmp.squircle.squircleBackground
import top.yukonga.miuix.kmp.squircle.squircleBorder
import top.yukonga.miuix.kmp.squircle.squircleClip
import top.yukonga.miuix.kmp.symbol.SymbolWeights
import top.yukonga.miuix.kmp.symbol.rememberSymbolPainter
import top.yukonga.miuix.kmp.theme.MiuixTheme
import java.util.Locale
import kotlin.math.roundToInt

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
                            description = "支持 DeepSeek、OpenAI、OpenCode Go 及任意 OpenAI 兼容接口",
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

@OptIn(ExperimentalLayoutApi::class)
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
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            config.contextLength?.let { ctx ->
                AiConfigStatusTag(text = "上下文 ${AiModelMetadataCatalog.formatTokenCount(ctx)}")
            }
            config.maxOutputTokens?.let { maxOut ->
                AiConfigStatusTag(text = "输出 ${AiModelMetadataCatalog.formatTokenCount(maxOut)}")
            }
            if (config.supportsReasoning) {
                AiConfigStatusTag(text = "深度思考")
            } else {
                AiConfigStatusTag(text = "温度 ${String.format(Locale.US, "%.1f", config.temperature)}")
            }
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
private fun CopyableErrorBanner(message: String) {
    val colorScheme = MiuixTheme.colorScheme
    val clipboardManager = LocalClipboardManager.current
    var copied by remember(message) { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .squircleBackground(colorScheme.errorContainer, GsTheme.shapes.cardInner)
            .padding(horizontal = 12.dp, vertical = 10.dp),
    ) {
        SelectionContainer {
            Text(
                text = message,
                modifier = Modifier.fillMaxWidth(),
                style = MiuixTheme.textStyles.footnote1,
                color = colorScheme.onErrorContainer,
            )
        }
        Spacer(Modifier.height(6.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.End,
        ) {
            Text(
                text = if (copied) "已复制" else "复制错误",
                modifier = Modifier
                    .squircleClip(GsTheme.shapes.tag)
                    .clickable {
                        clipboardManager.setText(AnnotatedString(message))
                        copied = true
                    }
                    .padding(horizontal = 8.dp, vertical = 4.dp),
                style = MiuixTheme.textStyles.footnote2.copy(fontWeight = FontWeight.Medium),
                color = colorScheme.onErrorContainer,
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun AiConfigStatusTag(text: String) {
    val colorScheme = MiuixTheme.colorScheme
    Box(
        modifier = Modifier
            .squircleBackground(
                color = colorScheme.surfaceContainerHigh,
                cornerRadius = GsTheme.shapes.tag,
            )
            .padding(horizontal = 8.dp, vertical = 3.dp),
    ) {
        Text(
            text = text,
            style = MiuixTheme.textStyles.footnote2.copy(fontFeatureSettings = "tnum"),
            color = colorScheme.onSurfaceContainer,
            maxLines = 1,
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AiProviderEditorSheet(
    state: AiSettingsUiState,
    onAction: (AiSettingsAction) -> Unit,
) {
    val spacing = GsTheme.spacing
    val colorScheme = MiuixTheme.colorScheme
    val form = state.form
    val editing = state.isEditing
    val strictReasoning = form.supportsReasoning &&
        AiModelMetadataCatalog.isStrictOpenAiReasoningModel(form.model)

    OverlayBottomSheet(
        show = state.showEditorSheet,
        title = if (editing) "编辑 AI 服务商" else "新增 AI 服务商",
        onDismissRequest = { onAction(AiSettingsAction.DismissEditor) },
        surface = gsBottomSheetSurface(),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 600.dp)
                .verticalScroll(rememberScrollState())
                .imePadding(),
        ) {
            Text(
                text = "服务商预设",
                style = GsTheme.emphasized(MiuixTheme.textStyles.footnote1, FontWeight.Medium),
                color = colorScheme.onSurface,
            )
            Spacer(Modifier.height(spacing.sm))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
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
                label = "Base URL（如 https://api.deepseek.com/v1）",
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
                trailingIcon = {
                    IconButton(
                        onClick = { onAction(AiSettingsAction.ToggleApiKeyVisibility) },
                    ) {
                        Icon(
                            painter = rememberSymbolPainter(
                                symbol = if (form.showApiKey) {
                                    GsIcons.VisibilityOff
                                } else {
                                    GsIcons.VisibilityOn
                                },
                                weight = SymbolWeights.Regular,
                            ),
                            contentDescription = if (form.showApiKey) "隐藏 API Key" else "显示 API Key",
                            modifier = Modifier.size(20.dp),
                            tint = colorScheme.onSurfaceVariantSummary,
                        )
                    }
                },
            )
            if (form.originChanged && form.apiKey.isBlank()) {
                Spacer(Modifier.height(spacing.xs))
                Text(
                    text = "服务商地址已变更。若新地址需要 API Key，请重新输入。",
                    style = MiuixTheme.textStyles.footnote2,
                    color = colorScheme.onSurfaceVariantSummary,
                )
            } else if (editing && state.editingHasExistingApiKey) {
                Spacer(Modifier.height(spacing.xs))
                Text(
                    text = "留空保持现有 Key 不变；可直接点击下方「获取模型」复用已保存的 Key。",
                    style = MiuixTheme.textStyles.footnote2,
                    color = colorScheme.onSurfaceVariantSummary,
                )
            }
            Spacer(Modifier.height(spacing.md))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(spacing.sm),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TextField(
                    value = form.model,
                    onValueChange = {
                        onAction(
                            AiSettingsAction.UpdateForm(
                                form.copy(
                                    model = it,
                                    paramsAutoDetected = false,
                                    paramsFromServer = false,
                                ),
                            ),
                        )
                    },
                    modifier = Modifier.weight(1f),
                    label = "Model 名称",
                    useLabelAsPlaceholder = true,
                    singleLine = true,
                )
                TextButton(
                    text = if (state.isFetchingModels) "获取中…" else "获取模型",
                    onClick = { onAction(AiSettingsAction.FetchModels) },
                    enabled = !state.isFetchingModels,
                    minHeight = 48.dp,
                    insideMargin = PaddingValues(horizontal = 14.dp, vertical = 12.dp),
                    colors = ButtonDefaults.textButtonColorsPrimary(),
                )
            }

            if (state.isFetchingModels) {
                Spacer(Modifier.height(spacing.xs))
                InfiniteProgressIndicator(Modifier.fillMaxWidth())
            }
            if (state.modelsFetchError != null) {
                Spacer(Modifier.height(spacing.xs))
                CopyableErrorBanner(message = state.modelsFetchError)
            }

            if (state.availableModels.isNotEmpty()) {
                Spacer(Modifier.height(spacing.sm))
                DiscoveredModelsPanel(
                    models = state.availableModels,
                    selectedModelId = form.model,
                    searchQuery = state.modelSearchQuery,
                    expanded = state.showModelList,
                    onToggleExpanded = { onAction(AiSettingsAction.ToggleModelList) },
                    onSearchQueryChange = { onAction(AiSettingsAction.UpdateModelSearchQuery(it)) },
                    onSelectModel = { onAction(AiSettingsAction.SelectDiscoveredModel(it)) },
                )
            }

            Spacer(Modifier.height(spacing.md))
            ModelParametersPanel(
                form = form,
                strictReasoning = strictReasoning,
                onUpdateForm = { onAction(AiSettingsAction.UpdateForm(it)) },
                onAutoDetect = { onAction(AiSettingsAction.AutoDetectModelParams) },
            )

            Spacer(Modifier.height(spacing.md))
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
                CopyableErrorBanner(message = state.formError)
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

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DiscoveredModelsPanel(
    models: List<AiDiscoveredModel>,
    selectedModelId: String,
    searchQuery: String,
    expanded: Boolean,
    onToggleExpanded: () -> Unit,
    onSearchQueryChange: (String) -> Unit,
    onSelectModel: (AiDiscoveredModel) -> Unit,
) {
    val colorScheme = MiuixTheme.colorScheme
    val spacing = GsTheme.spacing
    val filtered = remember(models, searchQuery) {
        val q = searchQuery.trim().lowercase(Locale.ROOT)
        if (q.isEmpty()) models else models.filter {
            it.id.lowercase(Locale.ROOT).contains(q) ||
                it.ownedBy.lowercase(Locale.ROOT).contains(q)
        }
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .squircleBackground(colorScheme.surfaceContainerHigh, GsTheme.shapes.cardInner)
            .padding(spacing.md),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .squircleClip(GsTheme.shapes.tag)
                .clickable(onClick = onToggleExpanded)
                .padding(vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "已获取 ${models.size} 个可用模型",
                modifier = Modifier.weight(1f),
                style = GsTheme.emphasized(MiuixTheme.textStyles.footnote1, FontWeight.Medium),
                color = colorScheme.onSurface,
            )
            Text(
                text = if (expanded) "收起" else "展开选择",
                style = MiuixTheme.textStyles.footnote2,
                color = colorScheme.primary,
            )
        }
        if (expanded) {
            if (models.size > 6) {
                Spacer(Modifier.height(spacing.sm))
                TextField(
                    value = searchQuery,
                    onValueChange = onSearchQueryChange,
                    modifier = Modifier.fillMaxWidth(),
                    insideMargin = DpSize(12.dp, 9.dp),
                    cornerRadius = 12.dp,
                    label = "筛选模型名称…",
                    useLabelAsPlaceholder = true,
                    singleLine = true,
                )
            }
            Spacer(Modifier.height(spacing.sm))
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 220.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                if (filtered.isEmpty()) {
                    Text(
                        text = "没有匹配的模型",
                        style = MiuixTheme.textStyles.footnote2,
                        color = colorScheme.onSurfaceVariantSummary,
                        modifier = Modifier.padding(vertical = spacing.sm),
                    )
                } else {
                    filtered.forEach { item ->
                        val isSelected = item.id.equals(selectedModelId.trim(), ignoreCase = true)
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .squircleClip(GsTheme.shapes.tag)
                                .squircleBackground(
                                    color = if (isSelected) {
                                        colorScheme.primaryContainer
                                    } else {
                                        colorScheme.surfaceContainer
                                    },
                                    cornerRadius = GsTheme.shapes.tag,
                                )
                                .then(
                                    if (isSelected) {
                                        Modifier.squircleBorder(
                                            width = 1.dp,
                                            color = colorScheme.primary,
                                            cornerRadius = GsTheme.shapes.tag,
                                        )
                                    } else {
                                        Modifier
                                    },
                                )
                                .clickable { onSelectModel(item) }
                                .padding(horizontal = 10.dp, vertical = 8.dp),
                        ) {
                            Text(
                                text = item.id,
                                style = GsTheme.emphasized(
                                    MiuixTheme.textStyles.footnote1,
                                    if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                                ),
                                color = if (isSelected) {
                                    colorScheme.onPrimaryContainer
                                } else {
                                    colorScheme.onSurface
                                },
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            val badges = buildList {
                                item.contextLength?.let {
                                    add("上下文 ${AiModelMetadataCatalog.formatTokenCount(it)}")
                                }
                                item.maxOutputTokens?.let {
                                    add("输出 ${AiModelMetadataCatalog.formatTokenCount(it)}")
                                }
                                if (item.supportsReasoning) add("思考")
                                if (item.supportsVision) add("视觉")
                                if (item.supportsToolCalling == true) add("工具")
                            }
                            if (badges.isNotEmpty()) {
                                Spacer(Modifier.height(3.dp))
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp),
                                ) {
                                    badges.forEach { badge ->
                                        Text(
                                            text = badge,
                                            style = MiuixTheme.textStyles.footnote2.copy(
                                                fontFeatureSettings = "tnum",
                                            ),
                                            color = if (isSelected) {
                                                colorScheme.onPrimaryContainer
                                            } else {
                                                colorScheme.onSurfaceVariantSummary
                                            },
                                            maxLines = 1,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ModelParametersPanel(
    form: AiProviderForm,
    strictReasoning: Boolean,
    onUpdateForm: (AiProviderForm) -> Unit,
    onAutoDetect: () -> Unit,
) {
    val colorScheme = MiuixTheme.colorScheme
    val spacing = GsTheme.spacing
    val sourceLabel = when {
        form.paramsFromServer -> "接口已获取"
        form.paramsAutoDetected -> "已自动匹配"
        else -> "默认"
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .squircleBackground(colorScheme.surfaceContainerHigh, GsTheme.shapes.cardInner)
            .padding(spacing.md),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = "模型参数",
                style = GsTheme.emphasized(MiuixTheme.textStyles.footnote1, FontWeight.SemiBold),
                color = colorScheme.onSurface,
            )
            Box(
                modifier = Modifier
                    .squircleBackground(
                        color = if (form.paramsAutoDetected || form.paramsFromServer) {
                            colorScheme.primaryContainer
                        } else {
                            colorScheme.surfaceContainer
                        },
                        cornerRadius = GsTheme.shapes.tag,
                    )
                    .padding(horizontal = 8.dp, vertical = 2.dp),
            ) {
                Text(
                    text = sourceLabel,
                    style = MiuixTheme.textStyles.footnote2,
                    color = if (form.paramsAutoDetected || form.paramsFromServer) {
                        colorScheme.onPrimaryContainer
                    } else {
                        colorScheme.onSurfaceVariantSummary
                    },
                    maxLines = 1,
                )
            }
            Spacer(Modifier.weight(1f))
            Text(
                text = "识别参数",
                modifier = Modifier
                    .squircleClip(GsTheme.shapes.tag)
                    .clickable(onClick = onAutoDetect)
                    .padding(horizontal = 8.dp, vertical = 4.dp),
                style = MiuixTheme.textStyles.footnote2.copy(fontWeight = FontWeight.Medium),
                color = colorScheme.primary,
                maxLines = 1,
            )
        }

        if (form.supportsReasoning || form.supportsVision) {
            Spacer(Modifier.height(spacing.xs))
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                if (form.supportsReasoning) {
                    AiConfigStatusTag(text = "支持深度思考")
                }
                if (form.supportsVision) {
                    AiConfigStatusTag(text = "支持多模态视觉")
                }
            }
        }

        Spacer(Modifier.height(spacing.sm))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(spacing.sm),
        ) {
            Column(modifier = Modifier.weight(1f)) {
                val ctxPreview = form.parsedContextLength?.let {
                    "上下文 (${AiModelMetadataCatalog.formatTokenCount(it)})"
                } ?: "上下文窗口"
                Text(
                    text = ctxPreview,
                    style = MiuixTheme.textStyles.footnote2,
                    color = colorScheme.onSurfaceVariantSummary,
                    maxLines = 1,
                )
                Spacer(Modifier.height(4.dp))
                TextField(
                    value = form.contextLengthInput,
                    onValueChange = { raw ->
                        val digits = raw.filter { it.isDigit() }.take(8)
                        onUpdateForm(form.copy(contextLengthInput = digits))
                    },
                    modifier = Modifier.fillMaxWidth(),
                    insideMargin = DpSize(12.dp, 10.dp),
                    cornerRadius = 12.dp,
                    label = "自动",
                    useLabelAsPlaceholder = true,
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                val outPreview = form.parsedMaxOutputTokens?.let {
                    "最大输出 (${AiModelMetadataCatalog.formatTokenCount(it)})"
                } ?: "最大输出 Token"
                Text(
                    text = outPreview,
                    style = MiuixTheme.textStyles.footnote2,
                    color = colorScheme.onSurfaceVariantSummary,
                    maxLines = 1,
                )
                Spacer(Modifier.height(4.dp))
                TextField(
                    value = form.maxOutputTokensInput,
                    onValueChange = { raw ->
                        val digits = raw.filter { it.isDigit() }.take(7)
                        onUpdateForm(form.copy(maxOutputTokensInput = digits))
                    },
                    modifier = Modifier.fillMaxWidth(),
                    insideMargin = DpSize(12.dp, 10.dp),
                    cornerRadius = 12.dp,
                    label = "自动",
                    useLabelAsPlaceholder = true,
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                )
            }
        }

        Spacer(Modifier.height(spacing.md))
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "温度 (Temperature)",
                modifier = Modifier.weight(1f),
                style = MiuixTheme.textStyles.footnote2,
                color = colorScheme.onSurfaceVariantSummary,
            )
            Text(
                text = if (strictReasoning) {
                    "推理模型自动管理"
                } else {
                    String.format(Locale.US, "%.1f", form.temperature)
                },
                style = MiuixTheme.textStyles.footnote1.copy(
                    fontFeatureSettings = "tnum",
                    fontWeight = FontWeight.Medium,
                ),
                color = colorScheme.onSurface,
            )
        }
        if (!strictReasoning) {
            Spacer(Modifier.height(4.dp))
            Slider(
                value = form.temperature.coerceIn(0f, 2f),
                onValueChange = { raw ->
                    val snapped = (raw * 10f).roundToInt() / 10f
                    onUpdateForm(form.copy(temperature = snapped))
                },
                valueRange = 0f..2f,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

private val previewAiConfigs = listOf(
    AiProviderConfig(
        id = "preview-deepseek",
        name = "DeepSeek",
        preset = AiProviderPreset.DEEPSEEK,
        baseUrl = "https://api.deepseek.com/v1",
        model = "deepseek-chat",
        temperature = 0.7f,
        contextLength = 128_000,
        maxOutputTokens = 8_192,
        enableToolCalling = true,
        hasApiKey = true,
        isSelected = true,
        updatedAtMillis = 1_766_000_000_000L,
    ),
    AiProviderConfig(
        id = "preview-opencode-go",
        name = "OpenCode Go",
        preset = AiProviderPreset.OPENCODE_GO,
        baseUrl = "https://opencode.ai/inference/go/openai/v1",
        model = "deepseek-v4.1-flash",
        temperature = 0.7f,
        contextLength = 256_000,
        maxOutputTokens = 16_384,
        enableToolCalling = true,
        hasApiKey = true,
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
                form = AiProviderForm().applyPreset(AiProviderPreset.OPENCODE_GO),
                availableModels = listOf(
                    AiDiscoveredModel(
                        id = "deepseek-v4.1-flash",
                        contextLength = 256_000,
                        maxOutputTokens = 16_384,
                        recommendedTemperature = 0.7f,
                        supportsToolCalling = true,
                    ),
                    AiDiscoveredModel(
                        id = "kimi-k2.7-code",
                        contextLength = 256_000,
                        maxOutputTokens = 16_384,
                        recommendedTemperature = 0.6f,
                        supportsToolCalling = true,
                        supportsReasoning = true,
                    ),
                ),
                showModelList = true,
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
