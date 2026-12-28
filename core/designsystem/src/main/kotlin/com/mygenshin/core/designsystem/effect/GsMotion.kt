package com.mygenshin.core.designsystem.effect

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.Role
import com.itos.coui.effect.SpotlightPreset
import com.itos.coui.effect.couiButtonFeedback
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

/**
 * COUI-native smooth clickable modifier with `indication = null` (eliminating harsh Android
 * rectangular ripple flashes), paired with soft ColorOS 17 `couiButtonFeedback` and optional
 * finger-tracking `gsSpotlight`. Always place AFTER `.clip(...)` / `.gsClip(...)`.
 */
fun Modifier.gsClickable(
    enabled: Boolean = true,
    inScrollable: Boolean = true,
    spotlight: Boolean = true,
    list: Boolean = true,
    role: Role? = Role.Button,
    onClick: () -> Unit,
): Modifier = composed {
    val source = remember { MutableInteractionSource() }
    val dark = GsTheme.isDark
    val withSpotlight = if (spotlight) {
        this.gsSpotlight(enabled = enabled, inScrollable = inScrollable, preset = SpotlightPreset.OpaqueMedium2)
    } else {
        this
    }
    withSpotlight
        .couiButtonFeedback(dark, source, enabled = enabled, list = list)
        .clickable(
            interactionSource = source,
            indication = null,
            enabled = enabled,
            role = role,
            onClick = onClick,
        )
}

/**
 * COUI-native smooth combinedClickable modifier for cards/tiles supporting both click and
 * long-press without harsh default Android ripple flashes. Place AFTER `.clip(...)` / `.gsClip(...)`.
 */
@OptIn(ExperimentalFoundationApi::class)
fun Modifier.gsCombinedClickable(
    enabled: Boolean = true,
    inScrollable: Boolean = true,
    spotlight: Boolean = true,
    list: Boolean = true,
    role: Role? = Role.Button,
    onLongClick: (() -> Unit)? = null,
    onClick: () -> Unit,
): Modifier = composed {
    val source = remember { MutableInteractionSource() }
    val dark = GsTheme.isDark
    val withSpotlight = if (spotlight) {
        this.gsSpotlight(enabled = enabled, inScrollable = inScrollable, preset = SpotlightPreset.OpaqueMedium2)
    } else {
        this
    }
    withSpotlight
        .couiButtonFeedback(dark, source, enabled = enabled, list = list)
        .combinedClickable(
            interactionSource = source,
            indication = null,
            enabled = enabled,
            role = role,
            onLongClick = onLongClick,
            onClick = onClick,
        )
}
