package com.mygenshin.core.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.mygenshin.core.designsystem.theme.GsTheme
import com.mygenshin.core.designsystem.theme.gsBackground
import com.mygenshin.core.designsystem.theme.gsBorder
import com.mygenshin.core.designsystem.theme.gsClip
import com.mygenshin.core.model.ElementType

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
    val dot: @Composable () -> Unit = {
        Box(Modifier.size(if (showLabel) 8.dp else 12.dp).clip(CircleShape).background(elementColors.primary))
    }
    if (onClick != null) {
        if (showLabel) {
            GsChip(
                label = element.displayName,
                selected = selected,
                modifier = modifier,
                selectedColor = elementColors.container,
                selectedContentColor = elementColors.onContainer,
                icon = dot,
                onClick = onClick,
            )
        } else {
            GsIconButton(
                modifier = modifier.semantics { contentDescription = element.displayName; this.selected = selected },
                onClick = onClick,
                content = dot,
            )
        }
        return
    }
    if (!showLabel) {
        Box(modifier, contentAlignment = Alignment.Center) { dot() }
        return
    }
    Row(
        modifier = modifier
            .gsClip(shapes.chip)
            .gsBackground(color = elementColors.container, cornerRadius = shapes.chip)
            .then(
                if (selected) {
                    Modifier.gsBorder(
                        width = 1.5.dp,
                        color = elementColors.primary,
                        cornerRadius = shapes.chip,
                    )
                } else {
                    Modifier
                },
            )
            .heightIn(min = 40.dp)
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        dot()
        Spacer(Modifier.width(6.dp))
        GsText(
            text = element.displayName,
            style = if (selected) {
                GsTheme.emphasized(GsTheme.textStyles.body2, FontWeight.SemiBold)
            } else {
                GsTheme.textStyles.body2
            },
            color = elementColors.onContainer,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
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
