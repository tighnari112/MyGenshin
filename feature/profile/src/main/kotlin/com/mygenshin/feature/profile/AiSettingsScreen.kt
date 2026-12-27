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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.itos.coui.icon.Icon as CouiIcon
import com.mygenshin.core.designsystem.icon.GsIcons
import com.mygenshin.core.designsystem.theme.GsTheme
import com.mygenshin.core.designsystem.theme.gsClip
import com.mygenshin.core.designsystem.theme.gsBackground
import com.mygenshin.core.designsystem.theme.gsBorder
import com.mygenshin.core.ui.GsText
import com.mygenshin.core.ui.GsTextButton
import com.mygenshin.core.ui.GsIconButton
import com.mygenshin.core.ui.GsSlider
import com.mygenshin.core.ui.GsInfiniteProgressIndicator
import com.mygenshin.core.ui.GsSwitchPreference
import com.mygenshin.core.ui.GsBottomSheet
import com.mygenshin.core.ui.GsDialog
import com.itos.coui.layout.Scaffold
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
import com.mygenshin.core.ui.GsTextField
import com.mygenshin.core.ui.gsDigitsOnlyTransformation
import com.mygenshin.core.ui.rememberGsCopyText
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
    Scaffold(containerColor = GsTheme.colorScheme.surface) { innerPadding ->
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

        val pendingDelete = state.pendingDelete
        GsDialog(
            show = pendingDelete != null,
            title = "删除服务商配置",
            summary = pendingDelete
                ?.let { "确认删除「${it.name}」？对应的 API Key 也会从本机安全存储中清除。" }
                .orEmpty(),
            onDismissRequest = { onAction(AiSettingsAction.DismissDelete) },
            confirmText = "删除",
            confirmDanger = true,
            onConfirm = {
                if (pendingDelete != null) {
                    onAction(AiSettingsAction.ConfirmDelete(pendingDelete.id))
                }
            },
            dismissText = "取消",
        )
    }
}

@Composable
private fun PrivacyNoticeCard() {
    val colorScheme = GsTheme.colorScheme
    GsCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            GsText(
                text = "隐私与数据安全",
                style = GsTheme.emphasized(GsTheme.textStyles.main, FontWeight.Medium),
                color = colorScheme.onSurface,
            )
        }
        Spacer(Modifier.height(GsTheme.spacing.sm))
        GsText(
            text = "API Key 仅通过 Android Keystore AES-256-GCM 加密保存在本机，客户端直连你配置的服务商接口。",
            style = GsTheme.textStyles.body2,
            color = colorScheme.onSurfaceVariantSummary,
        )
        Spacer(Modifier.height(GsTheme.spacing.xs))
        GsText(
            text = "对话仅发送你输入的文本、主动勾选的上下文标签或本地工具查询结果摘要，绝不会发送你的米游社 Cookie 或 SToken。",
            style = GsTheme.textStyles.body2,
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
    val colorScheme = GsTheme.colorScheme
    GsCard {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                GsText(
                    text = config.name,
                    style = GsTheme.emphasized(GsTheme.textStyles.main, FontWeight.Medium),
                    color = colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                GsText(
                    text = config.preset.displayName,
                    style = GsTheme.textStyles.footnote2,
                    color = colorScheme.onSurfaceVariantSummary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (isActive) {
                Box(
                    modifier = Modifier
                        .gsBackground(
                            color = colorScheme.primaryContainer,
                            cornerRadius = GsTheme.shapes.chip,
                        )
                        .padding(horizontal = 10.dp, vertical = 4.dp),
                ) {
                    GsText(
                        text = "当前启用",
                        style = GsTheme.textStyles.footnote2,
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
                GsTextButton(
                    text = "启用",
                    onClick = { onAction(AiSettingsAction.SelectConfig(config.id)) },
                    primary = true,
                )
            }
            GsTextButton(
                text = "编辑",
                onClick = { onAction(AiSettingsAction.OpenEdit(config)) },
            )
            GsTextButton(
                text = "删除",
                onClick = { onAction(AiSettingsAction.RequestDelete(config)) },
            )
        }
    }
}

@Composable
private fun AiConfigInfoLine(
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
            style = GsTheme.textStyles.footnote2,
            color = colorScheme.onSurfaceVariantSummary,
            maxLines = 1,
        )
        Spacer(Modifier.width(6.dp))
        GsText(
            text = value,
            modifier = Modifier.weight(1f),
            style = GsTheme.textStyles.footnote2,
            color = colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun CopyableErrorBanner(message: String) {
    val colorScheme = GsTheme.colorScheme
    val copyText = rememberGsCopyText("AiSettingsError")
    var copied by remember(message) { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .gsBackground(colorScheme.errorContainer, GsTheme.shapes.cardInner)
            .padding(horizontal = 12.dp, vertical = 10.dp),
    ) {
        SelectionContainer {
            GsText(
                text = message,
                modifier = Modifier.fillMaxWidth(),
                style = GsTheme.textStyles.footnote1,
                color = colorScheme.onErrorContainer,
            )
        }
        Spacer(Modifier.height(6.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.End,
        ) {
            GsText(
                text = if (copied) "已复制" else "复制错误",
                modifier = Modifier
                    .gsClip(GsTheme.shapes.tag)
                    .clickable {
                        copyText(message)
                        copied = true
                    }
                    .padding(horizontal = 8.dp, vertical = 4.dp),
                style = GsTheme.textStyles.footnote2.copy(fontWeight = FontWeight.Medium),
                color = colorScheme.onErrorContainer,
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun AiConfigStatusTag(text: String) {
    val colorScheme = GsTheme.colorScheme
    Box(
        modifier = Modifier
            .gsBackground(
                color = colorScheme.surfaceContainerHigh,
                cornerRadius = GsTheme.shapes.tag,
            )
            .padding(horizontal = 8.dp, vertical = 3.dp),
    ) {
        GsText(
            text = text,
            style = GsTheme.textStyles.footnote2.copy(fontFeatureSettings = "tnum"),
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
    val colorScheme = GsTheme.colorScheme
    val form = state.form
    val editing = state.isEditing
    val strictReasoning = form.supportsReasoning &&
        AiModelMetadataCatalog.isStrictOpenAiReasoningModel(form.model)

    GsBottomSheet(
        show = state.showEditorSheet,
        title = if (editing) "编辑 AI 服务商" else "新增 AI 服务商",
        onDismissRequest = { onAction(AiSettingsAction.DismissEditor) },
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 600.dp)
                .verticalScroll(rememberScrollState())
                .imePadding(),
        ) {
            GsText(
                text = "服务商预设",
                style = GsTheme.emphasized(GsTheme.textStyles.footnote1, FontWeight.Medium),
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

            GsTextField(
                value = form.name,
                onValueChange = { onAction(AiSettingsAction.UpdateForm(form.copy(name = it))) },
                modifier = Modifier.fillMaxWidth(),
                label = "配置名称",
                useLabelAsPlaceholder = true,
                singleLine = true,
            )
            Spacer(Modifier.height(spacing.md))

            GsTextField(
                value = form.baseUrl,
                onValueChange = { onAction(AiSettingsAction.UpdateForm(form.copy(baseUrl = it))) },
                modifier = Modifier.fillMaxWidth(),
                label = "Base URL（如 https://api.deepseek.com/v1）",
                useLabelAsPlaceholder = true,
                singleLine = true,
            )
            Spacer(Modifier.height(spacing.md))

            GsTextField(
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
                passwordMasked = !form.showApiKey,
                trailingIcon = {
                    GsIconButton(
                        onClick = { onAction(AiSettingsAction.ToggleApiKeyVisibility) },
                    ) {
                        CouiIcon(
                            modifier = Modifier.size(20.dp),
                            imageVector = if (form.showApiKey) {
                                GsIcons.VisibilityOff
                            } else {
                                GsIcons.VisibilityOn
                            },
                            contentDescription = if (form.showApiKey) "隐藏 API Key" else "显示 API Key",
                            tint = colorScheme.onSurfaceVariantSummary,
                        )
                    }
                },
            )
            if (form.originChanged && form.apiKey.isBlank()) {
                Spacer(Modifier.height(spacing.xs))
                GsText(
                    text = "服务商地址已变更。若新地址需要 API Key，请重新输入。",
                    style = GsTheme.textStyles.footnote2,
                    color = colorScheme.onSurfaceVariantSummary,
                )
            } else if (editing && state.editingHasExistingApiKey) {
                Spacer(Modifier.height(spacing.xs))
                GsText(
                    text = "留空保持现有 Key 不变；可直接点击下方「获取模型」复用已保存的 Key。",
                    style = GsTheme.textStyles.footnote2,
                    color = colorScheme.onSurfaceVariantSummary,
                )
            }
            Spacer(Modifier.height(spacing.md))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(spacing.sm),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                GsTextField(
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
                GsTextButton(
                    text = if (state.isFetchingModels) "获取中…" else "获取模型",
                    onClick = { onAction(AiSettingsAction.FetchModels) },
                    enabled = !state.isFetchingModels,
                    minHeight = 48.dp,
                    insideMargin = PaddingValues(horizontal = 14.dp, vertical = 12.dp),
                    primary = true,
                )
            }

            if (state.isFetchingModels) {
                Spacer(Modifier.height(spacing.xs))
                GsInfiniteProgressIndicator(Modifier.fillMaxWidth())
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
            GsSwitchPreference(
                checked = form.enableToolCalling,
                onCheckedChange = {
                    onAction(AiSettingsAction.UpdateForm(form.copy(enableToolCalling = it)))
                },
                title = "启用本地 Tool Calling",
                summary = "允许模型查询你的角色 Box、本期深渊与养成计划摘要",
            )
            Spacer(Modifier.height(spacing.md))
            GsTextField(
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
                GsTextButton(
                    text = "取消",
                    onClick = { onAction(AiSettingsAction.DismissEditor) },
                    modifier = Modifier.weight(1f),
                )
                GsTextButton(
                    text = if (state.isSaving) "保存中…" else "保存",
                    onClick = { onAction(AiSettingsAction.Save) },
                    modifier = Modifier.weight(1f),
                    primary = true,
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
    val colorScheme = GsTheme.colorScheme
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
            .gsBackground(colorScheme.surfaceContainerHigh, GsTheme.shapes.cardInner)
            .padding(spacing.md),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .gsClip(GsTheme.shapes.tag)
                .clickable(onClick = onToggleExpanded)
                .padding(vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            GsText(
                text = "已获取 ${models.size} 个可用模型",
                modifier = Modifier.weight(1f),
                style = GsTheme.emphasized(GsTheme.textStyles.footnote1, FontWeight.Medium),
                color = colorScheme.onSurface,
            )
            GsText(
                text = if (expanded) "收起" else "展开选择",
                style = GsTheme.textStyles.footnote2,
                color = colorScheme.primary,
            )
        }
        if (expanded) {
            if (models.size > 6) {
                Spacer(Modifier.height(spacing.sm))
                GsTextField(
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
                    GsText(
                        text = "没有匹配的模型",
                        style = GsTheme.textStyles.footnote2,
                        color = colorScheme.onSurfaceVariantSummary,
                        modifier = Modifier.padding(vertical = spacing.sm),
                    )
                } else {
                    filtered.forEach { item ->
                        val isSelected = item.id.equals(selectedModelId.trim(), ignoreCase = true)
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .gsClip(GsTheme.shapes.tag)
                                .gsBackground(
                                    color = if (isSelected) {
                                        colorScheme.primaryContainer
                                    } else {
                                        colorScheme.surfaceContainer
                                    },
                                    cornerRadius = GsTheme.shapes.tag,
                                )
                                .then(
                                    if (isSelected) {
                                        Modifier.gsBorder(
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
                            GsText(
                                text = item.id,
                                style = GsTheme.emphasized(
                                    GsTheme.textStyles.footnote1,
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
                                        GsText(
                                            text = badge,
                                            style = GsTheme.textStyles.footnote2.copy(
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
    val colorScheme = GsTheme.colorScheme
    val spacing = GsTheme.spacing
    val sourceLabel = when {
        form.paramsFromServer -> "接口已获取"
        form.paramsAutoDetected -> "已自动匹配"
        else -> "默认"
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .gsBackground(colorScheme.surfaceContainerHigh, GsTheme.shapes.cardInner)
            .padding(spacing.md),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            GsText(
                text = "模型参数",
                style = GsTheme.emphasized(GsTheme.textStyles.footnote1, FontWeight.SemiBold),
                color = colorScheme.onSurface,
            )
            Box(
                modifier = Modifier
                    .gsBackground(
                        color = if (form.paramsAutoDetected || form.paramsFromServer) {
                            colorScheme.primaryContainer
                        } else {
                            colorScheme.surfaceContainer
                        },
                        cornerRadius = GsTheme.shapes.tag,
                    )
                    .padding(horizontal = 8.dp, vertical = 2.dp),
            ) {
                GsText(
                    text = sourceLabel,
                    style = GsTheme.textStyles.footnote2,
                    color = if (form.paramsAutoDetected || form.paramsFromServer) {
                        colorScheme.onPrimaryContainer
                    } else {
                        colorScheme.onSurfaceVariantSummary
                    },
                    maxLines = 1,
                )
            }
            Spacer(Modifier.weight(1f))
            GsText(
                text = "识别参数",
                modifier = Modifier
                    .gsClip(GsTheme.shapes.tag)
                    .clickable(onClick = onAutoDetect)
                    .padding(horizontal = 8.dp, vertical = 4.dp),
                style = GsTheme.textStyles.footnote2.copy(fontWeight = FontWeight.Medium),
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
                GsText(
                    text = ctxPreview,
                    style = GsTheme.textStyles.footnote2,
                    color = colorScheme.onSurfaceVariantSummary,
                    maxLines = 1,
                )
                Spacer(Modifier.height(4.dp))
                GsTextField(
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
                    inputTransformation = remember { gsDigitsOnlyTransformation(8) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                val outPreview = form.parsedMaxOutputTokens?.let {
                    "最大输出 (${AiModelMetadataCatalog.formatTokenCount(it)})"
                } ?: "最大输出 Token"
                GsText(
                    text = outPreview,
                    style = GsTheme.textStyles.footnote2,
                    color = colorScheme.onSurfaceVariantSummary,
                    maxLines = 1,
                )
                Spacer(Modifier.height(4.dp))
                GsTextField(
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
                    inputTransformation = remember { gsDigitsOnlyTransformation(7) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                )
            }
        }

        Spacer(Modifier.height(spacing.md))
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            GsText(
                text = "温度 (Temperature)",
                modifier = Modifier.weight(1f),
                style = GsTheme.textStyles.footnote2,
                color = colorScheme.onSurfaceVariantSummary,
            )
            GsText(
                text = if (strictReasoning) {
                    "推理模型自动管理"
                } else {
                    String.format(Locale.US, "%.1f", form.temperature)
                },
                style = GsTheme.textStyles.footnote1.copy(
                    fontFeatureSettings = "tnum",
                    fontWeight = FontWeight.Medium,
                ),
                color = colorScheme.onSurface,
            )
        }
        if (!strictReasoning) {
            Spacer(Modifier.height(4.dp))
            GsSlider(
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
