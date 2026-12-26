package com.mygenshin.feature.assistant

import com.mygenshin.feature.assistant.rich.RichBlock
import com.mygenshin.feature.assistant.rich.RichMarkdownParser
import com.mygenshin.feature.assistant.rich.StreamingMarkdownPrefixCache
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class StreamingMarkdownPrefixCacheTest {

    @Test
    fun `incremental streaming cache matches full parse across paragraphs, code fences, and math blocks`() {
        val full = """
            # 宵宫配队分析

            第一段普通说明文字，包含 **加粗** 与行内公式 ${'$'}1 + 0.5${'$'}。

            ```kotlin
            fun calc(atk: Double): Double {
                return atk * 1.5
            }
            ```

            $$
            \text{DMG} = \text{ATK} \times (1 + \text{Bonus})
            $$

            最后一段结论与推荐配队。
        """.trimIndent()

        val cache = StreamingMarkdownPrefixCache()
        var streamed = ""
        val chunkSize = 19
        var lastBlocks: List<RichBlock> = emptyList()
        var pos = 0
        while (pos < full.length) {
            val end = (pos + chunkSize).coerceAtMost(full.length)
            streamed += full.substring(pos, end)
            lastBlocks = cache.parseIncremental(streamed)
            assertTrue("Should produce blocks while streaming", lastBlocks.isNotEmpty())
            pos = end
        }

        val expectedFinal = RichMarkdownParser.parse(full, isStreaming = false)
        assertEquals(expectedFinal.size, lastBlocks.size)
        assertEquals(expectedFinal.map { it::class }, lastBlocks.map { it::class })
    }

    @Test
    fun `cache resets cleanly when stream restarts with different content`() {
        val cache = StreamingMarkdownPrefixCache()
        cache.parseIncremental("第一轮段落一\n\n第一轮段落二")
        val fresh = cache.parseIncremental("全新回复开始")
        assertEquals(1, fresh.size)
        assertTrue(fresh.first() is RichBlock.Paragraph)
    }
}
