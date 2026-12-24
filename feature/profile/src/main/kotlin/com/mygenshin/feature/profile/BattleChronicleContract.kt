package com.mygenshin.feature.profile

import androidx.compose.runtime.Immutable
import com.mygenshin.core.model.BattleChronicle
import com.mygenshin.core.model.MiyousheAccount

@Immutable
data class BattleChronicleUiState(
    val activeAccount: MiyousheAccount? = null,
    val chronicle: BattleChronicle? = null,
    val isRefreshing: Boolean = false,
    val verificationRequired: Boolean = false,
    val errorMessage: String? = null,
    val selectedAbyssTab: Int = 0,
)

sealed interface BattleChronicleAction {
    data object Refresh : BattleChronicleAction
    data class SelectAbyssTab(val index: Int) : BattleChronicleAction
    data object Login : BattleChronicleAction
    data object Back : BattleChronicleAction
}
