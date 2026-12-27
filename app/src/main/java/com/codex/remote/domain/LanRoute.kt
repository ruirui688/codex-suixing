package com.codex.remote.domain

/** Accept an explicit LAN address only. Never resolve names or search a subnet. */
internal fun isPrivateIpv4(value: String): Boolean {
    val parts = value.split('.')
    if (parts.size != 4) return false
    val octets = parts.map { part ->
        val n = part.toIntOrNull() ?: return false
        if (n !in 0..255 || n.toString() != part) return false
        n
    }
    return octets[0] == 10 || (octets[0] == 172 && octets[1] in 16..31) ||
        (octets[0] == 192 && octets[1] == 168)
}

// Trust must be established on the original address before trying the optional route.
internal fun SavedConnection.preferredLanHost(): String? =
    lanHost.trim().takeIf { hostKeyFingerprint.isNotBlank() && it != host && isPrivateIpv4(it) }
