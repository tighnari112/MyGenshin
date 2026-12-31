package com.mygenshin.feature.today

import androidx.compose.runtime.Immutable
import com.mygenshin.core.model.BuildPlan
import com.mygenshin.core.model.BuildPlanResinScheduler
import com.mygenshin.core.model.BuildPlanTargetType
import com.mygenshin.core.model.DailyDomain
import com.mygenshin.core.model.DayOfWeekKey
import com.mygenshin.core.model.ElementType
import com.mygenshin.core.model.Rarity
import com.mygenshin.core.model.WikiMaterial
import java.time.DayOfWeek
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter

enum class TodayDomainCategory(val displayName: String) {
    TALENT("天赋秘境"),
    WEAPON("武器秘境"),
    OTHER("其他秘境"),
}

fun cleanDomainDisplayName(rawName: String): String {
    val trimmed = rawName.trim()
    val prefixes = listOf(
        "精通秘境：",
        "精通秘境:",
        "炼武秘境：",
        "炼武秘境:",
        "祝圣秘境：",
        "祝圣秘境:",
    )
    for (prefix in prefixes) {
        if (trimmed.startsWith(prefix)) {
            return trimmed.removePrefix(prefix).trim()
        }
    }
    return trimmed
}

private val EVENT_TIME_FORMATTER: DateTimeFormatter =
    DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")

private val GENSHIN_CN_ZONE: ZoneId = ZoneId.of("Asia/Shanghai")
private const val GENSHIN_DAILY_RESET_HOUR: Long = 4L

fun formatEventCountdown(
    endTimeRaw: String,
    now: LocalDateTime = LocalDateTime.now(GENSHIN_CN_ZONE),
): String {
    if (endTimeRaw.isBlank()) return "进行中"
    val end = runCatching { LocalDateTime.parse(endTimeRaw.trim(), EVENT_TIME_FORMATTER) }
        .getOrNull() ?: return "进行中"
    val duration = Duration.between(now, end)
    if (duration.isNegative || duration.isZero) return "已结束"
    val days = duration.toDays()
    val hours = duration.toHours() % 24
    return when {
        days >= 1 -> "剩余 ${days} 天"
        hours >= 1 -> "剩余 ${hours} 小时"
        else -> "即将结束"
    }
}

@Immutable
data class TodayPlanTarget(
    val targetType: BuildPlanTargetType,
    val targetId: String,
    val targetName: String,
    val targetIcon: String,
    val rarity: Rarity,
    val element: ElementType? = null,
)

@Immutable
data class TodayMatchedMaterial(
    val materialId: Int,
    val name: String,
    val icon: String,
    val rarity: Rarity,
    val category: String,
    val totalCount: Int,
    val targets: List<TodayPlanTarget>,
    val domains: List<DailyDomain>,
)

@Immutable
data class TodayOpenDomain(
    val domain: DailyDomain,
    val category: TodayDomainCategory,
    val materials: List<WikiMaterial>,
)

@Immutable
data class TodayMatchResult(
    val openDomains: List<TodayOpenDomain>,
    val matchedMaterials: List<TodayMatchedMaterial>,
)

fun dayOfWeekKeyOf(date: LocalDate): DayOfWeekKey {
    val dow: DayOfWeek = date.dayOfWeek
    return when (dow) {
        DayOfWeek.MONDAY -> DayOfWeekKey.MONDAY
        DayOfWeek.TUESDAY -> DayOfWeekKey.TUESDAY
        DayOfWeek.WEDNESDAY -> DayOfWeekKey.WEDNESDAY
        DayOfWeek.THURSDAY -> DayOfWeekKey.THURSDAY
        DayOfWeek.FRIDAY -> DayOfWeekKey.FRIDAY
        DayOfWeek.SATURDAY -> DayOfWeekKey.SATURDAY
        DayOfWeek.SUNDAY -> DayOfWeekKey.SUNDAY
    }
}

fun genshinServerDate(now: Instant = Instant.now()): LocalDate =
    now.atZone(GENSHIN_CN_ZONE).minusHours(GENSHIN_DAILY_RESET_HOUR).toLocalDate()

fun todayDayOfWeek(now: Instant = Instant.now()): DayOfWeekKey =
    dayOfWeekKeyOf(genshinServerDate(now))

/**
 * Pure matcher combining the selected weekday's open domains, the user's build plans
 * and wiki material metadata. Sunday is treated as all-open and deduplicated by domain.
 */
object TodayDomainMatcher {

    fun match(
        day: DayOfWeekKey,
        domains: List<DailyDomain>,
        plans: List<BuildPlan>,
        materials: List<WikiMaterial>,
        ownedInventory: Map<Int, Int> = emptyMap(),
    ): TodayMatchResult {
        val materialById = materials.associateBy { it.id }
        val openDomains = selectOpenDomains(day, domains)
        val openDomainCards = openDomains
            .map { domain ->
                val rewards = domain.rewardMaterialIds.mapNotNull { materialById[it] }
                TodayOpenDomain(
                    domain = domain,
                    category = classifyDomain(domain, rewards),
                    materials = rewards,
                )
            }
            .sortedWith(
                compareBy<TodayOpenDomain> { it.category.ordinal }
                    .thenBy { it.domain.cityId }
                    .thenBy { it.domain.name },
            )

        if (plans.isEmpty()) {
            return TodayMatchResult(
                openDomains = openDomainCards,
                matchedMaterials = emptyList(),
            )
        }

        val remainingByMaterialId: Map<Int, Int>? = if (ownedInventory.isNotEmpty()) {
            BuildPlanResinScheduler.applyAlchemyAndInventory(
                plans = plans,
                materialsById = materialById,
                ownedInventory = ownedInventory,
            ).associate { it.materialId to it.remainingDeficit }
        } else {
            null
        }

        val accumulators = LinkedHashMap<Int, MaterialAccumulator>()
        for (plan in plans) {
            for (requirement in plan.requirements) {
                val droppingDomains = openDomains.filter { requirement.materialId in it.rewardMaterialIds }
                if (droppingDomains.isEmpty()) continue
                if (remainingByMaterialId != null && (remainingByMaterialId[requirement.materialId] ?: 0) <= 0) {
                    continue
                }

                val acc = accumulators.getOrPut(requirement.materialId) {
                    val wikiMaterial = materialById[requirement.materialId]
                    MaterialAccumulator(
                        materialId = requirement.materialId,
                        name = wikiMaterial?.name?.takeIf { it.isNotBlank() } ?: requirement.name,
                        icon = wikiMaterial?.icon?.takeIf { it.isNotBlank() } ?: requirement.icon,
                        rarity = wikiMaterial?.rarity ?: requirement.rarity,
                        category = wikiMaterial?.typeDisplayName?.takeIf { it.isNotBlank() } ?: requirement.category,
                    )
                }
                acc.totalCount += requirement.count
                acc.targets.putIfAbsent(
                    "${plan.targetType.name}:${plan.targetId}",
                    TodayPlanTarget(
                        targetType = plan.targetType,
                        targetId = plan.targetId,
                        targetName = plan.targetName,
                        targetIcon = plan.targetIcon,
                        rarity = plan.rarity,
                        element = plan.element,
                    ),
                )
                droppingDomains.forEach { domain ->
                    acc.domains.putIfAbsent("${domain.id}:${domain.name}:${domain.cityId}", domain)
                }
            }
        }

        val matched = accumulators.values.mapNotNull { acc ->
            val effectiveCount = remainingByMaterialId?.get(acc.materialId) ?: acc.totalCount
            if (effectiveCount <= 0) return@mapNotNull null
            TodayMatchedMaterial(
                materialId = acc.materialId,
                name = acc.name,
                icon = acc.icon,
                rarity = acc.rarity,
                category = acc.category,
                totalCount = effectiveCount,
                targets = acc.targets.values.toList(),
                domains = acc.domains.values.toList(),
            )
        }
        return TodayMatchResult(
            openDomains = openDomainCards,
            matchedMaterials = matched,
        )
    }

    private fun selectOpenDomains(day: DayOfWeekKey, domains: List<DailyDomain>): List<DailyDomain> {
        val selected = if (day == DayOfWeekKey.SUNDAY) {
            domains
        } else {
            domains.filter { it.dayOfWeek == day }
        }
        return selected.distinctBy { Triple(it.id, it.name, it.cityId) }
    }

    private fun classifyDomain(domain: DailyDomain, rewards: List<WikiMaterial>): TodayDomainCategory {
        val isTalent = rewards.any { material ->
            material.type.contains("talent", ignoreCase = true) ||
                material.typeDisplayName.contains("天赋")
        }
        if (isTalent) return TodayDomainCategory.TALENT
        val isWeapon = rewards.any { material ->
            material.type.contains("weapon", ignoreCase = true) ||
                material.typeDisplayName.contains("武器突破") ||
                material.typeDisplayName.contains("武器强化")
        }
        if (isWeapon) return TodayDomainCategory.WEAPON
        return when {
            domain.name.contains("天赋") -> TodayDomainCategory.TALENT
            domain.name.contains("武器") -> TodayDomainCategory.WEAPON
            else -> TodayDomainCategory.OTHER
        }
    }

    private class MaterialAccumulator(
        val materialId: Int,
        val name: String,
        val icon: String,
        val rarity: Rarity,
        val category: String,
    ) {
        var totalCount: Int = 0
        val targets: LinkedHashMap<String, TodayPlanTarget> = LinkedHashMap()
        val domains: LinkedHashMap<String, DailyDomain> = LinkedHashMap()
    }
}
