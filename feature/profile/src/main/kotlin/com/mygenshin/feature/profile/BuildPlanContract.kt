package com.mygenshin.feature.profile

import androidx.compose.runtime.Immutable
import com.mygenshin.core.model.BuildPlan

@Immutable
data class BuildPlanUiState(
    val plans: List<BuildPlan> = emptyList(),
    val pendingDelete: BuildPlan? = null,
)

sealed interface BuildPlanAction {
    data class OpenCharacter(val characterId: String) : BuildPlanAction
    data class OpenWeapon(val weaponId: Int) : BuildPlanAction
    data class RequestDelete(val plan: BuildPlan) : BuildPlanAction
    data object DismissDelete : BuildPlanAction
    data class ConfirmDelete(val planId: Long) : BuildPlanAction
    data object Back : BuildPlanAction
}
