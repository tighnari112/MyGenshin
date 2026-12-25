package com.mygenshin.core.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AiTokenMeterTest {

    @Test
    fun `estimateTokens handles empty, CJK, and English text sensibly`() {
        assertEquals(0, AiTokenMeter.estimateTokens(""))
        assertEquals(0, AiTokenMeter.estimateTokens("   "))

        val cjk = AiTokenMeter.estimateTokens("雷电将军配队推荐与输出手法分析")
        assertTrue("Expected CJK estimate in reasonable range, got $cjk", cjk in 8..16)

        val english = AiTokenMeter.estimateTokens("Raiden National team rotation guide")
        assertTrue("Expected English estimate in reasonable range, got $english", english in 6..14)
    }

    @Test
    fun `computeTokensPerSecond guards short windows and calculates rate`() {
        assertNull(AiTokenMeter.computeTokensPerSecond(0, 1000L))
        assertNull(AiTokenMeter.computeTokensPerSecond(50, 50L))

        val tps = AiTokenMeter.computeTokensPerSecond(120, 2_000L)
        assertNotNull(tps)
        assertEquals(60.0f, tps!!, 0.01f)
    }

    @Test
    fun `formatCompactSummary and formatDetailedBreakdown format real and estimated metrics`() {
        assertEquals(
            "1.4K tok · 48.2 tok/s",
            AiTokenMeter.formatCompactSummary(
                totalTokens = 1420,
                completionTokens = 520,
                isEstimated = false,
                tokensPerSecond = 48.24f,
            ),
        )
        assertEquals(
            "~420 tok · 35.0 tok/s",
            AiTokenMeter.formatCompactSummary(
                totalTokens = 420,
                completionTokens = 120,
                isEstimated = true,
                tokensPerSecond = 35.0f,
            ),
        )
        assertEquals(
            "输入 900 · 输出 520 · 48.2 tok/s（服务端统计）",
            AiTokenMeter.formatDetailedBreakdown(
                promptTokens = 900,
                completionTokens = 520,
                totalTokens = 1420,
                isEstimated = false,
                tokensPerSecond = 48.24f,
            ),
        )
    }
}
