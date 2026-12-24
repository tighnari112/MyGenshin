package com.mygenshin.core.designsystem.theme

import androidx.compose.runtime.Immutable
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import top.yukonga.miuix.kmp.basic.CardDefaults

@Immutable
data class GsShapes(
    val card: Dp = CardDefaults.CornerRadius,
    val cardInner: Dp = 12.dp,
    val avatarSmall: Dp = 10.dp,
    val avatarMedium: Dp = 14.dp,
    val avatarLarge: Dp = 18.dp,
    val chip: Dp = 14.dp,
    val tag: Dp = 8.dp,
    val swatch: Dp = 8.dp,
)
