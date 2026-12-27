package com.mygenshin.feature.assistant

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.itos.coui.scroll.couiVerticalScroll
import com.mygenshin.core.designsystem.theme.GsTheme
import com.mygenshin.core.model.AiContextChip
import com.mygenshin.core.model.GenshinTextFormatter
import com.mygenshin.core.model.WikiCharacter
import com.mygenshin.core.ui.GsAvatar
import com.mygenshin.core.ui.GsAvatarSize
import com.mygenshin.core.ui.GsBottomSheet
import com.mygenshin.core.ui.GsCheckboxPreference
import com.mygenshin.core.ui.GsChip
import com.mygenshin.core.ui.GsNetworkImage
import com.mygenshin.core.ui.GsText
import com.mygenshin.core.ui.GsTextField

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun AssistantContextPickerSheet(
    show: Boolean,
    state: AssistantUiState,
    onDismiss: () -> Unit,
    onAction: (AssistantAction) -> Unit,
) {
    val colorScheme = GsTheme.colorScheme
    val spacing = GsTheme.spacing
    var query by remember(show) { mutableStateOf("") }

    val selectedCharIds = remember(state.selectedContextChips) {
        state.selectedContextChips
            .filterIsInstance<AiContextChip.Character>()
            .mapTo(HashSet()) { it.characterId }
    }

    val filteredCharacters = remember(state.wikiCharacters, query, selectedCharIds) {
        val trimmed = query.trim()
        state.wikiCharacters
            .asSequence()
            .filter { ch ->
                trimmed.isEmpty() || GenshinTextFormatter.matchesSearch(trimmed, ch.name, ch.route)
            }
            .sortedWith(
                compareByDescending<WikiCharacter> { it.id in selectedCharIds }
                    .thenByDescending { it.rarity.stars }
                    .thenByDescending { it.releaseTimestamp }
                    .thenBy { it.name },
            )
            .take(40)
            .toList()
    }

    GsBottomSheet(
        show = show,
        title = "附加本地上下文",
        onDismissRequest = onDismiss,
        scrollableContent = false,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 540.dp),
            verticalArrangement = Arrangement.spacedBy(spacing.sm),
        ) {
            GsText(
                text = "快捷上下文（随本次提问发送给助手）",
                style = GsTheme.textStyles.footnote1,
                color = colorScheme.onSurfaceVariantSummary,
            )
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                BaseContextChips.forEach { chip ->
                    val selected = state.selectedContextChips.any {
                        contextChipKey(it) == contextChipKey(chip)
                    }
                    GsChip(
                        label = chip.label,
                        selected = selected,
                        onClick = { onAction(AssistantAction.ToggleContextChip(chip)) },
                    )
                }
            }

            Spacer(Modifier.height(2.dp))
            GsTextField(
                value = query,
                onValueChange = { query = it },
                modifier = Modifier.fillMaxWidth(),
                label = "搜索指定角色（名称或拼音）…",
                useLabelAsPlaceholder = true,
                singleLine = true,
            )

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f, fill = false)
                    .couiVerticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                if (filteredCharacters.isEmpty()) {
                    GsText(
                        text = if (state.wikiCharacters.isEmpty()) {
                            "请先同步图鉴元数据以选择角色"
                        } else {
                            "未找到匹配的角色"
                        },
                        style = GsTheme.textStyles.body2,
                        color = colorScheme.onSurfaceVariantSummary,
                        modifier = Modifier.padding(vertical = spacing.md),
                    )
                } else {
                    filteredCharacters.forEach { ch ->
                        val isSelected = ch.id in selectedCharIds
                        GsCheckboxPreference(
                            title = ch.name,
                            checked = isSelected,
                            summary = "${ch.rarity.stars}★ · ${ch.weaponType.displayName}",
                            onCheckedChange = { checked ->
                                if (checked) {
                                    onAction(AssistantAction.AddCharacterContext(ch.id, ch.name))
                                } else {
                                    onAction(AssistantAction.RemoveContextChip(AiContextChip.Character(ch.id, ch.name)))
                                }
                            },
                            iconSize = GsAvatarSize.Small.size,
                            icon = {
                                GsAvatar(
                                    name = ch.name,
                                    rarity = ch.rarity,
                                    element = ch.element,
                                    size = GsAvatarSize.Small,
                                    image = {
                                        GsNetworkImage(icon = ch.icon, contentDescription = null, modifier = Modifier.matchParentSize())
                                    },
                                )
                            },
                        )
                    }
                }
                Spacer(Modifier.height(spacing.sm))
            }
        }
    }
}
