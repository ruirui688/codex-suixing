package com.codex.remote.data.rpc

import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.*
import org.junit.Test

class SavedHistoryReaderTest {
    private fun json(value: String) = Json.parseToJsonElement(value).jsonObject

    private val summary = json(
        """{
            "data":[
                {"id":"new","items":[{"id":"u","type":"userMessage","content":[{"type":"text","text":"Continue"}]}]},
                {"id":"old","items":[{"id":"a","type":"agentMessage","text":"Previous answer"}]}
            ],
            "nextCursor":"older"
        }""",
    )

    @Test fun smallInitialPageThenMergeOnlyTheSameTurnsRecentItems() = runBlocking {
        val methods = mutableListOf<String>()
        val history = SavedHistoryReader { method, params ->
            methods += method
            assertEquals("thread", params.getValue("threadId").jsonPrimitive.content)
            when (method) {
                "thread/turns/list" -> {
                    assertEquals("summary", params.getValue("itemsView").jsonPrimitive.content)
                    assertEquals("desc", params.getValue("sortDirection").jsonPrimitive.content)
                    summary
                }
                "thread/items/list" -> {
                    assertEquals("desc", params.getValue("sortDirection").jsonPrimitive.content)
                    json("""{"data":[
                        {"turnId":"new","item":{"id":"b","type":"agentMessage","text":"Progress"}},
                        {"turnId":"new","item":{"id":"r","type":"reasoning","summary":[{"text":"Summary"}]}},
                        {"turnId":"new","item":{"id":"u","type":"userMessage","content":[]}},
                        {"turnId":"old","item":{"id":"x","type":"agentMessage","text":"Unrelated"}}
                    ]}""")
                }
                else -> error("Unexpected RPC: $method")
            }
        }
        val first = history.latest("thread")
        assertEquals("older", first.nextCursor)
        assertEquals(listOf("Previous answer", "Continue"), first.timeline.map { it.body })
        assertEquals(listOf("thread/turns/list"), methods)
        val second = history.latest("thread")
        assertEquals(listOf("a", "u", "r", "b"), second.timeline.map { it.id })
        assertEquals(listOf("Previous answer", "Continue", "Summary", "Progress"), second.timeline.map { it.body })
    }

    @Test fun rejectingSummaryRetriesOnlyOneFullTurn() = runBlocking {
        val methods = mutableListOf<String>()
        val history = SavedHistoryReader { method, params ->
            assertEquals("thread/turns/list", method)
            val view = params.getValue("itemsView").jsonPrimitive.content
            methods += view
            if (view == "summary") throw RpcException("unknown variant summary", -32600)
            assertEquals("1", params.getValue("limit").jsonPrimitive.content)
            summary
        }
        repeat(2) { assertEquals("older", history.latest("thread").nextCursor) }
        assertEquals(listOf("summary", "full", "full"), methods)
    }

    @Test fun olderServerFallsBackToChronologicalReadWithoutResuming() = runBlocking {
        val history = SavedHistoryReader { method, params ->
            if (method == "thread/turns/list") throw RpcException("Method not found", -32601)
            assertEquals("thread/read", method)
            assertEquals("true", params.getValue("includeTurns").jsonPrimitive.content)
            json("""{"thread":{"turns":[
                {"items":[{"id":"1","type":"agentMessage","text":"First"}]},
                {"items":[{"id":"2","type":"agentMessage","text":"Last"}]}
            ]}}""")
        }
        val page = history.latest("thread")
        assertEquals(listOf("First", "Last"), page.timeline.map { it.body })
        assertNull(page.nextCursor)
    }

    @Test fun lockedPaginationOnlyTriesTheReadOnlyThreadEndpoint() = runBlocking {
        val methods = mutableListOf<String>()
        val history = SavedHistoryReader { method, _ ->
            methods += method
            if (method == "thread/turns/list") throw RpcException("Thread already has an active writer", -32600)
            json("""{"thread":{"turns":[{"items":[{"id":"a","type":"agentMessage","text":"Saved"}]}]}}""")
        }
        assertEquals("Saved", history.latest("thread").timeline.single().body)
        assertEquals(listOf("thread/turns/list", "thread/read"), methods)
    }

    @Test fun authorizationFailuresRemainErrors() {
        val methods = mutableListOf<String>()
        val history = SavedHistoryReader { method, _ ->
            methods += method
            throw RpcException("Permission denied", -32000)
        }
        assertThrows(RpcException::class.java) { runBlocking { history.latest("thread") } }
        assertEquals(listOf("thread/turns/list"), methods)
    }

    @Test fun missingOptionalDetailsDoNotDiscardTheSnapshot() = runBlocking {
        val history = SavedHistoryReader { method, _ ->
            if (method == "thread/items/list") throw RpcException("Unknown method", -32601)
            summary
        }
        assertEquals(history.latest("thread"), history.latest("thread"))
    }
}
