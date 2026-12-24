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
    GEMINI_COMPAT(
        displayName = "Gemini (OpenAI 兼容)",
        defaultBaseUrl = "https://generativelanguage.googleapis.com/v1beta/openai",
        defaultModel = "gemini-2.5-flash",
    ),
    SILICONFLOW(
        displayName = "硅基流动",
        defaultBaseUrl = "https://api.siliconflow.cn/v1",
        defaultModel = "deepseek-ai/DeepSeek-V3",
    ),
    VOLCENGINE(
        displayName = "火山方舟",
        defaultBaseUrl = "https://ark.cn-beijing.volces.com/api/v3",
        defaultModel = "deepseek-v3-250324",
    ),
    OLLAMA(
        displayName = "Ollama (局域网/本地)",
        defaultBaseUrl = "http://127.0.0.1:11434/v1",
        defaultModel = "qwen2.5:14b",
        supportsToolCallingByDefault = false,
    ),
    CUSTOM(
        displayName = "自定义 OpenAI 兼容",
        defaultBaseUrl = "https://api.openai.com/v1",
        defaultModel = "gpt-4o-mini",
    ),
}

@Serializable
data class AiProviderConfig(
    val id: String,
    val name: String,
    val preset: AiProviderPreset = AiProviderPreset.DEEPSEEK,
    val baseUrl: String,
    val model: String,
    val temperature: Float = 0.7f,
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
data class AiChatMessage(
    val id: String,
    val sessionId: String,
    val role: AiMessageRole,
    val content: String,
    val toolTraces: List<AiToolCallTrace> = emptyList(),
    val contextLabels: List<String> = emptyList(),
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
    data class ToolStarted(val trace: AiToolCallTrace) : AiStreamEvent
    data class ToolFinished(val trace: AiToolCallTrace) : AiStreamEvent
    data class Completed(
        val assistantMessage: AiChatMessage,
    ) : AiStreamEvent
    data class Error(val message: String) : AiStreamEvent
}
