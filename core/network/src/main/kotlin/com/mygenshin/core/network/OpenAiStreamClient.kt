package com.mygenshin.core.network

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.util.concurrent.TimeUnit

data class OpenAiToolDefinition(
    val name: String,
    val description: String,
    val parametersSchema: JsonObject,
)

data class OpenAiChatRequestMessage(
    val role: String, // system / user / assistant / tool
    val content: String? = null,
    val toolCalls: List<AssembledToolCall> = emptyList(),
    val toolCallId: String? = null,
)

data class OpenAiStreamRoundResult(
    val content: String,
    val toolCalls: List<AssembledToolCall>,
    val finishReason: String?,
)

class OpenAiHttpException(
    val statusCode: Int,
    override val message: String,
) : IOException(message)

class OpenAiStreamClient(
    private val httpClient: OkHttpClient = defaultStreamClient(),
) {

    suspend fun streamChatCompletion(
        baseUrl: String,
        apiKey: String,
        model: String,
        temperature: Float,
        messages: List<OpenAiChatRequestMessage>,
        tools: List<OpenAiToolDefinition>,
        onTextDelta: suspend (String) -> Unit,
    ): OpenAiStreamRoundResult = withContext(Dispatchers.IO) {
        val endpoint = normalizeEndpoint(baseUrl)
        val bodyObj = buildJsonObject {
            put("model", model)
            put("stream", true)
            put("temperature", temperature.toDouble())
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
            .header("Content-Type", "application/json")
        if (apiKey.isNotBlank()) {
            reqBuilder.header("Authorization", "Bearer $apiKey")
        }

        val call = httpClient.newCall(reqBuilder.build())
        val contentBuilder = StringBuilder()
        val toolAccumulator = OpenAiToolCallAccumulator()
        var lastFinishReason: String? = null

        try {
            call.execute().use { response ->
                if (!response.isSuccessful) {
                    val errBody = response.body?.string().orEmpty().take(320)
                    throw OpenAiHttpException(
                        statusCode = response.code,
                        message = "AI 接口返回 HTTP ${response.code}${if (errBody.isNotBlank()) ": $errBody" else ""}",
                    )
                }
                val source = response.body?.source()
                    ?: throw IOException("AI 接口响应为空")

                while (!source.exhausted()) {
                    currentCoroutineContext().ensureActive()
                    val line = source.readUtf8Line() ?: break
                    val chunk = OpenAiSseParser.parseLine(line) ?: continue
                    if (chunk.isDone) break
                    if (!chunk.contentDelta.isNullOrEmpty()) {
                        contentBuilder.append(chunk.contentDelta)
                        onTextDelta(chunk.contentDelta)
                    }
                    if (chunk.toolCallDeltas.isNotEmpty()) {
                        toolAccumulator.accept(chunk.toolCallDeltas)
                    }
                    if (chunk.finishReason != null) {
                        lastFinishReason = chunk.finishReason
                    }
                }
            }
        } catch (e: Exception) {
            call.cancel()
            throw e
        }

        OpenAiStreamRoundResult(
            content = contentBuilder.toString(),
            toolCalls = toolAccumulator.buildAll(),
            finishReason = lastFinishReason,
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

        fun normalizeEndpoint(baseUrl: String): String {
            val trimmed = baseUrl.trim().trimEnd('/')
            return if (trimmed.endsWith("/chat/completions")) {
                trimmed
            } else {
                "$trimmed/chat/completions"
            }
        }

        fun defaultStreamClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(20, TimeUnit.SECONDS)
            .readTimeout(120, TimeUnit.SECONDS)
            .writeTimeout(30, TimeUnit.SECONDS)
            .build()
    }
}
