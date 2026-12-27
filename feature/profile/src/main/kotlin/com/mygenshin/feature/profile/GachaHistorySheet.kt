package com.mygenshin.feature.profile

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.mygenshin.core.designsystem.theme.GsTheme
import com.mygenshin.core.designsystem.theme.gsBackground
import com.mygenshin.core.model.GachaHistoryEntry
import com.mygenshin.core.model.GachaHistoryFilter
import com.mygenshin.core.model.GachaItemType
import com.mygenshin.core.model.GachaPoolType
import com.mygenshin.core.model.Rarity
import com.mygenshin.core.ui.GsBottomSheet
import com.mygenshin.core.ui.GsChipTabs
import com.mygenshin.core.ui.GsText
import com.mygenshin.core.ui.GsTextField

private val pools = listOf(null) + GachaPoolType.entries
private val ranks = listOf(null, 5, 4, 3)
private val types = listOf(null) + GachaItemType.entries

@Composable
internal fun GachaHistorySheet(state: GachaUiState, onAction: (GachaAction) -> Unit) {
    val filter = state.historyFilter
    val spacing = GsTheme.spacing
    fun update(value: GachaHistoryFilter) = onAction(GachaAction.FilterHistory(value))
    GsBottomSheet(
        show = state.detailSheet == GachaDetailSheet.HISTORY,
        title = "祈愿流水 · ${state.history.size} 条",
        onDismissRequest = { onAction(GachaAction.DismissDetail) },
        scrollableContent = false,
    ) {
        GsTextField(
            value = filter.keyword,
            onValueChange = { update(filter.copy(keyword = it)) },
            label = "搜索角色或武器名称",
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        val listState = rememberLazyListState()
        LaunchedEffect(filter, state.selectedUid) { listState.scrollToItem(0) }
        LazyColumn(
            modifier = Modifier.fillMaxWidth().heightIn(max = 520.dp),
            state = listState,
            verticalArrangement = Arrangement.spacedBy(spacing.sm),
        ) {
            item(key = "filters") {
                Column(verticalArrangement = Arrangement.spacedBy(spacing.xs), modifier = Modifier.padding(top = spacing.sm)) {
                    GsChipTabs(
                        labels = ranks.map { if (it == null) "全部" else "$it★" },
                        selectedIndex = ranks.indexOf(filter.rank),
                        onSelect = { update(filter.copy(rank = ranks[it])) },
                    )
                    GsChipTabs(
                        labels = pools.map { it?.displayName?.removeSuffix("祈愿") ?: "全部卡池" },
                        selectedIndex = pools.indexOf(filter.pool),
                        onSelect = { update(filter.copy(pool = pools[it])) },
                    )
                    GsChipTabs(
                        labels = types.map { it?.label ?: "全部类型" },
                        selectedIndex = types.indexOf(filter.itemType),
                        onSelect = { update(filter.copy(itemType = types[it])) },
                    )
                }
            }
            if (state.history.isEmpty()) {
                item { GsText("没有匹配的记录，试试其他筛选条件。", style = GsTheme.textStyles.body2) }
            }
            items(state.history, key = { "pull_${it.record.id}" }) { HistoryRow(it) }
        }
    }
}

@Composable
private fun HistoryRow(entry: GachaHistoryEntry) {
    val record = entry.record
    val rarity = when (record.rankType) {
        5 -> Rarity.FIVE
        4 -> Rarity.FOUR
        else -> Rarity.THREE
    }
    val colors = GsTheme.colors
    val muted = GsTheme.colorScheme.onSurfaceVariantSummary
    val spacing = GsTheme.spacing
    val type = GachaItemType.entries.find { it.matches(record.itemType.trim()) }?.label ?: record.itemType
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = spacing.xs),
        horizontalArrangement = Arrangement.spacedBy(spacing.sm),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        GsText(
            "${record.rankType}★",
            modifier = Modifier.gsBackground(colors.rarity(rarity).start, GsTheme.shapes.tag)
                .padding(horizontal = spacing.sm, vertical = spacing.xs),
            color = colors.onRarity, style = GsTheme.textStyles.footnote1,
        )
        Column(Modifier.weight(1f)) {
            GsText(record.name, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            GsText("$type · ${entry.pool.displayName}", color = muted, style = GsTheme.textStyles.footnote1)
            GsText(record.time.ifBlank { "时间未知" }, color = muted, style = GsTheme.textStyles.footnote2)
        }
        entry.pityUsed?.let { count ->
            GsText(
                "$count 抽" + if (entry.isStandardLoss) " · 歪" else "",
                style = GsTheme.typography.numberBody,
                color = if (entry.isStandardLoss) GsTheme.colorScheme.error else GsTheme.colorScheme.onSurface,
            )
        }
    }
}
