package com.codex.remote.data.rpc

import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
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

    private val projectedTurn = json("""{"id":"turn","itemsView":"summary","items":[]}""")

    @Test fun itemPagesMustFinishBeforeCommittingTheTurn() {
        for (failure in listOf("denied", "missing", "loop")) {
            var calls = 0
            val history = SavedHistoryReader { method, params ->
                assertEquals("thread/items/list", method)
                assertTrue(++calls <= 2)
                if ("cursor" in params) {
                    if (failure == "denied") throw RpcException("Permission denied", -32000)
                    if (failure == "missing") return@SavedHistoryReader json("{}")
                }
                json("""{"data":[{"turnId":"turn","item":{"type":"agentMessage","id":"a","text":"Newest"}}],"nextCursor":"more"}""")
            }
            val error = assertThrows(RpcException::class.java) {
                runBlocking { history.project("thread", listOf(projectedTurn)) }
            }
            assertEquals(2, calls)
            if (failure == "denied") assertEquals(-32000, error.code)
        }
    }

    @Test fun unsupportedItemApiRetriesAFullTurnWithoutResuming() = runBlocking {
        val methods = mutableListOf<String>()
        val history = SavedHistoryReader { method, params ->
            methods += method
            when {
                method == "thread/items/list" -> throw RpcException("Method not found", -32601)
                params["itemsView"]?.jsonPrimitive?.content == "summary" ->
                    json("""{"data":[$projectedTurn]}""")
                else -> json("""{"data":[{"id":"turn","itemsView":"full","items":[
                    {"type":"agentMessage","id":"reply","text":"Full reply"}
                ]}],"nextCursor":"old"}""")
            }
        }
        val page = history.latest("thread")
        assertEquals(listOf("thread/turns/list", "thread/items/list", "thread/turns/list"), methods)
        assertEquals("Full reply", page.timeline.single().body)
        assertEquals("old", page.nextCursor)
    }

    private fun commandEntry(id: String, deferred: Boolean, turn: String = "turn") =
        """{"turnId":"$turn","outputDeferred":$deferred,"item":{"type":"commandExecution","id":"$id","command":"pwd","aggregatedOutput":${if (deferred) "null" else "\"output-$id\""}}}"""

    @Test fun deferredOutputsAreBatchedAndRestoredInTheirOriginalPosition() = runBlocking {
        val batches = mutableListOf<Int>()
        val history = SavedHistoryReader { method, params ->
            assertEquals("thread", params.getValue("threadId").jsonPrimitive.content)
            assertEquals("turn", params.getValue("turnId").jsonPrimitive.content)
            assertEquals("true", params.getValue("deferImages").jsonPrimitive.content)
            assertFalse(params.containsKey("deferOutput"))
            if (method == "thread/items/list") {
                val start = params["cursor"]?.jsonPrimitive?.content?.toInt() ?: 102
                val stop = maxOf(1, start - 49)
                val rows = (start downTo stop).joinToString(",") { commandEntry(it.toString(), it != 2) }
                val cursor = if (stop > 1) "\"${stop - 1}\"" else "null"
                json("""{"data":[$rows],"nextCursor":$cursor}""")
            } else {
                assertEquals("thread/items/read", method)
                val ids = params.getValue("itemIds").jsonArray.map { it.jsonPrimitive.content }
                batches.add(ids.size)
                assertFalse("2" in ids)
                val rows = ids.reversed().joinToString(",") { commandEntry(it, false) }
                json("""{"data":[${commandEntry("extra", false)},$rows]}""")
            }
        }
        val items = history.project("thread", listOf(projectedTurn))
        assertEquals(listOf(100, 1), batches)
        assertEquals((1..102).map { "output-$it" }, items.map { it.body })
    }

    @Test fun aDeferredRowCannotBeSatisfiedByAnUnrelatedOrIncompleteResponse() {
        for (row in listOf("", commandEntry("id", true), commandEntry("id", false, "other"),
            commandEntry("different", false))) {
            val history = SavedHistoryReader { method, _ ->
                if (method == "thread/items/list") json("""{"data":[${commandEntry("id", true)}]}""")
                else json("""{"data":[$row]}""")
            }
            assertThrows(RpcException::class.java) {
                runBlocking { history.project("thread", listOf(projectedTurn)) }
            }
        }
    }
}
