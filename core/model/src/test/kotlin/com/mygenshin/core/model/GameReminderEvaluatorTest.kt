package com.mygenshin.core.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class GameReminderEvaluatorTest {

    @Test
    fun `projects resin recovery and expedition completion forward in time`() {
        val t0 = 1_700_000_000_000L
        val note = DailyNote(
            gameUid = "100010001",
            currentResin = 170,
            maxResin = 200,
            resinRecoveryTimeSeconds = 30 * 480L, // 30 resin left = 4h
            finishedTaskNum = 4,
            expeditions = listOf(
                ExpeditionInfo(avatarSideIcon = "", status = "Ongoing", remainedTimeSeconds = 3600L),
                ExpeditionInfo(avatarSideIcon = "", status = "Finished", remainedTimeSeconds = 0L),
            ),
            currentHomeCoin = 2300,
            maxHomeCoin = 2400,
            homeCoinRecoveryTimeSeconds = 7200L,
            transformerObtained = true,
            transformerReached = true,
            fetchedAtMillis = t0,
        )
        val prefs = GameReminderPrefs(enabled = true, resinThreshold = 180)

        // Advance 2 hours -> +15 resin = 185 >= 180; ongoing 1h expedition finished; home coin full; transformer ready
        val alerts = GameReminderEvaluator.evaluate(
            note = note,
            prefs = prefs,
            nowMillis = t0 + 2L * 3600_000L,
        )
        val kinds = alerts.map { it.kind }.toSet()
        assertEquals(
            setOf(ReminderKind.RESIN, ReminderKind.TRANSFORMER, ReminderKind.HOME_COIN, ReminderKind.EXPEDITION),
            kinds,
        )
    }

    @Test
    fun `respects per-kind cooldown window to avoid notification spam`() {
        val t0 = 1_700_000_000_000L
        val note = DailyNote(
            gameUid = "100010001",
            currentResin = 195,
            maxResin = 200,
            resinRecoveryTimeSeconds = 5 * 480L,
            finishedTaskNum = 4,
            fetchedAtMillis = t0,
        )
        val prefs = GameReminderPrefs(
            enabled = true,
            resinThreshold = 180,
            notifyTransformer = false,
            notifyHomeCoin = false,
            notifyExpeditions = false,
        )
        val recent = mapOf(ReminderKind.RESIN.id to (t0 - 1_800_000L)) // 30 min ago
        assertTrue(GameReminderEvaluator.evaluate(note, prefs, t0, recent).isEmpty())

        val expired = mapOf(ReminderKind.RESIN.id to (t0 - 5L * 3600_000L)) // 5h ago (>4h cooldown)
        assertEquals(1, GameReminderEvaluator.evaluate(note, prefs, t0, expired).size)
    }

    @Test
    fun `projects transformer recovery seconds offline when cached note was not yet ready`() {
        val t0 = 1_700_000_000_000L
        val note = DailyNote(
            gameUid = "100010001",
            currentResin = 20,
            maxResin = 200,
            resinRecoveryTimeSeconds = 180 * 480L,
            finishedTaskNum = 4,
            transformerObtained = true,
            transformerReached = false,
            transformerRecoverySeconds = 3_600L, // 1 hour left
            fetchedAtMillis = t0,
        )
        val prefs = GameReminderPrefs(
            enabled = true,
            resinThreshold = 200,
            notifyTransformer = true,
            notifyHomeCoin = false,
            notifyExpeditions = false,
        )
        assertTrue(GameReminderEvaluator.evaluate(note, prefs, t0 + 1_800_000L).isEmpty())
        val alerts = GameReminderEvaluator.evaluate(note, prefs, t0 + 3_700_000L)
        assertEquals(listOf(ReminderKind.TRANSFORMER), alerts.map { it.kind })
    }
}
