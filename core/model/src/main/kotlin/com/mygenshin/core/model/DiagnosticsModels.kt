package com.mygenshin.core.model

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class AiRequestDiagnostic(
    val model: String,
    val ttftMs: Long,
    val totalMs: Long,
    val promptTokens: Int,
    val completionTokens: Int,
    val tokensPerSecond: Float?,
    val toolCallsCount: Int,
    val droppedHistoryGroups: Int = 0,
    val compactedToolResults: Int = 0,
    val timestampMillis: Long = System.currentTimeMillis(),
)

data class DiagnosticErrorEvent(
    val source: String,
    val message: String,
    val timestampMillis: Long = System.currentTimeMillis(),
)

data class AppDiagnosticsSnapshot(
    val recentAiRequests: List<AiRequestDiagnostic> = emptyList(),
    val recentErrors: List<DiagnosticErrorEvent> = emptyList(),
    val totalAiTurns: Int = 0,
    val totalToolInvocations: Int = 0,
) {
    fun formatReport(): String = buildString {
        val fmt = SimpleDateFormat("HH:mm:ss", Locale.US)
        appendLine("=== MyGenshin 运行诊断报告 ===")
        appendLine("AI 对话轮次: $totalAiTurns · 工具调用累计: $totalToolInvocations")
        appendLine()
        if (recentAiRequests.isEmpty()) {
            appendLine("暂无本次启动后的 AI 请求记录。")
        } else {
            appendLine("【最近 AI 请求（最新在前）】")
            recentAiRequests.take(10).forEach { r ->
                val tps = r.tokensPerSecond?.let { String.format(Locale.US, "%.1f tok/s", it) } ?: "—"
                val budgetNote = if (r.droppedHistoryGroups > 0 || r.compactedToolResults > 0) {
                    " · 裁剪历史=${r.droppedHistoryGroups}/压缩工具=${r.compactedToolResults}"
                } else {
                    ""
                }
                appendLine(
                    "[${fmt.format(Date(r.timestampMillis))}] ${r.model} · TTFT ${r.ttftMs}ms · 总计 ${r.totalMs}ms · " +
                        "Tok ${r.promptTokens}+${r.completionTokens} ($tps) · 工具 ${r.toolCallsCount}$budgetNote",
                )
            }
        }
        if (recentErrors.isNotEmpty()) {
            appendLine()
            appendLine("【最近脱敏异常】")
            recentErrors.take(10).forEach { e ->
                appendLine("[${fmt.format(Date(e.timestampMillis))}] (${e.source}) ${e.message}")
            }
        }
    }
}

/**
 * Lightweight, bounded in-memory diagnostics ring buffer for the Profile Lab / Diagnostics screen.
 * Strictly stores only numeric telemetry and already-sanitized error summaries — never credentials.
 */
object AppDiagnosticsRegistry {
    private const val MAX_ENTRIES = 20
    private val lock = Any()
    private val aiRequests = ArrayDeque<AiRequestDiagnostic>()
    private val errors = ArrayDeque<DiagnosticErrorEvent>()
    private var totalTurns = 0
    private var totalTools = 0

    fun recordAiRequest(metric: AiRequestDiagnostic) = synchronized(lock) {
        totalTurns++
        totalTools += metric.toolCallsCount.coerceAtLeast(0)
        aiRequests.addFirst(metric)
        while (aiRequests.size > MAX_ENTRIES) aiRequests.removeLast()
    }

    fun recordError(source: String, sanitizedMessage: String) = synchronized(lock) {
        val clean = sanitizedMessage.trim().take(240)
        if (clean.isEmpty()) return@synchronized
        errors.addFirst(DiagnosticErrorEvent(source = source, message = clean))
        while (errors.size > MAX_ENTRIES) errors.removeLast()
    }

    fun snapshot(): AppDiagnosticsSnapshot = synchronized(lock) {
        AppDiagnosticsSnapshot(
            recentAiRequests = aiRequests.toList(),
            recentErrors = errors.toList(),
            totalAiTurns = totalTurns,
            totalToolInvocations = totalTools,
        )
    }

    fun clear() = synchronized(lock) {
        aiRequests.clear()
        errors.clear()
        totalTurns = 0
        totalTools = 0
    }
}
