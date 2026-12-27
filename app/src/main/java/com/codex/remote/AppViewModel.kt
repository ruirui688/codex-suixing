// Modified for Codex Suixing, based on Codex Remote for Android v0.1.2.
package com.codex.remote

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.codex.remote.data.rpc.AppServerEvent
import com.codex.remote.data.rpc.AttachmentFailure
import com.codex.remote.data.rpc.CodexRpcClient
import com.codex.remote.data.ssh.SshAppServerTransportFactory
import com.codex.remote.data.ssh.UnknownHostKeyException
import com.codex.remote.data.store.ConnectionStore
import com.codex.remote.domain.AppUiState
import com.codex.remote.domain.ApprovalKind
import com.codex.remote.domain.ConnectionDraft
import com.codex.remote.domain.ConnectionStatus
import com.codex.remote.domain.ComposerMention
import com.codex.remote.domain.ComposerMentionKind
import com.codex.remote.domain.ComposerImageAttachment
import com.codex.remote.domain.PermissionMode
import com.codex.remote.domain.RemoteCollaborationMode
import com.codex.remote.domain.RemoteProject
import com.codex.remote.domain.RemoteAccount
import com.codex.remote.domain.RemoteAttachment
import com.codex.remote.domain.RemoteModel
import com.codex.remote.domain.RemotePathEntry
import com.codex.remote.domain.RemoteServerInfo
import com.codex.remote.domain.RemoteThread
import com.codex.remote.domain.ReviewTargetKind
import com.codex.remote.domain.SavedConnection
import com.codex.remote.domain.TimelineItem
import com.codex.remote.domain.TimelineKind
import com.codex.remote.domain.ThreadGoalStatus
import com.codex.remote.domain.groupThreadsByProject
import com.codex.remote.domain.mergeTimelineHistory
import com.codex.remote.domain.composerToken
import com.codex.remote.domain.containsComposerToken
import com.codex.remote.domain.withThreadArchived
import com.codex.remote.domain.withThreadRenamed
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.ensureActive
import com.codex.remote.domain.displayAlias
import com.codex.remote.domain.withQuotaUpdate
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import java.util.UUID

class AppViewModel(application: Application, autoRestore: Boolean = true) : AndroidViewModel(application) {
    internal val drafts = com.codex.remote.ui.HostDrafts()
    private val store = ConnectionStore(application)
    private val transportFactory = SshAppServerTransportFactory(application)
    private val _state = MutableStateFlow(AppUiState(backgroundEnabled =
        application.getSharedPreferences("session", 0).getBoolean("background", true)))
    val state: StateFlow<AppUiState> = _state.asStateFlow()

    private var rpc: CodexRpcClient? = null
    private var rpcTarget: SavedConnection? = null
    private var eventJob: Job? = null
    private var didRestoreLastConnection = !autoRestore

    init {
        viewModelScope.launch {
            store.connections.collect { connections ->
                val sortedConnections = connections.sortedByDescending { it.lastUsedAt }
                val connectionToRestore = if (!didRestoreLastConnection) {
                    didRestoreLastConnection = true
                    sortedConnections.lastUsedConnectionOrNull()
                } else {
                    null
                }
                val restoreConnection = connectionToRestore?.takeIf { _state.value.activeConnection == null }
                _state.update { current ->
                    val refreshedActive = current.activeConnection?.let { active ->
                        connections.firstOrNull { it.id == active.id } ?: active
                    }
                    current.copy(
                        savedConnections = sortedConnections,
                        activeConnection = restoreConnection ?: refreshedActive,
                        connectionStatus = if (restoreConnection != null) ConnectionStatus.CONNECTING else current.connectionStatus,
                        connectionMessage = if (restoreConnection != null) {
                            "正在连接 ${restoreConnection.displayAlias()}…"
                        } else {
                            current.connectionMessage
                        },
                        isRestoringLastConnection = false,
                    )
                }
                restoreConnection?.let(::connect)
            }
        }
    }

    // Capture the client once. Never resolve a file on a replacement connection,
    // even when the user edits a saved endpoint without changing its record ID.
    suspend fun loadAttachment(attachment: RemoteAttachment): ByteArray = withContext(Dispatchers.Main.immediate) {
        val client = rpc ?: error("请先连接电脑")
        val target = rpcTarget ?: error("请先连接电脑")
        val threadId = state.value.selectedThreadId ?: error("请先打开对话")
        val token = generation
        fun selected() = rpc === client && token == generation && !client.hasEnded &&
            state.value.canReadAttachment(target, threadId, attachment)
        if (!selected()) error("连接或对话已变更，请重新打开附件")
        val download = async { client.loadAttachment(attachment, threadId, ::selected) }
        val watcher = launch {
            state.first { !selected() }
            download.cancel()
        }
        try {
            download.await().also { if (!selected()) throw AttachmentFailure("连接或对话已变更，请重新打开附件") }
        } catch (cancelled: kotlinx.coroutines.CancellationException) {
            // A caller cancelling the preview must still cancel normally. If only
            // the child was invalidated, let the visible card offer a retry.
            coroutineContext.ensureActive()
            if (!selected()) throw AttachmentFailure("连接或对话已变更，请重新打开附件")
            throw cancelled
        } finally {
            watcher.cancel()
        }
    }

    fun markSelected() {
        val id = _state.value.activeConnection?.id ?: return
        viewModelScope.launch { store.recordUsed(id) }
    }

    fun showConnections(show: Boolean = true) {
        _state.update { it.copy(showConnections = show, showConnectionEditor = false, editingConnection = null) }
        if (!show && droppedHost != null) networkAvailable()
    }

    fun editConnection(connection: SavedConnection? = null) = _state.update {
        it.copy(showConnections = true, showConnectionEditor = true, editingConnection = connection, notice = null)
    }

    fun closeEditor() {
        _state.update { it.copy(showConnectionEditor = false, editingConnection = null) }
        if (droppedHost != null) networkAvailable()
    }

    fun saveConnection(draft: ConnectionDraft, connectAfterSave: Boolean, open: (SavedConnection) -> Unit = ::connect) {
        viewModelScope.launch {
            _state.update { it.copy(isBusy = true, notice = null) }
            runCatching {
                store.save(draft, _state.value.editingConnection)
            }.onSuccess { saved ->
                _state.update {
                    it.copy(
                        isBusy = false,
                        showConnectionEditor = false,
                        editingConnection = null,
                        showConnections = !connectAfterSave,
                    )
                }
                if (connectAfterSave) open(saved)
            }.onFailure(::showError)
        }
    }

    fun deleteConnection(connection: SavedConnection) {
        viewModelScope.launch {
            if (_state.value.activeConnection?.id == connection.id) disconnect()
            store.delete(connection.id)
        }
    }

    private var foreground = false
    private var recovery: Job? = null
    private var monitor: Job? = null
    private var latencyJob: Job? = null
    private var droppedHost: String? = null
    private var resumeTarget: Pair<String, String>? = null
    private var attempts = 0
    private var connectedAt = 0L
    private var requireShared = false
    private var generation = 0L
    // A login can change without opening a new SSH connection (including A → B → A).
    private var accountVersion = 0L

    fun setBackgroundEnabled(enabled: Boolean) {
        getApplication<Application>().getSharedPreferences("session", 0).edit()
            .putBoolean("background", enabled).apply()
        _state.update { it.copy(backgroundEnabled = enabled) }
    }

    private val canMonitor: Boolean
        get() = foreground || _state.value.hasBackgroundSession()

    fun backgroundChanged(running: Boolean) {
        val wasMonitoring = canMonitor
        _state.update { it.copy(backgroundActive = running) }
        if (!canMonitor) {
            monitor?.cancel()
            recovery?.cancel()
        } else if (!wasMonitoring) networkAvailable()
    }

    fun setForeground(visible: Boolean) {
        foreground = visible
        if (!visible) latencyJob?.cancel()
        if (visible) networkAvailable()
        else if (!canMonitor) {
            monitor?.cancel()
            recovery?.cancel()
        }
    }

    fun networkAvailable() {
        if (!canMonitor || connecting) return
        if (droppedHost != null) {
            if (recovery?.isActive != true) {
                if (foreground) attempts = 0
                scheduleRecovery()
            }
        } else if (_state.value.connectionStatus == ConnectionStatus.CONNECTED) {
            watchConnection(checkNow = true)
        }
    }

    // Same authenticated RPC channel as the conversation. Do not refresh credentials.
    private suspend fun measureResponse(client: CodexRpcClient, reloadLimits: Boolean = false) {
        val version = accountVersion
        val started = android.os.SystemClock.elapsedRealtimeNanos()
        val result = client.readAccount()
        val ms = ((android.os.SystemClock.elapsedRealtimeNanos() - started) / 1_000_000).coerceAtLeast(1)
        if (rpc === client && version == accountVersion && _state.value.connectionStatus == ConnectionStatus.CONNECTED) {
            val changed = _state.value.remoteAccount != result
            if (changed) accountVersion++
            _state.update { it.withRemoteAccount(result).copy(serviceLatencyMs = ms) }
            if (changed || reloadLimits) refreshLimits()
        }
    }

    // A separate probe never causes reconnection. Keep startup and JSON processing
    // out of the header metric. Only sample while the phone UI is visible.
    private fun watchLatency(client: CodexRpcClient) {
        latencyJob?.cancel()
        if (!foreground) return
        latencyJob = viewModelScope.launch {
            val recent = ArrayDeque<Long>()
            var warmup = 0
            var missed = 0
            while (foreground && rpc === client) {
                val sample = try {
                    client.measureSshLatencyMs()
                } catch (cancelled: kotlinx.coroutines.CancellationException) {
                    throw cancelled
                } catch (_: Exception) { null }
                if (rpc !== client || !foreground) return@launch
                if (sample != null) {
                    missed = 0
                    recent.addLast(sample.coerceAtLeast(1))
                    if (recent.size > 3) recent.removeFirst()
                    _state.update { it.copy(lastSshMs = recent.last(), latencyMs = if (recent.size == 3) recent.sorted()[1] else recent.last()) }
                } else if (++missed >= 2) {
                    recent.clear()
                    _state.update { it.copy(latencyMs = null, lastSshMs = null) }
                }
                kotlinx.coroutines.delay(if (++warmup < 3) 520L else 10_000L)
            }
        }
    }

    private fun watchConnection(checkNow: Boolean) {
        monitor?.cancel()
        if (!canMonitor) return
        val client = rpc ?: return
        watchLatency(client)
        monitor = viewModelScope.launch {
            // A missed check while the VPN is changing networks isn't a broken session.
            kotlinx.coroutines.delay(if (checkNow) 900L else if (foreground) 15_000L else 35_000L)
            var missed = 0
            while (canMonitor && rpc === client) {
                val alive = kotlinx.coroutines.withTimeoutOrNull(10_000L) {
                    try {
                        measureResponse(client)
                        true
                    } catch (cancelled: kotlinx.coroutines.CancellationException) {
                        throw cancelled
                    } catch (_: com.codex.remote.data.rpc.RpcException) {
                        true // A remote error is still an answer.
                    } catch (_: Exception) {
                        false
                    }
                }
                if (rpc !== client || !canMonitor) return@launch
                missed = if (alive == true) 0 else missed + 1
                if (missed >= 2 || client.hasEnded) {
                    connectionLost(client, client.lastDropReason ?: "连续两次未收到 Codex 响应")
                    return@launch
                }
                kotlinx.coroutines.delay(if (missed > 0) 1_500L else if (foreground) 15_000L else 35_000L)
            }
        }
    }

    private fun connectionLost(client: CodexRpcClient, reason: String? = null) {
        if (rpc !== client || _state.value.connectionStatus != ConnectionStatus.CONNECTED) return
        val current = _state.value
        android.util.Log.i("SuixingSession", "Connection lost, visible=$foreground, keepAlive=${current.hasBackgroundSession()}")
        if (android.os.SystemClock.elapsedRealtime() - connectedAt >= 60_000L) attempts = 0
        requireShared = current.remoteServer?.shared == true
        droppedHost = current.activeConnection?.id
        detachClient()
        _state.update { it.withRemoteAccount(null).copy(connectionStatus = ConnectionStatus.ERROR, restoringSession = true,
            latencyMs = null, lastSshMs = null, serviceLatencyMs = null, lastDropReason = reason ?: client.lastDropReason ?: "远程请求中断",
            connectionMessage = "连接中断，等待网络恢复", isTurnRunning = false, activeTurnId = null,
            pendingApproval = null, approvalThreadId = null, isBusy = false, refreshingSaved = false,
            isStatusLoading = false, isOlderHistoryLoading = false, notice = null) }
        scheduleRecovery()
    }

    private fun scheduleRecovery() {
        val host = droppedHost ?: return
        if (!canMonitor || connecting || !_state.value.mayRecover(host)) return
        val delayMs = recoveryDelay(attempts)
        if (delayMs == null) {
            _state.update { it.copy(restoringSession = false, connectionStatus = ConnectionStatus.ERROR,
                connectionMessage = "暂时连不上电脑，请检查手机和电脑的 Tailscale 连接。") }
            return
        }
        recovery?.cancel()
        _state.update { it.copy(restoringSession = true, reconnectAttempt = attempts + 1) }
        recovery = viewModelScope.launch {
            kotlinx.coroutines.delay(delayMs)
            val state = _state.value
            val connection = state.activeConnection ?: return@launch
            if (!canMonitor || connecting || !state.mayRecover(host) || droppedHost != host) return@launch
            attempts++
            beginConnect(connection, restoring = true)
        }
    }

    fun connect(connection: SavedConnection) {
        if (connecting && connection.id == _state.value.activeConnection?.id) return
        attempts = 0
        requireShared = false
        beginConnect(connection, restoring = false)
    }

    private fun beginConnect(connection: SavedConnection, restoring: Boolean) {
        val token = ++generation
        connecting = true
        recovery?.cancel()
        val previous = _state.value
        val sameHost = previous.activeConnection?.id == connection.id
        if (!restoring) droppedHost = null
        resumeTarget = if (sameHost) {
            previous.selectedThreadId?.let { connection.id to it } ?: resumeTarget
        } else null
        val target = resumeTarget?.takeIf { it.first == connection.id }?.second
        val sharedOnly = restoring && requireShared
        viewModelScope.launch {
            detachClient()
            val initialAccountVersion = ++accountVersion
            _state.update { current ->
                val initial = if (restoring) current.withRemoteAccount(null) else AppUiState(
                    savedConnections = current.savedConnections, isRestoringLastConnection = false,
                    backgroundActive = current.backgroundActive, backgroundEnabled = current.backgroundEnabled)
                initial.copy(activeConnection = connection, latencyMs = null, lastSshMs = null, serviceLatencyMs = null, connectionStatus = ConnectionStatus.CONNECTING,
                    restoringSession = restoring, reconnectAttempt = attempts,
                    connectionMessage = "正在连接 ${connection.displayAlias()}…", isComposerCatalogLoading = true)
            }
            runCatching {
                val secrets = withContext(Dispatchers.IO) { store.decrypt(connection) }
                if (generation != token) return@launch
                val transport = transportFactory.open(connection, secrets, requireShared = sharedOnly)
                if (generation != token) {
                    withContext(Dispatchers.IO) { transport.close() }
                    return@launch
                }
                val client = CodexRpcClient(transport)
                rpc = client
                rpcTarget = connection
                observeEvents(client)
                val server = withTimeout(20_000) { client.initialize() }
                val data = kotlinx.coroutines.coroutineScope {
                    val account = async { withTimeout(20_000) { client.readAccount() } }
                    val models = async { withTimeout(30_000) { client.listModels() } }
                    val threads = async { withTimeout(60_000) { client.listThreads() } }
                    val modes = async { kotlinx.coroutines.withTimeoutOrNull(8_000) {
                        runCatching { client.listCollaborationModes() }.getOrDefault(emptyList())
                    }.orEmpty() }
                    val profiles = async { kotlinx.coroutines.withTimeoutOrNull(8_000) {
                        runCatching { client.listPermissionProfiles(null) }.getOrDefault(emptyList())
                    }.orEmpty() }
                    ConnectionBootstrap(server, account.await(), models.await(), threads.await(), modes.await(), profiles.await())
                }
                if (generation != token) return@launch
                if (!restoring) store.recordUsed(connection.id)
                if (client.hasEnded) throw java.io.EOFException("连接已中断")
                data
            }.onSuccess { bootstrap ->
                if (generation != token) return@launch
                android.util.Log.i("SuixingSession", "Connected, lan=${bootstrap.server.viaLan}, shared=${bootstrap.server.shared}, recovery=$restoring")
                connectedAt = android.os.SystemClock.elapsedRealtime()
                droppedHost = null
                val resumedThread = bootstrap.threads.firstOrNull { it.id == target }
                val projects = groupThreadsByProject(bootstrap.threads)
                val selectedModel = bootstrap.models.firstOrNull { model -> model.isDefault }
                    ?: bootstrap.models.firstOrNull()
                val accountChanged = initialAccountVersion != accountVersion
                _state.update {
                    it.copy(
                        connectionStatus = ConnectionStatus.CONNECTED,
                        reconnectAttempt = 0, restoringSession = false,
                        selectedThreadId = resumedThread?.id,
                        timeline = if (resumedThread != null) it.timeline else emptyList(),
                        turnDiffs = emptyMap(),
                        readOnlyThreadId = null, savedHistoryError = null,
                        isStatusLoading = false, statusError = null, refreshingSaved = false,
                        approvalPolicy = "on-request", approvalsReviewer = "user",
                        connectionMessage = connectionSummary(
                            projects.size,
                            bootstrap.threads.size,
                            bootstrap.server.codexVersion,
                        ),
                        models = bootstrap.models,
                        selectedModel = selectedModel?.id,
                        selectedReasoningEffort = selectedModel?.preferredReasoningEffort(),
                        selectedServiceTier = selectedModel?.defaultServiceTier,
                        collaborationModes = bootstrap.collaborationModes,
                        selectedCollaborationMode = bootstrap.collaborationModes
                            .firstOrNull { mode -> mode.mode == "default" }?.mode ?: "default",
                        permissionProfiles = bootstrap.permissionProfiles,
                        selectedPermissionProfile = null,
                        remoteServer = bootstrap.server,
                        remoteAccount = bootstrap.account.takeUnless { accountChanged },
                        threads = bootstrap.threads,
                        projects = projects,
                        skills = emptyList(),
                        plugins = emptyList(),
                        isComposerCatalogLoading = true,
                        composerCatalogError = null,
                        selectedProjectPath = previous.selectedProjectPath?.takeIf { path ->
                            sameHost && projects.any { project -> project.path == path }
                        } ?: projects.firstOrNull()?.path,
                    )
                }
                refreshComposerCatalog()
                resumeTarget = null
                if (accountChanged) refreshRemoteAccount() else refreshLimits()
                watchConnection(checkNow = true)
                resumedThread?.let(::selectThread)
            }.onFailure { error ->
                if (generation != token) return@launch
                detachClient()
                val unknown = generateSequence(error) { it.cause }.filterIsInstance<UnknownHostKeyException>().firstOrNull()
                val canRetry = connection.hostKeyFingerprint.isNotBlank() && error.isTemporaryDrop()
                droppedHost = connection.id.takeIf { canRetry }
                _state.update { state ->
                    state.copy(connectionStatus = ConnectionStatus.ERROR,
                        connectionMessage = if (unknown != null) "请先确认 SSH 主机指纹"
                            else friendlyError(error).replace(connection.host,connection.displayAlias()),
                        restoringSession = canRetry && restoring, pendingHostKeyFingerprint = unknown?.fingerprint,
                        isBusy = false, isComposerCatalogLoading = false, notice = null)
                }
            }
        }.invokeOnCompletion {
            if (generation == token) {
                connecting = false
                if (droppedHost != null) scheduleRecovery()
            }
        }
    }

    fun trustPendingHostKey() {
        val connection = _state.value.activeConnection ?: return
        val fingerprint = _state.value.pendingHostKeyFingerprint ?: return
        viewModelScope.launch {
            store.recordFingerprint(connection.id, fingerprint)
            _state.update { it.copy(pendingHostKeyFingerprint = null) }
            connect(connection.copy(hostKeyFingerprint = fingerprint))
        }
    }

    fun rejectPendingHostKey() = _state.update {
        it.copy(
            pendingHostKeyFingerprint = null,
            connectionStatus = ConnectionStatus.ERROR,
            connectionMessage = "已取消未验证主机的连接",
        )
    }

    fun disconnect() {
        generation++
        connecting = false
        droppedHost = null
        resumeTarget = null
        recovery?.cancel()
        detachClient()
        _state.update { AppUiState(savedConnections = it.savedConnections,
            isRestoringLastConnection = false, backgroundEnabled = it.backgroundEnabled) }
    }

    private fun detachClient() {
        eventJob?.cancel()
        eventJob = null
        readJob?.cancel()
        monitor?.cancel()
        latencyJob?.cancel()
        val previousClient = rpc
        rpc = null
        rpcTarget = null
        if (previousClient != null) viewModelScope.launch(Dispatchers.IO) { previousClient.close() }
    }

    fun newThread() {
        _state.update { state ->
            val projectPath = state.selectedProjectPath ?: state.projects.firstOrNull()?.path
            if (state.remoteAccount?.canRunCodex != true) {
                state.copy(notice = "请先在目标电脑上配置好 Codex")
            } else if (projectPath.isNullOrBlank()) {
                state.copy(notice = "远端没有可用于新会话的 Codex 项目")
            } else {
                state.copy(
                    selectedProjectPath = projectPath,
                    selectedThreadId = null, isTurnRunning = false, activeTurnId = null,
                    readOnlyThreadId = null,
                    isBusy = false,
                    threadGoal = null,
                    isGoalLoading = false,
                    goalError = null,
                    threadTokenUsage = null,
                    timeline = emptyList(), turnDiffs = emptyMap(),
                    olderHistoryCursor = null,
                    hasOlderHistory = false,
                    isOlderHistoryLoading = false,
                    olderHistoryError = null,
                    consumedHistoryCursors = emptySet(),
                    selectedCollaborationMode = state.defaultCollaborationMode(),
                )
            }
        }
    }

    fun selectProject(project: RemoteProject) {
        _state.update {
            it.copy(
                selectedProjectPath = project.path,
                selectedThreadId = null, isTurnRunning = false, activeTurnId = null,
                readOnlyThreadId = null,
                isBusy = false,
                threadGoal = null,
                isGoalLoading = false,
                goalError = null,
                threadTokenUsage = null,
                timeline = emptyList(), turnDiffs = emptyMap(),
                olderHistoryCursor = null,
                hasOlderHistory = false,
                isOlderHistoryLoading = false,
                olderHistoryError = null,
                consumedHistoryCursors = emptySet(),
                selectedCollaborationMode = it.defaultCollaborationMode(),
            )
        }
    }

    private var connecting = false
    private var readJob: Job? = null
    private var turnEventVersion = 0L

    fun refreshSavedHistory() {
        val client = rpc ?: return
        val snapshot = _state.value
        val id = snapshot.readOnlyThreadId ?: return
        if (snapshot.selectedThreadId != id || snapshot.isBusy || readJob?.isActive == true) return
        readJob = viewModelScope.launch {
            _state.update { it.copy(refreshingSaved = true) }
            runCatching { withTimeout(30_000) { client.latestSavedHistory(id) } }
                .onSuccess { page ->
                    _state.update { state ->
                        if (client !== rpc || state.readOnlyThreadId != id || state.selectedThreadId != id) state
                        else if (state.timeline.isEmpty() || page.timeline.isNotEmpty() &&
                            page.timeline.none { new -> state.timeline.any { it.id == new.id } }) {
                            state.copy(timeline = page.timeline, olderHistoryCursor = page.nextCursor,
                                hasOlderHistory = page.nextCursor != null, consumedHistoryCursors = emptySet())
                        } else state.copy(timeline = state.timeline.withServerItems(page.timeline))
                    }
                }
                .onFailure {
                    if (client === rpc && _state.value.readOnlyThreadId == id)
                        _state.update { it.copy(savedHistoryError = "暂未获取新记录，稍后会自动重试") }
                }.also { result ->
                    if (client === rpc && _state.value.readOnlyThreadId == id)
                        _state.update { it.copy(refreshingSaved = false,
                            savedHistoryError = if (result.isSuccess) null else it.savedHistoryError) }
                }
        }
    }

    fun selectThread(thread: RemoteThread) {
        readJob?.cancel()
        if (_state.value.activeConnection == null) return
        val client = rpc ?: return
        viewModelScope.launch {
            val projectPath = _state.value.projects
                .firstOrNull { project -> project.threads.any { it.id == thread.id } }
                ?.path
                ?: thread.cwd
            _state.update {
                it.copy(
                    selectedProjectPath = projectPath,
                    selectedThreadId = thread.id,
                    readOnlyThreadId = null,
                    threadGoal = null,
                    isGoalLoading = true,
                    goalError = null,
                    threadTokenUsage = null,
                    timeline = if (it.selectedThreadId == thread.id) it.timeline else emptyList(),
                    turnDiffs = if (it.selectedThreadId == thread.id) it.turnDiffs else emptyMap(),
                    savedHistoryError = null, refreshingSaved = false,
                    olderHistoryCursor = null,
                    hasOlderHistory = false,
                    isOlderHistoryLoading = false,
                    olderHistoryError = null,
                    consumedHistoryCursors = emptySet(),
                    isBusy = true,
                    isTurnRunning = thread.status.isRemoteThreadActive(),
                    activeTurnId = null,
                )
            }
            val previous = _state.value.timeline.associateBy(TimelineItem::id)
            val beforeResume = turnEventVersion
            val session = runCatching { withTimeout(45_000) { client.resumeThread(thread.id, thread.cwd) } }
                .getOrElse { error ->
                    if (rpc !== client || _state.value.selectedThreadId != thread.id) return@launch
                    if (error.isActiveWriterConflict()) {
                        val page = runCatching { withTimeout(30_000) { client.latestSavedHistory(thread.id) } }.getOrNull()
                        _state.update { state ->
                            if (client !== rpc || state.selectedThreadId != thread.id) state else state.copy(
                                readOnlyThreadId = thread.id,
                                isBusy = false, isGoalLoading = false, isTurnRunning = false, activeTurnId = null,
                                timeline = page?.timeline?.takeIf { it.isNotEmpty() } ?: state.timeline,
                                olderHistoryCursor = page?.nextCursor, hasOlderHistory = page?.nextCursor != null,
                                savedHistoryError = if (page == null) "暂未读到记录，稍后会自动重试" else null,
                            )
                        }
                    } else if (error.isTemporaryDrop()) {
                        connectionLost(client)
                    } else {
                        _state.update { it.copy(isGoalLoading = false, isTurnRunning = false, selectedThreadId = null,
                            timeline = emptyList(), turnDiffs = emptyMap()) }
                        showError(error)
                    }
                    return@launch
                }
            _state.update { state ->
                if (rpc !== client || state.selectedThreadId != thread.id) return@update state
                val model = state.models.firstOrNull { it.id == session.model }
                state.copy(
                    timeline = if (session.timeline.isEmpty()) state.timeline else mergeTimelineHistory(
                        session.timeline, state.timeline.filter { previous[it.id] !== it },
                    ),
                    isTurnRunning = if (beforeResume == turnEventVersion) session.activeTurnId != null else state.isTurnRunning,
                    activeTurnId = if (beforeResume == turnEventVersion) session.activeTurnId else state.activeTurnId,
                    olderHistoryCursor = session.olderHistoryCursor,
                    hasOlderHistory = session.olderHistoryCursor != null,
                    isOlderHistoryLoading = false,
                    olderHistoryError = null,
                    consumedHistoryCursors = emptySet(),
                    isBusy = false,
                    selectedModel = model?.id ?: state.selectedModel,
                    selectedReasoningEffort = session.reasoningEffort
                        ?.takeIf { effort -> model?.supports(effort) == true }
                        ?: model?.preferredReasoningEffort()
                        ?: state.selectedReasoningEffort,
                    selectedServiceTier = session.serviceTier
                        ?.takeIf { tier -> model?.serviceTiers?.any { it.id == tier } == true }
                        ?: model?.defaultServiceTier,
                    selectedCollaborationMode = session.collaborationMode
                        ?.takeIf { mode -> state.collaborationModes.any { it.mode == mode } }
                        ?: state.defaultCollaborationMode(),
                    selectedPermissionProfile = session.permissionProfile,
                    approvalPolicy = session.approvalPolicy ?: state.approvalPolicy,
                    approvalsReviewer = session.approvalsReviewer ?: state.approvalsReviewer,
                )
            }
            runCatching { client.getThreadGoal(thread.id) }
                .onSuccess { goal ->
                    _state.update { state ->
                        if (state.selectedThreadId == thread.id) {
                            state.copy(
                                threadGoal = goal,
                                isGoalLoading = false,
                                goalError = null,
                            )
                        } else {
                            state
                        }
                    }
                }
                .onFailure { error ->
                    _state.update { state ->
                        if (state.selectedThreadId == thread.id) {
                            if (error.isUnsupportedRpcMethod("thread/goal/get")) {
                                state.copy(
                                    threadGoal = null,
                                    isGoalLoading = false,
                                    goalError = null,
                                )
                            } else {
                                state.copy(
                                    threadGoal = null,
                                    isGoalLoading = false,
                                    goalError = friendlyGoalError(error),
                                )
                            }
                        } else {
                            state
                        }
                    }
                }
        }
    }

    fun loadOlderHistory() {
        val client = rpc ?: return
        val snapshot = _state.value
        val threadId = snapshot.selectedThreadId ?: return
        val cursor = snapshot.olderHistoryCursor ?: return
        if (!snapshot.hasOlderHistory || snapshot.isOlderHistoryLoading || snapshot.isBusy) return
        if (cursor in snapshot.consumedHistoryCursors) {
            _state.update {
                it.copy(
                    olderHistoryCursor = null,
                    hasOlderHistory = false,
                    olderHistoryError = "远端返回了重复的历史游标，已停止继续加载",
                )
            }
            return
        }

        _state.update { state ->
            if (state.selectedThreadId == threadId && state.olderHistoryCursor == cursor) {
                state.copy(isOlderHistoryLoading = true, olderHistoryError = null)
            } else {
                state
            }
        }
        viewModelScope.launch {
            val consumedCursors = snapshot.consumedHistoryCursors + cursor
            runCatching {
                withTimeout(45_000) { client.loadOlderThreadHistory(threadId, cursor) }.let { page ->
                    page.copy(
                        nextCursor = CodexRpcClient.checkedNextHistoryCursor(
                            returnedCursor = page.nextCursor,
                            consumedCursors = consumedCursors,
                        ),
                    )
                }
            }.onSuccess { page ->
                _state.update { state ->
                    if (rpc !== client || state.selectedThreadId != threadId || state.olderHistoryCursor != cursor) {
                        return@update state
                    }
                    state.copy(
                        timeline = mergeTimelineHistory(page.timeline, state.timeline),
                        olderHistoryCursor = page.nextCursor,
                        hasOlderHistory = page.nextCursor != null,
                        isOlderHistoryLoading = false,
                        olderHistoryError = null,
                        consumedHistoryCursors = consumedCursors,
                    )
                }
            }.onFailure { error ->
                val repeatedCursor = error.message.orEmpty().contains("nextCursor", ignoreCase = true)
                _state.update { state ->
                    if (rpc !== client || state.selectedThreadId != threadId || state.olderHistoryCursor != cursor) {
                        return@update state
                    }
                    state.copy(
                        olderHistoryCursor = if (repeatedCursor) null else state.olderHistoryCursor,
                        hasOlderHistory = if (repeatedCursor) false else state.hasOlderHistory,
                        isOlderHistoryLoading = false,
                        olderHistoryError = friendlyError(error),
                        consumedHistoryCursors = consumedCursors,
                    )
                }
            }
        }
    }

    fun sendMessage(
        text: String,
        selectedMentions: List<ComposerMention> = emptyList(),
        attachments: List<ComposerImageAttachment> = emptyList(),
        asGoal: Boolean = false,
    ) {
        val prompt = text.trim()
        if (prompt.isEmpty() && attachments.isEmpty()) return
        if (_state.value.activeConnection == null) return
        val client = rpc ?: return
        val currentState = _state.value
        if (currentState.isBusy || currentState.isViewingSavedHistory()) return
        if (currentState.remoteAccount?.canRunCodex != true) {
            _state.update { it.copy(notice = "远端 Codex 尚未登录") }
            return
        }
        if (asGoal && prompt.isEmpty()) {
            _state.update { it.copy(notice = "Goal 需要包含文字目标") }
            return
        }
        if (asGoal && currentState.isTurnRunning) {
            _state.update { it.copy(notice = "当前任务运行期间不能设置 Goal") }
            return
        }
        val selectedModel = currentState.selectedModel
        if (selectedModel == null) {
            _state.update { it.copy(notice = "远端没有返回可用模型") }
            return
        }
        val selectedReasoningEffort = currentState.selectedReasoningEffort
        val selectedServiceTier = currentState.selectedServiceTier
        val approvalPolicy = currentState.approvalPolicy
        val approvalsReviewer = currentState.approvalsReviewer
        val permissionProfile = currentState.selectedPermissionProfile
        val collaborationMode = currentState.collaborationModes
            .firstOrNull { it.mode == currentState.selectedCollaborationMode }
        val cwd = currentState.threads.firstOrNull { it.id == currentState.selectedThreadId }
            ?.cwd
            ?.takeIf { it.isNotBlank() }
            ?: currentState.selectedProjectPath?.takeIf { it.isNotBlank() }
        if (cwd == null) {
            _state.update { it.copy(notice = "请先选择一个远端项目") }
            return
        }
        val mentions = resolveComposerMentions(prompt, cwd, selectedMentions, currentState)
        val steeringThreadId = currentState.selectedThreadId.takeIf { currentState.isTurnRunning }
        val steeringTurnId = currentState.activeTurnId.takeIf { currentState.isTurnRunning }
        if (currentState.isTurnRunning && (steeringThreadId == null || steeringTurnId == null)) {
            _state.update { it.copy(notice = "正在恢复运行中的任务，请等远端 turn id 同步后再追加消息") }
            return
        }
        viewModelScope.launch {
            val clientId = UUID.randomUUID().toString()
            val userItem = if (asGoal) TimelineItem("local-$clientId", TimelineKind.USER, body = prompt, isGoal = true)
            else CodexRpcClient.pendingUserMessage(clientId, prompt, mentions, attachments)
            val localItemId = userItem.id
            _state.update {
                it.copy(
                    timeline = it.timeline + userItem,
                    isTurnRunning = if (asGoal) it.isTurnRunning else true,
                    isGoalLoading = if (asGoal) true else it.isGoalLoading,
                    goalError = if (asGoal) null else it.goalError,
                    notice = null,
                )
            }
            runCatching {
                if (steeringThreadId != null && steeringTurnId != null) {
                    client.steerTurn(
                        threadId = steeringThreadId,
                        expectedTurnId = steeringTurnId,
                        text = prompt,
                        mentions = mentions,
                        attachments = attachments,
                        clientUserMessageId = clientId,
                    )
                    return@runCatching
                }
                val threadId = currentState.selectedThreadId ?: client.startThread(
                    cwd = cwd,
                    model = selectedModel,
                    serviceTier = selectedServiceTier,
                    approvalPolicy = approvalPolicy,
                    approvalsReviewer = approvalsReviewer,
                    permissionProfile = permissionProfile,
                ).let { started ->
                    if (rpc !== client || _state.value.selectedThreadId != currentState.selectedThreadId ||
                        _state.value.selectedProjectPath != currentState.selectedProjectPath) return@launch
                    _state.update {
                        it.copy(
                            selectedThreadId = started.id,
                            selectedModel = started.model ?: it.selectedModel,
                            selectedReasoningEffort = selectedReasoningEffort
                                ?: started.reasoningEffort
                                ?: it.selectedReasoningEffort,
                            selectedServiceTier = started.serviceTier ?: it.selectedServiceTier,
                        )
                    }
                    started.id
                }
                if (asGoal) {
                    val goal = client.setThreadGoal(
                        threadId = threadId,
                        objective = prompt,
                        status = ThreadGoalStatus.ACTIVE,
                    )
                    _state.update { state ->
                        if (state.selectedThreadId == threadId) {
                            state.copy(threadGoal = goal, isGoalLoading = false, goalError = null)
                        } else {
                            state
                        }
                    }
                    return@runCatching
                }
                client.startTurn(
                    threadId = threadId,
                    text = prompt,
                    cwd = cwd,
                    model = selectedModel,
                    reasoningEffort = selectedReasoningEffort,
                    serviceTier = selectedServiceTier,
                    approvalPolicy = approvalPolicy,
                    approvalsReviewer = approvalsReviewer,
                    permissionProfile = permissionProfile,
                    collaborationMode = collaborationMode,
                    mentions = mentions,
                    attachments = attachments,
                    clientUserMessageId = clientId,
                )
            }.onSuccess {
                if (steeringThreadId != null) {
                    _state.update { it.copy(notice = "已追加到当前运行中的任务") }
                }
            }.onFailure { error ->
                _state.update {
                    it.copy(
                        timeline = it.timeline.filterNot { item -> item.id == localItemId },
                        isTurnRunning = if (asGoal) it.isTurnRunning else steeringThreadId != null,
                        activeTurnId = if (asGoal || steeringThreadId != null) it.activeTurnId else null,
                        isGoalLoading = if (asGoal) false else it.isGoalLoading,
                        goalError = if (asGoal) friendlyGoalError(error) else it.goalError,
                    )
                }
                if (asGoal) {
                    _state.update {
                        it.copy(notice = "Failed to set goal: ${friendlyGoalError(error)}")
                    }
                } else {
                    showError(error)
                }
            }
        }
    }

    fun renameThread(thread: RemoteThread, name: String) {
        val trimmedName = name.trim()
        if (trimmedName.isEmpty()) return
        val client = rpc ?: return
        viewModelScope.launch {
            runCatching { client.renameThread(thread.id, trimmedName) }
                .onSuccess { _state.update { it.withThreadRenamed(thread.id, trimmedName) } }
                .onFailure(::showError)
        }
    }

    fun archiveThread(thread: RemoteThread) {
        val client = rpc ?: return
        if (_state.value.isTurnRunning && _state.value.selectedThreadId == thread.id) {
            _state.update { it.copy(notice = "请先停止当前任务，再归档会话") }
            return
        }
        viewModelScope.launch {
            runCatching { client.archiveThread(thread.id) }
                .onSuccess {
                    _state.update { state ->
                        state.withThreadArchived(thread.id).copy(
                            archivedThreads = (listOf(thread) + state.archivedThreads)
                                .distinctBy { it.id }
                                .sortedByDescending { it.updatedAt },
                        )
                    }
                }
                .onFailure(::showError)
        }
    }

    fun loadArchivedThreads() {
        val client = rpc ?: return
        viewModelScope.launch {
            _state.update { it.copy(isArchivedThreadsLoading = true, archivedThreadsError = null) }
            runCatching { client.listArchivedThreads() }
                .onSuccess { archived ->
                    _state.update {
                        it.copy(
                            archivedThreads = archived,
                            isArchivedThreadsLoading = false,
                            archivedThreadsError = null,
                        )
                    }
                }
                .onFailure { error ->
                    _state.update {
                        it.copy(
                            isArchivedThreadsLoading = false,
                            archivedThreadsError = friendlyError(error),
                        )
                    }
                }
        }
    }

    fun unarchiveThread(thread: RemoteThread) {
        val client = rpc ?: return
        viewModelScope.launch {
            runCatching { client.unarchiveThread(thread.id) }
                .onSuccess { restored ->
                    _state.update { state ->
                        val threads = (listOf(restored) + state.threads).distinctBy { it.id }
                        state.copy(
                            threads = threads,
                            projects = groupThreadsByProject(threads),
                            archivedThreads = state.archivedThreads.filterNot { it.id == restored.id },
                            notice = "任务已恢复",
                        )
                    }
                }
                .onFailure(::showError)
        }
    }

    fun deleteArchivedThread(thread: RemoteThread) {
        val client = rpc ?: return
        viewModelScope.launch {
            runCatching { client.deleteThread(thread.id) }
                .onSuccess {
                    _state.update { state ->
                        state.copy(
                            archivedThreads = state.archivedThreads.filterNot { it.id == thread.id },
                            notice = "任务已永久删除",
                        )
                    }
                }
                .onFailure(::showError)
        }
    }

    fun setThreadPinned(thread: RemoteThread, isPinned: Boolean) {
        val client = rpc ?: return
        viewModelScope.launch {
            runCatching { client.setThreadPinned(thread.id, isPinned) }
                .onSuccess { updated ->
                    _state.update { state ->
                        val threads = state.threads.map { current ->
                            if (current.id == updated.id) updated else current
                        }
                        state.copy(threads = threads, projects = groupThreadsByProject(threads))
                    }
                }
                .onFailure(::showError)
        }
    }

    fun compactThread() {
        val client = rpc ?: return
        val threadId = _state.value.selectedThreadId ?: run {
            _state.update { it.copy(notice = "新任务还没有可压缩的上下文") }
            return
        }
        if (_state.value.isTurnRunning) {
            _state.update { it.copy(notice = "任务运行期间不能压缩上下文") }
            return
        }
        viewModelScope.launch {
            runCatching { client.compactThread(threadId) }
                .onSuccess { _state.update { it.copy(notice = "正在压缩任务上下文") } }
                .onFailure(::showError)
        }
    }

    fun forkThread() {
        val client = rpc ?: return
        val snapshot = _state.value
        val threadId = snapshot.selectedThreadId ?: run {
            _state.update { it.copy(notice = "请先打开一个远端任务再继续到新任务") }
            return
        }
        if (snapshot.isTurnRunning) {
            _state.update { it.copy(notice = "请先停止当前任务，再继续到新任务") }
            return
        }
        val cwd = snapshot.threads.firstOrNull { it.id == threadId }?.cwd
            ?.takeIf(String::isNotBlank) ?: snapshot.selectedProjectPath.orEmpty()
        viewModelScope.launch {
            _state.update { it.copy(isBusy = true, notice = null) }
            runCatching {
                client.forkThread(
                    threadId = threadId,
                    cwd = cwd,
                    model = snapshot.selectedModel,
                    serviceTier = snapshot.selectedServiceTier,
                    approvalPolicy = snapshot.approvalPolicy,
                    approvalsReviewer = snapshot.approvalsReviewer,
                    permissionProfile = snapshot.selectedPermissionProfile,
                )
            }.onSuccess { forked ->
                _state.update { state ->
                    val threads = (listOf(forked.thread) + state.threads).distinctBy { it.id }
                    val model = state.models.firstOrNull { it.id == forked.session.model }
                    state.copy(
                        threads = threads,
                        projects = groupThreadsByProject(threads),
                        selectedProjectPath = forked.thread.cwd.ifBlank { state.selectedProjectPath.orEmpty() },
                        selectedThreadId = forked.thread.id,
                        threadGoal = null,
                        isGoalLoading = false,
                        goalError = null,
                        threadTokenUsage = null,
                        timeline = forked.session.timeline,
                        turnDiffs = emptyMap(),
                        olderHistoryCursor = forked.session.olderHistoryCursor,
                        hasOlderHistory = forked.session.olderHistoryCursor != null,
                        isOlderHistoryLoading = false,
                        olderHistoryError = null,
                        consumedHistoryCursors = emptySet(),
                        selectedModel = model?.id ?: state.selectedModel,
                        selectedReasoningEffort = forked.session.reasoningEffort
                            ?.takeIf { effort -> model?.supports(effort) == true }
                            ?: model?.preferredReasoningEffort()
                            ?: state.selectedReasoningEffort,
                        selectedServiceTier = forked.session.serviceTier
                            ?.takeIf { tier -> model?.serviceTiers?.any { it.id == tier } == true }
                            ?: model?.defaultServiceTier,
                        selectedCollaborationMode = forked.session.collaborationMode
                            ?.takeIf { mode -> state.collaborationModes.any { it.mode == mode } }
                            ?: state.defaultCollaborationMode(),
                        selectedPermissionProfile = forked.session.permissionProfile,
                        approvalPolicy = forked.session.approvalPolicy ?: state.approvalPolicy,
                        approvalsReviewer = forked.session.approvalsReviewer ?: state.approvalsReviewer,
                        isBusy = false,
                        notice = "已继续到新的远端任务",
                    )
                }
            }.onFailure(::showError)
        }
    }

    fun startReview(targetKind: ReviewTargetKind, targetValue: String = "") {
        val client = rpc ?: return
        val snapshot = _state.value
        val threadId = snapshot.selectedThreadId ?: run {
            _state.update { it.copy(notice = "请先打开一个远端任务再开始代码审查") }
            return
        }
        if (snapshot.isTurnRunning) {
            _state.update { it.copy(notice = "当前任务仍在运行，暂时不能开始代码审查") }
            return
        }
        if (targetKind != ReviewTargetKind.UNCOMMITTED_CHANGES && targetValue.isBlank()) {
            _state.update { it.copy(notice = "请填写审查目标") }
            return
        }
        viewModelScope.launch {
            _state.update { it.copy(isTurnRunning = true, notice = null) }
            runCatching { client.startReview(threadId, targetKind, targetValue) }
                .onSuccess { review ->
                    _state.update {
                        it.copy(
                            isTurnRunning = true,
                            activeTurnId = review.turnId,
                        )
                    }
                }
                .onFailure { error ->
                    _state.update { it.copy(isTurnRunning = false, activeTurnId = null) }
                    showError(error)
                }
        }
    }

    fun runInit() {
        val client = rpc ?: return
        val snapshot = _state.value
        if (snapshot.isTurnRunning) {
            _state.update { it.copy(notice = "当前任务仍在运行，暂时不能执行 /init") }
            return
        }
        val cwd = snapshot.threads.firstOrNull { it.id == snapshot.selectedThreadId }?.cwd
            ?.takeIf(String::isNotBlank)
            ?: snapshot.selectedProjectPath?.takeIf(String::isNotBlank)
            ?: run {
                _state.update { it.copy(notice = "请先选择一个远端项目") }
                return
            }
        viewModelScope.launch {
            val agentsPath = remoteChildPath(cwd, "AGENTS.md")
            runCatching { client.remotePathExists(agentsPath) }
                .onSuccess { exists ->
                    if (exists) {
                        _state.update { it.copy(notice = "AGENTS.md 已存在，已跳过 /init 以避免覆盖") }
                    } else {
                        sendMessage(INIT_PROMPT)
                    }
                }
                .onFailure(::showError)
        }
    }

    fun loadMcpStatus() {
        val client = rpc ?: return
        val threadId = _state.value.selectedThreadId
        viewModelScope.launch {
            _state.update { it.copy(isMcpStatusLoading = true, mcpStatusError = null) }
            runCatching { client.listMcpServerStatuses(threadId) }
                .onSuccess { servers ->
                    _state.update {
                        it.copy(mcpServers = servers, isMcpStatusLoading = false, mcpStatusError = null)
                    }
                }
                .onFailure { error ->
                    _state.update {
                        it.copy(
                            mcpServers = emptyList(),
                            isMcpStatusLoading = false,
                            mcpStatusError = friendlyError(error),
                        )
                    }
                }
        }
    }

    fun reloadMcpServers() {
        val client = rpc ?: return
        val threadId = _state.value.selectedThreadId
        viewModelScope.launch {
            _state.update { it.copy(isMcpStatusLoading = true, mcpStatusError = null) }
            runCatching {
                client.reloadMcpServers()
                client.listMcpServerStatuses(threadId)
            }.onSuccess { servers ->
                _state.update {
                    it.copy(mcpServers = servers, isMcpStatusLoading = false, mcpStatusError = null)
                }
            }.onFailure { error ->
                _state.update {
                    it.copy(isMcpStatusLoading = false, mcpStatusError = friendlyError(error))
                }
            }
        }
    }

    fun startMcpLogin(serverName: String) {
        val client = rpc ?: return
        val threadId = _state.value.selectedThreadId
        viewModelScope.launch {
            _state.update { it.copy(isMcpLoginStarting = true, mcpStatusError = null) }
            runCatching { client.startMcpOauthLogin(serverName, threadId) }
                .onSuccess { authorizationUrl ->
                    _state.update {
                        it.copy(
                            isMcpLoginStarting = false,
                            mcpAuthorizationUrl = authorizationUrl,
                            notice = "请在浏览器中完成 $serverName 授权",
                        )
                    }
                }
                .onFailure { error ->
                    _state.update {
                        it.copy(isMcpLoginStarting = false, mcpStatusError = friendlyError(error))
                    }
                }
        }
    }

    fun clearMcpAuthorizationUrl() = _state.update { it.copy(mcpAuthorizationUrl = null) }

    fun submitFeedback(classification: String, reason: String) {
        val client = rpc ?: return
        val version = accountVersion
        if (_state.value.isFeedbackSubmitting || _state.value.connectionStatus != ConnectionStatus.CONNECTED) return
        viewModelScope.launch {
            _state.update { it.copy(isFeedbackSubmitting = true, feedbackError = null) }
            runCatching { client.submitFeedback(classification, reason) }
                .onSuccess {
                    if (rpc !== client || version != accountVersion) return@launch
                    _state.update {
                        it.copy(
                            isFeedbackSubmitting = false,
                            feedbackError = null,
                            notice = "反馈已提交",
                        )
                    }
                }
                .onFailure { error ->
                    if (rpc !== client || version != accountVersion) return@launch
                    val message = friendlyError(error)
                    _state.update {
                        it.copy(isFeedbackSubmitting = false, feedbackError = message, notice = message)
                    }
                }
        }
    }

    fun showGoalRequirement() = _state.update {
        it.copy(notice = "请先发送第一条消息创建远端任务，再使用 /goal 设置 Goal")
    }

    fun setThreadGoal(objective: String) {
        val trimmedObjective = objective.trim()
        if (trimmedObjective.isEmpty()) {
            _state.update { it.copy(goalError = "Goal 不能为空") }
            return
        }
        val client = rpc ?: return
        val threadId = _state.value.selectedThreadId ?: run {
            showGoalRequirement()
            return
        }
        viewModelScope.launch {
            _state.update { it.copy(isGoalLoading = true, goalError = null) }
            runCatching {
                client.setThreadGoal(
                    threadId = threadId,
                    objective = trimmedObjective,
                    status = ThreadGoalStatus.ACTIVE,
                )
            }.onSuccess { goal ->
                _state.update { state ->
                    if (state.selectedThreadId == threadId) {
                        state.copy(threadGoal = goal, isGoalLoading = false, goalError = null)
                    } else {
                        state
                    }
                }
            }.onFailure { error ->
                updateGoalFailure(threadId, "Failed to set goal", error)
            }
        }
    }

    fun setThreadGoalStatus(status: ThreadGoalStatus) {
        val client = rpc ?: return
        val threadId = _state.value.selectedThreadId ?: run {
            showGoalRequirement()
            return
        }
        viewModelScope.launch {
            _state.update { it.copy(isGoalLoading = true, goalError = null) }
            runCatching { client.setThreadGoal(threadId = threadId, status = status) }
                .onSuccess { goal ->
                    _state.update { state ->
                        if (state.selectedThreadId == threadId) {
                            state.copy(threadGoal = goal, isGoalLoading = false, goalError = null)
                        } else {
                            state
                        }
                    }
                }
                .onFailure { error ->
                    updateGoalFailure(threadId, "Failed to update goal", error)
                }
        }
    }

    fun clearThreadGoal() {
        val client = rpc ?: return
        val threadId = _state.value.selectedThreadId ?: return
        viewModelScope.launch {
            _state.update { it.copy(isGoalLoading = true, goalError = null) }
            runCatching { client.clearThreadGoal(threadId) }
                .onSuccess {
                    _state.update { state ->
                        if (state.selectedThreadId == threadId) {
                            state.copy(threadGoal = null, isGoalLoading = false, goalError = null)
                        } else {
                            state
                        }
                    }
                }
                .onFailure { error ->
                    updateGoalFailure(threadId, "Failed to clear goal", error)
                }
        }
    }

    fun showConnectionStatus() {
        val client = rpc ?: return
        val version = accountVersion
        watchLatency(client)
        viewModelScope.launch {
            runCatching { withTimeout(10_000) { measureResponse(client, reloadLimits = true) } }
                .onFailure {
                    if (rpc === client && version == accountVersion) {
                        _state.update { it.copy(statusError = "暂时无法确认当前账号，稍后可重试") }
                    }
                }
        }
    }

    private fun refreshLimits() {
        val client = rpc ?: return
        val version = accountVersion
        if (_state.value.remoteAccount?.canRunCodex != true) return
        if (_state.value.isStatusLoading || _state.value.connectionStatus != ConnectionStatus.CONNECTED) return
        viewModelScope.launch {
            _state.update { it.copy(isStatusLoading = true, statusError = null) }
            runCatching { withTimeout(12_000) { client.readRateLimits() } }
                .onSuccess { limits ->
                    if (rpc === client && version == accountVersion) {
                        _state.update { it.copy(rateLimits = limits, isStatusLoading = false, statusError = null) }
                    }
                }
                .onFailure { error ->
                    if (rpc === client && version == accountVersion) _state.update { state ->
                        val reason = if (error.isUnsupportedRpcMethod("account/rateLimits/read"))
                            "当前电脑的 Codex 暂未提供额度" else "暂时无法更新额度，稍后可重试"
                        state.copy(isStatusLoading = false, statusError = reason)
                    }
                }
        }
    }

    fun interruptTurn() {
        val client = rpc ?: return
        val threadId = _state.value.selectedThreadId ?: return
        val turnId = _state.value.activeTurnId ?: return
        viewModelScope.launch {
            runCatching { client.interruptTurn(threadId, turnId) }.onFailure(::showError)
        }
    }

    fun respondToApproval(decision: String, answers: Map<String, List<String>> = emptyMap()) {
        val approval = _state.value.pendingApproval ?: return
        val client = rpc ?: return
        viewModelScope.launch {
            runCatching { client.respondToApproval(approval, decision, answers) }
                .onSuccess { _state.update {
                    if (it.pendingApproval == approval) it.copy(pendingApproval = null, approvalThreadId = null) else it
                } }
                .onFailure(::showError)
        }
    }

    fun setModel(modelId: String) = _state.update { state ->
        val model = state.models.firstOrNull { it.id == modelId } ?: return@update state
        state.copy(
            selectedModel = model.id,
            selectedReasoningEffort = model.preferredReasoningEffort(),
            selectedServiceTier = model.defaultServiceTier,
        )
    }

    fun setReasoningEffort(effort: String) = _state.update { state ->
        val model = state.models.firstOrNull { it.id == state.selectedModel }
        if (model?.supports(effort) == true) state.copy(selectedReasoningEffort = effort) else state
    }

    fun setServiceTier(serviceTier: String?) = _state.update { state ->
        val model = state.models.firstOrNull { it.id == state.selectedModel } ?: return@update state
        if (serviceTier == null || model.serviceTiers.any { it.id == serviceTier }) {
            state.copy(selectedServiceTier = serviceTier)
        } else {
            state
        }
    }

    fun setCollaborationMode(mode: String) = _state.update { state ->
        if (state.collaborationModes.any { it.mode == mode }) {
            state.copy(
                selectedCollaborationMode = mode,
                notice = if (mode == "plan") "已切换到计划模式" else null,
            )
        } else {
            state.copy(notice = "远端 Codex 没有提供 $mode 模式")
        }
    }

    fun setPermissionProfile(profileId: String?) = _state.update { state ->
        if (profileId == null || profileId in BUILT_IN_PERMISSION_PROFILES ||
            state.permissionProfiles.any { it.id == profileId && it.allowed }
        ) {
            state.copy(selectedPermissionProfile = profileId)
        } else {
            state
        }
    }

    fun setPermissionMode(mode: PermissionMode) = _state.update { state ->
        when (mode) {
            PermissionMode.ASK -> state.copy(
                selectedPermissionProfile = ":workspace",
                approvalPolicy = "on-request",
                approvalsReviewer = "user",
            )
            PermissionMode.AUTO_REVIEW -> state.copy(
                selectedPermissionProfile = ":workspace",
                approvalPolicy = "on-request",
                approvalsReviewer = "auto_review",
            )
            PermissionMode.FULL_ACCESS -> state.copy(
                selectedPermissionProfile = ":danger-full-access",
                approvalPolicy = "never",
                approvalsReviewer = "user",
            )
            PermissionMode.READ_ONLY -> state.copy(
                selectedPermissionProfile = ":read-only",
                approvalPolicy = "on-request",
                approvalsReviewer = "user",
            )
        }
    }
    fun loadRemoteDirectory(path: String) {
        val client = rpc ?: return
        if (path.isBlank()) return
        _state.update {
            it.copy(
                remoteDirectoryPath = path,
                remoteDirectoryEntries = emptyList(),
                isRemoteDirectoryLoading = true,
                remoteDirectoryError = null,
            )
        }
        viewModelScope.launch {
            runCatching { client.readRemoteDirectory(path) }
                .onSuccess { entries ->
                    _state.update { state ->
                        if (state.remoteDirectoryPath != path) return@update state
                        state.copy(
                            remoteDirectoryEntries = entries.sortedWith(
                                compareBy<RemotePathEntry> { !it.isDirectory }
                                    .thenBy { it.name.lowercase() },
                            ),
                            isRemoteDirectoryLoading = false,
                            remoteDirectoryError = null,
                        )
                    }
                }
                .onFailure { error ->
                    _state.update { state ->
                        if (state.remoteDirectoryPath != path) return@update state
                        state.copy(
                            remoteDirectoryEntries = emptyList(),
                            isRemoteDirectoryLoading = false,
                            remoteDirectoryError = friendlyError(error),
                        )
                    }
                }
        }
    }
    fun clearRemoteDirectory() = _state.update {
        it.copy(
            remoteDirectoryPath = null,
            remoteDirectoryEntries = emptyList(),
            isRemoteDirectoryLoading = false,
            remoteDirectoryError = null,
        )
    }
    private val dismissedConfig = mutableMapOf<String, String>()

    fun clearNotice() {
        val state = _state.value
        val message = state.notice
        if (message != null && message.startsWith("Codex is ignoring ")) {
            state.activeConnection?.id?.let { dismissedConfig[it] = message }
        }
        _state.update { it.copy(notice = null) }
    }

    private fun observeEvents(client: CodexRpcClient) {
        eventJob?.cancel()
        eventJob = viewModelScope.launch {
            client.events.collect { event ->
                if (client !== rpc) return@collect
                when (event) {
                    is AppServerEvent.ItemUpsert -> _state.update { state ->
                        if (state.acceptsThreadEvent(event.threadId))
                            state.copy(timeline = state.timeline.withServerItems(listOf(event.item)))
                        else state
                    }
                    is AppServerEvent.ItemDelta -> _state.update { it.withItemDelta(event) }
                    is AppServerEvent.TurnDiffUpdated -> _state.update { it.withTurnDiff(event) }
                    is AppServerEvent.TurnRunning -> {
                        if (!_state.value.acceptsThreadEvent(event.threadId)) return@collect
                        turnEventVersion++
                        _state.update { it.withTurnEvent(event) }
                        if (!event.running) refreshThreads()
                    }
                    is AppServerEvent.Approval -> _state.update { state ->
                        if (state.acceptsThreadEvent(event.threadId)) state.copy(pendingApproval = event.request, approvalThreadId = event.threadId) else state
                    }
                    is AppServerEvent.RequestResolved -> _state.update { state ->
                        if (state.pendingApproval?.requestId == event.id) state.copy(pendingApproval = null, approvalThreadId = null) else state
                    }
                    AppServerEvent.AccountChanged -> refreshRemoteAccount()
                    AppServerEvent.ThreadsChanged -> refreshThreads()
                    AppServerEvent.SkillsChanged -> refreshComposerCatalog(forceReload = true)
                    is AppServerEvent.GoalUpdated -> _state.update { state ->
                        if (state.selectedThreadId == event.threadId) {
                            state.copy(threadGoal = event.goal, isGoalLoading = false, goalError = null)
                        } else {
                            state
                        }
                    }
                    is AppServerEvent.GoalCleared -> {
                        _state.update { state ->
                            if (state.selectedThreadId == event.threadId) {
                                state.copy(threadGoal = null, isGoalLoading = false, goalError = null)
                            } else {
                                state
                            }
                        }
                    }
                    is AppServerEvent.TokenUsageUpdated -> _state.update { state ->
                        if (state.selectedThreadId == event.threadId) {
                            state.copy(threadTokenUsage = event.usage)
                        } else {
                            state
                        }
                    }
                    is AppServerEvent.RateLimitsUpdated -> _state.update {
                        if (it.connectionStatus != ConnectionStatus.CONNECTED || it.remoteAccount?.canRunCodex != true) return@update it
                        it.copy(rateLimits = it.rateLimits.withQuotaUpdate(event.rateLimits), isStatusLoading = false, statusError = null)
                    }
                    is AppServerEvent.ContextCompacted -> {
                        if (_state.value.selectedThreadId == event.threadId) {
                            _state.update { state ->
                                val marker = TimelineItem(
                                    id = "compaction-${UUID.randomUUID()}",
                                    kind = TimelineKind.COMPACTION,
                                    title = "Context compacted",
                                )
                                state.copy(timeline = state.timeline + marker, notice = "任务上下文已压缩")
                            }
                        }
                    }
                    is AppServerEvent.McpLoginCompleted -> {
                        _state.update {
                            it.copy(
                                isMcpLoginStarting = false,
                                notice = if (event.success) {
                                    "${event.name} 授权完成"
                                } else {
                                    event.error ?: "${event.name} 授权未完成"
                                },
                            )
                        }
                        if (event.success) reloadMcpServers()
                    }
                    is AppServerEvent.ThreadSettingsUpdated -> _state.update { state ->
                        if (state.selectedThreadId != event.threadId) return@update state
                        val model = state.models.firstOrNull { it.id == event.settings.model }
                        state.copy(
                            selectedModel = model?.id ?: state.selectedModel,
                            selectedReasoningEffort = event.settings.reasoningEffort
                                ?.takeIf { effort -> model?.supports(effort) == true }
                                ?: state.selectedReasoningEffort,
                            selectedServiceTier = event.settings.serviceTier,
                            selectedCollaborationMode = event.settings.collaborationMode
                                ?.takeIf { mode -> state.collaborationModes.any { it.mode == mode } }
                                ?: state.selectedCollaborationMode,
                            selectedPermissionProfile = event.settings.permissionProfile,
                            approvalPolicy = event.settings.approvalPolicy ?: state.approvalPolicy,
                            approvalsReviewer = event.settings.approvalsReviewer ?: state.approvalsReviewer,
                        )
                    }
                    is AppServerEvent.LoginCompleted -> {
                        if (event.success) {
                            refreshRemoteAccount()
                        } else {
                            _state.update {
                                it.copy(
                                    notice = event.error ?: "远端 Codex 登录失败",
                                )
                            }
                        }
                    }
                    is AppServerEvent.Disconnected -> connectionLost(client, event.message)
                    is AppServerEvent.Failure -> _state.update { state ->
                        if (state.acceptsThreadEvent(event.threadId)) {
                            state.copy(
                                notice = event.message,
                                isTurnRunning = false,
                                activeTurnId = null,
                                timeline = state.timeline.withRunningItemsCompleted(),
                            )
                        } else {
                            state
                        }
                    }
                    is AppServerEvent.Warning -> _state.update { state ->
                        if (dismissedConfig[state.activeConnection?.id] == event.message) state
                        else state.copy(notice = event.message)
                    }
                    is AppServerEvent.Diagnostic -> {
                        if (event.message.contains("not found", ignoreCase = true) ||
                            event.message.contains("not recognized", ignoreCase = true)
                        ) {
                            _state.update { it.copy(notice = "远端登录 shell 找不到 codex 命令：${event.message}") }
                        }
                    }
                }
            }
        }
    }

    private fun refreshRemoteAccount() {
        val client = rpc ?: return
        val version = ++accountVersion
        // Invalidate immediately, even for accounts that share an anonymous API-key profile.
        _state.update { it.withRemoteAccount(null) }
        if (_state.value.connectionStatus != ConnectionStatus.CONNECTED) return
        viewModelScope.launch {
            runCatching {
                val account = withTimeout(10_000) { client.readAccount() }
                if (rpc !== client || version != accountVersion) return@launch
                _state.update { it.withRemoteAccount(account) }
                refreshLimits()
                client.listModels()
            }.onSuccess { models ->
                if (rpc !== client || version != accountVersion) return@launch
                _state.update { state ->
                    val selected = models.firstOrNull { it.id == state.selectedModel }
                        ?: models.firstOrNull { it.isDefault }
                        ?: models.firstOrNull()
                    val effort = state.selectedReasoningEffort
                        ?.takeIf { selected?.supports(it) == true }
                        ?: selected?.preferredReasoningEffort()
                    val serviceTier = state.selectedServiceTier
                        ?.takeIf { tier -> selected?.serviceTiers?.any { it.id == tier } == true }
                        ?: selected?.defaultServiceTier
                    state.copy(
                        models = models,
                        selectedModel = selected?.id,
                        selectedReasoningEffort = effort,
                        selectedServiceTier = serviceTier,
                    )
                }
            }.onFailure { error ->
                if (rpc === client && version == accountVersion) showError(error)
            }
        }
    }

    private fun updateGoalFailure(
        threadId: String,
        action: String,
        error: Throwable,
        loading: Boolean = false,
    ) {
        val message = friendlyGoalError(error)
        _state.update { state ->
            if (state.selectedThreadId == threadId) {
                state.copy(
                    isGoalLoading = loading,
                    goalError = message,
                    notice = "$action: $message",
                )
            } else {
                state
            }
        }
    }

    private fun friendlyGoalError(error: Throwable): String {
        val message = generateSequence(error) { it.cause }
            .mapNotNull { it.message }
            .firstOrNull { it.isNotBlank() }
            ?: error::class.java.simpleName
        return when {
            message.contains("goals feature is disabled", ignoreCase = true) ->
                "远端 Codex 未启用 Goals；请在远端 config.toml 的 [features] 下设置 goals = true 后重连"
            message.contains("ephemeral thread does not support goals", ignoreCase = true) ->
                "该任务尚未持久化，发送第一条消息后才能设置 Goal"
            error.isUnsupportedRpcMethod("thread/goal/get") ||
                error.isUnsupportedRpcMethod("thread/goal/set") ||
                error.isUnsupportedRpcMethod("thread/goal/clear") ->
                "远端 Codex 版本不支持 Goal，请先更新远端 Codex"
            message.contains("method not found", ignoreCase = true) ||
                message.contains("unknown method", ignoreCase = true) ->
                "远端 Codex 版本不支持 Goal，请先更新远端 Codex"
            else -> friendlyError(error)
        }
    }

    private fun refreshThreads() {
        val client = rpc ?: return
        if (_state.value.activeConnection == null) return
        viewModelScope.launch {
            runCatching { client.listThreads() }
                .onSuccess { threads ->
                    if (rpc !== client) return@onSuccess
                    val projects = groupThreadsByProject(threads)
                    _state.update { state ->
                        val selectedPath = state.selectedProjectPath
                            ?.takeIf { path -> projects.any { it.path == path } }
                            ?: projects.firstOrNull()?.path
                        val selectedThreadId = state.selectedThreadId
                            ?.takeIf { id -> threads.any { it.id == id } }
                        state.copy(
                            threads = threads,
                            projects = projects,
                            selectedProjectPath = selectedPath,
                            selectedThreadId = selectedThreadId,
                            turnDiffs = if (selectedThreadId == null) emptyMap() else state.turnDiffs,
                            threadGoal = if (selectedThreadId == null) null else state.threadGoal,
                            isGoalLoading = if (selectedThreadId == null) false else state.isGoalLoading,
                            goalError = if (selectedThreadId == null) null else state.goalError,
                            threadTokenUsage = if (selectedThreadId == null) null else state.threadTokenUsage,
                            timeline = if (selectedThreadId == null && state.selectedThreadId != null) {
                                emptyList()
                            } else {
                                state.timeline
                            },
                            olderHistoryCursor = if (selectedThreadId == null) null else state.olderHistoryCursor,
                            hasOlderHistory = if (selectedThreadId == null) false else state.hasOlderHistory,
                            isOlderHistoryLoading = if (selectedThreadId == null) false else state.isOlderHistoryLoading,
                            olderHistoryError = if (selectedThreadId == null) null else state.olderHistoryError,
                            consumedHistoryCursors = if (selectedThreadId == null) emptySet() else state.consumedHistoryCursors,
                            connectionMessage = connectionSummary(
                                projects.size,
                                threads.size,
                                state.remoteServer?.codexVersion.orEmpty(),
                            ),
                        )
                    }
                }
        }
    }

    private suspend fun loadComposerCatalog(
        client: CodexRpcClient,
        cwds: List<String>,
        forceReload: Boolean = false,
    ): ComposerCatalog {
        val distinctCwds = cwds.distinct()
        val skills = runCatching {
            withTimeout(45_000) { client.listSkills(distinctCwds, forceReload) }
        }
        val plugins = runCatching {
            withTimeout(45_000) { client.listInstalledPlugins(distinctCwds) }
        }
        val errors = listOfNotNull(
            skills.exceptionOrNull()?.message?.let { "Skills: $it" },
            plugins.exceptionOrNull()?.message?.let { "Plugins: $it" },
        )
        return ComposerCatalog(
            skills = skills.getOrDefault(emptyList()),
            plugins = plugins.getOrDefault(emptyList()),
            error = errors.takeIf { it.isNotEmpty() }?.joinToString(" · "),
        )
    }

    private fun refreshComposerCatalog(forceReload: Boolean = false) {
        val client = rpc ?: return
        val cwds = _state.value.projects.map { it.path }.filter(String::isNotBlank)
        _state.update { it.copy(isComposerCatalogLoading = true, composerCatalogError = null) }
        viewModelScope.launch {
            val catalog = loadComposerCatalog(client, cwds, forceReload)
            _state.update {
                it.copy(
                    skills = catalog.skills,
                    plugins = catalog.plugins,
                    isComposerCatalogLoading = false,
                    composerCatalogError = catalog.error,
                )
            }
        }
    }

    private fun showError(error: Throwable) {
        _state.update { it.copy(isBusy = false, notice = friendlyError(error)) }
    }

    private fun friendlyError(error: Throwable): String {
        val message = generateSequence(error) { it.cause }
            .mapNotNull { it.message }
            .firstOrNull { it.isNotBlank() }
            ?: error::class.java.simpleName
        return when {
            message.contains("not logged in", ignoreCase = true) ||
                message.contains("OpenAI authentication", ignoreCase = true) ->
                "远端 Codex 尚未登录。请在应用中登录，或在远端运行 codex login。"
            message.contains("Unknown key file", true) -> "无法识别私钥。请使用完整的 OpenSSH 或 PEM 文件，不能使用主机指纹。"
            message.contains("CODEX_NOT_FOUND") -> "SSH 已连接，但没有找到 Codex。请检查登录用户是否安装了桌面版或 CLI。"
            error.isActiveWriterConflict() -> "电脑仍占用此对话，请释放后重试。"
            message.contains("auth", ignoreCase = true) -> "SSH 登录失败，请核对用户名、密码或电脑上的公钥授权。"
            message.contains("timed out", ignoreCase = true) -> "连接超时，请检查主机、端口、VPN 和防火墙。"
            message.contains("refused", ignoreCase = true) -> "SSH 连接被拒绝，请确认 sshd 正在监听。"
            else -> message
        }
    }

    override fun onCleared() {
        generation++
        val client = rpc
        rpc = null
        rpcTarget = null
        if (client != null) java.util.concurrent.ForkJoinPool.commonPool().execute { client.close() }
        super.onCleared()
    }
}

private fun TimelineItem.isSuppressed() = status == "hidden" || status == "blocked"

// A server ID resolves subsequent snapshots. Only the user's pending local rows
// can be reconciled by client ID, or by ordered content on pre-clientId servers.
internal fun List<TimelineItem>.withServerItems(incoming: List<TimelineItem>): List<TimelineItem> {
    if (incoming.isEmpty()) return this
    val rows = toMutableList()
    val indices = rows.indices.associateByTo(mutableMapOf()) { rows[it].id }
    for (next in incoming) {
        val existing = indices[next.id] ?: if (next.kind == TimelineKind.USER) rows.indexOfFirst { local ->
            local.kind == TimelineKind.USER && !local.isGoal && local.id.startsWith("local-") &&
                if (!next.clientId.isNullOrBlank()) local.clientId == next.clientId
                else local.body == next.body && local.attachments.size == next.attachments.size
        } else -1
        if (existing < 0) {
            indices[next.id] = rows.size
            rows.add(next)
            continue
        }
        val old = rows[existing]
        if (old.isSuppressed() && !next.isSuppressed()) continue
        if (old.status == "completed" && next.status.isActiveTimelineStatus()) continue
        indices.remove(old.id)
        indices[next.id] = existing
        rows[existing] = if (next.isSuppressed()) next else next.copy(
            turnId = next.turnId ?: old.turnId,
            clientId = next.clientId ?: old.clientId,
            body = next.body.ifEmpty { old.body },
            attachment = next.attachment ?: old.attachment,
            attachments = next.attachments.ifEmpty { old.attachments },
            fileChanges = next.fileChanges.ifEmpty { old.fileChanges },
        )
    }
    return rows
}

internal fun AppUiState.withItemDelta(event: AppServerEvent.ItemDelta): AppUiState {
    if (!acceptsThreadEvent(event.threadId) || event.delta.isEmpty()) return this
    val index = timeline.indexOfLast { it.id == event.itemId }
    if (index < 0) return copy(timeline = timeline + TimelineItem(
        event.itemId, event.kind, body = event.delta, status = "inProgress", turnId = event.turnId,
    ))
    val old = timeline[index]
    if (old.isSuppressed() || old.status == "completed" ||
        old.turnId != null && event.turnId != null && old.turnId != event.turnId) return this
    return copy(timeline = timeline.toMutableList().also {
        it[index] = old.copy(body = old.body + event.delta, turnId = event.turnId ?: old.turnId)
    })
}

internal fun AppUiState.withTurnDiff(event: AppServerEvent.TurnDiffUpdated): AppUiState {
    if (!acceptsThreadEvent(event.threadId)) return this
    if (activeTurnId != event.turnId && timeline.none { it.turnId == event.turnId }) return this
    return copy(turnDiffs = if (event.diff.isBlank()) turnDiffs - event.turnId
        else turnDiffs + (event.turnId to event.diff))
}

internal fun AppUiState.withTurnEvent(event: AppServerEvent.TurnRunning): AppUiState {
    if (!acceptsThreadEvent(event.threadId)) return this
    val rows = timeline.withServerItems(event.items)
    if (event.running) return copy(isTurnRunning = true, activeTurnId = event.turnId, timeline = rows)
    val newerTurn = activeTurnId != null && event.turnId != null && activeTurnId != event.turnId
    return copy(
        isTurnRunning = newerTurn && isTurnRunning,
        activeTurnId = activeTurnId.takeIf { newerTurn },
        timeline = rows.map { item ->
            if (item.status.isActiveTimelineStatus() &&
                (item.turnId == event.turnId || !newerTurn && (item.turnId == null || event.turnId == null)))
                item.copy(status = "completed") else item
        },
    )
}

internal fun AppUiState.canReadAttachment(
    target: SavedConnection,
    threadId: String,
    attachment: RemoteAttachment,
): Boolean {
    val host = activeConnection ?: return false
    if (connectionStatus != ConnectionStatus.CONNECTED || restoringSession || selectedThreadId != threadId ||
        target.id != host.id || target.host != host.host || target.port != host.port ||
        target.username != host.username || target.hostKeyFingerprint != host.hostKeyFingerprint) return false
    // Only images explicitly provided by the current Codex timeline are eligible.
    return timeline.any { it.attachment == attachment || attachment in it.attachments }
}

internal fun AppUiState.withRemoteAccount(account: RemoteAccount?): AppUiState =
    if (account != null && account == remoteAccount) this else copy(
        remoteAccount = account,
        rateLimits = null,
        statusError = null,
        isStatusLoading = false,
        isFeedbackSubmitting = false,
        feedbackError = null,
    )

internal fun recoveryDelay(attempts: Int): Long? =
    listOf(650L, 1_500L, 3_000L, 6_000L, 12_000L, 20_000L).getOrNull(attempts)

internal fun Throwable.isTemporaryDrop(): Boolean {
    val chain = generateSequence(this) { it.cause }.toList()
    if (chain.any { it is SecurityException || it is com.codex.remote.data.ssh.RemoteCodexUnavailableException ||
            it.javaClass.simpleName.contains("UserAuth") || it is java.security.GeneralSecurityException ||
            it is com.codex.remote.data.rpc.RpcException }) return false
    return chain.any { it is java.io.IOException || it is kotlinx.coroutines.TimeoutCancellationException ||
        it is org.java_websocket.exceptions.WebsocketNotConnectedException }
}

internal fun AppUiState.hasBackgroundSession() = backgroundEnabled && backgroundActive

internal fun AppUiState.mayRecover(droppedHost: String): Boolean =
    activeConnection?.id == droppedHost && (!showConnections || hasBackgroundSession()) && !showConnectionEditor &&
        pendingHostKeyFingerprint == null && activeConnection.hostKeyFingerprint.isNotBlank() &&
        (connectionStatus == ConnectionStatus.ERROR || connectionStatus == ConnectionStatus.CONNECTED)

private data class ConnectionBootstrap(
    val server: RemoteServerInfo,
    val account: RemoteAccount,
    val models: List<RemoteModel>,
    val threads: List<RemoteThread>,
    val collaborationModes: List<RemoteCollaborationMode>,
    val permissionProfiles: List<com.codex.remote.domain.RemotePermissionProfile>,
)

internal fun AppUiState.acceptsThreadEvent(threadId: String?): Boolean =
    selectedThreadId != null && selectedThreadId == threadId

internal fun List<SavedConnection>.lastUsedConnectionOrNull(): SavedConnection? =
    maxByOrNull(SavedConnection::lastUsedAt)?.takeIf { it.lastUsedAt > 0 }

internal fun Throwable.isUnsupportedRpcMethod(method: String): Boolean =
    generateSequence(this) { it.cause }.any { error ->
        val message = error.message.orEmpty()
        (error as? com.codex.remote.data.rpc.RpcException)?.code == -32601 ||
            (message.contains(method, ignoreCase = true) &&
                listOf("unsupported method", "method not found", "unknown method", "not implemented")
                    .any { marker -> message.contains(marker, ignoreCase = true) })
    }

private data class ComposerCatalog(
    val skills: List<com.codex.remote.domain.RemoteSkill>,
    val plugins: List<com.codex.remote.domain.RemotePlugin>,
    val error: String?,
)

internal fun resolveComposerMentions(
    prompt: String,
    cwd: String,
    selectedMentions: List<ComposerMention>,
    state: AppUiState,
): List<ComposerMention> {
    val selected = selectedMentions.filter { prompt.containsComposerToken(it.token) }
    val skills = state.skills
        .filter { skill -> skill.enabled && (skill.cwds.isEmpty() || cwd in skill.cwds) }
        .filter { prompt.containsComposerToken(it.composerToken()) }
        .map { skill ->
            ComposerMention(ComposerMentionKind.SKILL, skill.name, skill.path, skill.composerToken())
        }
    val plugins = state.plugins
        .filter { it.enabled && prompt.containsComposerToken(it.composerToken()) }
        .map { plugin ->
            ComposerMention(ComposerMentionKind.PLUGIN, plugin.displayName, plugin.mentionPath, plugin.composerToken())
        }
    return (selected + skills + plugins).distinctBy { "${it.kind}:${it.path}" }
}

private fun RemoteModel.supports(effort: String): Boolean =
    supportedReasoningEfforts.any { it.value == effort }

private fun RemoteModel.preferredReasoningEffort(): String? =
    defaultReasoningEffort?.takeIf(::supports)
        ?: supportedReasoningEfforts.firstOrNull()?.value

private fun AppUiState.defaultCollaborationMode(): String =
    collaborationModes.firstOrNull { it.mode == "default" }?.mode
        ?: collaborationModes.firstOrNull()?.mode
        ?: "default"

private fun String.isActiveTimelineStatus(): Boolean =
    equals("inProgress", ignoreCase = true) ||
        equals("in_progress", ignoreCase = true) ||
        equals("running", ignoreCase = true) ||
    equals("started", ignoreCase = true)

internal fun List<TimelineItem>.withRunningItemsCompleted(): List<TimelineItem> = map { item ->
    if (item.status.isActiveTimelineStatus()) item.copy(status = "completed") else item
}

private fun String.isRemoteThreadActive(): Boolean =
    equals("active", ignoreCase = true) || equals("inProgress", ignoreCase = true)

private fun connectionSummary(projects: Int, threads: Int, codexVersion: String): String = buildString {
    append("已导入 $projects 个项目、$threads 个会话")
    if (codexVersion.isNotBlank()) append(" · Codex $codexVersion")
}

internal fun remoteChildPath(root: String, child: String): String {
    val separator = if ('\\' in root && '/' !in root) '\\' else '/'
    val normalizedRoot = root.trimEnd('/', '\\')
    return if (normalizedRoot.isEmpty() && separator == '/') "/$child" else "$normalizedRoot$separator$child"
}

private val INIT_PROMPT = """
    Generate a file named AGENTS.md that serves as a contributor guide for this repository.
    Produce a clear, concise, and well-structured document with descriptive headings and actionable explanations.

    Requirements:
    - Title the document "Repository Guidelines".
    - Use Markdown headings for structure and keep the document around 200-400 words.
    - Describe project structure, build/test commands, coding style, testing guidelines, and commit/PR conventions.
    - Keep guidance specific to this repository and include concise examples where useful.
    - Add other relevant sections such as security, configuration, architecture, or agent instructions when appropriate.
""".trimIndent()

private val BUILT_IN_PERMISSION_PROFILES = setOf(":workspace", ":danger-full-access", ":read-only")

internal fun Throwable.isActiveWriterConflict(): Boolean =
    generateSequence(this) { it.cause }.any { it.message?.contains("already has an active writer", true) == true }

internal fun AppUiState.isViewingSavedHistory(): Boolean =
    selectedThreadId != null && selectedThreadId == readOnlyThreadId
