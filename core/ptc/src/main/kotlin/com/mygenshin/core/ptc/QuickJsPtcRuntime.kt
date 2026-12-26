package com.mygenshin.core.ptc

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.job
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put
import java.util.concurrent.TimeUnit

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
    val rejectedSubCallCount: Int = 0,
) {
    /** Compact JSON payload returned back to the LLM as the tool execution result. */
    fun toLlmToolPayload(maxChars: Int = 28_000): String {
        require(maxChars >= 2) { "maxChars must fit a JSON object" }
        val raw = buildJsonObject {
            put("ok", ok)
            put("duration_ms", durationMs)
            if (ok) {
                put("result_json", valueJson)
            } else {
                put("error", error ?: "Execution failed")
                if (timedOut) put("timed_out", true)
            }
            if (rejectedSubCallCount > 0) put("rejected_sub_call_count", rejectedSubCallCount)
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
        if (raw.length <= maxChars) return raw

        val source = if (ok) valueJson else error.orEmpty()
        fun truncated(length: Int, detailed: Boolean) = buildJsonObject {
            put("ok", ok)
            put("truncated", true)
            if (timedOut) put("timed_out", true)
            if (rejectedSubCallCount > 0) put("rejected_sub_call_count", rejectedSubCallCount)
            if (detailed) {
                put("duration_ms", durationMs)
                put("original_chars", raw.length)
                put("hint", "返回体超出单次上限，请在 JS 脚本中仅挑选所需字段或指定 levels 数组后 return。")
            }
            put("preview", source.safePrefix(length))
        }.toString()

        // Measure the encoded preview: quotes, backslashes and controls can expand up to 6x.
        val detailed = truncated(0, true).length <= maxChars
        var best = truncated(0, detailed)
        if (best.length > maxChars) return """{"truncated":true}""".takeIf { it.length <= maxChars } ?: "{}"
        var low = 1
        var high = minOf(source.length, maxChars - best.length)
        while (low <= high) {
            val mid = low + (high - low) / 2
            val candidate = truncated(mid, detailed)
            if (candidate.length <= maxChars) {
                best = candidate
                low = mid + 1
            } else {
                high = mid - 1
            }
        }
        return best
    }
}

private fun String.safePrefix(limit: Int): String {
    if (length <= limit) return this
    return take(if (limit > 0 && this[limit - 1].isHighSurrogate()) limit - 1 else limit)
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
    ): PtcExecutionResult {
        val start = System.nanoTime()
        val cpuMs = timeoutMs.takeIf { it > 0 } ?: PtcRuntime.DEFAULT_TIMEOUT_MS
        // Saturate before multiplying. nanoTime differences also work across signed wraparound.
        val wallMs = maxOf(60_000L, cpuMs.coerceAtMost(Long.MAX_VALUE / 20) * 20)
        val deadline = start + TimeUnit.MILLISECONDS.toNanos(wallMs)
        return withContext(Dispatchers.IO) {
            val host = PtcHost(bridge, coroutineContext.job, deadline)
            fun result(ok: Boolean = false, value: String = "null", error: String? = null, timedOut: Boolean = false) =
                PtcExecutionResult(
                    ok, value, host.logs.toList(), error, timedOut,
                    (System.nanoTime() - start) / 1_000_000L, host.subCalls.toList(), host.rejectedSubCallCount,
                )

            if (script.exceedsBytes(PtcHost.MAX_SCRIPT_BYTES)) {
                return@withContext result(error = "脚本超过 ${PtcHost.MAX_SCRIPT_BYTES} 字节上限")
            }
            val raw = try {
                if (host.shouldInterrupt()) return@withContext result(error = WALL_TIMEOUT, timedOut = true)
                QuickJsNative.nativeEval(
                    GsPtcBootstrap.SOURCE, script, cpuMs, deadline - System.nanoTime(), memoryLimitBytes, host,
                )
            } catch (e: LinkageError) {
                return@withContext result(error = "QuickJS 沙盒加载失败：${e.message}")
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                return@withContext result(error = "QuickJS 沙盒执行失败：${e.message}")
            }
            coroutineContext.ensureActive()
            if (host.shouldInterrupt()) return@withContext result(error = WALL_TIMEOUT, timedOut = true)
            val parsed = runCatching { json.parseToJsonElement(raw).jsonObject }.getOrNull()
                ?: return@withContext result(error = "沙盒返回了无效响应")
            val value = runCatching { parsed["value"]?.toString() ?: "null" }.getOrNull()
                ?: return@withContext result(error = "沙盒返回值嵌套过深")
            if (host.shouldInterrupt()) return@withContext result(error = WALL_TIMEOUT, timedOut = true)
            result(
                ok = (parsed["ok"] as? JsonPrimitive)?.booleanOrNull == true,
                value = value,
                error = (parsed["error"] as? JsonPrimitive)?.contentOrNull,
                timedOut = (parsed["timedOut"] as? JsonPrimitive)?.booleanOrNull == true,
            )
        }
    }
}

private const val WALL_TIMEOUT = "脚本执行超过墙钟时间上限"
private fun String.exceedsBytes(limit: Int) = length > limit || encodeToByteArray().size > limit

/** JNI calls are synchronous on one worker. Job.isActive observes cancellation even during native eval. */
internal class PtcHost(
    private val bridge: PtcToolBridge,
    private val parent: Job,
    private val wallDeadlineNanos: Long,
    private val now: () -> Long = System::nanoTime,
) : QuickJsHostCallback {
    companion object {
        const val MAX_SCRIPT_BYTES = 256 * 1024
        const val MAX_NAME_BYTES = 128
        const val MAX_ARGS_BYTES = 64 * 1024
        const val MAX_RESULT_BYTES = 1024 * 1024
        const val MAX_LOG_BYTES = 1000
        const val MAX_TOTAL_LOG_BYTES = 16 * 1024
        const val MAX_LOG_LINES = 64
        private const val MAX_SUMMARY_CHARS = 512
        private fun failure(reason: String) = buildJsonObject { put("__ptc_error", reason) }.toString()
        private val tooManyCalls = failure("单次脚本最多调用 ${PtcRuntime.MAX_SUB_CALLS} 次本地工具")
    }

    val logs = mutableListOf<String>()
    val subCalls = mutableListOf<PtcSubCallTrace>()
    var rejectedSubCallCount = 0
        private set
    private var logBytes = 0
    private var expired = false

    override fun shouldInterrupt(): Boolean = !parent.isActive || expired || wallDeadlineNanos - now() <= 0

    override fun callTool(toolName: String, argsJson: String): String {
        if (shouldInterrupt()) return failure(if (parent.isActive) WALL_TIMEOUT else "脚本已取消")
        if (subCalls.size >= PtcRuntime.MAX_SUB_CALLS) {
            if (rejectedSubCallCount < Int.MAX_VALUE) rejectedSubCallCount++
            return tooManyCalls
        }
        fun reject(reason: String, write: Boolean = false): String {
            subCalls += PtcSubCallTrace(toolName.safePrefix(MAX_NAME_BYTES), reason, write, isError = true)
            return failure(reason)
        }
        if (toolName.exceedsBytes(MAX_NAME_BYTES)) return reject("工具名超过 $MAX_NAME_BYTES 字节上限")
        if (argsJson.exceedsBytes(MAX_ARGS_BYTES)) return reject("工具参数超过 $MAX_ARGS_BYTES 字节上限")

        // Attach the blocking coroutine as a child: cancellation wakes a suspended bridge immediately,
        // without waiting for the outer JNI frame (and thus the parent Job) to complete.
        val outcome = try {
            runBlocking(parent) {
                val remaining = wallDeadlineNanos - now()
                if (remaining <= 0) return@runBlocking null
                withTimeoutOrNull(1 + (remaining - 1) / 1_000_000L) {
                    try {
                        bridge.invoke(toolName, argsJson)
                    } catch (e: Exception) {
                        coroutineContext.ensureActive()
                        val message = e.message?.safePrefix(MAX_SUMMARY_CHARS) ?: "工具执行失败"
                        PtcHostToolOutcome(failure(message), message, isError = true)
                    }
                }
            }
        } catch (_: CancellationException) {
            return reject("工具调用已取消")
        }
        if (outcome == null || shouldInterrupt()) {
            expired = true
            return reject(WALL_TIMEOUT, outcome?.isWrite == true)
        }
        if (outcome.jsonResult.exceedsBytes(MAX_RESULT_BYTES)) {
            return reject("工具返回超过 $MAX_RESULT_BYTES 字节上限", outcome.isWrite)
        }
        subCalls += PtcSubCallTrace(
            toolName, outcome.summary.safePrefix(MAX_SUMMARY_CHARS), outcome.isWrite, outcome.isError,
        )
        return outcome.jsonResult
    }

    override fun onLog(message: String) {
        if (shouldInterrupt() || logs.size >= MAX_LOG_LINES || logBytes >= MAX_TOTAL_LOG_BYTES) return
        val available = minOf(MAX_LOG_BYTES, MAX_TOTAL_LOG_BYTES - logBytes)
        val bytes = message.safePrefix(available).encodeToByteArray()
        var end = minOf(bytes.size, available)
        while (end < bytes.size && bytes[end].toInt() and 0xc0 == 0x80) end--
        logs += bytes.decodeToString(endIndex = end)
        logBytes += end
    }
}
