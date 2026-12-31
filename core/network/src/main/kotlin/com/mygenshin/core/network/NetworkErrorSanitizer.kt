package com.mygenshin.core.network

/**
 * Sanitizes upstream HTTP error payloads and diagnostic messages before they reach
 * UI error banners, clipboard copy actions, or LLM tool outputs.
 */
object NetworkErrorSanitizer {

    private val BEARER_REGEX = Regex("""(?i)\bBearer\s+[A-Za-z0-9._\-+/=]{8,}""")
    private val SK_KEY_REGEX = Regex("""\b(?:sk-|gsk_|xai-|AIza)[A-Za-z0-9_\-]{12,}""")
    private val SENSITIVE_KV_REGEX = Regex(
        """(?i)("?(?:api[_-]?key|authorization|cookie|cookie_token|stoken|ltoken|ltoken_v2|cookie_token_v2|access_token|refresh_token|authkey|login_ticket|game_token|secret)"?\s*[:=]\s*"?)([^",\s;&}{]+)""",
    )
    private val CONTROL_CHARS_REGEX = Regex("""[\u0000-\u0008\u000B\u000C\u000E-\u001F]""")
    private val WHITESPACE_REGEX = Regex("""\s+""")

    fun sanitizeBodySnippet(raw: String?, maxChars: Int = 300): String {
        if (raw.isNullOrBlank()) return ""
        val cleaned = raw
            .replace(CONTROL_CHARS_REGEX, "")
            .replace(BEARER_REGEX, "Bearer [REDACTED]")
            .replace(SK_KEY_REGEX, "sk-[REDACTED]")
            .replace(SENSITIVE_KV_REGEX) { m -> "${m.groupValues[1]}[REDACTED]" }
            .replace(WHITESPACE_REGEX, " ")
            .trim()
        return if (cleaned.length > maxChars) {
            cleaned.take(maxChars) + "…"
        } else {
            cleaned
        }
    }
}
