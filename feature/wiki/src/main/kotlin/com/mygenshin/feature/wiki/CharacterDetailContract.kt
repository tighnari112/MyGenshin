package com.mygenshin.feature.wiki

import androidx.compose.runtime.Immutable
import com.mygenshin.core.model.StatCurveTable
import com.mygenshin.core.model.WikiCharacterDetail
import com.mygenshin.core.model.WikiMaterial

enum class PlanTalentSlot {
    NORMAL,
    SKILL,
    BURST,
}

@Immutable
data class CharacterDetailUiState(
    val characterId: String,
    val detail: WikiCharacterDetail? = null,
    val materials: Map<Int, WikiMaterial> = emptyMap(),
    val curveTable: StatCurveTable? = null,
    val isLoading: Boolean = true,
    val error: String? = null,
    val selectedTab: Int = 0,
    val selectedLevel: Int = 90,
    val ascended: Boolean = false,
    val expandedTalentKeys: Set<String> = emptySet(),
    val talentLevels: Map<String, Int> = emptyMap(),
    val showPlanSheet: Boolean = false,
    val planFromLevel: Int = 1,
    val planToLevel: Int = 90,
    val planFromNormal: Int = 1,
    val planToNormal: Int = 9,
    val planFromSkill: Int = 1,
    val planToSkill: Int = 9,
    val planFromBurst: Int = 1,
    val planToBurst: Int = 9,
    val planSaving: Boolean = false,
    val planError: String? = null,
    val saveFeedback: String? = null,
)

sealed interface CharacterDetailAction {
    data object Back : CharacterDetailAction
    data object Retry : CharacterDetailAction
    data object Refresh : CharacterDetailAction
    data class SelectTab(val index: Int) : CharacterDetailAction
    data class SelectLevel(val level: Int) : CharacterDetailAction
    data class SetAscended(val ascended: Boolean) : CharacterDetailAction
    data class ToggleTalentExpanded(val key: String) : CharacterDetailAction
    data class SetTalentLevel(val key: String, val level: Int) : CharacterDetailAction
    data class AdjustTalentLevel(val key: String, val delta: Int) : CharacterDetailAction
    data object OpenPlanSheet : CharacterDetailAction
    data object DismissPlanSheet : CharacterDetailAction
    data class SetPlanLevel(val target: Boolean, val level: Int) : CharacterDetailAction
    data class AdjustPlanTalent(
        val slot: PlanTalentSlot,
        val target: Boolean,
        val delta: Int,
    ) : CharacterDetailAction
    data object SavePlan : CharacterDetailAction
}

val CharacterAscensionBoundaryLevels: Set<Int> = setOf(20, 40, 50, 60, 70, 80)
