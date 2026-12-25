package com.mygenshin.core.network

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject

data class OpenAiToolCallDelta(
    val index: Int,
    val id: String? = null,
    val name: String? = null,
    val argumentsDelta: String? = null,
)

data class OpenAiTokenUsage(
    val promptTokens: Int,
    val completionTokens: Int,
    val totalTokens: Int,
)

data class OpenAiSseChunk(
    val contentDelta: String? = null,
    val toolCallDeltas: List<OpenAiToolCallDelta> = emptyList(),
    val finishReason: String? = null,
    val usage: OpenAiTokenUsage? = null,
    val isDone: Boolean = false,
)

data class AssembledToolCall(
    val id: String,
    val name: String,
    val argumentsJson: String,
)

class OpenAiToolCallAccumulator {
    private class Builder {
        var id: String = ""
        var name: String = ""
        val args = StringBuilder()
    }

    private val builders = LinkedHashMap<Int, Builder>()

    fun accept(deltas: List<OpenAiToolCallDelta>) {
        for (d in deltas) {
            val b = builders.getOrPut(d.index) { Builder() }
            if (!d.id.isNullOrBlank()) b.id = d.id
            if (!d.name.isNullOrBlank()) b.name += d.name
            if (!d.argumentsDelta.isNullOrEmpty()) b.args.append(d.argumentsDelta)
        }
    }

    fun isEmpty(): Boolean = builders.isEmpty()

    fun buildAll(): List<AssembledToolCall> = builders.entries
        .sortedBy { it.key }
        .mapIndexed { idx, (_, b) ->
            AssembledToolCall(
                id = b.id.ifBlank { "call_$idx" },
                name = b.name.trim(),
                argumentsJson = b.args.toString().ifBlank { "{}" },
            )
        }
        .filter { it.name.isNotBlank() }
}

object OpenAiSseParser {

    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }

    fun parseLine(line: String): OpenAiSseChunk? {
        val trimmed = line.trim()
        if (!trimmed.startsWith("data:")) return null
        val payload = trimmed.removePrefix("data:").trim()
        if (payload.isEmpty()) return null
        if (payload == "[DONE]") return OpenAiSseChunk(isDone = true)

        val root = runCatching { json.parseToJsonElement(payload).jsonObject }.getOrNull() ?: return null
        val usage = parseUsage(root["usage"] as? JsonObject)
        val choices = root["choices"] as? JsonArray
        val first = choices?.firstOrNull() as? JsonObject
        if (first == null) {
            return if (usage != null) OpenAiSseChunk(usage = usage) else null
        }
        val finishReason = (first["finish_reason"] as? JsonPrimitive)?.content?.takeIf { it != "null" }
        val delta = first["delta"] as? JsonObject
            ?: return OpenAiSseChunk(finishReason = finishReason, usage = usage)

        val contentDelta = (delta["content"] as? JsonPrimitive)?.content
        val toolCalls = (delta["tool_calls"] as? JsonArray)?.mapNotNull { el ->
            val tc = el as? JsonObject ?: return@mapNotNull null
            val index = (tc["index"] as? JsonPrimitive)?.intOrNull ?: 0
            val id = (tc["id"] as? JsonPrimitive)?.content
            val fn = tc["function"] as? JsonObject
            val name = (fn?.get("name") as? JsonPrimitive)?.content
            val args = (fn?.get("arguments") as? JsonPrimitive)?.content
            OpenAiToolCallDelta(
                index = index,
                id = id,
                name = name,
                argumentsDelta = args,
            )
        }.orEmpty()

        return OpenAiSseChunk(
            contentDelta = contentDelta,
            toolCallDeltas = toolCalls,
            finishReason = finishReason,
            usage = usage,
        )
    }

    private fun parseUsage(obj: JsonObject?): OpenAiTokenUsage? {
        if (obj == null) return null
        val prompt = (obj["prompt_tokens"] as? JsonPrimitive)?.intOrNull
            ?: (obj["input_tokens"] as? JsonPrimitive)?.intOrNull
            ?: 0
        val completion = (obj["completion_tokens"] as? JsonPrimitive)?.intOrNull
            ?: (obj["output_tokens"] as? JsonPrimitive)?.intOrNull
            ?: 0
        val total = (obj["total_tokens"] as? JsonPrimitive)?.intOrNull
            ?: (prompt + completion)
        if (prompt <= 0 && completion <= 0 && total <= 0) return null
        return OpenAiTokenUsage(
            promptTokens = prompt.coerceAtLeast(0),
            completionTokens = completion.coerceAtLeast(0),
            totalTokens = total.coerceAtLeast(prompt + completion),
        )
    }
}
