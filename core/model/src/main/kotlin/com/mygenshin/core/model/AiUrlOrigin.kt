package com.mygenshin.core.model

import java.net.URI
import java.util.Locale

/** Only an accepted origin can be used to bind credentials. Paths never affect identity. */
@ConsistentCopyVisibility
data class AiUrlOrigin private constructor(val scheme: String, val host: String, val effectivePort: Int) {
    val isLocal: Boolean
        get() = host in loopbackHosts || (effectivePort == 11434 && isPrivateIpv4(host))

    override fun toString(): String = "$scheme://$host:$effectivePort"

    companion object {
        const val INVALID_URL = "请填写有效的 HTTPS 地址，HTTP 仅限本机、模拟器或内网 Ollama（11434 端口）"
        private val loopbackHosts = setOf("localhost", "127.0.0.1", "10.0.2.2")

        private fun isPrivateIpv4(host: String): Boolean {
            val parts = host.split('.')
            if (parts.size != 4) return false
            val octets = parts.map {
                val n = it.toIntOrNull() ?: return false
                if (n !in 0..255 || it != n.toString()) return false
                n
            }
            return octets[0] == 10 ||
                (octets[0] == 192 && octets[1] == 168) ||
                (octets[0] == 172 && octets[1] in 16..31)
        }

        fun parse(baseUrl: String): AiUrlOrigin? {
            val uri = runCatching { URI(baseUrl.trim()).parseServerAuthority() }.getOrNull() ?: return null
            val scheme = uri.scheme?.lowercase(Locale.ROOT) ?: return null
            val host = uri.host?.lowercase(Locale.ROOT) ?: return null
            if (scheme != "https" && scheme != "http") return null
            if (uri.rawUserInfo != null || uri.rawQuery != null || uri.rawFragment != null ||
                uri.rawAuthority.endsWith(':') || '%' in host
            ) return null
            val port = if (uri.port != -1) uri.port else if (scheme == "https") 443 else 80
            if (port !in 1..65535) return null
            return AiUrlOrigin(scheme, host, port).takeIf { scheme == "https" || it.isLocal }
        }
    }
}
