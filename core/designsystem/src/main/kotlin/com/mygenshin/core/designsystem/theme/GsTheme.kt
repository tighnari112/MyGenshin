package com.mygenshin.core.designsystem.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.text.font.FontWeight
import com.mygenshin.core.designsystem.effect.GsEffects
import com.mygenshin.core.model.ElementType
import top.yukonga.miuix.kmp.theme.ColorSchemeMode
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.theme.ThemeController

enum class GsThemeMode { System, Light, Dark }

@Immutable
data class GsThemeConfig(
    val mode: GsThemeMode = GsThemeMode.System,
    val monet: Boolean = false,
    val accentElement: ElementType? = null,
    val reduceEffects: Boolean = false,
)

fun resolveMiuixColorSchemeMode(config: GsThemeConfig): ColorSchemeMode {
    val useMonet = config.monet || config.accentElement != null
    return if (useMonet) {
        when (config.mode) {
            GsThemeMode.System -> ColorSchemeMode.MonetSystem
            GsThemeMode.Light -> ColorSchemeMode.MonetLight
            GsThemeMode.Dark -> ColorSchemeMode.MonetDark
        }
    } else {
        when (config.mode) {
            GsThemeMode.System -> ColorSchemeMode.System
            GsThemeMode.Light -> ColorSchemeMode.Light
            GsThemeMode.Dark -> ColorSchemeMode.Dark
        }
    }
}

fun resolveMiuixKeyColor(config: GsThemeConfig): Color? =
    config.accentElement?.let { LightGsColors.element(it).primary }

@Composable
fun GsThemeConfig.isDark(): Boolean = when (mode) {
    GsThemeMode.System -> isSystemInDarkTheme()
    GsThemeMode.Light -> false
    GsThemeMode.Dark -> true
}

val LocalGsColors = staticCompositionLocalOf { LightGsColors }
val LocalGsShapes = staticCompositionLocalOf { GsShapes() }
val LocalGsSpacing = staticCompositionLocalOf { GsSpacing() }
val LocalGsTypography = staticCompositionLocalOf<GsTypography> {
    error("GsTypography is provided by GsTheme()")
}
val LocalGsEffects = staticCompositionLocalOf {
    GsEffects(blurEnabled = false, animationsEnabled = true)
}
val LocalGsIsDark = staticCompositionLocalOf { false }

@Composable
fun GsTheme(
    config: GsThemeConfig = GsThemeConfig(),
    content: @Composable () -> Unit,
) {
    val isDark = config.isDark()
    val colorSchemeMode = resolveMiuixColorSchemeMode(config)
    val keyColor = resolveMiuixKeyColor(config)
    val controller = remember(colorSchemeMode, keyColor) {
        ThemeController(colorSchemeMode = colorSchemeMode, keyColor = keyColor)
    }
    MiuixTheme(controller = controller) {
        val gsColors = if (isDark) DarkGsColors else LightGsColors
        val textStyles = MiuixTheme.textStyles
        val typography = remember(textStyles) {
            val styles = textStyles
            GsTypography(
                numberDisplay = styles.title2.copy(
                    fontFeatureSettings = "tnum",
                    fontWeight = FontWeight.SemiBold,
                ),
                numberTitle = styles.title4.copy(
                    fontFeatureSettings = "tnum",
                    fontWeight = FontWeight.SemiBold,
                ),
                numberBody = styles.body1.copy(fontFeatureSettings = "tnum"),
                numberCaption = styles.footnote1.copy(fontFeatureSettings = "tnum"),
                badge = styles.footnote2.copy(
                    fontFeatureSettings = "tnum",
                    fontWeight = FontWeight.SemiBold,
                ),
            )
        }
        val blurEnabled = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            !config.reduceEffects &&
            !LocalInspectionMode.current
        val effects = remember(config.reduceEffects, blurEnabled) {
            GsEffects(
                blurEnabled = blurEnabled,
                animationsEnabled = !config.reduceEffects,
            )
        }
        CompositionLocalProvider(
            LocalGsColors provides gsColors,
            LocalGsShapes provides GsShapes(),
            LocalGsSpacing provides GsSpacing(),
            LocalGsTypography provides typography,
            LocalGsEffects provides effects,
            LocalGsIsDark provides isDark,
        ) {
            content()
        }
    }
}

object GsTheme {
    val colors: GsColors
        @Composable @ReadOnlyComposable get() = LocalGsColors.current
    val shapes: GsShapes
        @Composable @ReadOnlyComposable get() = LocalGsShapes.current
    val spacing: GsSpacing
        @Composable @ReadOnlyComposable get() = LocalGsSpacing.current
    val typography: GsTypography
        @Composable @ReadOnlyComposable get() = LocalGsTypography.current
    val effects: GsEffects
        @Composable @ReadOnlyComposable get() = LocalGsEffects.current
    val isDark: Boolean
        @Composable @ReadOnlyComposable get() = LocalGsIsDark.current
}
