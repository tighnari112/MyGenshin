package com.mygenshin.core.genui.canvas

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import com.itos.coui.icon.Icon
import com.mygenshin.core.designsystem.icon.GsIcons
import com.mygenshin.core.designsystem.theme.GsTheme
import com.mygenshin.core.designsystem.theme.gsBackground
import com.mygenshin.core.designsystem.theme.gsBorder
import com.mygenshin.core.designsystem.theme.gsClip
import com.mygenshin.core.genui.protocol.JsonPointer
import com.mygenshin.core.genui.state.DynamicValueEvaluator
import com.mygenshin.core.model.GenUiBudgetConfig
import com.mygenshin.core.model.GenUiComponentNode
import com.mygenshin.core.ui.GsIconButton
import com.mygenshin.core.ui.GsText
import com.mygenshin.core.ui.GsTextButton
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.put

// ---------------------------------------------------------------------------
// Public scene / geometry model (pure Kotlin, unit-testable)
// ---------------------------------------------------------------------------

data class CanvasViewport(
    val width: Float = 320f,
    val height: Float = 180f,
)

data class CanvasRect(
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float,
    val rx: Float = 0f,
    val ry: Float = rx,
) {
    val width: Float get() = right - left
    val height: Float get() = bottom - top
    val centerX: Float get() = (left + right) / 2f
    val centerY: Float get() = (top + bottom) / 2f

    fun expanded(by: Float): CanvasRect = CanvasRect(
        left = left - by,
        top = top - by,
        right = right + by,
        bottom = bottom + by,
    )
}

data class CanvasTransform(
    val translateX: Float = 0f,
    val translateY: Float = 0f,
    val rotateDeg: Float = 0f,
    val scaleX: Float = 1f,
    val scaleY: Float = 1f,
) {
    val isIdentity: Boolean
        get() = translateX == 0f && translateY == 0f && rotateDeg == 0f &&
            scaleX == 1f && scaleY == 1f
}

internal data class Affine2D(
    val a: Float,
    val b: Float,
    val c: Float,
    val d: Float,
    val tx: Float,
    val ty: Float,
) {
    fun transform(x: Float, y: Float): Offset = Offset(a * x + c * y + tx, b * x + d * y + ty)

    fun times(inner: Affine2D): Affine2D = Affine2D(
        a = a * inner.a + c * inner.b,
        b = b * inner.a + d * inner.b,
        c = a * inner.c + c * inner.d,
        d = b * inner.c + d * inner.d,
        tx = a * inner.tx + c * inner.ty + tx,
        ty = b * inner.tx + d * inner.ty + ty,
    )

    companion object {
        val Identity = Affine2D(1f, 0f, 0f, 1f, 0f, 0f)
    }
}

private fun CanvasTransform.toAffine(): Affine2D {
    val rad = Math.toRadians(rotateDeg.toDouble())
    val cosR = cos(rad).toFloat()
    val sinR = sin(rad).toFloat()
    return Affine2D(
        a = cosR * scaleX,
        b = sinR * scaleX,
        c = -sinR * scaleY,
        d = cosR * scaleY,
        tx = translateX,
        ty = translateY,
    )
}

data class CanvasStyle(
    val fill: String? = null,
    val stroke: String? = null,
    val strokeWidth: Float = 1.5f,
    val alpha: Float = 1f,
    val gradient: JsonObject? = null,
    val dash: List<Float> = emptyList(),
)

data class CanvasInteraction(
    val hitId: String? = null,
    val tooltip: String? = null,
    val actionName: String? = null,
    val actionContext: JsonObject = buildJsonObject {},
    val hitSlopDp: Float = 12f,
)

enum class CanvasTextAlign { Left, Center, Right }

sealed interface CanvasPrimitive {
    val interaction: CanvasInteraction?
}

data class CanvasPathPrimitive(
    val commands: List<SvgPathCmd>,
    val style: CanvasStyle,
    override val interaction: CanvasInteraction? = null,
) : CanvasPrimitive

data class CanvasLinePrimitive(
    val x1: Float,
    val y1: Float,
    val x2: Float,
    val y2: Float,
    val style: CanvasStyle,
    override val interaction: CanvasInteraction? = null,
) : CanvasPrimitive

data class CanvasRectPrimitive(
    val x: Float,
    val y: Float,
    val width: Float,
    val height: Float,
    val rx: Float,
    val ry: Float,
    val rounded: Boolean,
    val style: CanvasStyle,
    override val interaction: CanvasInteraction? = null,
) : CanvasPrimitive

data class CanvasCirclePrimitive(
    val cx: Float,
    val cy: Float,
    val radius: Float,
    val style: CanvasStyle,
    override val interaction: CanvasInteraction? = null,
) : CanvasPrimitive

data class CanvasArcPrimitive(
    val x: Float,
    val y: Float,
    val width: Float,
    val height: Float,
    val startAngle: Float,
    val sweepAngle: Float,
    val useCenter: Boolean,
    val style: CanvasStyle,
    override val interaction: CanvasInteraction? = null,
) : CanvasPrimitive

data class CanvasPolygonPrimitive(
    val points: List<Offset>,
    val style: CanvasStyle,
    override val interaction: CanvasInteraction? = null,
) : CanvasPrimitive

data class CanvasTextPrimitive(
    val x: Float,
    val y: Float,
    val text: String,
    val sizeSp: Float,
    val colorToken: String,
    val align: CanvasTextAlign,
    val fontWeight: FontWeight,
    val alpha: Float,
    override val interaction: CanvasInteraction? = null,
    val legendColor: String? = null,
) : CanvasPrimitive

sealed interface CanvasNode
data class CanvasDrawNode(val primitive: CanvasPrimitive) : CanvasNode
data class CanvasGroupNode(
    val transform: CanvasTransform,
    val clip: CanvasRect?,
    val children: List<CanvasNode>,
) : CanvasNode

sealed interface CanvasHitShape
data class CanvasCircleHit(val cx: Float, val cy: Float, val radius: Float) : CanvasHitShape
data class CanvasRectHit(val rect: CanvasRect) : CanvasHitShape

data class CanvasHitTarget(
    val shape: CanvasHitShape,
    val hitId: String? = null,
    val tooltip: String? = null,
    val actionName: String? = null,
    val actionContext: JsonObject = buildJsonObject {},
    val hitSlopDp: Float = 12f,
)

data class CanvasScene(
    val roots: List<CanvasNode>,
    val primitiveCount: Int,
    val truncatedPrimitives: Boolean,
    val truncatedPathCommands: Boolean,
    val hitTargets: List<CanvasHitTarget>,
)

// ---------------------------------------------------------------------------
// Pure hit-testing helpers
// ---------------------------------------------------------------------------

fun hitTestCircle(
    x: Float,
    y: Float,
    cx: Float,
    cy: Float,
    radius: Float,
    slop: Float = 0f,
): Boolean {
    if (radius < 0f) return false
    val r = radius + slop.coerceAtLeast(0f)
    val dx = x - cx
    val dy = y - cy
    return dx * dx + dy * dy <= r * r
}

fun hitTestRect(
    x: Float,
    y: Float,
    left: Float,
    top: Float,
    right: Float,
    bottom: Float,
    slop: Float = 0f,
): Boolean {
    val pad = slop.coerceAtLeast(0f)
    return x >= left - pad && x <= right + pad && y >= top - pad && y <= bottom + pad
}

fun hitTestRect(x: Float, y: Float, rect: CanvasRect, slop: Float = 0f): Boolean =
    hitTestRect(x, y, rect.left, rect.top, rect.right, rect.bottom, slop)

fun hitTestTarget(
    target: CanvasHitTarget,
    x: Float,
    y: Float,
    slop: Float = 0f,
): Boolean = when (val shape = target.shape) {
    is CanvasCircleHit -> hitTestCircle(x, y, shape.cx, shape.cy, shape.radius, slop)
    is CanvasRectHit -> hitTestRect(x, y, shape.rect, slop)
}

/**
 * Returns the top-most (last drawn) hit target containing the point.
 * [slopScale] converts each target's `hitSlopDp` into viewport coordinates.
 */
fun findHitTarget(
    targets: List<CanvasHitTarget>,
    x: Float,
    y: Float,
    slopScale: Float = 1f,
): CanvasHitTarget? {
    for (i in targets.indices.reversed()) {
        val target = targets[i]
        val slop = target.hitSlopDp * slopScale
        if (hitTestTarget(target, x, y, slop)) return target
    }
    return null
}

// ---------------------------------------------------------------------------
// Pure scene expansion (DynamicValue resolution, forEach, budgets)
// ---------------------------------------------------------------------------

fun parseCanvasViewport(props: JsonObject): CanvasViewport {
    val viewportObj = props["viewport"] as? JsonObject
    val rawW = (viewportObj?.get("width") as? JsonPrimitive)?.doubleOrNull?.toFloat() ?: 320f
    val rawH = (viewportObj?.get("height") as? JsonPrimitive)?.doubleOrNull?.toFloat() ?: 180f
    return CanvasViewport(
        width = rawW.takeIf { it.isFinite() }?.coerceIn(16f, 4096f) ?: 320f,
        height = rawH.takeIf { it.isFinite() }?.coerceIn(16f, 4096f) ?: 180f,
    )
}

private fun parseCoordinateMapper(props: JsonObject, viewport: CanvasViewport): CanvasCoordinateMapper? {
    val mapping = props["coordinateMapping"] as? JsonObject ?: return null
    val domainX = readDoublePair(mapping["domainX"]) ?: return null
    val domainY = readDoublePair(mapping["domainY"]) ?: return null
    val padding = mapping["padding"] as? JsonObject
    fun pad(key: String, default: Float): Float =
        (padding?.get(key) as? JsonPrimitive)?.doubleOrNull?.toFloat()
            ?.takeIf { it.isFinite() }?.coerceIn(0f, 512f) ?: default
    return CanvasCoordinateMapper(
        domainXMin = domainX.first,
        domainXMax = domainX.second,
        domainYMin = domainY.first,
        domainYMax = domainY.second,
        viewportWidth = viewport.width,
        viewportHeight = viewport.height,
        paddingLeft = pad("left", 28f),
        paddingRight = pad("right", 12f),
        paddingTop = pad("top", 12f),
        paddingBottom = pad("bottom", 24f),
    )
}

private fun readDoublePair(el: JsonElement?): Pair<Double, Double>? {
    val arr = el as? JsonArray ?: return null
    if (arr.size < 2) return null
    val a = (arr[0] as? JsonPrimitive)?.doubleOrNull ?: return null
    val b = (arr[1] as? JsonPrimitive)?.doubleOrNull ?: return null
    if (!a.isFinite() || !b.isFinite()) return null
    return a to b
}

private val KNOWN_PRIMITIVE_TYPES = setOf(
    "path", "line", "rect", "roundrect", "circle", "arc", "polygon", "text",
)

fun expandCanvasScene(
    props: JsonObject,
    dataModel: JsonObject,
    scopePrefix: String,
    budget: GenUiBudgetConfig,
    defaultHitSlopDp: Float = 12f,
): CanvasScene {
    val viewport = parseCanvasViewport(props)
    val mapper = parseCoordinateMapper(props, viewport)
    val builder = SceneBuilder(
        dataModel = dataModel,
        budget = budget,
        mapper = mapper,
        defaultHitSlopDp = defaultHitSlopDp,
    )
    val roots = mutableListOf<CanvasNode>()
    val layers = props["layers"] as? JsonArray
    if (layers != null) {
        roots += builder.expandLayers(layers, scopePrefix, Affine2D.Identity, depth = 0)
    }
    return CanvasScene(
        roots = roots,
        primitiveCount = builder.primitiveCount,
        truncatedPrimitives = builder.truncatedPrimitives,
        truncatedPathCommands = builder.truncatedPathCommands,
        hitTargets = builder.hitTargets.toList(),
    )
}

private class SceneBuilder(
    val dataModel: JsonObject,
    val budget: GenUiBudgetConfig,
    val mapper: CanvasCoordinateMapper?,
    val defaultHitSlopDp: Float,
) {
    val hitTargets = mutableListOf<CanvasHitTarget>()
    var primitiveCount = 0
    var truncatedPrimitives = false
    var truncatedPathCommands = false
    private var visitedNodes = 0
    private var forEachIterations = 0
    private val maxVisitedNodes = (budget.maxCanvasPrimitives * 4).coerceAtLeast(1_000)
    private val maxForEachIterations = (budget.maxCanvasPrimitives * 2).coerceAtLeast(512)
    private var stop = false

    fun expandLayers(
        layers: JsonArray,
        scope: String,
        parentAffine: Affine2D,
        depth: Int,
    ): List<CanvasNode> {
        val out = mutableListOf<CanvasNode>()
        if (depth > 16 || stop) return out
        for (el in layers) {
            if (stop) break
            if (++visitedNodes > maxVisitedNodes) {
                truncatedPrimitives = true
                stop = true
                break
            }
            val obj = el as? JsonObject ?: continue
            val type = (obj["type"] as? JsonPrimitive)?.contentOrNull?.trim()?.lowercase() ?: continue
            if (type == "group") {
                val transform = parseTransform(obj, scope)
                val groupAffine = parentAffine.times(transform.toAffine())
                val clip = parseClipRect(obj, scope)
                val childLayers = obj["layers"] as? JsonArray ?: JsonArray(emptyList())
                val forEach = obj["forEach"] as? JsonObject
                if (forEach != null) {
                    val rawPath = resolveOptionalString(forEach["path"], scope)
                    if (!rawPath.isNullOrBlank()) {
                        val resolved = JsonPointer.resolvePath(rawPath, scope)
                        val arr = JsonPointer.get(dataModel, resolved) as? JsonArray
                        if (arr != null) {
                            for (i in 0 until arr.size) {
                                if (stop) break
                                if (++forEachIterations > maxForEachIterations) {
                                    truncatedPrimitives = true
                                    stop = true
                                    break
                                }
                                val childScope = "$resolved/$i"
                                val children = expandLayers(childLayers, childScope, groupAffine, depth + 1)
                                if (children.isNotEmpty()) {
                                    out += CanvasGroupNode(transform, clip, children)
                                }
                            }
                        }
                    }
                } else {
                    val children = expandLayers(childLayers, scope, groupAffine, depth + 1)
                    if (children.isNotEmpty()) {
                        out += CanvasGroupNode(transform, clip, children)
                    }
                }
                continue
            }
            if (type !in KNOWN_PRIMITIVE_TYPES) continue
            if (primitiveCount >= budget.maxCanvasPrimitives) {
                truncatedPrimitives = true
                stop = true
                break
            }
            val primitive = buildPrimitive(type, obj, scope) ?: continue
            primitiveCount++
            out += CanvasDrawNode(primitive)
            collectHitTarget(primitive, parentAffine)
        }
        out.layoutChartRows()
        return out
    }

    private fun buildPrimitive(type: String, obj: JsonObject, scope: String): CanvasPrimitive? {
        val interaction = parseInteraction(obj, scope)
        return when (type) {
            "path" -> {
                val d = DynamicValueEvaluator.resolveString(obj["d"], dataModel, scope)
                val parsed = SvgPathParser.parseCommands(d, budget.maxCanvasPathCommands)
                if (parsed.truncated) truncatedPathCommands = true
                if (parsed.commands.isEmpty()) return null
                val style = resolveStyle(obj, scope, defaultFill = null, defaultStroke = "onSurface")
                CanvasPathPrimitive(parsed.commands, style, interaction)
            }
            "line" -> {
                val x1 = resolveX(obj, "dx1", "x1", scope, 0f)
                val y1 = resolveY(obj, "dy1", "y1", scope, 0f)
                val x2 = resolveX(obj, "dx2", "x2", scope, 0f)
                val y2 = resolveY(obj, "dy2", "y2", scope, 0f)
                val style = resolveStyle(obj, scope, defaultFill = null, defaultStroke = "onSurface")
                CanvasLinePrimitive(x1, y1, x2, y2, style, interaction)
            }
            "rect", "roundrect" -> {
                val x = resolveX(obj, "dx", "x", scope, 0f)
                val y = resolveY(obj, "dy", "y", scope, 0f)
                val w = dynDouble(obj["width"], scope)?.toFloat()?.takeIf { it.isFinite() }?.coerceAtLeast(0f) ?: 0f
                val h = dynDouble(obj["height"], scope)?.toFloat()?.takeIf { it.isFinite() }?.coerceAtLeast(0f) ?: 0f
                if (w <= 0f || h <= 0f) return null
                val (clampedRx, clampedRy) = cornerRadii(obj, scope, w, h)
                val rounded = type == "roundrect" || clampedRx > 0f || clampedRy > 0f
                val style = resolveStyle(obj, scope, defaultFill = "primary", defaultStroke = null)
                CanvasRectPrimitive(x, y, w, h, clampedRx, clampedRy, rounded, style, interaction)
            }
            "circle" -> {
                val cx = resolveX(obj, "dx", "cx", scope, 0f)
                val cy = resolveY(obj, "dy", "cy", scope, 0f)
                val r = dynDouble(obj["r"], scope)?.toFloat()?.takeIf { it.isFinite() }?.coerceAtLeast(0f) ?: 0f
                if (r <= 0f) return null
                val style = resolveStyle(obj, scope, defaultFill = "primary", defaultStroke = null)
                CanvasCirclePrimitive(cx, cy, r, style, interaction)
            }
            "arc" -> {
                val x = resolveX(obj, "dx", "x", scope, 0f)
                val y = resolveY(obj, "dy", "y", scope, 0f)
                val w = dynDouble(obj["width"], scope)?.toFloat()?.takeIf { it.isFinite() }?.coerceAtLeast(0f) ?: 0f
                val h = dynDouble(obj["height"], scope)?.toFloat()?.takeIf { it.isFinite() }?.coerceAtLeast(0f) ?: 0f
                if (w <= 0f || h <= 0f) return null
                val startAngle = dynDouble(obj["startAngle"], scope)?.toFloat()?.takeIf { it.isFinite() } ?: 0f
                val sweepAngle = dynDouble(obj["sweepAngle"], scope)?.toFloat()?.takeIf { it.isFinite() } ?: 360f
                val useCenter = DynamicValueEvaluator.resolveBoolean(obj["useCenter"], dataModel, scope)
                val style = resolveStyle(obj, scope, defaultFill = "primary", defaultStroke = null)
                CanvasArcPrimitive(x, y, w, h, startAngle, sweepAngle, useCenter, style, interaction)
            }
            "polygon" -> {
                val resolvedEl = DynamicValueEvaluator.resolveElement(obj["points"], dataModel, scope)
                val arr = resolvedEl as? JsonArray ?: return null
                val points = arr.mapNotNull { item ->
                    val pair = item as? JsonArray ?: return@mapNotNull null
                    if (pair.size < 2) return@mapNotNull null
                    val px = (DynamicValueEvaluator.resolveElement(pair[0], dataModel, scope) as? JsonPrimitive)?.doubleOrNull
                    val py = (DynamicValueEvaluator.resolveElement(pair[1], dataModel, scope) as? JsonPrimitive)?.doubleOrNull
                    if (px == null || py == null || !px.isFinite() || !py.isFinite()) {
                        null
                    } else {
                        Offset(px.toFloat(), py.toFloat())
                    }
                }
                if (points.size < 2) return null
                val style = resolveStyle(obj, scope, defaultFill = "primary", defaultStroke = null)
                CanvasPolygonPrimitive(points, style, interaction)
            }
            "text" -> {
                val x = resolveX(obj, "dx", "x", scope, 0f)
                val y = resolveY(obj, "dy", "y", scope, 0f)
                val text = DynamicValueEvaluator.resolveString(obj["text"], dataModel, scope)
                if (text.isEmpty()) return null
                val sizeSp = dynDouble(obj["size"] ?: obj["fontSize"], scope)?.toFloat()?.takeIf { it.isFinite() }
                    ?.coerceIn(4f, 96f) ?: 10.5f
                val colorToken = resolveOptionalToken(obj["color"], scope) ?: "onSurface"
                val align = when (
                    DynamicValueEvaluator.resolveString(obj["align"], dataModel, scope).lowercase()
                ) {
                    "center" -> CanvasTextAlign.Center
                    "right" -> CanvasTextAlign.Right
                    else -> CanvasTextAlign.Left
                }
                val alpha = dynDouble(obj["alpha"] ?: obj["opacity"], scope)?.toFloat()?.takeIf { it.isFinite() }
                    ?.coerceIn(0f, 1f) ?: 1f
                val fontWeight = parseFontWeight(obj["fontWeight"], scope)
                CanvasTextPrimitive(
                    x, y, text, sizeSp, colorToken, align, fontWeight, alpha, interaction,
                    legendColor = resolveOptionalToken(obj["legendColor"], scope),
                )
            }
            else -> null
        }
    }

    private fun resolveStyle(
        obj: JsonObject,
        scope: String,
        defaultFill: String?,
        defaultStroke: String?,
    ): CanvasStyle {
        val colorAlias = resolveOptionalToken(obj["color"], scope)
        val fill = resolveOptionalToken(obj["fill"], scope)
            ?: if (defaultFill != null) colorAlias else null
        val stroke = resolveOptionalToken(obj["stroke"], scope)
            ?: if (defaultFill == null && defaultStroke != null) colorAlias else null
        val gradient = resolveGradient(obj["gradient"], scope)
        val alpha = dynDouble(obj["alpha"] ?: obj["opacity"], scope)?.toFloat()?.takeIf { it.isFinite() }
            ?.coerceIn(0f, 1f) ?: 1f
        val strokeWidth = dynDouble(obj["strokeWidth"], scope)?.toFloat()?.takeIf { it.isFinite() }
            ?.coerceIn(0f, 64f) ?: 1.5f
        val dash = resolveDash(obj["dash"] ?: obj["dashPattern"], scope)
        val effectiveFill = if (fill == null && stroke == null && gradient == null) defaultFill else fill
        val effectiveStroke = if (fill == null && stroke == null && gradient == null) defaultStroke else stroke
        return CanvasStyle(
            fill = effectiveFill,
            stroke = effectiveStroke,
            strokeWidth = strokeWidth,
            alpha = alpha,
            gradient = gradient,
            dash = dash,
        )
    }

    private fun resolveGradient(raw: JsonElement?, scope: String): JsonObject? {
        val el = DynamicValueEvaluator.resolveElement(raw, dataModel, scope) as? JsonObject ?: return null
        val stopsEl = el["stops"] as? JsonArray ?: return null
        val resolvedStops = buildJsonArray {
            stopsEl.forEach { stopEl ->
                val stopObj = stopEl as? JsonObject ?: return@forEach
                val colorEl = DynamicValueEvaluator.resolveElement(stopObj["color"], dataModel, scope)
                val colorStr = (colorEl as? JsonPrimitive)?.contentOrNull?.trim()
                if (colorStr.isNullOrEmpty() || colorStr.equals("none", ignoreCase = true)) {
                    return@forEach
                }
                val offset = (DynamicValueEvaluator.resolveDouble(stopObj["offset"], dataModel, scope) ?: 0.0)
                    .coerceIn(0.0, 1.0)
                val alpha = (DynamicValueEvaluator.resolveDouble(stopObj["alpha"], dataModel, scope) ?: 1.0)
                    .coerceIn(0.0, 1.0)
                add(
                    buildJsonObject {
                        put("offset", JsonPrimitive(offset))
                        put("color", JsonPrimitive(colorStr))
                        put("alpha", JsonPrimitive(alpha))
                    },
                )
            }
        }
        if (resolvedStops.isEmpty()) return null
        val typeStr = (el["type"] as? JsonPrimitive)?.contentOrNull?.lowercase()?.trim() ?: "linear"
        return buildJsonObject {
            put("type", JsonPrimitive(typeStr))
            listOf("x1", "y1", "x2", "y2", "centerX", "centerY", "radius").forEach { key ->
                DynamicValueEvaluator.resolveDouble(el[key], dataModel, scope)?.let { v ->
                    put(key, JsonPrimitive(v))
                }
            }
            put("stops", resolvedStops)
        }
    }

    private fun resolveDash(raw: JsonElement?, scope: String): List<Float> {
        val el = DynamicValueEvaluator.resolveElement(raw, dataModel, scope) ?: return emptyList()
        return when (el) {
            is JsonArray -> el.mapNotNull { item ->
                val v = (DynamicValueEvaluator.resolveElement(item, dataModel, scope) as? JsonPrimitive)
                    ?.doubleOrNull?.toFloat()
                v?.takeIf { it.isFinite() && it > 0f }
            }
            is JsonPrimitive -> el.contentOrNull
                ?.split(',', ' ')
                ?.mapNotNull { it.trim().toFloatOrNull()?.takeIf { v -> v.isFinite() && v > 0f } }
                .orEmpty()
            else -> emptyList()
        }
    }

    private fun parseInteraction(obj: JsonObject, scope: String): CanvasInteraction? {
        val hitId = resolveOptionalString(obj["hitId"], scope)
        val tooltip = if (obj.containsKey("tooltip")) {
            resolveOptionalString(obj["tooltip"], scope)
        } else {
            null
        }
        var actionName: String? = null
        var actionContext: JsonObject = buildJsonObject {}
        val eventObj = (obj["action"] as? JsonObject)?.get("event") as? JsonObject
        if (eventObj != null) {
            actionName = resolveOptionalString(eventObj["name"], scope)
            val rawContext = eventObj["context"]
            if (rawContext != null) {
                val resolvedContext = resolveJsonDeep(rawContext, scope, 0)
                actionContext = resolvedContext as? JsonObject ?: buildJsonObject {}
            }
        }
        if (hitId == null && tooltip == null && actionName == null) return null
        val slop = dynDouble(obj["hitSlopDp"], scope)?.toFloat()?.takeIf { it.isFinite() }
            ?.coerceIn(0f, 64f) ?: defaultHitSlopDp
        return CanvasInteraction(hitId, tooltip, actionName, actionContext, slop)
    }

    private fun resolveJsonDeep(el: JsonElement, scope: String, depth: Int): JsonElement {
        if (depth > 8) return el
        return when (el) {
            is JsonObject -> {
                val path = (el["path"] as? JsonPrimitive)?.contentOrNull
                if (path != null && el.size == 1) {
                    val resolved = DynamicValueEvaluator.resolveElement(el, dataModel, scope, depth)
                    if (resolved != null) resolveJsonDeep(resolved, scope, depth + 1) else JsonNull
                } else {
                    buildJsonObject {
                        el.forEach { (k, v) -> put(k, resolveJsonDeep(v, scope, depth + 1)) }
                    }
                }
            }
            is JsonArray -> buildJsonArray {
                el.forEach { add(resolveJsonDeep(it, scope, depth + 1)) }
            }
            else -> DynamicValueEvaluator.resolveElement(el, dataModel, scope, depth) ?: el
        }
    }

    private fun parseTransform(obj: JsonObject, scope: String): CanvasTransform {
        val t = obj["transform"] as? JsonObject ?: return CanvasTransform()
        return CanvasTransform(
            translateX = dynDouble(t["translateX"], scope)?.toFloat()?.takeIf { it.isFinite() } ?: 0f,
            translateY = dynDouble(t["translateY"], scope)?.toFloat()?.takeIf { it.isFinite() } ?: 0f,
            rotateDeg = dynDouble(t["rotateDeg"], scope)?.toFloat()?.takeIf { it.isFinite() } ?: 0f,
            scaleX = dynDouble(t["scaleX"], scope)?.toFloat()?.takeIf { it.isFinite() } ?: 1f,
            scaleY = dynDouble(t["scaleY"], scope)?.toFloat()?.takeIf { it.isFinite() } ?: 1f,
        )
    }

    private fun cornerRadii(obj: JsonObject, scope: String, width: Float, height: Float): Pair<Float, Float> {
        val rx = dynDouble(obj["rx"] ?: obj["radius"] ?: obj["cornerRadius"] ?: obj["ry"], scope) ?: 0.0
        val ry = dynDouble(obj["ry"], scope) ?: rx
        return rx.toFloat().coerceIn(0f, width / 2) to ry.toFloat().coerceIn(0f, height / 2)
    }

    private fun parseClipRect(obj: JsonObject, scope: String): CanvasRect? {
        val clip = obj["clip"] as? JsonObject ?: return null
        val c = (clip["roundRect"] ?: clip["rect"]) as? JsonObject ?: clip
        val x = dynDouble(c["x"], scope)?.toFloat()?.takeIf { it.isFinite() } ?: return null
        val y = dynDouble(c["y"], scope)?.toFloat()?.takeIf { it.isFinite() } ?: return null
        val w = dynDouble(c["width"], scope)?.toFloat()?.takeIf { it.isFinite() } ?: return null
        val h = dynDouble(c["height"], scope)?.toFloat()?.takeIf { it.isFinite() } ?: return null
        if (w <= 0f || h <= 0f) return null
        val (rx, ry) = cornerRadii(c, scope, w, h)
        return CanvasRect(x, y, x + w, y + h, rx, ry)
    }

    private fun resolveX(
        obj: JsonObject,
        dataKey: String,
        viewKey: String,
        scope: String,
        default: Float,
    ): Float {
        dynDouble(obj[dataKey], scope)?.let { dataX ->
            return mapper?.mapX(dataX) ?: dataX.toFloat()
        }
        return dynDouble(obj[viewKey], scope)?.toFloat()?.takeIf { it.isFinite() } ?: default
    }

    private fun resolveY(
        obj: JsonObject,
        dataKey: String,
        viewKey: String,
        scope: String,
        default: Float,
    ): Float {
        dynDouble(obj[dataKey], scope)?.let { dataY ->
            return mapper?.mapY(dataY) ?: dataY.toFloat()
        }
        return dynDouble(obj[viewKey], scope)?.toFloat()?.takeIf { it.isFinite() } ?: default
    }

    private fun resolveOptionalString(raw: JsonElement?, scope: String): String? {
        val el = DynamicValueEvaluator.resolveElement(raw, dataModel, scope) ?: return null
        val str = when (el) {
            is JsonNull -> null
            is JsonPrimitive -> el.contentOrNull
            else -> el.toString()
        }?.trim()
        return str?.takeIf { it.isNotEmpty() }
    }

    private fun resolveOptionalToken(raw: JsonElement?, scope: String): String? {
        val token = resolveOptionalString(raw, scope) ?: return null
        if (token.equals("none", ignoreCase = true) || token.equals("transparent", ignoreCase = true)) {
            return null
        }
        return token
    }

    private fun parseFontWeight(raw: JsonElement?, scope: String): FontWeight {
        val str = DynamicValueEvaluator.resolveString(raw, dataModel, scope).trim().lowercase()
        if (str.isEmpty()) return FontWeight.Normal
        return when (str) {
            "bold", "700", "800", "900" -> FontWeight.Bold
            "semibold", "600" -> FontWeight.SemiBold
            "medium", "500" -> FontWeight.Medium
            else -> str.toIntOrNull()?.let { w ->
                when {
                    w >= 700 -> FontWeight.Bold
                    w >= 600 -> FontWeight.SemiBold
                    w >= 500 -> FontWeight.Medium
                    else -> FontWeight.Normal
                }
            } ?: FontWeight.Normal
        }
    }

    private fun dynDouble(raw: JsonElement?, scope: String): Double? {
        val v = DynamicValueEvaluator.resolveDouble(raw, dataModel, scope) ?: return null
        return v.takeIf { it.isFinite() }
    }

    private fun collectHitTarget(primitive: CanvasPrimitive, parentAffine: Affine2D) {
        val interaction = primitive.interaction ?: return
        val shape = when (primitive) {
            is CanvasCirclePrimitive -> {
                val center = parentAffine.transform(primitive.cx, primitive.cy)
                val edge = parentAffine.transform(primitive.cx + primitive.radius, primitive.cy)
                val r = sqrt(
                    (edge.x - center.x) * (edge.x - center.x) +
                        (edge.y - center.y) * (edge.y - center.y),
                )
                CanvasCircleHit(center.x, center.y, r)
            }
            is CanvasRectPrimitive -> CanvasRectHit(
                transformRect(CanvasRect(
                    primitive.x,
                    primitive.y,
                    primitive.x + primitive.width,
                    primitive.y + primitive.height,
                ), parentAffine),
            )
            is CanvasArcPrimitive -> CanvasRectHit(
                transformRect(CanvasRect(
                    primitive.x,
                    primitive.y,
                    primitive.x + primitive.width,
                    primitive.y + primitive.height,
                ), parentAffine),
            )
            is CanvasLinePrimitive -> {
                val half = primitive.style.strokeWidth / 2f
                val bounds = CanvasRect(
                    min(primitive.x1, primitive.x2) - half,
                    min(primitive.y1, primitive.y2) - half,
                    max(primitive.x1, primitive.x2) + half,
                    max(primitive.y1, primitive.y2) + half,
                )
                CanvasRectHit(transformRect(bounds, parentAffine))
            }
            is CanvasPolygonPrimitive -> {
                val minX = primitive.points.minOf { it.x }
                val maxX = primitive.points.maxOf { it.x }
                val minY = primitive.points.minOf { it.y }
                val maxY = primitive.points.maxOf { it.y }
                CanvasRectHit(transformRect(CanvasRect(minX, minY, maxX, maxY), parentAffine))
            }
            is CanvasPathPrimitive -> {
                val bounds = pathBounds(primitive.commands) ?: return
                CanvasRectHit(transformRect(bounds, parentAffine))
            }
            is CanvasTextPrimitive -> {
                val width = max(1f, primitive.text.length * primitive.sizeSp * 0.62f)
                val height = max(1f, primitive.sizeSp * 1.35f)
                val left = when (primitive.align) {
                    CanvasTextAlign.Left -> primitive.x
                    CanvasTextAlign.Center -> primitive.x - width / 2f
                    CanvasTextAlign.Right -> primitive.x - width
                }
                val bounds = CanvasRect(
                    left,
                    primitive.y - height / 2f,
                    left + width,
                    primitive.y + height / 2f,
                )
                CanvasRectHit(transformRect(bounds, parentAffine))
            }
        }
        hitTargets += CanvasHitTarget(
            shape = shape,
            hitId = interaction.hitId,
            tooltip = interaction.tooltip,
            actionName = interaction.actionName,
            actionContext = interaction.actionContext,
            hitSlopDp = interaction.hitSlopDp,
        )
    }

    private fun transformRect(rect: CanvasRect, affine: Affine2D): CanvasRect {
        val p1 = affine.transform(rect.left, rect.top)
        val p2 = affine.transform(rect.right, rect.top)
        val p3 = affine.transform(rect.right, rect.bottom)
        val p4 = affine.transform(rect.left, rect.bottom)
        return CanvasRect(
            left = min(min(p1.x, p2.x), min(p3.x, p4.x)),
            top = min(min(p1.y, p2.y), min(p3.y, p4.y)),
            right = max(max(p1.x, p2.x), max(p3.x, p4.x)),
            bottom = max(max(p1.y, p2.y), max(p3.y, p4.y)),
        )
    }

    private fun pathBounds(commands: List<SvgPathCmd>): CanvasRect? {
        if (commands.isEmpty()) return null
        var minX = Float.POSITIVE_INFINITY
        var minY = Float.POSITIVE_INFINITY
        var maxX = Float.NEGATIVE_INFINITY
        var maxY = Float.NEGATIVE_INFINITY
        fun include(x: Float, y: Float) {
            if (x < minX) minX = x
            if (y < minY) minY = y
            if (x > maxX) maxX = x
            if (y > maxY) maxY = y
        }
        for (cmd in commands) {
            when (cmd) {
                is SvgPathCmd.MoveTo -> include(cmd.x, cmd.y)
                is SvgPathCmd.LineTo -> include(cmd.x, cmd.y)
                is SvgPathCmd.CubicTo -> {
                    include(cmd.x1, cmd.y1)
                    include(cmd.x2, cmd.y2)
                    include(cmd.x, cmd.y)
                }
                is SvgPathCmd.QuadTo -> {
                    include(cmd.x1, cmd.y1)
                    include(cmd.x, cmd.y)
                }
                SvgPathCmd.Close -> Unit
            }
        }
        if (!minX.isFinite()) return null
        return CanvasRect(minX, minY, maxX, maxY)
    }
}

// ---------------------------------------------------------------------------
// Public Compose entry point
// ---------------------------------------------------------------------------

@Composable
fun GenUiCanvasView(
    node: GenUiComponentNode,
    dataModel: JsonObject,
    scopePrefix: String,
    budget: GenUiBudgetConfig,
    onTapAction: (actionName: String, context: JsonObject) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colorScheme = GsTheme.colorScheme
    val shapes = GsTheme.shapes
    val palette = rememberCanvasPalette()
    val textMeasurer = rememberTextMeasurer()
    val currentOnTapAction by rememberUpdatedState(onTapAction)
    val props = node.props

    val viewport = remember(props) { parseCanvasViewport(props) }
    val heightDp = remember(props, viewport) {
        val rawHeight = ((props["height"] as? JsonPrimitive)?.doubleOrNull?.toFloat() ?: viewport.height)
            .takeIf { it.isFinite() } ?: 200f
        // Respect viewport height so vertical legends & multi-row bars are never truncated
        val minAspectHeight = (viewport.height * 0.92f).coerceIn(112f, 360f)
        maxOf(rawHeight, minAspectHeight).coerceIn(112f, 440f)
    }
    val panZoomEnabled = remember(props) {
        val panZoom = props["panZoom"] as? JsonObject ?: return@remember false
        (panZoom["enabled"] as? JsonPrimitive)?.booleanOrNull
            ?: (panZoom["enabled"] as? JsonPrimitive)?.content?.equals("true", ignoreCase = true)
            ?: false
    }
    val minScale = remember(props) {
        val panZoom = props["panZoom"] as? JsonObject
        ((panZoom?.get("minScale") as? JsonPrimitive)?.doubleOrNull?.toFloat() ?: 0.5f)
            .takeIf { it.isFinite() }?.coerceIn(0.25f, 2f) ?: 0.5f
    }
    val maxScale = remember(props, minScale) {
        val panZoom = props["panZoom"] as? JsonObject
        val raw = (panZoom?.get("maxScale") as? JsonPrimitive)?.doubleOrNull?.toFloat() ?: 3f
        raw.takeIf { it.isFinite() }?.coerceIn(minScale, 8f) ?: max(minScale, 3f)
    }
    val isLightweightStaticScene = remember(props) {
        val layers = props["layers"] as? JsonArray
        layers != null && layers.size <= 16 && layers.none { (it as? JsonObject)?.containsKey("forEach") == true }
    }
    val initialScene = remember(props, dataModel, scopePrefix, budget.maxCanvasPrimitives, budget.maxCanvasPathCommands, isLightweightStaticScene) {
        if (isLightweightStaticScene) {
            expandCanvasScene(props, dataModel, scopePrefix, budget)
        } else {
            CanvasScene(
                roots = emptyList(),
                hitTargets = emptyList(),
                primitiveCount = 0,
                truncatedPrimitives = false,
                truncatedPathCommands = false,
            )
        }
    }
    val scene by produceState(
        initialValue = initialScene,
        key1 = props,
        key2 = dataModel,
        key3 = scopePrefix,
    ) {
        if (!isLightweightStaticScene) {
            value = withContext(Dispatchers.Default) {
                expandCanvasScene(props, dataModel, scopePrefix, budget)
            }
        } else {
            value = initialScene
        }
    }

    var zoom by remember(node.id) { mutableFloatStateOf(1f) }
    var panOffset by remember(node.id) { mutableStateOf(Offset.Zero) }
    var selectedHit by remember(node.id) { mutableStateOf<CanvasHitTarget?>(null) }

    LaunchedEffect(scene) {
        selectedHit = null
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(heightDp.dp)
            .gsBackground(colorScheme.surfaceContainer, shapes.cardInner)
            .gsBorder(0.75.dp, colorScheme.outline.copy(alpha = 0.45f), shapes.cardInner)
            .gsClip(shapes.cardInner),
    ) {
        Canvas(
            modifier = Modifier
                .matchParentSize()
                .padding(horizontal = 6.dp, vertical = 6.dp)
                .pointerInput(scene, viewport) {
                    detectTapGestures { tap ->
                        val fit = CanvasFit(viewport, size.width.toFloat(), size.height.toFloat())
                        if (fit.scale <= 0f) return@detectTapGestures
                        val centerPx = Offset(size.width / 2f, size.height / 2f)
                        val curZoom = zoom.coerceAtLeast(0.01f)
                        val basePx = Offset(
                            centerPx.x + (tap.x - panOffset.x - centerPx.x) / curZoom,
                            centerPx.y + (tap.y - panOffset.y - centerPx.y) / curZoom,
                        )
                        val point = fit.toViewport(basePx)
                        val hit = findHitTarget(
                            scene.hitTargets, point.x, point.y, slopScale = density / (fit.scale * curZoom),
                        )
                        selectedHit = if (hit?.tooltip != null) hit else null
                        val actionName = hit?.actionName
                        if (!actionName.isNullOrBlank()) {
                            currentOnTapAction(actionName, hit.actionContext)
                        }
                    }
                }
                .pointerInput(panZoomEnabled, minScale, maxScale, viewport) {
                    if (!panZoomEnabled) return@pointerInput
                    detectTransformGestures { centroid, pan, gestureZoom, _ ->
                        val oldZoom = zoom.coerceAtLeast(0.01f)
                        val newZoom = (oldZoom * gestureZoom).coerceIn(minScale, maxScale)
                        val factor = newZoom / oldZoom
                        val center = Offset(size.width / 2f, size.height / 2f)
                        val rel = centroid - center
                        panOffset = panOffset * factor + rel * (1f - factor) + pan
                        zoom = newZoom
                    }
                },
        ) {
            val fit = CanvasFit(viewport, size.width, size.height)
            if (fit.scale <= 0f) return@Canvas
            withTransform({
                if (panOffset != Offset.Zero) translate(panOffset.x, panOffset.y)
                if (zoom != 1f) scale(zoom, zoom, pivot = Offset(size.width / 2f, size.height / 2f))
                translate(fit.origin.x, fit.origin.y)
                scale(fit.scale, fit.scale, pivot = Offset.Zero)
            }) {
                drawCanvasNodes(scene.roots, palette, textMeasurer, viewport, fit.scale)
            }
        }

        val tooltipText = selectedHit?.tooltip
        if (!tooltipText.isNullOrBlank()) {
            Row(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = 8.dp, start = 8.dp, end = 8.dp)
                    .gsBackground(colorScheme.surfaceContainerHighest, shapes.chip)
                    .gsBorder(0.75.dp, colorScheme.outline.copy(alpha = 0.5f), shapes.chip)
                    .padding(start = 10.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                GsText(
                    text = tooltipText,
                    style = GsTheme.textStyles.footnote2,
                    color = colorScheme.onSurface,
                    maxLines = 2,
                )
                GsIconButton(onClick = { selectedHit = null }, modifier = Modifier.size(32.dp)) {
                    Icon(modifier = Modifier.size(16.dp), imageVector = GsIcons.Close, contentDescription = "关闭提示")
                }
            }
        }

        if (panZoomEnabled && (zoom != 1f || panOffset != Offset.Zero)) {
            GsTextButton(
                text = "重置视图",
                onClick = { zoom = 1f; panOffset = Offset.Zero },
                modifier = Modifier.align(Alignment.BottomEnd).padding(8.dp),
            )
        }

        if (scene.truncatedPrimitives || scene.truncatedPathCommands) {
            GsText(
                text = "已按预算截断部分图元",
                style = GsTheme.textStyles.footnote2,
                color = colorScheme.onSurfaceVariantSummary,
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(6.dp)
                    .gsBackground(colorScheme.surfaceContainerHigh, shapes.tag)
                    .padding(horizontal = 6.dp, vertical = 2.dp),
            )
        }
    }
}

// ---------------------------------------------------------------------------
// DrawScope rendering
// ---------------------------------------------------------------------------

private fun DrawScope.drawCanvasNodes(
    nodes: List<CanvasNode>,
    palette: GenUiCanvasPalette,
    textMeasurer: TextMeasurer,
    viewport: CanvasViewport,
    pixelsPerUnit: Float,
) {
    for (node in nodes) {
        when (node) {
            is CanvasDrawNode -> drawCanvasPrimitive(
                primitive = node.primitive,
                palette = palette,
                textMeasurer = textMeasurer,
                viewport = viewport,
                pixelsPerUnit = pixelsPerUnit,
            )
            is CanvasGroupNode -> {
                val t = node.transform
                if (t.isIdentity) {
                    drawGroupContents(node, palette, textMeasurer, viewport, pixelsPerUnit)
                } else {
                    withTransform({
                        if (t.translateX != 0f || t.translateY != 0f) {
                            translate(t.translateX, t.translateY)
                        }
                        if (t.rotateDeg != 0f) rotate(t.rotateDeg, pivot = Offset.Zero)
                        if (t.scaleX != 1f || t.scaleY != 1f) {
                            scale(t.scaleX, t.scaleY, pivot = Offset.Zero)
                        }
                    }) {
                        drawGroupContents(node, palette, textMeasurer, viewport, pixelsPerUnit)
                    }
                }
            }
        }
    }
}

private fun DrawScope.drawGroupContents(
    group: CanvasGroupNode,
    palette: GenUiCanvasPalette,
    textMeasurer: TextMeasurer,
    viewport: CanvasViewport,
    pixelsPerUnit: Float,
) {
    val clip = group.clip
    if (clip != null && clip.rx > 0f && clip.ry > 0f) {
        val path = Path().apply {
            addRoundRect(RoundRect(clip.left, clip.top, clip.right, clip.bottom, CornerRadius(clip.rx, clip.ry)))
        }
        clipPath(path) {
            drawCanvasNodes(group.children, palette, textMeasurer, viewport, pixelsPerUnit)
        }
    } else if (clip != null) {
        clipRect(left = clip.left, top = clip.top, right = clip.right, bottom = clip.bottom) {
            drawCanvasNodes(group.children, palette, textMeasurer, viewport, pixelsPerUnit)
        }
    } else {
        drawCanvasNodes(group.children, palette, textMeasurer, viewport, pixelsPerUnit)
    }
}

private fun DrawScope.drawCanvasPrimitive(
    primitive: CanvasPrimitive,
    palette: GenUiCanvasPalette,
    textMeasurer: TextMeasurer,
    viewport: CanvasViewport,
    pixelsPerUnit: Float,
) {
    val viewportSize = Size(viewport.width, viewport.height)
    when (primitive) {
        is CanvasPathPrimitive -> {
            if (primitive.commands.isEmpty()) return
            val path = SvgPathParser.toComposePath(
                SvgPathParseResult(primitive.commands, primitive.commands.size, false),
            )
            drawStyledPath(path, primitive.style, palette, viewportSize)
        }
        is CanvasLinePrimitive -> {
            val style = primitive.style
            if (style.alpha <= 0f || style.strokeWidth <= 0f) return
            val color = palette.resolve(style.stroke ?: style.fill ?: "onSurface", style.alpha)
            drawLine(
                color = color,
                start = Offset(primitive.x1, primitive.y1),
                end = Offset(primitive.x2, primitive.y2),
                strokeWidth = style.strokeWidth,
                cap = StrokeCap.Round,
                pathEffect = dashEffect(style.dash),
            )
        }
        is CanvasRectPrimitive -> {
            val style = primitive.style
            if (style.alpha <= 0f) return
            val topLeft = Offset(primitive.x, primitive.y)
            val rectSize = Size(primitive.width, primitive.height)
            val corner = CornerRadius(primitive.rx, primitive.ry)
            val fillBrush = style.gradient?.let { palette.resolveBrush(it, viewportSize) }
            val fillColor = style.fill?.let { palette.resolve(it, style.alpha) }
            val strokeColor = style.stroke?.let { palette.resolve(it, style.alpha) }
            val stroke = if (strokeColor != null && style.strokeWidth > 0f) {
                strokeStyle(style.strokeWidth, style.dash)
            } else {
                null
            }
            if (primitive.rounded) {
                if (fillBrush != null) {
                    drawRoundRect(brush = fillBrush, topLeft = topLeft, size = rectSize, cornerRadius = corner, style = Fill)
                } else if (fillColor != null) {
                    drawRoundRect(color = fillColor, topLeft = topLeft, size = rectSize, cornerRadius = corner, style = Fill)
                }
                if (stroke != null && strokeColor != null) {
                    drawRoundRect(color = strokeColor, topLeft = topLeft, size = rectSize, cornerRadius = corner, style = stroke)
                }
            } else {
                if (fillBrush != null) {
                    drawRect(brush = fillBrush, topLeft = topLeft, size = rectSize, style = Fill)
                } else if (fillColor != null) {
                    drawRect(color = fillColor, topLeft = topLeft, size = rectSize, style = Fill)
                }
                if (stroke != null && strokeColor != null) {
                    drawRect(color = strokeColor, topLeft = topLeft, size = rectSize, style = stroke)
                }
            }
        }
        is CanvasCirclePrimitive -> {
            val style = primitive.style
            if (style.alpha <= 0f) return
            val center = Offset(primitive.cx, primitive.cy)
            val fillBrush = style.gradient?.let { palette.resolveBrush(it, viewportSize) }
            val fillColor = style.fill?.let { palette.resolve(it, style.alpha) }
            val strokeColor = style.stroke?.let { palette.resolve(it, style.alpha) }
            if (fillBrush != null) {
                drawCircle(brush = fillBrush, radius = primitive.radius, center = center, style = Fill)
            } else if (fillColor != null) {
                drawCircle(color = fillColor, radius = primitive.radius, center = center, style = Fill)
            }
            if (strokeColor != null && style.strokeWidth > 0f) {
                drawCircle(
                    color = strokeColor,
                    radius = primitive.radius,
                    center = center,
                    style = strokeStyle(style.strokeWidth, style.dash),
                )
            }
        }
        is CanvasArcPrimitive -> {
            val style = primitive.style
            if (style.alpha <= 0f) return
            val topLeft = Offset(primitive.x, primitive.y)
            val arcSize = Size(primitive.width, primitive.height)
            val fillBrush = style.gradient?.let { palette.resolveBrush(it, viewportSize) }
            val fillColor = style.fill?.let { palette.resolve(it, style.alpha) }
            val strokeColor = style.stroke?.let { palette.resolve(it, style.alpha) }
            if (fillBrush != null) {
                drawArc(
                    brush = fillBrush,
                    startAngle = primitive.startAngle,
                    sweepAngle = primitive.sweepAngle,
                    useCenter = primitive.useCenter,
                    topLeft = topLeft,
                    size = arcSize,
                    style = Fill,
                )
            } else if (fillColor != null) {
                drawArc(
                    color = fillColor,
                    startAngle = primitive.startAngle,
                    sweepAngle = primitive.sweepAngle,
                    useCenter = primitive.useCenter,
                    topLeft = topLeft,
                    size = arcSize,
                    style = Fill,
                )
            }
            if (strokeColor != null && style.strokeWidth > 0f) {
                drawArc(
                    color = strokeColor,
                    startAngle = primitive.startAngle,
                    sweepAngle = primitive.sweepAngle,
                    useCenter = primitive.useCenter,
                    topLeft = topLeft,
                    size = arcSize,
                    style = strokeStyle(style.strokeWidth, style.dash),
                )
            }
        }
        is CanvasPolygonPrimitive -> {
            if (primitive.points.size < 2) return
            val path = Path().apply {
                moveTo(primitive.points[0].x, primitive.points[0].y)
                for (i in 1 until primitive.points.size) {
                    lineTo(primitive.points[i].x, primitive.points[i].y)
                }
                close()
            }
            drawStyledPath(path, primitive.style, palette, viewportSize)
        }
        is CanvasTextPrimitive -> {
            if (primitive.alpha <= 0f) return
            val color = palette.resolve(primitive.colorToken, primitive.alpha)
            val targetPx = (primitive.sizeSp * pixelsPerUnit).coerceIn(4f, 512f)
            val markerWidth = if (primitive.legendColor != null) targetPx * 1.4f else 0f
            val layout = textMeasurer.measure(
                text = AnnotatedString(primitive.text),
                style = TextStyle(
                    color = color,
                    fontSize = targetPx.toSp(),
                    fontWeight = primitive.fontWeight,
                ),
            )
            val width = layout.size.width + markerWidth
            val alignedX = when (primitive.align) {
                CanvasTextAlign.Left -> 0f
                CanvasTextAlign.Center -> -width / 2f
                CanvasTextAlign.Right -> -width
            }
            val topY = -layout.size.height / 2f
            // Clamp text inside visible canvas bounds so right/bottom chart labels never clip
            val canvasWidthPx = viewport.width * pixelsPerUnit
            val canvasHeightPx = viewport.height * pixelsPerUnit
            val anchorPxX = primitive.x * pixelsPerUnit
            val anchorPxY = primitive.y * pixelsPerUnit
            val clampedX = alignedX.coerceIn(
                minimumValue = -anchorPxX + 2f,
                maximumValue = (canvasWidthPx - anchorPxX - width - 2f).coerceAtLeast(-anchorPxX + 2f),
            )
            val clampedY = topY.coerceIn(
                minimumValue = -anchorPxY + 2f,
                maximumValue = (canvasHeightPx - anchorPxY - layout.size.height - 2f).coerceAtLeast(-anchorPxY + 2f),
            )
            withTransform({
                translate(primitive.x, primitive.y)
                scale(1f / pixelsPerUnit, 1f / pixelsPerUnit, pivot = Offset.Zero)
            }) {
                primitive.legendColor?.let {
                    drawCircle(
                        color = palette.resolve(it, primitive.alpha),
                        radius = targetPx * 0.4f,
                        center = Offset(clampedX + targetPx * 0.4f, clampedY + layout.size.height / 2f),
                    )
                }
                drawText(
                    textLayoutResult = layout,
                    topLeft = Offset(clampedX + markerWidth, clampedY),
                )
            }
        }
    }
}

private fun DrawScope.drawStyledPath(
    path: Path,
    style: CanvasStyle,
    palette: GenUiCanvasPalette,
    viewportSize: Size,
) {
    if (style.alpha <= 0f) return
    val fillBrush = style.gradient?.let { palette.resolveBrush(it, viewportSize) }
    val fillColor = style.fill?.let { palette.resolve(it, style.alpha) }
    if (fillBrush != null) {
        drawPath(path = path, brush = fillBrush, style = Fill)
    } else if (fillColor != null) {
        drawPath(path = path, color = fillColor, style = Fill)
    }
    val strokeColor = style.stroke?.let { palette.resolve(it, style.alpha) }
    if (strokeColor != null && style.strokeWidth > 0f) {
        drawPath(
            path = path,
            color = strokeColor,
            style = strokeStyle(style.strokeWidth, style.dash),
        )
    }
}

private fun strokeStyle(width: Float, dash: List<Float>): Stroke = Stroke(
    width = width,
    cap = StrokeCap.Round,
    join = StrokeJoin.Round,
    pathEffect = dashEffect(dash),
)

private fun dashEffect(dash: List<Float>): PathEffect? {
    val clean = dash.filter { it.isFinite() && it > 0f }
    if (clean.isEmpty()) return null
    val pattern = if (clean.size % 2 == 0) clean else clean + clean
    return PathEffect.dashPathEffect(pattern.toFloatArray(), 0f)
}
