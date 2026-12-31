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

    @Test
    fun errorsInSuccessfulHttpResponsesTakePriorityOverDeltas() {
        val body = """{"error":{"message":"rate limit exceeded","code":"429"},"choices":[{"delta":{"content":"ignore"}}]}"""
        val chunk = OpenAiSseParser.parseLine("data: $body")
        assertEquals("rate limit exceeded", chunk?.serverErrorMessage)
        assertNull(chunk?.contentDelta)
        assertEquals("rate limit exceeded", OpenAiSseParser.parseInlineError(body))
        val stringError = """{"error":"context_length_exceeded"}"""
        assertEquals("context_length_exceeded", OpenAiSseParser.parseInlineError(stringError))
        assertEquals("context_length_exceeded", OpenAiSseParser.parseLine("data: $stringError")?.serverErrorMessage)
        assertEquals("429", OpenAiSseParser.parseInlineError("""{"error":{"code":429}}"""))
        assertNull(OpenAiSseParser.parseInlineError("""{"error":null}"""))
        assertNull(OpenAiSseParser.parseInlineError("""{"choices":[]}"""))
        assertNull(OpenAiSseParser.parseInlineError("not JSON"))
        assertNull(OpenAiSseParser.parseLine(body))
    }

    @Test
    fun serverMessagesAreBoundedAndRedacted() {
        val raw = """{"error":{"message":"Bearer toksecret\nsk-secret api_key=secret xxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxx","raw":"secret"}}"""
        val message = requireNotNull(OpenAiSseParser.parseInlineError(raw))
        assertTrue(message.length in 1..256)
        assertTrue("secret" !in message && '\n' !in message)
        assertEquals("服务端返回错误", OpenAiSseParser.parseInlineError("""{"error":{"body":"secret"}}"""))
    }

    @Test
    fun terminationDistinguishesEofFromExplicitEndAndError() {
        val reason = OpenAiSseParser.parseLine("""data: {"choices":[{"finish_reason":"stop"}]}""")?.finishReason
        val done = OpenAiSseParser.parseLine("data: [DONE]")?.isDone == true
        with(OpenAiSseParser) {
            assertEquals(OpenAiStreamTermination.DONE_MARKER, classifyTermination(done, reason, null))
            assertEquals(OpenAiStreamTermination.FINISH_REASON, classifyTermination(false, reason, null))
            assertEquals(OpenAiStreamTermination.UNEXPECTED_EOF, classifyTermination(false, " ", null))
            assertEquals(OpenAiStreamTermination.SERVER_ERROR, classifyTermination(done, reason, "failed"))
        }
    }

    @Test
    fun validatesInterleavedCallsWithoutExecutingPartialArguments() {
        val acc = OpenAiToolCallAccumulator()
        acc.accept(
            listOf(
                OpenAiToolCallDelta(1, "b", "query", """{"id":"""),
                OpenAiToolCallDelta(0, "a", "run", """{"code":"var x ="""),
                OpenAiToolCallDelta(2, "c", "list", "{"),
            ),
        )
        acc.accept(listOf(OpenAiToolCallDelta(2, argumentsDelta = "}"), OpenAiToolCallDelta(1, argumentsDelta = "2}")))
        val calls = acc.buildAll()
        val result = OpenAiSseParser.validateToolCalls(calls)
        assertEquals(listOf("b", "c"), result.validCalls.map { it.id })
        assertEquals(listOf("""{"id":2}""", "{}"), result.validCalls.map { it.argumentsJson })
        assertEquals(listOf(calls.first()), result.malformedCalls)
        val invalid = listOf("[]", "true", "null", "", "{}{}", "{key:1}", """{"a":oops}""", """{"x":1,}""")
            .map { AssembledToolCall("id", "run", it) }
        assertEquals(invalid, OpenAiSseParser.validateToolCalls(invalid).malformedCalls)
    }

    @Test
    fun thinkTagsSplitOneCharacterAtATimeKeepUnfinishedLiteralSuffix() {
        val splitter = ThinkTagStreamSplitter()
        val parts = "前<think>查</think>\n答<th".map { splitter.push(it.toString()) } + splitter.flush()
        assertEquals("查", parts.joinToString("") { it.reasoning })
        assertEquals("前答<th", parts.joinToString("") { it.content })
    }

    @Test
    fun validatesNestedLiteralsAndEscapedControlCharacters() {
        val valid = AssembledToolCall("a", "run", """{"args":[true,null,-1.23e+7,{"text":"a\nb"}]}""")
        val invalid = listOf("""{"args":[01]}""", """{"args":{"x":NaN}}""", "{\"x\":\"a\nb\"}")
            .map { valid.copy(argumentsJson = it) }
        val result = OpenAiSseParser.validateToolCalls(invalid + valid)
        assertEquals(listOf(valid), result.validCalls)
        assertEquals(invalid, result.malformedCalls)
    }

    @Test
    fun `omitted tool_call index with distinct ids allocates separate slots instead of colliding`() {
        val acc = OpenAiToolCallAccumulator()
        val line1 = """data: {"choices":[{"delta":{"tool_calls":[{"id":"call_1","function":{"name":"tool_a","arguments":"{\"a\":1}"}}]}}]}"""
        val line2 = """data: {"choices":[{"delta":{"tool_calls":[{"id":"call_2","function":{"name":"tool_b","arguments":"{\"b\":2}"}}]}}]}"""
        OpenAiSseParser.parseLine(line1)?.let { acc.accept(it.toolCallDeltas) }
        OpenAiSseParser.parseLine(line2)?.let { acc.accept(it.toolCallDeltas) }
        val built = acc.buildAll()
        assertEquals(2, built.size)
        assertEquals(listOf("call_1", "call_2"), built.map { it.id })
        assertEquals(listOf("tool_a", "tool_b"), built.map { it.name })
    }
}
