package com.mygenshin.core.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.itos.coui.effect.couiButtonFeedback
import com.mygenshin.core.designsystem.theme.GsTheme
import com.mygenshin.core.designsystem.theme.gsBackground
import com.mygenshin.core.designsystem.theme.gsBorder
import com.mygenshin.core.designsystem.theme.gsClip

@Composable
internal fun selectionColor(target: Color): Color =
    if (GsTheme.effects.animationsEnabled) {
        animateColorAsState(target, tween(160), label = "selection").value
    } else {
        target
    }

@Composable
fun GsChip(
    label: String,
    selected: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val colorScheme = GsTheme.colorScheme
    val shapes = GsTheme.shapes
    val source = remember { MutableInteractionSource() }
    Box(
        modifier = modifier
            .gsClip(shapes.chip)
            .gsBackground(
                color = selectionColor(if (selected) colorScheme.primary else colorScheme.surfaceContainerHigh),
                cornerRadius = shapes.chip,
            )
            .gsBorder(
                width = 1.dp,
                color = selectionColor(colorScheme.outline.copy(alpha = if (selected) 0f else 0.55f)),
                cornerRadius = shapes.chip,
            )
            .couiButtonFeedback(GsTheme.isDark, source)
            .selectable(
                selected = selected,
                interactionSource = source,
                indication = null,
                role = Role.Tab,
                onClick = onClick,
            )
            .heightIn(min = 40.dp)
            .padding(horizontal = 14.dp),
        contentAlignment = Alignment.Center,
    ) {
        GsText(
            text = label,
            style = if (selected) {
                GsTheme.emphasized(GsTheme.textStyles.body2, FontWeight.SemiBold)
            } else {
                GsTheme.textStyles.body2
            },
            color = selectionColor(if (selected) colorScheme.onPrimary else colorScheme.onSurface),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
