package com.mygenshin.core.network

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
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
    val reasoningDelta: String? = null,
    val toolCallDeltas: List<OpenAiToolCallDelta> = emptyList(),
    val finishReason: String? = null,
    val usage: OpenAiTokenUsage? = null,
    val isDone: Boolean = false,
    val serverErrorMessage: String? = null,
)

enum class OpenAiStreamTermination {
    DONE_MARKER, FINISH_REASON, UNEXPECTED_EOF, SERVER_ERROR, CANCELLED,
}

data class ToolCallValidationResult(
    val validCalls: List<AssembledToolCall>,
    val malformedCalls: List<AssembledToolCall>,
)

/**
 * Incrementally splits inline `<think>...</think>` blocks emitted inside `delta.content`
 * by some OpenAI-compatible models/proxies into separate reasoning vs. visible content streams,
 * even when tag boundaries are split across arbitrary SSE chunks.
 */
class ThinkTagStreamSplitter {
    private var inThink = false
    private var sawThink = false
    private var trimLeadingContentWhitespace = false
    private val pending = StringBuilder()

    data class Output(
        val content: String = "",
        val reasoning: String = "",
    )

    fun push(chunk: String): Output {
        if (chunk.isEmpty()) return Output()
        pending.append(chunk)
        val contentOut = StringBuilder()
        val reasoningOut = StringBuilder()

        while (pending.isNotEmpty()) {
            val current = pending.toString()
            if (!inThink) {
                val openIdx = current.indexOf(OPEN_TAG)
                if (openIdx >= 0) {
                    if (openIdx > 0) {
                        appendContent(contentOut, current.substring(0, openIdx))
                    }
                    pending.delete(0, openIdx + OPEN_TAG.length)
                    inThink = true
                    sawThink = true
                    continue
                }
                val partialLen = trailingPrefixLength(current, OPEN_TAG)
                val safeLen = current.length - partialLen
                if (safeLen > 0) {
                    appendContent(contentOut, current.substring(0, safeLen))
                    pending.delete(0, safeLen)
                }
                break
            } else {
                val closeIdx = current.indexOf(CLOSE_TAG)
                if (closeIdx >= 0) {
                    if (closeIdx > 0) {
                        reasoningOut.append(current, 0, closeIdx)
                    }
                    pending.delete(0, closeIdx + CLOSE_TAG.length)
                    inThink = false
                    trimLeadingContentWhitespace = true
                    continue
                }
                val partialLen = trailingPrefixLength(current, CLOSE_TAG)
                val safeLen = current.length - partialLen
                if (safeLen > 0) {
                    reasoningOut.append(current, 0, safeLen)
                    pending.delete(0, safeLen)
                }
                break
            }
        }

        return Output(
            content = contentOut.toString(),
            reasoning = reasoningOut.toString(),
        )
    }

    fun flush(): Output {
        if (pending.isEmpty()) return Output()
        val rest = pending.toString()
        pending.setLength(0)
        return if (inThink) {
            Output(reasoning = rest)
        } else {
            val contentOut = StringBuilder()
            appendContent(contentOut, rest)
            Output(content = contentOut.toString())
        }
    }

    private fun appendContent(target: StringBuilder, text: String) {
        if (text.isEmpty()) return
        if (trimLeadingContentWhitespace) {
            val trimmed = text.trimStart('\r', '\n', ' ', '\t')
            if (trimmed.isEmpty()) return
            trimLeadingContentWhitespace = false
            target.append(trimmed)
        } else {
            target.append(text)
        }
    }

    private fun trailingPrefixLength(text: String, tag: String): Int {
        val maxCheck = minOf(text.length, tag.length - 1)
        for (len in maxCheck downTo 1) {
            if (text.endsWith(tag.substring(0, len))) return len
        }
        return 0
    }

    companion object {
        private const val OPEN_TAG = "<think>"
        private const val CLOSE_TAG = "</think>"
    }
}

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
    private val slotById = LinkedHashMap<String, Int>()

    fun accept(deltas: List<OpenAiToolCallDelta>) {
        for (d in deltas) {
            val rawId = d.id?.trim().orEmpty()
            val slotIndex = when {
                rawId.isNotEmpty() && rawId in slotById -> slotById.getValue(rawId)
                rawId.isNotEmpty() && builders[d.index]?.id?.isNotBlank() == true && builders[d.index]?.id != rawId -> {
                    // Proxy omitted `index` (defaulted to 0) on a distinct parallel tool call; allocate a fresh slot.
                    (builders.keys.maxOrNull() ?: -1) + 1
                }
                else -> d.index
            }
            val b = builders.getOrPut(slotIndex) { Builder() }
            if (rawId.isNotEmpty()) {
                b.id = rawId
                slotById[rawId] = slotIndex
            }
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

    private val secret = Regex(
        """(?i)\b(?:bearer\s+[\w.+/=-]+|sk-[\w-]+|(?:api[_-]?key|access_token|token|password)["']?\s*[:=]\s*["']?[^"'\s&,;]+)""",
    )

    /** Accept plain JSON error bodies as well as a single SSE data line. */
    fun parseInlineError(rawLine: String): String? {
        val payload = rawLine.trim().removePrefix("data:").trimStart()
        if (!payload.startsWith('{')) return null
        val root = runCatching { json.parseToJsonElement(payload) as? JsonObject }.getOrNull() ?: return null
        return errorMessage(root)
    }

    private fun errorMessage(root: JsonObject): String? {
        val error = root["error"]
        val message = when (error) {
            null, JsonNull -> return null
            is JsonObject -> (error["message"] as? JsonPrimitive)?.takeIf { it.isString }?.content
                ?: (error["code"] as? JsonPrimitive)?.takeUnless { it is JsonNull }?.content
            is JsonPrimitive -> if (error.isString) error.content else return null
            else -> return null
        }
        // Never echo metadata, response bodies, or credentials from the proxy.
        return message.orEmpty().take(1024).replace(secret, "[已隐藏]")
            .map { if (it.isISOControl()) ' ' else it }.joinToString("").trim()
            .take(256).dropLastWhile { it.isHighSurrogate() }.ifBlank { "服务端返回错误" }
    }

    /** Cancellation is reported by the transport, never inferred from EOF. */
    fun classifyTermination(
        sawDone: Boolean,
        finishReason: String?,
        serverError: String?,
    ): OpenAiStreamTermination = when {
        serverError != null -> OpenAiStreamTermination.SERVER_ERROR
        sawDone -> OpenAiStreamTermination.DONE_MARKER
        !finishReason.isNullOrBlank() -> OpenAiStreamTermination.FINISH_REASON
        else -> OpenAiStreamTermination.UNEXPECTED_EOF
    }

    fun validateToolCalls(calls: List<AssembledToolCall>): ToolCallValidationResult {
        val (valid, malformed) = calls.partition { parseToolJson(it.argumentsJson) is JsonObject }
        return ToolCallValidationResult(valid, malformed)
    }

    fun parseLine(line: String): OpenAiSseChunk? {
        val trimmed = line.trim()
        if (!trimmed.startsWith("data:")) return null
        val payload = trimmed.removePrefix("data:").trim()
        if (payload.isEmpty()) return null
        if (payload == "[DONE]") return OpenAiSseChunk(isDone = true)

        val root = runCatching { json.parseToJsonElement(payload).jsonObject }.getOrNull() ?: return null
        val usage = parseUsage(root["usage"] as? JsonObject)
        errorMessage(root)?.let { return OpenAiSseChunk(usage = usage, serverErrorMessage = it) }
        val choices = root["choices"] as? JsonArray
        val first = choices?.firstOrNull() as? JsonObject
        if (first == null) {
            return if (usage != null) OpenAiSseChunk(usage = usage) else null
        }
        val finishReason = (first["finish_reason"] as? JsonPrimitive)?.content?.takeIf { it != "null" }
        val delta = first["delta"] as? JsonObject
            ?: return OpenAiSseChunk(finishReason = finishReason, usage = usage)

        val contentDelta = (delta["content"] as? JsonPrimitive)?.takeIf { it.isString }?.content
        val reasoningDelta = (delta["reasoning_content"] as? JsonPrimitive)?.takeIf { it.isString }?.content
            ?: (delta["reasoning"] as? JsonPrimitive)?.takeIf { it.isString }?.content
            ?: (delta["thinking"] as? JsonPrimitive)?.takeIf { it.isString }?.content
        val toolCalls = (delta["tool_calls"] as? JsonArray)?.mapNotNull { el ->
            val tc = el as? JsonObject ?: return@mapNotNull null
            val index = (tc["index"] as? JsonPrimitive)?.intOrNull ?: 0
            val id = (tc["id"] as? JsonPrimitive)?.takeIf { it.isString }?.content
            val fn = tc["function"] as? JsonObject
            val name = (fn?.get("name") as? JsonPrimitive)?.takeIf { it.isString }?.content
            val args = (fn?.get("arguments") as? JsonPrimitive)?.takeIf { it.isString }?.content
            OpenAiToolCallDelta(
                index = index,
                id = id,
                name = name,
                argumentsDelta = args,
            )
        }.orEmpty()

        return OpenAiSseChunk(
            contentDelta = contentDelta,
            reasoningDelta = reasoningDelta,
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

/** Validate tool inputs and projections independently of the lenient SSE envelope parser. */
internal fun parseToolJson(raw: String): JsonElement? = runCatching {
    Json.parseToJsonElement(raw).takeIf { hasValidLiterals(it) && !hasRawControlInString(raw) }
}.getOrNull()

// Json.parseToJsonElement accepts unquoted literals such as {"x":oops} even in strict mode.
private val jsonLiteral = Regex("""true|false|null|-?(?:0|[1-9][0-9]*)(?:\.[0-9]+)?(?:[eE][+-]?[0-9]+)?""")

private fun hasValidLiterals(value: JsonElement): Boolean = when (value) {
    is JsonObject -> value.values.all(::hasValidLiterals)
    is JsonArray -> value.all(::hasValidLiterals)
    is JsonPrimitive -> value.isString || jsonLiteral.matches(value.content)
}

private fun hasRawControlInString(raw: String): Boolean {
    var quoted = false
    var escaped = false
    for (c in raw) {
        if (quoted && c < ' ') return true
        if (c == '"' && !escaped) quoted = !quoted
        escaped = c == '\\' && !escaped
    }
    return false
}
