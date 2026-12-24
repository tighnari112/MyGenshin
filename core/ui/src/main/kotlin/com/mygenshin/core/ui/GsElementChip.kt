package com.mygenshin.core.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.mygenshin.core.designsystem.theme.GsTheme
import com.mygenshin.core.model.ElementType
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.squircle.squircleBackground
import top.yukonga.miuix.kmp.squircle.squircleBorder
import top.yukonga.miuix.kmp.squircle.squircleClip
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
fun GsElementChip(
    element: ElementType,
    modifier: Modifier = Modifier,
    selected: Boolean = false,
    showLabel: Boolean = true,
    onClick: (() -> Unit)? = null,
) {
    val elementColors = GsTheme.colors.element(element)
    val shapes = GsTheme.shapes
    if (!showLabel) {
        Box(
            modifier = modifier
                .size(12.dp)
                .clip(CircleShape)
                .background(elementColors.primary)
                .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier),
        )
        return
    }
    Row(
        modifier = modifier
            .height(36.dp)
            .squircleClip(shapes.chip)
            .squircleBackground(color = elementColors.container, cornerRadius = shapes.chip)
            .then(
                if (selected) {
                    Modifier.squircleBorder(
                        width = 1.5.dp,
                        color = elementColors.primary,
                        cornerRadius = shapes.chip,
                    )
                } else {
                    Modifier
                },
            )
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(8.dp)
                .clip(CircleShape)
                .background(elementColors.primary),
        )
        Spacer(Modifier.width(6.dp))
        Text(
            text = element.displayName,
            style = if (selected) MiuixTheme.textStyles.button else MiuixTheme.textStyles.body2,
            color = elementColors.onContainer,
            maxLines = 1,
            softWrap = false,
        )
    }
}

@Preview(name = "GsElementChip Light", showBackground = true)
@Composable
private fun GsElementChipLightPreview() {
    GsPreviewSurface(dark = false) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            GsElementChip(element = ElementType.PYRO)
            GsElementChip(element = ElementType.HYDRO, selected = true)
            GsElementChip(element = ElementType.ANEMO, showLabel = false)
        }
    }
}

@Preview(name = "GsElementChip Dark", showBackground = true)
@Composable
private fun GsElementChipDarkPreview() {
    GsPreviewSurface(dark = true) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            GsElementChip(element = ElementType.PYRO)
            GsElementChip(element = ElementType.HYDRO, selected = true)
            GsElementChip(element = ElementType.ANEMO, showLabel = false)
        }
    }
}
