package com.mygenshin.core.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ResinEstimatorTest {

    @Test
    fun `estimates live resin progression at 8 minutes per point`() {
        val fetchedAt = 1_000_000L
        val note = DailyNote(
            gameUid = "100010001",
            currentResin = 100,
            maxResin = 200,
            resinRecoveryTimeSeconds = 100L * 480L, // 48,000s to reach 200
            finishedTaskNum = 4,
            fetchedAtMillis = fetchedAt,
        )

        // Exactly 16 minutes later -> +2 resin
        val after16Min = ResinEstimator.estimate(note, fetchedAt + 16L * 60_000L)
        assertEquals(102, after16Min.currentResin)
        assertEquals(98L * 480L, after16Min.remainingResinSeconds)
        assertFalse(after16Min.isResinFull)
        assertEquals("16 分钟前同步", after16Min.syncedAgoText)

        // Past full recovery -> capped at 200 and 0s remaining
        val afterFull = ResinEstimator.estimate(note, fetchedAt + 120L * 480_000L)
        assertEquals(200, afterFull.currentResin)
        assertEquals(0L, afterFull.remainingResinSeconds)
        assertTrue(afterFull.isResinFull)
        assertEquals("原粹树脂已回满", afterFull.resinRecoverySummary)
    }

    @Test
    fun `handles already full resin and clock formatting`() {
        val now = 2_000_000L
        val fullNote = DailyNote(
            gameUid = "100010001",
            currentResin = 200,
            maxResin = 200,
            resinRecoveryTimeSeconds = 0L,
            finishedTaskNum = 2,
            fetchedAtMillis = now,
        )
        val est = ResinEstimator.estimate(fullNote, now + 30_000L)
        assertEquals(200, est.currentResin)
        assertTrue(est.isResinFull)
        assertEquals("刚刚同步", est.syncedAgoText)
        assertEquals("03:12:05", ResinEstimator.formatDurationClock(3 * 3600 + 12 * 60 + 5))
    }
}
