package com.mygenshin.feature.box

import com.mygenshin.core.model.ElementType
import com.mygenshin.core.model.OwnedCharacter
import com.mygenshin.core.model.Rarity
import com.mygenshin.core.model.WeaponType
import org.junit.Assert.assertEquals
import org.junit.Test

class BoxFilterTest {

    private fun ownedCharacter(
        id: Int,
        name: String,
        element: ElementType,
        rarity: Rarity,
        level: Int,
        fetter: Int,
        constellation: Int,
    ) = OwnedCharacter(
        gameUid = "100000001",
        id = id,
        name = name,
        element = element,
        weaponType = WeaponType.SWORD,
        rarity = rarity,
        level = level,
        fetter = fetter,
        activedConstellationNum = constellation,
        icon = "icon_$id",
    )

    private val characters = listOf(
        ownedCharacter(1, "雷电将军", ElementType.ELECTRO, Rarity.FIVE, 90, 5, 0),
        ownedCharacter(2, "行秋", ElementType.HYDRO, Rarity.FOUR, 80, 10, 6),
        ownedCharacter(3, "纳西妲", ElementType.DENDRO, Rarity.FIVE, 80, 8, 2),
        ownedCharacter(4, "芙宁娜", ElementType.HYDRO, Rarity.FIVE, 70, 10, 1),
    )

    @Test
    fun `filters owned characters by element and rarity`() {
        val electro = filterAndSortOwnedCharacters(
            items = characters,
            filter = BoxFilterState(selectedElements = setOf(ElementType.ELECTRO)),
        )
        assertEquals(listOf("雷电将军"), electro.map { it.name })

        val hydro = filterAndSortOwnedCharacters(
            items = characters,
            filter = BoxFilterState(selectedElements = setOf(ElementType.HYDRO)),
        )
        assertEquals(setOf("行秋", "芙宁娜"), hydro.map { it.name }.toSet())

        val fiveStarHydro = filterAndSortOwnedCharacters(
            items = characters,
            filter = BoxFilterState(
                selectedElements = setOf(ElementType.HYDRO),
                selectedRarities = setOf(Rarity.FIVE),
            ),
        )
        assertEquals(listOf("芙宁娜"), fiveStarHydro.map { it.name })

        val fourStar = filterAndSortOwnedCharacters(
            items = characters,
            filter = BoxFilterState(selectedRarities = setOf(Rarity.FOUR)),
        )
        assertEquals(listOf("行秋"), fourStar.map { it.name })

        val none = filterAndSortOwnedCharacters(
            items = characters,
            filter = BoxFilterState(selectedElements = setOf(ElementType.GEO)),
        )
        assertEquals(emptyList<String>(), none.map { it.name })
    }

    @Test
    fun `sorts owned characters by level rarity constellation and fetter`() {
        val levelFirst = filterAndSortOwnedCharacters(
            items = characters,
            filter = BoxFilterState(sortMode = BoxSortMode.LEVEL_FIRST),
        )
        assertEquals(listOf("雷电将军", "纳西妲", "行秋", "芙宁娜"), levelFirst.map { it.name })

        val rarityFirst = filterAndSortOwnedCharacters(
            items = characters,
            filter = BoxFilterState(sortMode = BoxSortMode.RARITY_FIRST),
        )
        assertEquals(listOf("雷电将军", "纳西妲", "芙宁娜", "行秋"), rarityFirst.map { it.name })

        val constellationFirst = filterAndSortOwnedCharacters(
            items = characters,
            filter = BoxFilterState(sortMode = BoxSortMode.CONSTELLATION_FIRST),
        )
        assertEquals(listOf("行秋", "纳西妲", "芙宁娜", "雷电将军"), constellationFirst.map { it.name })

        val fetterFirst = filterAndSortOwnedCharacters(
            items = characters,
            filter = BoxFilterState(sortMode = BoxSortMode.FETTER_FIRST),
        )
        assertEquals(listOf("芙宁娜", "行秋", "纳西妲", "雷电将军"), fetterFirst.map { it.name })
    }

    @Test
    fun `summarizes total five star max level and max fetter counts`() {
        val summary = summarizeOwnedCharacters(characters)
        assertEquals(4, summary.total)
        assertEquals(3, summary.fiveStar)
        assertEquals(1, summary.maxLevel)
        assertEquals(2, summary.maxFetter)

        val empty = summarizeOwnedCharacters(emptyList())
        assertEquals(BoxSummary(total = 0, fiveStar = 0, maxLevel = 0, maxFetter = 0), empty)
    }
}
