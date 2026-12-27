// Modified for Codex Suixing, based on Codex Remote for Android v0.1.2.
package com.codex.remote.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ConnectionDraftValidationTest {
    private val validDraft = ConnectionDraft(
        name = "Devbox",
        host = "devbox.example.com",
        port = "22",
        username = "developer",
        password = "secret",
    )

    @Test
    fun reportsAllMissingRequiredFieldsInFormOrder() {
        assertEquals(
            listOf(
                ConnectionDraftIssue.CONNECTION_NAME,
                ConnectionDraftIssue.HOST,
                ConnectionDraftIssue.USERNAME,
                ConnectionDraftIssue.PASSWORD,
            ),
            ConnectionDraft().validationIssues(),
        )
    }

    @Test
    fun rejectsPortsOutsideSshRange() {
        assertEquals(listOf(ConnectionDraftIssue.PORT), validDraft.copy(port = "0").validationIssues())
        assertEquals(listOf(ConnectionDraftIssue.PORT), validDraft.copy(port = "65536").validationIssues())
        assertTrue(validDraft.copy(port = "65535").validationIssues().isEmpty())
    }

    @Test
    fun requiresTheSelectedAuthenticationSecret() {
        assertEquals(
            listOf(ConnectionDraftIssue.PRIVATE_KEY),
            validDraft.copy(authType = AuthType.PRIVATE_KEY, password = "").validationIssues(),
        )
    }

    @Test
    fun acceptsAnExistingEncryptedSecretWhenEditing() {
        val existing = SavedConnection(
            name = "Devbox",
            host = "devbox.example.com",
            username = "developer",
            authType = AuthType.PRIVATE_KEY,
            encryptedPrivateKey = "encrypted",
        )

        assertTrue(
            validDraft.copy(authType = AuthType.PRIVATE_KEY, password = "").validationIssues(existing).isEmpty(),
        )
    }

    @Test fun fingerprintAndPublicKeysAreNeverValidLoginSecrets() {
        val draft = validDraft.copy(authType = AuthType.PRIVATE_KEY)
        assertEquals(listOf(ConnectionDraftIssue.FINGERPRINT), draft.copy(privateKey = " SHA256:abc ").validationIssues())
        assertEquals(ConnectionDraftIssue.PUBLIC_KEY, keyProblem("ssh-ed25519 AAAA demo"))
        assertEquals(ConnectionDraftIssue.KEY_FORMAT, keyProblem("C:\\Users\\test\\.ssh\\id_rsa"))
        assertEquals(ConnectionDraftIssue.KEY_FORMAT, keyProblem("-----BEGIN OPENSSH PRIVATE KEY-----\nxyz"))
    }

    @Test fun keyEnvelopeAndMobileKey() {
        val input = "\uFEFF-----BEGIN OPENSSH PRIVATE KEY-----\r\npayload\r\n-----END OPENSSH PRIVATE KEY----- "
        assertTrue(validDraft.copy(authType = AuthType.PRIVATE_KEY, privateKey = input).validationIssues().isEmpty())
        assertTrue(validDraft.copy(authType = AuthType.PHONE, password = "").validationIssues().isEmpty())
        assertTrue(input.normalizedSshKey().endsWith("-----\n"))
        assertTrue(!input.normalizedSshKey().contains('\r'))
    }

    @Test fun changedTargetCannotRetainAnotherAccountsPasswordKeyOrPassphrase() {
        val existing = SavedConnection(
            name = validDraft.name, host = validDraft.host, username = validDraft.username,
            authType = AuthType.PASSWORD, encryptedPassword = "ciphertext",
        )
        val keyLogin = existing.copy(
            authType = AuthType.PRIVATE_KEY, encryptedPassword = "",
            encryptedPrivateKey = "ciphertext", encryptedPassphrase = "ciphertext",
        )
        val blank = validDraft.copy(id = existing.id, password = "")
        assertTrue(blank.copy(name = "Renamed").validationIssues(existing).isEmpty())
        assertTrue(blank.copy(authType = AuthType.PRIVATE_KEY).validationIssues(keyLogin).isEmpty())
        for (changed in listOf(
            blank.copy(host = "another.example.org"),
            blank.copy(port = "2022"),
            blank.copy(username = "other"),
            blank.copy(id = "different-record"),
        )) {
            assertEquals(null, changed.reusableCredentials(existing))
            assertEquals(listOf(ConnectionDraftIssue.PASSWORD), changed.validationIssues(existing))
            val keyDraft = changed.copy(authType = AuthType.PRIVATE_KEY)
            assertEquals(null, keyDraft.reusableCredentials(keyLogin))
            assertEquals(listOf(ConnectionDraftIssue.PRIVATE_KEY), keyDraft.validationIssues(keyLogin))
            assertTrue(changed.copy(password = validDraft.password).validationIssues(existing).isEmpty())
            assertTrue(changed.copy(authType = AuthType.PHONE).validationIssues(existing).isEmpty())
        }
    }

    @Test fun malformedPastesCannotBecomePlaintextHostMetadata() {
        for (input in listOf(
            "ssh user:pass@host", "ssh://user:pass@host", "user:pass@host", "user@host",
            "ssh -i path user@host", "host:2222", "[::1]:2222", "host\npassword",
            "host/path", "host\\path", "host?token=value", "host\u0000x",
        )) {
            assertEquals(listOf(ConnectionDraftIssue.HOST), validDraft.withHostInput(input).validationIssues())
        }
    }

    @Test fun allowsHostnamesNumericAddressesAndTheSupportedSshCommand() {
        for (input in listOf(
            "workstation", "dev_box.example.", "192.0.2.1", "2001:db8::1", "[::1]",
            "fe80::1%wlan0", "ssh -p 2222 dev@office.example",
        )) {
            assertTrue(input, validDraft.withHostInput(input).validationIssues().isEmpty())
        }
    }
}
