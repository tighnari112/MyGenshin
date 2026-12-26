package com.mygenshin.feature.wiki

import androidx.compose.runtime.Immutable
import com.mygenshin.core.model.DailyDomain
import com.mygenshin.core.model.ElementType
import com.mygenshin.core.model.GenshinTextFormatter
import com.mygenshin.core.model.Rarity
import com.mygenshin.core.model.WeaponType
import com.mygenshin.core.model.WikiArtifact
import com.mygenshin.core.model.WikiArtifactDetail
import com.mygenshin.core.model.WikiCharacter
import com.mygenshin.core.model.WikiMaterial
import com.mygenshin.core.model.WikiMechanicMatch
import com.mygenshin.core.model.WikiSyncStatus
import com.mygenshin.core.model.WikiWeapon
import java.util.Locale

const val MAX_COMPARE_SELECTION = 3

val CharacterLevelNodes: List<Int> = listOf(1, 20, 40, 50, 60, 70, 80, 90)

val MaterialCategoryFilters: List<String> = listOf("天赋素材", "武器突破", "角色培养", "区域特产")

enum class WikiTab(val label: String) {
    CHARACTER("角色"),
    WEAPON("武器"),
    ARTIFACT("圣遗物"),
    MATERIAL("材料"),
}

enum class WikiSortMode(val label: String) {
    RARITY_FIRST("星级优先"),
    NEWEST("最新上线"),
    NAME("名称"),
}

@Immutable
data class WikiFilterState(
    val selectedElements: Set<ElementType> = emptySet(),
    val selectedWeaponTypes: Set<WeaponType> = emptySet(),
    val selectedRarities: Set<Rarity> = emptySet(),
    val selectedRegions: Set<String> = emptySet(),
    val selectedMaterialCategories: Set<String> = emptySet(),
    val sortMode: WikiSortMode = WikiSortMode.RARITY_FIRST,
) {
    val activeCount: Int
        get() = selectedElements.size +
            selectedWeaponTypes.size +
            selectedRarities.size +
            selectedRegions.size +
            selectedMaterialCategories.size

    fun activeCountFor(tab: WikiTab): Int = when (tab) {
        WikiTab.CHARACTER -> selectedElements.size + selectedRarities.size + selectedRegions.size
        WikiTab.WEAPON -> selectedWeaponTypes.size + selectedRarities.size
        WikiTab.ARTIFACT -> selectedRarities.size
        WikiTab.MATERIAL -> selectedMaterialCategories.size
    }
}

@Immutable
data class WikiUiState(
    val selectedTab: WikiTab = WikiTab.CHARACTER,
    val query: String = "",
    val mechanicMatches: List<WikiMechanicMatch> = emptyList(),
    val filter: WikiFilterState = WikiFilterState(),
    val showFilterSheet: Boolean = false,
    val characters: List<WikiCharacter> = emptyList(),
    val weapons: List<WikiWeapon> = emptyList(),
    val artifacts: List<WikiArtifact> = emptyList(),
    val materials: List<WikiMaterial> = emptyList(),
    val allDailyDomains: List<DailyDomain> = emptyList(),
    val syncStatus: WikiSyncStatus = WikiSyncStatus.Idle,
    val compareMode: Boolean = false,
    val selectedCharacterIds: List<String> = emptyList(),
    val selectedWeaponIds: List<Int> = emptyList(),
    val showCompareSheet: Boolean = false,
    val selectedArtifact: WikiArtifact? = null,
    val artifactDetail: WikiArtifactDetail? = null,
    val artifactDetailLoading: Boolean = false,
    val artifactDetailError: String? = null,
    val selectedMaterial: WikiMaterial? = null,
)

sealed interface WikiAction {
    data class SelectTab(val tab: WikiTab) : WikiAction
    data class UpdateQuery(val query: String) : WikiAction
    data class ToggleElementFilter(val element: ElementType) : WikiAction
    data class ToggleWeaponTypeFilter(val weaponType: WeaponType) : WikiAction
    data class ToggleRarityFilter(val rarity: Rarity) : WikiAction
    data class ToggleRegionFilter(val region: String) : WikiAction
    data class ToggleMaterialCategory(val category: String) : WikiAction
    data object ClearMaterialCategories : WikiAction
    data class SetSortMode(val mode: WikiSortMode) : WikiAction
    data object OpenFilterSheet : WikiAction
    data object DismissFilterSheet : WikiAction
    data object ResetFilters : WikiAction
    data object ClearQueryAndFilters : WikiAction
    data object Refresh : WikiAction
    data object RetrySync : WikiAction
    data class OpenCharacter(val id: String) : WikiAction
    data class OpenWeapon(val id: Int) : WikiAction
    data class EnterCompareWithCharacter(val id: String) : WikiAction
    data class EnterCompareWithWeapon(val id: Int) : WikiAction
    data class ToggleCharacterSelection(val id: String) : WikiAction
    data class ToggleWeaponSelection(val id: Int) : WikiAction
    data object ExitCompareMode : WikiAction
    data object OpenCompareSheet : WikiAction
    data object DismissCompareSheet : WikiAction
    data class OpenArtifact(val id: Int) : WikiAction
    data object DismissArtifactSheet : WikiAction
    data class RetryArtifactDetail(val id: Int) : WikiAction
    data class OpenMaterial(val id: Int) : WikiAction
    data object DismissMaterialSheet : WikiAction
}

fun materialCategoryBucket(type: String, typeDisplayName: String = ""): String {
    val raw = type.lowercase(Locale.US)
    return when {
        raw.contains("localspecialty") || typeDisplayName.contains("特产") -> "区域特产"
        raw.contains("talent") || typeDisplayName.contains("天赋") -> "天赋素材"
        raw.contains("weaponascension") ||
            raw.contains("weaponenhancement") ||
            typeDisplayName.contains("武器突破") ||
            typeDisplayName.contains("武器强化") -> "武器突破"
        else -> "角色培养"
    }
}

fun toggleCompareSelection(
    current: List<String>,
    id: String,
    max: Int = MAX_COMPARE_SELECTION,
): List<String> = when {
    id in current -> current - id
    current.size >= max -> current
    else -> current + id
}

fun toggleWeaponCompareSelection(
    current: List<Int>,
    id: Int,
    max: Int = MAX_COMPARE_SELECTION,
): List<Int> = when {
    id in current -> current - id
    current.size >= max -> current
    else -> current + id
}

fun filterCharacters(
    items: List<WikiCharacter>,
    query: String,
    filter: WikiFilterState,
    mechanicMatchedIds: Set<String> = emptySet(),
): List<WikiCharacter> {
    val filtered = items.filter { item ->
        (GenshinTextFormatter.matchesSearch(query, item.name, item.route) || item.id in mechanicMatchedIds) &&
            (filter.selectedElements.isEmpty() || item.element in filter.selectedElements) &&
            (filter.selectedRarities.isEmpty() || item.rarity in filter.selectedRarities) &&
            (
                filter.selectedRegions.isEmpty() ||
                    item.regionDisplayName in filter.selectedRegions ||
                    item.region in filter.selectedRegions
                )
    }
    return when (filter.sortMode) {
        WikiSortMode.RARITY_FIRST -> filtered.sortedWith(
            compareByDescending<WikiCharacter> { it.rarity.stars }
                .thenByDescending { it.releaseTimestamp }
                .thenBy { it.name },
        )
        WikiSortMode.NEWEST -> filtered.sortedWith(
            compareByDescending<WikiCharacter> { it.releaseTimestamp }
                .thenByDescending { it.rarity.stars }
                .thenBy { it.name },
        )
        WikiSortMode.NAME -> filtered.sortedBy { it.name }
    }
}

fun filterWeapons(
    items: List<WikiWeapon>,
    query: String,
    filter: WikiFilterState,
    mechanicMatchedIds: Set<String> = emptySet(),
): List<WikiWeapon> {
    val filtered = items.filter { item ->
        (GenshinTextFormatter.matchesSearch(query, item.name, item.route) || item.id.toString() in mechanicMatchedIds) &&
            (filter.selectedWeaponTypes.isEmpty() || item.weaponType in filter.selectedWeaponTypes) &&
            (filter.selectedRarities.isEmpty() || item.rarity in filter.selectedRarities)
    }
    return when (filter.sortMode) {
        WikiSortMode.RARITY_FIRST -> filtered.sortedWith(
            compareByDescending<WikiWeapon> { it.rarity.stars }
                .thenBy { it.name },
        )
        WikiSortMode.NEWEST -> filtered.sortedWith(
            compareByDescending<WikiWeapon> { it.id }
                .thenByDescending { it.rarity.stars }
                .thenBy { it.name },
        )
        WikiSortMode.NAME -> filtered.sortedBy { it.name }
    }
}

fun filterArtifacts(
    items: List<WikiArtifact>,
    query: String,
    filter: WikiFilterState,
    mechanicMatchedIds: Set<String> = emptySet(),
): List<WikiArtifact> {
    val filtered = items.filter { item ->
        (GenshinTextFormatter.matchesSearch(query, item.name, item.route) || item.id.toString() in mechanicMatchedIds) &&
            (filter.selectedRarities.isEmpty() || item.maxRarity in filter.selectedRarities)
    }
    return when (filter.sortMode) {
        WikiSortMode.RARITY_FIRST -> filtered.sortedWith(
            compareByDescending<WikiArtifact> { it.maxRarity.stars }
                .thenByDescending { it.sortOrder }
                .thenBy { it.name },
        )
        WikiSortMode.NEWEST -> filtered.sortedWith(
            compareByDescending<WikiArtifact> { it.sortOrder }
                .thenByDescending { it.maxRarity.stars }
                .thenBy { it.name },
        )
        WikiSortMode.NAME -> filtered.sortedBy { it.name }
    }
}

fun filterMaterials(
    items: List<WikiMaterial>,
    query: String,
    filter: WikiFilterState,
): List<WikiMaterial> {
    val filtered = items.filter { item ->
        val category = materialCategoryBucket(item.type, item.typeDisplayName)
        GenshinTextFormatter.matchesSearch(query, item.name, item.route) &&
            (
                filter.selectedMaterialCategories.isEmpty() ||
                    category in filter.selectedMaterialCategories
                )
    }
    return when (filter.sortMode) {
        WikiSortMode.RARITY_FIRST -> filtered.sortedWith(
            compareByDescending<WikiMaterial> { it.rarity.stars }
                .thenBy { it.type }
                .thenBy { it.id },
        )
        WikiSortMode.NEWEST -> filtered.sortedWith(
            compareByDescending<WikiMaterial> { it.rarity.stars }
                .thenByDescending { it.id },
        )
        WikiSortMode.NAME -> filtered.sortedBy { it.name }
    }
}
