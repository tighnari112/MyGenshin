package com.mygenshin.core.ptc

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put

data class PtcSubCallTrace(
    val toolName: String,
    val summary: String,
    val isWrite: Boolean = false,
    val isError: Boolean = false,
)

data class PtcHostToolOutcome(
    val jsonResult: String,
    val summary: String,
    val isWrite: Boolean = false,
    val isError: Boolean = false,
)

interface PtcToolBridge {
    suspend fun invoke(toolName: String, argsJson: String): PtcHostToolOutcome
}

data class PtcExecutionResult(
    val ok: Boolean,
    val valueJson: String,
    val logs: List<String>,
    val error: String?,
    val timedOut: Boolean,
    val durationMs: Long,
    val subCalls: List<PtcSubCallTrace>,
) {
    /** Compact JSON payload returned back to the LLM as the tool execution result. */
    fun toLlmToolPayload(maxChars: Int = 28_000): String {
        val raw = buildJsonObject {
            put("ok", ok)
            put("duration_ms", durationMs)
            if (ok) {
                put("result_json", valueJson)
            } else {
                put("error", error ?: "Execution failed")
                if (timedOut) put("timed_out", true)
            }
            if (logs.isNotEmpty()) {
                put("logs", buildJsonArray { logs.forEach { add(JsonPrimitive(it)) } })
            }
            if (subCalls.isNotEmpty()) {
                put(
                    "called_tools",
                    buildJsonArray {
                        subCalls.forEach { call ->
                            add(
                                buildJsonObject {
                                    put("tool", call.toolName)
                                    put("summary", call.summary)
                                    if (call.isWrite) put("write", true)
                                    if (call.isError) put("error", true)
                                },
                            )
                        }
                    },
                )
            }
        }.toString()
        return if (raw.length <= maxChars) {
            raw
        } else {
            val budget = (maxChars - 300).coerceAtLeast(1_000)
            buildJsonObject {
                put("ok", ok)
                put("duration_ms", durationMs)
                put("truncated", true)
                put("original_chars", raw.length)
                put("hint", "返回体超出单次上限，请在 JS 脚本中仅挑选所需字段或指定 levels 数组后 return。")
                put("preview", valueJson.take(budget))
            }.toString()
        }
    }
}

interface PtcRuntime {
    suspend fun execute(
        script: String,
        bridge: PtcToolBridge,
        timeoutMs: Long = DEFAULT_TIMEOUT_MS,
        memoryLimitBytes: Long = DEFAULT_MEMORY_LIMIT_BYTES,
    ): PtcExecutionResult

    companion object {
        const val DEFAULT_TIMEOUT_MS = 3_000L
        const val DEFAULT_MEMORY_LIMIT_BYTES = 32L * 1024L * 1024L
        const val MAX_SUB_CALLS = 24
    }
}

/**
 * Sandboxed QuickJS-NG (ES2023) runtime executing LLM-generated PTC scripts with strict
 * 32 MB memory cap, 512 KB stack cap, 3 s hard interrupt timeout, and zero OS/FS/network access.
 */
class QuickJsPtcRuntime : PtcRuntime {
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    override suspend fun execute(
        script: String,
        bridge: PtcToolBridge,
        timeoutMs: Long,
        memoryLimitBytes: Long,
    ): PtcExecutionResult = withContext(Dispatchers.IO) {
        val startNanos = System.nanoTime()
        val logs = mutableListOf<String>()
        val subCalls = mutableListOf<PtcSubCallTrace>()

        val callback = object : QuickJsHostCallback {
            override fun callTool(toolName: String, argsJson: String): String {
                if (subCalls.size >= PtcRuntime.MAX_SUB_CALLS) {
                    val err = "单次脚本最多调用 ${PtcRuntime.MAX_SUB_CALLS} 次本地工具"
                    subCalls += PtcSubCallTrace(toolName, err, isError = true)
                    return buildJsonObject { put("__ptc_error", err) }.toString()
                }
                val outcome = runBlocking {
                    runCatching { bridge.invoke(toolName, argsJson) }.getOrElse { e ->
                        PtcHostToolOutcome(
                            jsonResult = buildJsonObject {
                                put("__ptc_error", e.message ?: "Tool execution error")
                            }.toString(),
                            summary = e.message ?: "执行失败",
                            isError = true,
                        )
                    }
                }
                subCalls += PtcSubCallTrace(
                    toolName = toolName,
                    summary = outcome.summary,
                    isWrite = outcome.isWrite,
                    isError = outcome.isError,
                )
                return outcome.jsonResult
            }

            override fun onLog(message: String) {
                if (logs.size < 64) {
                    logs += message
                }
            }
        }

        val envelopeRaw = runCatching {
            QuickJsNative.nativeEval(
                bootstrapJs = GsPtcBootstrap.SOURCE,
                userScript = script,
                timeoutMs = timeoutMs,
                memoryLimitBytes = memoryLimitBytes,
                hostCallback = callback,
            )
        }.getOrElse { e ->
            val durationMs = (System.nanoTime() - startNanos) / 1_000_000L
            return@withContext PtcExecutionResult(
                ok = false,
                valueJson = "null",
                logs = logs.toList(),
                error = "QuickJS 沙盒加载失败：${e.message}",
                timedOut = false,
                durationMs = durationMs,
                subCalls = subCalls.toList(),
            )
        }

        val durationMs = (System.nanoTime() - startNanos) / 1_000_000L
        val parsed = runCatching { json.parseToJsonElement(envelopeRaw).jsonObject }.getOrNull()
        if (parsed == null) {
            return@withContext PtcExecutionResult(
                ok = false,
                valueJson = "null",
                logs = logs.toList(),
                error = "沙盒返回了无效响应",
                timedOut = false,
                durationMs = durationMs,
                subCalls = subCalls.toList(),
            )
        }

        val ok = (parsed["ok"] as? JsonPrimitive)?.booleanOrNull == true
        val timedOut = (parsed["timedOut"] as? JsonPrimitive)?.booleanOrNull == true
        val error = (parsed["error"] as? JsonPrimitive)?.contentOrNull
        val valueJson = parsed["value"]?.toString() ?: "null"

        PtcExecutionResult(
            ok = ok,
            valueJson = valueJson,
            logs = logs.toList(),
            error = error,
            timedOut = timedOut,
            durationMs = durationMs,
            subCalls = subCalls.toList(),
        )
    }
}
