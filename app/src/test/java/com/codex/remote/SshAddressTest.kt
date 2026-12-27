package com.codex.remote

import com.codex.remote.domain.ConnectionDraft
import com.codex.remote.domain.withHostInput
import org.junit.Assert.*
import org.junit.Test

class SshAddressTest {
    @Test fun importConnectionOnly() {
        val parsed = ConnectionDraft().withHostInput("ssh -p 2222 developer@100.75.0.8")
        assertEquals("100.75.0.8", parsed.host)
        assertEquals("100.75.0.8", parsed.name)
        assertEquals("developer", parsed.username)
        assertEquals("2222", parsed.port)
    }

    @Test fun preserveNicknameAndRawHost() {
        val draft = ConnectionDraft(name = "工作站", username = "local")
        assertEquals(draft.copy(host = "server"), draft.withHostInput("server"))
        assertEquals("工作站", draft.withHostInput("ssh account@office").name)
        assertEquals("22", draft.withHostInput("ssh account@office").port)
    }

    @Test fun neverParseCommandsOptionsOrSecrets() {
        for(value in listOf("ssh dev@host ls", "ssh -i file dev@host", "ssh dev@host;echo", "ssh dev:secret@host")) {
            assertEquals("", ConnectionDraft().withHostInput(value).username)
        }
    }
}
