package com.mygenshin.feature.profile

import com.mygenshin.core.model.GameReminderPrefs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ProfileScreenTest {
    @Test
    fun denialTakesPrecedenceWhileUpdatedPreferencesPropagate() {
        val prefs = GameReminderPrefs(enabled = true, resinThreshold = 160)
        assertEquals("未获得通知权限", reminderSummary(prefs, notificationDenied = true))
        assertTrue(reminderSummary(prefs, notificationDenied = false).contains("160/200"))
    }

    @Test
    fun wikiSummaryShowsOnlyCurrentSyncState() {
        assertEquals("点击同步图鉴", wikiSyncSummary(0L, false))
        assertEquals("正在同步图鉴…", wikiSyncSummary(1L, true))
        assertTrue(wikiSyncSummary(1L, false).startsWith("最近同步 "))
    }
}
