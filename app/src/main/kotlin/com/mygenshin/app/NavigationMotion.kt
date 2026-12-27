package com.mygenshin.app

import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import kotlin.math.PI
import kotlin.math.exp

// COUI 17.0.2's internal CouiSpring uses (2π / response)² and damping = 1 - bounce.
// Use the fast 0.2 s response without bounce so the pager never exposes the next tab.
private const val AngularFrequency = 2 * PI / 0.2
private const val PageDurationMillis = 300

// A normalized critically damped step. Keeping one clock for translation and opacity
// prevents the shorter parallax path from settling before the foreground page.
private fun springStep(time: Double) = 1.0 - (1.0 + time) * exp(-time)
private const val DurationSeconds = PageDurationMillis / 1000.0
private val EndValue = springStep(AngularFrequency * DurationSeconds)
internal val PushEasing = Easing { t ->
    (springStep(AngularFrequency * DurationSeconds * t) / EndValue).toFloat()
}

// Bound the duration even when the target is several tabs away.
internal val TabScrollSpec = tween<Float>(durationMillis = 240, easing = PushEasing)

// COUI navigation3 BackTransitions uses a cubic ease-out for a pop.
internal val PopEasing = Easing { t ->
    val remaining = 1f - t
    1f - remaining * remaining * remaining
}

internal fun foregroundOffset(width: Int) = width
internal fun backgroundOffset(width: Int) = -width / 5

internal object PageMotion {
    private const val BackgroundAlpha = 0.94f

    val pushEnter = slideInHorizontally(tween(PageDurationMillis, easing = PushEasing), ::foregroundOffset)
    val pushExit = slideOutHorizontally(tween(PageDurationMillis, easing = PushEasing), ::backgroundOffset) +
        fadeOut(tween(PageDurationMillis, easing = PushEasing), targetAlpha = BackgroundAlpha)

    val popEnter = slideInHorizontally(tween(PageDurationMillis, easing = PopEasing), ::backgroundOffset) +
        fadeIn(tween(PageDurationMillis, easing = PopEasing), initialAlpha = BackgroundAlpha)
    val popExit = slideOutHorizontally(tween(PageDurationMillis, easing = PopEasing), ::foregroundOffset)
}
