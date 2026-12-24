package com.mygenshin.core.ui

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.RectangleShape
import com.mygenshin.core.designsystem.effect.gsOverlayFrostedSurface
import top.yukonga.miuix.kmp.layout.BottomSheetSurfaceScope
import top.yukonga.miuix.kmp.layout.DialogSurfaceScope

/**
 * Reusable high-opacity frosted glass surface provider for Miuix [OverlayBottomSheet].
 * Respects `reduceEffects`, API 31–32 fallback, and `@Preview` safety via [gsOverlayFrostedSurface].
 */
fun gsBottomSheetSurface(): @Composable BottomSheetSurfaceScope.() -> Modifier = {
    val shape = if (isOverscroll) {
        RectangleShape
    } else {
        RoundedCornerShape(topStart = cornerRadius, topEnd = cornerRadius)
    }
    Modifier.gsOverlayFrostedSurface(shape = shape, withBorder = false)
}

/**
 * Reusable high-opacity frosted glass surface provider for Miuix [OverlayDialog].
 * Includes a subtle glass rim border around the rounded dialog frame.
 */
fun gsDialogSurface(): @Composable DialogSurfaceScope.() -> Modifier = {
    Modifier.gsOverlayFrostedSurface(
        shape = RoundedCornerShape(cornerRadius),
        withBorder = true,
    )
}
