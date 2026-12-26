package com.mygenshin.core.model

import kotlinx.serialization.Serializable

@Serializable
enum class AiProviderPreset(
    val displayName: String,
    val defaultBaseUrl: String,
    val defaultModel: String,
    val supportsToolCallingByDefault: Boolean = true,
) {
    DEEPSEEK(
        displayName = "DeepSeek",
        defaultBaseUrl = "https://api.deepseek.com/v1",
        defaultModel = "deepseek-chat",
    ),
    OPENAI(
        displayName = "OpenAI",
        defaultBaseUrl = "https://api.openai.com/v1",
        defaultModel = "gpt-4o-mini",
    ),
    OPENCODE_GO(
        displayName = "OpenCode Go",
        defaultBaseUrl = "https://opencode.ai/inference/go/openai/v1",
        defaultModel = "deepseek-v4.1-flash",
    ),
    CUSTOM(
        displayName = "OpenAI 兼容",
        defaultBaseUrl = "",
        defaultModel = "",
    ),
}

@Serializable
data class AiDiscoveredModel(
    val id: String,
    val ownedBy: String = "",
    val contextLength: Int? = null,
    val maxOutputTokens: Int? = null,
    val recommendedTemperature: Float? = null,
    val supportsToolCalling: Boolean? = null,
    val supportsReasoning: Boolean = false,
    val supportsVision: Boolean = false,
    val metadataFromServer: Boolean = false,
)

@Serializable
enum class AiReasoningEffort(
    val apiValue: String?,
    val displayName: String,
) {
    DEFAULT(null, "默认"),
    NONE("none", "关闭"),
    LOW("low", "低"),
    MEDIUM("medium", "中"),
    HIGH("high", "高"),
    ;

    companion object {
        fun fromNameOrDefault(raw: String?): AiReasoningEffort =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) || it.apiValue.equals(raw, ignoreCase = true) }
                ?: DEFAULT
    }
}

@Serializable
data class AiChatGenerationOptions(
    val detailedOutput: Boolean = false,
    val reasoningEffort: AiReasoningEffort = AiReasoningEffort.DEFAULT,
)

@Serializable
data class AiProviderConfig(
    val id: String,
    val name: String,
    val preset: AiProviderPreset = AiProviderPreset.DEEPSEEK,
    val baseUrl: String,
    val model: String,
    val temperature: Float = 0.7f,
    val contextLength: Int? = null,
    val maxOutputTokens: Int? = null,
    val supportsReasoning: Boolean = false,
    val enableToolCalling: Boolean = true,
    val customSystemPrompt: String = "",
    val hasApiKey: Boolean = false,
    val isSelected: Boolean = false,
    val updatedAtMillis: Long = 0L,
)

@Serializable
sealed interface AiContextChip {
    val label: String

    @Serializable
    data object MyBox : AiContextChip {
        override val label: String = "@我的Box"
    }

    @Serializable
    data object CurrentAbyss : AiContextChip {
        override val label: String = "@本期深渊"
    }

    @Serializable
    data object BuildPlans : AiContextChip {
        override val label: String = "@养成计划"
    }

    @Serializable
    data object GachaStats : AiContextChip {
        override val label: String = "@抽卡记录"
    }

    @Serializable
    data object EnkaShowcase : AiContextChip {
        override val label: String = "@展柜面板"
    }

    @Serializable
    data class Character(
        val characterId: String,
        val characterName: String,
    ) : AiContextChip {
        override val label: String get() = "@$characterName"
    }
}

@Serializable
enum class AiMessageRole {
    USER,
    ASSISTANT,
    SYSTEM,
}

@Serializable
data class AiToolCallTrace(
    val id: String,
    val toolName: String,
    val displayTitle: String,
    val argumentsSummary: String = "",
    val resultSummary: String = "",
    val isRunning: Boolean = false,
    val isError: Boolean = false,
)

@Serializable
data class AiChatSession(
    val id: String,
    val title: String,
    val lastMessagePreview: String = "",
    val updatedAtMillis: Long = 0L,
)

@Serializable
sealed interface AiContentBlock {
    @Serializable
    data class Markdown(val text: String) : AiContentBlock

    @Serializable
    data class Reasoning(
        val text: String,
        val collapsedByDefault: Boolean = true,
    ) : AiContentBlock

    @Serializable
    data class ToolCall(val traceId: String) : AiContentBlock

    @Serializable
    data class ToolResult(
        val traceId: String,
        val summary: String,
        val isError: Boolean = false,
    ) : AiContentBlock

    @Serializable
    data class SurfaceRef(val surfaceId: String) : AiContentBlock

    @Serializable
    data class ArtifactRef(
        val artifactId: String,
        val title: String,
        val summary: String = "",
    ) : AiContentBlock
}

@Serializable
data class AiChatMessage(
    val id: String,
    val sessionId: String,
    val role: AiMessageRole,
    val content: String,
    val blocks: List<AiContentBlock> = emptyList(),
    val toolTraces: List<AiToolCallTrace> = emptyList(),
    val contextLabels: List<String> = emptyList(),
    val promptTokens: Int? = null,
    val completionTokens: Int? = null,
    val totalTokens: Int? = null,
    val isUsageEstimated: Boolean = false,
    val tokensPerSecond: Float? = null,
    val createdAtMillis: Long = 0L,
)

@Serializable
data class AiTeamMemberSuggestion(
    val name: String,
    val roleLabel: String = "",
    val weaponName: String = "",
    val artifactSet: String = "",
    val element: ElementType? = null,
    val rarity: Rarity = Rarity.FIVE,
    val icon: String = "",
    val verifiedCharacterId: String? = null,
    val isVerified: Boolean = false,
)

@Serializable
data class AiTeamSuggestion(
    val title: String,
    val subtitle: String = "",
    val members: List<AiTeamMemberSuggestion> = emptyList(),
    val rotation: String = "",
    val substitutes: String = "",
    val tags: List<String> = emptyList(),
) {
    val hasUnverifiedMembers: Boolean
        get() = members.any { !it.isVerified }
}

sealed interface AiMessageSegment {
    data class Text(val markdown: String) : AiMessageSegment
    data class TeamCard(val suggestion: AiTeamSuggestion) : AiMessageSegment
    data object TeamCardLoading : AiMessageSegment
}

@Serializable
data class SavedTeamPlan(
    val id: Long = 0L,
    val title: String,
    val subtitle: String = "",
    val members: List<AiTeamMemberSuggestion> = emptyList(),
    val rotation: String = "",
    val substitutes: String = "",
    val tags: List<String> = emptyList(),
    val createdAtMillis: Long = 0L,
)

sealed interface AiStreamEvent {
    data class TextDelta(val delta: String) : AiStreamEvent
    data class ReasoningDelta(val delta: String) : AiStreamEvent
    data class MetricsUpdate(
        val completionTokens: Int,
        val tokensPerSecond: Float?,
        val isEstimated: Boolean = true,
    ) : AiStreamEvent
    data class ToolStarted(val trace: AiToolCallTrace) : AiStreamEvent
    data class ToolFinished(val trace: AiToolCallTrace) : AiStreamEvent
    data class UiEnvelope(
        val envelope: GenUiEnvelope,
        val provenance: GenUiProvenanceRecord? = null,
    ) : AiStreamEvent
    data class Completed(
        val assistantMessage: AiChatMessage,
        val surfaces: List<GenUiSurfaceRecord> = emptyList(),
        val finishReason: String? = null,
    ) : AiStreamEvent
    data class Error(val message: String) : AiStreamEvent
}
