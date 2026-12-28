package dev.toyai.yozakura.data

/**
 * Plain HTTP is allowed for the loopback addresses the emulator and local
 * setups use, private LAN addresses (a phone on the same Wi-Fi reaches the
 * PC's model server there), and Tailscale hostnames (the WireGuard tunnel
 * already encrypts those). The network security config permits cleartext
 * app-wide; this is the policy that decides which URLs the screens accept,
 * so a rejected URL gets a reason instead of a silent connection failure.
 */
object UrlPolicy {
    private const val BLOCKED =
        "Plain HTTP is only allowed for localhost, private LAN addresses " +
            "(10.x.x.x, 172.16-31.x.x, 192.168.x.x) or Tailscale; " +
            "use https for everything else."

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
            isPrivateLan(host) -> null
            else -> BLOCKED
        }
    }

    /** RFC1918 private ranges: 10.0.0.0/8, 172.16.0.0/12 and 192.168.0.0/16. */
    private fun isPrivateLan(host: String): Boolean {
        val octets = host.split('.').mapNotNull { it.toIntOrNull() }
        if (octets.size != 4 || octets.any { it !in 0..255 }) return false
        return when {
            octets[0] == 10 -> true
            octets[0] == 172 && octets[1] in 16..31 -> true
            octets[0] == 192 && octets[1] == 168 -> true
            else -> false
        }
    }
}