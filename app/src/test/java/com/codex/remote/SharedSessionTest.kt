package com.codex.remote

import com.codex.remote.data.rpc.resumedTurnId
import com.codex.remote.data.ssh.isRunningDaemon
import com.codex.remote.data.ssh.sharedCodexCommand
import com.codex.remote.domain.RemotePlatform
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.*
import org.junit.Test

class SharedSessionTest {
    @Test fun onlyRunningDaemonEnablesProxy() {
        assertTrue(isRunningDaemon("""{"status":"running","socketPath":"test"}"""))
        assertFalse(isRunningDaemon("""{"status":"stopped"}"""))
        assertFalse(isRunningDaemon("""{"error":{"status":"running"}}"""))
        assertFalse(isRunningDaemon("no daemon"))
        assertTrue(sharedCodexCommand(RemotePlatform.POSIX, false).contains("app-server proxy"))
    }

    @Test fun activeTurnInNewPage() {
        val page = Json.parseToJsonElement("""{"initialTurnsPage":{"data":[{"id":"a","status":"inProgress"},{"id":"old","status":"completed"}]}}""").jsonObject
        assertEquals("a", resumedTurnId(page, null))
    }

    @Test fun legacyAndFinishedSessions() {
        val result = Json.parseToJsonElement("{}").jsonObject
        val legacy = Json.parseToJsonElement("""{"turns":[{"id":"1","status":"completed"},{"id":"2","status":"inProgress"}]}""").jsonObject
        assertEquals("2", resumedTurnId(result, legacy))
        val done = Json.parseToJsonElement("""{"turns":[{"id":"1","status":"inProgress"},{"id":"2","status":"completed"}]}""").jsonObject
        assertNull(resumedTurnId(result, done))
        assertNull(resumedTurnId(result, null))
    }
}
