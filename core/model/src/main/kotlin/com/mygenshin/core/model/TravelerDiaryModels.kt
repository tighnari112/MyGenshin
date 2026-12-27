package com.mygenshin.core.model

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

    /** 当月日均原石估计（按当前日期的天数计算，非当月默认按 30 天）。 */
    val dailyAveragePrimogems: Int
        get() {
            val day = date.split('-').getOrNull(2)?.toIntOrNull()?.coerceIn(1, 31)
            val days = if (day != null && dataMonth == month) day else 30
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
