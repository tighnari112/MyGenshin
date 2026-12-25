package com.mygenshin.core.ptc

import com.mygenshin.core.model.GenUiBudgetConfig
import com.mygenshin.core.model.GenUiReactiveLogic
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.longOrNull
import java.util.concurrent.Executors

internal object QuickJsUiNative {
    init {
        System.loadLibrary("mygenshin_ptc")
    }

    external fun nativeCreateSession(
        script: String,
        initTimeoutMs: Long,
        memoryLimitBytes: Long,
        stackLimitBytes: Long,
    ): String

    external fun nativeCallFunction(
        handle: Long,
        fnName: String,
        stateJson: String,
        payloadJson: String,
        timeoutMs: Long,
    ): String

    external fun nativeDestroySession(handle: Long)
}

/**
 * In-process QuickJS-NG L2 UI Runtime implementing [GenUiScriptExecutor].
 *
 * Concurrency & Resource Guarantees:
 * - Dedicated single-thread worker dispatcher (QuickJS `JSRuntime` thread affinity)
 * - LRU live VM pool capped at [GenUiBudgetConfig.maxLiveUiVms] (evicts & frees native memory deterministically)
 * - Lazy rehydration from cached [GenUiReactiveLogic] + Kotlin/Room Data Model snapshot when evicted surfaces re-activate
 * - Zero privileged host callbacks (`__gs_host_call` is never registered)
 */
class QuickJsUiRuntime(
    private val defaultBudget: GenUiBudgetConfig = GenUiBudgetConfig.DEFAULT,
) : GenUiScriptExecutor {

    private val json = Json { ignoreUnknownKeys = true; isLenient = true }
    private val workerDispatcher = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "mygenshin-genui-qjs").apply { isDaemon = true }
    }.asCoroutineDispatcher()

    private data class ActiveVm(
        val handle: Long,
        val scriptHash: Int,
    )

    // Access-order LRU map of live native C++ handles
    private val livePool = LinkedHashMap<String, ActiveVm>(8, 0.75f, true)
    // Cached logic definitions for lazy rehydration after LRU eviction
    private val logicRegistry = LinkedHashMap<String, GenUiReactiveLogic>()

    val liveVmCount: Int
        get() = livePool.size

    override suspend fun ensureSession(
        surfaceId: String,
        logic: GenUiReactiveLogic,
        budget: GenUiBudgetConfig,
    ): UiSessionInitResult = withContext(workerDispatcher) {
        logicRegistry[surfaceId] = logic
        val compiledScript = compileLogicBundle(logic)
        val hash = compiledScript.hashCode()
        val existing = livePool[surfaceId]
        if (existing != null && existing.scriptHash == hash) {
            return@withContext UiSessionInitResult(ok = true, durationMs = 0L)
        }
        if (existing != null) {
            livePool.remove(surfaceId)
            runCatching { QuickJsUiNative.nativeDestroySession(existing.handle) }
        }
        evictIfNeeded(budget.maxLiveUiVms.coerceAtLeast(1))

        val raw = runCatching {
            QuickJsUiNative.nativeCreateSession(
                script = compiledScript,
                initTimeoutMs = budget.uiRuntimeInitTimeoutMs,
                memoryLimitBytes = budget.uiRuntimeHeapBytes,
                stackLimitBytes = budget.uiRuntimeStackBytes,
            )
        }.getOrElse { e ->
            return@withContext UiSessionInitResult(
                ok = false,
                error = "UI QuickJS 加载失败：${e.message}",
            )
        }
        val parsed = runCatching { json.parseToJsonElement(raw).jsonObject }.getOrNull()
            ?: return@withContext UiSessionInitResult(ok = false, error = "UI 运行时返回无效响应")

        val ok = (parsed["ok"] as? JsonPrimitive)?.booleanOrNull == true
        val dur = (parsed["durationMs"] as? JsonPrimitive)?.longOrNull ?: 0L
        val timedOut = (parsed["timedOut"] as? JsonPrimitive)?.booleanOrNull == true
        if (!ok) {
            return@withContext UiSessionInitResult(
                ok = false,
                durationMs = dur,
                timedOut = timedOut,
                error = (parsed["error"] as? JsonPrimitive)?.contentOrNull ?: "UI 脚本初始化失败",
            )
        }
        val handle = (parsed["handle"] as? JsonPrimitive)?.longOrNull ?: 0L
        if (handle == 0L) {
            return@withContext UiSessionInitResult(ok = false, error = "UI 会话句柄为空")
        }
        livePool[surfaceId] = ActiveVm(handle = handle, scriptHash = hash)
        UiSessionInitResult(ok = true, durationMs = dur)
    }

    override suspend fun compute(
        surfaceId: String,
        entryFunction: String,
        stateJson: String,
        budget: GenUiBudgetConfig,
    ): UiScriptEvalResult = invokeInternal(
        surfaceId = surfaceId,
        fnName = entryFunction.ifBlank { "compute" },
        stateJson = stateJson,
        payloadJson = "{}",
        budget = budget,
    )

    override suspend fun dispatchEvent(
        surfaceId: String,
        handlerName: String,
        stateJson: String,
        payloadJson: String,
        budget: GenUiBudgetConfig,
    ): UiScriptEvalResult = invokeInternal(
        surfaceId = surfaceId,
        fnName = handlerName,
        stateJson = stateJson,
        payloadJson = payloadJson,
        budget = budget,
    )

    private suspend fun invokeInternal(
        surfaceId: String,
        fnName: String,
        stateJson: String,
        payloadJson: String,
        budget: GenUiBudgetConfig,
    ): UiScriptEvalResult = withContext(workerDispatcher) {
        var vm = livePool[surfaceId]
        if (vm == null) {
            // Lazy rehydration if previously evicted by LRU pool
            val logic = logicRegistry[surfaceId]
                ?: return@withContext UiScriptEvalResult(ok = false, error = "UI 会话未注册：$surfaceId")
            val reinit = ensureSessionOnWorker(surfaceId, logic, budget)
            if (!reinit.ok) {
                return@withContext UiScriptEvalResult(
                    ok = false,
                    durationMs = reinit.durationMs,
                    timedOut = reinit.timedOut,
                    error = reinit.error,
                )
            }
            vm = livePool[surfaceId]
                ?: return@withContext UiScriptEvalResult(ok = false, error = "UI 会话重建失败")
        }

        val raw = runCatching {
            QuickJsUiNative.nativeCallFunction(
                handle = vm.handle,
                fnName = fnName,
                stateJson = stateJson,
                payloadJson = payloadJson,
                timeoutMs = budget.uiRuntimeTickTimeoutMs,
            )
        }.getOrElse { e ->
            return@withContext UiScriptEvalResult(ok = false, error = "UI 执行异常：${e.message}")
        }
        val parsed = runCatching { json.parseToJsonElement(raw).jsonObject }.getOrNull()
            ?: return@withContext UiScriptEvalResult(ok = false, error = "UI 返回无效 JSON")

        val ok = (parsed["ok"] as? JsonPrimitive)?.booleanOrNull == true
        val dur = (parsed["durationMs"] as? JsonPrimitive)?.longOrNull ?: 0L
        val timedOut = (parsed["timedOut"] as? JsonPrimitive)?.booleanOrNull == true
        val valueJson = parsed["value"]?.toString() ?: "null"
        val error = (parsed["error"] as? JsonPrimitive)?.contentOrNull

        UiScriptEvalResult(
            ok = ok,
            valueJson = valueJson,
            durationMs = dur,
            timedOut = timedOut,
            error = error,
        )
    }

    private fun ensureSessionOnWorker(
        surfaceId: String,
        logic: GenUiReactiveLogic,
        budget: GenUiBudgetConfig,
    ): UiSessionInitResult {
        val compiledScript = compileLogicBundle(logic)
        evictIfNeeded(budget.maxLiveUiVms.coerceAtLeast(1))
        val raw = runCatching {
            QuickJsUiNative.nativeCreateSession(
                script = compiledScript,
                initTimeoutMs = budget.uiRuntimeInitTimeoutMs,
                memoryLimitBytes = budget.uiRuntimeHeapBytes,
                stackLimitBytes = budget.uiRuntimeStackBytes,
            )
        }.getOrElse { e ->
            return UiSessionInitResult(ok = false, error = e.message)
        }
        val parsed = runCatching { json.parseToJsonElement(raw).jsonObject }.getOrNull()
            ?: return UiSessionInitResult(ok = false, error = "invalid response")
        val ok = (parsed["ok"] as? JsonPrimitive)?.booleanOrNull == true
        val dur = (parsed["durationMs"] as? JsonPrimitive)?.longOrNull ?: 0L
        val timedOut = (parsed["timedOut"] as? JsonPrimitive)?.booleanOrNull == true
        if (!ok) {
            return UiSessionInitResult(
                ok = false,
                durationMs = dur,
                timedOut = timedOut,
                error = (parsed["error"] as? JsonPrimitive)?.contentOrNull,
            )
        }
        val handle = (parsed["handle"] as? JsonPrimitive)?.longOrNull ?: 0L
        livePool[surfaceId] = ActiveVm(handle = handle, scriptHash = compiledScript.hashCode())
        return UiSessionInitResult(ok = true, durationMs = dur)
    }

    override suspend fun destroySession(surfaceId: String) = withContext(workerDispatcher) {
        logicRegistry.remove(surfaceId)
        livePool.remove(surfaceId)?.let { vm ->
            runCatching { QuickJsUiNative.nativeDestroySession(vm.handle) }
        }
        Unit
    }

    override suspend fun releaseAll() = withContext(workerDispatcher) {
        livePool.values.forEach { vm ->
            runCatching { QuickJsUiNative.nativeDestroySession(vm.handle) }
        }
        livePool.clear()
        logicRegistry.clear()
    }

    private fun evictIfNeeded(maxLive: Int) {
        while (livePool.size >= maxLive) {
            val eldestKey = livePool.keys.firstOrNull() ?: break
            val evicted = livePool.remove(eldestKey)
            if (evicted != null) {
                runCatching { QuickJsUiNative.nativeDestroySession(evicted.handle) }
            }
        }
    }

    internal fun compileLogicBundle(logic: GenUiReactiveLogic): String = buildString {
        if (logic.script.isNotBlank()) {
            append(logic.script)
            append("\n")
        }
        logic.handlers.forEach { (name, fnExpr) ->
            val safeKey = name.replace("\\", "\\\\").replace("\"", "\\\"")
            append("globalThis.__ui_handlers[\"").append(safeKey).append("\"] = (")
            append(fnExpr)
            append(");\n")
        }
    }
}
