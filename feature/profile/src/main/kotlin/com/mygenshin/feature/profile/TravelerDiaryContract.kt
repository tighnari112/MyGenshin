package com.mygenshin.feature.profile

import androidx.compose.runtime.Immutable
import com.mygenshin.core.model.MiyousheAccount
import com.mygenshin.core.model.TravelerDiaryDetailType
import com.mygenshin.core.model.TravelerDiaryRecord
import com.mygenshin.core.model.TravelerDiarySummary
import java.util.Locale

@Immutable
data class TravelerDiaryUiState(
    val activeAccount: MiyousheAccount? = null,
    val selectedMonth: Int = 0,
    val summary: TravelerDiarySummary? = null,
    val isLoadingSummary: Boolean = false,
    val errorMessage: String? = null,
    val needsRelogin: Boolean = false,
    val detailType: TravelerDiaryDetailType = TravelerDiaryDetailType.PRIMOGEMS,
    val detailRecords: List<TravelerDiaryRecord> = emptyList(),
    val detailPage: Int = 0,
    val hasMoreDetail: Boolean = false,
    val isLoadingDetail: Boolean = false,
    val detailError: String? = null,
    val showReportSheet: Boolean = false,
)

sealed interface TravelerDiaryAction {
    data object Back : TravelerDiaryAction
    data object Login : TravelerDiaryAction
    data object Refresh : TravelerDiaryAction
    data class SelectMonth(val month: Int) : TravelerDiaryAction
    data class SelectDetailType(val type: TravelerDiaryDetailType) : TravelerDiaryAction
    data object LoadMoreDetail : TravelerDiaryAction
    data object OpenReportSheet : TravelerDiaryAction
    data object DismissReportSheet : TravelerDiaryAction
}

fun formatDiaryInt(value: Int): String = String.format(Locale.US, "%,d", value)

fun formatDiaryMora(mora: Int): String = when {
    mora >= 100_000_000 -> String.format(Locale.US, "%.2f 亿", mora / 100_000_000.0)
    mora >= 10_000 -> String.format(Locale.US, "%.1f 万", mora / 10_000.0)
    else -> formatDiaryInt(mora)
}

fun formatDiaryRate(rate: Int): String = if (rate >= 0) "+$rate%" else "$rate%"

fun formatDiaryPulls(primogems: Int): String =
    String.format(Locale.US, "%.1f 抽", primogems.coerceAtLeast(0) / 160.0)
