package com.mygenshin.core.network

import com.mygenshin.core.model.AiDiscoveredModel
import com.mygenshin.core.model.AiModelMetadataCatalog
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.floatOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import okhttp3.Call
import okhttp3.Callback
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import java.io.EOFException
import java.io.IOException
import java.io.InterruptedIOException
import java.net.SocketException
import java.net.SocketTimeoutException
import javax.net.ssl.SSLException
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

data class OpenAiToolDefinition(
    val name: String,
    val description: String,
    val parametersSchema: JsonObject,
)

data class OpenAiChatRequestMessage(
    val role: String, // system / user / assistant / tool
    val content: String? = null,
    val reasoningContent: String? = null,
    val toolCalls: List<AssembledToolCall> = emptyList(),
    val toolCallId: String? = null,
)

data class OpenAiStreamRoundResult(
    val content: String,
    val reasoning: String = "",
    val toolCalls: List<AssembledToolCall>,
    val finishReason: String?,
    val usage: OpenAiTokenUsage? = null,
    val sawDoneMarker: Boolean = false,
    val truncatedEof: Boolean = false,
    val termination: OpenAiStreamTermination = OpenAiStreamTermination.FINISH_REASON,
    val malformedToolCalls: List<AssembledToolCall> = emptyList(),
)

class OpenAiHttpException(
    val statusCode: Int,
    override val message: String,
) : IOException(message)

class OpenAiStreamClient(
    private val httpClient: OkHttpClient = defaultStreamClient(),
) {

    suspend fun fetchModels(
        baseUrl: String,
        apiKey: String,
    ): List<AiDiscoveredModel> = withContext(Dispatchers.IO) {
        val endpoint = normalizeModelsEndpoint(baseUrl)
        val reqBuilder = Request.Builder()
            .url(endpoint)
            .get()
            .header("Accept", "application/json")
        buildRequestHeaders(
            baseUrl = baseUrl,
            apiKey = apiKey,
            sessionId = MODEL_DISCOVERY_SESSION_ID,
        ).forEach { (k, v) -> reqBuilder.header(k, v) }

        val call = httpClient.newCall(reqBuilder.build())
        executeCancellable(call).use { response ->
            if (!response.isSuccessful) {
                val rawErr = runCatching { response.peekBody(4096).string() }.getOrDefault("")
                val safeErr = NetworkErrorSanitizer.sanitizeBodySnippet(rawErr)
                throw OpenAiHttpException(
                    statusCode = response.code,
                    message = "获取模型列表失败 (HTTP ${response.code})${if (safeErr.isNotBlank()) ": $safeErr" else ""}",
                )
            }
            val bodyStr = response.body.string()
            if (bodyStr.isBlank()) {
                throw IOException("模型列表响应为空")
            }
            parseModelsResponse(bodyStr)
        }
    }

    /**
     * Streams a chat completion over SSE in the caller's coroutine context (caller MUST run on
     * an I/O dispatcher, e.g. via `flow { ... }.flowOn(Dispatchers.IO)`), so [onTextDelta] can
     * safely `emit()` into a Kotlin `Flow` without violating Flow context preservation.
     */
    suspend fun streamChatCompletion(
        baseUrl: String,
        apiKey: String,
        model: String,
        temperature: Float,
        messages: List<OpenAiChatRequestMessage>,
        tools: List<OpenAiToolDefinition>,
        maxOutputTokens: Int? = null,
        supportsReasoning: Boolean = false,
        reasoningEffort: String? = null,
        sessionId: String? = null,
        includeUsage: Boolean = true,
        onReasoningDelta: suspend (String) -> Unit = {},
        onTextDelta: suspend (String) -> Unit,
    ): OpenAiStreamRoundResult {
        val endpoint = normalizeEndpoint(baseUrl)
        val strictOpenAiReasoning = supportsReasoning && AiModelMetadataCatalog.isStrictOpenAiReasoningModel(model)
        val bodyObj = buildJsonObject {
            put("model", model)
            put("stream", true)
            if (includeUsage) {
                put("stream_options", buildJsonObject { put("include_usage", true) })
            }
            if (!strictOpenAiReasoning) {
                put("temperature", temperature.toDouble())
            }
            if (!reasoningEffort.isNullOrBlank()) {
                put("reasoning_effort", reasoningEffort)
            }
            if (maxOutputTokens != null && maxOutputTokens > 0) {
                if (strictOpenAiReasoning) {
                    put("max_completion_tokens", maxOutputTokens)
                } else {
                    put("max_tokens", maxOutputTokens)
                }
            }
            put("messages", buildMessagesArray(messages))
            if (tools.isNotEmpty()) {
                put("tools", buildToolsArray(tools))
                put("tool_choice", "auto")
            }
        }

        val reqBuilder = Request.Builder()
            .url(endpoint)
            .post(bodyObj.toString().toRequestBody(JSON_MEDIA_TYPE))
            .header("Accept", "text/event-stream")
            .header("Cache-Control", "no-cache")
            .header("Connection", "keep-alive")
            .header("Content-Type", "application/json")
        buildRequestHeaders(
            baseUrl = baseUrl,
            apiKey = apiKey,
            sessionId = sessionId,
        ).forEach { (k, v) -> reqBuilder.header(k, v) }

        val call = httpClient.newCall(reqBuilder.build())
        val contentBuilder = StringBuilder()
        val reasoningBuilder = StringBuilder()
        val thinkSplitter = ThinkTagStreamSplitter()
        val toolAccumulator = OpenAiToolCallAccumulator()
        var lastFinishReason: String? = null
        var lastUsage: OpenAiTokenUsage? = null
        var sawDoneMarker = false
        var sawAnySseEvent = false

        coroutineScope {
            var streamFinished = false
            val cancelWatcher = launch(start = CoroutineStart.UNDISPATCHED) {
                try {
                    awaitCancellation()
                } finally {
                    if (!streamFinished) {
                        call.cancel()
                    }
                }
            }
            try {
                executeCancellable(call).use { response ->
                    if (!response.isSuccessful) {
                        val rawErr = runCatching { response.peekBody(4096).string() }.getOrDefault("")
                        val safeErr = NetworkErrorSanitizer.sanitizeBodySnippet(rawErr)
                        throw OpenAiHttpException(
                            statusCode = response.code,
                            message = "AI 接口返回 HTTP ${response.code}${if (safeErr.isNotBlank()) ": $safeErr" else ""}",
                        )
                    }
                    val source = response.body.source()

                    val rawNonSsePreview = StringBuilder()
                    while (!source.exhausted()) {
                        currentCoroutineContext().ensureActive()
                        val line = source.readUtf8Line() ?: break
                        val trimmed = line.trim()
                        if (trimmed.isEmpty()) continue
                        if (!trimmed.startsWith("data:") && !trimmed.startsWith("event:") && !trimmed.startsWith(":")) {
                            if (!sawAnySseEvent && rawNonSsePreview.length < 2048) {
                                rawNonSsePreview.append(trimmed)
                            }
                            continue
                        }
                        sawAnySseEvent = true
                        val chunk = OpenAiSseParser.parseLine(line) ?: continue
                        if (chunk.serverErrorMessage != null) {
                            throw IOException(
                                "AI 服务端流错误：${NetworkErrorSanitizer.sanitizeBodySnippet(chunk.serverErrorMessage, 240)}",
                            )
                        }
                        if (chunk.isDone) {
                            sawDoneMarker = true
                            break
                        }
                        if (!chunk.reasoningDelta.isNullOrEmpty()) {
                            reasoningBuilder.append(chunk.reasoningDelta)
                            onReasoningDelta(chunk.reasoningDelta)
                        }
                        if (!chunk.contentDelta.isNullOrEmpty()) {
                            val split = thinkSplitter.push(chunk.contentDelta)
                            if (split.reasoning.isNotEmpty()) {
                                reasoningBuilder.append(split.reasoning)
                                onReasoningDelta(split.reasoning)
                            }
                            if (split.content.isNotEmpty()) {
                                contentBuilder.append(split.content)
                                onTextDelta(split.content)
                            }
                        }
                        if (chunk.toolCallDeltas.isNotEmpty()) {
                            toolAccumulator.accept(chunk.toolCallDeltas)
                        }
                        if (chunk.finishReason != null) {
                            lastFinishReason = chunk.finishReason
                        }
                        if (chunk.usage != null) {
                            lastUsage = chunk.usage
                        }
                    }
                    if (!sawAnySseEvent && rawNonSsePreview.isNotEmpty()) {
                        val jsonErr = OpenAiSseParser.parseInlineError(rawNonSsePreview.toString())
                        if (jsonErr != null) {
                            throw IOException(
                                "AI 服务端返回错误：${NetworkErrorSanitizer.sanitizeBodySnippet(jsonErr, 240)}",
                            )
                        }
                    }
                    val tail = thinkSplitter.flush()
                    if (tail.reasoning.isNotEmpty()) {
                        reasoningBuilder.append(tail.reasoning)
                        onReasoningDelta(tail.reasoning)
                    }
                    if (tail.content.isNotEmpty()) {
                        contentBuilder.append(tail.content)
                        onTextDelta(tail.content)
                    }
                }
                streamFinished = true
            } catch (e: Throwable) {
                call.cancel()
                if (!currentCoroutineContext().isActive) {
                    throw CancellationException("AI 流请求已取消", e)
                }
                throw e
            } finally {
                streamFinished = true
                cancelWatcher.cancel()
            }
        }

        val termination = OpenAiSseParser.classifyTermination(
            sawDone = sawDoneMarker,
            finishReason = lastFinishReason,
            serverError = null,
        )
        val validatedTools = OpenAiSseParser.validateToolCalls(toolAccumulator.buildAll())
        val truncatedEof = termination == OpenAiStreamTermination.UNEXPECTED_EOF
        return OpenAiStreamRoundResult(
            content = contentBuilder.toString(),
            reasoning = reasoningBuilder.toString(),
            toolCalls = validatedTools.validCalls,
            finishReason = lastFinishReason,
            usage = lastUsage,
            sawDoneMarker = sawDoneMarker,
            truncatedEof = truncatedEof,
            termination = termination,
            malformedToolCalls = validatedTools.malformedCalls,
        )
    }

    private suspend fun executeCancellable(call: Call): Response =
        suspendCancellableCoroutine { cont ->
            cont.invokeOnCancellation { call.cancel() }
            call.enqueue(
                object : Callback {
                    override fun onFailure(call: Call, e: IOException) {
                        if (!cont.isCompleted) {
                            cont.resumeWithException(e)
                        }
                    }

                    override fun onResponse(call: Call, response: Response) {
                        if (cont.isActive) {
                            cont.resume(response) { _, _, _ ->
                                response.close()
                            }
                        } else {
                            response.close()
                        }
                    }
                },
            )
        }

    private fun buildMessagesArray(messages: List<OpenAiChatRequestMessage>): JsonArray =
        buildJsonArray {
            for (m in messages) {
                add(
                    buildJsonObject {
                        put("role", m.role)
                        if (m.content != null) {
                            put("content", m.content)
                        } else if (m.toolCalls.isEmpty()) {
                            put("content", "")
                        }
                        if (!m.reasoningContent.isNullOrEmpty() && m.role == "assistant") {
                            put("reasoning_content", m.reasoningContent)
                        }
                        if (m.toolCallId != null) {
                            put("tool_call_id", m.toolCallId)
                        }
                        if (m.toolCalls.isNotEmpty()) {
                            put(
                                "tool_calls",
                                buildJsonArray {
                                    for (tc in m.toolCalls) {
                                        add(
                                            buildJsonObject {
                                                put("id", tc.id)
                                                put("type", "function")
                                                put(
                                                    "function",
                                                    buildJsonObject {
                                                        put("name", tc.name)
                                                        put("arguments", tc.argumentsJson)
                                                    },
                                                )
                                            },
                                        )
                                    }
                                },
                            )
                        }
                    },
                )
            }
        }

    private fun buildToolsArray(tools: List<OpenAiToolDefinition>): JsonArray =
        buildJsonArray {
            for (t in tools) {
                add(
                    buildJsonObject {
                        put("type", "function")
                        put(
                            "function",
                            buildJsonObject {
                                put("name", t.name)
                                put("description", t.description)
                                put("parameters", t.parametersSchema)
                            },
                        )
                    },
                )
            }
        }

    companion object {
        private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()
        private val lenientJson = Json { ignoreUnknownKeys = true; isLenient = true }
        const val CLIENT_USER_AGENT = "MyGenshin/1.0.0"
        private const val MODEL_DISCOVERY_SESSION_ID = "mygenshin-model-discovery"
        private const val FALLBACK_SESSION_ID = "mygenshin-default-session"

        fun isOpenCodeEndpoint(baseUrl: String): Boolean {
            val host = baseUrl.trim()
                .lowercase()
                .removePrefix("https://")
                .removePrefix("http://")
                .substringBefore('/')
                .substringBefore(':')
            return host == "opencode.ai" || host.endsWith(".opencode.ai")
        }

        fun isOpenRouterEndpoint(baseUrl: String): Boolean {
            val host = baseUrl.trim()
                .lowercase()
                .removePrefix("https://")
                .removePrefix("http://")
                .substringBefore('/')
                .substringBefore(':')
            return host == "openrouter.ai" || host.endsWith(".openrouter.ai")
        }

        fun buildRequestHeaders(
            baseUrl: String,
            apiKey: String,
            sessionId: String? = null,
        ): Map<String, String> = buildMap {
            put("User-Agent", CLIENT_USER_AGENT)
            if (apiKey.isNotBlank()) {
                put("Authorization", "Bearer ${apiKey.trim()}")
            }
            if (isOpenCodeEndpoint(baseUrl)) {
                put("x-opencode-session", sessionId?.trim()?.takeIf { it.isNotEmpty() } ?: FALLBACK_SESSION_ID)
            }
            if (isOpenRouterEndpoint(baseUrl)) {
                put("X-Title", "MyGenshin")
            }
        }

        fun normalizeEndpoint(baseUrl: String): String {
            val trimmed = baseUrl.trim().trimEnd('/')
            return if (trimmed.endsWith("/chat/completions")) {
                trimmed
            } else {
                "$trimmed/chat/completions"
            }
        }

        fun normalizeModelsEndpoint(baseUrl: String): String {
            val trimmed = baseUrl.trim().trimEnd('/')
            return when {
                trimmed.endsWith("/models") -> trimmed
                trimmed.endsWith("/chat/completions") ->
                    trimmed.removeSuffix("/chat/completions") + "/models"
                else -> "$trimmed/models"
            }
        }

        fun parseModelsResponse(rawJson: String): List<AiDiscoveredModel> {
            val root = lenientJson.parseToJsonElement(rawJson)
            val array: JsonArray = when (root) {
                is JsonArray -> root
                is JsonObject -> {
                    (root["data"] as? JsonArray)
                        ?: (root["models"] as? JsonArray)
                        ?: throw IOException("未在接口返回中找到 models/data 数组")
                }
                else -> throw IOException("模型列表响应格式不受支持")
            }

            val parsed = array.mapNotNull { element -> parseSingleModel(element) }
                .distinctBy { it.id }

            val chatOnly = parsed.filter { AiModelMetadataCatalog.isLikelyChatModel(it.id) }
            val result = if (chatOnly.isNotEmpty()) chatOnly else parsed
            return result.sortedBy { it.id.lowercase() }
        }

        private fun parseSingleModel(element: JsonElement): AiDiscoveredModel? {
            if (element is JsonPrimitive && element.isString) {
                val id = element.content.trim()
                if (id.isEmpty()) return null
                return AiModelMetadataCatalog.enrich(AiDiscoveredModel(id = id))
            }
            val obj = element as? JsonObject ?: return null
            val id = obj.stringField("id", "name", "model")?.trim().orEmpty()
            if (id.isEmpty()) return null
            val ownedBy = obj.stringField("owned_by", "provider", "owner").orEmpty()

            val limitsObj = obj["limits"] as? JsonObject ?: obj["limit"] as? JsonObject
            val topProviderObj = obj["top_provider"] as? JsonObject
            val defaultParamsObj = obj["default_parameters"] as? JsonObject
                ?: obj["defaults"] as? JsonObject
            val capabilitiesObj = obj["capabilities"] as? JsonObject
            val architectureObj = obj["architecture"] as? JsonObject

            val contextLength = obj.intField(
                "context_length",
                "context_window",
                "max_context_length",
                "max_model_len",
                "input_token_limit",
            ) ?: limitsObj?.intField("context", "input", "context_length")
                ?: topProviderObj?.intField("context_length")

            val maxOutputTokens = obj.intField(
                "max_output_tokens",
                "max_completion_tokens",
                "max_tokens",
                "output_token_limit",
            ) ?: limitsObj?.intField("output", "max_output_tokens", "max_tokens")
                ?: topProviderObj?.intField("max_completion_tokens", "max_output_tokens")

            val recommendedTemp = defaultParamsObj?.floatField("temperature")
                ?: obj.floatField("temperature")

            val supportedParams = (obj["supported_parameters"] as? JsonArray)
                ?.mapNotNull { (it as? JsonPrimitive)?.contentOrNull?.lowercase() }
                ?.toSet()
                .orEmpty()

            val supportsToolCalling: Boolean? = obj.boolField(
                "tool_call",
                "supports_tools",
                "supports_function_calling",
                "function_calling",
            ) ?: capabilitiesObj?.boolField(
                "tools",
                "tool_call",
                "function_calling",
            ) ?: if (supportedParams.isNotEmpty()) {
                "tools" in supportedParams || "tool_choice" in supportedParams
            } else {
                null
            }

            val supportsReasoning = obj.boolField("reasoning", "supports_reasoning")
                ?: capabilitiesObj?.boolField("reasoning", "thinking")
                ?: ("reasoning" in supportedParams || "include_reasoning" in supportedParams)

            val inputModalities = (architectureObj?.get("input_modalities") as? JsonArray)
                ?.mapNotNull { (it as? JsonPrimitive)?.contentOrNull?.lowercase() }
                ?.toSet()
                .orEmpty()
            val supportsVision = obj.boolField("vision", "supports_vision")
                ?: capabilitiesObj?.boolField("vision", "image", "images")
                ?: ("image" in inputModalities)

            val hasServerMeta = contextLength != null ||
                maxOutputTokens != null ||
                recommendedTemp != null ||
                supportsToolCalling != null

            return AiModelMetadataCatalog.enrich(
                AiDiscoveredModel(
                    id = id,
                    ownedBy = ownedBy,
                    contextLength = contextLength,
                    maxOutputTokens = maxOutputTokens,
                    recommendedTemperature = recommendedTemp,
                    supportsToolCalling = supportsToolCalling,
                    supportsReasoning = supportsReasoning,
                    supportsVision = supportsVision,
                    metadataFromServer = hasServerMeta,
                ),
            )
        }

        private fun JsonObject.stringField(vararg keys: String): String? =
            keys.firstNotNullOfOrNull { key -> (this[key] as? JsonPrimitive)?.contentOrNull }

        private fun JsonObject.intField(vararg keys: String): Int? =
            keys.firstNotNullOfOrNull { key ->
                (this[key] as? JsonPrimitive)?.intOrNull?.takeIf { it > 0 }
            }

        private fun JsonObject.floatField(vararg keys: String): Float? =
            keys.firstNotNullOfOrNull { key -> (this[key] as? JsonPrimitive)?.floatOrNull }

        private fun JsonObject.boolField(vararg keys: String): Boolean? =
            keys.firstNotNullOfOrNull { key -> (this[key] as? JsonPrimitive)?.booleanOrNull }

        fun isTransientStreamError(error: Throwable): Boolean {
            if (error is CancellationException) return false
            if (error is OpenAiHttpException) {
                return error.statusCode in setOf(408, 429, 500, 502, 503, 504, 520, 521, 522, 523, 524)
            }
            if (error is SocketTimeoutException ||
                error is SocketException ||
                error is EOFException ||
                error is InterruptedIOException ||
                error is SSLException
            ) {
                return true
            }
            if (error is IOException) {
                val msg = error.message.orEmpty().lowercase()
                val cls = error.javaClass.simpleName.lowercase()
                return cls.contains("streamreset") ||
                    cls.contains("connection") ||
                    msg.contains("unexpected end of stream") ||
                    msg.contains("connection reset") ||
                    msg.contains("broken pipe") ||
                    msg.contains("stream was reset") ||
                    msg.contains("connection abort") ||
                    msg.contains("timeout") ||
                    msg.contains("eof")
            }
            return false
        }

        fun defaultStreamClient(): OkHttpClient = NetworkClients.aiStream
    }
}
