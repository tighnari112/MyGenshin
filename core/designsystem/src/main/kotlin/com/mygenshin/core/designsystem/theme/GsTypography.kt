package com.mygenshin.core.designsystem.theme

import androidx.compose.runtime.Immutable
import androidx.compose.ui.text.TextStyle

@Immutable
data class GsTypography(
    val numberDisplay: TextStyle,
    val numberTitle: TextStyle,
    val numberBody: TextStyle,
    val numberCaption: TextStyle,
    val badge: TextStyle,
)
