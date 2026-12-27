package com.mygenshin.core.designsystem.theme

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.runtime.Immutable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.itos.coui.shape.CouiCapsuleShape
import com.itos.coui.shape.CouiShape

@Immutable
data class GsShapes(
    val card: Dp = 20.dp,
    val cardInner: Dp = 12.dp,
    val avatarSmall: Dp = 10.dp,
    val avatarMedium: Dp = 14.dp,
    val avatarLarge: Dp = 18.dp,
    val chip: Dp = 14.dp,
    val tag: Dp = 8.dp,
    val swatch: Dp = 8.dp,
)

/** Smooth G2-continuous ColorOS corner shape. */
fun gsShape(cornerRadius: Dp): CouiShape = CouiShape(cornerRadius)

/** Full pill capsule shape from COUI-Kit. */
val GsCapsuleShape = CouiCapsuleShape

fun Modifier.gsClip(cornerRadius: Dp): Modifier = clip(CouiShape(cornerRadius))

fun Modifier.gsBackground(color: Color, cornerRadius: Dp): Modifier =
    background(color, CouiShape(cornerRadius))

fun Modifier.gsBorder(width: Dp, color: Color, cornerRadius: Dp): Modifier =
    border(width, color, CouiShape(cornerRadius))
