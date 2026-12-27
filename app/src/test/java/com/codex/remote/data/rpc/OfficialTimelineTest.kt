package com.codex.remote.data.rpc

import com.codex.remote.domain.*
import com.codex.remote.withItemDelta
import com.codex.remote.withServerItems
import com.codex.remote.withTurnEvent
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.*
import org.junit.Assert.*
import org.junit.Test

class OfficialTimelineTest {
    private fun json(source: String) = Json.parseToJsonElement(source).jsonObject

    @Test fun bundledProjectedAndLegacyResumeHaveDistinctReadPaths() = runBlocking {
        var requests = 0
        val reader = SavedHistoryReader { method, params ->
            requests++
            assertEquals("thread/turns/list", method)
            assertEquals(JsonPrimitive(true), params["deferImages"])
            assertEquals(JsonPrimitive("full"), params["itemsView"])
            json("""{"data":[{"id":"active","status":"inProgress","items":[]}],"nextCursor":"older"}""")
        }
        val bundled = json("""{"initialTurnsPage":{"data":[],"nextCursor":"bundled"}}""")
        assertEquals(JsonPrimitive("bundled"), reader.firstPage("t", bundled)?.get("nextCursor"))
        assertNull(reader.firstPage("t", json("""{"thread":{"turns":[{"id":"old"}]}}""")))
        assertEquals(0, requests)
        val page = checkNotNull(reader.firstPage("t", json("""{"thread":{"turns":[]}}""")))
        assertEquals(JsonPrimitive("older"), page["nextCursor"])
        assertEquals("active", resumedTurnId(buildJsonObject { put("initialTurnsPage", page) }, null))
        assertEquals(1, requests)
    }

    @Test fun unsupportedImageOptionIsRetriedOnlyOnReadAndRemembered() = runBlocking {
        val calls = mutableListOf<Boolean>()
        val reader = SavedHistoryReader { _, params ->
            calls.add("deferImages" in params)
            if ("deferImages" in params) throw RpcException("unknown field deferImages", -32600)
            json("""{"data":[]}""")
        }
        reader.fullPage("t", null)
        reader.fullPage("t", "older")
        assertEquals(listOf(true, false, false), calls)
    }

    @Test fun summaryExpansionUsesOnlyThatTurnsItemsAndFollowsExclusiveCursors() = runBlocking {
        val cursors = mutableListOf<String?>()
        val reader = SavedHistoryReader { method, params ->
            assertEquals("thread/items/list", method)
            assertEquals(JsonPrimitive("turn"), params["turnId"])
            assertEquals(JsonPrimitive(true), params["deferImages"])
            val cursor = params["cursor"]?.jsonPrimitive?.content
            cursors += cursor
            if (cursor == null) json("""{"data":[
                {"turnId":"turn","item":{"id":"answer","type":"agentMessage","text":"Done"}},
                {"turnId":"other","item":{"id":"other","type":"agentMessage","text":"Not this turn"}},
                {"turnId":"turn","item":{"id":"cmd","type":"commandExecution","command":"pwd"}}
            ],"nextCursor":"older"}""") else json("""{"data":[
                {"turnId":"turn","item":{"id":"cmd","type":"commandExecution","command":"pwd"}},
                {"turnId":"turn","item":{"id":"u","type":"userMessage","content":[]}}
            ],"nextCursor":"older"}""")
        }
        val projected = json("""{"id":"turn","itemsView":"summary","items":[
            {"id":"u","type":"userMessage","content":[{"type":"text","text":"Question"}]},
            {"id":"answer","type":"agentMessage","text":"Done"}
        ]}""")
        val items = reader.project("t", listOf(projected))
        assertEquals(listOf(null, "older"), cursors)
        assertEquals(listOf("u","cmd","answer"), items.map { it.id })
        assertEquals("Question", items.first().body)
        assertTrue(items.all { it.turnId == "turn" })
    }

    @Test fun startAndSteerUseTheSameIdAsTheirPendingRows() {
        val start = CodexRpcClient.turnStartParams("t", "body", "/repo", null, null,
            approvalPolicy = "on-request", mentions = emptyList(), clientUserMessageId = "one")
        val steer = CodexRpcClient.turnSteerParams("t", "turn", "body", emptyList(), emptyList(), "two")
        assertEquals(JsonPrimitive("one"), start["clientUserMessageId"])
        assertEquals(JsonPrimitive("two"), steer["clientUserMessageId"])
        assertEquals(start["input"], steer["input"])
    }

    @Test fun repeatedPromptsWithPicturesResolveByClientIdNotLastMatchingText() {
        val image = RemoteAttachment(path = "/demo.png")
        val pending = TimelineItem("local-1", TimelineKind.USER, body = "same", clientId = "one", attachments = listOf(image))
        val other = pending.copy(id = "local-2", clientId = "two")
        val response = pending.copy(id = "server-2", turnId = "turn", clientId = "two", body = "updated",
            attachments = emptyList())
        val rows = listOf(pending, other).withServerItems(listOf(response, response))
        assertEquals(listOf("local-1", "server-2"), rows.map { it.id })
        assertEquals(listOf(image), rows.last().attachments)
        val oldResponse = pending.copy(id = "server-1", clientId = null)
        assertEquals(listOf("server-1", "server-2"), rows.withServerItems(listOf(oldResponse)).map { it.id })
    }

    @Test fun completionRepairsMissedEventsWithoutStoppingANewerTurn() {
        val old = TimelineItem("a", TimelineKind.AGENT, body = "part", status = "inProgress", turnId = "first")
        val current = old.copy(id = "b", turnId = "second")
        val state = AppUiState(selectedThreadId = "t", isTurnRunning = true, activeTurnId = "second", timeline = listOf(old, current))
        val turn = json("""{"id":"first","items":[{"id":"a","type":"agentMessage","text":"whole"}]}""")
        val end = CodexRpcClient.parseTurnEvent("t", turn, running = false)
        val updated = state.withTurnEvent(end)
        assertEquals("whole", updated.timeline.first().body)
        assertEquals("inProgress", updated.timeline.last().status)
        assertTrue(updated.isTurnRunning)
        assertEquals("second", updated.activeTurnId)
        assertSame(state, state.withTurnEvent(end.copy(threadId = "other")))
    }

    @Test fun moderationAndTurnBoundariesProtectAgainstLateDeltas() {
        val delta = AppServerEvent.ItemDelta("t", "turn", "a", TimelineKind.AGENT, "added")
        for (status in listOf("hidden", "blocked", "completed")) {
            val row = TimelineItem("a", TimelineKind.AGENT, status = status, turnId = "turn")
            val state = AppUiState(selectedThreadId = "t", timeline = listOf(row))
            assertSame(state, state.withItemDelta(delta))
        }
        val state = AppUiState(selectedThreadId = "t").withItemDelta(delta)
        assertSame(state, state.withItemDelta(delta.copy(turnId = "different")))
        assertSame(state, state.withItemDelta(delta.copy(threadId = "different")))
        assertEquals("added", state.timeline.single().body)
    }
}
