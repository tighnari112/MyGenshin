package com.mygenshin.core.model

/**
 * Resolves Genshin Traveler (`10000005` Aether / `10000007` Lumine) IDs between Miyoushe Box
 * (bare numeric ID) and Project Amber / Yatta Wiki (element-suffixed IDs like `10000005-anemo`),
 * and sanitizes broken TextMap numeric hashes returned by placeholder endpoints.
 */
object TravelerIdResolver {
    private val TRAVELER_BASE_IDS = setOf("10000005", "10000007")

    fun isTravelerId(rawId: String): Boolean {
        val base = rawId.trim().substringBefore('-')
        return base in TRAVELER_BASE_IDS
    }

    fun isBareTravelerId(rawId: String): Boolean = rawId.trim() in TRAVELER_BASE_IDS

    fun numericCharacterId(rawId: String): Int? = rawId.trim().substringBefore('-').toIntOrNull()

    fun elementSlug(element: ElementType?): String = when (element) {
        ElementType.PYRO -> "pyro"
        ElementType.HYDRO -> "hydro"
        ElementType.ANEMO -> "anemo"
        ElementType.ELECTRO -> "electro"
        ElementType.DENDRO -> "dendro"
        ElementType.CRYO -> "cryo"
        ElementType.GEO -> "geo"
        null -> "anemo"
    }

    fun resolveWikiCharacterId(rawId: String, preferredElement: ElementType? = null): String {
        val trimmed = rawId.trim()
        if (trimmed in TRAVELER_BASE_IDS) {
            return "$trimmed-${elementSlug(preferredElement)}"
        }
        return trimmed
    }

    /**
     * Rejects raw numeric TextMap hashes (e.g. `"1249977488"`) that Yatta occasionally returns
     * on placeholder / unlocalized voice actor fields.
     */
    fun sanitizeCvName(raw: String?): String {
        val trimmed = raw?.trim().orEmpty()
        if (trimmed.isEmpty()) return ""
        if (trimmed.all { it.isDigit() }) return ""
        return trimmed
    }

    fun fallbackCharacterName(id: String, rawName: String?): String {
        val trimmed = rawName?.trim().orEmpty()
        if (trimmed.isNotEmpty()) return trimmed
        return if (isTravelerId(id)) "旅行者" else ""
    }

    fun isStaleOrBrokenDetail(detail: WikiCharacterDetail): Boolean {
        val summary = detail.summary
        if (summary.name.isBlank()) return true
        if (isTravelerId(summary.id) && summary.element == null) return true
        if (detail.cvJapanese.isNotEmpty() && detail.cvJapanese.all { it.isDigit() }) return true
        if (detail.cvChinese.isNotEmpty() && detail.cvChinese.all { it.isDigit() }) return true
        val hasLinks = detail.talents.any { GenshinTextFormatter.hasRawLinkMarkup(it.description) } ||
            detail.constellations.any { GenshinTextFormatter.hasRawLinkMarkup(it.description) }
        if (hasLinks && detail.linkDefinitions.isEmpty()) return true
        return false
    }
}
