package com.zeren.aera.data

import java.net.URI

/**
 * Returns true when [url] uses cleartext HTTP to a host outside loopback, RFC1918 LAN,
 * Tailscale CGNAT (`100.64.0.0/10`), `.local`, or `.ts.net`.
 */
fun isPublicCleartextHttp(url: String): Boolean {
    val parsed = runCatching { URI(url.trim()) }.getOrNull() ?: return false
    if (!parsed.scheme.equals("http", ignoreCase = true)) return false
    val host = parsed.host?.lowercase()?.trim('[', ']') ?: return false
    if (host == "localhost" || host == "127.0.0.1" || host == "::1" || host == "10.0.2.2") return false
    if (host.endsWith(".local") || host.endsWith(".ts.net")) return false
    if (isPrivateOrTailscaleIpv4(host)) return false
    return true
}

/**
 * Validates a model or update download/manifest URL. Rejects non-HTTP(S) schemes and
 * cleartext `http://` to public hosts (`https://` required for public hosts; `http://`
 * allowed for loopback, LAN, or Tailscale). Returns an error message or null when valid.
 */
fun validateTransferUrl(url: String): String? {
    val trimmed = url.trim()
    val parsed = runCatching { URI(trimmed) }.getOrNull()
        ?: return "Enter a valid http:// or https:// URL."
    val scheme = parsed.scheme?.lowercase()
    if ((scheme != "http" && scheme != "https") || parsed.host.isNullOrBlank()) {
        return "Unsupported URL scheme (only http:// or https:// allowed)."
    }
    if (isPublicCleartextHttp(trimmed)) {
        return "Public URLs must use https:// (http:// is only allowed for localhost, LAN, or Tailscale)."
    }
    return null
}

private fun isPrivateOrTailscaleIpv4(host: String): Boolean {
    val parts = host.split('.')
    if (parts.size != 4) return false
    val octets = parts.map { it.toIntOrNull() ?: return false }
    if (octets.any { it !in 0..255 }) return false
    val (a, b) = octets
    return when {
        a == 10 -> true
        a == 127 -> true
        a == 172 && b in 16..31 -> true
        a == 192 && b == 168 -> true
        a == 100 && b in 64..127 -> true // Tailscale / CGNAT
        else -> false
    }
}
