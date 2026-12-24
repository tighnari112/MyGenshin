package com.mygenshin.core.designsystem.effect

import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.foundation.background
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shape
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
fun Modifier.gsFrostedSurface(backdrop: GsBackdrop, shape: Shape): Modifier {
    val effects = GsTheme.effects
    val layer = backdrop.layer
    val surfaceColor = MiuixTheme.colorScheme.surface
    val tintAlpha = if (GsTheme.isDark) {
        (effects.frostedTintAlpha - 0.06f).coerceAtLeast(0.35f)
    } else {
        effects.frostedTintAlpha
    }
    return if (effects.blurEnabled && layer != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        this.then(Api33Blur.frosted(Modifier, layer, shape))
            .background(surfaceColor.copy(alpha = tintAlpha), shape)
    } else {
        this.background(surfaceColor.copy(alpha = effects.fallbackAlpha), shape)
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
        this.background(veilBrush)
    }
}

@RequiresApi(Build.VERSION_CODES.TIRAMISU)
internal object Api33Blur {
    @Composable
    fun rememberLayer(backgroundColor: Color): Any =
        rememberLayerBackdrop(backgroundColor = backgroundColor)

    fun source(m: Modifier, l: Any): Modifier = m.layerBackdrop(l as LayerBackdrop)

    fun frosted(m: Modifier, l: Any, shape: Shape): Modifier =
        m.textureBlur(
            backdrop = l as LayerBackdrop,
            shape = shape,
            blurRadius = 26f,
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
