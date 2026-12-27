package com.codex.remote.ui

import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.text.input.TextFieldValue
import com.codex.remote.domain.ComposerImageAttachment
import com.codex.remote.domain.ComposerMention

// Only in memory. A host owns its own drafts even when another computer is visible.
internal class HostDrafts {
    class Entry {
        val text = mutableStateOf(TextFieldValue())
        val mentions = mutableStateOf(emptyList<ComposerMention>())
        val attachments = mutableStateOf(emptyList<ComposerImageAttachment>())
        val goal = mutableStateOf(false)
    }
    private val entries = LinkedHashMap<String, Entry>(16, .75f, true)
    fun get(key: String): Entry {
        val entry = entries.getOrPut(key) { Entry() }
        if (entries.size > 12) entries.remove(entries.keys.first())
        return entry
    }
}
internal val LocalHostDrafts = staticCompositionLocalOf<HostDrafts?> { null }
