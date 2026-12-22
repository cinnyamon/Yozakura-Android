package dev.toyai.yozakura.data

/**
 * Android only allows cleartext HTTP to the loopback addresses the emulator
 * and local setups use, plus Tailscale hostnames (the WireGuard tunnel
 * already encrypts those); see res/xml/network_security_config.xml. This
 * mirrors that policy so the screens can reject a URL the OS would block
 * anyway, with a reason instead of a silent connection failure.
 */
object UrlPolicy {
    private const val BLOCKED =
        "Plain HTTP is only allowed for localhost, 10.0.2.2 (emulator) or " +
            "Tailscale addresses; use https for everything else."

    /** Null when [url] is allowed, otherwise a human-readable reason. */
    fun violation(url: String): String? {
        val trimmed = url.trim()
        val scheme = trimmed.substringBefore("://").lowercase()
        if (scheme != "http" && scheme != "https") {
            return "URL must start with http:// or https://"
        }
        if (scheme == "https") return null
        val host = trimmed.substringAfter("://")
            .substringBefore('/')
            .substringBefore('?')
            .substringBefore(':')
            .lowercase()
        return when {
            host == "localhost" || host == "127.0.0.1" || host == "10.0.2.2" ||
                host == "::1" || host == "[::1]" -> null
            host == "ts.net" || host.endsWith(".ts.net") -> null
            else -> BLOCKED
        }
    }
}