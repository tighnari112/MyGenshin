package com.mygenshin.core.network

import com.mygenshin.core.model.MiyousheCredentials
import java.util.Locale

object MiyousheCookieParser {

    private val COOKIE_ATTR_NAMES = setOf(
        "path", "domain", "expires", "max-age", "secure", "httponly", "samesite", "priority", "partitioned",
    )

    fun parseToMap(rawCookie: String): Map<String, String> {
        if (rawCookie.isBlank()) return emptyMap()
        val result = LinkedHashMap<String, String>()
        val normalized = rawCookie
            .replace("\r", "")
            .replace("\n", ";")
        for (segment in normalized.split(';')) {
            val trimmed = segment.trim()
            if (trimmed.isEmpty()) continue
            val eqIdx = trimmed.indexOf('=')
            if (eqIdx <= 0) continue
            val key = trimmed.substring(0, eqIdx).trim()
            if (key.lowercase(Locale.ROOT) in COOKIE_ATTR_NAMES) continue
            val value = trimmed.substring(eqIdx + 1).trim().removeSurrounding("\"")
            if (key.isNotEmpty() && value.isNotEmpty()) {
                result[key] = value
            }
        }
        return result
    }

    /**
     * Parses HTTP `Set-Cookie` response headers into a clean `k=v; k2=v2` Cookie string,
     * keeping only the first `name=value` pair from each header and dropping cookie attributes.
     */
    fun parseSetCookieHeaders(setCookieHeaders: List<String>): String {
        val pairs = LinkedHashMap<String, String>()
        for (header in setCookieHeaders) {
            val firstPair = header.substringBefore(';').trim()
            val eqIdx = firstPair.indexOf('=')
            if (eqIdx <= 0) continue
            val key = firstPair.substring(0, eqIdx).trim()
            val value = firstPair.substring(eqIdx + 1).trim().removeSurrounding("\"")
            if (key.isNotEmpty() && value.isNotEmpty()) {
                pairs[key] = value
            }
        }
        return buildCookieHeader(pairs)
    }

    fun extractCookieNames(rawCookie: String): List<String> =
        parseToMap(rawCookie).keys.toList()

    /**
     * Extracts a valid non-placeholder `DEVICEFP` cookie if present in the user's raw Cookie,
     * so request headers (`x-rpc-device_fp`) stay consistent with Cookie `DEVICEFP`.
     */
    fun extractDeviceFp(rawCookie: String): String {
        val fp = parseToMap(rawCookie).lookup("DEVICEFP", "device_fp")
        return if (isValidDeviceFp(fp)) fp else ""
    }

    fun extractDeviceId(rawCookie: String): String =
        parseToMap(rawCookie).lookup("_MHYUUID", "MHYUUID", "DEVICEID")

    fun isValidDeviceFp(fp: String): Boolean {
        val clean = fp.trim()
        if (clean.length !in 10..20) return false
        if (clean.equals("38d7ee834d1e9", ignoreCase = true)) return false
        if (clean.all { it == '0' }) return false
        return clean.all { it in '0'..'9' || it in 'a'..'f' || it in 'A'..'F' }
    }

    fun extractLoginTicket(rawCookie: String): Pair<String, String>? {
        val map = parseToMap(rawCookie)
        val ticket = map.lookup("login_ticket")
        if (ticket.isBlank()) return null
        val uid = map.lookup("login_uid", "login_uid_v2", "account_id_v2", "account_id", "ltuid_v2", "ltuid")
        return ticket to uid
    }

    fun parseCredentials(rawCookie: String): MiyousheCredentials? {
        val map = parseToMap(rawCookie)
        if (map.isEmpty()) return null
        val stoken = map.lookup("stoken_v2", "stoken")
        val ltoken = map.lookup("ltoken_v2", "ltoken")
        val cookieToken = map.lookup("cookie_token_v2", "cookie_token")
        val mid = map.lookup("mid", "ltmid_v2", "account_mid_v2")
        val accountId = map.lookup(
            "ltuid_v2",
            "ltuid",
            "account_id_v2",
            "account_id",
            "login_uid_v2",
            "login_uid",
            "stuid",
        )

        if (ltoken.isBlank() && cookieToken.isBlank() && stoken.isBlank()) {
            return null
        }

        return MiyousheCredentials(
            accountId = accountId,
            mid = mid,
            stoken = stoken,
            ltoken = ltoken,
            cookieToken = cookieToken,
            rawCookie = buildCookieHeader(map),
        )
    }

    /**
     * Builds a clean, Snap.Hutao-aligned Cookie header for `api-takumi-record.mihoyo.com`
     * containing only the active `cookie_token` and `ltoken` pairs (v2 paired strictly with
     * `*_v2` + `*_mid_v2`, v1 paired strictly with `account_id`/`ltuid`), without mixing stale
     * browser cookies or `stoken`.
     */
    fun buildRecordCookieHeader(
        credentials: MiyousheCredentials,
        deviceFp: String = "",
        deviceId: String = "",
    ): String {
        val parts = LinkedHashMap<String, String>()

        if (credentials.cookieToken.isNotBlank()) {
            if (credentials.cookieToken.startsWith("v2_")) {
                if (credentials.accountId.isNotBlank()) parts["account_id_v2"] = credentials.accountId
                if (credentials.mid.isNotBlank()) parts["account_mid_v2"] = credentials.mid
                parts["cookie_token_v2"] = credentials.cookieToken
            } else {
                if (credentials.accountId.isNotBlank()) parts["account_id"] = credentials.accountId
                parts["cookie_token"] = credentials.cookieToken
            }
        }

        if (credentials.ltoken.isNotBlank()) {
            if (credentials.ltoken.startsWith("v2_")) {
                if (credentials.accountId.isNotBlank()) parts["ltuid_v2"] = credentials.accountId
                if (credentials.mid.isNotBlank()) parts["ltmid_v2"] = credentials.mid
                parts["ltoken_v2"] = credentials.ltoken
            } else {
                if (credentials.accountId.isNotBlank()) parts["ltuid"] = credentials.accountId
                parts["ltoken"] = credentials.ltoken
            }
        }

        // Fallback if only rawCookie was provided with non-standard keys
        if (parts.isEmpty() && credentials.rawCookie.isNotBlank()) {
            parts.putAll(parseToMap(credentials.rawCookie))
            parts.remove("stoken")
            parts.remove("stoken_v2")
        }

        return buildCookieHeader(parts)
    }

    fun buildSTokenCookieHeader(stoken: String, mid: String, uid: String): String {
        val parts = LinkedHashMap<String, String>()
        if (stoken.isNotBlank()) parts["stoken"] = stoken
        if (stoken.startsWith("v2_")) {
            // Per mihoyo-api-collect: SToken V2 must pair with mid (stuid only as fallback if mid missing).
            if (mid.isNotBlank()) {
                parts["mid"] = mid
            } else if (uid.isNotBlank()) {
                parts["stuid"] = uid
            }
        } else {
            if (uid.isNotBlank()) parts["stuid"] = uid
            if (mid.isNotBlank()) parts["mid"] = mid
        }
        return buildCookieHeader(parts)
    }

    private fun Map<String, String>.lookup(vararg keys: String): String {
        for (k in keys) {
            val exact = this[k]
            if (!exact.isNullOrBlank()) return exact
        }
        for (k in keys) {
            val lower = k.lowercase(Locale.ROOT)
            val ci = entries.firstOrNull { it.key.lowercase(Locale.ROOT) == lower }?.value
            if (!ci.isNullOrBlank()) return ci
        }
        return ""
    }

    private fun buildCookieHeader(map: Map<String, String>): String =
        map.entries.joinToString("; ") { "${it.key}=${it.value}" }
}
