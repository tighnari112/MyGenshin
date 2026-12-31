package com.mygenshin.core.ptc

import com.mygenshin.core.model.GenUiBudgetConfig
import com.mygenshin.core.model.GenUiReactiveLogic
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.longOrNull
import java.util.concurrent.Executors

internal interface UiNative {
    fun nativeCreateSession(
        script: String,
        initTimeoutMs: Long,
        memoryLimitBytes: Long,
        stackLimitBytes: Long,
    ): String

    fun nativeCallFunction(
        handle: Long,
        fnName: String,
        stateJson: String,
        payloadJson: String,
        timeoutMs: Long,
    ): String

    fun nativeDestroySession(handle: Long)
}

internal object QuickJsUiNative : UiNative {
    init {
        System.loadLibrary("mygenshin_ptc")
    }

    external override fun nativeCreateSession(
        script: String,
        initTimeoutMs: Long,
        memoryLimitBytes: Long,
        stackLimitBytes: Long,
    ): String

    external override fun nativeCallFunction(
        handle: Long,
        fnName: String,
        stateJson: String,
        payloadJson: String,
        timeoutMs: Long,
    ): String

    external override fun nativeDestroySession(handle: Long)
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
class QuickJsUiRuntime internal constructor(
    private val maxEntries: Int,
    private val maxScriptBytes: Int,
    nativeProvider: () -> UiNative,
) : GenUiScriptExecutor {
    constructor(defaultBudget: GenUiBudgetConfig = GenUiBudgetConfig.DEFAULT) : this(
        maxEntries = defaultBudget.maxLiveUiVms.coerceIn(32, 64),
        maxScriptBytes = 1024 * 1024,
        nativeProvider = { QuickJsUiNative },
    )

    private val native by lazy(nativeProvider)

    private val json = Json { ignoreUnknownKeys = true; isLenient = true }
    private val workerDispatcher = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "mygenshin-genui-qjs").apply { isDaemon = true }
    }.asCoroutineDispatcher()

    private val cleanup = CoroutineScope(SupervisorJob() + workerDispatcher)

    // All mutations, including cleanup, share the QuickJS thread. Cache only the exact executable
    // bundle so that handlers count against the UTF-8 limit and hash collisions cannot reuse a VM.
    private data class Registration(val script: String, val bytes: Int, val generation: Long)
    private val livePool = LinkedHashMap<String, Long>(8, 0.75f, true)
    private val logicRegistry = LinkedHashMap<String, Registration>(32, 0.75f, true)
    private var scriptBytes = 0
    private var lastGeneration = 0L

    @Volatile
    var liveVmCount: Int = 0
        private set

    override suspend fun ensureSession(
        surfaceId: String,
        logic: GenUiReactiveLogic,
        budget: GenUiBudgetConfig,
    ): UiSessionInitResult {
        var registered: Long? = null
        try {
            return withContext(workerDispatcher) {
                val script = compileLogicBundle(logic)
                    ?: return@withContext UiSessionInitResult(false, error = "UI 脚本超过缓存字节上限")
                val bytes = script.encodeToByteArray().size
                if (bytes > maxScriptBytes) {
                    return@withContext UiSessionInitResult(false, error = "UI 脚本超过缓存字节上限")
                }
                val existing = logicRegistry[surfaceId]
                val registration = Registration(script, bytes, ++lastGeneration)
                if (existing?.script == script && livePool[surfaceId] != null) {
                    logicRegistry[surfaceId] = registration
                    registered = registration.generation
                    return@withContext UiSessionInitResult(true, generation = registration.generation)
                }

                removeSession(surfaceId)
                makeVmRoom(budget)
                while (logicRegistry.size >= maxEntries || scriptBytes + bytes > maxScriptBytes) {
                    val victim = logicRegistry.keys.firstOrNull { it !in livePool }
                        ?: return@withContext UiSessionInitResult(false, error = "活跃 UI 会话已占满脚本缓存")
                    removeSession(victim)
                }
                val init = createVm(surfaceId, registration, budget)
                if (init.ok) {
                    logicRegistry[surfaceId] = registration
                    scriptBytes += bytes
                    registered = registration.generation
                }
                init
            }
        } catch (e: CancellationException) {
            // Cancellation can win the dispatch back to Compose after native creation succeeded.
            registered?.let { closeSession(surfaceId, it) }
            throw e
        }
    }

    private fun createVm(
        surfaceId: String,
        registration: Registration,
        budget: GenUiBudgetConfig,
    ): UiSessionInitResult {
        val raw = runCatching {
            native.nativeCreateSession(
                script = registration.script,
                initTimeoutMs = budget.uiRuntimeInitTimeoutMs,
                memoryLimitBytes = budget.uiRuntimeHeapBytes,
                stackLimitBytes = budget.uiRuntimeStackBytes,
            )
        }.getOrElse { e ->
            return UiSessionInitResult(
                ok = false,
                error = "UI QuickJS 加载失败：${e.message}",
            )
        }
        val parsed = runCatching { json.parseToJsonElement(raw).jsonObject }.getOrNull()
            ?: return UiSessionInitResult(ok = false, error = "UI 运行时返回无效响应")

        val ok = (parsed["ok"] as? JsonPrimitive)?.booleanOrNull == true
        val dur = (parsed["durationMs"] as? JsonPrimitive)?.longOrNull ?: 0L
        val timedOut = (parsed["timedOut"] as? JsonPrimitive)?.booleanOrNull == true
        if (!ok) {
            return UiSessionInitResult(
                ok = false,
                durationMs = dur,
                timedOut = timedOut,
                error = (parsed["error"] as? JsonPrimitive)?.contentOrNull ?: "UI 脚本初始化失败",
            )
        }
        val handle = (parsed["handle"] as? JsonPrimitive)?.longOrNull ?: 0L
        if (handle == 0L) {
            return UiSessionInitResult(ok = false, error = "UI 会话句柄为空")
        }
        livePool[surfaceId] = handle
        liveVmCount = livePool.size
        return UiSessionInitResult(ok = true, durationMs = dur, generation = registration.generation)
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
        val registration = logicRegistry[surfaceId]
            ?: return@withContext UiScriptEvalResult(ok = false, error = "UI 会话未注册：$surfaceId")
        var vm = livePool[surfaceId]
        if (vm == null) {
            makeVmRoom(budget)
            val reinit = createVm(surfaceId, registration, budget)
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
            native.nativeCallFunction(
                handle = vm,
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
        val valueJson = runCatching { parsed["value"]?.toString() ?: "null" }.getOrNull()
            ?: return@withContext UiScriptEvalResult(ok = false, durationMs = dur, error = "UI 返回值嵌套过深")
        val error = (parsed["error"] as? JsonPrimitive)?.contentOrNull
        if (timedOut || isFatalVmError(error)) {
            destroyVm(surfaceId)
        }

        UiScriptEvalResult(
            ok = ok,
            valueJson = valueJson,
            durationMs = dur,
            timedOut = timedOut,
            error = error,
        )
    }

    private fun isFatalVmError(error: String?): Boolean {
        if (error.isNullOrBlank()) return false
        return error.contains("out of memory", ignoreCase = true) ||
            error.contains("oom", ignoreCase = true) ||
            error.contains("stack overflow", ignoreCase = true)
    }

    override fun closeSession(surfaceId: String, generation: Long): Job = cleanup.launch {
        // A stale disposal must not refresh access order either.
        if (logicRegistry.entries.any { it.key == surfaceId && it.value.generation == generation }) {
            removeSession(surfaceId)
        }
    }

    override suspend fun destroySession(surfaceId: String) {
        cleanup.launch { removeSession(surfaceId) }.join()
    }

    /** Schedule even if the caller's scope has already been cancelled. */
    fun release(): Job = cleanup.launch {
        livePool.keys.toList().forEach { destroyVm(it) }
        logicRegistry.clear()
        scriptBytes = 0
    }

    override suspend fun releaseAll() {
        release().join()
    }

    private fun removeSession(surfaceId: String) {
        logicRegistry.remove(surfaceId)?.let { scriptBytes -= it.bytes }
        destroyVm(surfaceId)
    }

    private fun destroyVm(surfaceId: String) {
        val handle = livePool.remove(surfaceId) ?: return
        liveVmCount = livePool.size
        native.nativeDestroySession(handle)
    }

    private fun makeVmRoom(budget: GenUiBudgetConfig) {
        val maxLive = budget.maxLiveUiVms.coerceIn(1, maxEntries)
        while (livePool.size >= maxLive) destroyVm(livePool.keys.first())
    }

    private fun compileLogicBundle(logic: GenUiReactiveLogic): String? = buildString {
        // Bound intermediate allocations too. Exact UTF-8 bytes are charged after compilation.
        if (logic.script.length > maxScriptBytes) return null
        if (logic.script.isNotBlank()) {
            append(logic.script)
            append("\n")
        }
        logic.handlers.forEach { (name, fnExpr) ->
            if (name.length > maxScriptBytes - length || fnExpr.length > maxScriptBytes - length) return null
            append("globalThis.__ui_handlers[").append(JsonPrimitive(name)).append("] = (")
            append(fnExpr)
            append(");\n")
            if (length > maxScriptBytes) return null
        }
    }
}
