package com.mygenshin.core.genui.state

import com.mygenshin.core.genui.protocol.JsonPointer
import com.mygenshin.core.model.GenUiBudgetConfig
import com.mygenshin.core.model.GenUiComponentNode
import com.mygenshin.core.model.GenUiDataPatchOp
import com.mygenshin.core.model.GenUiEnvelope
import com.mygenshin.core.model.GenUiExtensionMeta
import com.mygenshin.core.model.GenUiProvenanceRecord
import com.mygenshin.core.model.GenUiSurfaceRecord
import com.mygenshin.core.model.GenUiTier
import com.mygenshin.core.model.GenUiValidationIssue
import com.mygenshin.core.model.GenUiValidationSeverity
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.round

enum class SurfaceLifecyclePhase {
    CREATED,
    STREAMING,
    MOUNTED,
    DEHYDRATED,
    DELETED,
}

/**
 * Immutable snapshot of a live GenUI Surface managed by [SurfaceStateStore].
 *
 * Consistency invariants:
 * - [stateRevision] increments monotonically on every user input or `updateDataModel`.
 * - [computedRevision] records the revision for which derived `/computed/...` values were committed.
 * - Stale computed patches (`baseRevision < stateRevision`) are rejected (latest-wins).
 * - [dataModel] is the SINGLE persistable state source.
 */
data class GenUiLiveSurfaceState(
    val surfaceId: String,
    val messageId: String = "",
    val sessionId: String = "",
    val catalogId: String = GenUiEnvelope.DEFAULT_CATALOG_ID,
    val tier: GenUiTier = GenUiTier.L1,
    val phase: SurfaceLifecyclePhase = SurfaceLifecyclePhase.CREATED,
    val componentsById: Map<String, GenUiComponentNode> = emptyMap(),
    val initialDataModel: JsonObject = buildJsonObject {},
    val dataModel: JsonObject = buildJsonObject {},
    val stateRevision: Long = 0L,
    val computedRevision: Long = 0L,
    val extensionMeta: GenUiExtensionMeta? = null,
    val provenance: GenUiProvenanceRecord = GenUiProvenanceRecord(),
    val validationIssues: List<GenUiValidationIssue> = emptyList(),
    val faultCount: Int = 0,
    val isCircuitBroken: Boolean = false,
) {
    val isReadyToRender: Boolean
        get() = phase != SurfaceLifecyclePhase.DELETED && componentsById.containsKey("root")

    fun toPersistableRecord(orderIndex: Int = 0, nowMillis: Long = System.currentTimeMillis()): GenUiSurfaceRecord =
        GenUiSurfaceRecord(
            surfaceId = surfaceId,
            messageId = messageId,
            sessionId = sessionId,
            catalogId = catalogId,
            tier = tier,
            components = componentsById.values.toList(),
            initialDataModel = initialDataModel,
            userDataModel = dataModel,
            stateRevision = stateRevision,
            computedRevision = computedRevision,
            extensionMeta = extensionMeta,
            provenance = provenance,
            validationIssues = validationIssues,
            orderIndex = orderIndex,
            updatedAtMillis = nowMillis,
        )

    companion object {
        fun fromRecord(record: GenUiSurfaceRecord): GenUiLiveSurfaceState = GenUiLiveSurfaceState(
            surfaceId = record.surfaceId,
            messageId = record.messageId,
            sessionId = record.sessionId,
            catalogId = record.catalogId,
            tier = record.tier,
            phase = if (record.components.any { it.id == "root" }) {
                SurfaceLifecyclePhase.MOUNTED
            } else {
                SurfaceLifecyclePhase.CREATED
            },
            componentsById = record.components.associateBy { it.id },
            initialDataModel = record.initialDataModel,
            dataModel = record.activeDataModel,
            stateRevision = record.stateRevision,
            computedRevision = record.computedRevision,
            extensionMeta = record.extensionMeta,
            provenance = record.provenance,
            validationIssues = record.validationIssues,
        )
    }
}

sealed interface PatchCommitResult {
    data class Committed(val newRevision: Long) : PatchCommitResult
    data class RejectedStale(val baseRevision: Long, val currentRevision: Long) : PatchCommitResult
    data class RejectedBudget(val reason: String) : PatchCommitResult
}

/**
 * Revisioned A2UI surface state store enforcing:
 * - Incremental A2UI v0.9 envelope reduction (`createSurface`, `updateComponents`, `updateDataModel`, `deleteSurface`)
 * - `stateRevision` / `computedRevision` latest-wins atomic patch commits
 * - Centralized [GenUiBudgetConfig] size/op limits
 * - Circuit breaker degradation after repeated runtime faults
 */
class SurfaceStateStore(
    initial: GenUiLiveSurfaceState,
    private val budget: GenUiBudgetConfig = GenUiBudgetConfig.DEFAULT,
) {
    private val _state = MutableStateFlow(initial)
    val state: StateFlow<GenUiLiveSurfaceState> = _state.asStateFlow()

    fun applyEnvelope(
        envelope: GenUiEnvelope,
        provenance: GenUiProvenanceRecord? = null,
    ) {
        _state.update { current ->
            if (current.phase == SurfaceLifecyclePhase.DELETED && envelope !is GenUiEnvelope.CreateSurface) {
                return@update current
            }
            val mergedProv = provenance?.let { current.provenance.mergeWith(it) } ?: current.provenance
            when (envelope) {
                is GenUiEnvelope.CreateSurface -> current.copy(
                    catalogId = envelope.catalogId,
                    phase = SurfaceLifecyclePhase.STREAMING,
                    provenance = mergedProv,
                )
                is GenUiEnvelope.UpdateComponents -> {
                    val nextMap = LinkedHashMap(current.componentsById)
                    for (node in envelope.components) {
                        if (nextMap.size < budget.maxRawComponents || nextMap.containsKey(node.id)) {
                            nextMap[node.id] = node
                        }
                    }
                    val nextPhase = if (nextMap.containsKey("root")) {
                        SurfaceLifecyclePhase.MOUNTED
                    } else {
                        SurfaceLifecyclePhase.STREAMING
                    }
                    current.copy(
                        componentsById = nextMap,
                        phase = nextPhase,
                        provenance = mergedProv,
                    )
                }
                is GenUiEnvelope.UpdateDataModel -> {
                    val updated = JsonPointer.upsert(current.dataModel, envelope.path, envelope.value)
                        ?: return@update current
                    if (JsonPointer.utf8ByteSize(updated) > budget.maxDataModelBytes) {
                        return@update current.copy(
                            validationIssues = current.validationIssues + GenUiValidationIssue(
                                code = "DATA_MODEL_TOO_LARGE",
                                surfaceId = current.surfaceId,
                                path = envelope.path,
                                message = "数据模型更新超出体积上限",
                                severity = GenUiValidationSeverity.ERROR,
                            ),
                        )
                    }
                    val nextRev = current.stateRevision + 1L
                    val nextInitial = if (current.stateRevision == 0L) updated else current.initialDataModel
                    current.copy(
                        initialDataModel = nextInitial,
                        dataModel = updated,
                        stateRevision = nextRev,
                        provenance = mergedProv,
                    )
                }
                is GenUiEnvelope.ExtensionMetaUpdate -> current.copy(
                    tier = envelope.extension.tier,
                    extensionMeta = envelope.extension,
                    provenance = mergedProv,
                )
                is GenUiEnvelope.DeleteSurface -> current.copy(
                    phase = SurfaceLifecyclePhase.DELETED,
                    componentsById = emptyMap(),
                )
            }
        }
    }

    /**
     * Applies a local user input mutation (two-way binding) immediately to the Data Model.
     * Increments [GenUiLiveSurfaceState.stateRevision] monotonically.
     */
    fun applyUserInput(path: String, value: JsonElement): PatchCommitResult {
        var result: PatchCommitResult = PatchCommitResult.RejectedBudget("未修改")
        _state.update { current ->
            if (current.phase == SurfaceLifecyclePhase.DELETED) {
                result = PatchCommitResult.RejectedBudget("Surface 已删除")
                return@update current
            }
            val updated = JsonPointer.upsert(current.dataModel, path, value)
            if (updated == null) {
                result = PatchCommitResult.RejectedBudget("无效路径：$path")
                return@update current
            }
            val bytes = JsonPointer.utf8ByteSize(updated)
            if (bytes > budget.maxDataModelBytes) {
                result = PatchCommitResult.RejectedBudget("状态体积 $bytes 超出上限 ${budget.maxDataModelBytes}")
                return@update current
            }
            val nextRev = current.stateRevision + 1L
            result = PatchCommitResult.Committed(nextRev)
            current.copy(
                dataModel = updated,
                stateRevision = nextRev,
            )
        }
        return result
    }

    /**
     * Atomically commits derived state patches produced for [baseRevision].
     * Enforces latest-wins: if [baseRevision] < current `stateRevision`, the stale patch is discarded!
     */
    fun commitComputedPatch(
        baseRevision: Long,
        ops: List<GenUiDataPatchOp>,
    ): PatchCommitResult {
        if (ops.size > budget.maxPatchOps) {
            return PatchCommitResult.RejectedBudget("补丁操作数 ${ops.size} 超出上限 ${budget.maxPatchOps}")
        }
        val patchBytes = ops.sumOf { it.path.length + JsonPointer.utf8ByteSize(it.value) }
        if (patchBytes > budget.maxPatchBytes) {
            return PatchCommitResult.RejectedBudget("补丁体积 ${patchBytes}B 超出上限 ${budget.maxPatchBytes}B")
        }

        var result: PatchCommitResult = PatchCommitResult.RejectedBudget("未提交")
        _state.update { current ->
            if (current.isCircuitBroken || current.phase == SurfaceLifecyclePhase.DELETED) {
                result = PatchCommitResult.RejectedBudget("Surface 已熔断或已删除")
                return@update current
            }
            // Latest-wins consistency guard: reject stale async computation
            if (baseRevision < current.stateRevision) {
                result = PatchCommitResult.RejectedStale(baseRevision, current.stateRevision)
                return@update current
            }
            var candidate = current.dataModel
            for (op in ops) {
                if (!op.path.startsWith("/computed/") || !JsonPointer.isValidPointer(op.path)) {
                    result = PatchCommitResult.RejectedBudget("计算补丁仅允许写入 /computed/ 路径：${op.path}")
                    return@update current
                }
                if (containsNonFiniteNumber(op.value)) {
                    result = PatchCommitResult.RejectedBudget("补丁包含 NaN/Infinity：${op.path}")
                    return@update current
                }
                val next = JsonPointer.upsert(candidate, op.path, op.value)
                if (next == null) {
                    result = PatchCommitResult.RejectedBudget("无效补丁路径：${op.path}")
                    return@update current
                }
                candidate = next
            }
            if (JsonPointer.utf8ByteSize(candidate) > budget.maxDataModelBytes) {
                result = PatchCommitResult.RejectedBudget("合并后 Data Model 超出上限")
                return@update current
            }
            result = PatchCommitResult.Committed(current.stateRevision)
            current.copy(
                dataModel = candidate,
                computedRevision = baseRevision,
                faultCount = 0,
            )
        }
        return result
    }

    /**
     * Atomically commits user-driven state patches returned by a local L2 `action.functionCall` handler.
     * Enforces [baseRevision] latest-wins, full patch & data-model budgets, finite numbers, and
     * increments [GenUiLiveSurfaceState.stateRevision] exactly once for the entire batch.
     */
    fun commitHandlerPatch(
        baseRevision: Long,
        ops: List<GenUiDataPatchOp>,
    ): PatchCommitResult {
        if (ops.isEmpty()) return PatchCommitResult.Committed(_state.value.stateRevision)
        if (ops.size > budget.maxPatchOps) {
            return PatchCommitResult.RejectedBudget("事件补丁操作数 ${ops.size} 超出上限 ${budget.maxPatchOps}")
        }
        val patchBytes = ops.sumOf { it.path.length + JsonPointer.utf8ByteSize(it.value) }
        if (patchBytes > budget.maxPatchBytes) {
            return PatchCommitResult.RejectedBudget("事件补丁体积 ${patchBytes}B 超出上限 ${budget.maxPatchBytes}B")
        }

        var result: PatchCommitResult = PatchCommitResult.RejectedBudget("未提交")
        _state.update { current ->
            if (current.isCircuitBroken || current.phase == SurfaceLifecyclePhase.DELETED) {
                result = PatchCommitResult.RejectedBudget("Surface 已熔断或已删除")
                return@update current
            }
            if (baseRevision < current.stateRevision) {
                result = PatchCommitResult.RejectedStale(baseRevision, current.stateRevision)
                return@update current
            }
            var candidate = current.dataModel
            for (op in ops) {
                if (op.path.isEmpty() || op.path == "/" || !JsonPointer.isValidPointer(op.path)) {
                    result = PatchCommitResult.RejectedBudget("无效事件补丁路径：${op.path}")
                    return@update current
                }
                if (containsNonFiniteNumber(op.value)) {
                    result = PatchCommitResult.RejectedBudget("事件补丁包含 NaN/Infinity：${op.path}")
                    return@update current
                }
                val next = JsonPointer.upsert(candidate, op.path, op.value)
                if (next == null) {
                    result = PatchCommitResult.RejectedBudget("事件补丁无法写入路径：${op.path}")
                    return@update current
                }
                candidate = next
            }
            if (JsonPointer.utf8ByteSize(candidate) > budget.maxDataModelBytes) {
                result = PatchCommitResult.RejectedBudget("合并后 Data Model 超出上限")
                return@update current
            }
            val nextRev = current.stateRevision + 1L
            result = PatchCommitResult.Committed(nextRev)
            current.copy(
                dataModel = candidate,
                stateRevision = nextRev,
                faultCount = 0,
            )
        }
        return result
    }

    fun recordRuntimeFault(reason: String) {
        _state.update { current ->
            val nextFaults = current.faultCount + 1
            val broken = nextFaults >= budget.circuitBreakerFaultThreshold
            current.copy(
                faultCount = nextFaults,
                isCircuitBroken = broken,
                validationIssues = current.validationIssues + GenUiValidationIssue(
                    code = if (broken) "CIRCUIT_BREAKER_TRIPPED" else "RUNTIME_FAULT",
                    surfaceId = current.surfaceId,
                    message = reason,
                    severity = if (broken) GenUiValidationSeverity.ERROR else GenUiValidationSeverity.WARNING,
                ),
            )
        }
    }

    fun dehydrate() {
        _state.update { current ->
            if (current.phase == SurfaceLifecyclePhase.MOUNTED) {
                current.copy(phase = SurfaceLifecyclePhase.DEHYDRATED)
            } else {
                current
            }
        }
    }

    fun markDeleted() {
        _state.update { it.copy(phase = SurfaceLifecyclePhase.DELETED, componentsById = emptyMap()) }
    }

    private fun containsNonFiniteNumber(el: JsonElement): Boolean = when (el) {
        is JsonPrimitive -> !el.isString && el.doubleOrNull?.let { !it.isFinite() || it.isNaN() } == true
        is JsonObject -> el.values.any { containsNonFiniteNumber(it) }
        is JsonArray -> el.any { containsNonFiniteNumber(it) }
    }
}

/**
 * Manages active [SurfaceStateStore] instances across a session with deterministic resource cleanup.
 */
class SurfaceLifecycleManager(
    private val budget: GenUiBudgetConfig = GenUiBudgetConfig.DEFAULT,
) {
    private val stores = LinkedHashMap<String, SurfaceStateStore>()

    val activeSurfaceCount: Int
        get() = stores.size

    fun getOrCreate(record: GenUiSurfaceRecord): SurfaceStateStore =
        stores.getOrPut(record.surfaceId) {
            SurfaceStateStore(
                initial = GenUiLiveSurfaceState.fromRecord(record),
                budget = budget,
            )
        }

    fun applyEnvelope(
        envelope: GenUiEnvelope,
        messageId: String = "",
        sessionId: String = "",
        provenance: GenUiProvenanceRecord? = null,
    ): SurfaceStateStore? {
        if (envelope is GenUiEnvelope.DeleteSurface) {
            stores.remove(envelope.surfaceId)?.markDeleted()
            return null
        }
        val store = stores.getOrPut(envelope.surfaceId) {
            SurfaceStateStore(
                initial = GenUiLiveSurfaceState(
                    surfaceId = envelope.surfaceId,
                    messageId = messageId,
                    sessionId = sessionId,
                    provenance = provenance ?: GenUiProvenanceRecord(),
                ),
                budget = budget,
            )
        }
        store.applyEnvelope(envelope, provenance)
        return store
    }

    fun get(surfaceId: String): SurfaceStateStore? = stores[surfaceId]

    fun dehydrateOffscreen(visibleSurfaceIds: Set<String>) {
        stores.forEach { (id, store) ->
            if (id !in visibleSurfaceIds) {
                store.dehydrate()
            }
        }
    }

    fun deleteSurface(surfaceId: String) {
        stores.remove(surfaceId)?.markDeleted()
    }

    fun clearSession(sessionId: String) {
        val toRemove = stores.filterValues { it.state.value.sessionId == sessionId }.keys.toList()
        toRemove.forEach { id -> stores.remove(id)?.markDeleted() }
    }

    fun releaseAll() {
        stores.values.forEach { it.markDeleted() }
        stores.clear()
    }
}

/**
 * Pure Kotlin evaluator for A2UI v0.9 `DynamicValue` (`literal` | `{path}` | `{call, args}`).
 * Zero JS overhead for declarative expressions and string formatting.
 */
object DynamicValueEvaluator {

    fun resolveElement(
        raw: JsonElement?,
        dataModel: JsonObject,
        scopePrefix: String = "",
        depth: Int = 0,
    ): JsonElement? {
        if (raw == null || depth > 8) return raw
        return when (raw) {
            is JsonObject -> {
                val path = (raw["path"] as? JsonPrimitive)?.contentOrNull
                val call = (raw["call"] as? JsonPrimitive)?.contentOrNull
                when {
                    path != null && raw.size == 1 -> JsonPointer.get(dataModel, path, scopePrefix)
                    call != null -> evaluateFunction(call, raw["args"] as? JsonObject, dataModel, scopePrefix, depth + 1)
                    else -> raw
                }
            }
            else -> raw
        }
    }

    fun resolveString(
        raw: JsonElement?,
        dataModel: JsonObject,
        scopePrefix: String = "",
        depth: Int = 0,
    ): String {
        val el = resolveElement(raw, dataModel, scopePrefix, depth) ?: return ""
        return when (el) {
            is JsonNull -> ""
            is JsonPrimitive -> el.contentOrNull.orEmpty()
            else -> el.toString()
        }
    }

    fun resolveDouble(
        raw: JsonElement?,
        dataModel: JsonObject,
        scopePrefix: String = "",
        depth: Int = 0,
    ): Double? {
        val el = resolveElement(raw, dataModel, scopePrefix, depth) as? JsonPrimitive ?: return null
        return el.doubleOrNull
    }

    fun resolveBoolean(
        raw: JsonElement?,
        dataModel: JsonObject,
        scopePrefix: String = "",
        depth: Int = 0,
    ): Boolean {
        val el = resolveElement(raw, dataModel, scopePrefix, depth) as? JsonPrimitive ?: return false
        return el.booleanOrNull ?: (el.content.equals("true", ignoreCase = true))
    }

    private fun evaluateFunction(
        name: String,
        args: JsonObject?,
        dataModel: JsonObject,
        scopePrefix: String,
        depth: Int,
    ): JsonElement {
        fun numArg(key: String, default: Double = 0.0): Double =
            (resolveElement(args?.get(key), dataModel, scopePrefix, depth) as? JsonPrimitive)?.doubleOrNull ?: default

        fun strArg(key: String): String =
            (resolveElement(args?.get(key), dataModel, scopePrefix, depth) as? JsonPrimitive)?.contentOrNull.orEmpty()

        return when (name) {
            "add" -> JsonPrimitive(numArg("a") + numArg("b"))
            "sub" -> JsonPrimitive(numArg("a") - numArg("b"))
            "mul" -> JsonPrimitive(numArg("a") * numArg("b"))
            "div" -> {
                val b = numArg("b", 1.0)
                JsonPrimitive(if (abs(b) < 1e-9) 0.0 else numArg("a") / b)
            }
            "clamp" -> JsonPrimitive(min(max(numArg("value"), numArg("min")), numArg("max")))
            "round" -> {
                val decimals = numArg("decimals", 0.0).toInt().coerceIn(0, 4)
                val factor = 10.0.pow(decimals)
                JsonPrimitive(round(numArg("value") * factor) / factor)
            }
            "formatNumber" -> {
                val v = numArg("value")
                val decimals = numArg("decimals", 0.0).toInt().coerceIn(0, 4)
                val suffix = strArg("suffix")
                val formatted = if (decimals == 0) {
                    "%,.0f".format(v)
                } else {
                    "%,.${decimals}f".format(v)
                }
                JsonPrimitive(formatted + suffix)
            }
            "concat" -> {
                val parts = (args?.get("parts") as? JsonArray)?.joinToString("") {
                    resolveString(it, dataModel, scopePrefix, depth)
                }.orEmpty()
                JsonPrimitive(parts)
            }
            "ifElse" -> {
                val cond = resolveBoolean(args?.get("condition"), dataModel, scopePrefix, depth)
                val branch = if (cond) args?.get("then") else args?.get("else")
                resolveElement(branch, dataModel, scopePrefix, depth) ?: JsonNull
            }
            "eq" -> {
                val a = resolveString(args?.get("a"), dataModel, scopePrefix, depth)
                val b = resolveString(args?.get("b"), dataModel, scopePrefix, depth)
                JsonPrimitive(a == b)
            }
            "gt" -> JsonPrimitive(numArg("a") > numArg("b"))
            "lt" -> JsonPrimitive(numArg("a") < numArg("b"))
            "length" -> {
                val target = resolveElement(args?.get("value"), dataModel, scopePrefix, depth)
                val len = when (target) {
                    is JsonArray -> target.size
                    is JsonObject -> target.size
                    is JsonPrimitive -> target.content.length
                    else -> 0
                }
                JsonPrimitive(len)
            }
            else -> JsonNull
        }
    }
}
