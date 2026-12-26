package com.mygenshin.core.designsystem.effect

import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.dp
import com.mygenshin.core.designsystem.theme.GsTheme
import top.yukonga.miuix.kmp.blur.BlurColors
import top.yukonga.miuix.kmp.blur.LayerBackdrop
import top.yukonga.miuix.kmp.blur.ProgressiveBlur
import top.yukonga.miuix.kmp.blur.layerBackdrop
import top.yukonga.miuix.kmp.blur.progressiveTextureBlur
import top.yukonga.miuix.kmp.blur.rememberLayerBackdrop
import top.yukonga.miuix.kmp.blur.textureBlur
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Stable
class GsBackdrop internal constructor(
    internal val layer: Any?,
)

/**
 * Root-level backdrop provided around the navigation host so `OverlayBottomSheet` and
 * `OverlayDialog` surfaces hosted in the root `Scaffold` can blur the live screen behind them.
 */
val LocalGsOverlayBackdrop = staticCompositionLocalOf<GsBackdrop?> { null }

@Composable
fun rememberGsBackdrop(): GsBackdrop {
    val effects = GsTheme.effects
    val surfaceColor = MiuixTheme.colorScheme.surface
    return if (effects.blurEnabled && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        val layer = Api33Blur.rememberLayer(surfaceColor)
        remember(layer) { GsBackdrop(layer) }
    } else {
        remember { GsBackdrop(null) }
    }
}

fun Modifier.gsBackdropSource(backdrop: GsBackdrop): Modifier {
    val layer = backdrop.layer ?: return this
    return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        Api33Blur.source(this, layer)
    } else {
        this
    }
}

@Composable
fun Modifier.gsFrostedSurface(
    backdrop: GsBackdrop,
    shape: Shape,
    tintAlphaOverride: Float? = null,
    tintColorOverride: Color? = null,
    blurRadius: Float = 26f,
): Modifier {
    val effects = GsTheme.effects
    val layer = backdrop.layer
    val tintColor = tintColorOverride ?: MiuixTheme.colorScheme.surface
    val tintAlpha = tintAlphaOverride ?: if (GsTheme.isDark) {
        (effects.frostedTintAlpha - 0.06f).coerceAtLeast(0.35f)
    } else {
        effects.frostedTintAlpha
    }
    return if (effects.blurEnabled && layer != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        this.then(Api33Blur.frosted(Modifier, layer, shape, blurRadius))
            .background(tintColor.copy(alpha = tintAlpha), shape)
    } else {
        this.background(tintColor.copy(alpha = effects.fallbackAlpha), shape)
    }
}

/**
 * High-opacity frosted glass surface for `OverlayBottomSheet` and `OverlayDialog` containers.
 * Uses a higher tint opacity (`0.82f` light / `0.78f` dark) and wider blur radius (`34f`) so
 * forms, inputs, and action buttons inside sheets/dialogs remain effortlessly legible while
 * preserving subtle glass depth. Degrades cleanly to solid `surfaceContainer` on API 31–32 or
 * when `reduceEffects` is enabled.
 */
@Composable
fun Modifier.gsOverlayFrostedSurface(
    shape: Shape,
    withBorder: Boolean = false,
): Modifier {
    val effects = GsTheme.effects
    val backdrop = LocalGsOverlayBackdrop.current
    val layer = backdrop?.layer
    val colorScheme = MiuixTheme.colorScheme
    val surfaceColor = colorScheme.surfaceContainer
    val tintAlpha = if (GsTheme.isDark) 0.78f else 0.82f
    val borderModifier = if (withBorder) {
        Modifier.border(
            width = 0.75.dp,
            color = colorScheme.outline.copy(alpha = if (GsTheme.isDark) 0.48f else 0.35f),
            shape = shape,
        )
    } else {
        Modifier
    }
    return if (effects.blurEnabled && layer != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        this.then(Api33Blur.frosted(Modifier, layer, shape, blurRadius = 34f))
            .background(surfaceColor.copy(alpha = tintAlpha), shape)
            .then(borderModifier)
            .clip(shape)
    } else {
        this.background(surfaceColor, shape)
            .then(borderModifier)
            .clip(shape)
    }
}

@Composable
fun Modifier.gsProgressiveTopBarBlur(backdrop: GsBackdrop): Modifier {
    val effects = GsTheme.effects
    val layer = backdrop.layer
    val surfaceColor = MiuixTheme.colorScheme.surface
    val veilBrush = Brush.verticalGradient(
        colorStops = arrayOf(
            0.0f to surfaceColor.copy(alpha = 0.92f),
            0.62f to surfaceColor.copy(alpha = 0.72f),
            0.88f to surfaceColor.copy(alpha = 0.28f),
            1.0f to surfaceColor.copy(alpha = 0.0f),
        ),
    )
    return if (effects.blurEnabled && layer != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        this.then(Api33Blur.progressiveTop(Modifier, layer))
            .background(veilBrush)
    } else {
        background(
            Brush.verticalGradient(
                0f to surfaceColor,
                0.92f to surfaceColor.copy(alpha = 0.98f),
                1f to surfaceColor.copy(alpha = 0f),
            ),
        )
    }
}

@RequiresApi(Build.VERSION_CODES.TIRAMISU)
internal object Api33Blur {
    @Composable
    fun rememberLayer(backgroundColor: Color): Any =
        rememberLayerBackdrop(backgroundColor = backgroundColor)

    fun source(m: Modifier, l: Any): Modifier = m.layerBackdrop(l as LayerBackdrop)

    fun frosted(m: Modifier, l: Any, shape: Shape, blurRadius: Float = 26f): Modifier =
        m.textureBlur(
            backdrop = l as LayerBackdrop,
            shape = shape,
            blurRadius = blurRadius,
            noiseCoefficient = 0f,
            colors = BlurColors(),
        )

    fun progressiveTop(m: Modifier, l: Any): Modifier =
        m.progressiveTextureBlur(
            backdrop = l as LayerBackdrop,
            shape = RectangleShape,
            blurRadius = 24f,
            gradient = ProgressiveBlur.Top,
            noiseCoefficient = 0f,
            colors = BlurColors(),
        )
}
