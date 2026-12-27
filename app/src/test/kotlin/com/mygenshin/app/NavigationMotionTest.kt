package com.mygenshin.app

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.unit.Velocity
import androidx.navigationevent.NavigationEvent
import kotlinx.coroutines.runBlocking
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
    fun predictivePopMovesAwayFromGestureEdge() {
        assertEquals(1, backDirection(NavigationEvent.EDGE_LEFT))
        assertEquals(-1, backDirection(NavigationEvent.EDGE_RIGHT))
        assertEquals(1, backDirection(NavigationEvent.EDGE_NONE))
    }

    @Test
    fun horizontalChildrenKeepTheirDragAndFlingAtBothEnds() = runBlocking {
        val connection = TabNestedScrollConnection
        for (x in listOf(-8f, 0f, 8f)) {
            val delta = Offset(x, 12f)
            for (source in listOf(NestedScrollSource.UserInput, NestedScrollSource.SideEffect)) {
                assertEquals(Offset.Zero, connection.onPreScroll(delta, source))
                assertEquals(Offset(x, 0f), connection.onPostScroll(Offset.Zero, delta, source))
            }
            val velocity = Velocity(x, -24f)
            assertEquals(Velocity.Zero, connection.onPreFling(velocity))
            assertEquals(Velocity(x, 0f), connection.onPostFling(Velocity.Zero, velocity))
        }
    }
}
