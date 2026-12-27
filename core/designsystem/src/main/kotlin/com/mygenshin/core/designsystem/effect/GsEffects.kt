package com.mygenshin.core.designsystem.effect

import androidx.compose.runtime.Immutable

@Immutable
data class GsEffects(
    val blurEnabled: Boolean,
    val animationsEnabled: Boolean,
    val contourGlowEnabled: Boolean = blurEnabled,
    val frostedTintAlpha: Float = 0.30f,
    val fallbackAlpha: Float = 0.94f,
)
