package com.mygenshin.core.model

import java.time.YearMonth
import kotlin.math.roundToInt

enum class TravelerDiaryDetailType(
    val apiType: Int,
    val label: String,
    val unit: String,
) {
    PRIMOGEMS(1, "原石明细", "原石"),
    MORA(2, "摩拉明细", "摩拉"),
}

data class TravelerDiarySource(
    val actionId: Int,
    val actionName: String,
    val amount: Int,
    val percent: Int,
)

data class TravelerDiarySummary(
    val uid: String,
    val region: String,
    val nickname: String,
    val date: String,
    val month: Int,
    val dataMonth: Int,
    val dataLastMonth: Int,
    val optionalMonths: List<Int>,
    val todayPrimogems: Int,
    val todayMora: Int,
    val yesterdayPrimogems: Int,
    val yesterdayMora: Int,
    val monthPrimogems: Int,
    val monthMora: Int,
    val lastMonthPrimogems: Int,
    val lastMonthMora: Int,
    val primogemsRate: Int,
    val moraRate: Int,
    val sources: List<TravelerDiarySource>,
    val fetchedAtMillis: Long = 0L,
) {
    /** 折算纠缠之缘抽数（160 原石 / 抽）。 */
    val equivalentPulls: Double
        get() = monthPrimogems.coerceAtLeast(0) / 160.0

    val primogemsDelta: Int
        get() = monthPrimogems - lastMonthPrimogems

    val moraDelta: Int
        get() = monthMora - lastMonthMora

    /** 按原石产出由高到低排序的有效来源列表（过滤 0 产出项）。 */
    val nonZeroSources: List<TravelerDiarySource>
        get() = sources.filter { it.amount > 0 }.sortedByDescending { it.amount }

    /** 当月日均原石估计（当月按已过天数，历史月份按对应公历月份实际天数计算）。 */
    val dailyAveragePrimogems: Int
        get() {
            val parts = date.split('-')
            val year = parts.getOrNull(0)?.toIntOrNull()?.coerceIn(2020, 2100)
            val day = parts.getOrNull(2)?.toIntOrNull()?.coerceIn(1, 31)
            val days = when {
                day != null && dataMonth == month -> day
                dataMonth in 1..12 -> {
                    val resolvedYear = when {
                        year == null -> 2026
                        month in 1..12 && dataMonth > month -> year - 1
                        else -> year
                    }
                    YearMonth.of(resolvedYear, dataMonth).lengthOfMonth()
                }
                else -> 30
            }
            return (monthPrimogems.toDouble() / days.coerceAtLeast(1)).roundToInt()
        }
}

data class TravelerDiaryRecord(
    val actionId: Int,
    val actionName: String,
    val time: String,
    val amount: Int,
)

data class TravelerDiaryDetailPage(
    val month: Int,
    val type: TravelerDiaryDetailType,
    val page: Int,
    val records: List<TravelerDiaryRecord>,
    val hasMore: Boolean,
)
