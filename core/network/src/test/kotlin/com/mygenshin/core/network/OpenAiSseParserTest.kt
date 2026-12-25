package com.mygenshin.core.network

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class OpenAiSseParserTest {

    @Test
    fun `parses streamed text deltas and DONE sentinel`() {
        val c1 = OpenAiSseParser.parseLine("""data: {"choices":[{"delta":{"content":"你好"},"finish_reason":null}]}""")
        assertNotNull(c1)
        assertEquals("你好", c1?.contentDelta)
        assertNull(c1?.finishReason)

        val done = OpenAiSseParser.parseLine("data: [DONE]")
        assertNotNull(done)
        assertTrue(done!!.isDone)

        assertNull(OpenAiSseParser.parseLine(": keepalive"))
        assertNull(OpenAiSseParser.parseLine(""))
    }

    @Test
    fun `accumulates multi-chunk tool_calls accurately`() {
        val acc = OpenAiToolCallAccumulator()
        val line1 = """data: {"choices":[{"delta":{"tool_calls":[{"index":0,"id":"call_abc","type":"function","function":{"name":"query_wiki","arguments":"{\"query\":"}}]}}]}"""
        val line2 = """data: {"choices":[{"delta":{"tool_calls":[{"index":0,"function":{"arguments":"\"雷神\"}"}}]},"finish_reason":"tool_calls"}]}"""

        OpenAiSseParser.parseLine(line1)?.let { acc.accept(it.toolCallDeltas) }
        val chunk2 = OpenAiSseParser.parseLine(line2)
        chunk2?.let { acc.accept(it.toolCallDeltas) }

        assertEquals("tool_calls", chunk2?.finishReason)
        val built = acc.buildAll()
        assertEquals(1, built.size)
        assertEquals("call_abc", built[0].id)
        assertEquals("query_wiki", built[0].name)
        assertEquals("""{"query":"雷神"}""", built[0].argumentsJson)
    }

    @Test
    fun `parses trailing usage chunk even when choices array is empty`() {
        val usageLine = """data: {"id":"chatcmpl-1","choices":[],"usage":{"prompt_tokens":320,"completion_tokens":180,"total_tokens":500}}"""
        val chunk = OpenAiSseParser.parseLine(usageLine)
        assertNotNull(chunk)
        assertNotNull(chunk?.usage)
        assertEquals(320, chunk?.usage?.promptTokens)
        assertEquals(180, chunk?.usage?.completionTokens)
        assertEquals(500, chunk?.usage?.totalTokens)
    }

    @Test
    fun `normalizes OpenAI compatible base URLs cleanly`() {
        assertEquals(
            "https://api.deepseek.com/v1/chat/completions",
            OpenAiStreamClient.normalizeEndpoint("https://api.deepseek.com/v1/"),
        )
        assertEquals(
            "https://api.deepseek.com/v1/chat/completions",
            OpenAiStreamClient.normalizeEndpoint("https://api.deepseek.com/v1/chat/completions"),
        )
    }

    @Test
    fun `parses reasoning_content and ignores JsonNull content safely`() {
        val r1 = OpenAiSseParser.parseLine(
            """data: {"choices":[{"delta":{"content":null,"reasoning_content":"先查角色面板"},"finish_reason":null}]}""",
        )
        assertNotNull(r1)
        assertNull(r1?.contentDelta)
        assertEquals("先查角色面板", r1?.reasoningDelta)

        val r2 = OpenAiSseParser.parseLine(
            """data: {"choices":[{"delta":{"reasoning":"再算期望"},"finish_reason":null}]}""",
        )
        assertEquals("再算期望", r2?.reasoningDelta)
    }

    @Test
    fun `splits inline think tags across arbitrary SSE chunk boundaries`() {
        val splitter = ThinkTagStreamSplitter()
        val content = StringBuilder()
        val reasoning = StringBuilder()
        val chunks = listOf("<thi", "nk>第一步：", "查雷神</th", "ink>\n\n最终结论")
        for (c in chunks) {
            val out = splitter.push(c)
            content.append(out.content)
            reasoning.append(out.reasoning)
        }
        val tail = splitter.flush()
        content.append(tail.content)
        reasoning.append(tail.reasoning)

        assertEquals("第一步：查雷神", reasoning.toString())
        assertEquals("最终结论", content.toString())
    }
}
