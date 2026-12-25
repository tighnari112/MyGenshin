package com.mygenshin.core.genui.canvas

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import com.mygenshin.core.designsystem.theme.GsTheme
import com.mygenshin.core.model.ElementType
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import top.yukonga.miuix.kmp.theme.MiuixTheme
import kotlin.math.max

/**
 * Non-composable color/brush resolver captured from the active Miuix + Gs design-system palettes.
 * Canvas DrawScope code uses semantic tokens only; no raw color literals live in feature/genui code.
 */
@Immutable
class GenUiCanvasPalette internal constructor(
    private val tokens: Map<String, Color>,
    private val fallback: Color,
) {
    fun resolve(token: String?, alpha: Float = 1f): Color {
        val key = normalizeToken(token)
        val base = tokens[key] ?: fallback
        val a = if (alpha.isFinite()) alpha.coerceIn(0f, 1f) else 1f
        return base.copy(alpha = base.alpha * a)
    }

    fun resolveBrush(gradientObj: JsonObject?, size: Size): Brush? {
        if (gradientObj == null) return null
        val type = (gradientObj["type"] as? JsonPrimitive)?.contentOrNull?.lowercase()?.trim() ?: "linear"
        val stopsArray = gradientObj["stops"] as? JsonArray ?: return null
        val stops = stopsArray.mapNotNull { el ->
            val obj = el as? JsonObject ?: return@mapNotNull null
            val colorToken = (obj["color"] as? JsonPrimitive)?.contentOrNull?.trim()
            if (colorToken.isNullOrEmpty() || colorToken.equals("none", ignoreCase = true)) {
                return@mapNotNull null
            }
            val offset = ((obj["offset"] as? JsonPrimitive)?.doubleOrNull ?: 0.0)
                .toFloat().coerceIn(0f, 1f)
            val alpha = ((obj["alpha"] as? JsonPrimitive)?.doubleOrNull ?: 1.0)
                .toFloat().coerceIn(0f, 1f)
            offset to resolve(colorToken, alpha)
        }
        if (stops.isEmpty()) return null
        val ordered = if (stops.zipWithNext().any { it.first.first > it.second.first }) {
            stops.sortedBy { it.first }
        } else {
            stops
        }
        val offsets = ordered.map { it.first }.toTypedArray()
        val colors = ordered.map { it.second }.toTypedArray()

        if (type == "radial") {
            val centerX = fraction(gradientObj, "centerX", 0.5f) * size.width
            val centerY = fraction(gradientObj, "centerY", 0.5f) * size.height
            val maxDim = max(size.width, size.height).coerceAtLeast(1f)
            val radius = (fraction(gradientObj, "radius", 0.5f) * maxDim).coerceAtLeast(0.5f)
            val radialColors = if (colors.size == 1) arrayOf(colors[0], colors[0]) else colors
            val radialOffsets = if (offsets.size == 1) arrayOf(0f, 1f) else offsets
            return Brush.radialGradient(
                colorStops = radialOffsets.zip(radialColors).toTypedArray(),
                center = Offset(centerX, centerY),
                radius = radius,
            )
        }

        val x1 = fraction(gradientObj, "x1", 0f) * size.width
        val y1 = fraction(gradientObj, "y1", 0f) * size.height
        val x2 = fraction(gradientObj, "x2", 1f) * size.width
        val y2 = fraction(gradientObj, "y2", 1f) * size.height
        val linearColors = if (colors.size == 1) arrayOf(colors[0], colors[0]) else colors
        val linearOffsets = if (offsets.size == 1) arrayOf(0f, 1f) else offsets
        return Brush.linearGradient(
            colorStops = linearOffsets.zip(linearColors).toTypedArray(),
            start = Offset(x1, y1),
            end = Offset(x2, y2),
        )
    }

    private fun fraction(obj: JsonObject, key: String, default: Float): Float =
        (obj[key] as? JsonPrimitive)?.doubleOrNull?.toFloat()?.takeIf { it.isFinite() } ?: default

    private fun normalizeToken(token: String?): String {
        if (token == null) return "onsurface"
        return token.trim().lowercase()
            .replace("-", "")
            .replace("_", "")
    }
}

@Composable
fun rememberCanvasPalette(): GenUiCanvasPalette {
    val colorScheme = MiuixTheme.colorScheme
    val gsColors = GsTheme.colors
    return remember(colorScheme, gsColors) {
        val tokens = linkedMapOf<String, Color>(
            // Miuix theme tokens
            "primary" to colorScheme.primary,
            "onprimary" to colorScheme.onPrimary,
            "primarycontainer" to colorScheme.primaryContainer,
            "onprimarycontainer" to colorScheme.onPrimaryContainer,
            "secondary" to colorScheme.secondary,
            "secondarycontainer" to colorScheme.secondaryContainer,
            "tertiarycontainer" to colorScheme.tertiaryContainer,
            "ontertiarycontainer" to colorScheme.onTertiaryContainer,
            "background" to colorScheme.background,
            "onbackground" to colorScheme.onBackground,
            "onbackgroundvariant" to colorScheme.onBackgroundVariant,
            "surface" to colorScheme.surface,
            "onsurface" to colorScheme.onSurface,
            "surfacevariant" to colorScheme.surfaceVariant,
            "onsurfacesecondary" to colorScheme.onSurfaceSecondary,
            "onsurfacevariant" to colorScheme.onSurfaceVariantSummary,
            "onsurfacevariantsummary" to colorScheme.onSurfaceVariantSummary,
            "onsurfacevariantactions" to colorScheme.onSurfaceVariantActions,
            "surfacecontainer" to colorScheme.surfaceContainer,
            "onsurfacecontainer" to colorScheme.onSurfaceContainer,
            "onsurfacecontainervariant" to colorScheme.onSurfaceContainerVariant,
            "surfacecontainerhigh" to colorScheme.surfaceContainerHigh,
            "onsurfacecontainerhigh" to colorScheme.onSurfaceContainerHigh,
            "surfacecontainerhighest" to colorScheme.surfaceContainerHighest,
            "onsurfacecontainerhighest" to colorScheme.onSurfaceContainerHighest,
            "outline" to colorScheme.outline,
            "dividerline" to colorScheme.dividerLine,
            "error" to colorScheme.error,
            "onerror" to colorScheme.onError,
            "errorcontainer" to colorScheme.errorContainer,
            "onerrorcontainer" to colorScheme.onErrorContainer,
        )
        val elements = listOf(
            "pyro" to ElementType.PYRO,
            "hydro" to ElementType.HYDRO,
            "anemo" to ElementType.ANEMO,
            "electro" to ElementType.ELECTRO,
            "dendro" to ElementType.DENDRO,
            "cryo" to ElementType.CRYO,
            "geo" to ElementType.GEO,
        )
        elements.forEach { (name, type) ->
            val element = gsColors.element(type)
            tokens["element.$name"] = element.primary
            tokens["element.$name.primary"] = element.primary
            tokens["element.$name.container"] = element.container
            tokens["element.$name.oncontainer"] = element.onContainer
        }
        GenUiCanvasPalette(
            tokens = tokens,
            fallback = colorScheme.onSurface,
        )
    }
}
