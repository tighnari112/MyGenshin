package com.mygenshin.core.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BuildPlanResinSchedulerTest {
    private val scheduler = BuildPlanResinScheduler

    private fun material(id: Int, name: String, rarity: Rarity, category: String = "") =
        WikiMaterial(id, name, "", category, rarity, "", "")

    private val materials = listOf(
        material(104301, "「自由」的教导", Rarity.TWO),
        material(104302, "「自由」的指引", Rarity.THREE),
        material(104303, "「自由」的哲学", Rarity.FOUR),
        material(104304, "「抗争」的教导", Rarity.TWO),
        material(114001, "高塔孤王的破瓦", Rarity.TWO, "武器突破素材"),
        material(114004, "高塔孤王的碎梦", Rarity.FIVE, "武器突破素材"),
        material(113001, "飓风之种", Rarity.FOUR, "角色培养素材"),
        material(113003, "东风之翎", Rarity.FIVE, "天赋培养素材"),
        material(202, "摩拉", Rarity.THREE),
        material(104003, "大英雄的经验", Rarity.FOUR),
        material(104013, "精锻用魔矿", Rarity.THREE),
    ).associateBy { it.id }

    private fun plan(name: String, vararg items: Pair<Int, Int>) = BuildPlan(
        targetType = BuildPlanTargetType.CHARACTER, targetId = name, targetName = name, targetIcon = "",
        rarity = Rarity.FIVE,
        requirements = items.map { (id, count) ->
            val mat = materials.getValue(id)
            MaterialRequirement(id, mat.name, "", mat.rarity, count, mat.typeDisplayName)
        },
    )

    @Test
    fun `reserve combined needs before carrying surplus across two tiers`() {
        val plans = listOf(
            plan("甲", 104301 to 2, 104302 to 2, 104303 to 4),
            plan("乙", 104301 to 1, 104303 to 1),
        )
        val inventory = mapOf(104301 to 26, 104302 to 1, 104303 to 1, 104304 to 90)
        val rows = scheduler.applyAlchemyAndInventory(plans, materials, inventory).associateBy { it.materialId }
        assertEquals(3, rows.size)
        assertEquals(3, rows.getValue(104301).requiredCount)
        assertEquals(7, rows.getValue(104302).craftedFromLowerCount)
        assertEquals(0, rows.getValue(104302).remainingDeficit)
        val purple = rows.getValue(104303)
        assertEquals(5, purple.requiredCount)
        assertEquals(1, purple.ownedCount)
        assertEquals(2, purple.craftedFromLowerCount)
        assertEquals(2, purple.remainingDeficit)
        assertEquals(listOf("甲", "乙"), purple.targetNames)
    }

    @Test
    fun `inventory-only weapon tier can craft through absent intermediate tiers`() {
        val plans = listOf(plan("剑", 114004 to 2))
        val row = scheduler.applyAlchemyAndInventory(plans, materials, mapOf(114001 to 53)).single()
        assertEquals(1, row.craftedFromLowerCount)
        assertEquals(1, row.remainingDeficit)
        val schedule = scheduler.computeSchedule(plans, emptyList(), materials, mapOf(114001 to 54))
        assertEquals(0, schedule.totalResinNeeded)
        assertEquals(0, schedule.estimatedDays)
        assertTrue(schedule.resinBreakdown.isEmpty())
        assertTrue(schedule.weeklySchedule.all { it.domains.isEmpty() })
    }

    @Test
    fun `open pairs and Sunday include only farms with deficits and merge duplicate rewards`() {
        val domains = listOf(
            DailyDomain(1, DayOfWeekKey.MONDAY, "忘却之峡", 1, "蒙德", listOf(104301, 104302)),
            DailyDomain(1, DayOfWeekKey.THURSDAY, "忘却之峡", 1, "蒙德", listOf(104303)),
            DailyDomain(2, DayOfWeekKey.FRIDAY, "塞西莉亚苗圃", 1, "蒙德", listOf(114004)),
            DailyDomain(3, DayOfWeekKey.WEDNESDAY, "忘却之峡", 1, "蒙德", listOf(104304)),
        )
        val plans = listOf(
            plan("甲", 104303 to 4, 104304 to 2),
            plan("乙", 104303 to 3),
            plan("剑", 114004 to 1).copy(targetType = BuildPlanTargetType.WEAPON),
        )
        val result = scheduler.computeSchedule(plans, domains, materials, mapOf(104303 to 2, 104304 to 2))
        val week = result.weeklySchedule
        assertEquals(DayOfWeekKey.entries, week.map { it.dayOfWeek })
        assertEquals(listOf(1, 1, 0, 1, 1, 0, 2), week.map { it.domains.size })
        val monday = week.first().domains.single()
        assertEquals("忘却之峡", monday.domainName)
        assertEquals(listOf("甲", "乙"), monday.targetNames)
        assertEquals(5, monday.deficits.single().remainingDeficit)
        assertEquals(monday, week[3].domains.single())
        assertEquals(listOf("剑"), week[1].domains.single().targetNames)
        assertTrue(week[2].fallback.contains("圣遗物"))
        assertEquals(100, result.totalResinNeeded)
    }

    @Test
    fun `costs round by farm and apply only three weekly discounts`() {
        val plans = listOf(
            plan("甲", 104301 to 1, 104302 to 3, 104303 to 1, 114004 to 1, 113001 to 5,
                113003 to 9, 202 to 60_001, 104003 to 7, 104013 to 50),
        )
        val result = scheduler.computeSchedule(plans, emptyList(), materials, mapOf(202 to 1), dailyResinBudget = 175)
        val costs = result.resinBreakdown.associate { it.source to it.resin }
        assertEquals(20, costs[FarmingSource.TALENT])
        assertEquals(40, costs[FarmingSource.WEAPON])
        assertEquals(80, costs[FarmingSource.WORLD_BOSS])
        assertEquals(150, costs[FarmingSource.WEEKLY_BOSS])
        assertEquals(20, costs[FarmingSource.MORA])
        assertEquals(40, costs[FarmingSource.EXPERIENCE])
        assertEquals(350, result.totalResinNeeded)
        assertEquals(2, result.estimatedDays)
        assertEquals(1.0, result.resinBreakdown.sumOf { it.share }, 1e-12)
        assertEquals(3, scheduler.computeSchedule(plans, emptyList(), emptyMap(), emptyMap()).estimatedDays)
    }
}
