package com.mygenshin.core.network

import com.mygenshin.core.model.MiyousheCredentials

object MiyousheCookieParser {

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
            val value = trimmed.substring(eqIdx + 1).trim()
            if (key.isNotEmpty() && value.isNotEmpty()) {
                result[key] = value
            }
        }
        return result
    }

    fun parseCredentials(rawCookie: String): MiyousheCredentials? {
        val map = parseToMap(rawCookie)
        if (map.isEmpty()) return null
        val stoken = map["stoken_v2"] ?: map["stoken"].orEmpty()
        val ltoken = map["ltoken_v2"] ?: map["ltoken"].orEmpty()
        val cookieToken = map["cookie_token_v2"] ?: map["cookie_token"].orEmpty()
        val mid = map["mid"] ?: map["ltmid_v2"] ?: map["account_mid_v2"].orEmpty()
        val accountId = map["ltuid_v2"]
            ?: map["ltuid"]
            ?: map["account_id_v2"]
            ?: map["account_id"]
            ?: map["stuid"]
            ?: ""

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

    fun buildRecordCookieHeader(credentials: MiyousheCredentials): String {
        val parts = LinkedHashMap<String, String>()
        parts.putAll(parseToMap(credentials.rawCookie))

        if (credentials.accountId.isNotBlank()) {
            parts.putIfAbsent("ltuid", credentials.accountId)
            parts.putIfAbsent("ltuid_v2", credentials.accountId)
            parts.putIfAbsent("account_id", credentials.accountId)
            parts.putIfAbsent("account_id_v2", credentials.accountId)
        }
        if (credentials.mid.isNotBlank()) {
            parts["mid"] = credentials.mid
            parts.putIfAbsent("ltmid_v2", credentials.mid)
            parts.putIfAbsent("account_mid_v2", credentials.mid)
        }
        if (credentials.ltoken.isNotBlank()) {
            if (credentials.ltoken.startsWith("v2_")) {
                parts["ltoken_v2"] = credentials.ltoken
            } else {
                parts["ltoken"] = credentials.ltoken
            }
        }
        if (credentials.cookieToken.isNotBlank()) {
            if (credentials.cookieToken.startsWith("v2_")) {
                parts["cookie_token_v2"] = credentials.cookieToken
            } else {
                parts["cookie_token"] = credentials.cookieToken
            }
        }
        // Keep stoken out of web game_record cookies (client_type=5) to avoid cross-client risk flags.
        parts.remove("stoken")
        parts.remove("stoken_v2")
        return buildCookieHeader(parts)
    }

    fun buildSTokenCookieHeader(stoken: String, mid: String, uid: String): String {
        val parts = LinkedHashMap<String, String>()
        if (stoken.isNotBlank()) parts["stoken"] = stoken
        if (mid.isNotBlank()) parts["mid"] = mid
        if (uid.isNotBlank()) parts["stuid"] = uid
        return buildCookieHeader(parts)
    }

    private fun buildCookieHeader(map: Map<String, String>): String =
        map.entries.joinToString("; ") { "${it.key}=${it.value}" }
}
