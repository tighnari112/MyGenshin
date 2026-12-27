package com.mygenshin.core.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.itos.coui.effect.SpotlightPreset
import com.itos.coui.effect.couiButtonFeedback
import com.itos.coui.shape.CouiCapsuleShape
import com.mygenshin.core.designsystem.effect.gsSpotlight
import com.mygenshin.core.designsystem.effect.gsSpringPress
import com.mygenshin.core.designsystem.theme.GsTheme

@Composable
internal fun selectionColor(target: Color): Color =
    if (GsTheme.effects.animationsEnabled) {
        animateColorAsState(target, tween(160), label = "selection").value
    } else {
        target
    }

/**
 * ColorOS 17 capsule chip (aligned with COUI-Kit `Chip` visual tokens: borderless soft neutral
 * capsule fill in unselected state, vibrant accent capsule fill when selected, with COUI tactile
 * button feedback).
 */
@Composable
fun GsChip(
    label: String,
    selected: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val colorScheme = GsTheme.colorScheme
    val isDark = GsTheme.isDark
    val source = remember { MutableInteractionSource() }
    val unselectedBg = colorScheme.onSurface.copy(alpha = if (isDark) 0.12f else 0.06f)
    Box(
        modifier = modifier
            .gsSpringPress(enabled = true, inScrollable = true)
            .clip(CouiCapsuleShape)
            .background(
                color = selectionColor(if (selected) colorScheme.primary else unselectedBg),
                shape = CouiCapsuleShape,
            )
            .gsSpotlight(
                enabled = true,
                inScrollable = true,
                preset = if (selected) SpotlightPreset.OpaqueSmall1 else SpotlightPreset.OpaqueSmall2,
            )
            .couiButtonFeedback(isDark, source)
            .selectable(
                selected = selected,
                interactionSource = source,
                indication = null,
                role = Role.Tab,
                onClick = onClick,
            )
            .heightIn(min = 38.dp)
            .padding(horizontal = 16.dp),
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
