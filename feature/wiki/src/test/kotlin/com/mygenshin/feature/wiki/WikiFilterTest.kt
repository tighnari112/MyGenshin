package com.mygenshin.feature.wiki

import com.mygenshin.core.model.ElementType
import com.mygenshin.core.model.Rarity
import com.mygenshin.core.model.WeaponType
import com.mygenshin.core.model.WikiArtifact
import com.mygenshin.core.model.WikiCharacter
import com.mygenshin.core.model.WikiMaterial
import com.mygenshin.core.model.WikiWeapon
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class WikiFilterTest {

    private fun character(
        id: String,
        name: String,
        element: ElementType,
        rarity: Rarity,
        region: String,
        regionDisplayName: String,
        release: Long,
        route: String = name,
    ) = WikiCharacter(
        id = id,
        name = name,
        element = element,
        weaponType = WeaponType.SWORD,
        rarity = rarity,
        region = region,
        regionDisplayName = regionDisplayName,
        specialProp = "FIGHT_PROP_CRITICAL",
        specialPropName = "暴击率",
        icon = "icon_$id",
        route = route,
        releaseTimestamp = release,
    )

    private val characters = listOf(
        character("1", "雷电将军", ElementType.ELECTRO, Rarity.FIVE, "INAZUMA", "稻妻", 100L, "Raiden Shogun"),
        character("2", "行秋", ElementType.HYDRO, Rarity.FOUR, "LIYUE", "璃月", 300L, "Xingqiu"),
        character("3", "纳西妲", ElementType.DENDRO, Rarity.FIVE, "SUMERU", "须弥", 200L, "Nahida"),
        character("4", "芙宁娜", ElementType.HYDRO, Rarity.FIVE, "FONTAINE", "枫丹", 150L, "Furina"),
    )

    private val weapons = listOf(
        WikiWeapon(
            id = 101,
            name = "天空之刃",
            weaponType = WeaponType.SWORD,
            rarity = Rarity.FIVE,
            specialProp = "FIGHT_PROP_CHARGE_EFFICIENCY",
            specialPropName = "元素充能效率",
            icon = "w1",
            route = "Skyward Blade",
        ),
        WikiWeapon(
            id = 103,
            name = "薙草之稻光",
            weaponType = WeaponType.POLEARM,
            rarity = Rarity.FIVE,
            specialProp = "FIGHT_PROP_CHARGE_EFFICIENCY",
            specialPropName = "元素充能效率",
            icon = "w2",
            route = "Engulfing Lightning",
        ),
        WikiWeapon(
            id = 102,
            name = "西风猎弓",
            weaponType = WeaponType.BOW,
            rarity = Rarity.FOUR,
            specialProp = "FIGHT_PROP_CHARGE_EFFICIENCY",
            specialPropName = "元素充能效率",
            icon = "w3",
            route = "Favonius Warbow",
        ),
    )

    private val materials = listOf(
        WikiMaterial(1, "天光教导", "characterTalentMaterial", "天赋培养素材", Rarity.TWO, "m1", "light"),
        WikiMaterial(2, "混沌机关", "weaponAscensionMaterial", "武器突破素材", Rarity.TWO, "m2", "chaos"),
        WikiMaterial(3, "慕风蘑菇", "localSpecialtyMondstadt", "蒙德区域特产", Rarity.ONE, "m3", "mushroom"),
        WikiMaterial(4, "大英雄的经验", "characterEXPMaterial", "角色经验素材", Rarity.FOUR, "m4", "wit"),
    )

    @Test
    fun `search supports chinese name english route initials and aliases`() {
        val byAlias = filterCharacters(characters, "雷神", WikiFilterState())
        assertEquals(listOf("雷电将军"), byAlias.map { it.name })

        val byAlias2 = filterCharacters(characters, "芙芙", WikiFilterState())
        assertEquals(listOf("芙宁娜"), byAlias2.map { it.name })

        val byRoute = filterCharacters(characters, "raiden", WikiFilterState())
        assertEquals(listOf("雷电将军"), byRoute.map { it.name })

        val byInitials = filterCharacters(characters, "xq", WikiFilterState())
        assertEquals(listOf("行秋"), byInitials.map { it.name })
    }

    @Test
    fun `character filters combine element rarity and region`() {
        val electro = filterCharacters(
            characters,
            "",
            WikiFilterState(selectedElements = setOf(ElementType.ELECTRO)),
        )
        assertEquals(listOf("雷电将军"), electro.map { it.name })

        val fiveStarHydro = filterCharacters(
            characters,
            "",
            WikiFilterState(
                selectedElements = setOf(ElementType.HYDRO),
                selectedRarities = setOf(Rarity.FIVE),
            ),
        )
        assertEquals(listOf("芙宁娜"), fiveStarHydro.map { it.name })

        val fontaine = filterCharacters(
            characters,
            "",
            WikiFilterState(selectedRegions = setOf("枫丹")),
        )
        assertEquals(listOf("芙宁娜"), fontaine.map { it.name })
    }

    @Test
    fun `character sorting supports rarity first newest and name`() {
        val rarityFirst = filterCharacters(characters, "", WikiFilterState(sortMode = WikiSortMode.RARITY_FIRST))
        assertEquals(
            listOf("纳西妲", "芙宁娜", "雷电将军", "行秋"),
            rarityFirst.map { it.name },
        )

        val newest = filterCharacters(characters, "", WikiFilterState(sortMode = WikiSortMode.NEWEST))
        assertEquals(
            listOf("行秋", "纳西妲", "芙宁娜", "雷电将军"),
            newest.map { it.name },
        )

        val byName = filterCharacters(characters, "", WikiFilterState(sortMode = WikiSortMode.NAME))
        assertEquals(
            characters.sortedBy { it.name }.map { it.name },
            byName.map { it.name },
        )
    }

    @Test
    fun `weapon filtering applies type and rarity and sorts correctly`() {
        val polearms = filterWeapons(
            weapons,
            "",
            WikiFilterState(selectedWeaponTypes = setOf(WeaponType.POLEARM)),
        )
        assertEquals(listOf("薙草之稻光"), polearms.map { it.name })

        val fourStar = filterWeapons(
            weapons,
            "",
            WikiFilterState(selectedRarities = setOf(Rarity.FOUR)),
        )
        assertEquals(listOf("西风猎弓"), fourStar.map { it.name })

        val rarityFirst = filterWeapons(weapons, "", WikiFilterState(sortMode = WikiSortMode.RARITY_FIRST))
        assertEquals(Rarity.FIVE, rarityFirst.first().rarity)
        assertEquals(Rarity.FOUR, rarityFirst.last().rarity)

        val newest = filterWeapons(weapons, "", WikiFilterState(sortMode = WikiSortMode.NEWEST))
        assertEquals(listOf(103, 102, 101), newest.map { it.id })

        val byName = filterWeapons(weapons, "", WikiFilterState(sortMode = WikiSortMode.NAME))
        assertEquals(weapons.sortedBy { it.name }.map { it.id }, byName.map { it.id })
    }

    @Test
    fun `artifact filtering applies query rarity and sorting`() {
        val artifacts = listOf(
            WikiArtifact(1, "绝缘之旗印", Rarity.FIVE, "2件套", "4件套", "a1", "Emblem of Severed Fate", sortOrder = 10),
            WikiArtifact(2, "战狂", Rarity.FOUR, "2件套", "4件套", "a2", "Berserker", sortOrder = 20),
            WikiArtifact(3, "翠绿之影", Rarity.FIVE, "2件套", "4件套", "a3", "Viridescent Venerer", sortOrder = 30),
        )
        val fiveStar = filterArtifacts(
            artifacts,
            "",
            WikiFilterState(selectedRarities = setOf(Rarity.FIVE)),
        )
        assertEquals(listOf("翠绿之影", "绝缘之旗印"), fiveStar.map { it.name })

        val newest = filterArtifacts(artifacts, "", WikiFilterState(sortMode = WikiSortMode.NEWEST))
        assertEquals(listOf(3, 2, 1), newest.map { it.id })

        val query = filterArtifacts(artifacts, "emblem", WikiFilterState())
        assertEquals(listOf(1), query.map { it.id })
    }

    @Test
    fun `material categories map and filter correctly`() {
        assertEquals("天赋素材", materialCategoryBucket("characterTalentMaterial", "天赋培养素材"))
        assertEquals("武器突破", materialCategoryBucket("weaponAscensionMaterial", "武器突破素材"))
        assertEquals("区域特产", materialCategoryBucket("localSpecialtyMondstadt", "蒙德区域特产"))
        assertEquals("角色培养", materialCategoryBucket("characterEXPMaterial", "角色经验素材"))

        val talents = filterMaterials(
            materials,
            "",
            WikiFilterState(selectedMaterialCategories = setOf("天赋素材")),
        )
        assertEquals(listOf(1), talents.map { it.id })

        val localSpecialties = filterMaterials(
            materials,
            "",
            WikiFilterState(selectedMaterialCategories = setOf("区域特产")),
        )
        assertEquals(listOf(3), localSpecialties.map { it.id })

        val all = filterMaterials(materials, "", WikiFilterState())
        assertEquals(4, all.size)
        assertEquals(Rarity.FOUR, all.first().rarity)
    }

    @Test
    fun `compare selection toggles and caps at three items`() {
        var selection = emptyList<String>()
        selection = toggleCompareSelection(selection, "a")
        selection = toggleCompareSelection(selection, "b")
        selection = toggleCompareSelection(selection, "c")
        assertEquals(listOf("a", "b", "c"), selection)

        selection = toggleCompareSelection(selection, "d")
        assertEquals(MAX_COMPARE_SELECTION, selection.size)
        assertEquals(listOf("a", "b", "c"), selection)

        selection = toggleCompareSelection(selection, "b")
        assertEquals(listOf("a", "c"), selection)

        selection = toggleCompareSelection(selection, "d")
        assertEquals(listOf("a", "c", "d"), selection)

        var weaponSelection = emptyList<Int>()
        weaponSelection = toggleWeaponCompareSelection(weaponSelection, 1)
        weaponSelection = toggleWeaponCompareSelection(weaponSelection, 2)
        weaponSelection = toggleWeaponCompareSelection(weaponSelection, 3)
        weaponSelection = toggleWeaponCompareSelection(weaponSelection, 4)
        assertEquals(listOf(1, 2, 3), weaponSelection)
        assertTrue(weaponSelection.size <= MAX_COMPARE_SELECTION)
        weaponSelection = toggleWeaponCompareSelection(weaponSelection, 2)
        assertEquals(listOf(1, 3), weaponSelection)
    }
}
