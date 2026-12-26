package com.mygenshin.core.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AppDiagnosticsRegistryTest {

    @Test
    fun `ring buffer bounds entries and formats readable report`() {
        AppDiagnosticsRegistry.clear()
        repeat(25) { i ->
            AppDiagnosticsRegistry.recordAiRequest(
                AiRequestDiagnostic(
                    model = "deepseek-chat",
                    ttftMs = 400L + i,
                    totalMs = 1500L + i,
                    promptTokens = 1000,
                    completionTokens = 300,
                    tokensPerSecond = 45.5f,
                    toolCallsCount = 2,
                    droppedHistoryGroups = 1,
                    compactedToolResults = 3,
                ),
            )
        }
        AppDiagnosticsRegistry.recordError("AI", "HTTP 429 rate limited")

        val snap = AppDiagnosticsRegistry.snapshot()
        assertEquals(25, snap.totalAiTurns)
        assertEquals(50, snap.totalToolInvocations)
        assertEquals(20, snap.recentAiRequests.size)
        assertEquals(1, snap.recentErrors.size)

        val report = snap.formatReport()
        assertTrue(report.contains("deepseek-chat"))
        assertTrue(report.contains("裁剪历史=1/压缩工具=3"))
        assertTrue(report.contains("HTTP 429 rate limited"))
        AppDiagnosticsRegistry.clear()
    }
}
