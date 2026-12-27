package com.mygenshin.feature.profile

import androidx.compose.runtime.Immutable
import com.mygenshin.core.model.GachaAccountSummary
import com.mygenshin.core.model.GachaAnalytics
import com.mygenshin.core.model.GachaHistoryEntry
import com.mygenshin.core.model.GachaHistoryFilter
import com.mygenshin.core.model.GachaLuckRating
import com.mygenshin.core.model.GachaMonthlyBucket
import com.mygenshin.core.model.GenshinGameRole
import java.util.Locale

@Immutable
data class GachaRole(val accountId: String, val role: GenshinGameRole)

enum class GachaDetailSheet { HISTORY, REPORT }

@Immutable
data class GachaReportOptions(
    val detailed: Boolean = false,
    val dark: Boolean = true,
    val hideUid: Boolean = true,
)

@Immutable
data class GachaUiState(
    val roles: List<GachaRole> = emptyList(),
    val syncRole: GachaRole? = null,
    val uids: List<String> = emptyList(),
    val selectedUid: String? = null,
    val summary: GachaAccountSummary? = null,
    val rating: GachaLuckRating? = summary?.let(GachaAnalytics::rate),
    val months: List<GachaMonthlyBucket> = emptyList(),
    val detailSheet: GachaDetailSheet? = null,
    val historyFilter: GachaHistoryFilter = GachaHistoryFilter(),
    val history: List<GachaHistoryEntry> = emptyList(),
    val reportOptions: GachaReportOptions = GachaReportOptions(),
    val showImportSheet: Boolean = false,
    val importText: String = "",
    val isImporting: Boolean = false,
    val importProgress: String? = null,
    val importError: String? = null,
    val message: String? = null,
    val pendingClearUid: String? = null,
) {
    val hasRecords: Boolean
        get() = (summary?.totalPulls ?: 0) > 0
}

sealed interface GachaAction {
    data object OpenLogin : GachaAction
    data class SelectRole(val target: GachaRole) : GachaAction
    data object CopyLink : GachaAction
    data object Sync : GachaAction
    data object Back : GachaAction
    data class OpenDetail(val sheet: GachaDetailSheet) : GachaAction
    data object DismissDetail : GachaAction
    data class FilterHistory(val filter: GachaHistoryFilter) : GachaAction
    data class ConfigureReport(val options: GachaReportOptions) : GachaAction
    data object OpenImportSheet : GachaAction
    data object DismissImportSheet : GachaAction
    data class UpdateImportText(val text: String) : GachaAction
    data object ImportPastedText : GachaAction
    data class ImportRawJson(val rawJson: String) : GachaAction
    data object RequestImportFile : GachaAction
    data object RequestExport : GachaAction
    data class SelectUid(val uid: String) : GachaAction
    data class RequestClear(val uid: String) : GachaAction
    data object DismissClear : GachaAction
    data class ConfirmClear(val uid: String) : GachaAction
    data class ShowMessage(val message: String) : GachaAction
    data object DismissMessage : GachaAction
}

/** 抽卡每抽折算 160 原石。 */
fun primogemsSpent(totalPulls: Int): Long = totalPulls.coerceAtLeast(0).toLong() * 160L

/** 千分位格式化原石数量，例如 12345 -> "12,345"。 */
fun formatPrimogems(amount: Long): String {
    val digits = amount.coerceAtLeast(0L).toString()
    val builder = StringBuilder()
    for ((index, ch) in digits.withIndex()) {
        if (index > 0 && (digits.length - index) % 3 == 0) {
            builder.append(',')
        }
        builder.append(ch)
    }
    return builder.toString()
}

/** 当前已垫抽数占硬保底的进度，结果截断到 0f..1f。 */
fun pityProgress(pityCount: Int, maxPity: Int): Float {
    if (maxPity <= 0) return 0f
    return (pityCount.toFloat() / maxPity.toFloat()).coerceIn(0f, 1f)
}

/** 例如 "已垫 42 / 90"。 */
fun formatPityProgress(currentPity: Int, maxPity: Int): String =
    "已垫 ${currentPity.coerceAtLeast(0)} / ${maxPity.coerceAtLeast(0)}"

/** 平均出金抽数，无记录或非法值时返回占位符 "—"。 */
fun formatAverageFiveStarPity(value: Double): String {
    if (!value.isFinite() || value <= 0.0) return "—"
    return String.format(Locale.US, "%.1f", value)
}

/** 小保底不歪率格式化，例如 0.6667 -> "66.7%"；空值返回 "—"。 */
fun formatWinRate(rate: Double?): String {
    if (rate == null || !rate.isFinite()) return "—"
    return String.format(Locale.US, "%.1f%%", rate.coerceIn(0.0, 1.0) * 100.0)
}

/** 默认导出文件名，例如 uid=100000001 -> "mygenshin_uigf_100000001.json"。 */
fun defaultUigfFileName(uid: String): String =
    "mygenshin_uigf_${uid.trim().ifBlank { "unknown" }}.json"
