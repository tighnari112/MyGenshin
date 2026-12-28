package com.mygenshin.feature.assistant.rich

import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.BaselineShift
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.sp

/**
 * High-speed native Compose renderer for 1D inline LaTeX expressions (`\times`, `\approx`,
 * Greek letters, `\text{...}`, superscripts `^{...}`, subscripts `_{...}`).
 *
 * Avoids spawning expensive Chromium `WebView` instances for routine inline math in chat
 * messages while routing genuine 2D TeX constructs (`\frac`, `\sqrt`, `\sum`, `\int`,
 * matrices, stacked accents) to offline KaTeX.
 */
internal object NativeInlineLatexFormatter {

    private val COMPLEX_2D_COMMANDS = Regex(
        """\\(?:[dtcb]?frac|sqrt|sum|prod|coprod|int|iint|iiint|oint|lim|limsup|liminf|begin|end|matrix|pmatrix|bmatrix|vmatrix|cases|binom|tbinom|dbinom|choose|overset|underset|stackrel|overline|underline|overbrace|underbrace|vec|hat|widehat|tilde|widetilde|bar|dot|ddot|cancel|boxed|xrightarrow|xleftarrow|substack|phantom|mathclap)\b|\\\\""",
    )

    private val SYMBOL_MAP = mapOf(
        "times" to "×",
        "cdot" to "·",
        "cdots" to "⋯",
        "ldots" to "…",
        "dots" to "…",
        "approx" to "≈",
        "simeq" to "≃",
        "cong" to "≅",
        "equiv" to "≡",
        "sim" to "∼",
        "propto" to "∝",
        "pm" to "±",
        "mp" to "∓",
        "div" to "÷",
        "le" to "≤",
        "leq" to "≤",
        "leqslant" to "≤",
        "ge" to "≥",
        "geq" to "≥",
        "geqslant" to "≥",
        "ne" to "≠",
        "neq" to "≠",
        "ll" to "≪",
        "gg" to "≫",
        "infty" to "∞",
        "to" to "→",
        "rightarrow" to "→",
        "leftarrow" to "←",
        "leftrightarrow" to "↔",
        "Rightarrow" to "⇒",
        "Leftarrow" to "⇐",
        "Leftrightarrow" to "⇔",
        "mapsto" to "↦",
        "uparrow" to "↑",
        "downarrow" to "↓",
        "degree" to "°",
        "circ" to "∘",
        "bullet" to "•",
        "star" to "★",
        "in" to "∈",
        "notin" to "∉",
        "subset" to "⊂",
        "subseteq" to "⊆",
        "cup" to "∪",
        "cap" to "∩",
        "forall" to "∀",
        "exists" to "∃",
        "partial" to "∂",
        "nabla" to "∇",
        "mid" to " | ",
        "vert" to "|",
        "Vert" to "‖",
        "langle" to "⟨",
        "rangle" to "⟩",
        "lfloor" to "⌊",
        "rfloor" to "⌋",
        "lceil" to "⌈",
        "rceil" to "⌉",
        "quad" to "  ",
        "qquad" to "    ",
        // Lowercase Greek
        "alpha" to "α",
        "beta" to "β",
        "gamma" to "γ",
        "delta" to "δ",
        "epsilon" to "ε",
        "varepsilon" to "ε",
        "zeta" to "ζ",
        "eta" to "η",
        "theta" to "θ",
        "vartheta" to "ϑ",
        "iota" to "ι",
        "kappa" to "κ",
        "lambda" to "λ",
        "mu" to "μ",
        "nu" to "ν",
        "xi" to "ξ",
        "pi" to "π",
        "rho" to "ρ",
        "sigma" to "σ",
        "tau" to "τ",
        "upsilon" to "υ",
        "phi" to "φ",
        "varphi" to "φ",
        "chi" to "χ",
        "psi" to "ψ",
        "omega" to "ω",
        // Uppercase Greek
        "Gamma" to "Γ",
        "Delta" to "Δ",
        "Theta" to "Θ",
        "Lambda" to "Λ",
        "Xi" to "Ξ",
        "Pi" to "Π",
        "Sigma" to "Σ",
        "Upsilon" to "Υ",
        "Phi" to "Φ",
        "Psi" to "Ψ",
        "Omega" to "Ω",
    )

    private val SPACED_BINARY_COMMANDS = setOf(
        "times", "cdot", "approx", "simeq", "cong", "equiv", "sim", "propto",
        "pm", "mp", "div", "le", "leq", "leqslant", "ge", "geq", "geqslant",
        "ne", "neq", "ll", "gg", "to", "rightarrow", "leftarrow", "leftrightarrow",
        "Rightarrow", "Leftarrow", "Leftrightarrow", "mapsto",
    )

    private val TEXT_WRAPPER_COMMANDS = setOf(
        "text", "textrm", "mathrm", "operatorname", "mathsf", "mathit", "mathbf", "textbf", "textit",
    )

    /** Returns true if [latex] needs KaTeX 2D layout rather than native Compose inline text. */
    fun requiresKatexWebView(latex: String): Boolean {
        if (latex.isBlank()) return false
        if (COMPLEX_2D_COMMANDS.containsMatchIn(latex)) return true
        // Unknown complex LaTeX macro? Check if there is any unsupported \command
        var i = 0
        val n = latex.length
        while (i < n) {
            if (latex[i] == '\\' && i + 1 < n) {
                val next = latex[i + 1]
                if (next.isLetter()) {
                    var end = i + 1
                    while (end < n && latex[end].isLetter()) end++
                    val cmd = latex.substring(i + 1, end)
                    if (cmd !in SYMBOL_MAP &&
                        cmd !in TEXT_WRAPPER_COMMANDS &&
                        cmd != "left" && cmd != "right" &&
                        cmd != "big" && cmd != "Big" && cmd != "bigg" && cmd != "Bigg" &&
                        cmd != "limits" && cmd != "nolimits"
                    ) {
                        return true
                    }
                    i = end
                    continue
                }
                i += 2
                continue
            }
            i++
        }
        return false
    }

    /** Formats a 1D inline LaTeX expression into [builder] using native Compose spans. */
    fun appendTo(builder: AnnotatedString.Builder, latex: String) {
        builder.withStyle(SpanStyle(fontFeatureSettings = "tnum")) {
            renderRange(this, latex.trim(), 0, latex.trim().length, inTextMode = false)
        }
    }

    /** Plain-text preview of 1D LaTeX (useful for width estimation and unit tests). */
    fun formatPlain(latex: String): String {
        val builder = AnnotatedString.Builder()
        appendTo(builder, latex)
        return builder.toAnnotatedString().text
    }

    private fun renderRange(
        builder: AnnotatedString.Builder,
        src: String,
        start: Int,
        end: Int,
        inTextMode: Boolean,
    ) {
        var i = start
        while (i < end) {
            val ch = src[i]
            when {
                ch == '\\' && i + 1 < end -> {
                    val next = src[i + 1]
                    if (!next.isLetter()) {
                        when (next) {
                            ',', ';', ':', ' ' -> builder.append(' ')
                            '!' -> Unit // negative thin space
                            '%', '&', '#', '$', '_', '{', '}' -> builder.append(next)
                            else -> builder.append(next)
                        }
                        i += 2
                    } else {
                        var cmdEnd = i + 1
                        while (cmdEnd < end && src[cmdEnd].isLetter()) cmdEnd++
                        val cmd = src.substring(i + 1, cmdEnd)
                        i = cmdEnd
                        when {
                            cmd == "left" || cmd == "right" || cmd == "big" || cmd == "Big" || cmd == "bigg" || cmd == "Bigg" -> {
                                // Skip delimiter sizing prefix; next char is the delimiter itself (or '.' for empty)
                                while (i < end && src[i] == ' ') i++
                                if (i < end && src[i] == '.') i++
                            }
                            cmd in TEXT_WRAPPER_COMMANDS -> {
                                while (i < end && src[i] == ' ') i++
                                val (groupStart, groupEnd, afterGroup) = readGroupOrChar(src, i, end)
                                val spanStyle = when (cmd) {
                                    "mathbf", "textbf" -> SpanStyle(fontWeight = FontWeight.SemiBold)
                                    "mathit", "textit" -> SpanStyle(fontStyle = FontStyle.Italic)
                                    else -> SpanStyle(fontStyle = FontStyle.Normal)
                                }
                                builder.withStyle(spanStyle) {
                                    renderRange(this, src, groupStart, groupEnd, inTextMode = true)
                                }
                                i = afterGroup
                            }
                            cmd in SYMBOL_MAP -> {
                                val sym = SYMBOL_MAP.getValue(cmd)
                                if (cmd in SPACED_BINARY_COMMANDS) {
                                    val needsLeadSpace = builder.length > 0 && !endsWithSpace(builder)
                                    if (needsLeadSpace) builder.append(' ')
                                    builder.append(sym)
                                    if (i < end && src[i] != ' ' && src[i] != ')' && src[i] != ']') {
                                        builder.append(' ')
                                    }
                                } else {
                                    builder.append(sym)
                                }
                            }
                            else -> builder.append(cmd)
                        }
                    }
                }
                ch == '^' || ch == '_' -> {
                    val isSup = ch == '^'
                    i++
                    while (i < end && src[i] == ' ') i++
                    if (i < end) {
                        val (groupStart, groupEnd, afterGroup) = readGroupOrChar(src, i, end)
                        builder.withStyle(
                            SpanStyle(
                                fontSize = 10.5.sp,
                                baselineShift = if (isSup) BaselineShift.Superscript else BaselineShift.Subscript,
                            ),
                        ) {
                            renderRange(this, src, groupStart, groupEnd, inTextMode = inTextMode)
                        }
                        i = afterGroup
                    }
                }
                ch == '{' || ch == '}' -> {
                    // Bare grouping braces
                    i++
                }
                ch.isWhitespace() -> {
                    if (inTextMode) {
                        builder.append(' ')
                    } else if (builder.length > 0 && !endsWithSpace(builder)) {
                        // Preserve single space between tokens when helpful
                        builder.append(' ')
                    }
                    while (i < end && src[i].isWhitespace()) i++
                }
                else -> {
                    builder.append(ch)
                    i++
                }
            }
        }
    }

    private fun readGroupOrChar(src: String, start: Int, end: Int): Triple<Int, Int, Int> {
        if (start >= end) return Triple(start, start, start)
        if (src[start] != '{') {
            return Triple(start, start + 1, start + 1)
        }
        var depth = 0
        var i = start
        while (i < end) {
            when (src[i]) {
                '\\' -> i += 2
                '{' -> {
                    depth++
                    i++
                }
                '}' -> {
                    depth--
                    if (depth == 0) {
                        return Triple(start + 1, i, i + 1)
                    }
                    i++
                }
                else -> i++
            }
        }
        return Triple(start + 1, end, end)
    }

    private fun endsWithSpace(builder: AnnotatedString.Builder): Boolean {
        val len = builder.length
        if (len == 0) return false
        val str = builder.toAnnotatedString().text
        return str.isNotEmpty() && str.last().isWhitespace()
    }
}
