package com.mygenshin.app

import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.navigationevent.NavigationEvent
import kotlin.math.PI
import kotlin.math.exp

// COUI 17.0.2's internal CouiSpring uses (2π / response)² and damping = 1 - bounce.
// Use the fast 0.2 s response without bounce so the pager never exposes the next tab.
private const val AngularFrequency = 2 * PI / 0.2
internal val TabScrollSpec = spring<Float>(
    dampingRatio = 1f,
    stiffness = (AngularFrequency * AngularFrequency).toFloat(),
    visibilityThreshold = 1f,
)

internal const val PageDurationMillis = 300

// A normalized critically damped step. Keeping one clock for translation and opacity
// prevents the shorter parallax path from settling before the foreground page.
private fun springStep(time: Double) = 1.0 - (1.0 + time) * exp(-time)
private const val DurationSeconds = PageDurationMillis / 1000.0
private val EndValue = springStep(AngularFrequency * DurationSeconds)
internal val PushEasing = Easing { t ->
    (springStep(AngularFrequency * DurationSeconds * t) / EndValue).toFloat()
}

// COUI navigation3 BackTransitions uses a cubic ease-out for a committed pop.
// A predictive pop is instead seeked by NavHost, including cancellation and release.
internal val PopEasing = Easing { t ->
    val remaining = 1f - t
    1f - remaining * remaining * remaining
}

internal fun backDirection(swipeEdge: Int) = if (swipeEdge == NavigationEvent.EDGE_RIGHT) -1 else 1

internal object PageMotion {
    private const val BackgroundAlpha = 0.94f

    val pushEnter = slideInHorizontally(tween(PageDurationMillis, easing = PushEasing)) { it }
    val pushExit = slideOutHorizontally(tween(PageDurationMillis, easing = PushEasing)) { -it / 5 } +
        fadeOut(tween(PageDurationMillis, easing = PushEasing), targetAlpha = BackgroundAlpha)

    val popEnter = slideInHorizontally(tween(PageDurationMillis, easing = PopEasing)) { -it / 5 } +
        fadeIn(tween(PageDurationMillis, easing = PopEasing), initialAlpha = BackgroundAlpha)
    val popExit = slideOutHorizontally(tween(PageDurationMillis, easing = PopEasing)) { it }

    fun predictiveEnter(edge: Int): EnterTransition {
        // The small overscan covers the far edge as the foreground shrinks.
        val spec = tween<Float>(PageDurationMillis, easing = LinearEasing)
        return slideInHorizontally(tween(PageDurationMillis, easing = LinearEasing)) {
            -backDirection(edge) * it / 24
        } + scaleIn(spec, initialScale = 1.09f) + fadeIn(spec, initialAlpha = BackgroundAlpha)
    }

    fun predictiveExit(edge: Int): ExitTransition =
        slideOutHorizontally(tween(PageDurationMillis, easing = LinearEasing)) {
            backDirection(edge) * it
        } + scaleOut(tween(PageDurationMillis, easing = LinearEasing), targetScale = 0.91f)
}
