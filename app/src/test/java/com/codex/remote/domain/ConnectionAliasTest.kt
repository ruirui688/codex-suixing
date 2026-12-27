package com.codex.remote.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Test

class ConnectionAliasTest {
    private val pc = SavedConnection(
        id = "desktop-a", host = "100.80.16.32", name = "  公司主机 ", username = "demo", authType = AuthType.PHONE,
    )

    @Test fun nicknameWinsOverAddress() {
        assertEquals("公司主机", pc.displayAlias())
        assertEquals("公司主机", pc.copy(host = "office.tail.example.net").displayAlias())
        assertEquals("100.80.16.32", pc.host)
    }

    @Test fun useShortHostnameForPastedOrUnnamedRecords() {
        val dns = "studio.tail.example.net"
        assertEquals("studio", pc.copy(name = dns, host = dns).displayAlias())
        assertEquals("studio", pc.copy(name = "", host = dns).displayAlias())
        assertEquals("studio", pc.copy(name = pc.host, host = dns).displayAlias())
    }

    @Test fun pastedAddressDoesNotBecomeTheDisplayName() {
        val command = "ssh -p 2222 demo@100.80.16.32"
        val draft = ConnectionDraft().withAddressAndAlias(command)
        assertFalse(draft.name.isBlank() || draft.name.contains(pc.host))
        assertEquals("demo", draft.username)
        assertEquals("2222", draft.port)
        assertEquals(pc.host, draft.host)
        assertEquals("办公室", ConnectionDraft(name = "办公室").withAddressAndAlias(command).name)
        assertEquals("office", ConnectionDraft().withAddressAndAlias("ssh demo@office.tail.example.net").name)
    }

    @Test fun addressFallbackIsStableAndDoesNotExposeIp() {
        val old = pc.copy(name = pc.host)
        val label = old.displayAlias()
        assertFalse(label.contains(pc.host))
        assertEquals(label, old.copy(name = "demo@100.80.16.32:22", lastUsedAt = 123).displayAlias())
        assertNotEquals(label, old.copy(id = "desktop-b").displayAlias())
        assertEquals(label, old.copy(host = "fd00:abcd::4", name = "[fd00:abcd::4]:22").displayAlias())
        assertEquals(label, old.copy(host = "::1", name = "::1").displayAlias())
    }
}
