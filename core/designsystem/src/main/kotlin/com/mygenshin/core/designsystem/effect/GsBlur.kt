package com.mygenshin.core.designsystem.effect

import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.foundation.background
import androidx.compose.ui.graphics.Shape
import com.mygenshin.core.designsystem.theme.GsTheme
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
    return if (effects.blurEnabled && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        val layer = Api33Blur.rememberLayer()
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
    return if (effects.blurEnabled && layer != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        this.then(Api33Blur.frosted(Modifier, layer, shape))
            .background(MiuixTheme.colorScheme.surface.copy(alpha = effects.frostedTintAlpha), shape)
    } else {
        this.background(MiuixTheme.colorScheme.surface.copy(alpha = effects.fallbackAlpha), shape)
    }
}

@RequiresApi(Build.VERSION_CODES.TIRAMISU)
internal object Api33Blur {
    @Composable
    fun rememberLayer(): Any = rememberLayerBackdrop()

    fun source(m: Modifier, l: Any): Modifier = m.layerBackdrop(l as LayerBackdrop)

    fun frosted(m: Modifier, l: Any, shape: Shape): Modifier =
        m.textureBlur(backdrop = l as LayerBackdrop, shape = shape, colors = BlurColors())
}
