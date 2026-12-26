package com.mygenshin.app.data.ptc

import com.mygenshin.core.model.ElementType
import com.mygenshin.core.ptc.PtcHostToolOutcome
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.put

internal val ptcJson = Json { ignoreUnknownKeys = true; isLenient = true }

internal fun JsonObject?.str(vararg keys: String): String =
    keys.firstNotNullOfOrNull { (this?.get(it) as? JsonPrimitive)?.contentOrNull }?.trim() ?: ""

internal fun JsonObject?.int(vararg keys: String): Int? =
    keys.firstNotNullOfOrNull { (this?.get(it) as? JsonPrimitive)?.intOrNull }

internal fun JsonObject?.bool(key: String, default: Boolean = false): Boolean =
    (this?.get(key) as? JsonPrimitive)?.booleanOrNull ?: default

internal fun JsonObject?.double(vararg keys: String): Double? =
    keys.firstNotNullOfOrNull { (this?.get(it) as? JsonPrimitive)?.doubleOrNull }

internal fun JsonObject?.strList(key: String): List<String> =
    (this?.get(key) as? JsonArray)
        ?.mapNotNull { (it as? JsonPrimitive)?.contentOrNull?.trim()?.takeIf(String::isNotEmpty) }
        .orEmpty()

internal fun ptcError(message: String, summary: String, isWrite: Boolean = false) = PtcHostToolOutcome(
    jsonResult = buildJsonObject { put("__ptc_error", message) }.toString(),
    summary = summary,
    isError = true,
    isWrite = isWrite,
)

internal fun ptcNotFound(query: String, summary: String) = ptcStatus("not_found", "query", query, summary)

internal fun ptcStatus(status: String, key: String, value: String, summary: String) = PtcHostToolOutcome(
    jsonResult = buildJsonObject {
        put("status", status)
        put(key, value)
    }.toString(),
    summary = summary,
)

internal fun parseTravelerElementQuery(raw: String): ElementType? {
    val q = raw.trim().lowercase()
    val isTravelerMention = q.contains("旅行者") || q.endsWith("主") || q.contains("traveler") || q.contains("空") || q.contains("荧")
    if (!isTravelerMention) return null
    return when {
        q.contains("火") || q.contains("pyro") -> ElementType.PYRO
        q.contains("水") || q.contains("hydro") -> ElementType.HYDRO
        q.contains("风") || q.contains("anemo") -> ElementType.ANEMO
        q.contains("雷") || q.contains("electro") -> ElementType.ELECTRO
        q.contains("草") || q.contains("dendro") -> ElementType.DENDRO
        q.contains("冰") || q.contains("cryo") -> ElementType.CRYO
        q.contains("岩") || q.contains("geo") -> ElementType.GEO
        else -> null
    }
}
