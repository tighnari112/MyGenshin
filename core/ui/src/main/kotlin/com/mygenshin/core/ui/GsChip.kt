package com.mygenshin.core.ui

import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.itos.coui.backdrop.couiBackdrop
import com.itos.coui.backdrop.rememberCouiBackdrop
import com.itos.coui.chip.ChipTab
import com.itos.coui.chip.ChipTabRow
import com.itos.coui.chip.CouiChipTabItem
import com.itos.coui.effect.CouiFloatingRenderer
import com.itos.coui.shape.CouiCapsuleShape
import com.mygenshin.core.designsystem.theme.GsTheme

internal val LocalChipSurface = staticCompositionLocalOf { Color.Unspecified }

/** ChipTab cancels a press during scroll. Button takes over drags, so wrap its fallback instead. */
@Composable
fun GsChipStrip(
    modifier: Modifier = Modifier,
    spacing: Dp = 8.dp,
    content: @Composable () -> Unit,
) {
    if (Build.VERSION.SDK_INT >= 34 && GsTheme.effects.blurEnabled) {
        Row(
            modifier = modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(spacing),
            verticalAlignment = Alignment.CenterVertically,
        ) { content() }
    } else {
        FlowRow(
            modifier = modifier.fillMaxWidth().padding(horizontal = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(spacing),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) { content() }
    }
}

@Composable
fun GsChip(
    label: String,
    selected: Boolean,
    modifier: Modifier = Modifier,
    selectedColor: Color = GsTheme.colorScheme.primary,
    selectedContentColor: Color = GsTheme.colorScheme.onPrimary,
    icon: (@Composable () -> Unit)? = null,
    onClick: () -> Unit,
) {
    // The published 17.0.2 AAR includes ChipTab and ChipTabRow but no standalone Chip.
    if (Build.VERSION.SDK_INT >= 34 && GsTheme.effects.blurEnabled) {
        val renderer = remember { runCatching { CouiFloatingRenderer.standalone() }.getOrNull() }
        if (renderer != null) {
            GsControlSurface(modifier) { backdrop ->
                // The native unchecked preset has zero edge width and elevation.
                ChipTab(
                    modifier = Modifier.border(
                        0.75.dp, GsTheme.colorScheme.primary.copy(alpha = if (selected) 0.36f else 0.16f), CouiCapsuleShape,
                    ),
                    selected = selected,
                    label = label,
                    onClick = onClick,
                    backdrop = checkNotNull(backdrop?.coui),
                    renderer = renderer,
                    icon = icon,
                    selectedColor = selectedColor.copy(alpha = 0.88f),
                    selectedContentColor = selectedContentColor,
                )
            }
            return
        }
    }
    GsButton(
        modifier = modifier.height(36.dp).semantics { this.selected = selected },
        onClick = onClick,
        primary = selected,
        contentPadding = PaddingValues(horizontal = 12.dp),
    ) {
        icon?.invoke()
        GsText(label, style = GsTheme.textStyles.body2, maxLines = 1)
    }
}

@Composable
fun GsChipTabs(
    labels: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (labels.isEmpty()) return
    if (Build.VERSION.SDK_INT >= 34 && GsTheme.effects.blurEnabled && selectedIndex in labels.indices) {
        val renderers = remember(labels.size) {
            runCatching { List(labels.size) { CouiFloatingRenderer.standalone() } }.getOrNull()
        }
        if (renderers != null) {
            val backdrop = rememberCouiBackdrop()
            Box(modifier.fillMaxWidth()) {
                Box(Modifier.matchParentSize().couiBackdrop(backdrop).background(controlSurfaceColor()))
                ChipTabRow(
                    items = labels.mapIndexed { index, label -> CouiChipTabItem(index, label) },
                    selectedKey = selectedIndex,
                    onSelectedKeyChange = { onSelect(it as Int) },
                    backdrop = backdrop,
                    renderers = renderers,
                    selectedColor = GsTheme.colorScheme.primary.copy(alpha = 0.88f),
                    selectedContentColor = GsTheme.colorScheme.onPrimary,
                )
            }
            return
        }
    }
    FlowRow(
        modifier = modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        labels.forEachIndexed { index, label -> GsChip(label, index == selectedIndex) { onSelect(index) } }
    }
}
