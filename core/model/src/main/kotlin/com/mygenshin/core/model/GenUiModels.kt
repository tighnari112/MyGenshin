package com.mygenshin.core.model

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject

@Serializable
enum class GenUiTier {
    L1,
    L2,
    L3,
    L4,
}

/**
 * Host-recorded provenance categories. Never trust LLM self-declared provenance alone:
 * the host runtime records which local DB tools ran and which entities passed Wiki validation.
 */
@Serializable
enum class GenUiProvenanceSource {
    REAL_DB_DATA,
    DETERMINISTIC_COMPUTED,
    MODEL_ASSUMED,
    ACCOUNT_MEASURED,
    PUBLIC_WIKI,
    COMMUNITY_REFERENCE,
}

/** Record only successful host reads/calculations. Saved plans and teams are not measurements. */
fun classifyToolProvenance(toolName: String): GenUiProvenanceSource? = when {
    toolName.startsWith("calc.") -> GenUiProvenanceSource.DETERMINISTIC_COMPUTED
    toolName.startsWith("wiki.") -> GenUiProvenanceSource.PUBLIC_WIKI
    toolName.startsWith("community.") -> GenUiProvenanceSource.COMMUNITY_REFERENCE
    toolName.startsWith("account.") || toolName.startsWith("box.") ||
        toolName.startsWith("chronicle.") || toolName == "gacha.getStats" -> GenUiProvenanceSource.ACCOUNT_MEASURED
    toolName == "plan.list" || toolName == "team.listSaved" -> GenUiProvenanceSource.REAL_DB_DATA
    else -> null
}

@Serializable
data class GenUiProvenanceRecord(
    val sources: Set<GenUiProvenanceSource> = setOf(GenUiProvenanceSource.MODEL_ASSUMED),
    val verifiedEntities: List<String> = emptyList(),
    val unverifiedEntities: List<String> = emptyList(),
    val recordedByHost: Boolean = true,
) {
    val hasVerifiedAccountData: Boolean
        get() = recordedByHost && GenUiProvenanceSource.ACCOUNT_MEASURED in sources

    val hasPublicReference: Boolean
        get() = GenUiProvenanceSource.PUBLIC_WIKI in sources || GenUiProvenanceSource.COMMUNITY_REFERENCE in sources

    val displayLabel: String
        get() {
            if (!recordedByHost) return "模型估算"
            val assumed = GenUiProvenanceSource.MODEL_ASSUMED in sources
            val computed = GenUiProvenanceSource.DETERMINISTIC_COMPUTED in sources
            val local = GenUiProvenanceSource.REAL_DB_DATA in sources
            return when {
                hasVerifiedAccountData && assumed -> "账号实测（含假设参数）"
                hasVerifiedAccountData && computed -> "账号实测 · 沙盒试算"
                hasVerifiedAccountData -> "账号实测数据"
                hasPublicReference && assumed -> "参考资料（含假设参数）"
                hasPublicReference && computed -> "图鉴资料 · 沙盒试算"
                GenUiProvenanceSource.PUBLIC_WIKI in sources -> "公开图鉴资料"
                GenUiProvenanceSource.COMMUNITY_REFERENCE in sources -> "社区参考（待核验）"
                local && computed && !assumed -> "真实数据 · 沙盒试算"
                local && !assumed -> "本地真实数据"
                computed -> "沙盒试算（含假设参数）"
                else -> "模型估算"
            }
        }

    fun mergeWith(other: GenUiProvenanceRecord): GenUiProvenanceRecord = GenUiProvenanceRecord(
        sources = sources + other.sources,
        verifiedEntities = (verifiedEntities + other.verifiedEntities).distinct(),
        unverifiedEntities = (unverifiedEntities + other.unverifiedEntities).distinct(),
        recordedByHost = recordedByHost && other.recordedByHost,
    )
}

/**
 * Centralized resource budgets for the Generative UI Engine.
 * All validation, state reduction, Canvas rendering, and QuickJS UI Runtime limits read from here.
 */
@Serializable
data class GenUiBudgetConfig(
    val maxRawComponents: Int = 100,
    val maxExpandedNodes: Int = 180,
    val maxTreeDepth: Int = 8,
    val maxSurfacesPerMessage: Int = 6,
    val maxDataModelBytes: Int = 256 * 1024,
    val maxPatchBytes: Int = 32 * 1024,
    val maxPatchOps: Int = 64,
    val maxCanvasPrimitives: Int = 240,
    val maxCanvasPathCommands: Int = 128,
    val uiRuntimeHeapBytes: Long = 6L * 1024L * 1024L,
    val uiRuntimeStackBytes: Long = 256L * 1024L,
    val uiRuntimeInitTimeoutMs: Long = 120L,
    val uiRuntimeTickTimeoutMs: Long = 60L,
    val maxLiveUiVms: Int = 3,
    val circuitBreakerFaultThreshold: Int = 3,
    val maxArtifactHtmlBytes: Int = 128 * 1024,
) {
    companion object {
        val DEFAULT = GenUiBudgetConfig()
    }
}

@Serializable
enum class GenUiValidationSeverity {
    WARNING,
    ERROR,
}

@Serializable
data class GenUiValidationIssue(
    val code: String,
    val surfaceId: String,
    val path: String = "",
    val message: String,
    val severity: GenUiValidationSeverity = GenUiValidationSeverity.WARNING,
)

@Serializable
data class GenUiAccessibility(
    val label: JsonElement? = null,
    val description: JsonElement? = null,
)

/**
 * Flat adjacency-list component object compatible with A2UI v0.9 `updateComponents.components[]`.
 * Component-specific properties reside in [props] so the protocol core remains catalog-agnostic.
 */
@Serializable
data class GenUiComponentNode(
    val id: String,
    val component: String,
    val props: JsonObject = buildJsonObject {},
    val accessibility: GenUiAccessibility? = null,
)

/**
 * Reserved L2 reactive logic specification carried out-of-band in [GenUiExtensionMeta]
 * so standard A2UI v0.9 core messages remain strictly schema-compliant.
 */
@Serializable
data class GenUiReactiveLogic(
    val entry: String = "compute",
    val script: String = "",
    val handlers: Map<String, String> = emptyMap(),
    val computedDependencies: Map<String, List<String>> = emptyMap(),
)

/**
 * Reserved L4 on-demand isolated Artifact specification carried in [GenUiExtensionMeta].
 */
@Serializable
data class GenUiArtifactSpec(
    val artifactId: String,
    val title: String,
    val summary: String = "",
    val tags: List<String> = emptyList(),
    val html: String,
    val dataSnapshotPath: String? = null,
)

/**
 * MyGenshin extension metadata separated cleanly from A2UI v0.9 standard envelope objects.
 */
@Serializable
data class GenUiExtensionMeta(
    val tier: GenUiTier = GenUiTier.L1,
    val logic: GenUiReactiveLogic? = null,
    val artifact: GenUiArtifactSpec? = null,
    val schemaVersion: Int = 1,
)

/**
 * Normalized internal representation of A2UI v0.9 server-to-client envelopes plus
 * MyGenshin's separated extension sidecar envelope.
 */
@Serializable
sealed interface GenUiEnvelope {
    val surfaceId: String

    @Serializable
    data class CreateSurface(
        override val surfaceId: String,
        val catalogId: String = DEFAULT_CATALOG_ID,
        val theme: JsonObject? = null,
        val sendDataModel: Boolean = false,
        val version: String = A2UI_VERSION,
    ) : GenUiEnvelope

    @Serializable
    data class UpdateComponents(
        override val surfaceId: String,
        val components: List<GenUiComponentNode>,
        val version: String = A2UI_VERSION,
    ) : GenUiEnvelope

    @Serializable
    data class UpdateDataModel(
        override val surfaceId: String,
        val path: String = "",
        val value: JsonElement,
        val version: String = A2UI_VERSION,
    ) : GenUiEnvelope

    @Serializable
    data class DeleteSurface(
        override val surfaceId: String,
        val version: String = A2UI_VERSION,
    ) : GenUiEnvelope

    /**
     * Out-of-band MyGenshin extension envelope (never embedded into strict A2UI v0.9 objects).
     */
    @Serializable
    data class ExtensionMetaUpdate(
        override val surfaceId: String,
        val extension: GenUiExtensionMeta,
    ) : GenUiEnvelope

    companion object {
        const val A2UI_VERSION = "v0.9"
        const val DEFAULT_CATALOG_ID = "mygenshin://catalog/v1"
    }
}

/**
 * Atomic JSON Pointer patch operation committed under revision checks.
 */
@Serializable
data class GenUiDataPatchOp(
    val path: String,
    val value: JsonElement,
)

/**
 * Persistable surface snapshot stored independently in Room (`ai_ui_surfaces`)
 * and referenced by [AiContentBlock.SurfaceRef].
 *
 * [userDataModel] is the SINGLE persistable state source for interactive surfaces.
 */
@Serializable
data class GenUiSurfaceRecord(
    val surfaceId: String,
    val messageId: String,
    val sessionId: String,
    val catalogId: String = GenUiEnvelope.DEFAULT_CATALOG_ID,
    val tier: GenUiTier = GenUiTier.L1,
    val components: List<GenUiComponentNode> = emptyList(),
    val initialDataModel: JsonObject = buildJsonObject {},
    val userDataModel: JsonObject = buildJsonObject {},
    val stateRevision: Long = 0L,
    val computedRevision: Long = 0L,
    val extensionMeta: GenUiExtensionMeta? = null,
    val provenance: GenUiProvenanceRecord = GenUiProvenanceRecord(),
    val validationIssues: List<GenUiValidationIssue> = emptyList(),
    val orderIndex: Int = 0,
    val updatedAtMillis: Long = 0L,
) {
    val activeDataModel: JsonObject
        get() = if (userDataModel.isNotEmpty()) userDataModel else initialDataModel
}

/**
 * A2UI v0.9 client-to-host action request with real user interaction proof.
 */
@Serializable
data class GenUiClientAction(
    val name: String,
    val surfaceId: String,
    val sourceComponentId: String,
    val timestampIso: String,
    val context: JsonObject = buildJsonObject {},
    val interactionTokenId: String = "",
)

@Serializable
data class GenUiActionOutcome(
    val ok: Boolean,
    val message: String = "",
    val completedKey: String? = null,
)
