package com.mygenshin.core.genui.canvas

import androidx.compose.ui.graphics.Path
import kotlin.math.max

/**
 * Pure-Kotlin intermediate representation of an SVG path (`d` attribute).
 * All coordinates are normalized to absolute canvas coordinates by [SvgPathParser].
 */
sealed interface SvgPathCmd {
    data class MoveTo(val x: Float, val y: Float) : SvgPathCmd
    data class LineTo(val x: Float, val y: Float) : SvgPathCmd
    data class CubicTo(
        val x1: Float,
        val y1: Float,
        val x2: Float,
        val y2: Float,
        val x: Float,
        val y: Float,
    ) : SvgPathCmd
    data class QuadTo(
        val x1: Float,
        val y1: Float,
        val x: Float,
        val y: Float,
    ) : SvgPathCmd
    data object Close : SvgPathCmd
}

data class SvgPathParseResult(
    val commands: List<SvgPathCmd>,
    val commandCount: Int,
    val truncated: Boolean,
)

/**
 * Dependency-free SVG path parser supporting absolute/relative `M/m`, `L/l`, `H/h`, `V/v`,
 * `C/c`, `Q/q`, `Z/z`, repeated coordinate groups, scientific notation and adjacent negative
 * numbers such as `10-5`. Malformed input never throws; parsing stops gracefully at the first
 * unparseable section and silently drops unsupported commands.
 */
object SvgPathParser {

    fun parseCommands(d: String, maxCommands: Int = 128): SvgPathParseResult {
        val cap = maxCommands.coerceAtLeast(0)
        if (d.isEmpty()) return SvgPathParseResult(emptyList(), 0, false)

        val commands = ArrayList<SvgPathCmd>(minOf(cap, 64))
        val n = d.length
        var i = 0
        var curX = 0f
        var curY = 0f
        var subX = 0f
        var subY = 0f
        var activeCmd: Char? = null
        var truncated = false
        var stop = false

        fun skipSeparators() {
            while (i < n && (d[i].isWhitespace() || d[i] == ',')) i++
        }

        fun readNumber(): Float? {
            skipSeparators()
            if (i >= n) return null
            val start = i
            if (d[i] == '+' || d[i] == '-') i++
            var sawDigit = false
            while (i < n && d[i].isDigit()) {
                i++
                sawDigit = true
            }
            if (i < n && d[i] == '.') {
                i++
                while (i < n && d[i].isDigit()) {
                    i++
                    sawDigit = true
                }
            }
            if (!sawDigit) {
                i = start
                return null
            }
            if (i < n && (d[i] == 'e' || d[i] == 'E')) {
                val expStart = i
                i++
                if (i < n && (d[i] == '+' || d[i] == '-')) i++
                var expDigits = false
                while (i < n && d[i].isDigit()) {
                    i++
                    expDigits = true
                }
                if (!expDigits) i = expStart
            }
            return d.substring(start, i).toFloatOrNull()?.takeIf { it.isFinite() }
        }

        fun startsNumber(): Boolean {
            skipSeparators()
            if (i >= n) return false
            val c = d[i]
            return c == '+' || c == '-' || c == '.' || c.isDigit()
        }

        fun readGroup(count: Int): FloatArray? {
            if (!startsNumber()) return null
            val values = FloatArray(count)
            for (k in 0 until count) {
                val v = readNumber() ?: return null
                values[k] = v
            }
            return values
        }

        fun add(cmd: SvgPathCmd): Boolean {
            if (commands.size >= cap) {
                truncated = true
                stop = true
                return false
            }
            commands.add(cmd)
            return true
        }

        parseLoop@ while (i < n && !stop) {
            skipSeparators()
            if (i >= n) break
            val ch = d[i]

            if (ch.isLetter()) {
                i++
                if (ch !in "MmLlHhVvCcQqZz") {
                    // Unsupported / malformed command: drop it and ignore trailing numbers.
                    activeCmd = null
                    continue
                }
                if (ch == 'Z' || ch == 'z') {
                    if (!add(SvgPathCmd.Close)) break@parseLoop
                    curX = subX
                    curY = subY
                    activeCmd = null
                    continue
                }
                if (ch == 'M' || ch == 'm') {
                    val pair = readGroup(2)
                    if (pair == null) {
                        activeCmd = null
                        continue
                    }
                    val nx = if (ch == 'm') curX + pair[0] else pair[0]
                    val ny = if (ch == 'm') curY + pair[1] else pair[1]
                    if (!add(SvgPathCmd.MoveTo(nx, ny))) break@parseLoop
                    curX = nx
                    curY = ny
                    subX = nx
                    subY = ny
                    // Subsequent coordinate pairs after M/m are implicit L/l commands.
                    activeCmd = if (ch == 'm') 'l' else 'L'
                    continue
                }
                activeCmd = ch
                continue
            }

            if (!startsNumber()) {
                i++
                continue
            }

            val cmd = activeCmd
            if (cmd == null) {
                readNumber()
                continue
            }

            when (cmd) {
                'L', 'l' -> {
                    val g = readGroup(2)
                    if (g == null) {
                        activeCmd = null
                    } else {
                        val nx = if (cmd == 'l') curX + g[0] else g[0]
                        val ny = if (cmd == 'l') curY + g[1] else g[1]
                        if (!add(SvgPathCmd.LineTo(nx, ny))) break@parseLoop
                        curX = nx
                        curY = ny
                    }
                }
                'H', 'h' -> {
                    val g = readGroup(1)
                    if (g == null) {
                        activeCmd = null
                    } else {
                        val nx = if (cmd == 'h') curX + g[0] else g[0]
                        if (!add(SvgPathCmd.LineTo(nx, curY))) break@parseLoop
                        curX = nx
                    }
                }
                'V', 'v' -> {
                    val g = readGroup(1)
                    if (g == null) {
                        activeCmd = null
                    } else {
                        val ny = if (cmd == 'v') curY + g[0] else g[0]
                        if (!add(SvgPathCmd.LineTo(curX, ny))) break@parseLoop
                        curY = ny
                    }
                }
                'C', 'c' -> {
                    val g = readGroup(6)
                    if (g == null) {
                        activeCmd = null
                    } else {
                        val bx = if (cmd == 'c') curX else 0f
                        val by = if (cmd == 'c') curY else 0f
                        val nx = bx + g[4]
                        val ny = by + g[5]
                        if (!add(
                                SvgPathCmd.CubicTo(
                                    x1 = bx + g[0],
                                    y1 = by + g[1],
                                    x2 = bx + g[2],
                                    y2 = by + g[3],
                                    x = nx,
                                    y = ny,
                                ),
                            )
                        ) break@parseLoop
                        curX = nx
                        curY = ny
                    }
                }
                'Q', 'q' -> {
                    val g = readGroup(4)
                    if (g == null) {
                        activeCmd = null
                    } else {
                        val bx = if (cmd == 'q') curX else 0f
                        val by = if (cmd == 'q') curY else 0f
                        val nx = bx + g[2]
                        val ny = by + g[3]
                        if (!add(
                                SvgPathCmd.QuadTo(
                                    x1 = bx + g[0],
                                    y1 = by + g[1],
                                    x = nx,
                                    y = ny,
                                ),
                            )
                        ) break@parseLoop
                        curX = nx
                        curY = ny
                    }
                }
                else -> activeCmd = null
            }
        }

        return SvgPathParseResult(
            commands = commands,
            commandCount = commands.size,
            truncated = truncated,
        )
    }

    fun toComposePath(
        result: SvgPathParseResult,
        scaleX: Float = 1f,
        scaleY: Float = 1f,
    ): Path {
        val path = Path()
        for (cmd in result.commands) {
            when (cmd) {
                is SvgPathCmd.MoveTo -> path.moveTo(cmd.x * scaleX, cmd.y * scaleY)
                is SvgPathCmd.LineTo -> path.lineTo(cmd.x * scaleX, cmd.y * scaleY)
                is SvgPathCmd.CubicTo -> path.cubicTo(
                    cmd.x1 * scaleX,
                    cmd.y1 * scaleY,
                    cmd.x2 * scaleX,
                    cmd.y2 * scaleY,
                    cmd.x * scaleX,
                    cmd.y * scaleY,
                )
                is SvgPathCmd.QuadTo -> path.quadraticTo(
                    cmd.x1 * scaleX,
                    cmd.y1 * scaleY,
                    cmd.x * scaleX,
                    cmd.y * scaleY,
                )
                SvgPathCmd.Close -> path.close()
            }
        }
        return path
    }
}

/**
 * Maps between data-space coordinates (Cartesian, Y-up) and canvas viewport coordinates
 * (screen-space, Y-down) while reserving padding for axes / labels.
 */
data class CanvasCoordinateMapper(
    val domainXMin: Double,
    val domainXMax: Double,
    val domainYMin: Double,
    val domainYMax: Double,
    val viewportWidth: Float,
    val viewportHeight: Float,
    val paddingLeft: Float = 28f,
    val paddingRight: Float = 12f,
    val paddingTop: Float = 12f,
    val paddingBottom: Float = 24f,
) {
    private val innerWidth: Float = max(0f, viewportWidth - paddingLeft - paddingRight)
    private val innerHeight: Float = max(0f, viewportHeight - paddingTop - paddingBottom)
    private val spanX: Double = domainXMax - domainXMin
    private val spanY: Double = domainYMax - domainYMin

    fun mapX(dataX: Double): Float {
        if (innerWidth <= 0f || spanX == 0.0 || !spanX.isFinite() || !dataX.isFinite()) {
            return paddingLeft + innerWidth / 2f
        }
        val fraction = ((dataX - domainXMin) / spanX).toFloat()
        return paddingLeft + fraction * innerWidth
    }

    fun mapY(dataY: Double): Float {
        if (innerHeight <= 0f || spanY == 0.0 || !spanY.isFinite() || !dataY.isFinite()) {
            return paddingTop + innerHeight / 2f
        }
        // Canvas Y grows downward while data Y grows upward.
        val fraction = ((domainYMax - dataY) / spanY).toFloat()
        return paddingTop + fraction * innerHeight
    }

    fun unmapX(viewX: Float): Double {
        if (innerWidth <= 0f || spanX == 0.0 || !spanX.isFinite() || !viewX.isFinite()) {
            return (domainXMin + domainXMax) / 2.0
        }
        val fraction = ((viewX - paddingLeft) / innerWidth).toDouble()
        return domainXMin + fraction * spanX
    }

    fun unmapY(viewY: Float): Double {
        if (innerHeight <= 0f || spanY == 0.0 || !spanY.isFinite() || !viewY.isFinite()) {
            return (domainYMin + domainYMax) / 2.0
        }
        val fraction = ((viewY - paddingTop) / innerHeight).toDouble()
        return domainYMax - fraction * spanY
    }
}
