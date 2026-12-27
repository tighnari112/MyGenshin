package com.mygenshin.core.ui

import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.takeOrElse
import com.itos.coui.shape.CouiCapsuleShape
import com.mygenshin.core.designsystem.effect.GsBackdrop
import com.mygenshin.core.designsystem.effect.gsBackdropSource
import com.mygenshin.core.designsystem.effect.rememberGsBackdrop
import com.mygenshin.core.designsystem.theme.GsTheme

// COUI dark cards use translucent white over the page. Forcing their alpha to
// one would turn the recording white and wash out the light foreground.
@Composable
internal fun controlSurfaceColor() = LocalChipSurface.current.takeOrElse { GsTheme.colorScheme.background }
    .compositeOver(GsTheme.colorScheme.background)

/**
 * A local opaque backing for controls embedded inside the scrolling body source.
 * Clip only the visible backing, outside the recording, so blur can sample the
 * entire rectangle. The control and its shadow are never part of this source.
 */
@Composable
fun GsControlSurface(
    modifier: Modifier = Modifier,
    shape: Shape = CouiCapsuleShape,
    glass: Boolean = true,
    content: @Composable (GsBackdrop?) -> Unit,
) {
    Box(modifier, propagateMinConstraints = true) {
        val backdrop = if (glass && Build.VERSION.SDK_INT >= 34 && GsTheme.effects.blurEnabled) {
            rememberGsBackdrop()
        } else null
        if (backdrop != null) {
            val colors = GsTheme.colorScheme
            val base = controlSurfaceColor()
            val brush = Brush.linearGradient(
                listOf(
                    lerp(base, colors.primary, if (GsTheme.isDark) 0.24f else 0.13f),
                    lerp(base, colors.surfaceContainer, 0.6f),
                    lerp(base, colors.primary, 0.06f),
                ),
            )
            Box(Modifier.matchParentSize().clip(shape).gsBackdropSource(backdrop).background(brush))
        }
        content(backdrop)
    }
}
