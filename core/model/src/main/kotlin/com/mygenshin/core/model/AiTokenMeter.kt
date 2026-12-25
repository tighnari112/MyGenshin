package com.mygenshin.core.model

import java.util.Locale
import kotlin.math.ceil

/**
 * Pure-Kotlin token estimation and throughput (`tok/s`) formatting helpers.
 *
 * Used both as a live streaming meter before the final SSE `usage` frame arrives and as an
 * automatic fallback when an OpenAI-compatible gateway does not return server `usage` stats.
 */
object AiTokenMeter {

    /**
     * Estimates token count for mixed CJK + ASCII / code text.
     * Calibrated against modern cl100k / o200k / DeepSeek BPE tokenizers:
     * - CJK ideographs / kana / hangul: ~0.68 tokens per character
     * - ASCII alphanumerics: ~0.25 tokens per character (~4 chars/token)
     * - Punctuation / symbols / whitespace: ~0.35 tokens per character
     */
    fun estimateTokens(text: String): Int {
        if (text.isBlank()) return 0
        var weighted = 0.0
        for (ch in text) {
            weighted += when {
                isCjkChar(ch) -> 0.68
                ch.isWhitespace() -> 0.20
                ch.code < 128 && (ch.isLetterOrDigit()) -> 0.25
                ch.code < 128 -> 0.45
                else -> 0.75
            }
        }
        return ceil(weighted).toInt().coerceAtLeast(1)
    }

    /** Estimates total prompt tokens across a list of message strings (with per-message framing overhead). */
    fun estimatePromptTokens(messageTexts: List<String>): Int {
        if (messageTexts.isEmpty()) return 0
        return messageTexts.sumOf { estimateTokens(it) + 4 } + 3
    }

    /**
     * Computes decoding speed in tokens/second.
     * Returns null if [completionTokens] <= 0 or [durationMillis] < 100ms to prevent divide-by-zero spikes.
     */
    fun computeTokensPerSecond(completionTokens: Int, durationMillis: Long): Float? {
        if (completionTokens <= 0 || durationMillis < 100L) return null
        val tps = completionTokens * 1000f / durationMillis.toFloat()
        return tps.takeIf { it.isFinite() && it > 0f }
    }

    /** Compact count formatting: `420` -> `"420"`, `1420` -> `"1.4K"`, `10500` -> `"10.5K"`. */
    fun formatTokenCount(tokens: Int): String = when {
        tokens >= 1_000_000 -> String.format(Locale.US, "%.1fM", tokens / 1_000_000.0)
        tokens >= 1_000 -> String.format(Locale.US, "%.1fK", tokens / 1_000.0)
        else -> tokens.toString()
    }

    fun formatTokensPerSecond(tps: Float): String =
        String.format(Locale.US, "%.1f tok/s", tps)

    /** Builds a compact footer summary like `"1.2K tok · 48.2 tok/s"` or `"~420 tok"`. */
    fun formatCompactSummary(
        totalTokens: Int?,
        completionTokens: Int?,
        isEstimated: Boolean,
        tokensPerSecond: Float?,
    ): String {
        val count = totalTokens ?: completionTokens
        val parts = buildList {
            if (count != null && count > 0) {
                val prefix = if (isEstimated) "~" else ""
                add("$prefix${formatTokenCount(count)} tok")
            }
            if (tokensPerSecond != null && tokensPerSecond > 0f) {
                add(formatTokensPerSecond(tokensPerSecond))
            }
        }
        return parts.joinToString(" · ")
    }

    /** Builds an expanded breakdown like `"输入 720 · 输出 540 · 48.2 tok/s（估算）"`. */
    fun formatDetailedBreakdown(
        promptTokens: Int?,
        completionTokens: Int?,
        totalTokens: Int?,
        isEstimated: Boolean,
        tokensPerSecond: Float?,
    ): String {
        val parts = buildList {
            if (promptTokens != null && promptTokens > 0) {
                add("输入 ${formatTokenCount(promptTokens)}")
            }
            if (completionTokens != null && completionTokens > 0) {
                add("输出 ${formatTokenCount(completionTokens)}")
            }
            if (isEmpty() && totalTokens != null && totalTokens > 0) {
                add("总计 ${formatTokenCount(totalTokens)}")
            }
            if (tokensPerSecond != null && tokensPerSecond > 0f) {
                add(formatTokensPerSecond(tokensPerSecond))
            }
        }
        val body = parts.joinToString(" · ")
        if (body.isEmpty()) return ""
        return if (isEstimated) "$body（估算）" else "$body（服务端统计）"
    }

    private fun isCjkChar(ch: Char): Boolean {
        val code = ch.code
        return (code in 0x4E00..0x9FFF) ||
            (code in 0x3400..0x4DBF) ||
            (code in 0x3000..0x303F) ||
            (code in 0x3040..0x30FF) ||
            (code in 0xAC00..0xD7AF) ||
            (code in 0xFF00..0xFFEF)
    }
}
