package com.mygenshin.app.data.ptc

import com.mygenshin.core.database.dao.WikiDao
import com.mygenshin.core.database.mapper.toDomain
import com.mygenshin.core.genui.validation.GenUiWikiIndex
import com.mygenshin.core.model.GenshinTextFormatter
import com.mygenshin.core.model.TravelerIdResolver
import com.mygenshin.core.model.WikiCharacter
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** One instance per bridge. Concurrent readers share the first successful load, including an empty list. */
internal class TurnWikiSnapshot(dao: WikiDao) {
    val characters = once { dao.getCharacterSummaries().map { it.toDomain() } }
    val weapons = once { dao.getWeaponSummaries().map { it.toDomain() } }
    val artifacts = once { dao.getArtifactSummaries().map { it.toDomain() } }
    val materials = once { dao.observeMaterials().first().map { it.toDomain() } }

    suspend fun index() = GenUiWikiIndex(characters(), weapons())

    suspend fun findWikiCharacter(query: String): WikiCharacter? {
        val clean = query.trim()
        if (clean.isEmpty()) return null
        val all = characters()
        // Element-specific Traveler shorthand (e.g. "冰主", "草主", "火主", "旅行者·冰")
        val travelerElement = parseTravelerElementQuery(clean)
        if (travelerElement != null) {
            val slug = TravelerIdResolver.elementSlug(travelerElement)
            all.firstOrNull {
                TravelerIdResolver.isTravelerId(it.id) &&
                    (it.element == travelerElement || it.id.endsWith("-$slug", ignoreCase = true))
            }?.let { return it }
        }
        return all.firstOrNull { it.id.equals(clean, ignoreCase = true) || it.name.equals(clean, ignoreCase = true) }
            ?: all.firstOrNull { GenshinTextFormatter.matchesSearch(clean, it.name, it.route) }
    }

    suspend fun findWikiWeapon(query: String) =
        if (query.isBlank()) null else weapons().firstOrNull {
            it.id.toString() == query || it.name.equals(query, ignoreCase = true) ||
                GenshinTextFormatter.matchesSearch(query, it.name, it.route)
        }

    private fun <T : Any> once(load: suspend () -> T): suspend () -> T {
        val lock = Mutex()
        var value: T? = null
        return { lock.withLock { value ?: load().also { value = it } } }
    }
}
