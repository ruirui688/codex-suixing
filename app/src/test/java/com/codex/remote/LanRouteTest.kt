package com.codex.remote

import com.codex.remote.domain.*
import org.junit.Assert.*
import org.junit.Test
import java.io.EOFException

class LanRouteTest {
    private val host = SavedConnection(name = "本机", host = "100.64.0.2", username = "me",
        authType = AuthType.PHONE, lanHost = "192.168.1.2")

    @Test fun noAlternateBeforeTrustOrWithoutOptIn() {
        assertNull(host.preferredLanHost())
        val trusted = host.copy(hostKeyFingerprint = "verified")
        assertEquals(host.lanHost, trusted.preferredLanHost())
        assertNull(trusted.copy(lanHost = "").preferredLanHost())
        assertNull(trusted.copy(host = host.lanHost).preferredLanHost())
    }

    @Test fun privateAddressValidation() {
        for (ip in listOf("10.0.0.1", "172.16.0.2", "172.31.255.253", "192.168.1.2"))
            assertTrue(ip, isPrivateIpv4(ip))
        for (ip in listOf("100.66.0.1", "192.168.1.256", "172.32.0.2", "127.0.0.1",
                "10.1", "010.10.10.10", "10.0.0.+1", "192.168.1.2:22", "localhost", "")) {
            assertFalse(ip, isPrivateIpv4(ip))
            if (ip.isNotEmpty()) assertTrue(ConnectionDraftIssue.LAN_HOST in ConnectionDraft(lanHost = ip).validationIssues())
        }
    }

    @Test fun transientLossOnlyAndBoundedRetries() {
        assertTrue(EOFException().isTemporaryDrop())
        assertFalse(SecurityException("Host changed", EOFException()).isTemporaryDrop())
        assertFalse(IllegalStateException("Bad login").isTemporaryDrop())
        assertEquals(650L, recoveryDelay(0))
        assertEquals(20_000L, recoveryDelay(5))
        assertNull(recoveryDelay(6))
    }
}
