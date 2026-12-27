package com.mygenshin.core.genui.canvas

import androidx.compose.ui.geometry.Offset
import kotlin.math.abs
import kotlin.math.min

/** Drawing and inverse hit testing share one centered, aspect-preserving transform. */
internal class CanvasFit(viewport: CanvasViewport, width: Float, height: Float) {
    val scale = min(width / viewport.width, height / viewport.height)
    val origin = Offset((width - viewport.width * scale) / 2f, (height - viewport.height * scale) / 2f)
    fun toViewport(point: Offset) = (point - origin) / scale
}

private fun List<CanvasNode>.primitive(index: Int) = (getOrNull(index) as? CanvasDrawNode)?.primitive
private fun Float.near(other: Float) = abs(this - other) < 0.01f
private fun CanvasRectPrimitive.sameRow(other: CanvasRectPrimitive) =
    y.near(other.y) && height.near(other.height)

/**
 * Older generated charts have no chart metadata. Only repair recognizable sequences
 * in a single coordinate space. Leave arbitrary drawings and explicit legends alone.
 */
internal fun MutableList<CanvasNode>.layoutChartRows() {
    var i = 0
    while (i < size) {
        val track = primitive(i++) as? CanvasRectPrimitive ?: continue
        if (track.width < 3 * track.height || track.interaction != null) continue
        val bar = primitive(i) as? CanvasRectPrimitive ?: continue
        if (!track.sameRow(bar) || !track.x.near(bar.x) || bar.width > track.width) continue
        val label = primitive(i + 1) as? CanvasTextPrimitive
        val value = primitive(i + 2) as? CanvasTextPrimitive
        if (label != null && value != null && label.x < track.x && value.x >= bar.x + bar.width &&
            label.y.near(value.y) && label.y in track.y..(track.y + track.height) &&
            label.interaction == null && value.interaction == null
        ) {
            val center = track.y + track.height / 2
            this[i + 1] = CanvasDrawNode(label.copy(y = center))
            this[i + 2] = CanvasDrawNode(value.copy(y = center))
            i += 3
            continue
        }

        // A complete contiguous stack, optionally interleaved with one left-aligned
        // caption per segment. Never infer names, values, missing segments or order.
        val captions = label != null && label.y > track.y + track.height && label.x.near(track.x)
        val stride = if (captions) 2 else 1
        var end = track.x
        var lastY = track.y + track.height
        var j = i
        while (j < size) {
            val segment = primitive(j) as? CanvasRectPrimitive ?: break
            if (!track.sameRow(segment) || !segment.x.near(end) || segment.style.fill == null ||
                segment.style.gradient != null || segment.style.stroke != null || segment.rounded
            ) break
            if (captions) {
                val caption = primitive(j + 1) as? CanvasTextPrimitive ?: break
                if (!caption.x.near(track.x) || caption.y <= lastY || caption.align != CanvasTextAlign.Left ||
                    caption.interaction != null || caption.legendColor != null
                ) break
                lastY = caption.y
            }
            end += segment.width
            j += stride
            if (end.near(track.x + track.width)) break
        }
        if (j - i < 2 * stride || !end.near(track.x + track.width) || (!captions && !track.rounded)) continue

        val radius = min(6f, track.height / 2)
        val clip = CanvasRect(track.x, track.y, end, track.y + track.height,
            if (track.rounded) track.rx else radius, if (track.rounded) track.ry else radius)
        val segments = mutableListOf(this[i - 1])
        val legends = mutableListOf<CanvasNode>()
        for (k in i until j step stride) {
            segments += this[k]
            if (captions) {
                val segment = primitive(k) as CanvasRectPrimitive
                val caption = primitive(k + 1) as CanvasTextPrimitive
                legends += CanvasDrawNode(caption.copy(legendColor = segment.style.fill))
            }
        }
        subList(i - 1, j).clear()
        add(i - 1, CanvasGroupNode(CanvasTransform(), clip, segments))
        addAll(i, legends)
        i += legends.size
    }
}
