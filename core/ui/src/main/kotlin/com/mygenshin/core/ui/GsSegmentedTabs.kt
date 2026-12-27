package com.mygenshin.core.ui

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.itos.coui.segmentbutton.SegmentedControl
import com.mygenshin.core.designsystem.theme.GsTheme

/**
 * Full-width equal-segment tab switcher backed by COUI-Kit's native spring-animated
 * `SegmentedControl` (filled mode inside pages/cards/sheets per COUI-Kit guidelines).
 */
@Composable
fun GsSegmentedTabs(
    tabs: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (tabs.isEmpty()) return
    val safeSelected = selectedIndex.coerceIn(0, tabs.lastIndex)
    SegmentedControl(
        modifier = modifier.fillMaxWidth(),
        labels = tabs,
        selectedIndex = safeSelected,
        onSelected = onSelect,
        dark = GsTheme.isDark,
    )
}
