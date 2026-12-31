package com.mygenshin.core.model

import kotlin.math.roundToInt

data class GachaLuckRating(
    val score: Int,
    val title: String,
    val comment: String,
    val limitedAverage: Double?,
    val winRate: Double?,
)

data class GachaMonthlyBucket(
    val month: String,
    val totalPulls: Int,
    val fiveStars: Int,
    val fourStars: Int,
) {
    val primogems: Long get() = totalPulls * 160L
}

data class GachaHistoryEntry(
    val record: GachaRecord,
    val pool: GachaPoolType,
    /** 出金时为本轮出金抽数，出紫时为距上次四星及以上的抽数。 */
    val pityUsed: Int?,
    val isStandardLoss: Boolean,
)

enum class GachaItemType(val label: String, private val english: String) {
    CHARACTER("角色", "Character"),
    WEAPON("武器", "Weapon");

    fun matches(value: String): Boolean = value == label || value.equals(english, ignoreCase = true)
}

data class GachaHistoryFilter(
    val pool: GachaPoolType? = null,
    val rank: Int? = null,
    val itemType: GachaItemType? = null,
    val keyword: String = "",
)

object GachaAnalytics {
    /**
     * 娱乐评分：限定平均出金、全池出金率、小保底胜率按 5:3:2 加权，缺失项不参与。
     * 60 抽、1.6%、50% 各对应 50 分。限定均值按出金次数加权，不含尚未出金的垫抽。
     */
    fun rate(summary: GachaAccountSummary): GachaLuckRating {
        if (summary.totalFiveStars <= 0 || summary.totalPulls <= 0) {
            return GachaLuckRating(0, "蓄力待发", "尚未记录到五星，期待第一道金光。", null, null)
        }
        val character = summary.pools.find { it.pool == GachaPoolType.CHARACTER_EVENT }
        val weapon = summary.pools.find { it.pool == GachaPoolType.WEAPON_EVENT }
        val limited = listOfNotNull(character, weapon).filter { it.fiveStarCount > 0 }
        val limitedCount = limited.sumOf { it.fiveStarCount }
        val average = limitedCount.takeIf { it > 0 }?.let { count ->
            limited.sumOf { it.averageFiveStarPity * it.fiveStarCount } / count
        }
        val normalizedAverage = limitedCount.takeIf { it > 0 }?.let { count ->
            limited.sumOf { poolStats ->
                val hardPity = poolStats.pool.hardPity.coerceAtLeast(1).toDouble()
                (poolStats.averageFiveStarPity * (90.0 / hardPity)) * poolStats.fiveStarCount
            } / count
        }
        val winRate = character?.fiftyFiftyWinRate
        val rate = summary.totalFiveStars.toDouble() / summary.totalPulls
        var points = (rate / 0.032).coerceIn(0.0, 1.0) * 3
        var weight = 3
        if (normalizedAverage != null) {
            points += ((90.0 - normalizedAverage) / 60.0).coerceIn(0.0, 1.0) * 5
            weight += 5
        }
        if (winRate != null) {
            points += winRate * 2
            weight += 2
        }
        val score = (points * 100 / weight).roundToInt().coerceIn(0, 100)
        val (title, comment) = when {
            score >= 85 -> "天选欧皇" to "金光来得快，连派蒙都想借点好运。"
            score >= 65 -> "欧气满满" to "这段祈愿旅程，惊喜来得格外勤。"
            score >= 45 -> "稳健旅行者" to "有惊喜也有等待，旅途节奏刚刚好。"
            score >= 30 -> "小非怡情" to "金光偶尔迟到，记得量力而行。"
            else -> "保底常客" to "等待有点久，攒好原石再出发。"
        }
        return GachaLuckRating(score, title, comment, average, winRate)
    }

    private val monthPrefix = Regex("""^[0-9]{4}-(?:0[1-9]|1[0-2])(?:-|$)""")

    /** 只统计有记录的月份；缺失或无效月份的记录仍保留在流水和总览中。 */
    fun monthly(records: List<GachaRecord>, limit: Int = Int.MAX_VALUE): List<GachaMonthlyBucket> {
        if (limit <= 0) return emptyList()
        val months = mutableMapOf<String, GachaMonthlyBucket>()
        for (record in records) {
            if (!monthPrefix.containsMatchIn(record.time)) continue
            val month = record.time.take(7)
            val bucket = months[month] ?: GachaMonthlyBucket(month, 0, 0, 0)
            months[month] = bucket.copy(
                totalPulls = bucket.totalPulls + 1,
                fiveStars = bucket.fiveStars + if (record.rankType == 5) 1 else 0,
                fourStars = bucket.fourStars + if (record.rankType == 4) 1 else 0,
            )
        }
        return months.values.sortedBy { it.month }.takeLast(limit)
    }

    /** 使用同一批记录的汇总，沿用 UIGF 解析器的小保底判定与同秒排序。 */
    fun history(records: List<GachaRecord>, summary: GachaAccountSummary): List<GachaHistoryEntry> {
        val gold = summary.pools.flatMap { it.fiveStarHistory }.associateBy { it.record }
        val sincePurple = IntArray(GachaPoolType.entries.size)
        val chronological = records.sortedWith(
            compareBy<GachaRecord> { it.time }.thenBy { it.id.toLongOrNull() ?: 0L }.thenBy { it.id },
        )
        return chronological.map { record ->
            val pool = GachaPoolType.fromUigfCode(record.uigfGachaType)
            val count = ++sincePurple[pool.ordinal]
            if (record.rankType >= 4) sincePurple[pool.ordinal] = 0
            val pull = if (record.rankType == 5) gold[record] else null
            GachaHistoryEntry(
                record, pool,
                pityUsed = if (record.rankType == 4) count else pull?.pityUsed,
                isStandardLoss = pull?.isStandardLoss == true,
            )
        }.asReversed()
    }

    fun filter(entries: List<GachaHistoryEntry>, filter: GachaHistoryFilter): List<GachaHistoryEntry> {
        val keyword = filter.keyword.trim()
        if (keyword.isEmpty() && filter.pool == null && filter.rank == null && filter.itemType == null) return entries
        return entries.filter { entry ->
            (filter.pool == null || filter.pool == entry.pool) &&
                (filter.rank == null || filter.rank == entry.record.rankType) &&
                (filter.itemType == null || filter.itemType.matches(entry.record.itemType.trim())) &&
                entry.record.name.contains(keyword, ignoreCase = true)
        }
    }
}
