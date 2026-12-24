package com.mygenshin.feature.profile

import androidx.compose.runtime.Immutable
import com.mygenshin.core.model.QrLoginSession

enum class LoginMode(val label: String) {
    QR("扫码登录"),
    WEB("网页登录"),
    MANUAL("手动 Cookie"),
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
 * Duplicate cookie names keep the first non-empty value.
 */
fun mergeCookieStrings(vararg rawCookies: String): String {
    val merged = LinkedHashMap<String, String>()
    rawCookies.forEach { raw ->
        raw.split(';').forEach { part ->
            val trimmed = part.trim()
            if (trimmed.isEmpty()) return@forEach
            val name = trimmed.substringBefore('=').trim()
            if (name.isNotEmpty() && merged[name].isNullOrBlank()) {
                merged[name] = trimmed
            }
        }
    }
    return merged.values.joinToString("; ")
}
