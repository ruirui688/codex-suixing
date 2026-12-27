package com.codex.remote.data.rpc

import com.codex.remote.canReadAttachment
import com.codex.remote.domain.*
import java.util.Base64
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.yield
import kotlinx.serialization.json.*
import org.junit.Assert.*
import org.junit.Test

class RemoteAttachmentTest {
    @Test fun deferredInputsUseTheOriginalThreadAndContentIndex() = runBlocking {
        val ref = Json.parseToJsonElement(
            """{"type":"image","imageRef":{"turnId":"turn","itemId":"message","index":2,"sourceKey":"expected"}}"""
        ).jsonObject
        val file = checkNotNull(inputImage(ref))
        val result = readAttachment(file, RemotePlatform.POSIX, { true }, "conversation") { method, params ->
            assertEquals("thread/images/read", method)
            assertEquals("conversation", params.getValue("threadId").jsonPrimitive.content)
            assertEquals("turn", params.getValue("turnId").jsonPrimitive.content)
            assertEquals("message", params.getValue("itemId").jsonPrimitive.content)
            assertEquals("2", params.getValue("index").jsonPrimitive.content)
            assertEquals("expected", params.getValue("sourceKey").jsonPrimitive.content)
            buildJsonObject { put("url", "data:image/png;base64,iVBORw0KGgo=") }
        }
        assertArrayEquals(Base64.getDecoder().decode("iVBORw0KGgo="), result)
    }

    @Test fun structuredImagesNeverFollowAnExternalUrl() {
        fun input(raw: String) = inputImage(Json.parseToJsonElement(raw).jsonObject)
        assertNull(input("""{"type":"image","url":"https://example.invalid/test.png"}"""))
        assertNull(input("""{"type":"text","text":"file:///private/test.png"}"""))
        assertEquals("/demo.png", input("""{"type":"localImage","path":"/demo.png"}""")?.path)
        assertEquals("iVBORw0KGgo=", input("""{"type":"inputImage","imageUrl":"data:image/png;base64,iVBORw0KGgo="}""")?.inlineBase64)
    }

    private fun metadata(file: Boolean = true, link: Boolean = false, size: Long? = 3) = buildJsonObject {
        put("isDirectory", !file)
        put("isFile", file)
        put("isSymlink", link)
        if (size != null) put("sizeBytes", size)
    }

    private fun response(data: String = "YWJj") = buildJsonObject { put("dataBase64", data) }

    @Test fun generationEventsAndHistoryShareSafeRendering() = runBlocking {
        val raw = Json.parseToJsonElement(
            """{"type":"imageGeneration","id":"im","savedPath":"/sample.png","revisedPrompt":"hidden","result":"data:image/png;base64,iVBORw0KGgo=","status":"completed"}"""
        )
        val event = checkNotNull(CodexRpcClient.parseTimelineItem(raw))
        val history = CodexRpcClient.parseTurnsTimeline(listOf(buildJsonObject { put("items", JsonArray(listOf(raw))) }))
        assertEquals(event, history.single())
        val attachment = checkNotNull(event.attachment)
        assertTrue(attachment.generated)
        assertEquals("/sample.png", attachment.path)
        assertEquals("iVBORw0KGgo=", attachment.inlineBase64)
        for (sensitive in listOf("iVBORw0KGgo=", "/sample.png", "hidden")) assertFalse(event.toString().contains(sensitive))
        assertArrayEquals(Base64.getDecoder().decode("iVBORw0KGgo="), readAttachment(attachment, RemotePlatform.POSIX, { true }) { _, _ ->
            error("Inline data must not trigger remote reads")
        })
    }

    @Test fun pathsAndFileIdOnlyHaveDifferentActions() {
        fun parse(text: String) = checkNotNull(CodexRpcClient.parseTimelineItem(Json.parseToJsonElement(text)))
        val viewed = parse("""{"type":"imageView","id":"v","path":"/demo.png"}""")
        assertEquals(RemoteAttachment(path = "/demo.png"), viewed.attachment)
        val generated = parse("""{"type":"imageGeneration","id":"g","savedPath":"/demo.png","fileId":"opaque"}""")
        assertEquals(RemoteAttachment(path = "/demo.png", generated = true), generated.attachment)
        val reference = parse("""{"type":"imageGeneration","id":"g","savedPath":"/demo.png","result":"opaqueid"}""")
        assertEquals(generated.attachment, reference.attachment)
        val file = parse("""{"type":"imageGeneration","id":"i","fileId":"opaque"}""")
        assertNull(file.attachment)
        assertTrue(file.body.contains("电脑端"))
        assertFalse(file.toString().contains("opaque"))
        assertNull(parse("""{"type":"imageGeneration","id":"url","result":"https://example.invalid/image"}""").attachment)
    }

    @Test fun largeInlinePayloadSpansDecoderChunks() = runBlocking {
        val bytes = ByteArray(128 * 1024 + 1) { it.toByte() }
        val item = imageTimelineItem("id", buildJsonObject {
            put("result", Base64.getEncoder().encodeToString(bytes))
        }, generated = true)
        val loaded = readAttachment(checkNotNull(item.attachment), RemotePlatform.POSIX, { true }) { _, _ ->
            error("unexpected request")
        }
        assertArrayEquals(bytes, loaded)
    }

    @Test fun absoluteWindowsAndPosixPathsArePassedOnlyAsRpcData() = runBlocking {
        for ((path, platform) in listOf(
            "C:\\test files\\demo.bin" to RemotePlatform.WINDOWS, "/files/示例 文档" to RemotePlatform.POSIX,
        )) {
            val calls = mutableListOf<String>()
            val result = readAttachment(RemoteAttachment(path), platform, { true }) { method, params ->
                val requested = params.getValue("path").jsonPrimitive.content
                calls += method
                if (method == "fs/readFile") {
                    assertEquals(path, requested)
                    response()
                } else metadata(file = requested == path)
            }
            assertArrayEquals("abc".toByteArray(), result)
            assertEquals(listOf("fs/getMetadata", "fs/getMetadata", "fs/readFile", "fs/getMetadata"), calls)
        }
    }

    @Test fun rejectsUnsafePathsWithoutRpc() = runBlocking {
        for (path in listOf(
            "", "relative", "file:///tmp/file", "https://example.invalid", "//computer/share/file",
            "/data/../file", "/data/./file", "/data//file", "/file\nname", "\\\\host\\share",
            "C:local", "\\\\?\\C:\\file", "C:\\dir\\..\\file", "C:/nul.png", "C:/file:stream",
            "D:/x/.. /file", "D:/x/file.", "C:\\a\\file\u0000x",
        )) {
            var called = false
            val outcome = runCatching {
                readAttachment(RemoteAttachment(path), RemotePlatform.AUTO, { true }) { _, _ ->
                    called = true
                    metadata()
                }
            }
            assertTrue(outcome.isFailure)
            assertFalse(called)
        }
    }

    @Test fun invalidMetadataAndAncestorLinksNeverReachReadFile() = runBlocking {
        for (info in listOf(
            metadata(link = true), metadata(file = false), metadata(size = null), metadata(size = -1),
            metadata(size = 12L * 1024 * 1024 + 1), JsonObject(emptyMap()),
        )) {
            val calls = mutableListOf<String>()
            assertTrue(runCatching {
                readAttachment(RemoteAttachment("/file"), RemotePlatform.POSIX, { true }) { method, _ ->
                    calls += method
                    info
                }
            }.isFailure)
            assertEquals(listOf("fs/getMetadata"), calls)
        }
        val requests = mutableListOf<String>()
        assertTrue(runCatching {
            readAttachment(RemoteAttachment("/linked/file"), RemotePlatform.POSIX, { true }) { _, params ->
                requests += params.getValue("path").jsonPrimitive.content
                metadata(file = false, link = true)
            }
        }.isFailure)
        assertEquals(listOf("/linked"), requests)
    }

    @Test fun refusesChangedFilesInvalidBase64AndMismatchedSize() = runBlocking {
        for (value in listOf("YWJj", "AA==", "????")) {
            var read = false
            val result = runCatching {
                readAttachment(RemoteAttachment("/file"), RemotePlatform.POSIX, { true }) { method, _ ->
                    if (method == "fs/readFile") {
                        read = true
                        response(value)
                    } else metadata(size = if (read && value == "YWJj") 4L else 3L)
                }
            }
            assertTrue(read)
            assertTrue(result.isFailure)
        }
    }

    @Test fun hostEditsAndThreadSwitchesInvalidateGeneratedImage() {
        val host = SavedConnection(name = "Demo", host = "demo.example", username = "user", authType = AuthType.PHONE)
        val attachment = RemoteAttachment(path = "/demo.png", generated = true)
        val state = AppUiState(activeConnection = host, connectionStatus = ConnectionStatus.CONNECTED,
            selectedThreadId = "t", timeline = listOf(TimelineItem("im", TimelineKind.TOOL, attachment = attachment)))
        assertTrue(state.canReadAttachment(host, "t", attachment))
        assertFalse(state.canReadAttachment(host, "other", attachment))
        assertFalse(state.canReadAttachment(host.copy(host = "other.example"), "t", attachment))
        assertFalse(state.canReadAttachment(host.copy(username = "other"), "t", attachment))
        assertTrue(state.canReadAttachment(host, "t", attachment.copy()))
        assertFalse(state.canReadAttachment(host, "t", attachment.copy(path = "/different.png")))
        assertFalse(state.copy(restoringSession = true).canReadAttachment(host, "t", attachment))
    }

    @Test fun lateRepliesAndSensitiveRpcErrorsAreNotReturned() = runBlocking {
        var selected = true
        var calls = 0
        val file = RemoteAttachment("/file")
        val result = runCatching {
            readAttachment(file, RemotePlatform.POSIX, { selected }) { _, _ ->
                calls++
                selected = false
                metadata()
            }
        }
        assertEquals(1, calls)
        assertTrue(result.isFailure)
        val failure = runCatching {
            readAttachment(file, RemotePlatform.POSIX, { true }) { _, _ -> error("sensitive-backend-detail") }
        }.exceptionOrNull()
        assertNotNull(failure)
        assertFalse(failure.toString().contains("sensitive-backend-detail"))
    }

    @Test fun cancellationReleasesTransferSlotAndTimeoutDoesNotBlockFutureReads() = runTest {
        val file = RemoteAttachment("/file")
        val started = CompletableDeferred<Unit>()
        val pending = async {
            readAttachment(file, RemotePlatform.POSIX, { true }) { _, _ ->
                started.complete(Unit)
                awaitCancellation()
            }
        }
        started.await()
        var secondStarted = false
        val second = async {
            runCatching {
                readAttachment(file, RemotePlatform.POSIX, { true }) { _, _ ->
                    secondStarted = true
                    awaitCancellation()
                }
            }
        }
        yield()
        assertFalse(secondStarted)
        pending.cancelAndJoin()
        assertTrue(pending.isCancelled)
        val failure = second.await().exceptionOrNull()
        assertTrue(secondStarted)
        assertTrue(failure?.message?.contains("超时") == true)
        val empty = readAttachment(file, RemotePlatform.POSIX, { true }) { _, _ -> metadata(size = 0) }
        assertTrue(empty.isEmpty())
        val cancellation = runCatching {
            readAttachment(file, RemotePlatform.POSIX, { true }) { _, _ -> throw CancellationException() }
        }.exceptionOrNull()
        assertTrue(cancellation is CancellationException)
    }
}
