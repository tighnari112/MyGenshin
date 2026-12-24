package com.mygenshin.core.designsystem.effect

import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.foundation.background
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.luminance
import com.mygenshin.core.designsystem.theme.GsTheme
import top.yukonga.miuix.kmp.blur.BlendColorEntry
import top.yukonga.miuix.kmp.blur.BlurBlendMode
import top.yukonga.miuix.kmp.blur.BlurColors
import top.yukonga.miuix.kmp.blur.LayerBackdrop
import top.yukonga.miuix.kmp.blur.layerBackdrop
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
    return if (effects.blurEnabled && layer != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        this.then(
            Api33Blur.frosted(
                m = Modifier,
                l = layer,
                shape = shape,
                surfaceColor = surfaceColor,
                tintAlpha = effects.frostedTintAlpha,
            ),
        )
    } else {
        this.background(surfaceColor.copy(alpha = effects.fallbackAlpha), shape)
    }
}

@RequiresApi(Build.VERSION_CODES.TIRAMISU)
internal object Api33Blur {
    @Composable
    fun rememberLayer(backgroundColor: Color): Any =
        rememberLayerBackdrop(backgroundColor = backgroundColor)

    fun source(m: Modifier, l: Any): Modifier = m.layerBackdrop(l as LayerBackdrop)

    fun frosted(
        m: Modifier,
        l: Any,
        shape: Shape,
        surfaceColor: Color,
        tintAlpha: Float,
    ): Modifier {
        val isDark = surfaceColor.luminance() < 0.5f
        val blurColors = BlurColors(
            blendColors = listOf(
                BlendColorEntry(
                    color = surfaceColor.copy(alpha = tintAlpha),
                    mode = BlurBlendMode.SrcOver,
                ),
            ),
            brightness = if (isDark) -0.03f else 0.03f,
            contrast = 1f,
            saturation = 1.12f,
        )
        return m.textureBlur(
            backdrop = l as LayerBackdrop,
            shape = shape,
            blurRadius = 36f,
            noiseCoefficient = 0f,
            colors = blurColors,
        )
    }
}
