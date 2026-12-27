package com.mygenshin.core.designsystem.effect

import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.mygenshin.core.designsystem.theme.GsTheme
import top.yukonga.miuix.kmp.blur.BlendColorEntry
import top.yukonga.miuix.kmp.blur.BlurBlendMode
import top.yukonga.miuix.kmp.blur.BlurColors
import top.yukonga.miuix.kmp.blur.BlurDefaults
import top.yukonga.miuix.kmp.blur.LayerBackdrop
import top.yukonga.miuix.kmp.blur.ProgressiveBlur
import top.yukonga.miuix.kmp.blur.layerBackdrop
import top.yukonga.miuix.kmp.blur.progressiveTextureBlur
import top.yukonga.miuix.kmp.blur.rememberLayerBackdrop
import top.yukonga.miuix.kmp.blur.textureBlur
import top.yukonga.miuix.kmp.material.GlassEdgeStrokes
import top.yukonga.miuix.kmp.material.GlassShadows
import top.yukonga.miuix.kmp.material.GlassShape
import top.yukonga.miuix.kmp.material.drawGlassShadow
import top.yukonga.miuix.kmp.material.edgeStroke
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
    blurRadius: Float = 30f,
    withGlassRim: Boolean = false,
): Modifier {
    val effects = GsTheme.effects
    val isDark = GsTheme.isDark
    val layer = backdrop.layer
    val colorScheme = MiuixTheme.colorScheme
    val tintColor = tintColorOverride ?: colorScheme.surfaceContainer
    val tintAlpha = tintAlphaOverride ?: if (isDark) {
        (effects.frostedTintAlpha + 0.04f).coerceIn(0.24f, 0.45f)
    } else {
        effects.frostedTintAlpha.coerceIn(0.20f, 0.38f)
    }
    return if (effects.blurEnabled && layer != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        val sheenBrush = Brush.verticalGradient(
            colorStops = arrayOf(
                0.0f to Color.White.copy(alpha = if (isDark) 0.10f else 0.38f),
                0.42f to Color.Transparent,
                1.0f to Color.White.copy(alpha = if (isDark) 0.03f else 0.12f),
            ),
        )
        this.then(
            Api33Blur.frosted(
                m = Modifier,
                l = layer,
                shape = shape,
                blurRadius = blurRadius,
                isDark = isDark,
                surfaceColor = tintColor,
                tintAlpha = tintAlpha,
                withGlassRim = withGlassRim,
            ),
        ).background(sheenBrush, shape)
    } else {
        val fallbackBorder = if (withGlassRim) {
            Modifier.border(
                width = 0.75.dp,
                color = colorScheme.outline.copy(alpha = 0.45f),
                shape = shape,
            )
        } else {
            Modifier
        }
        this.background(tintColor.copy(alpha = effects.fallbackAlpha), shape)
            .then(fallbackBorder)
    }
}

/**
 * Flagship liquid-frosted glass surface for floating navigation bars and primary glass docks.
 *
 * On Android 13+ (API 33+): combines a soft GPU SDF floating shadow (`drawGlassShadow`),
 * vibrant micro-grain `textureBlur` (boosted saturation/contrast + `BlurDefaults.NoiseCoefficient`),
 * an internal vertical specular sheen, and directional 3D bevel rim lighting (`edgeStroke`).
 * Degrades cleanly to a translucent rounded surface with outline on API 31–32 or when
 * `reduceEffects` is enabled.
 */
@Composable
fun Modifier.gsLiquidGlassBar(
    backdrop: GsBackdrop,
    cornerRadius: Dp,
    blurRadius: Float = 36f,
): Modifier {
    val effects = GsTheme.effects
    val isDark = GsTheme.isDark
    val layer = backdrop.layer
    val colorScheme = MiuixTheme.colorScheme
    return if (effects.blurEnabled && layer != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        this.then(
            Api33Blur.liquidGlassBar(
                m = Modifier,
                l = layer,
                cornerRadius = cornerRadius,
                blurRadius = blurRadius,
                isDark = isDark,
                surfaceColor = colorScheme.surfaceContainer,
            ),
        )
    } else {
        val shape = RoundedCornerShape(cornerRadius)
        this.background(colorScheme.surfaceContainer.copy(alpha = effects.fallbackAlpha), shape)
            .border(
                width = 0.75.dp,
                color = colorScheme.outline.copy(alpha = 0.45f),
                shape = shape,
            )
            .clip(shape)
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
    val isDark = GsTheme.isDark
    val backdrop = LocalGsOverlayBackdrop.current
    val layer = backdrop?.layer
    val colorScheme = MiuixTheme.colorScheme
    val surfaceColor = colorScheme.surfaceContainer
    val tintAlpha = if (isDark) 0.78f else 0.82f
    val borderModifier = if (withBorder) {
        Modifier.border(
            width = 0.75.dp,
            color = colorScheme.outline.copy(alpha = if (isDark) 0.48f else 0.35f),
            shape = shape,
        )
    } else {
        Modifier
    }
    return if (effects.blurEnabled && layer != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        this.then(
            Api33Blur.frosted(
                m = Modifier,
                l = layer,
                shape = shape,
                blurRadius = 34f,
                isDark = isDark,
                surfaceColor = surfaceColor,
                tintAlpha = tintAlpha,
                withGlassRim = withBorder,
            ),
        ).clip(shape)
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

    private fun vibrantColors(
        isDark: Boolean,
        surfaceColor: Color,
        tintAlpha: Float,
    ): BlurColors = if (isDark) {
        BlurColors(
            blendColors = listOf(
                BlendColorEntry(surfaceColor.copy(alpha = tintAlpha), BlurBlendMode.SrcOver),
                BlendColorEntry(Color.White.copy(alpha = 0.06f), BlurBlendMode.PlusLighter),
            ),
            brightness = -0.02f,
            contrast = 1.12f,
            saturation = 1.58f,
        )
    } else {
        BlurColors(
            blendColors = listOf(
                BlendColorEntry(surfaceColor.copy(alpha = tintAlpha), BlurBlendMode.SrcOver),
                BlendColorEntry(Color.White.copy(alpha = 0.22f), BlurBlendMode.Screen),
            ),
            brightness = 0.04f,
            contrast = 1.07f,
            saturation = 1.68f,
        )
    }

    fun frosted(
        m: Modifier,
        l: Any,
        shape: Shape,
        blurRadius: Float = 30f,
        isDark: Boolean = false,
        surfaceColor: Color = Color.Transparent,
        tintAlpha: Float = 0.30f,
        withGlassRim: Boolean = false,
    ): Modifier {
        val base = m.textureBlur(
            backdrop = l as LayerBackdrop,
            shape = shape,
            blurRadius = blurRadius,
            noiseCoefficient = BlurDefaults.NoiseCoefficient,
            colors = vibrantColors(isDark, surfaceColor, tintAlpha),
        )
        return if (withGlassRim) {
            base.edgeStroke(
                shape = shape,
                stroke = GlassEdgeStrokes.forTheme(
                    isDark = isDark,
                    light = GlassEdgeStrokes.MiddleLight,
                    dark = GlassEdgeStrokes.MiddleDark,
                ),
            )
        } else {
            base
        }
    }

    fun liquidGlassBar(
        m: Modifier,
        l: Any,
        cornerRadius: Dp,
        blurRadius: Float,
        isDark: Boolean,
        surfaceColor: Color,
    ): Modifier {
        val glassShape = GlassShape(cornerRadius)
        val sheenBrush = Brush.verticalGradient(
            colorStops = arrayOf(
                0.0f to Color.White.copy(alpha = if (isDark) 0.13f else 0.48f),
                0.38f to Color.White.copy(alpha = if (isDark) 0.02f else 0.08f),
                0.76f to Color.Transparent,
                1.0f to Color.White.copy(alpha = if (isDark) 0.05f else 0.16f),
            ),
        )
        return m
            .drawBehind {
                drawGlassShadow(
                    shape = glassShape,
                    shadow = GlassShadows.Regular,
                    alpha = if (isDark) 0.42f else 0.18f,
                )
            }
            .textureBlur(
                backdrop = l as LayerBackdrop,
                shape = glassShape,
                blurRadius = blurRadius,
                noiseCoefficient = BlurDefaults.NoiseCoefficient,
                colors = vibrantColors(
                    isDark = isDark,
                    surfaceColor = surfaceColor,
                    tintAlpha = if (isDark) 0.34f else 0.24f,
                ),
            )
            .background(sheenBrush, glassShape)
            .edgeStroke(
                shape = glassShape,
                stroke = GlassEdgeStrokes.forTheme(
                    isDark = isDark,
                    light = GlassEdgeStrokes.BigLight,
                    dark = GlassEdgeStrokes.BigDark,
                ),
            )
    }

    fun progressiveTop(m: Modifier, l: Any): Modifier =
        m.progressiveTextureBlur(
            backdrop = l as LayerBackdrop,
            shape = RectangleShape,
            blurRadius = 26f,
            gradient = ProgressiveBlur.Top,
            noiseCoefficient = BlurDefaults.NoiseCoefficient,
            colors = BlurColors(
                brightness = 0.0f,
                contrast = 1.04f,
                saturation = 1.35f,
            ),
        )
}
