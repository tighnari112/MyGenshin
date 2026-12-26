package com.mygenshin.core.model

import kotlin.math.ceil

data class MaterialDeficit(
    val materialId: Int,
    val name: String,
    val icon: String,
    val rarity: Rarity,
    val requiredCount: Int,
    val ownedCount: Int,
    val craftedFromLowerCount: Int,
    val remainingDeficit: Int,
    val targetNames: List<String>,
)

enum class FarmingSource(val displayName: String) {
    TALENT("天赋书"),
    WEAPON("武器突破材料"),
    WORLD_BOSS("世界 Boss"),
    WEEKLY_BOSS("周本"),
    MORA("摩拉地脉"),
    EXPERIENCE("经验地脉"),
}

data class ResinBreakdown(val source: FarmingSource, val resin: Int, val share: Double)

data class FarmingDomain(
    val domainName: String,
    val targetNames: List<String>,
    val deficits: List<MaterialDeficit>,
)

data class WeeklyFarmingDay(
    val dayOfWeek: DayOfWeekKey,
    val domains: List<FarmingDomain>,
    val fallback: String = if (domains.isEmpty()) "世界 Boss / 摩拉经验地脉 / 圣遗物" else "",
)

data class BuildPlanResinSchedule(
    val materials: List<MaterialDeficit>,
    val totalResinNeeded: Int,
    val estimatedDays: Int,
    val resinBreakdown: List<ResinBreakdown>,
    val weeklySchedule: List<WeeklyFarmingDay>,
)

object BuildPlanResinScheduler {
    private data class Family(val source: FarmingSource, val series: String)

    private fun MaterialRequirement.source(): FarmingSource? = when {
        materialId == BuildPlanCalculator.MORA_ITEM_ID || name == "摩拉" -> FarmingSource.MORA
        materialId in 104001..104003 || "经验书" in category || "角色经验" in category -> FarmingSource.EXPERIENCE
        "周本" in category || "周常" in category || category.contains("weekly", ignoreCase = true) ->
            FarmingSource.WEEKLY_BOSS
        materialId in 113000..113999 -> if (rarity == Rarity.FIVE) FarmingSource.WEEKLY_BOSS else FarmingSource.WORLD_BOSS
        category.contains("boss", ignoreCase = true) || "首领" in category -> FarmingSource.WORLD_BOSS
        "武器突破" in category || materialId in 114000..114999 -> FarmingSource.WEAPON
        materialId == 104319 -> null // Crown of Insight
        name.endsWith("的教导") || name.endsWith("的指引") || name.endsWith("的哲学") -> FarmingSource.TALENT
        rarity.stars in 2..4 && ("天赋" in category || materialId in 104301..104399) -> FarmingSource.TALENT
        else -> null // Ores, local specialties, crowns and ordinary enemy drops cost no resin.
    }

    private fun MaterialRequirement.family(): Family? {
        val source = source()
        if (source != FarmingSource.TALENT && source != FarmingSource.WEAPON) return null
        // Without a localized series prefix, use the base ID of the consecutive tiers.
        val prefix = name.substringBeforeLast("的", "").ifBlank { (materialId - rarity.stars + 2).toString() }
        return Family(source, prefix)
    }

    private fun WikiMaterial.asRequirement(count: Int, fallbackCategory: String = "") = MaterialRequirement(
        id, name, icon, rarity, count,
        typeDisplayName.ifBlank { fallbackCategory.ifBlank { GenshinTextFormatter.materialTypeDisplayName(type) } },
    )

    private fun requirements(plans: List<BuildPlan>, materialsById: Map<Int, WikiMaterial>) =
        BuildPlanCalculator.aggregatePlans(plans).filter { it.count > 0 }.map { req ->
            materialsById[req.materialId]?.asRequirement(req.count, req.category) ?: req
        }

    fun applyAlchemyAndInventory(
        plans: List<BuildPlan>,
        materialsById: Map<Int, WikiMaterial>,
        ownedInventory: Map<Int, Int>,
    ): List<MaterialDeficit> = deficits(plans, requirements(plans, materialsById), materialsById, ownedInventory)

    private fun deficits(
        plans: List<BuildPlan>,
        required: List<MaterialRequirement>,
        materialsById: Map<Int, WikiMaterial>,
        ownedInventory: Map<Int, Int>,
    ): List<MaterialDeficit> {
        fun owned(id: Int) = ownedInventory[id]?.coerceAtLeast(0) ?: 0
        val targets = mutableMapOf<Int, MutableSet<String>>()
        for (plan in plans) for (req in plan.requirements) {
            if (req.count > 0) targets.getOrPut(req.materialId) { linkedSetOf() } += plan.targetName
        }
        // Include inventory-only tiers even if no target directly requires them.
        val all = required.associateByTo(mutableMapOf()) { it.materialId }
        for (id in ownedInventory.keys) {
            if (id !in all && owned(id) > 0) materialsById[id]?.let { all[id] = it.asRequirement(0) }
        }
        val crafted = mutableMapOf<Int, Int>()
        for ((family, series) in all.values.groupBy { it.family() }) {
            if (family == null) continue
            val tiers = series.groupBy { it.rarity.stars }
            var carry = 0
            val maxStars = if (family.source == FarmingSource.TALENT) 4 else 5
            for (stars in 2..maxStars) {
                val tier = tiers[stars]
                // Never spend a surplus twice if metadata contains ambiguous recipes.
                if (tier != null && tier.size > 1) {
                    carry = 0
                    continue
                }
                val item = tier?.single()
                if (item != null) {
                    crafted[item.materialId] = carry
                    carry = (carry + owned(item.materialId) - item.count).coerceAtLeast(0)
                }
                carry /= 3
            }
        }
        return required.map { req ->
            val id = req.materialId
            val combined = crafted[id] ?: 0
            MaterialDeficit(
                materialId = id,
                name = req.name,
                icon = req.icon,
                rarity = req.rarity,
                requiredCount = req.count,
                ownedCount = owned(id),
                craftedFromLowerCount = combined,
                remainingDeficit = (req.count - owned(id) - combined).coerceAtLeast(0),
                targetNames = targets[id].orEmpty().toList(),
            )
        }
    }

    /** Days measure resin only. The weekly list shows farming opportunities, not a second demand ledger. */
    fun computeSchedule(
        plans: List<BuildPlan>,
        dailyDomains: List<DailyDomain>,
        materialsById: Map<Int, WikiMaterial>,
        ownedInventory: Map<Int, Int>,
        dailyResinBudget: Int = 180,
    ): BuildPlanResinSchedule {
        require(dailyResinBudget > 0) { "Daily resin budget must be positive" }
        val required = requirements(plans, materialsById)
        val materials = deficits(plans, required, materialsById, ownedInventory)
        val byId = required.associateBy { it.materialId }
        val missing = materials.filter { it.remainingDeficit > 0 }
        val costs = missing.groupBy { byId.getValue(it.materialId).source() }.mapNotNull { (source, items) ->
            if (source == null) return@mapNotNull null
            source to resinCost(source, items, byId)
        }
        val total = costs.sumOf { it.second }
        return BuildPlanResinSchedule(
            materials = materials,
            totalResinNeeded = total,
            estimatedDays = ceil(total.toDouble() / dailyResinBudget).toInt(),
            resinBreakdown = costs.map { (source, cost) -> ResinBreakdown(source, cost, cost.toDouble() / total) },
            weeklySchedule = week(dailyDomains, missing, byId, materialsById),
        )
    }

    private fun resinCost(
        source: FarmingSource,
        items: List<MaterialDeficit>,
        byId: Map<Int, MaterialRequirement>,
    ): Int = when (source) {
        FarmingSource.TALENT, FarmingSource.WEAPON -> {
            // One run drops several tiers together. Round only once per series.
            items.groupBy { byId.getValue(it.materialId).family() }.values.sumOf { series ->
                val green = series.sumOf { it.remainingDeficit.toLong() * greenUnits(it.rarity) }
                ceil(green / 19.8).toInt() * 20
            }
        }
        FarmingSource.WORLD_BOSS -> items.sumOf { ceil(it.remainingDeficit / 2.55).toInt() * 40 }
        FarmingSource.WEEKLY_BOSS -> {
            // Assume three discounted claims available, without counting future resets.
            val runs = items.sumOf { ceil(it.remainingDeficit / 2.4).toInt() }
            minOf(3, runs) * 30 + (runs - 3).coerceAtLeast(0) * 60
        }
        FarmingSource.MORA -> ceil(items.sumOf { it.remainingDeficit } / 60_000.0).toInt() * 20
        FarmingSource.EXPERIENCE -> {
            val exp = items.sumOf {
                val unit = when (it.materialId) {
                    104001 -> 1_000L
                    104002 -> 5_000L
                    else -> 20_000L
                }
                it.remainingDeficit * unit
            }
            ceil(exp / 122_500.0).toInt() * 20
        }
    }

    private fun greenUnits(rarity: Rarity) = when (rarity) {
        Rarity.FIVE -> 27
        Rarity.FOUR -> 9
        Rarity.THREE -> 3
        else -> 1
    }

    private fun week(
        domains: List<DailyDomain>,
        missing: List<MaterialDeficit>,
        required: Map<Int, MaterialRequirement>,
        materials: Map<Int, WikiMaterial>,
    ): List<WeeklyFarmingDay> {
        val byFamily = missing.groupBy { required.getValue(it.materialId).family() }
        val matches = domains.mapNotNull { domain ->
            val needs = domain.rewardMaterialIds.mapNotNull { id ->
                (required[id] ?: materials[id]?.asRequirement(0))?.family()
            }.distinct().flatMap { byFamily[it].orEmpty() }
            if (needs.isEmpty()) null else domain to needs
        }
        return DayOfWeekKey.entries.map { day ->
            val open = matches.filter { (domain, _) ->
                day == DayOfWeekKey.SUNDAY ||
                    (domain.dayOfWeek != DayOfWeekKey.SUNDAY && domain.dayOfWeek.ordinal % 3 == day.ordinal % 3)
            }
            val recommendations = open.groupBy { it.first.name }.map { (name, entries) ->
                val needs = entries.flatMap { it.second }.distinctBy { it.materialId }
                FarmingDomain(name, needs.flatMap { it.targetNames }.distinct(), needs)
            }
            WeeklyFarmingDay(day, recommendations)
        }
    }
}
