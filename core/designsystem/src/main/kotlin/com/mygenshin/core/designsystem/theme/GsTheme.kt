package com.mygenshin.core.designsystem.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import com.mygenshin.core.designsystem.effect.GsEffects
import com.mygenshin.core.model.ElementType
import top.yukonga.miuix.kmp.theme.ColorSchemeMode
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.theme.TextStyles
import top.yukonga.miuix.kmp.theme.ThemeController
import top.yukonga.miuix.kmp.theme.defaultTextStyles

enum class GsThemeMode { System, Light, Dark }

@Immutable
data class GsThemeConfig(
    val mode: GsThemeMode = GsThemeMode.System,
    val monet: Boolean = false,
    val accentElement: ElementType? = null,
    val reduceEffects: Boolean = false,
    val fontPreset: GsFontPreset = GsFontPreset.SystemDefault,
    val fontWeight: Int = 400,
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

private fun TextStyle.applyGsFont(
    family: FontFamily,
    baseWeight: Int,
): TextStyle = copy(
    fontFamily = family,
    fontWeight = GsFontManager.shiftedWeight(fontWeight, baseWeight),
)

private fun buildGsMiuixTextStyles(pack: GsFontPack): TextStyles {
    val base = defaultTextStyles()
    val w = pack.baseWeight
    return TextStyles(
        main = base.main.applyGsFont(pack.regular, w),
        paragraph = base.paragraph.applyGsFont(pack.regular, w),
        body1 = base.body1.applyGsFont(pack.regular, w),
        body2 = base.body2.applyGsFont(pack.regular, w),
        button = base.button.applyGsFont(pack.medium, w),
        footnote1 = base.footnote1.applyGsFont(pack.regular, w),
        footnote2 = base.footnote2.applyGsFont(pack.regular, w),
        headline1 = base.headline1.applyGsFont(pack.semiBold, w),
        headline2 = base.headline2.applyGsFont(pack.medium, w),
        subtitle = base.subtitle.applyGsFont(pack.medium, w),
        title1 = base.title1.applyGsFont(pack.semiBold, w),
        title2 = base.title2.applyGsFont(pack.semiBold, w),
        title3 = base.title3.applyGsFont(pack.semiBold, w),
        title4 = base.title4.applyGsFont(pack.medium, w),
    )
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
val LocalGsFontPack = staticCompositionLocalOf {
    GsFontPack(
        regular = FontFamily.Default,
        medium = FontFamily.Default,
        semiBold = FontFamily.Default,
        bold = FontFamily.Default,
        baseWeight = 400,
    )
}

@Composable
fun GsTheme(
    config: GsThemeConfig = GsThemeConfig(),
    content: @Composable () -> Unit,
) {
    val isDark = config.isDark()
    val isPreview = LocalInspectionMode.current
    val context = if (isPreview) null else LocalContext.current
    val fontRevision by GsFontManager.loadedRevision.collectAsState()
    val colorSchemeMode = resolveMiuixColorSchemeMode(config)
    val keyColor = resolveMiuixKeyColor(config)
    val controller = remember(colorSchemeMode, keyColor) {
        ThemeController(colorSchemeMode = colorSchemeMode, keyColor = keyColor)
    }
    val fontPack = remember(config.fontPreset, config.fontWeight, fontRevision, isPreview) {
        GsFontManager.resolveFontPack(
            context = context,
            preset = config.fontPreset,
            baseWeight = config.fontWeight,
            revision = fontRevision,
        )
    }
    val customTextStyles = remember(fontPack) {
        buildGsMiuixTextStyles(fontPack)
    }
    MiuixTheme(controller = controller, textStyles = customTextStyles) {
        val gsColors = if (isDark) DarkGsColors else LightGsColors
        val textStyles = MiuixTheme.textStyles
        val typography = remember(textStyles, fontPack) {
            val styles = textStyles
            GsTypography(
                numberDisplay = styles.title2.copy(
                    fontFeatureSettings = "tnum",
                    fontFamily = fontPack.semiBold,
                    fontWeight = GsFontManager.shiftedWeight(FontWeight.SemiBold, fontPack.baseWeight),
                ),
                numberTitle = styles.title4.copy(
                    fontFeatureSettings = "tnum",
                    fontFamily = fontPack.semiBold,
                    fontWeight = GsFontManager.shiftedWeight(FontWeight.SemiBold, fontPack.baseWeight),
                ),
                numberBody = styles.body1.copy(
                    fontFeatureSettings = "tnum",
                    fontFamily = fontPack.regular,
                ),
                numberCaption = styles.footnote1.copy(
                    fontFeatureSettings = "tnum",
                    fontFamily = fontPack.regular,
                ),
                badge = styles.footnote2.copy(
                    fontFeatureSettings = "tnum",
                    fontFamily = fontPack.semiBold,
                    fontWeight = GsFontManager.shiftedWeight(FontWeight.SemiBold, fontPack.baseWeight),
                ),
            )
        }
        val blurEnabled = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            !config.reduceEffects &&
            !isPreview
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
            LocalGsFontPack provides fontPack,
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
    val fontPack: GsFontPack
        @Composable @ReadOnlyComposable get() = LocalGsFontPack.current

    /**
     * Returns an emphasized copy of [style] using the active custom font pack's native weight
     * and shifted [FontWeight], so custom font weight settings scale headings uniformly without
     * triggering Android faux-bold.
     */
    @Composable
    @ReadOnlyComposable
    fun emphasized(
        style: TextStyle,
        weight: FontWeight = FontWeight.Medium,
    ): TextStyle {
        val pack = LocalGsFontPack.current
        val family = when {
            weight.weight >= FontWeight.Bold.weight -> pack.bold
            weight.weight >= FontWeight.SemiBold.weight -> pack.semiBold
            else -> pack.medium
        }
        return style.copy(
            fontFamily = family,
            fontWeight = GsFontManager.shiftedWeight(weight, pack.baseWeight),
        )
    }
}
