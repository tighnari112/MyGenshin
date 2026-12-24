package com.mygenshin.feature.wiki

import androidx.compose.runtime.Immutable
import com.mygenshin.core.model.OwnedArtifact
import com.mygenshin.core.model.OwnedCharacter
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
    val ownedCharacter: OwnedCharacter? = null,
    val ownedDetailLoading: Boolean = false,
    val ownedDetailError: String? = null,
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
    data object RefreshOwnedDetail : CharacterDetailAction
    data class SelectTab(val index: Int) : CharacterDetailAction
    data class SelectLevel(val level: Int) : CharacterDetailAction
    data class SetAscended(val ascended: Boolean) : CharacterDetailAction
    data class ToggleTalentExpanded(val key: String) : CharacterDetailAction
    data class SetTalentLevel(val key: String, val level: Int) : CharacterDetailAction
    data class AdjustTalentLevel(val key: String, val delta: Int) : CharacterDetailAction
    data object OpenPlanSheet : CharacterDetailAction
    data object OpenPlanSheetFromOwned : CharacterDetailAction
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

data class OwnedTalentLevels(
    val normal: Int? = null,
    val skill: Int? = null,
    val burst: Int? = null,
)

/**
 * Best-effort mapping of the synced character skill list into the planner's A/E/Q slots.
 * The API returns active talents first, usually in normal-attack / elemental-skill / burst order.
 */
fun ownedTalentLevels(owned: OwnedCharacter): OwnedTalentLevels {
    val active = owned.skills.filter { it.isActive }.let { if (it.isNotEmpty()) it else owned.skills }
    if (active.isEmpty()) return OwnedTalentLevels()
    val normal = active.firstOrNull { it.name.contains("普通攻击") || it.name.contains("普攻") }
        ?: active.getOrNull(0)
    val skill = active.firstOrNull { it.name.contains("元素战技") || it.name.contains("战技") }
        ?: active.getOrNull(1)
    val burst = active.firstOrNull { it.name.contains("元素爆发") || it.name.contains("爆发") }
        ?: active.getOrNull(2)
    fun validLevel(value: Int?): Int? = value?.takeIf { it > 0 }?.coerceIn(1, 10)
    return OwnedTalentLevels(
        normal = validLevel(normal?.level),
        skill = validLevel(skill?.level),
        burst = validLevel(burst?.level),
    )
}

fun ownedArtifactSlotName(artifact: OwnedArtifact): String = artifact.posName.ifBlank {
    when (artifact.pos) {
        1 -> "生之花"
        2 -> "死之羽"
        3 -> "时之沙"
        4 -> "空之杯"
        5 -> "理之冠"
        else -> "圣遗物"
    }
}
