package com.mygenshin.feature.wiki

import androidx.compose.runtime.Immutable
import com.mygenshin.core.model.StatCurveTable
import com.mygenshin.core.model.WikiMaterial
import com.mygenshin.core.model.WikiWeaponDetail

@Immutable
data class WeaponDetailUiState(
    val weaponId: Int,
    val detail: WikiWeaponDetail? = null,
    val materials: Map<Int, WikiMaterial> = emptyMap(),
    val curveTable: StatCurveTable? = null,
    val isLoading: Boolean = true,
    val error: String? = null,
    val selectedLevel: Int = 90,
    val ascended: Boolean = false,
    val selectedRefinement: Int = 1,
    val showPlanSheet: Boolean = false,
    val planFromLevel: Int = 1,
    val planToLevel: Int = 90,
    val planSaving: Boolean = false,
    val planError: String? = null,
    val saveFeedback: String? = null,
)

sealed interface WeaponDetailAction {
    data object Back : WeaponDetailAction
    data object Retry : WeaponDetailAction
    data object Refresh : WeaponDetailAction
    data class SelectLevel(val level: Int) : WeaponDetailAction
    data class SetAscended(val ascended: Boolean) : WeaponDetailAction
    data class SelectRefinement(val level: Int) : WeaponDetailAction
    data object OpenPlanSheet : WeaponDetailAction
    data object DismissPlanSheet : WeaponDetailAction
    data class SetPlanLevel(val target: Boolean, val level: Int) : WeaponDetailAction
    data object SavePlan : WeaponDetailAction
}

fun weaponMaxLevel(detail: WikiWeaponDetail?): Int =
    (detail?.promotes?.maxOfOrNull { it.unlockMaxLevel } ?: 90).coerceIn(1, 90)

fun weaponLevelNodes(detail: WikiWeaponDetail?): List<Int> {
    val maxLevel = weaponMaxLevel(detail)
    val filtered = CharacterLevelNodes.filter { it <= maxLevel }
    return if (filtered.isEmpty()) listOf(1) else filtered
}

fun weaponAscensionBoundaryLevels(detail: WikiWeaponDetail?): Set<Int> {
    val maxLevel = weaponMaxLevel(detail)
    return CharacterAscensionBoundaryLevels.filter { it < maxLevel }.toSet()
}
