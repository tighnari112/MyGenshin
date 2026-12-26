package com.mygenshin.app.data

import com.mygenshin.core.database.dao.EnkaDao
import com.mygenshin.core.database.mapper.toDomain
import com.mygenshin.core.model.EnkaProfile
import kotlinx.coroutines.flow.first
import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.put

internal data class EnkaResolution(
    val profile: EnkaProfile?,
    val warning: String? = null,
    val isOfflineFallback: Boolean = false,
) {
    val source: String get() = if (isOfflineFallback) "offline_enka_showcase" else "enka_showcase"
}

internal fun JsonObjectBuilder.putEnkaSource(result: EnkaResolution) {
    put("source", result.source)
    put("isOfflineFallback", result.isOfflineFallback)
}

/** Null denotes logged out. A logged-in account with a blank UID must never use another profile. */
internal class EnkaProfileResolver(
    private val activeUid: String?,
    private val cached: suspend (String) -> EnkaProfile?,
    private val latest: suspend () -> EnkaProfile?,
    private val fetch: (suspend (String, Boolean) -> Result<EnkaProfile>)? = null,
) {
    constructor(
        dao: EnkaDao,
        activeUid: String?,
        fetch: (suspend (String, Boolean) -> Result<EnkaProfile>)? = null,
    ) : this(
        activeUid,
        cached = { dao.getProfile(it)?.toDomain() },
        latest = {
            dao.observeProfiles().first().firstNotNullOfOrNull { row ->
                row.toDomain()?.takeIf { it.uid == row.uid }
            }
        },
        fetch = fetch,
    )

    suspend fun resolve(
        requestedUid: String = "",
        allowNetwork: Boolean = false,
        forceRefresh: Boolean = false,
    ): EnkaResolution {
        val uid = requestedUid.trim().ifEmpty { activeUid?.trim() }
            ?: return latest()?.let { EnkaResolution(it, isOfflineFallback = true) } ?: EnkaResolution(null)
        if (uid.length !in 9..10 || !uid.all { it in '0'..'9' }) return EnkaResolution(null, "UID 格式无效")
        val profile = cached(uid)?.takeIf { it.uid == uid }
        val outdated = profile != null && profile.parserVersion < EnkaProfile.CURRENT_PARSER_VERSION
        val stale = profile == null || System.currentTimeMillis() - profile.fetchedAtMillis > 600_000L
        if (!allowNetwork || fetch == null || !(forceRefresh || outdated || stale)) {
            return EnkaResolution(profile)
        }
        val result = fetch(uid, forceRefresh || outdated)
        val fresh = result.getOrNull()?.takeIf { it.uid == uid }
        return if (fresh != null) EnkaResolution(fresh)
        else EnkaResolution(profile, result.exceptionOrNull()?.message ?: "Enka 返回的 UID 不匹配")
    }
}
