package com.mygenshin.feature.assistant

import androidx.compose.runtime.Immutable

@Immutable
data class AssistantUiState(
    val placeholder: Boolean = true,
)

sealed interface AssistantAction
