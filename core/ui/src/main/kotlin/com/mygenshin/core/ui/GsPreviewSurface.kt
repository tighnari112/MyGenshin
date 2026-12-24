package com.mygenshin.core.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.mygenshin.core.designsystem.theme.GsTheme
import com.mygenshin.core.designsystem.theme.GsThemeConfig
import com.mygenshin.core.designsystem.theme.GsThemeMode
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
fun GsPreviewSurface(
    dark: Boolean = false,
    content: @Composable () -> Unit,
) {
    GsTheme(GsThemeConfig(mode = if (dark) GsThemeMode.Dark else GsThemeMode.Light)) {
        Box(
            modifier = Modifier
                .background(MiuixTheme.colorScheme.surface)
                .padding(12.dp),
        ) {
            content()
        }
    }
}
