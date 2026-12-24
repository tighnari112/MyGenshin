package com.mygenshin.core.designsystem.effect

import androidx.compose.runtime.Immutable

@Immutable
data class GsEffects(
    val blurEnabled: Boolean,
    val animationsEnabled: Boolean,
    val frostedTintAlpha: Float = 0.78f,
    val fallbackAlpha: Float = 0.95f,
)
