// Modified for Codex Suixing, based on Codex Remote for Android v0.1.2.
package com.codex.remote.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.collectAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import com.codex.remote.AppViewModel
import com.codex.remote.DeviceSessions
import com.codex.remote.domain.RemoteAttachment
import androidx.compose.runtime.key
import com.codex.remote.ui.screens.ConnectionsScreen
import com.codex.remote.ui.screens.WorkspaceScreen
import com.codex.remote.ui.screens.LocalAttachmentReader
import androidx.compose.runtime.remember

@Composable
fun CodexRemoteApp(sessions: DeviceSessions) {
    val viewModel by sessions.current.collectAsState()
    key(viewModel) {
        val reader = remember(viewModel) {
            val read: suspend (RemoteAttachment) -> ByteArray = viewModel::loadAttachment
            read
        }
        androidx.compose.runtime.CompositionLocalProvider(
            LocalHostDrafts provides viewModel.drafts, LocalAttachmentReader provides reader,
        ) {
            HostContent(viewModel, sessions)
        }
    }
}

@Composable
private fun HostContent(viewModel: AppViewModel, sessions: DeviceSessions) {
    val snapshot by viewModel.state.collectAsState()
    val hosts by sessions.statuses.collectAsState()
    val state = snapshot.copy(hostSessions = hosts)
    val showConnections = state.showConnections || state.activeConnection == null

    if (state.isRestoringLastConnection) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            CircularProgressIndicator()
        }
    } else if (showConnections) {
        ConnectionsScreen(
            state = state,
            onBack = { viewModel.showConnections(false) },
            onAdd = { viewModel.editConnection() },
            onEdit = viewModel::editConnection,
            onDelete = sessions::delete,
            onDisconnectHost = sessions::disconnectHost,
            onConnect = sessions::connect,
            onSave = sessions::save,
            onCloseEditor = viewModel::closeEditor,
            onDismissNotice = viewModel::clearNotice,
        )
    } else {
        WorkspaceScreen(
            onToggleBackground = sessions::setBackgroundEnabled,
            state = state,
            onOpenConnections = { viewModel.showConnections(true) },
            onNewThread = viewModel::newThread,
            onSelectProject = viewModel::selectProject,
            onSelectThread = viewModel::selectThread,
            onRefreshSaved = viewModel::refreshSavedHistory,
            onLoadOlderHistory = viewModel::loadOlderHistory,
            onRenameThread = viewModel::renameThread,
            onArchiveThread = viewModel::archiveThread,
            onLoadArchivedThreads = viewModel::loadArchivedThreads,
            onUnarchiveThread = viewModel::unarchiveThread,
            onDeleteArchivedThread = viewModel::deleteArchivedThread,
            onSetThreadPinned = viewModel::setThreadPinned,
            onSend = viewModel::sendMessage,
            onStop = viewModel::interruptTurn,
            onCompactThread = viewModel::compactThread,
            onForkThread = viewModel::forkThread,
            onStartReview = viewModel::startReview,
            onRunInit = viewModel::runInit,
            onLoadMcpStatus = viewModel::loadMcpStatus,
            onReloadMcpServers = viewModel::reloadMcpServers,
            onStartMcpLogin = viewModel::startMcpLogin,
            onMcpAuthorizationHandled = viewModel::clearMcpAuthorizationUrl,
            onSubmitFeedback = viewModel::submitFeedback,
            onSetGoal = viewModel::setThreadGoal,
            onSetGoalStatus = viewModel::setThreadGoalStatus,
            onClearGoal = viewModel::clearThreadGoal,
            onShowStatus = viewModel::showConnectionStatus,
            onSetModel = viewModel::setModel,
            onSetReasoningEffort = viewModel::setReasoningEffort,
            onSetServiceTier = viewModel::setServiceTier,
            onSetCollaborationMode = viewModel::setCollaborationMode,
            onSetPermissionProfile = viewModel::setPermissionProfile,
            onSetPermissionMode = viewModel::setPermissionMode,
            onLoadRemoteDirectory = viewModel::loadRemoteDirectory,
            onClearRemoteDirectory = viewModel::clearRemoteDirectory,
            onRecheckComputer = { state.activeConnection?.let(viewModel::connect) },
            onApproval = viewModel::respondToApproval,
            onTrustHostKey = viewModel::trustPendingHostKey,
            onRejectHostKey = viewModel::rejectPendingHostKey,
            onDismissNotice = viewModel::clearNotice,
        )
    }
}
