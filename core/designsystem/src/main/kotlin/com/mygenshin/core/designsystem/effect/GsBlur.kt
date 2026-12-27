package com.mygenshin.core.designsystem.effect

import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.itos.coui.backdrop.CouiBackdrop
import com.itos.coui.backdrop.couiBackdrop
import com.itos.coui.backdrop.rememberCouiBackdrop
import com.itos.coui.effect.CouiFloatingRenderer
import com.itos.coui.effect.CouiGlassPanelDefaults
import com.itos.coui.effect.couiGlassPanel
import com.itos.coui.menu.ProvideCouiMenuBackdrop
import com.itos.coui.shape.CouiShape
import com.mygenshin.core.designsystem.theme.GsTheme

@Stable
class GsBackdrop internal constructor(
    val coui: CouiBackdrop?,
)

/**
 * Provides the root-level window backdrop required by COUI `Menu`, `Dialog`, `InputDialog`,
 * `SingleChoiceDialog`, `LoadingDialog`, and `BottomSheet` so overlays blur the live screen.
 */
@Composable
fun ProvideGsWindowBackdrop(
    content: @Composable (Modifier) -> Unit,
) {
    ProvideCouiMenuBackdrop { windowSource ->
        content(windowSource)
    }
}

@Composable
fun rememberGsBackdrop(): GsBackdrop {
    val effects = GsTheme.effects
    return if (effects.blurEnabled && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        val coui = rememberCouiBackdrop()
        remember(coui) { GsBackdrop(coui) }
    } else {
        remember { GsBackdrop(null) }
    }
}

fun Modifier.gsBackdropSource(backdrop: GsBackdrop): Modifier {
    val coui = backdrop.coui ?: return this
    return this.couiBackdrop(coui)
}

/**
 * COUI-Kit frosted / liquid glass panel surface.
 *
 * On Android 14+ (API 34+) when blur is enabled and [backdrop] has an active source, uses COUI's
 * native `couiGlassPanel` shader pipeline with an independently owned `CouiFloatingRenderer.standalone()`.
 * Gracefully degrades to a crisp translucent surface on API 31–33, `reduceEffects`, `@Preview`,
 * or if shader compilation fails.
 */
@Composable
fun Modifier.gsFrostedSurface(
    backdrop: GsBackdrop,
    shape: Shape = CouiShape(24.dp),
    cornerRadius: Dp = 24.dp,
    tintAlphaOverride: Float? = null,
    tintColorOverride: Color? = null,
    withGlassRim: Boolean = false,
): Modifier {
    val effects = GsTheme.effects
    val isDark = GsTheme.isDark
    val colorScheme = GsTheme.colorScheme
    val couiBackdrop = backdrop.coui
    val couiShape = (shape as? CouiShape) ?: CouiShape(cornerRadius)
    if (effects.blurEnabled && couiBackdrop != null && Build.VERSION.SDK_INT >= 34) {
        val renderer = remember { runCatching { CouiFloatingRenderer.standalone() }.getOrNull() }
        if (renderer != null) {
            return this.couiGlassPanel(
                backdrop = couiBackdrop,
                renderer = renderer,
                dark = isDark,
                shape = couiShape,
                material = CouiGlassPanelDefaults.material(dark = isDark),
                contourGlowEnabled = effects.contourGlowEnabled,
            )
        }
    }
    val tintColor = tintColorOverride ?: colorScheme.surfaceContainer
    val alpha = tintAlphaOverride ?: effects.fallbackAlpha
    val fallbackBorder = if (withGlassRim) {
        Modifier.border(
            width = 0.75.dp,
            color = colorScheme.outline.copy(alpha = 0.45f),
            shape = shape,
        )
    } else {
        Modifier
    }
    return this.background(tintColor.copy(alpha = alpha), shape)
        .then(fallbackBorder)
        .clip(shape)
}

@Composable
fun Modifier.gsProgressiveTopBarBlur(backdrop: GsBackdrop): Modifier {
    val surfaceColor = GsTheme.colorScheme.background
    return background(
        Brush.verticalGradient(
            0f to surfaceColor.copy(alpha = 0.96f),
            0.78f to surfaceColor.copy(alpha = 0.82f),
            1f to surfaceColor.copy(alpha = 0f),
        ),
    )
}
