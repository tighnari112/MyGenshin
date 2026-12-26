package com.mygenshin.feature.assistant

import androidx.compose.runtime.Immutable
import com.mygenshin.core.model.AiChatGenerationOptions
import com.mygenshin.core.model.AiChatMessage
import com.mygenshin.core.model.AiChatSession
import com.mygenshin.core.model.AiContextChip
import com.mygenshin.core.model.AiDiscoveredModel
import com.mygenshin.core.model.AiProviderConfig
import com.mygenshin.core.model.AiReasoningEffort
import com.mygenshin.core.model.AiTeamSuggestion
import com.mygenshin.core.model.AiToolCallTrace
import com.mygenshin.core.model.GenUiSurfaceRecord
import com.mygenshin.core.model.PinnedGenUiTool
import com.mygenshin.core.model.SavedTeamPlan
import com.mygenshin.core.model.WikiCharacter
import com.mygenshin.core.model.WikiWeapon
import kotlinx.serialization.json.JsonObject

/**
 * Quick-start prompt presets shown when the current conversation has no messages yet.
 * Each preset describes a one-tap local context selection plus the prompt that gets sent.
 */
enum class AssistantScenario(
    val title: String,
    val description: String,
    val prompt: String,
    val contextChips: List<AiContextChip>,
) {
    ABYSS_TEAM(
        title = "深渊配队",
        description = "用已有角色搭配两队挑战深渊 12 层",
        prompt = "结合我的角色 Box 和本期深渊记录，推荐两队适合通关 12 层的配队方案",
        contextChips = listOf(AiContextChip.MyBox, AiContextChip.CurrentAbyss),
    ),
    NEXT_BUILD(
        title = "培养顺序",
        description = "结合练度和计划，推荐下一个培养目标",
        prompt = "结合我的 Box 练度和现有养成计划，建议我接下来优先培养哪位角色？",
        contextChips = listOf(AiContextChip.MyBox, AiContextChip.BuildPlans),
    ),
    GENERIC_TEAM(
        title = "通用配队",
        description = "推荐低成本阵容与输出手法",
        prompt = "给我推荐一套低金高上限的深渊通用配队，附输出手法和替代方案",
        contextChips = emptyList(),
    ),
    WISH_PLANNING(
        title = "抽卡规划",
        description = "根据阵容短板安排抽卡优先级",
        prompt = "结合我当前 Box 短板，给出后续抽卡优先级建议",
        contextChips = listOf(AiContextChip.MyBox),
    ),
    DYNAMIC_DMG_CALC(
        title = "伤害试算",
        description = "调整主力角色面板，实时试算伤害",
        prompt = "基于我 Box 里练度最高的主 C，用生成式 UI 组合一个可调暴击/暴伤/增伤/拐力开关的动态伤害计算器（使用 L1 通用控件 + L2 响应式逻辑 + L3 乘区分布图）",
        contextChips = listOf(AiContextChip.MyBox),
    ),
    SUBSTAT_ROI_SIM(
        title = "词条收益",
        description = "比较双暴、攻击和精通的提升幅度",
        prompt = "读取我 Box 中主力输出角色的当前面板和圣遗物，用生成式 UI 制作一个词条收益模拟器，支持调节追加词条数并用原生 Canvas 绘制边际 ΔDPS% 曲线",
        contextChips = listOf(AiContextChip.MyBox),
    ),
}

@Immutable
data class AssistantUiState(
    val activeConfig: AiProviderConfig? = null,
    val allConfigs: List<AiProviderConfig> = emptyList(),
    val generationOptions: AiChatGenerationOptions = AiChatGenerationOptions(),
    val showQuickParamsSheet: Boolean = false,
    val discoveredModels: List<AiDiscoveredModel> = emptyList(),
    val isFetchingModels: Boolean = false,
    val quickParamsError: String? = null,
    val sessions: List<AiChatSession> = emptyList(),
    val currentSessionId: String? = null,
    val messages: List<AiChatMessage> = emptyList(),
    val surfacesById: Map<String, GenUiSurfaceRecord> = emptyMap(),
    val wikiCharacters: List<WikiCharacter> = emptyList(),
    val wikiWeapons: List<WikiWeapon> = emptyList(),
    val savedTeams: List<SavedTeamPlan> = emptyList(),
    val savedTeamKeys: Set<String> = emptySet(),
    val selectedContextChips: List<AiContextChip> = emptyList(),
    val input: String = "",
    val isStreaming: Boolean = false,
    val streamingText: String = "",
    val streamingReasoning: String = "",
    val streamingTraces: List<AiToolCallTrace> = emptyList(),
    val streamingSurfaces: List<GenUiSurfaceRecord> = emptyList(),
    val streamingCompletionTokens: Int = 0,
    val streamingTokensPerSecond: Float? = null,
    val isLoadingMessages: Boolean = false,
    val errorMessage: String? = null,
    val showHistorySheet: Boolean = false,
    val historySearchQuery: String = "",
    val historySearchResults: List<AiChatSession>? = null,
    val showSavedTeamsSheet: Boolean = false,
    val showContextPickerSheet: Boolean = false,
    val editingMessageId: String? = null,
    val lastFinishReason: String? = null,
    val pinnedTools: List<PinnedGenUiTool> = emptyList(),
    val showPinnedToolsSheet: Boolean = false,
    val activePinnedToolId: String? = null,
)

sealed interface AssistantAction {
    data class UpdateInput(val value: String) : AssistantAction
    data object Send : AssistantAction
    data object Stop : AssistantAction
    data class Regenerate(val replyId: String) : AssistantAction
    data class ToggleContextChip(val chip: AiContextChip) : AssistantAction
    data class RemoveContextChip(val chip: AiContextChip) : AssistantAction
    data class AddCharacterContext(val characterId: String, val characterName: String) : AssistantAction
    data class ApplyScenario(val scenario: AssistantScenario) : AssistantAction
    data object OpenHistorySheet : AssistantAction
    data object DismissHistorySheet : AssistantAction
    data object NewConversation : AssistantAction
    data class SelectSession(val sessionId: String) : AssistantAction
    data class RenameSession(val sessionId: String, val newTitle: String) : AssistantAction
    data class UpdateHistorySearch(val query: String) : AssistantAction
    data class DeleteSession(val sessionId: String) : AssistantAction
    data class BeginEditMessage(val message: AiChatMessage) : AssistantAction
    data object CancelEditMessage : AssistantAction
    data class DeleteMessage(val messageId: String) : AssistantAction
    data object ContinueLastResponse : AssistantAction
    data object OpenContextPickerSheet : AssistantAction
    data object DismissContextPickerSheet : AssistantAction
    data object OpenSavedTeamsSheet : AssistantAction
    data object DismissSavedTeamsSheet : AssistantAction
    data class SaveTeamPlan(val suggestion: AiTeamSuggestion) : AssistantAction
    data class DeleteSavedTeam(val id: Long) : AssistantAction
    data class PersistSurfaceState(
        val surfaceId: String,
        val userDataModel: JsonObject,
        val stateRevision: Long,
        val computedRevision: Long,
    ) : AssistantAction
    data class SendFollowUpPrompt(val prompt: String) : AssistantAction
    data object ToggleDetailedOutput : AssistantAction
    data class SetDetailedOutput(val enabled: Boolean) : AssistantAction
    data class SetReasoningEffort(val effort: AiReasoningEffort) : AssistantAction
    data object OpenQuickParamsSheet : AssistantAction
    data object DismissQuickParamsSheet : AssistantAction
    data class SelectProvider(val configId: String) : AssistantAction
    data class SelectQuickModel(val model: AiDiscoveredModel) : AssistantAction
    data object FetchQuickModels : AssistantAction
    data class SetTemperature(val temperature: Float) : AssistantAction
    data class SetMaxOutputTokens(val maxTokens: Int?) : AssistantAction
    data class SetEnableToolCalling(val enabled: Boolean) : AssistantAction
    data object OpenPinnedToolsSheet : AssistantAction
    data object DismissPinnedToolsSheet : AssistantAction
    data class SelectPinnedTool(val toolId: String?) : AssistantAction
    data class PinSurface(
        val title: String,
        val category: String,
        val surface: GenUiSurfaceRecord,
    ) : AssistantAction
    data class UpdatePinnedToolState(
        val toolId: String,
        val userDataModel: JsonObject,
        val stateRevision: Long,
        val computedRevision: Long,
    ) : AssistantAction
    data class RenamePinnedTool(val toolId: String, val newTitle: String) : AssistantAction
    data class DeletePinnedTool(val toolId: String) : AssistantAction
    data object DismissError : AssistantAction
}
