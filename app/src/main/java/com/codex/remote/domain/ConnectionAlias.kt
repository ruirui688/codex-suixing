package com.codex.remote.domain

import java.util.Locale

private val ipv4 = Regex("""\b(?:\d{1,3}\.){3}\d{1,3}\b""")
private val ipv6 = Regex("""(?i)(?:[a-f0-9]{0,4}:){2,}[a-f0-9]{0,4}""")

// Presentation only. Keep the actual endpoint for SSH and identity verification.
// Older records could store a pasted address as both the nickname and the host.
fun SavedConnection.displayAlias(): String {
    val endpoint = host.trim().trimEnd('.')
    val alias = name.trim()
    if (alias.isNotEmpty() && !alias.equals(endpoint, ignoreCase = true) &&
        !ipv4.containsMatchIn(alias) && !ipv6.containsMatchIn(alias)) return alias

    return defaultAlias(endpoint, id)
}

internal fun ConnectionDraft.withAddressAndAlias(input: String): ConnectionDraft {
    val imported = withHostInput(input)
    if (name.isNotBlank() || imported.name.isBlank()) return imported
    val address = imported.host
    return imported.copy(name = defaultAlias(address, imported.username + "@" + address + ":" + imported.port))
}

private fun defaultAlias(endpoint: String, id: String): String {
    if (!ipv4.containsMatchIn(endpoint) && ':' !in endpoint) {
        endpoint.substringBefore('.').takeIf { it.isNotBlank() }?.let { return it }
    }
    // Stable across sorting and reconnects, including machines with the same login.
    val suffix = id.hashCode().toUInt().toString(16).takeLast(4).padStart(4, '0').uppercase(Locale.ROOT)
    return "远程电脑 · $suffix"
}
