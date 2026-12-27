package com.codex.remote

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.codex.remote.domain.*
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch

/** Each open computer owns its RPC client, thread, approvals, drafts and recovery state. */
class DeviceSessions(application: Application) : AndroidViewModel(application) {
    private class Session : ViewModelStoreOwner {
        override val viewModelStore = ViewModelStore()
        lateinit var model: AppViewModel
        var observer: Job? = null
        fun close() {
            observer?.cancel()
            viewModelStore.clear()
        }
    }

    private val store = com.codex.remote.data.store.ConnectionStore(application)
    private var foreground = false
    private var service = false
    private val sessions = mutableListOf<Session>()
    private val _statuses = MutableStateFlow<Map<String, HostSessionStatus>>(emptyMap())
    val statuses = _statuses.asStateFlow()
    private val _current = MutableStateFlow(create(restore = true).model)
    val current = _current.asStateFlow()

    private fun create(restore: Boolean = false): Session {
        val slot = Session()
        val application = getApplication<Application>()
        val factory = viewModelFactory { initializer { AppViewModel(application, autoRestore = restore) } }
        slot.model = ViewModelProvider(slot, factory)[AppViewModel::class.java]
        sessions.add(slot)
        slot.model.backgroundChanged(service)
        slot.model.setForeground(foreground)
        slot.observer = viewModelScope.launch {
            slot.model.state.map { it.sessionEntry() }.distinctUntilChanged().collect { publish() }
        }
        return slot
    }

    private fun AppUiState.sessionEntry() = activeConnection?.id?.let { id ->
        id to HostSessionStatus(connectionStatus, latencyMs, remoteServer?.viaLan == true,
            remoteServer?.shared == true, restoringSession)
    }

    private fun publish() {
        _statuses.value = sessions.mapNotNull { it.model.state.value.sessionEntry() }.toMap()
    }

    private fun find(id: String) = sessions.firstOrNull { it.model.state.value.activeConnection?.id == id }

    fun connect(host: SavedConnection) = activate(host, edited = false)

    private fun activate(host: SavedConnection, edited: Boolean) {
        val old = _current.value
        val target = find(host.id)?.model ?: if (old.state.value.activeConnection == null) old else create().model
        val state = target.state.value
        _current.value = target
        if (old !== target && old.state.value.activeConnection != null) old.showConnections(false)
        target.showConnections(false)
        if (!edited && old !== target && (state.connectionStatus == ConnectionStatus.CONNECTED ||
                state.connectionStatus == ConnectionStatus.CONNECTING || state.restoringSession)) {
            target.markSelected()
            target.networkAvailable()
        } else if (!edited && target.state.value.pendingHostKeyFingerprint != null) {
            return
        } else target.connect(host)
        publish()
    }

    fun save(draft: ConnectionDraft, connect: Boolean) {
        val owner = _current.value
        owner.saveConnection(draft, connect) { saved ->
            if (owner === _current.value) activate(saved, edited = true)
        }
    }

    fun disconnectHost(host: SavedConnection) {
        val removed = find(host.id) ?: return
        val selected = removed.model === _current.value
        sessions.remove(removed)
        removed.close()
        viewModelScope.launch { store.forgetLastUsed(host.id) }
        if (selected) {
            _current.value = sessions.firstOrNull()?.model ?: create().model
            _current.value.showConnections(true)
        }
        publish()
    }

    fun delete(host: SavedConnection) {
        disconnectHost(host)
        _current.value.deleteConnection(host)
    }

    fun setForeground(visible: Boolean) {
        foreground = visible
        sessions.forEach { it.model.setForeground(visible) }
    }

    fun setBackgroundEnabled(enabled: Boolean) {
        sessions.forEach { it.model.setBackgroundEnabled(enabled) }
    }

    fun backgroundChanged(running: Boolean) {
        service = running
        sessions.forEach { it.model.backgroundChanged(running) }
    }

    fun networkAvailable() = sessions.forEach { it.model.networkAvailable() }

    override fun onCleared() {
        sessions.forEach { it.close() }
        sessions.clear()
        super.onCleared()
    }
}

internal fun Map<String, HostSessionStatus>.needsService(): Boolean =
    values.any { it.status == ConnectionStatus.CONNECTED || it.restoring }
