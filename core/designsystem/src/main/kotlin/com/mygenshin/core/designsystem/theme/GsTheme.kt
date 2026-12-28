package com.mygenshin.core.designsystem.theme

import android.content.Context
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
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.itos.coui.effect.LocalCouiContourGlowEnabled
import com.itos.coui.theme.CouiColorScheme
import com.itos.coui.theme.CouiPresets
import com.itos.coui.theme.CouiTheme
import com.itos.coui.theme.CouiTypography
import com.itos.coui.theme.LocalCouiTextStyle
import com.mygenshin.core.designsystem.effect.GsEffects
import com.mygenshin.core.model.ElementType

enum class GsThemeMode { System, Light, Dark }

enum class GsAccentSource { Native, Monet, Element }

@Immutable
data class GsThemeConfig(
    val mode: GsThemeMode = GsThemeMode.System,
    val monet: Boolean = false,
    val accentElement: ElementType? = null,
    val reduceEffects: Boolean = false,
    val fontPreset: GsFontPreset = GsFontPreset.SystemDefault,
    val fontWeight: Int = 400,
)

fun resolveGsAccentSource(config: GsThemeConfig): GsAccentSource = when {
    config.accentElement != null -> GsAccentSource.Element
    config.monet -> GsAccentSource.Monet
    else -> GsAccentSource.Native
}

fun resolveGsElementAccentColor(config: GsThemeConfig, isDark: Boolean = false): Color? =
    config.accentElement?.let { element ->
        (if (isDark) DarkGsColors else LightGsColors).element(element).primary
    }

@Composable
fun GsThemeConfig.isDark(): Boolean = when (mode) {
    GsThemeMode.System -> isSystemInDarkTheme()
    GsThemeMode.Light -> false
    GsThemeMode.Dark -> true
}

@Immutable
data class GsColorScheme(
    val primary: Color,
    val onPrimary: Color,
    val primaryContainer: Color,
    val onPrimaryContainer: Color,
    val secondary: Color,
    val secondaryContainer: Color,
    val tertiaryContainer: Color,
    val onTertiaryContainer: Color,
    val background: Color,
    val onBackground: Color,
    val onBackgroundVariant: Color,
    val surface: Color,
    val onSurface: Color,
    val surfaceVariant: Color,
    val onSurfaceSecondary: Color,
    val onSurfaceVariantSummary: Color,
    val onSurfaceVariantActions: Color,
    val surfaceContainer: Color,
    val onSurfaceContainer: Color,
    val onSurfaceContainerVariant: Color,
    val surfaceContainerHigh: Color,
    val onSurfaceContainerHigh: Color,
    val surfaceContainerHighest: Color,
    val onSurfaceContainerHighest: Color,
    val outline: Color,
    val dividerLine: Color,
    val error: Color,
    val onError: Color,
    val errorContainer: Color,
    val onErrorContainer: Color,
)

@Immutable
data class GsTextStyles(
    val title1: TextStyle,
    val title2: TextStyle,
    val title3: TextStyle,
    val title4: TextStyle,
    val headline1: TextStyle,
    val headline2: TextStyle,
    val subtitle: TextStyle,
    val main: TextStyle,
    val body1: TextStyle,
    val body2: TextStyle,
    val paragraph: TextStyle,
    val button: TextStyle,
    val footnote1: TextStyle,
    val footnote2: TextStyle,
)

private fun readSystemMonetAccent(context: Context?, isDark: Boolean): Color? {
    if (context == null || Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return null
    val resId = if (isDark) {
        android.R.color.system_accent1_200
    } else {
        android.R.color.system_accent1_600
    }
    return runCatching { Color(context.getColor(resId)) }.getOrNull()
}

private fun buildCouiColorScheme(
    isDark: Boolean,
    config: GsThemeConfig,
    context: Context?,
): CouiColorScheme {
    val base = if (isDark) CouiPresets.Dark else CouiPresets.Light
    val customAccent = when (resolveGsAccentSource(config)) {
        GsAccentSource.Element -> resolveGsElementAccentColor(config, isDark)
        GsAccentSource.Monet -> readSystemMonetAccent(context, isDark)
        GsAccentSource.Native -> null
    } ?: return base

    val controlAccent = if (isDark) {
        lerp(customAccent, Color.Black, 0.16f)
    } else {
        customAccent
    }
    val accentOnSurface = if (isDark) {
        lerp(customAccent, Color.White, 0.18f)
    } else {
        customAccent
    }
    return base.copy(
        accent = customAccent,
        accentOnSurface = accentOnSurface,
        checkboxAccent = controlAccent,
        menuCheckboxAccent = accentOnSurface,
        controlAccentOverride = controlAccent,
    )
}

private fun buildGsColorScheme(
    isDark: Boolean,
    coui: CouiColorScheme,
): GsColorScheme {
    val primary = coui.accent
    val onPrimary = coui.onAccent
    val primaryContainer = if (isDark) {
        lerp(coui.surface, primary, 0.24f)
    } else {
        lerp(Color.White, primary, 0.14f)
    }
    val onPrimaryContainer = if (isDark) {
        lerp(primary, Color.White, 0.65f)
    } else {
        lerp(primary, Color.Black, 0.42f)
    }
    val surface = coui.background
    val surfaceContainer = if (isDark) Color(0xFF1C1D20) else Color.White
    val surfaceContainerHigh = if (isDark) Color(0xFF282A2F) else Color(0xFFF3F4F6)
    val surfaceContainerHighest = if (isDark) Color(0xFF34373E) else Color(0xFFE7E9EE)
    val onSurface = coui.onSurface
    val onSurfaceVariant = coui.onSurfaceVariant
    val secondaryContainer = surfaceContainerHigh
    val tertiaryContainer = if (isDark) Color(0xFF233245) else Color(0xFFE8F1FD)
    val onTertiaryContainer = if (isDark) Color(0xFFC9E0FF) else Color(0xFF144B8A)
    val error = if (isDark) Color(0xFFFF6B6B) else Color(0xFFD93025)
    val onError = Color.White
    val errorContainer = if (isDark) Color(0xFF4B1E1E) else Color(0xFFFDE8E7)
    val onErrorContainer = if (isDark) Color(0xFFFFDAD6) else Color(0xFF8C1D18)
    val outline = if (isDark) Color(0xFF3E424B) else Color(0xFFD5DAE2)
    val dividerLine = if (isDark) Color(0xFF2E3138) else Color(0xFFE6E9EF)

    return GsColorScheme(
        primary = primary,
        onPrimary = onPrimary,
        primaryContainer = primaryContainer,
        onPrimaryContainer = onPrimaryContainer,
        secondary = onSurfaceVariant,
        secondaryContainer = secondaryContainer,
        tertiaryContainer = tertiaryContainer,
        onTertiaryContainer = onTertiaryContainer,
        background = coui.background,
        onBackground = onSurface,
        onBackgroundVariant = onSurfaceVariant,
        surface = surface,
        onSurface = onSurface,
        surfaceVariant = surfaceContainerHigh,
        onSurfaceSecondary = onSurfaceVariant,
        onSurfaceVariantSummary = onSurfaceVariant,
        onSurfaceVariantActions = onSurfaceVariant,
        surfaceContainer = surfaceContainer,
        onSurfaceContainer = onSurface,
        onSurfaceContainerVariant = onSurfaceVariant,
        surfaceContainerHigh = surfaceContainerHigh,
        onSurfaceContainerHigh = onSurface,
        surfaceContainerHighest = surfaceContainerHighest,
        onSurfaceContainerHighest = onSurface,
        outline = outline,
        dividerLine = dividerLine,
        error = error,
        onError = onError,
        errorContainer = errorContainer,
        onErrorContainer = onErrorContainer,
    )
}

private fun gsStyle(
    sizeSp: Float,
    lineHeightSp: Float,
    family: FontFamily,
    weight: FontWeight,
    baseWeight: Int,
): TextStyle = TextStyle(
    fontFamily = family,
    fontWeight = GsFontManager.shiftedWeight(weight, baseWeight),
    fontSize = sizeSp.sp,
    lineHeight = lineHeightSp.sp,
    platformStyle = PlatformTextStyle(includeFontPadding = false),
)

private fun buildGsTextStyles(pack: GsFontPack): GsTextStyles {
    val w = pack.baseWeight
    return GsTextStyles(
        title1 = gsStyle(30f, 38f, pack.semiBold, FontWeight.SemiBold, w),
        title2 = gsStyle(24f, 32f, pack.semiBold, FontWeight.SemiBold, w),
        title3 = gsStyle(20f, 26f, pack.semiBold, FontWeight.SemiBold, w),
        title4 = gsStyle(18f, 24f, pack.medium, FontWeight.Medium, w),
        headline1 = gsStyle(17f, 23f, pack.semiBold, FontWeight.SemiBold, w),
        headline2 = gsStyle(16f, 22f, pack.medium, FontWeight.Medium, w),
        subtitle = gsStyle(15f, 21f, pack.medium, FontWeight.Medium, w),
        main = gsStyle(15.5f, 22f, pack.regular, FontWeight.Normal, w),
        body1 = gsStyle(15f, 22f, pack.regular, FontWeight.Normal, w),
        body2 = gsStyle(13.5f, 19.5f, pack.regular, FontWeight.Normal, w),
        paragraph = gsStyle(14.5f, 22f, pack.regular, FontWeight.Normal, w),
        button = gsStyle(15f, 20f, pack.medium, FontWeight.Medium, w),
        footnote1 = gsStyle(12.5f, 17f, pack.regular, FontWeight.Normal, w),
        footnote2 = gsStyle(11f, 15f, pack.regular, FontWeight.Normal, w),
    )
}

private fun buildCouiTypography(pack: GsFontPack): CouiTypography {
    val w = pack.baseWeight
    return CouiTypography(
        body = TextStyle(
            fontFamily = pack.regular,
            fontSize = 15.5.sp,
            fontWeight = GsFontManager.shiftedWeight(FontWeight.Normal, w),
            platformStyle = PlatformTextStyle(includeFontPadding = true),
        ),
        label = TextStyle(
            fontFamily = pack.regular,
            fontSize = 12.sp,
            fontWeight = GsFontManager.shiftedWeight(FontWeight.Normal, w),
            lineHeight = 16.sp,
            letterSpacing = 0.4.sp,
            platformStyle = PlatformTextStyle(includeFontPadding = true),
        ),
        menuItem = TextStyle(
            fontFamily = pack.medium,
            fontSize = 14.sp,
            fontWeight = GsFontManager.shiftedWeight(FontWeight.Medium, w),
            lineHeight = 20.sp,
            letterSpacing = 0.1.sp,
            platformStyle = PlatformTextStyle(includeFontPadding = true),
        ),
        chipLabelFontFamily = pack.medium,
        dialogTitleFontFamily = pack.semiBold,
        dialogMessageFontFamily = pack.regular,
        dialogButtonFontFamily = pack.medium,
        dialogInputFontFamily = pack.regular,
        dialogCounterFontFamily = pack.regular,
    )
}

private val DefaultFontPack = GsFontPack(
    regular = FontFamily.Default,
    medium = FontFamily.Default,
    semiBold = FontFamily.Default,
    bold = FontFamily.Default,
    baseWeight = 400,
)

val LocalGsColors = staticCompositionLocalOf { LightGsColors }
val LocalGsColorScheme = staticCompositionLocalOf { buildGsColorScheme(false, CouiPresets.Light) }
val LocalGsTextStyles = staticCompositionLocalOf { buildGsTextStyles(DefaultFontPack) }
val LocalGsShapes = staticCompositionLocalOf { GsShapes() }
val LocalGsSpacing = staticCompositionLocalOf { GsSpacing() }
val LocalGsTypography = staticCompositionLocalOf<GsTypography> {
    error("GsTypography is provided by GsTheme()")
}
val LocalGsEffects = staticCompositionLocalOf {
    GsEffects(blurEnabled = false, animationsEnabled = true)
}
val LocalGsIsDark = staticCompositionLocalOf { false }
val LocalGsFontPack = staticCompositionLocalOf { DefaultFontPack }

@Composable
fun GsTheme(
    config: GsThemeConfig = GsThemeConfig(),
    content: @Composable () -> Unit,
) {
    val isDark = config.isDark()
    val isPreview = LocalInspectionMode.current
    val context = if (isPreview) null else LocalContext.current
    val fontRevision by GsFontManager.loadedRevision.collectAsState()

    val fontPack = remember(config.fontPreset, config.fontWeight, fontRevision, isPreview) {
        GsFontManager.resolveFontPack(
            context = context,
            preset = config.fontPreset,
            baseWeight = config.fontWeight,
            revision = fontRevision,
        )
    }
    val couiColorScheme = remember(isDark, config.monet, config.accentElement, context) {
        buildCouiColorScheme(isDark = isDark, config = config, context = context)
    }
    val couiTypography = remember(fontPack) { buildCouiTypography(fontPack) }
    val gsColorScheme = remember(isDark, couiColorScheme) {
        buildGsColorScheme(isDark = isDark, coui = couiColorScheme)
    }
    val gsTextStyles = remember(fontPack) { buildGsTextStyles(fontPack) }
    val gsColors = if (isDark) DarkGsColors else LightGsColors

    val typography = remember(gsTextStyles, fontPack) {
        GsTypography(
            numberDisplay = gsTextStyles.title2.copy(
                fontFeatureSettings = "tnum",
                fontFamily = fontPack.semiBold,
                fontWeight = GsFontManager.shiftedWeight(FontWeight.SemiBold, fontPack.baseWeight),
            ),
            numberTitle = gsTextStyles.title4.copy(
                fontFeatureSettings = "tnum",
                fontFamily = fontPack.semiBold,
                fontWeight = GsFontManager.shiftedWeight(FontWeight.SemiBold, fontPack.baseWeight),
            ),
            numberBody = gsTextStyles.body1.copy(
                fontFeatureSettings = "tnum",
                fontFamily = fontPack.regular,
            ),
            numberCaption = gsTextStyles.footnote1.copy(
                fontFeatureSettings = "tnum",
                fontFamily = fontPack.regular,
            ),
            badge = gsTextStyles.footnote2.copy(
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
            contourGlowEnabled = blurEnabled,
        )
    }
    val materialTint = if (resolveGsAccentSource(config) != GsAccentSource.Native) {
        couiColorScheme.accent
    } else {
        Color.Transparent
    }

    CouiTheme(
        darkTheme = isDark,
        colorScheme = couiColorScheme,
        typography = couiTypography,
        materialTint = materialTint,
    ) {
        CompositionLocalProvider(
            LocalCouiTextStyle provides couiTypography.body,
            LocalCouiContourGlowEnabled provides effects.contourGlowEnabled,
            LocalGsColors provides gsColors,
            LocalGsColorScheme provides gsColorScheme,
            LocalGsTextStyles provides gsTextStyles,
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
    val colorScheme: GsColorScheme
        @Composable @ReadOnlyComposable get() = LocalGsColorScheme.current
    val textStyles: GsTextStyles
        @Composable @ReadOnlyComposable get() = LocalGsTextStyles.current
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
