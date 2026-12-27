package com.mygenshin.app

import androidx.compose.animation.core.TargetBasedAnimation
import androidx.compose.animation.core.VectorConverter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class NavigationMotionTest {
    @Test
    fun pageCurvesSettleWithoutOvershoot() {
        for (curve in listOf(PushEasing, PopEasing)) {
            val frames = (0..120).map { curve.transform(it / 120f) }
            assertEquals(0f, frames.first(), 0f)
            assertEquals(1f, frames.last(), 0f)
            assertTrue(frames.zipWithNext().all { (a, b) -> a <= b })
            assertTrue(frames[60] > 0.8f)
            assertTrue(frames[119] > 0.999f)
        }
    }

    @Test
    fun popSlidesRightAndRestoresTheBackgroundFromTheLeft() {
        for (width in listOf(720, 1080, 1440)) {
            assertEquals(width, foregroundOffset(width))
            assertEquals(-width / 5, backgroundOffset(width))
        }
    }

    @Test
    fun tabAnimationSettlesInOneShortTransitionRegardlessOfDistance() {
        for (pages in listOf(-4, -1, 1, 4)) {
            val distance = pages * 1080f
            val animation = TargetBasedAnimation(TabScrollSpec, Float.VectorConverter, 0f, distance)
            assertTrue(animation.durationNanos <= 250_000_000L)
            val progress = (0..60).map { frame ->
                animation.getValueFromNanos(animation.durationNanos * frame / 60) / distance
            }
            assertEquals(0f, progress.first(), 0f)
            assertTrue(progress.zipWithNext().all { (a, b) -> a <= b })
            assertEquals(1f, progress.last(), 0f)
        }
    }
}
