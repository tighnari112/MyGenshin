package com.mygenshin.core.network

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AgentContextBudgeterTest {
    private val system = OpenAiChatRequestMessage("system", "助手")
    private val user = OpenAiChatRequestMessage("user", "查询")
    private fun call(id: String) = AssembledToolCall(id, "query", """{"id":"$id"}""")
    private fun response(id: String, data: String = """{"ok":true}""") =
        OpenAiChatRequestMessage("tool", content = data, toolCallId = id)

    private fun group(id: String, data: String = """{"ok":true}""") = listOf(
        OpenAiChatRequestMessage("assistant", toolCalls = listOf(call(id))),
        response(id, data),
    )

    private fun budget(
        turn: List<OpenAiChatRequestMessage>,
        available: Int,
        history: List<OpenAiChatRequestMessage> = emptyList(),
        keep: Int = 2,
    ): BudgetResult {
        val result = AgentContextBudgeter.budget(system, history, user, turn, available + 1280, 256, keep)
        assertEquals(available, result.report.availableTokens)
        assertEquals(result.messages.sumOf(AgentContextBudgeter::estimateMessageTokens), result.report.estimatedTokens)
        assertTrue(result.report.fitsBudget)
        return result
    }

    @Test
    fun estimatesCjkEscapedArgumentsReasoningAndModelDefaults() {
        with(AgentContextBudgeter) {
            assertEquals(0, estimateTokens(""))
            assertEquals(2, estimateTokens("abcd"))
            assertEquals(6, estimateTokens("角色面板"))
            val msg = OpenAiChatRequestMessage("assistant", "a")
            assertTrue(estimateMessageTokens(msg) > estimateTokens("a"))
            assertTrue(estimateMessageTokens(msg.copy(reasoningContent = "试算")) > estimateMessageTokens(msg))
            val manyQuotes = call("a").copy(argumentsJson = "\"".repeat(100))
            assertTrue(estimateMessageTokens(msg.copy(toolCalls = listOf(manyQuotes))) > 80)
            assertEquals(56_198, budget(system, emptyList(), user, contextLength = 0).report.availableTokens)
        }
    }

    @Test
    fun dropsOldHistoryExchangesBeforeCompactingCurrentTools() {
        val history = group("old", "旧".repeat(3000)) + OpenAiChatRequestMessage("user", "昨日")
        val current = group("a", "a".repeat(2500)) + group("b") + group("c")
        val result = budget(current, 1700, history)
        assertEquals(listOf(system, history.last(), user) + current, result.messages)
        assertEquals(1, result.report.droppedHistoryGroups)
        assertEquals(0, result.report.compactedToolResults)
        assertEquals(0, result.report.droppedCurrentToolGroups)
    }

    @Test
    fun preservesParallelCallsInResponseOrderAndDiscardsIncompleteOrDuplicateExchanges() {
        val head = OpenAiChatRequestMessage("assistant", toolCalls = listOf(call("a"), call("b")))
        val duplicate = head.copy(toolCalls = listOf(call("a"), call("a")))
        val turn = listOf(head, response("b"), response("a"), response("a"), duplicate, response("a"), head, response("a"))
        val result = budget(turn, 3000, listOf(response("orphan"), head, response("wrong")))
        assertEquals(listOf(system, user, head, response("b"), response("a")), result.messages)
    }

    @Test
    fun projectsNestedPtcFactsAndLeavesRecentGroupsUntouched() {
        val inner = """{"noise":"${"x".repeat(9000)}","character":{"name":"香菱","id":13},"stats":{"atk":2000}}"""
        val raw = buildJsonObject {
            put("ok", true)
            put("result_json", inner)
            put("uid", "123")
            put("sourceType", "enka")
            put("stdout", "noise\n".repeat(300) + "crit=72%")
        }.toString()
        val recent = group("b") + group("c")
        val result = budget(group("a", raw) + recent, 900)
        assertEquals(1, result.report.compactedToolResults)
        assertEquals(0, result.report.droppedCurrentToolGroups)
        assertEquals(recent, result.messages.takeLast(4))
        val summary = Json.parseToJsonElement(result.messages[3].content!!).jsonObject
        assertEquals("true", summary.getValue("truncated").jsonPrimitive.content)
        assertEquals("enka", summary.getValue("sourceType").jsonPrimitive.content)
        assertEquals("123", summary.getValue("uid").jsonPrimitive.content)
        assertEquals("crit=72%", summary.getValue("stdout").jsonPrimitive.content)
        val facts = Json.parseToJsonElement(summary.getValue("result_json").jsonPrimitive.content).jsonObject
        assertEquals("香菱", facts.getValue("character").jsonObject.getValue("name").jsonPrimitive.content)
        assertEquals("2000", facts.getValue("stats").jsonObject.getValue("atk").jsonPrimitive.content)
    }

    @Test
    fun removesOldestWholeToolGroupAndCountsOnlyToolGroupsForProtection() {
        val plain = OpenAiChatRequestMessage("assistant", "稍等")
        val current = group("a") + group("b") + plain + group("c") + plain
        val expected = listOf(system, user) + current.drop(2)
        val result = budget(current, expected.sumOf(AgentContextBudgeter::estimateMessageTokens))
        assertEquals(expected, result.messages)
        assertEquals(1, result.report.droppedCurrentToolGroups)
        assertEquals(listOf(system, user), budget(group("a"), 50, keep = 0).messages)
    }

    @Test
    fun extremePayloadsPreserveCallIdsJsonAndUnicodeBoundaries() {
        val raw = """{"ok":false,"error":"${"😀".repeat(14000)}","source":"wiki","emitted_surface_ids":["s1"]}"""
        val result = budget(group("big", raw), 460)
        assertEquals(1, result.report.compactedToolResults)
        assertEquals("big", result.messages.last().toolCallId)
        val summary = Json.parseToJsonElement(result.messages.last().content!!).jsonObject
        assertEquals("false", summary.getValue("ok").jsonPrimitive.content)
        assertEquals("""["s1"]""", summary.getValue("emitted_surface_ids").toString())
        assertTrue(summary.getValue("error").jsonPrimitive.content.endsWith("…"))
        val huge = user.copy(content = "😀".repeat(20000))
        val trimmed = AgentContextBudgeter.budget(system, emptyList(), huge, contextLength = 1536, maxOutputTokens = 256)
        assertTrue(trimmed.report.fitsBudget)
        assertEquals(system, trimmed.messages.first())
        val content = trimmed.messages.last().content!!
        assertEquals(content, content.toByteArray().decodeToString())
    }

    @Test
    fun impossibleReserveIsReportedWithoutLosingRequiredMessages() {
        val result = AgentContextBudgeter.budget(system, emptyList(), user, contextLength = 1024)
        assertFalse(result.report.fitsBudget)
        assertEquals(0, result.report.availableTokens)
        assertEquals(listOf(system, user), result.messages)
    }

    @Test
    fun repeatCountsAreCumulativeAcrossNestedObjectKeyOrdersButRespectArraysAndStrings() {
        val tracker = RepeatToolCallTracker()
        val original = """{"x":[1,2],"y":{"a":"a b","b":1}}"""
        val reordered = """ { "y": { "b": 1, "a":"a b" }, "x": [1, 2] } """
        assertNull(tracker.record("query", original).hint)
        val second = tracker.record("query", reordered)
        assertTrue(second.isRepeat && !second.shouldBlock && !second.hint.isNullOrBlank())
        assertFalse(tracker.record("other", original).isRepeat)
        assertFalse(tracker.record("query", original.replace("a b", "ab")).isRepeat)
        assertFalse(tracker.record("query", original.replace("1,2", "2,1")).isRepeat)
        val third = tracker.record("query", original)
        assertEquals(3, third.count)
        assertTrue(third.shouldBlock && !third.hint.isNullOrBlank())
    }

    @Test
    fun fullTurnWithLargeResultsRetainsBothRecentGroupsAndOnlyCompletePairs() {
        val raw = """{"ok":true,"id":1,"description":"${"x".repeat(27950)}"}"""
        val turn = (1..32).flatMap { group("call_$it", raw) }
        val result = AgentContextBudgeter.budget(system, emptyList(), user, turn)
        assertTrue(result.report.fitsBudget)
        assertTrue(result.report.compactedToolResults > 0)
        assertEquals(turn.takeLast(4), result.messages.takeLast(4))
        for ((request, reply) in result.messages.drop(2).chunked(2)) {
            assertEquals(request.toolCalls.single().id, reply.toolCallId)
            assertEquals("tool", reply.role)
        }
    }

    @Test
    fun largeNestedDetailsDoNotCrowdOutEntityAndStats() {
        val details = (1..16).joinToString(",") { """"detail$it":"${"无".repeat(240)}"""" }
        val raw = """{"result":{$details,"name":"雷神","stats":{"atk":2100}}}"""
        val reduced = AgentContextBudgeter.compactToolResultJson(raw, 200)
        assertTrue(AgentContextBudgeter.estimateTokens(reduced) <= 200)
        val facts = Json.parseToJsonElement(reduced).jsonObject.getValue("result").jsonObject
        assertEquals("雷神", facts.getValue("name").jsonPrimitive.content)
        assertEquals("2100", facts.getValue("stats").jsonObject.getValue("atk").jsonPrimitive.content)
    }

    @Test
    fun oversizedReasoningDoesNotRemoveSmallProtectedToolResponses() {
        val turn = group("a").toMutableList()
        turn[0] = turn[0].copy(reasoningContent = "推理".repeat(4000))
        val result = budget(turn, 500)
        assertEquals(turn.last(), result.messages.last())
        assertTrue(result.messages[2].reasoningContent!!.endsWith("[已截断]"))
        assertEquals(0, result.report.compactedToolResults)
    }

    @Test
    fun malformedToolResultsBecomeQuotedPreviews() {
        for (raw in listOf("oops", """{"value":bad}""", """{"partial":""")) {
            val result = AgentContextBudgeter.compactToolResultJson(raw)
            assertEquals(raw, Json.parseToJsonElement(result).jsonObject.getValue("result").jsonPrimitive.content)
        }
    }
}
