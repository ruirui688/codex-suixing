package com.codex.remote.domain

// Import connection fields only. No command is executed and no credentials are imported.
private val sshDestination = Regex(
    """ssh(?:\s+-p\s+([0-9]{1,5}))?\s+([a-zA-Z0-9_][a-zA-Z0-9._-]{0,63})@([a-zA-Z0-9][a-zA-Z0-9.-]{0,252})"""
)

internal fun ConnectionDraft.withHostInput(input: String): ConnectionDraft {
    val match = sshDestination.matchEntire(input.trim()) ?: return copy(host = input)
    val (number, user, address) = match.destructured
    return copy(host = address, port = number.ifEmpty { "22" }, username = user, name = name.ifBlank { address })
}

private val hostLabel = Regex("""[\p{L}\p{N}_-][\p{L}\p{N}\p{M}_-]{0,62}""")
private val ipv6Literal = Regex("""[0-9A-Fa-f:.]+(?:%[A-Za-z0-9_.-]+)?""")

// Never persist unparsed SSH commands, userinfo or URLs as plaintext host metadata.
// URI validates a numeric IPv6 literal locally without DNS or socket access.
internal fun isSshHost(value: String): Boolean {
    if (value.length !in 1..254) return false
    if (':' in value) {
        val address = value.removeSurrounding("[", "]")
        if (!ipv6Literal.matches(address)) return false
        return try {
            java.net.URI("ssh://[$address]").host != null
        } catch (_: java.net.URISyntaxException) {
            false
        }
    }
    return value.removeSuffix(".").split('.').all { hostLabel.matches(it) }
}
