package com.mygenshin.core.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.mygenshin.core.designsystem.theme.GsTheme
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.squircle.squircleBackground
import top.yukonga.miuix.kmp.squircle.squircleClip
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * Full-width equal-segment tab switcher that maintains high contrast on BOTH page `surface`
 * AND inside `GsCard` / `OverlayBottomSheet` (`surfaceContainer`), avoiding Miuix `TabRow`'s
 * `surfaceContainer`-on-`surfaceContainer` inversion and `98.dp` max-width truncation.
 */
@Composable
fun GsSegmentedTabs(
    tabs: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (tabs.isEmpty()) return
    val colorScheme = MiuixTheme.colorScheme
    val safeSelected = selectedIndex.coerceIn(0, tabs.lastIndex)
    Row(
        modifier = modifier
            .fillMaxWidth()
            .selectableGroup()
            .squircleBackground(
                color = colorScheme.surfaceContainerHigh,
                cornerRadius = GsTheme.shapes.chip,
            )
            .padding(4.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        tabs.forEachIndexed { index, label ->
            val selected = index == safeSelected
            Box(
                modifier = Modifier
                    .weight(1f)
                    .squircleClip(11.dp)
                    .squircleBackground(
                        color = selectionColor(if (selected) colorScheme.primary else colorScheme.surfaceContainerHigh),
                        cornerRadius = 11.dp,
                    )
                    .selectable(selected = selected, role = Role.Tab) { onSelect(index) }
                    .heightIn(min = 40.dp)
                    .padding(horizontal = 8.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = label,
                    style = if (selected) {
                        GsTheme.emphasized(MiuixTheme.textStyles.body2, FontWeight.SemiBold)
                    } else {
                        MiuixTheme.textStyles.body2
                    },
                    color = selectionColor(
                        if (selected) colorScheme.onPrimary else colorScheme.onSurfaceVariantSummary,
                    ),
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}
