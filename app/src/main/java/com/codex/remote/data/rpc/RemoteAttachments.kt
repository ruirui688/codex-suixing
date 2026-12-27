package com.codex.remote.data.rpc

import com.codex.remote.domain.RemoteAttachment
import com.codex.remote.domain.RemotePlatform
import com.codex.remote.domain.ThreadImageRef
import com.codex.remote.domain.TimelineItem
import com.codex.remote.domain.TimelineKind
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import java.util.Base64

private const val MAX_BYTES = 12 * 1024 * 1024
private const val MAX_BASE64 = MAX_BYTES / 3 * 4
private const val TOO_LARGE = "附件超过 12 MiB，暂时无法打开"
private const val INVALID_DATA = "附件数据不完整或格式不正确"
private const val INVALID_PATH = "仅可打开远端电脑上的本地绝对路径"
private const val CHANGED = "文件已变更，请重新打开"
private val imageDataHeader = Regex("""data:image/[a-z0-9.+-]+;base64""", RegexOption.IGNORE_CASE)
private val reservedWindows = Regex("""(?i)(?:con|prn|aux|nul|com[0-9¹²³]|lpt[0-9¹²³]|conin\$|conout\$)(?:\..*)?""")

// One memory-heavy transfer at a time, including across multiple open computers.
private val transfers = Semaphore(1)
internal class AttachmentFailure(message: String) : IllegalStateException(message)

private fun JsonObject.text(key: String): String? =
    (get(key) as? JsonPrimitive)?.takeIf { it.isString }?.contentOrNull

private fun inlineImage(text: String): String? {
    if (text.isEmpty() || text.length > MAX_BASE64 + 128) return null
    val value = if (text.startsWith("data:", ignoreCase = true)) {
        val comma = text.indexOf(',')
        if (comma !in 1..127 || !imageDataHeader.matches(text.substring(0, comma))) return null
        text.substring(comma + 1)
    } else text
    if (value.isEmpty() || value.length > MAX_BASE64 || value.length % 4 == 1) return null
    return value.takeIf { data ->
        data.all { it in 'A'..'Z' || it in 'a'..'z' || it in '0'..'9' || it == '/' || it == '+' || it == '=' }
    }
}

// Some releases use result for an opaque reference even when savedPath is available.
// Do not mistake a short alphanumeric reference for the image itself.
private fun String.hasImageHeader(): Boolean {
    if (length < 12) return false
    val bytes = try { Base64.getDecoder().decode(take(minOf(24, length - length % 4))) }
        catch (_: IllegalArgumentException) { return false }
    val header = String(bytes, Charsets.ISO_8859_1)
    return header.startsWith("\u0089PNG\r\n\u001a\n") || header.startsWith("\u00ff\u00d8\u00ff") ||
        header.startsWith("GIF87a") || header.startsWith("GIF89a") || header.startsWith("BM") ||
        (header.startsWith("RIFF") && header.startsWith("WEBP", 8)) || header.startsWith("ftyp", 4)
}

private fun JsonObject.imageReference(): ThreadImageRef? {
    val ref = get("imageRef") as? JsonObject ?: return null
    return ThreadImageRef(
        turnId = ref.text("turnId")?.takeIf { it.isNotBlank() } ?: return null,
        itemId = ref.text("itemId")?.takeIf { it.isNotBlank() } ?: return null,
        index = (ref["index"] as? JsonPrimitive)?.longOrNull?.takeIf { it in 0..Int.MAX_VALUE }?.toInt() ?: return null,
        sourceKey = ref.text("sourceKey"),
    )
}

// Decode Codex UserInput, deferred ThreadListInput, dynamic tool and MCP image blocks.
// Never follow a network URL from a message or infer a path from its display text.
internal fun inputImage(content: JsonObject): RemoteAttachment? {
    content.imageReference()?.let { return RemoteAttachment(imageRef = it) }
    val value = when (content.text("type")) {
        "localImage" -> return content.text("path")?.takeIf { it.length in 1..4096 }?.let { RemoteAttachment(path = it) }
        "image" -> content.text("url") ?: content.text("data")
        "input_image" -> content.text("image_url") ?: content.text("imageUrl")
        "inputImage" -> content.text("imageUrl")
        else -> null
    } ?: return null
    return inlineImage(value)?.let { RemoteAttachment(inlineBase64 = it) }
}

internal fun imageTimelineItem(id: String, item: JsonObject, generated: Boolean): TimelineItem {
    val status = item.text("status")?.takeIf { it in setOf("inProgress", "in_progress", "generating", "queued", "completed", "failed", "cancelled", "canceled", "error", "success") }.orEmpty()
    val failed = status in setOf("failed", "cancelled", "canceled", "error") || item["failure"] is JsonObject
    val path = item.text(if (generated) "savedPath" else "path")
        ?.takeIf { it.length <= 4096 && it.isNotBlank() }.orEmpty()
    val result = if (generated && !failed) item.text("result").orEmpty() else ""
    val inline = inlineImage(result)?.takeIf { path.isEmpty() || it.hasImageHeader() }.orEmpty()
    val ref = item.imageReference()
    val attachment = if (!failed && (ref != null || path.isNotEmpty() || inline.isNotEmpty())) {
        RemoteAttachment(path = path, inlineBase64 = inline, generated = generated, imageRef = ref)
    } else null
    val message = when {
        failed -> "图片生成未完成"
        attachment != null -> ""
        !generated -> "远端未提供可打开的图片路径"
        status in setOf("inProgress", "in_progress", "generating", "queued") -> "正在生成图片…"
        !item.text("fileId").isNullOrBlank() -> "远端仅返回图片编号，请在电脑端查看原图"
        result.length > MAX_BASE64 -> TOO_LARGE
        else -> "远端未提供可预览的图片"
    }
    return TimelineItem(
        id, TimelineKind.TOOL, title = if (generated) "生成图片" else "查看图片",
        body = message, status = status, attachment = attachment,
    )
}

private fun checkedPath(path: String, platform: RemotePlatform): List<String> {
    if (path.length !in 2..4096 || path.any { it.isISOControl() }) throw AttachmentFailure(INVALID_PATH)
    val windows = path.length >= 4 && (path[0] in 'A'..'Z' || path[0] in 'a'..'z') &&
        path[1] == ':' && (path[2] == '\\' || path[2] == '/')
    if (windows && platform == RemotePlatform.POSIX || !windows && platform == RemotePlatform.WINDOWS)
        throw AttachmentFailure(INVALID_PATH)
    if (!windows && (!path.startsWith('/') || '\\' in path)) throw AttachmentFailure(INVALID_PATH)

    // Reject UNC, device paths, traversal, alternate streams and Windows name aliases.
    val paths = mutableListOf<String>()
    var start = if (windows) 3 else 1
    for (end in start..path.length) {
        if (end != path.length && path[end] != '/' && path[end] != '\\') continue
        val part = path.substring(start, end)
        if (part.isEmpty() || part == "." || part == ".." || paths.size >= 64 ||
            windows && (part.endsWith('.') || part.endsWith(' ') || part.any { it in ":<>\"|?*" } ||
                reservedWindows.matches(part))) throw AttachmentFailure(INVALID_PATH)
        paths.add(path.substring(0, end))
        start = end + 1
    }
    return paths
}

private suspend fun decoded(data: String, size: Long? = null): ByteArray = withContext(Dispatchers.Default) {
    if (data.length > MAX_BASE64) throw AttachmentFailure(TOO_LARGE)
    val padding = if (data.endsWith("==")) 2 else if (data.endsWith('=')) 1 else 0
    val count = data.length * 3 / 4 - padding
    if (count < 0 || data.length % 4 == 1 || size != null && count.toLong() != size)
        throw AttachmentFailure(INVALID_DATA)
    val bytes = ByteArray(count)
    val decoder = Base64.getDecoder()
    // Avoid an extra full-sized input byte array and check cancellation between chunks.
    var offset = 0
    for (start in data.indices step 65536) {
        currentCoroutineContext().ensureActive()
        val end = minOf(start + 65536, data.length)
        val chunk = try { decoder.decode(data.substring(start, end)) }
        catch (_: IllegalArgumentException) { throw AttachmentFailure(INVALID_DATA) }
        if (end < data.length && chunk.size != 49152 || offset + chunk.size > bytes.size)
            throw AttachmentFailure(INVALID_DATA)
        chunk.copyInto(bytes, offset)
        offset += chunk.size
    }
    if (offset != bytes.size) throw AttachmentFailure(INVALID_DATA)
    bytes
}

internal suspend fun readAttachment(
    attachment: RemoteAttachment,
    platform: RemotePlatform,
    stillSelected: () -> Boolean,
    threadId: String? = null,
    request: suspend (String, JsonObject) -> JsonObject,
): ByteArray {
    suspend fun checkSelection() {
        currentCoroutineContext().ensureActive()
        if (!stillSelected()) throw AttachmentFailure("连接或对话已变更，请重新打开附件")
    }

    suspend fun call(method: String, path: String): JsonObject {
        checkSelection()
        val result = request(method, buildJsonObject { put("path", path) })
        checkSelection()
        return result
    }

    suspend fun metadata(path: String, file: Boolean): JsonObject {
        val info = call("fs/getMetadata", path)
        fun flag(name: String) = (info[name] as? JsonPrimitive)?.booleanOrNull
        if (flag("isSymlink") != false) throw AttachmentFailure("不能打开符号链接或未确认类型的路径")
        if (flag("isFile") != file || flag("isDirectory") != !file)
            throw AttachmentFailure("只能打开普通文件")
        return info
    }

    suspend fun read(): ByteArray {
        checkSelection()
        if (attachment.inlineBase64.isNotEmpty()) {
            try {
                return decoded(attachment.inlineBase64)
            } catch (error: AttachmentFailure) {
                if (attachment.path.isEmpty()) throw error
            }
        }
        attachment.imageRef?.let { ref ->
            try {
                val result = request("thread/images/read", buildJsonObject {
                    put("threadId", threadId ?: throw AttachmentFailure(INVALID_DATA))
                    put("turnId", ref.turnId)
                    put("itemId", ref.itemId)
                    put("index", ref.index)
                    ref.sourceKey?.let { put("sourceKey", it) }
                })
                checkSelection()
                val data = inlineImage(result.text("result") ?: result.text("url").orEmpty())
                if (data != null) return decoded(data)
                if (attachment.path.isEmpty()) throw AttachmentFailure("远端未提供可预览的图片内容")
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (failure: Exception) {
                if (attachment.path.isEmpty()) throw failure
                checkSelection()
            }
        }
        val path = attachment.path
        val components = checkedPath(path, platform)
        // The protocol only reports whether the last component is a symlink.
        for (ancestor in components.dropLast(1)) metadata(ancestor, file = false)
        val before = metadata(path, file = true)
        val size = (before["sizeBytes"] as? JsonPrimitive)?.longOrNull?.takeIf { it >= 0 }
            ?: throw AttachmentFailure("远端未提供文件大小，暂时无法安全读取")
        if (size > MAX_BYTES) throw AttachmentFailure(TOO_LARGE)
        if (size == 0L) return ByteArray(0)
        val data = call("fs/readFile", path).text("dataBase64") ?: throw AttachmentFailure(INVALID_DATA)
        if (data.length > MAX_BASE64) throw AttachmentFailure(TOO_LARGE)
        val after = metadata(path, file = true)
        if (listOf("sizeBytes", "createdAtMs", "modifiedAtMs").any { before[it] != after[it] })
            throw AttachmentFailure(CHANGED)
        return decoded(data, size)
    }

    return try {
        withTimeoutOrNull(30_000L) {
            transfers.withPermit { read().also { checkSelection() } }
        } ?: throw AttachmentFailure("读取附件超时，请重试")
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (safe: AttachmentFailure) {
        throw safe
    } catch (_: Exception) {
        // RPC errors may contain filesystem paths or part of the response.
        throw AttachmentFailure("无法读取附件，请检查远端文件、权限和连接")
    }
}
