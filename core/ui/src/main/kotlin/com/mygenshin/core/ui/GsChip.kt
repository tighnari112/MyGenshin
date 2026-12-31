package com.mygenshin.core.ui

import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.itos.coui.shape.CouiShape
import com.mygenshin.core.designsystem.effect.gsClickable
import com.mygenshin.core.designsystem.effect.gsSpringPress
import com.mygenshin.core.designsystem.theme.gsClip
import com.itos.coui.backdrop.couiBackdrop
import com.itos.coui.backdrop.rememberCouiBackdrop
import com.itos.coui.chip.ChipTab
import com.itos.coui.chip.ChipTabRow
import com.itos.coui.chip.CouiChipTabItem
import com.itos.coui.effect.CouiFloatingRenderer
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
                ChipTab(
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
    val fallbackShape = CouiShape(GsTheme.shapes.chip)
    val fallbackContainer = if (selected) selectedColor else GsTheme.colorScheme.surfaceContainerHigh
    val fallbackContent = if (selected) selectedContentColor else GsTheme.colorScheme.onSurface
    Row(
        modifier = modifier
            .height(36.dp)
            .semantics { this.selected = selected }
            .gsSpringPress(inScrollable = true)
            .gsClip(GsTheme.shapes.chip)
            .background(fallbackContainer, fallbackShape)
            .gsClickable(
                spotlight = false,
                onClick = onClick,
            )
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) {
            icon()
            Spacer(Modifier.width(6.dp))
        }
        GsText(
            text = label,
            style = GsTheme.textStyles.body2,
            color = fallbackContent,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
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
