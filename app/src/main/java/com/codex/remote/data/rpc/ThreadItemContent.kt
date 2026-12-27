package com.codex.remote.data.rpc

import com.codex.remote.domain.RemoteAttachment
import com.codex.remote.domain.TimelineItem
import com.codex.remote.domain.TimelineKind
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull

private fun JsonElement?.stringValue() = (this as? JsonPrimitive)?.takeIf { it.isString }?.content
private fun JsonObject.fieldText(key: String) = get(key).stringValue()
private fun JsonObject.objects(key: String) = (get(key) as? JsonArray).orEmpty().filterIsInstance<JsonObject>()
private fun JsonObject.strings(key: String) = (get(key) as? JsonArray).orEmpty().mapNotNull { it.stringValue() }

// UserInput, FunctionCallOutputContentItem and DynamicToolCallOutputContentItem use
// different wire spellings. Only explicitly identified display fields enter the timeline.
private class MessageParts {
    val lines = mutableListOf<String>()
    val images = mutableListOf<RemoteAttachment>()
    val body get() = lines.joinToString("\n")

    fun image(block: JsonObject) {
        val attachment = inputImage(block)
        if (attachment != null) images.add(attachment) else lines.add("[图片]")
    }

    fun toolText(value: String?) {
        if (value.isNullOrBlank()) return
        // Some tools return serialized payloads instead of a displayable text block.
        val trimmed = value.trim()
        if ((trimmed.startsWith('{') && trimmed.endsWith('}')) ||
            (trimmed.startsWith('[') && trimmed.endsWith(']')) ||
            value.contains(";base64,", ignoreCase = true)) return
        lines.add(value)
    }
}

internal fun userMessageItem(id: String, item: JsonObject): TimelineItem {
    val output = MessageParts()
    for (block in item.objects("content")) {
        when (block.fieldText("type")) {
            "text" -> block.fieldText("text")?.let(output.lines::add)
            "image", "localImage" -> output.image(block)
            "audio", "localAudio" -> output.lines.add("[音频]")
            "skill", "mention" -> block.fieldText("name")?.let { output.lines.add("\$$it") }
        }
    }
    return TimelineItem(
        id, TimelineKind.USER, body = output.body, attachments = output.images,
        clientId = item.fieldText("clientId"),
        isGoal = (item["goal"] as? JsonPrimitive)?.booleanOrNull == true,
    )
}

internal fun agentMessageItem(id: String, item: JsonObject): TimelineItem {
    val moderation = item["moderation"] as? JsonObject
    val display = moderation?.get("display")
    val mode = (display as? JsonObject)?.fieldText("mode")
    val moderated = (moderation?.get("moderated") as? JsonPrimitive)?.booleanOrNull == true
    // Apply the display directive before reading any answer text or follow-up questions.
    if (mode == "block") {
        return TimelineItem(id, TimelineKind.AGENT, body = "此回复已被阻止。", status = "blocked")
    }
    if (mode != "show" && (moderated || (display != null && display !is JsonNull))) {
        return TimelineItem(id, TimelineKind.AGENT, body = "此回复已隐藏。", status = "hidden")
    }
    val body = buildList {
        item.fieldText("text")?.takeIf(String::isNotEmpty)?.let { add(it) }
        for (question in item.objects("questions")) {
            val title = question.fieldText("title") ?: continue
            add((listOf(title) + question.strings("options").map { "- $it" }).joinToString("\n"))
        }
    }
    return TimelineItem(id, TimelineKind.AGENT, body = body.joinToString("\n\n"))
}

internal fun toolOutputItem(id: String, type: String, item: JsonObject): TimelineItem {
    val output = MessageParts()
    when (type) {
        "functionCallOutput" -> {
            output.toolText(item.fieldText("output"))
            for (block in item.objects("output")) {
                when (block.fieldText("type")) {
                    "input_text" -> output.toolText(block.fieldText("text"))
                    "input_image" -> output.image(block)
                    "input_audio" -> output.lines.add("[音频]")
                    // encrypted_content is opaque to clients.
                }
            }
        }
        "dynamicToolCall" -> for (block in item.objects("contentItems")) {
            when (block.fieldText("type")) {
                "inputText" -> output.toolText(block.fieldText("text"))
                "inputImage" -> output.image(block)
                "inputAudio" -> output.lines.add("[音频]")
            }
        }
        "mcpToolCall" -> {
            val result = item["result"] as? JsonObject
            // arguments, structuredContent and _meta are arbitrary JSON, not display text.
            for (block in result?.objects("content").orEmpty()) {
                when (block.fieldText("type")) {
                    "text" -> output.toolText(block.fieldText("text"))
                    "image" -> output.image(block)
                    "audio" -> output.lines.add("[音频]")
                    "resource" -> output.toolText((block["resource"] as? JsonObject)?.fieldText("text"))
                    "resource_link" -> output.toolText(block.fieldText("name"))
                }
            }
            output.toolText((item["error"] as? JsonObject)?.fieldText("message"))
        }
    }
    val name = item.fieldText(if (type == "functionCallOutput") "name" else "tool")
    return TimelineItem(
        id, TimelineKind.TOOL, title = name ?: "工具输出", body = output.body,
        status = item.fieldText("status").orEmpty(), attachments = output.images,
    )
}

internal fun webSearchItem(id: String, item: JsonObject): TimelineItem {
    val query = item.fieldText("query").orEmpty()
    val action = item["action"] as? JsonObject
        ?: return TimelineItem(id, TimelineKind.TOOL, title = "搜索网页", body = query)
    // results is intentionally opaque. Only the action has a typed display contract.
    val url = action.fieldText("url")?.takeIf { it.startsWith("https://") || it.startsWith("http://") }
    val (title, detail) = when (action.fieldText("type")) {
        "search" -> "搜索网页" to action.strings("queries").joinToString("\n").ifBlank { action.fieldText("query").orEmpty() }
        "openPage" -> "打开网页" to url.orEmpty()
        "findInPage" -> "在网页中查找" to listOfNotNull(action.fieldText("pattern"), url).joinToString("\n")
        else -> "搜索网页" to query
    }
    return TimelineItem(id, TimelineKind.TOOL, title = title, body = detail.ifBlank { query })
}
