package com.codex.remote.data.rpc

import com.codex.remote.domain.TimelineKind
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ThreadItemContentTest {
    private fun parse(text: String) = requireNotNull(CodexRpcClient.parseTimelineItem(Json.parseToJsonElement(text)))

    @Test fun historyAndLiveEventsShareTheV2ThreadItemDecoder() {
        val turns = Json.parseToJsonElement("""
            [{"id":"turn","items":[
                {"type":"userMessage","id":"1","content":[{"type":"text","text":"hello"}]},
                {"type":"hookPrompt","id":"2","fragments":[{"text":"context","hookRunId":"private"}]},
                {"type":"agentMessage","id":"3","text":"reply","moderation":null},
                {"type":"functionCallOutput","id":"4","name":"check","output":"ok"},
                {"type":"plan","id":"5","text":"plan"},
                {"type":"reasoning","id":"6","summary":["first","second"],"content":["private"]},
                {"type":"commandExecution","id":"7","command":"pwd","aggregatedOutput":"/work"},
                {"type":"fileChange","id":"8","changes":[{"path":"report","kind":{"type":"update"},"diff":"+edit"}]},
                {"type":"mcpToolCall","id":"9","tool":"query","error":{"message":"unavailable"}},
                {"type":"dynamicToolCall","id":"10","tool":"list","contentItems":[{"type":"inputText","text":"done"}]},
                {"type":"collabAgentToolCall","id":"11","tool":"wait","agentsStates":{"private":{"status":"completed","message":"ready"}}},
                {"type":"subAgentActivity","id":"12","agentPath":"worker","kind":"started"},
                {"type":"webSearch","id":"13","query":"docs","action":{"type":"search","queries":["one","two"]},"results":[{"secret":"private"}]},
                {"type":"imageView","id":"14","path":"/work/image.png"},
                {"type":"sleep","id":"15","durationMs":250},
                {"type":"imageGeneration","id":"16","savedPath":"/work/out.png","status":"completed"},
                {"type":"enteredReviewMode","id":"17","review":"start"},
                {"type":"exitedReviewMode","id":"18","review":"finish"},
                {"type":"contextCompaction","id":"19"},
                {"type":"futureEvent","id":"20","payload":"private"}
            ]}]
        """).jsonArray
        val history = CodexRpcClient.parseTurnsTimeline(turns)
        assertEquals((1..19).map(Int::toString), history.map { it.id })
        assertFalse(history.toString().contains("private"))
        assertEquals("context", history[1].body)
        assertEquals("ok", history[3].body)
        assertEquals("first\nsecond", history[5].body)
        assertEquals("unavailable", history[8].body)
        assertEquals("ready", history[10].body)
        assertEquals("one\ntwo", history[12].body)
        assertEquals("/work/image.png", history[13].attachment?.path)
        assertEquals("250 ms", history[14].body)
        assertEquals("/work/out.png", history[15].attachment?.path)
        assertEquals(TimelineKind.COMPACTION, history.last().kind)
        assertEquals(history[3].body, parse("""{"type":"functionCallOutput","id":"4","name":"check","output":"ok"}""").body)
    }

    @Test fun userIdentityAndImageReferencesRemainStructured() {
        val message = parse("""
            {"type":"userMessage","id":"item","clientId":"client-1","content":[
                {"type":"text","text":"compare"},
                {"type":"image","imageRef":{"turnId":"t","itemId":"item","index":0,"sourceKey":"private"}},
                {"type":"localImage","path":"/work/input.jpg"},
                {"type":"image","url":"data:image/png;base64,YWJj"},
                {"type":"image","fileId":"private"},
                {"type":"audio","fileId":"private"}
            ]}
        """)
        assertEquals("client-1", message.clientId)
        assertEquals("compare\n[图片]\n[音频]", message.body)
        assertEquals(3, message.attachments.size)
        assertEquals(0, message.attachments[0].imageRef?.index)
        assertEquals("/work/input.jpg", message.attachments[1].path)
        assertEquals("YWJj", message.attachments[2].inlineBase64)
        assertFalse(message.toString().contains("YWJj"))
        assertFalse(message.toString().contains("private"))
        assertNull(message.attachment)
    }

    @Test fun moderatedAnswersNeverIncludeHiddenTextOrQuestions() {
        for (mode in listOf("hide", "block", "future")) {
            val result = parse("""
                {"type":"agentMessage","id":"a","text":"private","questions":[{"title":"private"}],
                 "moderation":{"moderated":false,"display":{"mode":"$mode","version":1}}}
            """)
            assertFalse(result.toString().contains("private"))
            assertEquals(if (mode == "block") "blocked" else "hidden", result.status)
        }
        val hidden = parse("""{"type":"agentMessage","id":"a","text":"private","moderation":{"moderated":true,"display":null}}""")
        assertFalse(hidden.body.contains("private"))
        val visible = parse("""
            {"type":"agentMessage","id":"b","text":"done","moderation":{"moderated":false,"display":{"mode":"show","version":1}},
             "questions":[{"title":"next?","options":["yes","no"]}]}
        """)
        assertEquals("done\n\nnext?\n- yes\n- no", visible.body)
    }

    @Test fun functionDynamicAndMcpUseOnlyDisplayableOutputFields() {
        val function = parse("""
            {"type":"functionCallOutput","id":"f","name":"query","output":[
                {"type":"input_text","text":"ok"},
                {"type":"input_image","image_url":"data:image/png;base64,YWJj"},
                {"type":"encrypted_content","encrypted_content":"private","text":"private"}
            ]}
        """)
        val dynamic = parse("""
            {"type":"dynamicToolCall","id":"d","tool":"query","arguments":{"token":"private"},"contentItems":[
                {"type":"inputText","text":"ok"},
                {"type":"inputImage","imageUrl":"data:image/png;base64,YWJj"}
            ]}
        """)
        val mcp = parse("""
            {"type":"mcpToolCall","id":"m","tool":"query","arguments":{"password":"private"},
             "result":{"content":[{"type":"text","text":"ok"},{"type":"image","data":"YWJj","mimeType":"image/png"},
                 {"type":"unrecognized","text":"private"},{"type":"text","text":{"token":"private"}}],
                 "structuredContent":{"token":"private"},"_meta":{"token":"private"}}}
        """)
        for (item in listOf(function, dynamic, mcp)) {
            assertEquals("query", item.title)
            assertEquals("ok", item.body)
            assertEquals("YWJj", item.attachments.single().inlineBase64)
            assertFalse(item.toString().contains("private"))
            assertFalse(item.toString().contains("YWJj"))
        }
    }

    @Test fun malformedAndUnsupportedOutputsDoNotDumpWirePayloads() {
        val tool = parse("""
            {"type":"functionCallOutput","id":"f","output":[null,123,{"type":"input_text","text":"{\"state\":\"private\"}"},
                {"type":"input_text","text":"data:image/png;base64,cHJpdmF0ZQ=="}]}
        """)
        assertTrue(tool.body.isEmpty())
        assertTrue(tool.attachments.isEmpty())
        assertNull(CodexRpcClient.parseTimelineItem(Json.parseToJsonElement("""{"type":"unknown","text":"private"}""")))
    }
}
