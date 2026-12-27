package com.mygenshin.feature.assistant

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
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
import com.mygenshin.core.designsystem.theme.GsTheme
import com.mygenshin.core.model.AiModelMetadataCatalog
import com.mygenshin.core.model.AiReasoningEffort
import com.mygenshin.core.model.AiTokenMeter
import com.mygenshin.core.ui.GsChip
import com.mygenshin.core.ui.GsSegmentedTabs
import com.mygenshin.core.ui.gsBottomSheetSurface
import java.util.Locale
import kotlin.math.roundToInt
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.LinearProgressIndicator
import top.yukonga.miuix.kmp.basic.Slider
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.overlay.OverlayBottomSheet
import top.yukonga.miuix.kmp.preference.SwitchPreference
import top.yukonga.miuix.kmp.squircle.squircleBackground
import top.yukonga.miuix.kmp.theme.MiuixTheme
import androidx.compose.foundation.layout.padding

private val MaxOutputPresets: List<Pair<String, Int?>> = listOf(
    "自动" to null,
    "2K" to 2048,
    "4K" to 4096,
    "8K" to 8192,
    "16K" to 16384,
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun AssistantQuickParamsSheet(
    state: AssistantUiState,
    onAction: (AssistantAction) -> Unit,
    onOpenAiSettings: () -> Unit,
) {
    val colorScheme = MiuixTheme.colorScheme
    val spacing = GsTheme.spacing
    val active = state.activeConfig
    val options = state.generationOptions
    var expanded by remember(state.showQuickParamsSheet, active?.id) { mutableStateOf(false) }

    OverlayBottomSheet(
        show = state.showQuickParamsSheet,
        title = "模型与生成参数",
        onDismissRequest = { onAction(AssistantAction.DismissQuickParamsSheet) },
        surface = gsBottomSheetSurface(),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 560.dp)
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding(),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            // 0. Live Session Context Usage Meter
            if (state.messages.isNotEmpty()) {
                val estimatedSessionTokens = remember(state.messages) {
                    state.messages.sumOf { msg ->
                        msg.completionTokens ?: AiTokenMeter.estimateTokens(msg.content)
                    } + 1_200 // system prompt overhead
                }
                val contextCap = (active?.contextLength ?: 128_000).coerceAtLeast(4_096)
                val ratio = (estimatedSessionTokens.toFloat() / contextCap.toFloat()).coerceIn(0f, 1f)
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .squircleBackground(colorScheme.surfaceContainerHigh, GsTheme.shapes.cardInner)
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "本会话上下文估算",
                            style = MiuixTheme.textStyles.footnote1,
                            color = colorScheme.onSurfaceVariantSummary,
                        )
                        Text(
                            text = "~${AiModelMetadataCatalog.formatTokenCount(estimatedSessionTokens)} / ${AiModelMetadataCatalog.formatTokenCount(contextCap)}",
                            style = GsTheme.typography.numberCaption,
                            color = if (ratio > 0.8f) colorScheme.error else colorScheme.primary,
                        )
                    }
                    LinearProgressIndicator(
                        progress = ratio,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }

            // 1. Provider switcher
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "AI 服务商",
                    style = GsTheme.emphasized(MiuixTheme.textStyles.subtitle, FontWeight.SemiBold),
                    color = colorScheme.onSurface,
                )
                TextButton(
                    text = "管理配置",
                    onClick = {
                        onAction(AssistantAction.DismissQuickParamsSheet)
                        onOpenAiSettings()
                    },
                    minHeight = 40.dp,
                    insideMargin = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                    colors = ButtonDefaults.textButtonColors(),
                )
            }

            if (state.allConfigs.isEmpty()) {
                Text(
                    text = "尚未添加 AI 服务商，请点击右上角「管理配置」添加。",
                    style = MiuixTheme.textStyles.body2,
                    color = colorScheme.onSurfaceVariantSummary,
                )
            } else {
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    state.allConfigs.forEach { cfg ->
                        GsChip(
                            label = cfg.name,
                            selected = cfg.id == active?.id,
                            onClick = { onAction(AssistantAction.SelectProvider(cfg.id)) },
                        )
                    }
                }
            }

            // 2. Quick Model switcher
            if (active != null) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "当前模型",
                            style = GsTheme.emphasized(MiuixTheme.textStyles.subtitle, FontWeight.SemiBold),
                            color = colorScheme.onSurface,
                        )
                        Text(
                            text = active.model.ifBlank { "未选择" },
                            style = MiuixTheme.textStyles.footnote1,
                            color = colorScheme.primary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    TextButton(
                        text = if (state.isFetchingModels) "拉取中…" else "拉取模型列表",
                        onClick = { onAction(AssistantAction.FetchQuickModels) },
                        enabled = !state.isFetchingModels,
                        minHeight = 40.dp,
                        insideMargin = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                        colors = ButtonDefaults.textButtonColors(),
                    )
                }

                if (state.quickParamsError != null) {
                    Text(
                        text = state.quickParamsError,
                        style = MiuixTheme.textStyles.footnote1,
                        color = colorScheme.error,
                    )
                }

                if (state.discoveredModels.isNotEmpty()) {
                    val models = remember(active.model, state.discoveredModels) {
                        state.discoveredModels.sortedByDescending { it.id == active.model }
                    }
                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        (if (expanded) models else models.take(3)).forEach { model ->
                            GsChip(
                                label = model.id,
                                selected = model.id == active.model,
                                onClick = { onAction(AssistantAction.SelectQuickModel(model)) },
                            )
                        }
                    }
                    if (models.size > 3) {
                        TextButton(
                            text = if (expanded) "收起" else "展开全部模型（${models.size}）",
                            modifier = Modifier.heightIn(min = 40.dp),
                            onClick = { expanded = !expanded },
                        )
                    }
                }
            }

            // 3. Output verbosity mode (decoupled from model reasoning effort)
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = "回复详略模式",
                    style = GsTheme.emphasized(MiuixTheme.textStyles.subtitle, FontWeight.SemiBold),
                    color = colorScheme.onSurface,
                )
                GsSegmentedTabs(
                    tabs = listOf("简洁", "详细"),
                    selectedIndex = if (options.detailedOutput) 1 else 0,
                    onSelect = { onAction(AssistantAction.SetDetailedOutput(it == 1)) },
                )
            }

            // 4. Reasoning effort
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = "思考强度（reasoning_effort）",
                    style = GsTheme.emphasized(MiuixTheme.textStyles.subtitle, FontWeight.SemiBold),
                    color = colorScheme.onSurface,
                )
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    AiReasoningEffort.entries.forEach { effort ->
                        GsChip(
                            label = effort.displayName,
                            selected = options.reasoningEffort == effort,
                            onClick = { onAction(AssistantAction.SetReasoningEffort(effort)) },
                        )
                    }
                }
            }

            // 5. Temperature, Max Output Tokens, Tool Calling
            if (active != null) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "采样温度（Temperature）",
                            style = GsTheme.emphasized(MiuixTheme.textStyles.subtitle, FontWeight.SemiBold),
                            color = colorScheme.onSurface,
                        )
                        Text(
                            text = String.format(Locale.US, "%.2f", active.temperature),
                            style = GsTheme.typography.numberBody,
                            color = colorScheme.primary,
                        )
                    }
                    Slider(
                        value = active.temperature.coerceIn(0f, 1.5f),
                        onValueChange = { raw ->
                            val snapped = (raw * 20f).roundToInt() / 20f
                            if (snapped != active.temperature) {
                                onAction(AssistantAction.SetTemperature(snapped))
                            }
                        },
                        valueRange = 0f..1.5f,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }

                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = "最大输出 Token",
                        style = GsTheme.emphasized(MiuixTheme.textStyles.subtitle, FontWeight.SemiBold),
                        color = colorScheme.onSurface,
                    )
                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        MaxOutputPresets.forEach { (label, tokens) ->
                            GsChip(
                                label = label,
                                selected = active.maxOutputTokens == tokens,
                                onClick = { onAction(AssistantAction.SetMaxOutputTokens(tokens)) },
                            )
                        }
                    }
                }

                SwitchPreference(
                    title = "启用本地工具与 PTC 沙盒",
                    summary = "允许模型查询图鉴、Enka 面板并生成交互式 GenUI 卡片",
                    checked = active.enableToolCalling,
                    onCheckedChange = { onAction(AssistantAction.SetEnableToolCalling(it)) },
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = if (state.selectedContextChips.isEmpty()) {
                        "附加特定角色或本地上下文（输入 @ 也可呼出）"
                    } else {
                        "已附加 ${state.selectedContextChips.size} 项上下文"
                    },
                    style = MiuixTheme.textStyles.footnote1,
                    color = colorScheme.onSurfaceVariantSummary,
                    modifier = Modifier.weight(1f),
                )
                TextButton(
                    text = "选择上下文",
                    onClick = {
                        onAction(AssistantAction.DismissQuickParamsSheet)
                        onAction(AssistantAction.OpenContextPickerSheet)
                    },
                    minHeight = 40.dp,
                    insideMargin = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                    colors = ButtonDefaults.textButtonColors(),
                )
            }

            Spacer(Modifier.height(spacing.sm))
        }
    }
}
