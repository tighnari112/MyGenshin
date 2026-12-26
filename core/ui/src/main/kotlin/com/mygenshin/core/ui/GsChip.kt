package com.mygenshin.core.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.mygenshin.core.designsystem.theme.GsTheme
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.squircle.squircleBackground
import top.yukonga.miuix.kmp.squircle.squircleBorder
import top.yukonga.miuix.kmp.squircle.squircleClip
import top.yukonga.miuix.kmp.theme.MiuixTheme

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
    val colorScheme = MiuixTheme.colorScheme
    val shapes = GsTheme.shapes
    Box(
        modifier = modifier
            .squircleClip(shapes.chip)
            .squircleBackground(
                color = selectionColor(if (selected) colorScheme.primary else colorScheme.surfaceContainerHigh),
                cornerRadius = shapes.chip,
            )
            .squircleBorder(
                width = 1.dp,
                color = selectionColor(colorScheme.outline.copy(alpha = if (selected) 0f else 0.55f)),
                cornerRadius = shapes.chip,
            )
            .selectable(selected = selected, role = Role.Tab, onClick = onClick)
            .heightIn(min = 40.dp)
            .padding(horizontal = 14.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            style = if (selected) {
                GsTheme.emphasized(MiuixTheme.textStyles.body2, FontWeight.SemiBold)
            } else {
                MiuixTheme.textStyles.body2
            },
            color = selectionColor(if (selected) colorScheme.onPrimary else colorScheme.onSurface),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
