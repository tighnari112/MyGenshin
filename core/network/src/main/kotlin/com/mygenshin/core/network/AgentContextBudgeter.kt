package com.mygenshin.core.network

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject

data class BudgetReport(
    val estimatedTokens: Int,
    val availableTokens: Int,
    val droppedHistoryGroups: Int,
    val compactedToolResults: Int,
    val droppedCurrentToolGroups: Int,
) {
    /** Do not send if the required messages and call signatures alone exceed the window. */
    val fitsBudget: Boolean get() = estimatedTokens <= availableTokens
}

data class BudgetResult(val messages: List<OpenAiChatRequestMessage>, val report: BudgetReport)

object AgentContextBudgeter {
    // Tenths of a token. Count non-ASCII (including CJK and surrogate pairs) conservatively.
    fun estimateTokens(text: String): Int {
        var tenths = 0L
        for (c in text) tenths += if (c.code < 128) 4 else 15
        return ((tenths + 9) / 10).coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
    }

    fun estimateMessageTokens(msg: OpenAiChatRequestMessage): Int {
        var tokens = 8L + estimateTokens(msg.role) + estimateTokens(msg.content.orEmpty()) +
            estimateTokens(msg.reasoningContent.orEmpty())
        msg.toolCallId?.let { tokens += 6L + estimateTokens(it) }
        for (call in msg.toolCalls) {
            // The chat wire format nests an escaped arguments string in a function object.
            tokens += 32L + estimateTokens(call.id) + estimateTokens(call.name) +
                estimateTokens(JsonPrimitive(call.argumentsJson).toString())
        }
        return tokens.coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
    }

    private class MessageGroup(val messages: List<OpenAiChatRequestMessage>) {
        val isToolGroup = messages.first().toolCalls.isNotEmpty()
        val tokens = messages.sumOf { estimateMessageTokens(it).toLong() }
    }

    /** Discard orphan responses and incomplete exchanges even when there is plenty of space. */
    private fun groupMessages(messages: List<OpenAiChatRequestMessage>, onInvalid: () -> Unit) = buildList {
        var index = 0
        while (index < messages.size) {
            val head = messages[index++]
            if (head.role == "tool") {
                onInvalid()
                continue
            }
            if (head.toolCalls.isEmpty()) {
                add(MessageGroup(listOf(head)))
                continue
            }
            val pending = head.toolCalls.mapTo(mutableSetOf()) { it.id }
            val valid = head.role == "assistant" && pending.size == head.toolCalls.size && pending.none { it.isBlank() }
            val exchange = mutableListOf(head)
            while (index < messages.size && messages[index].role == "tool") {
                val response = messages[index++]
                if (response.toolCalls.isEmpty() && pending.remove(response.toolCallId)) {
                    exchange += response
                } else {
                    onInvalid()
                }
            }
            if (valid && pending.isEmpty()) add(MessageGroup(exchange)) else onInvalid()
        }
    }

    /** Pass only messages following the current user in [currentTurnMessages]. Rebudget the original list each round. */
    fun budget(
        systemMessage: OpenAiChatRequestMessage,
        historyMessages: List<OpenAiChatRequestMessage>,
        currentUserMessage: OpenAiChatRequestMessage,
        currentTurnMessages: List<OpenAiChatRequestMessage> = emptyList(),
        contextLength: Int? = null,
        maxOutputTokens: Int? = null,
        keepRecentToolGroups: Int = 2,
        toolsTokens: Int = 0,
    ): BudgetResult {
        val context = contextLength?.takeIf { it > 0 } ?: 65_536
        val output = maxOutputTokens?.takeIf { it > 0 } ?: 4_096
        val margin = maxOf(1024, (context * 0.08).toInt())
        val available = (context.toLong() - output - margin - toolsTokens.coerceAtLeast(0)).coerceAtLeast(0).toInt()
        var droppedHistory = 0
        var droppedTools = 0
        var compacted = 0
        val history = groupMessages(historyMessages) { droppedHistory++ }
        val turn = groupMessages(currentTurnMessages) { droppedTools++ }.toMutableList()
        var total = estimateMessageTokens(systemMessage).toLong() + estimateMessageTokens(currentUserMessage) +
            history.sumOf { it.tokens } + turn.sumOf { it.tokens }

        var firstHistory = 0
        while (total > available && firstHistory < history.size) {
            total -= history[firstHistory++].tokens
            droppedHistory++
        }

        val older = turn.indices.filter { turn[it].isToolGroup }.dropLast(keepRecentToolGroups.coerceAtLeast(0))
        for (index in older) {
            if (total <= available) break
            val group = turn[index]
            val reduced = MessageGroup(group.messages.map { msg ->
                if (msg.role != "tool" || msg.content == null) return@map msg
                val cost = estimateTokens(msg.content)
                if (cost < 64) return@map msg
                val summary = compactToolResultJson(msg.content, minOf(768, cost / 2))
                if (estimateTokens(summary) >= cost) return@map msg
                compacted++
                msg.copy(content = summary)
            })
            turn[index] = reduced
            total -= group.tokens - reduced.tokens
        }

        val removed = mutableSetOf<Int>()
        for (index in older) {
            if (total <= available) break
            total -= turn[index].tokens
            removed += index
            droppedTools++
        }

        val result = mutableListOf(systemMessage)
        for (i in firstHistory until history.size) result += history[i].messages
        result += currentUserMessage
        turn.forEachIndexed { index, group -> if (index !in removed) result += group.messages }

        // Last resort: shrink tool/turn payloads first (never truncate systemMessage at index 0);
        // only truncate currentUserMessage if total still exceeds available after shrinking all other messages.
        val userIdx = 1 + (firstHistory until history.size).sumOf { history[it].messages.size }
        if (total > available) {
            val shrinkableIndices = result.indices
                .filter { idx -> idx != 0 }
                .sortedWith(
                    compareByDescending<Int> { result[it].role == "tool" }
                        .thenBy { idx -> idx == userIdx }
                        .thenByDescending {
                            estimateTokens(result[it].content.orEmpty()) + estimateTokens(result[it].reasoningContent.orEmpty())
                        },
                )
            for (index in shrinkableIndices) {
                if (total <= available) break
                val msg = result[index]
                val reasoning = estimateTokens(msg.reasoningContent.orEmpty())
                if (reasoning > 32) {
                    // Reasoning models may require this field on replay, so keep a non-empty prefix.
                    val target = (reasoning - (total - available)).coerceAtLeast(32).toInt()
                    val shorter = truncateText(msg.reasoningContent.orEmpty(), target)
                    result[index] = msg.copy(reasoningContent = shorter)
                    total -= reasoning - estimateTokens(shorter)
                }
                if (total <= available || msg.content == null) continue
                val cost = estimateTokens(msg.content)
                val target = (cost - (total - available)).coerceAtLeast(32).toInt()
                if (target >= cost) continue
                val shorter = if (msg.role == "tool") {
                    compacted++
                    compactToolResultJson(msg.content, target)
                } else {
                    truncateText(msg.content, target)
                }
                result[index] = result[index].copy(content = shorter)
                total -= cost - estimateTokens(shorter)
            }
        }
        return BudgetResult(
            result,
            BudgetReport(
                estimatedTokens = total.coerceAtMost(Int.MAX_VALUE.toLong()).toInt(),
                availableTokens = available,
                droppedHistoryGroups = droppedHistory,
                compactedToolResults = compacted,
                droppedCurrentToolGroups = droppedTools,
            ),
        )
    }

    private fun truncateText(text: String, target: Int): String {
        val suffix = "…[已截断]"
        var remaining = (target - estimateTokens(suffix)) * 10L
        var end = 0
        while (end < text.length) {
            remaining -= if (text[end].code < 128) 4 else 15
            if (remaining < 0) break
            end++
        }
        return text.safePrefix(end) + suffix
    }

    private val priority = listOf(
        "ok", "error", "source", "sourceType", "uid", "emitted_surface_ids", "timed_out", "rejected_sub_call_count",
        "id", "name", "character", "weapon", "set", "stats", "computed", "result", "result_json", "stdout", "logs",
    )

    /** Preserve PTC's nested result_json string and mark every lossy projection explicitly. */
    fun compactToolResultJson(raw: String, maxTokens: Int = 768): String {
        val parsed = parseToolJson(raw)
        if (parsed != null && estimateTokens(raw) <= maxTokens) return raw
        val root = parsed as? JsonObject ?: buildJsonObject { put("result", parsed ?: JsonPrimitive(raw)) }
        val fields = linkedMapOf<String, JsonElement>("truncated" to JsonPrimitive(true))
        if (estimateTokens(JsonObject(fields).toString()) > maxTokens) return "{}"
        for (key in orderedKeys(root)) {
            if (key == "truncated") continue
            val original = root.getValue(key)
            val nested = if (key == "result_json" && original is JsonPrimitive && original.isString) {
                parseToolJson(original.content)
            } else null
            val value = when {
                nested != null -> nested
                key == "stdout" && original is JsonPrimitive && original.isString -> {
                    val lines = original.content.lineSequence().filter { it.isNotBlank() }
                    val facts = lines.filter { line -> line.any(Char::isDigit) || '=' in line || ':' in line }.take(6).toList()
                    JsonPrimitive(facts.ifEmpty { lines.take(3).toList() }.joinToString("\n") { it.safePrefix(120) })
                }
                else -> original
            }
            // Reduce detail before dropping a large result object containing useful stats.
            for (limit in listOf(160, 48, 16)) {
                val fact = project(value, limit)
                fields[key] = if (nested != null) JsonPrimitive(fact.toString()) else fact
                if (estimateTokens(JsonObject(fields).toString()) <= maxTokens) break
                fields.remove(key)
            }
        }
        return JsonObject(fields).toString()
    }

    private fun orderedKeys(obj: JsonObject): List<String> =
        priority.filter { it in obj } + obj.keys.asSequence().filterNot { it in priority }.take(8).toList()

    private fun project(value: JsonElement, limit: Int, depth: Int = 0): JsonElement = when {
        value is JsonPrimitive -> if (value.isString && value.content.length > limit) {
            JsonPrimitive(value.content.safePrefix(limit) + "…")
        } else value
        depth >= 4 -> JsonPrimitive("…")
        value is JsonArray -> JsonArray(value.take((limit / 16).coerceAtMost(6)).map { project(it, limit, depth + 1) })
        value is JsonObject -> JsonObject(
            orderedKeys(value).take(limit / 4).associateWith { project(value.getValue(it), limit, depth + 1) },
        )
        else -> value
    }

    private fun String.safePrefix(length: Int) = take(length).dropLastWhile { it.isHighSurrogate() }
}

data class RepeatToolCallDecision(
    val count: Int,
    val shouldBlock: Boolean,
    val hint: String?,
) {
    val isRepeat: Boolean get() = count >= 2
}

/** One tracker per user turn. Array order and whitespace inside strings are significant. */
class RepeatToolCallTracker(private val blockThreshold: Int = 3) {
    init {
        require(blockThreshold >= 2)
    }

    private val counts = mutableMapOf<Pair<String, JsonElement>, Int>()

    fun record(toolName: String, argumentsJson: String): RepeatToolCallDecision {
        // JsonObject equality/hashCode use Map semantics recursively, independent of key order.
        val key = toolName to (parseToolJson(argumentsJson) ?: JsonPrimitive(argumentsJson.trim()))
        val count = counts.getOrDefault(key, 0) + 1
        counts[key] = count
        val blocked = count >= blockThreshold
        val hint = when {
            blocked -> "已阻止重复调用，请复用已有工具结果作答，或修改参数后再查询。"
            count >= 2 -> "已使用相同参数调用过该工具，请优先复用已有结果。"
            else -> null
        }
        return RepeatToolCallDecision(count, blocked, hint)
    }
}
