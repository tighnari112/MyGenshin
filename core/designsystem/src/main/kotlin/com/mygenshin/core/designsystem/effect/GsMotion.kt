package com.mygenshin.core.designsystem.effect

import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.graphicsLayer
import com.itos.coui.effect.SpotlightPreset
import com.itos.coui.effect.rememberCouiSpotlight
import com.itos.coui.motion.couiPressMotion
import com.itos.coui.motion.couiTouchMotion
import com.itos.coui.motion.rememberCouiPressMotion
import com.itos.coui.motion.rememberCouiTouchMotion
import com.mygenshin.core.designsystem.theme.GsTheme

/**
 * Applies COUI-Kit's genuine area-aware elastic spring press & bouncy release animation
 * (`CouiPressMotion` backed by AndroidX `SpringAnimation`).
 *
 * Place BEFORE `.clip(...)` and `.background(...)` so the entire rounded surface scales
 * smoothly without clipping artifacts. Set [inScrollable] to `true` when inside a
 * `LazyColumn`, `verticalScroll`, or `horizontalScroll` so scroll drags cancel press scale.
 */
fun Modifier.gsSpringPress(
    enabled: Boolean = true,
    inScrollable: Boolean = true,
): Modifier = composed {
    val active = enabled && GsTheme.effects.animationsEnabled
    if (!active) return@composed this
    val press = rememberCouiPressMotion()
    this
        .graphicsLayer {
            val s = press.scale.value
            scaleX = s
            scaleY = s
        }
        .couiPressMotion(
            press = press,
            enabled = true,
            cancelOnConsumedMove = inScrollable,
        )
}

/**
 * Applies COUI-Kit's full floating elastic physics: rubber-band touch drag + squash/stretch
 * jelly deformation (`CouiTouchMotion`) combined with area-aware spring press (`CouiPressMotion`).
 *
 * Ideal for floating controls, standalone pills, and bottom bars outside scrolling lists.
 */
fun Modifier.gsElasticTouch(
    enabled: Boolean = true,
): Modifier = composed {
    val active = enabled && GsTheme.effects.animationsEnabled
    if (!active) return@composed this
    val motion = rememberCouiTouchMotion(expanded = true)
    val press = rememberCouiPressMotion()
    this
        .graphicsLayer {
            scaleX = motion.scaleX.value + press.scale.value - 1f
            scaleY = motion.scaleY.value + press.scale.value - 1f
            translationX = motion.translationX.value
            translationY = motion.translationY.value
        }
        .couiTouchMotion(motion = motion, expanded = true)
        .couiPressMotion(press = press, enabled = true, cancelOnConsumedMove = false)
}

/**
 * Applies COUI-Kit's ColorOS 17 AGSL RuntimeShader finger-tracking soft spotlight glow
 * (`rememberCouiSpotlight`, API 33+, zero-cost no-op on API 31–32 or when animations/blur
 * are disabled).
 *
 * Place AFTER `.clip(shape)` and `.background(...)` so the soft light stays strictly inside
 * the component's rounded contour.
 */
fun Modifier.gsSpotlight(
    enabled: Boolean = true,
    inScrollable: Boolean = true,
    preset: SpotlightPreset = SpotlightPreset.OpaqueMedium2,
): Modifier = composed {
    val active = enabled && GsTheme.effects.animationsEnabled && GsTheme.effects.contourGlowEnabled
    if (!active) return@composed this
    val (lightInput, drawLight) = rememberCouiSpotlight(
        interactive = true,
        preset = preset,
        dark = GsTheme.isDark,
        cancelOnConsumedMove = inScrollable,
    )
    this
        .then(lightInput)
        .drawWithContent {
            drawContent()
            drawLight?.invoke(this)
        }
}
