package com.mygenshin.feature.today

import com.mygenshin.core.model.BuildPlan
import com.mygenshin.core.model.BuildPlanTargetType
import com.mygenshin.core.model.DailyDomain
import com.mygenshin.core.model.DayOfWeekKey
import com.mygenshin.core.model.ElementType
import com.mygenshin.core.model.MaterialRequirement
import com.mygenshin.core.model.Rarity
import com.mygenshin.core.model.WikiMaterial
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneOffset
import java.time.ZonedDateTime

class TodayDomainMatcherTest {

    private val talentBookTeachings = WikiMaterial(
        id = 104326,
        name = "「天光」的教导",
        type = "characterTalentMaterial",
        typeDisplayName = "天赋培养素材",
        rarity = Rarity.FOUR,
        icon = "UI_ItemIcon_104326",
        route = "Teachings of Light",
    )

    private val talentBookGuide = WikiMaterial(
        id = 104327,
        name = "「天光」的指引",
        type = "characterTalentMaterial",
        typeDisplayName = "天赋培养素材",
        rarity = Rarity.FOUR,
        icon = "UI_ItemIcon_104327",
        route = "Guide to Light",
    )

    private val weaponAscension = WikiMaterial(
        id = 114501,
        name = "狮牙斗士的枷锁",
        type = "weaponAscensionMaterial",
        typeDisplayName = "武器突破素材",
        rarity = Rarity.FOUR,
        icon = "UI_ItemIcon_114501",
        route = "Lion's Fetters",
    )

    private val materials = listOf(talentBookTeachings, talentBookGuide, weaponAscension)

    private val mondayTalentDomain = DailyDomain(
        id = 1,
        dayOfWeek = DayOfWeekKey.MONDAY,
        name = "忘却之峡",
        cityId = 1,
        cityName = "蒙德",
        rewardMaterialIds = listOf(104326, 104327),
    )

    private val mondayWeaponDomain = DailyDomain(
        id = 2,
        dayOfWeek = DayOfWeekKey.MONDAY,
        name = "塞西莉亚苗圃",
        cityId = 1,
        cityName = "蒙德",
        rewardMaterialIds = listOf(114501),
    )

    private val tuesdayTalentDomain = mondayTalentDomain.copy(dayOfWeek = DayOfWeekKey.TUESDAY)

    private val fridayWeaponDomain = mondayWeaponDomain.copy(dayOfWeek = DayOfWeekKey.FRIDAY)

    private val characterPlan = BuildPlan(
        id = 1L,
        targetType = BuildPlanTargetType.CHARACTER,
        targetId = "10000052",
        targetName = "雷电将军",
        targetIcon = "UI_AvatarIcon_Shougun",
        rarity = Rarity.FIVE,
        element = ElementType.ELECTRO,
        currentLevel = 80,
        targetLevel = 90,
        requirements = listOf(
            MaterialRequirement(
                materialId = 104326,
                name = "「天光」的教导",
                icon = "UI_ItemIcon_104326",
                rarity = Rarity.FOUR,
                count = 3,
                category = "天赋培养素材",
            ),
            MaterialRequirement(
                materialId = 114501,
                name = "狮牙斗士的枷锁",
                icon = "UI_ItemIcon_114501",
                rarity = Rarity.FOUR,
                count = 2,
                category = "武器突破素材",
            ),
            MaterialRequirement(
                materialId = 202,
                name = "摩拉",
                icon = "UI_ItemIcon_202",
                rarity = Rarity.THREE,
                count = 100_000,
                category = "货币",
            ),
        ),
    )

    private val weaponPlan = BuildPlan(
        id = 2L,
        targetType = BuildPlanTargetType.WEAPON,
        targetId = "11509",
        targetName = "薙草之稻光",
        targetIcon = "UI_EquipIcon_Pole_Narukami",
        rarity = Rarity.FIVE,
        currentLevel = 1,
        targetLevel = 90,
        requirements = listOf(
            MaterialRequirement(
                materialId = 104326,
                name = "「天光」的教导",
                icon = "UI_ItemIcon_104326",
                rarity = Rarity.FOUR,
                count = 2,
                category = "天赋培养素材",
            ),
            MaterialRequirement(
                materialId = 104327,
                name = "「天光」的指引",
                icon = "UI_ItemIcon_104327",
                rarity = Rarity.FOUR,
                count = 5,
                category = "天赋培养素材",
            ),
        ),
    )

    @Test
    fun `matches open domains with multiple plans and merges duplicate material counts`() {
        val result = TodayDomainMatcher.match(
            day = DayOfWeekKey.MONDAY,
            domains = listOf(mondayTalentDomain, mondayWeaponDomain, tuesdayTalentDomain),
            plans = listOf(characterPlan, weaponPlan),
            materials = materials,
        )

        assertEquals(2, result.openDomains.size)
        assertEquals(TodayDomainCategory.TALENT, result.openDomains[0].category)
        assertEquals("忘却之峡", result.openDomains[0].domain.name)
        assertEquals(TodayDomainCategory.WEAPON, result.openDomains[1].category)
        assertEquals("塞西莉亚苗圃", result.openDomains[1].domain.name)

        val matchedById = result.matchedMaterials.associateBy { it.materialId }
        assertEquals(3, matchedById.size)
        assertNull(matchedById[202])

        val teachings = matchedById.getValue(104326)
        assertEquals("「天光」的教导", teachings.name)
        assertEquals(5, teachings.totalCount)
        assertEquals(listOf("雷电将军", "薙草之稻光"), teachings.targets.map { it.targetName })
        assertEquals(listOf("忘却之峡"), teachings.domains.map { it.name })

        val guide = matchedById.getValue(104327)
        assertEquals(5, guide.totalCount)
        assertEquals(listOf("薙草之稻光"), guide.targets.map { it.targetName })
        assertEquals(listOf("忘却之峡"), guide.domains.map { it.name })

        val weapon = matchedById.getValue(114501)
        assertEquals(2, weapon.totalCount)
        assertEquals(listOf("雷电将军"), weapon.targets.map { it.targetName })
        assertEquals(listOf("塞西莉亚苗圃"), weapon.domains.map { it.name })
    }

    @Test
    fun `no plans returns open domains with no matched materials`() {
        val result = TodayDomainMatcher.match(
            day = DayOfWeekKey.MONDAY,
            domains = listOf(mondayTalentDomain, mondayWeaponDomain),
            plans = emptyList(),
            materials = materials,
        )

        assertEquals(2, result.openDomains.size)
        assertTrue(result.matchedMaterials.isEmpty())
    }

    @Test
    fun `sunday opens all domains and deduplicates repeated entries`() {
        val result = TodayDomainMatcher.match(
            day = DayOfWeekKey.SUNDAY,
            domains = listOf(
                mondayTalentDomain,
                mondayWeaponDomain,
                tuesdayTalentDomain,
                fridayWeaponDomain,
            ),
            plans = listOf(characterPlan, weaponPlan),
            materials = materials,
        )

        assertEquals(2, result.openDomains.size)
        assertEquals(listOf(1, 2), result.openDomains.map { it.domain.id }.sorted())

        val teachings = result.matchedMaterials.first { it.materialId == 104326 }
        assertEquals(5, teachings.totalCount)
        assertEquals(listOf("忘却之峡"), teachings.domains.map { it.name })
        assertEquals(2, teachings.targets.size)
    }

    @Test
    fun `selected day without open domains yields empty result`() {
        val result = TodayDomainMatcher.match(
            day = DayOfWeekKey.WEDNESDAY,
            domains = listOf(mondayTalentDomain, mondayWeaponDomain),
            plans = listOf(characterPlan, weaponPlan),
            materials = materials,
        )

        assertTrue(result.openDomains.isEmpty())
        assertTrue(result.matchedMaterials.isEmpty())
    }

    @Test
    fun `dayOfWeekKeyOf maps java time day of week to domain enum`() {
        assertEquals(DayOfWeekKey.MONDAY, dayOfWeekKeyOf(LocalDate.of(2026, 12, 21)))
        assertEquals(DayOfWeekKey.SUNDAY, dayOfWeekKeyOf(LocalDate.of(2026, 12, 27)))
    }

    @Test
    fun `todayDayOfWeek switches at 04_00 UTC+8 Genshin server reset`() {
        val beforeReset = ZonedDateTime.of(2026, 12, 25, 3, 59, 59, 0, ZoneOffset.ofHours(8)).toInstant()
        val atReset = ZonedDateTime.of(2026, 12, 25, 4, 0, 0, 0, ZoneOffset.ofHours(8)).toInstant()
        // 2026-12-25 is Friday; before 04:00 UTC+8 is still Thursday in Genshin CN
        assertEquals(DayOfWeekKey.THURSDAY, todayDayOfWeek(beforeReset))
        assertEquals(DayOfWeekKey.FRIDAY, todayDayOfWeek(atReset))
    }

    @Test
    fun `cleanDomainDisplayName strips redundant category prefixes`() {
        assertEquals("冰封废渊", cleanDomainDisplayName("精通秘境：冰封废渊"))
        assertEquals("水光之城", cleanDomainDisplayName("炼武秘境：水光之城"))
        assertEquals("忘却之峡", cleanDomainDisplayName("忘却之峡"))
    }

    @Test
    fun `formatEventCountdown calculates days, hours and ended state`() {
        val now = java.time.LocalDateTime.of(2026, 12, 24, 12, 0, 0)
        assertEquals("剩余 5 天", formatEventCountdown("2026-12-29 12:00:00", now))
        assertEquals("剩余 6 小时", formatEventCountdown("2026-12-24 18:00:00", now))
        assertEquals("已结束", formatEventCountdown("2026-12-20 00:00:00", now))
    }
}
