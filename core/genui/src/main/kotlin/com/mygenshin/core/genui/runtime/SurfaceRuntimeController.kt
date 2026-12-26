package com.mygenshin.core.genui.runtime

import com.mygenshin.core.genui.protocol.JsonPointer
import com.mygenshin.core.genui.state.PatchCommitResult
import com.mygenshin.core.genui.state.SurfaceStateStore
import com.mygenshin.core.model.GenUiBudgetConfig
import com.mygenshin.core.model.GenUiDataPatchOp
import com.mygenshin.core.model.GenUiReactiveLogic
import com.mygenshin.core.ptc.GenUiScriptExecutor
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject

/**
 * Coordinates L2 reactive computation between [SurfaceStateStore], [AdaptiveComputeScheduler],
 * and an isolated [GenUiScriptExecutor] (QuickJS UI Runtime or future isolatedProcess Service).
 *
 * Guarantees:
 * - Data Model is the ONLY persistable state source (every compute call receives full immutable snapshot).
 * - Latest-wins revision guard (`baseRevision` checked atomically on commit).
 * - Re-entrancy guard (JS output never recursively triggers another event).
 * - Circuit breaker trips after repeated timeouts/errors, destroying the VM cleanly.
 */
class SurfaceRuntimeController(
    private val surfaceId: String,
    private val logic: GenUiReactiveLogic,
    private val store: SurfaceStateStore,
    private val executor: GenUiScriptExecutor,
    private val scope: CoroutineScope,
    displayRefreshRateHz: Float = 60f,
    private val budget: GenUiBudgetConfig = GenUiBudgetConfig.DEFAULT,
    private val onStateCommitted: (surfaceId: String, userDataModel: JsonObject, stateRevision: Long, computedRevision: Long) -> Unit = { _, _, _, _ -> },
) {
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }
    val scheduler = AdaptiveComputeScheduler(
        scope = scope,
        displayRefreshRateHz = displayRefreshRateHz,
    )

    @Volatile
    private var sessionReady: Boolean = false

    @Volatile
    private var sessionGeneration: Long = 0L

    @Volatile
    private var closed: Boolean = false

    private var persistJob: Job? = null
    @Volatile
    private var pendingPersist: PendingPersistSnapshot? = null

    private data class PendingPersistSnapshot(
        val dataModel: JsonObject,
        val stateRevision: Long,
        val computedRevision: Long,
    )

    private fun scheduleDebouncedPersist(
        dataModel: JsonObject,
        stateRevision: Long,
        computedRevision: Long,
    ) {
        pendingPersist = PendingPersistSnapshot(dataModel, stateRevision, computedRevision)
        persistJob?.cancel()
        persistJob = scope.launch {
            delay(PERSIST_DEBOUNCE_MS)
            flushPendingPersist()
        }
    }

    private fun flushPendingPersist() {
        val snap = pendingPersist ?: return
        pendingPersist = null
        onStateCommitted(surfaceId, snap.dataModel, snap.stateRevision, snap.computedRevision)
    }

    private suspend fun ensureRuntimeSession(): Boolean {
        if (closed) return false
        if (sessionReady) return true
        val init = executor.ensureSession(surfaceId, logic, budget)
        if (!init.ok) {
            handleFault(init.error ?: "L2 UI 运行时初始化失败")
            return false
        }
        if (closed) {
            if (init.generation > 0L) {
                executor.closeSession(surfaceId, init.generation)
            } else {
                executor.destroySession(surfaceId)
            }
            return false
        }
        sessionGeneration = init.generation
        sessionReady = true
        return true
    }

    fun initializeAndCompute() {
        if (logic.script.isBlank() && logic.handlers.isEmpty()) return
        scope.launch {
            if (!ensureRuntimeSession()) return@launch
            val rev = store.state.value.stateRevision
            executeComputeForRevision(rev)
        }
    }

    /**
     * Handles two-way bound user input:
     * 1. Immediately writes to [SurfaceStateStore] (instant 60/90/120Hz native UI feedback)
     * 2. Schedules adaptive latest-wins L2 recomputation if reactive logic is attached
     */
    fun onUserInput(path: String, value: JsonElement): PatchCommitResult {
        val res = store.applyUserInput(path, value)
        if (res is PatchCommitResult.Committed) {
            val snap = store.state.value
            scheduleDebouncedPersist(snap.dataModel, snap.stateRevision, snap.computedRevision)
            if (logic.script.isNotBlank() && !snap.isCircuitBroken) {
                if (shouldRecomputeForPath(path)) {
                    scheduler.schedule(res.newRevision) { targetRev ->
                        executeComputeForRevision(targetRev)
                    }
                }
            }
        }
        return res
    }

    /**
     * Dispatches a local A2UI `action.functionCall` handler inside the isolated UI Runtime.
     */
    fun dispatchLocalHandler(
        handlerName: String,
        payload: JsonObject,
    ) {
        if (store.state.value.isCircuitBroken) return
        if (handlerName !in logic.handlers && logic.script.isBlank()) return
        scope.launch {
            if (!ensureRuntimeSession()) return@launch
            val current = store.state.value
            val baseRev = current.stateRevision
            val eval = executor.dispatchEvent(
                surfaceId = surfaceId,
                handlerName = handlerName,
                stateJson = current.dataModel.toString(),
                payloadJson = payload.toString(),
                budget = budget,
            )
            if (!eval.ok) {
                handleFault(eval.error ?: "本地事件执行失败：$handlerName")
                return@launch
            }
            val ops = parseReturnToPatchOps(eval.valueJson, defaultPrefix = "")
            if (ops.isNotEmpty()) {
                when (val committed = store.commitHandlerPatch(baseRevision = baseRev, ops = ops)) {
                    is PatchCommitResult.Committed -> {
                        val updated = store.state.value
                        scheduleDebouncedPersist(updated.dataModel, updated.stateRevision, updated.computedRevision)
                        if (logic.script.isNotBlank() && !updated.isCircuitBroken) {
                            executeComputeForRevision(committed.newRevision)
                        }
                    }
                    is PatchCommitResult.RejectedStale -> {
                        // Latest-wins: user moved on while handler ran; discard stale patch
                    }
                    is PatchCommitResult.RejectedBudget -> {
                        handleFault(committed.reason)
                    }
                }
            }
        }
    }

    private suspend fun executeComputeForRevision(targetRev: Long): Long {
        val current = store.state.value
        if (current.isCircuitBroken) return 0L
        // Stale before we even start
        if (targetRev < current.stateRevision) return 0L

        if (!ensureRuntimeSession()) return 0L

        val eval = executor.compute(
            surfaceId = surfaceId,
            entryFunction = logic.entry,
            stateJson = current.dataModel.toString(),
            budget = budget,
        )
        if (!eval.ok) {
            handleFault(eval.error ?: "UI 计算失败")
            return eval.durationMs
        }

        val ops = parseReturnToPatchOps(eval.valueJson, defaultPrefix = "/computed")
        if (ops.isEmpty()) return eval.durationMs

        when (val committed = store.commitComputedPatch(baseRevision = targetRev, ops = ops)) {
            is PatchCommitResult.Committed -> {
                val updated = store.state.value
                scheduleDebouncedPersist(updated.dataModel, updated.stateRevision, updated.computedRevision)
            }
            is PatchCommitResult.RejectedStale -> {
                // Latest-wins: safely discard stale result
            }
            is PatchCommitResult.RejectedBudget -> {
                handleFault(committed.reason)
            }
        }
        return eval.durationMs
    }

    private suspend fun handleFault(reason: String) {
        store.recordRuntimeFault(reason)
        if (store.state.value.isCircuitBroken) {
            scheduler.cancel()
            sessionReady = false
            val gen = sessionGeneration
            if (gen > 0L) {
                executor.closeSession(surfaceId, gen)
            } else {
                executor.destroySession(surfaceId)
            }
        }
    }

    /**
     * Reserved dependency-tracking check: if `computedDependencies` is explicitly declared,
     * only recompute when the mutated path overlaps a declared dependency prefix.
     */
    internal fun shouldRecomputeForPath(mutatedPath: String): Boolean {
        val deps = logic.computedDependencies
        if (deps.isEmpty()) return true
        val normalized = JsonPointer.resolvePath(mutatedPath)
        return deps.values.flatten().any { dep ->
            val normDep = JsonPointer.resolvePath(dep)
            normalized == normDep ||
                normalized.startsWith("$normDep/") ||
                normDep.startsWith("$normalized/")
        }
    }

    /**
     * Normalizes JS return values into explicit [GenUiDataPatchOp] lists:
     * 1. `{ "patches": [{"path": "/computed/x", "value": 1}] }`
     * 2. `{ "/computed/x": 1, "/computed/y": 2 }` (JSON Pointer keys)
     * 3. `{ "expected": 45678, "crit": 55000 }` (plain object -> auto-prefixed with [defaultPrefix])
     */
    internal fun parseReturnToPatchOps(
        rawJson: String,
        defaultPrefix: String = "/computed",
    ): List<GenUiDataPatchOp> {
        val root = runCatching { json.parseToJsonElement(rawJson) }.getOrNull() as? JsonObject
            ?: return emptyList()

        val patchesArr = root["patches"] as? JsonArray
        if (patchesArr != null) {
            return patchesArr.mapNotNull { el ->
                val obj = el as? JsonObject ?: return@mapNotNull null
                val p = (obj["path"] as? JsonPrimitive)?.contentOrNull.orEmpty()
                val v = obj["value"] ?: return@mapNotNull null
                if (p.startsWith("/")) GenUiDataPatchOp(p, v) else null
            }
        }

        val ops = mutableListOf<GenUiDataPatchOp>()
        root.forEach { (k, v) ->
            val path = when {
                k.startsWith("/") -> k
                defaultPrefix.isNotEmpty() -> "$defaultPrefix/${JsonPointer.escapeSegment(k)}"
                else -> "/${JsonPointer.escapeSegment(k)}"
            }
            ops += GenUiDataPatchOp(path, v)
        }
        return ops
    }

    fun close() {
        closed = true
        persistJob?.cancel()
        persistJob = null
        flushPendingPersist()
        scheduler.cancel()
        sessionReady = false
        val gen = sessionGeneration
        if (gen > 0L) {
            executor.closeSession(surfaceId, gen)
        }
    }

    companion object {
        private const val PERSIST_DEBOUNCE_MS = 300L
    }
}
