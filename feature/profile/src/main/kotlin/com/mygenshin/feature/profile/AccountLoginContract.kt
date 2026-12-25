package com.mygenshin.feature.profile

import androidx.compose.runtime.Immutable
import com.mygenshin.core.model.QrLoginSession

enum class LoginMode(val label: String) {
    QR("扫码登录"),
    WEB("网页登录"),
    MANUAL("Cookie"),
}

enum class QrUiStatus {
    Loading,
    Waiting,
    Scanned,
    Confirming,
    Expired,
    Failed,
}

enum class LoginSource {
    WEB,
    MANUAL,
}

@Immutable
data class AccountLoginUiState(
    val mode: LoginMode = LoginMode.QR,
    val qrStatus: QrUiStatus = QrUiStatus.Loading,
    val qrSession: QrLoginSession? = null,
    val isSubmittingWeb: Boolean = false,
    val manualCookie: String = "",
    val isSubmittingManual: Boolean = false,
    val errorMessage: String? = null,
    val loginSucceeded: Boolean = false,
)

sealed interface AccountLoginAction {
    data class SelectMode(val mode: LoginMode) : AccountLoginAction
    data object RefreshQr : AccountLoginAction
    data object PollQr : AccountLoginAction
    data class UpdateManualCookie(val value: String) : AccountLoginAction
    data class SubmitCookie(val rawCookie: String, val source: LoginSource) : AccountLoginAction
    data object ClearMessage : AccountLoginAction
}

/**
 * Merges Cookie strings captured from multiple miHoYo/Miyoushe domains into one Cookie header.
 * Ignores empty values (e.g. `ltoken_v2=`) so cleared cookies on one domain never shadow valid
 * tokens captured on another domain, and strips surrounding quotes if present.
 */
fun mergeCookieStrings(vararg rawCookies: String): String {
    val merged = LinkedHashMap<String, String>()
    rawCookies.forEach { raw ->
        raw.replace("\r", "").replace("\n", ";").split(';').forEach { part ->
            val trimmed = part.trim()
            if (trimmed.isEmpty()) return@forEach
            val eqIdx = trimmed.indexOf('=')
            if (eqIdx <= 0) return@forEach
            val name = trimmed.substring(0, eqIdx).trim()
            val value = trimmed.substring(eqIdx + 1).trim().removeSurrounding("\"")
            if (name.isEmpty() || value.isEmpty()) return@forEach
            val existingValue = merged[name]
            if (existingValue.isNullOrBlank()) {
                merged[name] = value
            }
        }
    }
    return merged.entries.joinToString("; ") { "${it.key}=${it.value}" }
}

/**
 * Unescapes the raw JSON string literal returned by `WebView.evaluateJavascript("document.cookie")`.
 */
fun decodeJsCookieString(rawJsResult: String?): String {
    val trimmed = rawJsResult?.trim().orEmpty()
    if (trimmed.isEmpty() || trimmed == "null" || trimmed == "\"\"") return ""
    val unquoted = if (trimmed.length >= 2 && trimmed.startsWith("\"") && trimmed.endsWith("\"")) {
        trimmed.substring(1, trimmed.length - 1)
    } else {
        trimmed
    }
    return unquoted
        .replace("\\\"", "\"")
        .replace("\\\\", "\\")
        .replace("\\u003d", "=")
        .replace("\\u003D", "=")
        .replace("\\u003b", ";")
        .replace("\\u003B", ";")
}

private val AUTH_COOKIE_KEYS = setOf(
    "ltoken_v2",
    "ltoken",
    "cookie_token_v2",
    "cookie_token",
    "stoken_v2",
    "stoken",
    "login_ticket",
)

fun hasMiyousheAuthCookie(mergedCookie: String): Boolean {
    if (mergedCookie.isBlank()) return false
    return mergedCookie.split(';').any { part ->
        val trimmed = part.trim()
        val eqIdx = trimmed.indexOf('=')
        if (eqIdx <= 0) return@any false
        val name = trimmed.substring(0, eqIdx).trim().lowercase()
        val value = trimmed.substring(eqIdx + 1).trim().removeSurrounding("\"")
        name in AUTH_COOKIE_KEYS && value.isNotEmpty()
    }
}
