package com.mygenshin.core.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.mygenshin.core.designsystem.theme.GsTheme
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.squircle.squircleBackground
import top.yukonga.miuix.kmp.squircle.squircleBorder
import top.yukonga.miuix.kmp.squircle.squircleClip
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * Shared filter/selection pill chip (`36.dp` height) used across all feature modules
 * to guarantee consistent touch targets, corner radii, and light/dark selected contrast.
 */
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
            .height(36.dp)
            .squircleClip(shapes.chip)
            .squircleBackground(
                color = if (selected) colorScheme.primary else colorScheme.surfaceContainerHigh,
                cornerRadius = shapes.chip,
            )
            .then(
                if (selected) {
                    Modifier
                } else {
                    Modifier.squircleBorder(
                        width = 1.dp,
                        color = colorScheme.outline.copy(alpha = 0.55f),
                        cornerRadius = shapes.chip,
                    )
                },
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            style = if (selected) MiuixTheme.textStyles.button else MiuixTheme.textStyles.body2,
            color = if (selected) colorScheme.onPrimary else colorScheme.onSurface,
            maxLines = 1,
            softWrap = false,
        )
    }
}
