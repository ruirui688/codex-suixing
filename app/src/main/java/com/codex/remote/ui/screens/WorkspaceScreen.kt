// Modified for Codex Suixing, based on Codex Remote for Android v0.1.2.
package com.codex.remote.ui.screens

import android.content.Context
import android.text.method.LinkMovementMethod
import android.net.Uri
import android.provider.OpenableColumns
import android.util.Base64
import android.widget.TextView
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.Lifecycle
import com.codex.remote.isViewingSavedHistory
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.Canvas
import androidx.compose.material.icons.outlined.*
import androidx.compose.ui.unit.sp
import androidx.compose.material3.ButtonDefaults
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.foundation.layout.imePadding
import androidx.compose.ui.graphics.luminance
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.material3.VerticalDivider
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.exclude
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.ArrowForward
import androidx.compose.material.icons.automirrored.outlined.CallSplit
import androidx.compose.material.icons.automirrored.outlined.List
import androidx.compose.material.icons.automirrored.outlined.Send
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Archive
import androidx.compose.material.icons.outlined.AttachFile
import androidx.compose.material.icons.outlined.Build
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Code
import androidx.compose.material.icons.outlined.Computer
import androidx.compose.material.icons.outlined.Compress
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.Extension
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.Flag
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.Hub
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.Key
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.KeyboardArrowUp
import androidx.compose.material.icons.outlined.KeyboardHide
import androidx.compose.material.icons.outlined.Menu
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.Pause
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Psychology
import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.SmartToy
import androidx.compose.material.icons.outlined.Stop
import androidx.compose.material.icons.outlined.Terminal
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.outlined.Unarchive
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DividerDefaults
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SmallFloatingActionButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.PopupProperties
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.codex.remote.domain.AppUiState
import com.codex.remote.domain.ApprovalKind
import com.codex.remote.domain.ConnectionStatus
import com.codex.remote.domain.displayAlias
import com.codex.remote.domain.ComposerMention
import com.codex.remote.domain.ComposerMentionKind
import com.codex.remote.domain.ComposerImageAttachment
import com.codex.remote.domain.ComposerTriggerKind
import com.codex.remote.domain.FileChangeSummary
import com.codex.remote.domain.PermissionMode
import com.codex.remote.domain.RemoteProject
import com.codex.remote.domain.RemoteThreadTokenUsage
import com.codex.remote.domain.RemoteThread
import com.codex.remote.domain.ReviewTargetKind
import com.codex.remote.domain.TimelineItem
import com.codex.remote.domain.TimelineKind
import com.codex.remote.domain.ThreadGoal
import com.codex.remote.domain.ThreadGoalStatus
import com.codex.remote.domain.composerToken
import com.codex.remote.domain.findComposerTrigger
import com.codex.remote.domain.replaceComposerTrigger
import com.codex.remote.ui.theme.CodexGreen
import com.codex.remote.ui.theme.DiffGreen
import com.codex.remote.ui.theme.DiffRed
import com.codex.remote.ui.theme.MonoText
import io.noties.markwon.Markwon
import io.noties.markwon.ext.latex.JLatexMathPlugin
import io.noties.markwon.ext.strikethrough.StrikethroughPlugin
import io.noties.markwon.ext.tables.TablePlugin
import io.noties.markwon.inlineparser.MarkwonInlineParserPlugin
import kotlinx.coroutines.launch
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.withContext
import java.text.DateFormat
import java.util.Date

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WorkspaceScreen(
    state: AppUiState,
    onOpenConnections: () -> Unit,
    onNewThread: () -> Unit,
    onSelectProject: (RemoteProject) -> Unit,
    onSelectThread: (RemoteThread) -> Unit,
    onRefreshSaved: () -> Unit,
    onLoadOlderHistory: () -> Unit,
    onRenameThread: (RemoteThread, String) -> Unit,
    onArchiveThread: (RemoteThread) -> Unit,
    onLoadArchivedThreads: () -> Unit,
    onUnarchiveThread: (RemoteThread) -> Unit,
    onDeleteArchivedThread: (RemoteThread) -> Unit,
    onSetThreadPinned: (RemoteThread, Boolean) -> Unit,
    onSend: (String, List<ComposerMention>, List<ComposerImageAttachment>, Boolean) -> Unit,
    onStop: () -> Unit,
    onCompactThread: () -> Unit,
    onForkThread: () -> Unit,
    onStartReview: (ReviewTargetKind, String) -> Unit,
    onRunInit: () -> Unit,
    onLoadMcpStatus: () -> Unit,
    onReloadMcpServers: () -> Unit,
    onStartMcpLogin: (String) -> Unit,
    onMcpAuthorizationHandled: () -> Unit,
    onSubmitFeedback: (String, String) -> Unit,
    onSetGoal: (String) -> Unit,
    onSetGoalStatus: (ThreadGoalStatus) -> Unit,
    onClearGoal: () -> Unit,
    onShowStatus: () -> Unit,
    onSetModel: (String) -> Unit,
    onSetReasoningEffort: (String) -> Unit,
    onSetServiceTier: (String?) -> Unit,
    onSetCollaborationMode: (String) -> Unit,
    onSetPermissionProfile: (String?) -> Unit,
    onSetPermissionMode: (PermissionMode) -> Unit,
    onLoadRemoteDirectory: (String) -> Unit,
    onClearRemoteDirectory: () -> Unit,
    onRecheckComputer: () -> Unit,
    onApproval: (String, Map<String, List<String>>) -> Unit,
    onTrustHostKey: () -> Unit,
    onRejectHostKey: () -> Unit,
    onDismissNotice: () -> Unit,
    onToggleBackground: (Boolean) -> Unit = {},
) {
    val drawerState = androidx.compose.material3.rememberDrawerState(DrawerValue.Closed)
    val scope = rememberCoroutineScope()
    var showStatusDialog by remember(state.activeConnection?.id) { mutableStateOf(false) }
    val openStatus = {
        showStatusDialog = true
        onShowStatus()
    }
    if (showStatusDialog) {
        RemoteStatusDialog(state, onShowStatus, onToggleBackground) { showStatusDialog = false }
    }
    val uriHandler = LocalUriHandler.current
    var renameTarget by remember { mutableStateOf<RemoteThread?>(null) }
    var archiveTarget by remember { mutableStateOf<RemoteThread?>(null) }
    var showArchivedTasks by remember { mutableStateOf(false) }
    var deleteArchivedTarget by remember { mutableStateOf<RemoteThread?>(null) }
    LaunchedEffect(state.mcpAuthorizationUrl) {
        val authorizationUrl = state.mcpAuthorizationUrl ?: return@LaunchedEffect
        try {
            runCatching { uriHandler.openUri(authorizationUrl) }
        } finally {
            onMcpAuthorizationHandled()
        }
    }

    BoxWithConstraints(Modifier.fillMaxSize()) {
        val wide = maxWidth >= 704.dp
        if (wide) {
            Row(Modifier.fillMaxSize()) {
                WorkspaceSidebar(
                    onQuota = openStatus,
                    state = state,
                    modifier = Modifier.width(286.dp).fillMaxHeight(),
                    onNewThread = onNewThread,
                    onSelectProject = onSelectProject,
                    onSelectThread = onSelectThread,
                    onRenameThread = { renameTarget = it },
                    onArchiveThread = { archiveTarget = it },
                    onSetThreadPinned = onSetThreadPinned,
                    onOpenArchivedTasks = {
                        showArchivedTasks = true
                        onLoadArchivedThreads()
                    },
                    onOpenConnections = onOpenConnections,
                )
                VerticalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                WorkspaceContent(
                    state = state,
                    onRefreshSaved = onRefreshSaved,
                    onRetryThread = onSelectThread,
                    onChooseProject = onSelectProject,
                    onReply = onApproval,
                    showMenu = false,
                    onMenu = {},
                    onSend = onSend,
                    onStop = onStop,
                    onLoadOlderHistory = onLoadOlderHistory,
                    onCompactThread = onCompactThread,
                    onForkThread = onForkThread,
                    onStartReview = onStartReview,
                    onRunInit = onRunInit,
                    onLoadMcpStatus = onLoadMcpStatus,
                    onReloadMcpServers = onReloadMcpServers,
                    onStartMcpLogin = onStartMcpLogin,
                    onSubmitFeedback = onSubmitFeedback,
                    onSetGoal = onSetGoal,
                    onSetGoalStatus = onSetGoalStatus,
                    onClearGoal = onClearGoal,
                    onShowStatus = openStatus,
                    onNewThread = onNewThread,
                    onRenameCurrentThread = { state.selectedThreadId?.let { id -> state.threads.firstOrNull { it.id == id } }?.let { renameTarget = it } },
                    onArchiveCurrentThread = { state.selectedThreadId?.let { id -> state.threads.firstOrNull { it.id == id } }?.let { archiveTarget = it } },
                    onSetModel = onSetModel,
                    onSetReasoningEffort = onSetReasoningEffort,
                    onSetServiceTier = onSetServiceTier,
                    onSetCollaborationMode = onSetCollaborationMode,
                    onSetPermissionProfile = onSetPermissionProfile,
                    onSetPermissionMode = onSetPermissionMode,
                    onLoadRemoteDirectory = onLoadRemoteDirectory,
                    onClearRemoteDirectory = onClearRemoteDirectory,
                    onRecheckComputer = onRecheckComputer,
                    onOpenConnections = onOpenConnections,
                    onDismissNotice = onDismissNotice,
                    modifier = Modifier.weight(1f),
                )
            }
        } else {
            ModalNavigationDrawer(
                drawerState = drawerState,
                scrimColor = Color.Black.copy(alpha = .34f),
                drawerContent = {
                    ModalDrawerSheet(
                        modifier = Modifier.widthIn(max = 380.dp).fillMaxWidth(.88f),
                        drawerContainerColor = sidebarColor(),
                        drawerShape = RoundedCornerShape(topEnd=22.dp,bottomEnd=22.dp),
                    ) {
                        WorkspaceSidebar(
                    onQuota = openStatus,
                            state = state,
                            modifier = Modifier.fillMaxSize(),
                            onNewThread = {
                                onNewThread()
                                scope.launch { drawerState.close() }
                            },
                            onSelectProject = {
                                onSelectProject(it)
                                scope.launch { drawerState.close() }
                            },
                            onSelectThread = {
                                onSelectThread(it)
                                scope.launch { drawerState.close() }
                            },
                            onRenameThread = { renameTarget = it },
                            onArchiveThread = { archiveTarget = it },
                            onSetThreadPinned = onSetThreadPinned,
                            onOpenArchivedTasks = {
                                showArchivedTasks = true
                                onLoadArchivedThreads()
                                scope.launch { drawerState.close() }
                            },
                            onOpenConnections = {
                                scope.launch { drawerState.close() }
                                onOpenConnections()
                            },
                        )
                    }
                },
            ) {
                WorkspaceContent(
                    state = state,
                    onRefreshSaved = onRefreshSaved,
                    onRetryThread = onSelectThread,
                    onChooseProject = onSelectProject,
                    onReply = onApproval,
                    showMenu = true,
                    onMenu = { scope.launch { drawerState.open() } },
                    onSend = onSend,
                    onStop = onStop,
                    onLoadOlderHistory = onLoadOlderHistory,
                    onCompactThread = onCompactThread,
                    onForkThread = onForkThread,
                    onStartReview = onStartReview,
                    onRunInit = onRunInit,
                    onLoadMcpStatus = onLoadMcpStatus,
                    onReloadMcpServers = onReloadMcpServers,
                    onStartMcpLogin = onStartMcpLogin,
                    onSubmitFeedback = onSubmitFeedback,
                    onSetGoal = onSetGoal,
                    onSetGoalStatus = onSetGoalStatus,
                    onClearGoal = onClearGoal,
                    onShowStatus = openStatus,
                    onNewThread = onNewThread,
                    onRenameCurrentThread = { state.selectedThreadId?.let { id -> state.threads.firstOrNull { it.id == id } }?.let { renameTarget = it } },
                    onArchiveCurrentThread = { state.selectedThreadId?.let { id -> state.threads.firstOrNull { it.id == id } }?.let { archiveTarget = it } },
                    onSetModel = onSetModel,
                    onSetReasoningEffort = onSetReasoningEffort,
                    onSetServiceTier = onSetServiceTier,
                    onSetCollaborationMode = onSetCollaborationMode,
                    onSetPermissionProfile = onSetPermissionProfile,
                    onSetPermissionMode = onSetPermissionMode,
                    onLoadRemoteDirectory = onLoadRemoteDirectory,
                    onClearRemoteDirectory = onClearRemoteDirectory,
                    onRecheckComputer = onRecheckComputer,
                    onOpenConnections = onOpenConnections,
                    onDismissNotice = onDismissNotice,
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }
    }

    state.pendingApproval?.takeUnless { it.kind == ApprovalKind.USER_INPUT && it.questions.isNotEmpty() }?.let { approval ->
        ApprovalDialog(
            approval = approval,
            onDecision = onApproval,
        )
    }
    state.pendingHostKeyFingerprint?.let { fingerprint ->
        HostKeyConfirmationDialog(
            host = state.activeConnection?.let { "${it.host}:${it.port}" }.orEmpty(),
            fingerprint = fingerprint,
            onTrust = onTrustHostKey,
            onReject = onRejectHostKey,
        )
    }
    renameTarget?.let { thread ->
        RenameThreadDialog(
            thread = thread,
            onDismiss = { renameTarget = null },
            onRename = { name ->
                onRenameThread(thread, name)
                renameTarget = null
            },
        )
    }
    archiveTarget?.let { thread ->
        ArchiveThreadDialog(
            thread = thread,
            onDismiss = { archiveTarget = null },
            onArchive = {
                onArchiveThread(thread)
                archiveTarget = null
            },
        )
    }
    if (showArchivedTasks) {
        ArchivedTasksDialog(
            state = state,
            onDismiss = { showArchivedTasks = false },
            onRefresh = onLoadArchivedThreads,
            onUnarchive = onUnarchiveThread,
            onDelete = { deleteArchivedTarget = it },
        )
    }
    deleteArchivedTarget?.let { thread ->
        DeleteArchivedThreadDialog(
            thread = thread,
            onDismiss = { deleteArchivedTarget = null },
            onDelete = {
                onDeleteArchivedThread(thread)
                deleteArchivedTarget = null
            },
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun WorkspaceSidebar(
    onQuota: () -> Unit,
    state: AppUiState,
    modifier: Modifier,
    onNewThread: () -> Unit,
    onSelectProject: (RemoteProject) -> Unit,
    onSelectThread: (RemoteThread) -> Unit,
    onRenameThread: (RemoteThread) -> Unit,
    onArchiveThread: (RemoteThread) -> Unit,
    onSetThreadPinned: (RemoteThread, Boolean) -> Unit,
    onOpenArchivedTasks: () -> Unit,
    onOpenConnections: () -> Unit,
) {
    val palette = MaterialTheme.colorScheme
    val host = state.activeConnection
    val expanded = remember(host?.id) { mutableStateMapOf<String, Boolean>() }
    var search by remember(host?.id) { mutableStateOf(false) }
    var query by remember(host?.id) { mutableStateOf("") }
    var activity by remember(host?.id) { mutableStateOf(false) }
    val projects = remember(state.projects, query, activity, state.isTurnRunning, state.selectedThreadId, state.pendingApproval, state.approvalThreadId) {
        state.projects.mapNotNull { project ->
            val match = project.name.contains(query.trim(), true) || project.path.contains(query.trim(), true)
            val threads = project.threads.filter {
                (match || it.title.contains(query.trim(), true)) &&
                    (!activity || state.running(it) || (state.needsReply(it)))
            }
            project.copy(threads = threads).takeIf { threads.isNotEmpty() || (match && !activity) }
        }
    }
    val recent = remember(projects) {
        projects.flatMap { it.threads }.distinctBy { it.id }.sortedByDescending { it.updatedAt }.take(12)
    }
    val selectRow: @Composable (RemoteThread, Boolean) -> Unit = { thread, inProject ->
        ThreadSidebarRow(
            thread, inProject, state.running(thread), thread.id == state.readOnlyThreadId,
            thread.id == state.selectedThreadId, state.needsReply(thread),
            { onSelectThread(thread) }, { onRenameThread(thread) }, { onArchiveThread(thread) },
            { onSetThreadPinned(thread, it) },
        )
    }
    val focus = remember { FocusRequester() }
    val pinned = remember(projects) { projects.flatMap { it.threads }.filter { it.isPinned }.distinctBy { it.id } }
    val connected = state.connectionStatus == ConnectionStatus.CONNECTED
    Column(modifier.background(sidebarColor()).statusBarsPadding().navigationBarsPadding()) {
        Row(Modifier.fillMaxWidth().padding(start = 22.dp, end = 14.dp).height(64.dp),verticalAlignment = Alignment.CenterVertically) {
            if (search) {
                BasicTextField(query, {query=it}, Modifier.weight(1f).focusRequester(focus),
                    textStyle = MaterialTheme.typography.bodyLarge.copy(color=palette.onSurface),
                    singleLine = true, cursorBrush = SolidColor(ChatBlue),
                    decorationBox = { inner ->
                        Box(Modifier.fillMaxWidth()) {
                            if(query.isEmpty()) Text("搜索项目或聊天",color=palette.onSurfaceVariant)
                            inner()
                        }
                    })
                LaunchedEffect(Unit) {focus.requestFocus()}
                RoundAction({search=false;query=""}) { Icon(Icons.Outlined.Close,"关闭搜索") }
            } else {
                Text("Codex", Modifier.weight(1f), fontWeight=FontWeight.SemiBold,fontSize=23.sp,letterSpacing=(-.8).sp)
                RoundAction({search=true}) { Icon(Icons.Outlined.Search,"搜索聊天",Modifier.size(21.dp)) }
            }
        }
        if (!search) {
            Column(Modifier.padding(horizontal = 14.dp).fillMaxWidth().clip(RoundedCornerShape(18.dp))
                .background(palette.surfaceVariant)) {
                Row(Modifier.fillMaxWidth().clickable(onClick = onOpenConnections)
                    .padding(horizontal = 14.dp, vertical = 11.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Outlined.Computer, null, Modifier.size(22.dp))
                    Column(Modifier.weight(1f).padding(horizontal = 11.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(host?.displayAlias() ?: "远程电脑", Modifier.weight(1f, fill = false),
                                fontWeight = FontWeight.Medium, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Box(Modifier.padding(start = 7.dp).size(7.dp)
                                .background(if (connected) Online else palette.outline, CircleShape)
                                .semantics { contentDescription = if (connected) "已连接" else "未连接" })
                        }
                        ConnectionCaption(
                            label = when {
                                state.restoringSession -> "正在恢复连接"
                                !connected -> "未连接"
                                state.routeLabel() == "SSH" -> "直接连接"
                                else -> state.routeLabel()
                            },
                            latency = state.sampleLatency(state.latencyMs),
                        )
                    }
                    Icon(Icons.Outlined.UnfoldMore, "切换电脑", Modifier.size(18.dp), tint = palette.onSurfaceVariant)
                }
                if (connected) QuotaSummary(state, onQuota)
            }
            Row(Modifier.fillMaxWidth().padding(horizontal=16.dp,vertical=5.dp),
                verticalAlignment=Alignment.CenterVertically) {
                listOf("全部","活动","已归档").forEachIndexed { index, label ->
                    val selected = index == (if (activity) 1 else 0)
                    Box(Modifier.weight(1f).heightIn(min=44.dp).clip(CircleShape).clickable {
                        if (index==2) onOpenArchivedTasks() else activity = index==1
                    },contentAlignment=Alignment.Center) {
                        Text(label,Modifier.clip(CircleShape).background(if(selected) ChatBlue.copy(alpha=.10f)
                            else Color.Transparent).padding(horizontal=16.dp,vertical=6.dp),
                            color=if(selected) ChatBlue else palette.onSurfaceVariant,fontSize=14.sp,
                            fontWeight=if(selected) FontWeight.Medium else FontWeight.Normal)
                    }
                }
            }
        }
        HorizontalDivider(Modifier.padding(horizontal=20.dp), color=palette.outlineVariant)
        LazyColumn(Modifier.weight(1f).fillMaxWidth(),contentPadding=PaddingValues(horizontal=12.dp,vertical=4.dp)) {
            if (!search && !activity && pinned.isNotEmpty()) {
                item { SidebarHeading("置顶") }
                items(pinned,key={"pin-"+it.id}) {selectRow(it,false)}
            }
            item {
                SidebarHeading(when { search -> "搜索结果"; activity -> "活动"; else -> "项目" })
                if (projects.isEmpty()) Text(when {
                    query.isNotBlank() -> "没有匹配的项目或聊天"
                    activity -> "目前没有进行中的聊天"
                    !connected -> "连接电脑后查看项目"
                    else -> "这台电脑暂无项目"
                },Modifier.padding(12.dp),color=palette.onSurfaceVariant)
            }
            projects.forEach { project ->
                val open = query.isNotBlank() || activity || (expanded[project.id] ?: (project.path == state.selectedProjectPath))
                item(key = "folder-" + project.id) {
                    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).combinedClickable(
                        onClick = { expanded[project.id] = !open },
                        onLongClickLabel = "在项目中新建聊天",
                        onLongClick = {onSelectProject(project);onNewThread()}
                    ).heightIn(min=47.dp).padding(start=10.dp,end=6.dp,top=6.dp,bottom=6.dp),
                        verticalAlignment=Alignment.CenterVertically) {
                        val active = project.path == state.selectedProjectPath
                        Icon(if(open) Icons.Outlined.FolderOpen else Icons.Outlined.Folder, null,
                            Modifier.size(20.dp),tint=if(active) ChatBlue else palette.onSurfaceVariant)
                        Text(project.name,Modifier.weight(1f).padding(horizontal=10.dp),maxLines=2,
                            overflow=TextOverflow.Ellipsis,fontSize=14.sp,lineHeight=20.sp,
                            fontWeight=if(active) FontWeight.Medium else FontWeight.Normal)
                        if (open) {
                            IconButton(onClick={onSelectProject(project);onNewThread()},modifier=Modifier.size(32.dp)) {
                                Icon(Icons.Outlined.Add,"在项目中新建聊天",Modifier.size(18.dp),tint=palette.onSurfaceVariant)
                            }
                        }
                        Icon(if(open) Icons.Outlined.ExpandMore else Icons.Outlined.ChevronRight,
                            if(open) "收起" else "展开",Modifier.size(17.dp),tint=palette.onSurfaceVariant)
                    }
                }
                if (open) items(project.threads, key = { "thread-" + project.id + it.id }) { selectRow(it, true) }
            }
            if (recent.isNotEmpty() && !search && !activity) {
                item { SidebarHeading("最近") }
                items(recent, key = { "recent-" + it.id }) { selectRow(it, false) }
            }
        }
        Row(Modifier.fillMaxWidth().padding(start=18.dp,end=15.dp,top=9.dp,bottom=10.dp),
            verticalAlignment=Alignment.CenterVertically) {
            androidx.compose.material3.Button(onClick=onNewThread, enabled=connected && state.projects.isNotEmpty(),
                modifier=Modifier.heightIn(min=45.dp),colors=ButtonDefaults.buttonColors(containerColor=ChatBlue,contentColor=Color.White)) {
                Icon(Icons.Outlined.Create,null,Modifier.size(22.dp))
                Spacer(Modifier.width(9.dp))
                Text("新聊天",fontSize=15.sp,fontWeight=FontWeight.Medium)
            }
            Spacer(Modifier.weight(1f))
            RoundAction(onOpenConnections) {Icon(Icons.Outlined.Settings,"管理电脑",Modifier.size(21.dp))}
        }
    }
}

private fun AppUiState.needsReply(thread: RemoteThread) =
    pendingApproval != null && thread.id == (approvalThreadId ?: selectedThreadId)

private fun AppUiState.running(thread: RemoteThread) =
    if (selectedThreadId == thread.id) isTurnRunning else thread.status.equals("active", true) || thread.status.isTimelineItemRunning()

@Composable
private fun sidebarColor() = MaterialTheme.colorScheme.background

@Composable
private fun SidebarHeading(label: String) {
    Text(label,Modifier.padding(start=11.dp,top=13.dp,bottom=4.dp),fontSize=13.sp,fontWeight=FontWeight.Medium,color=MaterialTheme.colorScheme.onSurfaceVariant)
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ThreadSidebarRow(
    thread: RemoteThread, inProject: Boolean, running: Boolean, readOnly: Boolean, selected: Boolean, waiting: Boolean,
    onSelect: () -> Unit, onRename: () -> Unit, onArchive: () -> Unit, onSetPinned: (Boolean) -> Unit,
) {
    var menu by remember { mutableStateOf(false) }
    val palette = MaterialTheme.colorScheme
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(11.dp))
        .background(if (selected && inProject) ChatBlue.copy(alpha = .09f) else Color.Transparent)
        .combinedClickable(onClick = onSelect, onLongClick = if (readOnly) null else ({ menu = true }), onLongClickLabel = "聊天操作")
        .heightIn(min = 43.dp).padding(start = if (inProject) 40.dp else 11.dp, end = 10.dp),
        verticalAlignment = Alignment.CenterVertically) {
        if(!inProject) {
            Icon(Icons.Outlined.ChatBubbleOutline,null,Modifier.size(21.dp))
            Spacer(Modifier.width(14.dp))
        }
        Text(thread.title, Modifier.weight(1f).padding(end = 8.dp), fontSize = 14.sp,
            color = if(selected && inProject) ChatBlue else palette.onSurface.copy(alpha=.84f), maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (thread.isPinned) Icon(Icons.Outlined.PushPin, "置顶", Modifier.size(15.dp))
        when {
            waiting -> Text("需要回复", Modifier.background(Color(0x221288FF), CircleShape).padding(horizontal = 8.dp, vertical = 3.dp),
                color = Color(0xFF1389ED), style = MaterialTheme.typography.bodySmall)
            readOnly -> Text("只读", color = palette.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
            running -> CircularProgressIndicator(Modifier.size(14.dp), strokeWidth = 1.7.dp,
                color = palette.onSurfaceVariant, trackColor = palette.onSurface.copy(alpha = .12f))
            else -> Unit
        }
        ThreadActionsMenu(menu, { menu = false }, { menu = false; onRename() }, { menu = false; onArchive() },
            isPinned = thread.isPinned, onSetPinned = { menu = false; onSetPinned(it) })
    }
}

@Composable
private fun ThreadActionsMenu(
    expanded: Boolean,
    onDismiss: () -> Unit,
    onRename: () -> Unit,
    onArchive: () -> Unit,
    onCompact: (() -> Unit)? = null,
    compactEnabled: Boolean = true,
    onFork: (() -> Unit)? = null,
    onReview: (() -> Unit)? = null,
    isPinned: Boolean? = null,
    onSetPinned: (Boolean) -> Unit = {},
) {
    DropdownMenu(expanded = expanded, onDismissRequest = onDismiss) {
        DropdownMenuItem(
            text = { Text("重命名") },
            leadingIcon = { Icon(Icons.Outlined.Edit, contentDescription = null) },
            onClick = onRename,
        )
        onCompact?.let { compact ->
            DropdownMenuItem(
                text = { Text("压缩上下文") },
                leadingIcon = { Icon(Icons.Outlined.Compress, contentDescription = null) },
                enabled = compactEnabled,
                onClick = compact,
            )
        }
        onFork?.let { fork ->
            DropdownMenuItem(
                text = { Text("分支对话") },
                leadingIcon = { Icon(Icons.AutoMirrored.Outlined.CallSplit, contentDescription = null) },
                onClick = fork,
            )
        }
        onReview?.let { review ->
            DropdownMenuItem(
                text = { Text("审查改动") },
                leadingIcon = { Icon(Icons.Outlined.Code, contentDescription = null) },
                onClick = review,
            )
        }
        if (isPinned != null) {
            DropdownMenuItem(
                text = { Text(if (isPinned) "取消置顶" else "置顶") },
                leadingIcon = { Icon(Icons.Outlined.PushPin, contentDescription = null) },
                onClick = { onSetPinned(!isPinned) },
            )
        }
        DropdownMenuItem(
            text = { Text("归档") },
            leadingIcon = { Icon(Icons.Outlined.Archive, contentDescription = null) },
            onClick = onArchive,
        )
    }
}

@Composable
internal fun SidebarAction(icon: ImageVector, label: String, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).clickable(onClick=onClick)
        .heightIn(min=54.dp).padding(horizontal=11.dp),verticalAlignment=Alignment.CenterVertically) {
        Icon(icon,null,Modifier.size(25.dp))
        Spacer(Modifier.width(15.dp))
        Text(label,fontSize=17.sp,fontWeight=FontWeight.Medium,maxLines=1,overflow=TextOverflow.Ellipsis)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun WorkspaceContent(
    onRefreshSaved: () -> Unit,
    onRetryThread: (RemoteThread) -> Unit,
    onChooseProject: (RemoteProject) -> Unit,
    onReply: (String, Map<String, List<String>>) -> Unit,
    state: AppUiState,
    showMenu: Boolean,
    onMenu: () -> Unit,
    onSend: (String, List<ComposerMention>, List<ComposerImageAttachment>, Boolean) -> Unit,
    onStop: () -> Unit,
    onLoadOlderHistory: () -> Unit,
    onCompactThread: () -> Unit,
    onForkThread: () -> Unit,
    onStartReview: (ReviewTargetKind, String) -> Unit,
    onRunInit: () -> Unit,
    onLoadMcpStatus: () -> Unit,
    onReloadMcpServers: () -> Unit,
    onStartMcpLogin: (String) -> Unit,
    onSubmitFeedback: (String, String) -> Unit,
    onSetGoal: (String) -> Unit,
    onSetGoalStatus: (ThreadGoalStatus) -> Unit,
    onClearGoal: () -> Unit,
    onShowStatus: () -> Unit,
    onNewThread: () -> Unit,
    onRenameCurrentThread: () -> Unit,
    onArchiveCurrentThread: () -> Unit,
    onSetModel: (String) -> Unit,
    onSetReasoningEffort: (String) -> Unit,
    onSetServiceTier: (String?) -> Unit,
    onSetCollaborationMode: (String) -> Unit,
    onSetPermissionProfile: (String?) -> Unit,
    onSetPermissionMode: (PermissionMode) -> Unit,
    onLoadRemoteDirectory: (String) -> Unit,
    onClearRemoteDirectory: () -> Unit,
    onRecheckComputer: () -> Unit,
    onOpenConnections: () -> Unit,
    onDismissNotice: () -> Unit,
    modifier: Modifier,
) {
    val snackbarHostState = remember { SnackbarHostState() }
    var showGoalEditor by remember(state.selectedThreadId) { mutableStateOf(false) }
    var pendingGoalObjective by remember(state.selectedThreadId) { mutableStateOf<String?>(null) }
    var showReviewDialog by remember(state.selectedThreadId) { mutableStateOf(false) }
    var showMcpDialog by remember { mutableStateOf(false) }

    var showFeedbackDialog by remember(state.activeConnection?.id, state.remoteAccount) { mutableStateOf(false) }
    val conversationKey = state.selectedThreadId ?: "project:${state.selectedProjectPath.orEmpty()}"
    val drafts = com.codex.remote.ui.LocalHostDrafts.current
    val draft = remember(drafts, state.activeConnection?.id, conversationKey) {
        drafts?.get(conversationKey) ?: com.codex.remote.ui.HostDrafts.Entry()
    }
    val conversationListState = remember(conversationKey) { LazyListState() }
    var followLatest by remember(conversationKey) { mutableStateOf(true) }
    var hasPositionedConversation by remember(conversationKey) { mutableStateOf(false) }
    val currentThread = state.threads.firstOrNull { it.id == state.selectedThreadId }
    val canCompose = state.connectionStatus == ConnectionStatus.CONNECTED &&
        state.remoteAccount?.canRunCodex == true &&
        state.models.isNotEmpty() &&
        (state.selectedProjectPath?.isNotBlank() == true || state.selectedThreadId != null)
    var noticeDetail by remember(state.activeConnection?.id) { mutableStateOf<String?>(null) }
    val configNotice = state.notice?.let(::configWarningSummary)
    LaunchedEffect(state.notice) {
        state.notice?.let {
            if (configNotice == null) {
                snackbarHostState.showSnackbar(it)
                onDismissNotice()
            }
        }
    }
    noticeDetail?.let { detail ->
        AlertDialog(onDismissRequest={noticeDetail=null}, title={ Text("电脑配置提醒") },
            text={
                androidx.compose.foundation.text.selection.SelectionContainer {
                    Column(Modifier.verticalScroll(rememberScrollState())) {
                        Text(configWarningDetail(detail).substringBefore("\n\n原始提示"),
                            style=MaterialTheme.typography.bodyMedium)
                        var expanded by remember(detail) { mutableStateOf(false) }
                        TextButton(onClick={expanded=!expanded}) {Text(if (expanded) "收起原文" else "查看原文",color=ChatBlue)}
                        if (expanded) Text(detail,style=MaterialTheme.typography.bodySmall)
                    }
                }
            },confirmButton={TextButton(onClick={noticeDetail=null}) {Text("知道了")}})
    }
    LaunchedEffect(state.threadGoal?.objective, state.isGoalLoading, state.goalError) {
        val pending = pendingGoalObjective ?: return@LaunchedEffect
        if (!state.isGoalLoading && state.goalError == null && state.threadGoal?.objective == pending) {
            showGoalEditor = false
            pendingGoalObjective = null
        }
    }
    Scaffold(
        modifier = modifier,
        contentWindowInsets = WindowInsets.safeDrawing,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            Column {
                Row(Modifier.fillMaxWidth().statusBarsPadding().height(60.dp).padding(horizontal=14.dp),
                    verticalAlignment=Alignment.CenterVertically) {
                    if(showMenu) RoundAction(onMenu) {MenuGlyph("打开会话")}
                    else RoundAction(onNewThread) {Icon(Icons.Outlined.Create,"新聊天")}
                    Column(Modifier.weight(1f).padding(horizontal=8.dp),horizontalAlignment=Alignment.CenterHorizontally) {
                        if(currentThread==null || state.isViewingSavedHistory()) {
                            Text(currentThread?.title ?: "远程", fontSize=17.sp,fontWeight=FontWeight.SemiBold,
                                maxLines=1,overflow=TextOverflow.Ellipsis)
                        } else {
                            ThreadHeaderOverflow(
                                modifier=Modifier.widthIn(max=500.dp),
                                title=currentThread.title, onRename=onRenameCurrentThread, onCompact=onCompactThread,
                                compactEnabled=!state.isTurnRunning, onFork=onForkThread,
                                onReview={showReviewDialog=true}, onArchive=onArchiveCurrentThread)
                        }
                        if(state.connectionStatus==ConnectionStatus.CONNECTED) {
                            ConnectionCaption(
                                label = listOfNotNull(state.activeConnection?.displayAlias(),
                                    state.routeLabel().takeUnless { it == "SSH" && state.latencyMs != null }).joinToString(" · "),
                                latency = state.sampleLatency(state.latencyMs),
                                onlineDot = true,
                                modifier = Modifier.clip(CircleShape)
                                    .clickable(onClickLabel = "查看连接状态", onClick = onShowStatus)
                                    .padding(horizontal = 6.dp, vertical = 2.dp),
                            )
                        }
                    }
                    RoundAction(onOpenConnections) {
                        Box(Modifier.semantics { contentDescription = "切换电脑" }) { RemoteGlyph(21.dp) }
                    }
                }
                if (configNotice != null && state.connectionStatus == ConnectionStatus.CONNECTED) {
                    Surface(Modifier.padding(horizontal=14.dp,vertical=4.dp),shape=RoundedCornerShape(15.dp),
                        color=MaterialTheme.colorScheme.surfaceVariant) {
                        Row(Modifier.fillMaxWidth().padding(start=13.dp),verticalAlignment=Alignment.CenterVertically) {
                            Box(Modifier.size(6.dp).background(Color(0xffdb8e26),CircleShape))
                            Text(configNotice,Modifier.weight(1f).padding(horizontal=9.dp),fontSize=13.sp)
                            TextButton(onClick={noticeDetail=state.notice; onDismissNotice()}) {
                                Text("详情",color=ChatBlue,fontSize=13.sp)
                            }
                            IconButton(onClick=onDismissNotice,modifier=Modifier.size(38.dp)) {
                                Icon(Icons.Outlined.Close,"关闭提醒",Modifier.size(16.dp),tint=MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
            }
        },
    ) { padding ->
        val keepVisible = state.restoringSession && state.remoteAccount?.canRunCodex == true &&
            state.models.isNotEmpty() && state.timeline.isNotEmpty()
        when (if (keepVisible) ConnectionStatus.CONNECTED else state.connectionStatus) {
            ConnectionStatus.CONNECTING -> ConnectionState(
                icon = null,
                title = if (state.restoringSession) "正在恢复连接" else "正在连接电脑",
                detail = state.connectionMessage,
                loading = true,
                modifier = Modifier.fillMaxSize().padding(padding),
            )
            ConnectionStatus.ERROR -> ConnectionState(
                icon = Icons.Outlined.ErrorOutline,
                title = if (state.restoringSession) "正在恢复连接" else "连接失败",
                retry = if (state.restoringSession) null else onRecheckComputer,
                detail = if (state.restoringSession) state.activeConnection?.displayAlias().orEmpty() else state.connectionMessage,
                loading = state.restoringSession,
                action = onOpenConnections,
                modifier = Modifier.fillMaxSize().padding(padding),
            )
            ConnectionStatus.CONNECTED -> when {
                state.remoteAccount?.canRunCodex != true -> RemoteAuthenticationState(
                    onRecheck = onRecheckComputer,
                    modifier = Modifier.fillMaxSize().padding(padding),
                )
                state.models.isEmpty() -> ConnectionState(
                    icon = Icons.Outlined.ErrorOutline,
                    title = "没有可用模型",
                    detail = "远端 app-server 没有返回可用模型。请检查远端 Codex 版本和模型提供方配置。",
                    loading = false,
                    modifier = Modifier.fillMaxSize().padding(padding),
                )
                else -> Column(Modifier.fillMaxSize().padding(padding)) {
                    var panel by remember(conversationKey, state.pendingApproval, state.isBusy) {
                        mutableStateOf<ComposerPanel?>(null)
                    }
                    Box(Modifier.fillMaxWidth().weight(1f)) {
                        if (state.selectedThreadId == null && state.timeline.isEmpty() && !state.isBusy) {
                            NewChat(state, onChooseProject, onOpenConnections, onRetryThread, Modifier.fillMaxSize())
                        } else Conversation(
                            state = state,
                            listState = conversationListState,
                            followLatest = followLatest,
                            onFollowLatestChange = { followLatest = it },
                            hasPositionedConversation = hasPositionedConversation,
                            onConversationPositioned = { hasPositionedConversation = true },
                            modifier = Modifier.fillMaxSize(),
                            onLoadOlderHistory = onLoadOlderHistory,
                        )
                        panel?.let {
                            ComposerPanelOverlay(it,state,{ panel=it },onSetModel,onSetReasoningEffort,
                                onSetServiceTier,onSetPermissionMode,onSetPermissionProfile)
                        }
                    }
                    val question = state.pendingApproval?.takeIf {
                        it.kind == ApprovalKind.USER_INPUT && it.questions.isNotEmpty() &&
                            (state.approvalThreadId == null || state.approvalThreadId == state.selectedThreadId)
                    }
                    if (state.restoringSession) {
                        Row(Modifier.fillMaxWidth().padding(horizontal=20.dp,vertical=18.dp),
                            verticalAlignment=Alignment.CenterVertically) {
                            CircularProgressIndicator(Modifier.size(15.dp),strokeWidth=1.7.dp,color=ChatBlue)
                            Text("正在重新连接 " + state.activeConnection?.displayAlias().orEmpty(),
                                Modifier.weight(1f).padding(horizontal=10.dp),style=MaterialTheme.typography.bodyMedium)
                            Text("第 ${state.reconnectAttempt} 次",color=MaterialTheme.colorScheme.onSurfaceVariant,
                                style=MaterialTheme.typography.bodySmall)
                        }
                    } else if (question != null) {
                        QuestionCard(question, onReply)
                    } else if (state.isViewingSavedHistory()) {
                        val lifecycle = LocalLifecycleOwner.current.lifecycle
                        LaunchedEffect(lifecycle, state.selectedThreadId) {
                            lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
                                while (true) {
                                    kotlinx.coroutines.delay(8000L)
                                    onRefreshSaved()
                                }
                            }
                        }
                        SavedHistoryBar(state,onRefreshSaved,
                            currentThread?.let { thread -> { onRetryThread(thread) } },onNewThread)
                    } else if (canCompose && !state.isBusy) {
                        androidx.compose.runtime.key(draft) {
                            Composer(
                                draft = draft,
                                state = state,
                                onSend = onSend,
                                onStop = onStop,
                                onCompactThread = onCompactThread,
                                onForkThread = onForkThread,
                                onOpenReview = {
                                    if (state.selectedThreadId == null) {
                                        onStartReview(ReviewTargetKind.UNCOMMITTED_CHANGES, "")
                                    } else {
                                        showReviewDialog = true
                                    }
                                },
                                onRunInit = onRunInit,
                                onOpenMcpStatus = {
                                    showMcpDialog = true
                                    onLoadMcpStatus()
                                },
                                onOpenFeedback = { showFeedbackDialog = true },
                                onEditGoal = { showGoalEditor = true },
                                onSetGoalStatus = onSetGoalStatus,
                                onClearGoal = onClearGoal,
                                onShowStatus = onShowStatus,
                                onNewThread = onNewThread,
                                onRenameCurrentThread = onRenameCurrentThread,
                                onArchiveCurrentThread = onArchiveCurrentThread,
                                onSetServiceTier = onSetServiceTier,
                                onSetCollaborationMode = onSetCollaborationMode,
                                onLoadRemoteDirectory = onLoadRemoteDirectory,
                                onClearRemoteDirectory = onClearRemoteDirectory,
                                panel = panel,
                                onPanel = { panel=it },
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    }
                }
            }
            ConnectionStatus.DISCONNECTED -> ConnectionState(
                icon = Icons.Outlined.Computer,
                title = "已断开",
                detail = state.activeConnection?.displayAlias().orEmpty(),
                loading = false,
                action = onOpenConnections,
                modifier = Modifier.fillMaxSize().padding(padding),
            )
        }
    }
    if (showGoalEditor) {
        GoalEditorDialog(
            initialObjective = state.threadGoal?.objective.orEmpty(),
            isSaving = state.isGoalLoading,
            error = state.goalError,
            onDismiss = {
                showGoalEditor = false
                pendingGoalObjective = null
            },
            onSave = { objective ->
                pendingGoalObjective = objective.trim()
                onSetGoal(objective)
            },
        )
    }
    if (showReviewDialog) {
        ReviewDialog(
            onDismiss = { showReviewDialog = false },
            onStart = { kind, value ->
                showReviewDialog = false
                onStartReview(kind, value)
            },
        )
    }
    if (showMcpDialog) {
        McpStatusDialog(
            state = state,
            onDismiss = { showMcpDialog = false },
            onRefresh = onReloadMcpServers,
            onLogin = onStartMcpLogin,
        )
    }

    if (showFeedbackDialog) {
        FeedbackDialog(
            isSubmitting = state.isFeedbackSubmitting,
            error = state.feedbackError,
            onDismiss = { showFeedbackDialog = false },
            onSubmit = { classification, reason ->
                showFeedbackDialog = false
                onSubmitFeedback(classification, reason)
            },
        )
    }
}

@Composable
private fun ThreadHeaderOverflow(
    modifier: Modifier,
    title: String,
    onRename: () -> Unit,
    onCompact: () -> Unit,
    compactEnabled: Boolean,
    onFork: () -> Unit,
    onReview: () -> Unit,
    onArchive: () -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    Box(modifier) {
        Row(Modifier.clickable { expanded = true }.padding(horizontal = 2.dp).heightIn(min = 27.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Text(title, Modifier.weight(1f, fill = false), fontSize=16.sp, fontWeight=FontWeight.Medium,
                maxLines = 1, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.width(4.dp))
            Icon(Icons.Outlined.ExpandMore, "聊天操作", Modifier.size(17.dp))
        }
        ThreadActionsMenu(
            expanded = expanded,
            onDismiss = { expanded = false },
            onRename = {
                expanded = false
                onRename()
            },
            onCompact = {
                expanded = false
                onCompact()
            },
            compactEnabled = compactEnabled,
            onFork = {
                expanded = false
                onFork()
            },
            onReview = {
                expanded = false
                onReview()
            },
            onArchive = {
                expanded = false
                onArchive()
            },
        )
    }
}

@Composable
private fun NewChat(
    state: AppUiState, choose: (RemoteProject) -> Unit, computers: () -> Unit,
    resume: (RemoteThread) -> Unit, modifier: Modifier,
) {
    val project = state.projects.firstOrNull { it.path == state.selectedProjectPath }
    var selecting by remember { mutableStateOf(false) }
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    Column(modifier.verticalScroll(rememberScrollState()).padding(horizontal = 28.dp, vertical = 28.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
        RemoteGlyph(49.dp)
        Spacer(Modifier.height(18.dp))
        Text("接下来做什么？", fontSize = 27.sp, fontWeight = FontWeight.SemiBold, lineHeight = 38.sp)
        Box {
            Row(Modifier.clip(CircleShape).clickable { selecting = true }.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Outlined.FolderOpen, null, Modifier.size(20.dp), tint = muted)
                Spacer(Modifier.width(7.dp))
                Text(project?.name ?: "选择项目", color = muted, modifier=Modifier.weight(1f,fill=false),maxLines=1,overflow=TextOverflow.Ellipsis)
                Icon(Icons.Outlined.ExpandMore, "选择项目", Modifier.size(18.dp), tint = muted)
            }
            DropdownMenu(expanded = selecting, onDismissRequest = { selecting = false }) {
                state.projects.forEach { p ->
                    DropdownMenuItem(text = { Column {
                        Text(p.name)
                        Text(p.path, style = MaterialTheme.typography.bodySmall, color = muted)
                    } }, onClick = { selecting = false; choose(p) })
                }
                DropdownMenuItem(text = { Text("切换电脑") }, onClick = { selecting = false; computers() })
            }
        }
        if (project == null && state.projects.isEmpty()) {
            Text("在电脑端打开项目并开始一次聊天后，再重新连接。", style = MaterialTheme.typography.bodyMedium, color = muted)
        } else if (project != null && project.threads.isNotEmpty()) {
            Column(Modifier.widthIn(max = 430.dp).fillMaxWidth().padding(top = 36.dp)) {
                Text("继续聊天", style = MaterialTheme.typography.bodyMedium, color = muted, modifier = Modifier.padding(8.dp))
                project.threads.sortedByDescending { it.updatedAt }.take(3).forEach { t ->
                    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable { resume(t) }.padding(8.dp).heightIn(min = 30.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Outlined.History, null, Modifier.size(17.dp), tint = muted)
                        Spacer(Modifier.width(10.dp))
                        Text(t.title, Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis, fontSize = 15.sp)
                        Icon(Icons.Outlined.NorthWest, null, Modifier.size(16.dp), tint = muted)
                    }
                }
            }
        }
    }
}

internal data class TimelinePresentationItem(
    val item: TimelineItem,
    val sourceItemIds: List<String>,
    val turnDiff: String? = null,
)

private data class HistoryScrollAnchor(val itemId: String, val itemOffset: Int)

internal fun groupConsecutiveCommands(
    timeline: List<TimelineItem>,
    turnDiffs: Map<String, String> = emptyMap(),
): List<TimelinePresentationItem> = buildList {
    // Show each aggregate once, on the final file card of that turn. Shell edits
    // can have a server diff but no fileChange item, so project a UI-only card.
    val lastEdits = mutableMapOf<String, String>()
    val lastRows = mutableMapOf<String, String>()
    if (turnDiffs.isNotEmpty()) for (row in timeline) {
        val turn = row.turnId ?: continue
        if (turn !in turnDiffs) continue
        lastRows[turn] = row.id
        if (row.kind == TimelineKind.FILE_CHANGE) lastEdits[turn] = row.id
    }
    fun addAggregateIfNeeded(row: TimelineItem) {
        val turn = row.turnId ?: return
        if (turn in lastEdits || lastRows[turn] != row.id) return
        val card = TimelineItem("turn-diff:$turn", TimelineKind.FILE_CHANGE, title = "本轮更改", turnId = turn)
        add(TimelinePresentationItem(card, listOf(row.id), turnDiffs[turn]))
    }
    var index = 0
    while (index < timeline.size) {
        val item = timeline[index]
        if (item.kind != TimelineKind.COMMAND) {
            val turn = item.turnId
            val diff = if (turn != null && lastEdits[turn] == item.id) turnDiffs[turn] else null
            add(TimelinePresentationItem(item, listOf(item.id), diff))
            addAggregateIfNeeded(item)
            index++
            continue
        }
        var end = index + 1
        while (end < timeline.size && timeline[end].kind == TimelineKind.COMMAND && timeline[end].turnId == item.turnId) end++
        val commands = timeline.subList(index, end)
        if (commands.size == 1) {
            add(TimelinePresentationItem(item, listOf(item.id)))
        } else {
            val status = when {
                commands.any { it.status.isTimelineItemRunning() } -> "inProgress"
                commands.any { it.status.equals("failed", ignoreCase = true) } -> "failed"
                else -> "completed"
            }
            val body = commands.mapIndexed { commandIndex, command ->
                buildString {
                    append(commandIndex + 1)
                    append(". ")
                    append(command.title.ifBlank { "Command" })
                    if (command.body.isNotBlank()) {
                        append('\n')
                        append(command.body.trimEnd())
                    }
                }
            }.joinToString("\n\n")
            add(
                TimelinePresentationItem(
                    item = TimelineItem(
                        id = "command-group:${commands.first().id}",
                        kind = TimelineKind.COMMAND,
                        title = "运行了多个命令",
                        body = body,
                        status = status,
                    ),
                    sourceItemIds = commands.map(TimelineItem::id),
                ),
            )
        }
        addAggregateIfNeeded(commands.last())
        index = end
    }
}

@Composable
private fun Conversation(
    state: AppUiState,
    listState: LazyListState,
    followLatest: Boolean,
    onFollowLatestChange: (Boolean) -> Unit,
    hasPositionedConversation: Boolean,
    onConversationPositioned: () -> Unit,
    modifier: Modifier,
    onLoadOlderHistory: () -> Unit,
) {
    val conversationKey = state.selectedThreadId ?: "project:${state.selectedProjectPath.orEmpty()}"
    val scrollScope = rememberCoroutineScope()
    val presentationTimeline = remember(state.timeline, state.turnDiffs) {
        groupConsecutiveCommands(state.timeline, state.turnDiffs)
    }
    var pendingHistoryAnchor by remember(conversationKey) { mutableStateOf<HistoryScrollAnchor?>(null) }
    var programmaticScroll by remember(conversationKey) { mutableStateOf(false) }
    val historyHeaderVisible = state.hasOlderHistory ||
        state.isOlderHistoryLoading ||
        state.olderHistoryError != null

    fun visibleHistoryAnchor(): HistoryScrollAnchor? {
        val firstTimelineItem = listState.layoutInfo.visibleItemsInfo.firstOrNull { item ->
            item.key != HISTORY_CONTROL_KEY &&
                item.key != WORKING_ITEM_KEY &&
                item.key != BOTTOM_SENTINEL_KEY
        } ?: return null
        val itemId = firstTimelineItem.key as? String ?: return null
        val sourceItemId = presentationTimeline
            .firstOrNull { it.item.id == itemId }
            ?.sourceItemIds
            ?.lastOrNull()
            ?: itemId
        return HistoryScrollAnchor(sourceItemId, firstTimelineItem.offset)
    }

    if (state.timeline.isEmpty()) {
        val project = state.projects.firstOrNull { it.path == state.selectedProjectPath }
        Box(modifier, contentAlignment = Alignment.Center) {
            Column(
                modifier = Modifier.widthIn(max = 560.dp).padding(28.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                if (state.isBusy) {
                    CircularProgressIndicator(Modifier.size(26.dp), strokeWidth = 2.dp)
                } else {
                    Icon(
                        Icons.Outlined.Psychology,
                        contentDescription = null,
                        modifier = Modifier.size(30.dp),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Spacer(Modifier.height(12.dp))
                Text(
                    when {
                        state.isBusy -> "正在加载最近消息"
                        state.isViewingSavedHistory() -> if (state.refreshingSaved) "正在同步记录" else "暂未读到已保存的消息"
                        else -> project?.name ?: "暂无历史对话"
                    }, style = MaterialTheme.typography.titleMedium,
                )
                Spacer(Modifier.height(5.dp))
                Text(
                    if (state.isViewingSavedHistory()) "等待电脑保存对话后自动刷新" else project?.path ?: state.connectionMessage,
                    style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (state.hasOlderHistory && !state.isBusy) {
                    Spacer(Modifier.height(10.dp))
                    TextButton(onClick = onLoadOlderHistory) {
                        Icon(Icons.Outlined.KeyboardArrowUp, contentDescription = null)
                        Spacer(Modifier.width(6.dp))
                        Text("加载更早消息")
                    }
                }
            }
        }
        return
    }

    val requestOlderHistory = {
        if (state.hasOlderHistory && !state.isOlderHistoryLoading && pendingHistoryAnchor == null) {
            pendingHistoryAnchor = visibleHistoryAnchor()
            onLoadOlderHistory()
        }
    }

    LaunchedEffect(
        conversationKey,
        presentationTimeline.firstOrNull()?.item?.id,
        presentationTimeline.lastOrNull()?.item?.id,
        hasPositionedConversation,
    ) {
        if (hasPositionedConversation || presentationTimeline.isEmpty()) return@LaunchedEffect
        val leadingItems = if (historyHeaderVisible) 1 else 0
        val workingItems = if (state.isTurnRunning && presentationTimeline.lastOrNull()?.item?.kind != TimelineKind.AGENT) 1 else 0
        programmaticScroll = true
        try {
            listState.scrollToAbsoluteBottom(leadingItems + presentationTimeline.size + workingItems)
            onFollowLatestChange(true)
            onConversationPositioned()
        } finally {
            programmaticScroll = false
        }
    }
    LaunchedEffect(listState, conversationKey, hasPositionedConversation) {
        if (!hasPositionedConversation) return@LaunchedEffect
        snapshotFlow {
            listState.isScrollInProgress to listState.canScrollForward
        }.distinctUntilChanged().collect { (isScrolling, canScrollForward) ->
            if (!programmaticScroll && isScrolling) onFollowLatestChange(!canScrollForward)
        }
    }
    LaunchedEffect(listState, conversationKey, hasPositionedConversation, followLatest) {
        if (!hasPositionedConversation || !followLatest) return@LaunchedEffect
        snapshotFlow {
            Triple(
                listState.canScrollForward,
                listState.isScrollInProgress,
                listState.layoutInfo.totalItemsCount,
            )
        }.distinctUntilChanged().collect { (canScrollForward, isScrolling, totalItemsCount) ->
            if (!canScrollForward || isScrolling || programmaticScroll || totalItemsCount == 0) {
                return@collect
            }
            // Markwon's AndroidView can grow after the LazyColumn's first positioning pass.
            withFrameNanos { }
            if (!listState.canScrollForward || listState.isScrollInProgress || programmaticScroll) {
                return@collect
            }
            programmaticScroll = true
            try {
                listState.scrollToAbsoluteBottom(totalItemsCount - 1)
            } finally {
                programmaticScroll = false
            }
        }
    }
    LaunchedEffect(
        listState,
        state.selectedThreadId,
        state.hasOlderHistory,
        state.isOlderHistoryLoading,
        pendingHistoryAnchor,
    ) {
        if (!state.hasOlderHistory || state.isOlderHistoryLoading || pendingHistoryAnchor != null) {
            return@LaunchedEffect
        }
        snapshotFlow { listState.firstVisibleItemIndex to listState.isScrollInProgress }
            .distinctUntilChanged()
            .collect { (firstVisibleIndex, isScrolling) ->
                if (isScrolling && firstVisibleIndex <= HISTORY_PREFETCH_INDEX) requestOlderHistory()
            }
    }
    LaunchedEffect(
        listState,
        state.selectedThreadId,
        state.isOlderHistoryLoading,
        pendingHistoryAnchor != null,
        presentationTimeline.firstOrNull()?.item?.id,
    ) {
        if (!state.isOlderHistoryLoading || pendingHistoryAnchor == null) return@LaunchedEffect
        snapshotFlow {
            listState.layoutInfo.visibleItemsInfo.firstOrNull { item ->
                item.key != HISTORY_CONTROL_KEY &&
                    item.key != WORKING_ITEM_KEY &&
                    item.key != BOTTOM_SENTINEL_KEY
            }?.let { item -> item.key to item.offset }
        }.distinctUntilChanged().collect {
            visibleHistoryAnchor()?.let { anchor -> pendingHistoryAnchor = anchor }
        }
    }
    LaunchedEffect(
        state.selectedThreadId,
        state.isOlderHistoryLoading,
        state.olderHistoryError,
        presentationTimeline.firstOrNull()?.item?.id,
    ) {
        val anchor = pendingHistoryAnchor ?: return@LaunchedEffect
        if (state.isOlderHistoryLoading) return@LaunchedEffect
        val timelineIndex = presentationTimeline.indexOfFirst { anchor.itemId in it.sourceItemIds }
        if (timelineIndex >= 0) {
            val leadingItems = if (historyHeaderVisible) 1 else 0
            programmaticScroll = true
            try {
                listState.scrollToItem(timelineIndex + leadingItems)
                withFrameNanos { }
                listState.scrollBy(-anchor.itemOffset.toFloat())
            } finally {
                programmaticScroll = false
            }
        }
        pendingHistoryAnchor = null
    }
    LaunchedEffect(
        state.selectedThreadId,
        presentationTimeline.size,
        presentationTimeline.lastOrNull()?.item?.body?.length,
        state.isTurnRunning,
        historyHeaderVisible,
        pendingHistoryAnchor,
        followLatest,
        hasPositionedConversation,
    ) {
        if (!hasPositionedConversation || presentationTimeline.isEmpty() || !followLatest ||
            state.isOlderHistoryLoading || pendingHistoryAnchor != null
        ) {
            return@LaunchedEffect
        }
        val leadingItems = if (historyHeaderVisible) 1 else 0
        val workingItems = if (state.isTurnRunning && presentationTimeline.lastOrNull()?.item?.kind != TimelineKind.AGENT) 1 else 0
        programmaticScroll = true
        try {
            listState.scrollToAbsoluteBottom(leadingItems + presentationTimeline.size + workingItems)
        } finally {
            programmaticScroll = false
        }
    }

    Box(modifier) {
        LazyColumn(
            modifier = Modifier.fillMaxSize().testTag("conversation-list"),
            state = listState,
            contentPadding = PaddingValues(horizontal = 18.dp, vertical = 26.dp),
            verticalArrangement = Arrangement.spacedBy(22.dp),
        ) {
        if (historyHeaderVisible) {
            item(key = HISTORY_CONTROL_KEY) {
                Box(
                    modifier = Modifier.fillMaxWidth().height(48.dp).testTag("history-control"),
                    contentAlignment = Alignment.Center,
                ) {
                    when {
                        state.isOlderHistoryLoading -> CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.dp,
                        )
                        state.olderHistoryError != null && state.hasOlderHistory -> TextButton(onClick = requestOlderHistory) {
                            Icon(Icons.Outlined.Refresh, contentDescription = null)
                            Spacer(Modifier.width(6.dp))
                            Text("重试加载更早消息", maxLines = 1)
                        }
                        state.olderHistoryError != null -> Text(
                            "无法继续加载更早消息",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error,
                        )
                        state.hasOlderHistory -> TextButton(onClick = requestOlderHistory) {
                            Icon(Icons.Outlined.KeyboardArrowUp, contentDescription = null)
                            Spacer(Modifier.width(6.dp))
                            Text("加载更早消息")
                        }
                    }
                }
            }
        }
            items(presentationTimeline, key = { it.item.id }) { presentation ->
                Box(
                    Modifier.fillMaxWidth().testTag("timeline-item-${presentation.item.id}"),
                    contentAlignment = Alignment.TopCenter,
                ) {
                    androidx.compose.runtime.key(state.activeConnection?.id, state.selectedThreadId, state.connectionStatus) {
                        val item = presentation.item
                        Column(Modifier.widthIn(max = 820.dp).fillMaxWidth()) {
                            if (item.kind != TimelineKind.USER || item.body.isNotBlank() || item.attachments.isEmpty()) {
                                TimelineRow(item, Modifier.fillMaxWidth(), presentation.sourceItemIds.size, presentation.turnDiff)
                            }
                            item.attachments.forEachIndexed { index, attachment ->
                                ChatAttachment(attachment, "${item.id}-$index",
                                    Modifier.fillMaxWidth().padding(start = if (item.kind == TimelineKind.USER) 40.dp else 0.dp),
                                    label = if (item.kind == TimelineKind.USER) "图片" else "工具返回的图片")
                            }
                        }
                    }
                }
            }
            if (state.isTurnRunning && presentationTimeline.lastOrNull()?.item?.kind != TimelineKind.AGENT) {
                item(key = WORKING_ITEM_KEY) {
                    Row(
                        modifier = Modifier.fillMaxWidth().widthIn(max = 820.dp).padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        CircularProgressIndicator(Modifier.size(15.dp), strokeWidth = 2.dp)
                        Spacer(Modifier.width(9.dp))
                        Text("执行中", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
            item(key = BOTTOM_SENTINEL_KEY) {
                Spacer(Modifier.fillMaxWidth().height(1.dp).testTag("conversation-bottom"))
            }
        }
        if (!followLatest) {
            SmallFloatingActionButton(
                onClick = {
                    scrollScope.launch {
                        val lastIndex = listState.layoutInfo.totalItemsCount - 1
                        if (lastIndex >= 0) {
                            programmaticScroll = true
                            try {
                                listState.scrollToAbsoluteBottom(lastIndex, animate = true)
                                onFollowLatestChange(true)
                            } finally {
                                programmaticScroll = false
                            }
                        }
                    }
                },
                modifier = Modifier.align(Alignment.BottomEnd).padding(end=14.dp, bottom = 8.dp)
                    .testTag("conversation-bottom-button"),
                shape = CircleShape,
                containerColor = MaterialTheme.colorScheme.surface,
                contentColor = MaterialTheme.colorScheme.onSurface,
            ) {
                Icon(Icons.Outlined.KeyboardArrowDown, contentDescription = "回到最新消息")
            }
        }
    }
}

private const val HISTORY_CONTROL_KEY = "history-control"
private const val WORKING_ITEM_KEY = "working"
private const val BOTTOM_SENTINEL_KEY = "bottom-sentinel"
private const val HISTORY_PREFETCH_INDEX = 2

private suspend fun LazyListState.scrollToAbsoluteBottom(lastIndex: Int, animate: Boolean = false) {
    if (lastIndex < 0) return
    if (animate) animateScrollToItem(lastIndex) else scrollToItem(lastIndex)
    var attempts = 0
    var settledFrames = 0
    while (attempts++ < MAX_BOTTOM_SCROLL_STEPS) {
        withFrameNanos { }
        if (!canScrollForward) {
            settledFrames++
            if (settledFrames >= BOTTOM_LAYOUT_SETTLE_FRAMES) return
            continue
        }
        settledFrames = 0
        val layout = layoutInfo
        val viewportHeight = (layout.viewportEndOffset - layout.viewportStartOffset).coerceAtLeast(1)
        scrollBy(viewportHeight.toFloat())
    }
}

private const val MAX_BOTTOM_SCROLL_STEPS = 1_000
private const val BOTTOM_LAYOUT_SETTLE_FRAMES = 8

@Composable
private fun TimelineRow(item: TimelineItem, modifier: Modifier, count: Int, turnDiff: String?) {
    when (item.kind) {
        TimelineKind.USER -> Row(modifier, horizontalArrangement = Arrangement.End) {
            Surface(
                modifier = Modifier.padding(start = 40.dp).widthIn(max = 560.dp),
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = .053f),
                shape = RoundedCornerShape(20.dp),
            ) {
                Column(Modifier.padding(horizontal = 14.dp, vertical = 11.dp)) {
                    SelectionContainer { Text(item.body, style = MaterialTheme.typography.bodyLarge) }
                    if (item.isGoal) {
                        Spacer(Modifier.height(7.dp))
                        Row(
                            modifier = Modifier.testTag("timeline-goal-${item.id}"),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                Icons.Outlined.Flag,
                                contentDescription = null,
                                modifier = Modifier.size(14.dp),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Spacer(Modifier.width(5.dp))
                            Text(
                                "作为目标发送",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        }
        TimelineKind.AGENT -> Column(modifier) {
            MarkdownBody(item.body, Modifier.testTag("timeline-agent-${item.id}"))
        }
        TimelineKind.REASONING -> ExpandableTool(
            modifier,
            Icons.Outlined.SmartToy,
            item.title.ifBlank { "Reasoning" },
            item.body,
            item.status,
            expansionKey = item.id,
            autoCollapseOnComplete = true,
        )
        TimelineKind.PLAN -> ExpandableTool(
            modifier,
            Icons.AutoMirrored.Outlined.List,
            item.title.ifBlank { "Plan" },
            item.body,
            item.status,
            expansionKey = item.id,
            autoCollapseOnComplete = true,
        )
        TimelineKind.COMMAND -> ExpandableTool(
            modifier, Icons.Outlined.Terminal,
            if (item.status.isTimelineItemRunning()) "正在运行 $count 条命令" else "已运行 $count 条命令",
            if (count > 1) item.body else listOf(item.title, item.body).filter { it.isNotBlank() }.joinToString("\n"), item.status,
            expansionKey = item.id, mono = true, autoCollapseOnComplete = true,
        )
        TimelineKind.FILE_CHANGE -> FileChangesTool(item, modifier, turnDiff)
        TimelineKind.TOOL -> if (item.attachment != null) {
            ChatAttachment(item.attachment, item.id, modifier)
        } else ExpandableTool(
            modifier, Icons.Outlined.Build, item.title.ifBlank { "Tool" }, item.body, item.status,
            expansionKey = item.id, mono = true, autoCollapseOnComplete = true,
        )
        TimelineKind.REVIEW -> ExpandableTool(
            modifier, Icons.Outlined.Code, item.title.ifBlank { "代码审查" }, item.body, item.status,
            expansionKey = item.id, autoCollapseOnComplete = true,
        )
        TimelineKind.COMPACTION -> Row(
            modifier = modifier.padding(vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            HorizontalDivider(Modifier.weight(1f))
            Icon(
                Icons.Outlined.Compress,
                contentDescription = null,
                modifier = Modifier.padding(horizontal = 8.dp).size(16.dp),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                item.title.ifBlank { "Context compacted" },
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            HorizontalDivider(Modifier.weight(1f).padding(start = 8.dp))
        }
        TimelineKind.ERROR -> ExpandableTool(
            modifier, Icons.Outlined.ErrorOutline, item.title.ifBlank { "Error" }, item.body, item.status,
            expansionKey = item.id,
        )
    }
}

@Composable
private fun FileChangesTool(item: TimelineItem, modifier: Modifier, turnDiff: String?) {
    var expanded by remember(item.id) { mutableStateOf(item.status.isTimelineItemRunning()) }
    val canSwitch = turnDiff != null && item.fileChanges.isNotEmpty() && item.fileChanges.singleOrNull()?.diff != turnDiff
    var showAggregate by remember(item.id, canSwitch) { mutableStateOf(false) }
    val aggregate = turnDiff?.takeIf { item.fileChanges.isEmpty() || showAggregate }
    LaunchedEffect(item.id, item.status) {
        expanded = item.status.isTimelineItemRunning()
    }
    val counts = remember(aggregate, item.fileChanges) {
        aggregate?.let(::diffLineCounts) ?: item.fileChanges.fold(0 to 0) { total, change ->
            val changeCounts = diffLineCounts(change.diff)
            total.first + changeCounts.first to total.second + changeCounts.second
        }
    }
    val title = if (aggregate != null) "本轮更改" else when (item.fileChanges.size) {
        0 -> item.title.ifBlank { "文件更改" }
        1 -> item.fileChanges.first().path
        else -> "已编辑 ${item.fileChanges.size} 个文件"
    }
    Surface(
        modifier = modifier.animateContentSize().testTag("file-changes-${item.id}"),
        shape = RoundedCornerShape(6.dp),
        color = MaterialTheme.colorScheme.surfaceVariant,
    ) {
        Column {
            Row(
                modifier = Modifier.fillMaxWidth().clickable { expanded = !expanded }
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Outlined.Code, contentDescription = null, modifier = Modifier.size(17.dp))
                Spacer(Modifier.width(9.dp))
                Text(
                    title,
                    modifier = Modifier.weight(1f),
                    style = MaterialTheme.typography.labelLarge,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (counts.first > 0) {
                    Text("+${counts.first}", style = MaterialTheme.typography.labelMedium, color = CodexGreen)
                    Spacer(Modifier.width(6.dp))
                }
                if (counts.second > 0) {
                    Text("-${counts.second}", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.error)
                    Spacer(Modifier.width(7.dp))
                }
                Icon(
                    if (expanded) Icons.Outlined.ExpandMore else Icons.Outlined.ChevronRight,
                    contentDescription = if (expanded) "收起文件修改" else "展开文件修改",
                    modifier = Modifier.size(18.dp),
                )
            }
            if (expanded) {
                HorizontalDivider()
                if (canSwitch) {
                    TextButton(onClick = { showAggregate = !showAggregate }) {
                        Text(if (showAggregate) "查看这次修改" else "查看本轮汇总")
                    }
                }
                if (aggregate != null) {
                    DiffBody(aggregate)
                } else if (item.fileChanges.isEmpty()) {
                    Text(
                        item.body.ifBlank { "暂无文件明细" },
                        modifier = Modifier.fillMaxWidth().padding(12.dp),
                        style = MonoText,
                    )
                } else {
                    item.fileChanges.forEachIndexed { index, change ->
                        FileChangeBlock(change)
                        if (index != item.fileChanges.lastIndex) HorizontalDivider()
                    }
                }
            }
        }
    }
}

@Composable
private fun FileChangeBlock(change: FileChangeSummary) {
    val counts = diffLineCounts(change.diff)
    Column(Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(Icons.Outlined.Description, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(8.dp))
            Text(
                change.path,
                modifier = Modifier.weight(1f),
                style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Surface(
                shape = RoundedCornerShape(4.dp),
                color = MaterialTheme.colorScheme.surface,
            ) {
                Text(
                    change.kind.displayFileChangeKind(),
                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (counts.first > 0 || counts.second > 0) {
                Spacer(Modifier.width(8.dp))
                Text(
                    "+${counts.first}  -${counts.second}",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        if (change.diff.isNotBlank()) DiffBody(change.diff)
    }
}

@Composable
private fun DiffBody(diff: String) {
    Column(
        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())
            .background(MaterialTheme.colorScheme.surface),
    ) {
        diff.lineSequence().forEach { line ->
            val background = when {
                line.startsWith("+") && !line.startsWith("+++") -> DiffGreen.copy(alpha = 0.55f)
                line.startsWith("-") && !line.startsWith("---") -> DiffRed.copy(alpha = 0.55f)
                else -> Color.Transparent
            }
            Text(
                line.ifEmpty { " " },
                modifier = Modifier.widthIn(min = 680.dp).background(background)
                    .padding(horizontal = 12.dp, vertical = 1.dp),
                style = MonoText,
                color = MaterialTheme.colorScheme.onSurface,
                softWrap = false,
            )
        }
    }
}

internal fun diffLineCounts(diff: String): Pair<Int, Int> {
    var additions = 0
    var deletions = 0
    diff.lineSequence().forEach { line ->
        when {
            line.startsWith("+") && !line.startsWith("+++") -> additions++
            line.startsWith("-") && !line.startsWith("---") -> deletions++
        }
    }
    return additions to deletions
}

private fun String.displayFileChangeKind(): String = when (lowercase()) {
    "add", "added", "create", "created" -> "Added"
    "delete", "deleted", "remove", "removed" -> "Deleted"
    "rename", "renamed", "move", "moved" -> "Renamed"
    else -> "Modified"
}

@Composable
private fun ExpandableTool(
    modifier: Modifier,
    icon: ImageVector,
    title: String,
    body: String,
    status: String,
    expansionKey: String,
    mono: Boolean = false,
    autoCollapseOnComplete: Boolean = false,
) {
    var expanded by remember(expansionKey) {
        mutableStateOf(autoCollapseOnComplete && status.isTimelineItemRunning())
    }
    LaunchedEffect(expansionKey, status, autoCollapseOnComplete) {
        if (autoCollapseOnComplete) expanded = status.isTimelineItemRunning()
    }
    val muted = MaterialTheme.colorScheme.onSurface.copy(alpha = .55f)
    Surface(
        modifier = modifier.animateContentSize().testTag("timeline-tool-$expansionKey"),
        shape = RoundedCornerShape(12.dp),
        color = if (expanded) MaterialTheme.colorScheme.surfaceVariant else Color.Transparent,
    ) {
        Column {
            Row(
                modifier = Modifier.fillMaxWidth().clickable { expanded = !expanded }
                    .padding(horizontal = if (expanded) 12.dp else 0.dp, vertical = 7.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(icon, null, Modifier.size(17.dp), tint = muted)
                Spacer(Modifier.width(9.dp))
                Text(title, modifier = Modifier.weight(1f, fill = false), style = MaterialTheme.typography.bodyMedium, color = muted,
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (status.equals("failed", true)) Text("  失败", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                Spacer(Modifier.width(5.dp))
                Icon(if (expanded) Icons.Outlined.ExpandMore else Icons.Outlined.ChevronRight,
                    if (expanded) "收起" else "展开", Modifier.size(16.dp), tint = muted)
            }
            if (expanded && body.isNotBlank()) {
                HorizontalDivider()
                SelectionContainer {
                    Text(
                        body,
                        modifier = Modifier.fillMaxWidth().padding(12.dp)
                            .testTag("timeline-tool-body-$expansionKey"),
                        style = if (mono) MonoText else MaterialTheme.typography.bodyMedium,
                    )
                }
            }
        }
    }
}

internal fun String.isTimelineItemRunning(): Boolean =
    equals("inProgress", ignoreCase = true) ||
        equals("in_progress", ignoreCase = true) ||
        equals("running", ignoreCase = true) ||
        equals("started", ignoreCase = true)

@Composable
private fun MarkdownBody(text: String, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val latexTextSize = with(density) { 15.sp.toPx() }
    val markwon = remember(context, latexTextSize) {
        Markwon.builder(context)
            .usePlugin(MarkwonInlineParserPlugin.create())
            .usePlugin(JLatexMathPlugin.create(latexTextSize) { builder -> builder.inlinesEnabled(true) })
            .usePlugin(StrikethroughPlugin.create())
            .usePlugin(TablePlugin.create(context))
            .build()
    }
    RichMarkdown(markwon,remember(text) { normalizeLatexMarkdown(text) },modifier)
}

internal fun normalizeLatexMarkdown(markdown: String): String {
    if ('$' !in markdown) return markdown
    val output = StringBuilder(markdown.length + 16)
    var index = 0
    var fenceCharacter: Char? = null
    var fenceLength = 0
    var inlineBackticks = 0
    while (index < markdown.length) {
        val character = markdown[index]
        if (character == '`' || character == '~') {
            var runEnd = index + 1
            while (runEnd < markdown.length && markdown[runEnd] == character) runEnd++
            val runLength = runEnd - index
            if (fenceCharacter != null) {
                if (character == fenceCharacter && runLength >= fenceLength) {
                    fenceCharacter = null
                    fenceLength = 0
                }
            } else if (inlineBackticks == 0 && runLength >= 3) {
                fenceCharacter = character
                fenceLength = runLength
            } else if (character == '`') {
                inlineBackticks = when {
                    inlineBackticks == 0 -> runLength
                    inlineBackticks == runLength -> 0
                    else -> inlineBackticks
                }
            }
            output.append(markdown, index, runEnd)
            index = runEnd
            continue
        }
        if (fenceCharacter != null || inlineBackticks > 0 || character != '$' || markdown.isEscapedAt(index)) {
            output.append(character)
            index++
            continue
        }
        if (markdown.startsWith("$$", index)) {
            output.append("$$")
            index += 2
            continue
        }
        if (markdown.getOrNull(index + 1)?.isWhitespace() != false) {
            output.append(character)
            index++
            continue
        }
        var closing = index + 1
        while (closing < markdown.length && markdown[closing] != '\n') {
            if (markdown[closing] == '$' && !markdown.isEscapedAt(closing) &&
                markdown.getOrNull(closing - 1)?.isWhitespace() == false &&
                markdown.getOrNull(closing + 1) != '$'
            ) {
                break
            }
            closing++
        }
        if (closing < markdown.length && markdown[closing] == '$') {
            output.append("$$")
            output.append(markdown, index + 1, closing)
            output.append("$$")
            index = closing + 1
        } else {
            output.append(character)
            index++
        }
    }
    return output.toString()
}

private fun String.isEscapedAt(index: Int): Boolean {
    var slashes = 0
    var cursor = index - 1
    while (cursor >= 0 && this[cursor] == '\\') {
        slashes++
        cursor--
    }
    return slashes % 2 == 1
}

@Composable
private fun Composer(
    draft: com.codex.remote.ui.HostDrafts.Entry,
    state: AppUiState,
    onSend: (String, List<ComposerMention>, List<ComposerImageAttachment>, Boolean) -> Unit,
    onStop: () -> Unit,
    onCompactThread: () -> Unit,
    onForkThread: () -> Unit,
    onOpenReview: () -> Unit,
    onRunInit: () -> Unit,
    onOpenMcpStatus: () -> Unit,
    onOpenFeedback: () -> Unit,
    onEditGoal: () -> Unit,
    onSetGoalStatus: (ThreadGoalStatus) -> Unit,
    onClearGoal: () -> Unit,
    onShowStatus: () -> Unit,
    onNewThread: () -> Unit,
    onRenameCurrentThread: () -> Unit,
    onArchiveCurrentThread: () -> Unit,
    onSetServiceTier: (String?) -> Unit,
    onSetCollaborationMode: (String) -> Unit,
    onLoadRemoteDirectory: (String) -> Unit,
    onClearRemoteDirectory: () -> Unit,
    panel: ComposerPanel?,
    onPanel: (ComposerPanel?) -> Unit,
    modifier: Modifier = Modifier,
) {
    var text by draft.text
    var selectedMentions by draft.mentions
    var attachments by draft.attachments
    var attachmentError by remember(state.selectedThreadId) { mutableStateOf<String?>(null) }
    var mentionKindFilter by remember(state.selectedThreadId) { mutableStateOf<ComposerMentionKind?>(null) }
    var addMenuOpen by remember(state.selectedThreadId) { mutableStateOf(false) }
    var showRemotePathPicker by remember(state.selectedThreadId) { mutableStateOf(false) }
    var goalModeActive by draft.goal
    val context = LocalContext.current
    val composerScope = rememberCoroutineScope()
    val imagePicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        uri ?: return@rememberLauncherForActivityResult
        composerScope.launch {
            val result = withContext(Dispatchers.IO) { runCatching { readComposerImageAttachment(context, uri) } }
            result.onSuccess { attachment ->
                attachments = (attachments + attachment).takeLast(MAX_COMPOSER_IMAGES)
                attachmentError = null
            }.onFailure { error ->
                attachmentError = error.message ?: "Unable to attach image"
            }
        }
    }
    val keyboardController = LocalSoftwareKeyboardController.current
    val density = LocalDensity.current
    val isKeyboardVisible = WindowInsets.ime.getBottom(density) > 0
    val composerMenuProperties = remember { PopupProperties(focusable = false) }
    val selectedModel = state.models.firstOrNull { it.id == state.selectedModel }
    val selectedServiceTier = selectedModel?.serviceTiers?.firstOrNull { it.id == state.selectedServiceTier }
    val supportsImages = selectedModel?.inputModalities?.any { it.equals("image", true) } == true
    val selectedThread = state.threads.firstOrNull { it.id == state.selectedThreadId }
    val cwd = selectedThread?.cwd?.takeIf(String::isNotBlank) ?: state.selectedProjectPath.orEmpty()
    val addMenuSkills = state.skills.filter { it.enabled && (it.cwds.isEmpty() || cwd in it.cwds) }
    val addMenuPlugins = state.plugins.filter { it.enabled }
    val planModeAvailable = state.collaborationModes.any { it.mode == "plan" }
    val trigger = findComposerTrigger(text.text, text.selection.start)
    val inlineGoalObjective = extractGoalSlashObjective(text.text)?.takeIf(String::isNotBlank)
    val allSlashCommands = (
        desktopSlashCommands(hasThread = state.selectedThreadId != null) +
            selectedModel?.serviceTiers.orEmpty().map { tier ->
                SlashCommand(
                    name = tier.id.lowercase(),
                    description = tier.description.ifBlank { "Use ${tier.name} service tier" },
                    icon = Icons.Outlined.SmartToy,
                    action = SlashCommandAction.SERVICE_TIER,
                    value = tier.id,
                )
            }
        ).distinctBy { it.name }
    val slashCommands = allSlashCommands.filter { command ->
        trigger?.kind == ComposerTriggerKind.SLASH_COMMAND &&
            (trigger.query.isBlank() || command.name.contains(trigger.query, ignoreCase = true) ||
                command.description.contains(trigger.query, ignoreCase = true))
    }
    val mentionOptions = if (trigger?.kind == ComposerTriggerKind.MENTION) {
        val query = trigger.query.trim()
        buildList {
            if (mentionKindFilter != ComposerMentionKind.PLUGIN) {
                state.skills.asSequence()
                    .filter { it.enabled && (it.cwds.isEmpty() || cwd in it.cwds) }
                    .filter {
                        query.isEmpty() || it.name.contains(query, true) ||
                            it.displayName.contains(query, true) || it.description.contains(query, true)
                    }
                    .forEach { skill ->
                        add(
                            ComposerMentionOption(
                                kind = ComposerMentionKind.SKILL,
                                title = skill.displayName,
                                name = skill.name,
                                description = skill.description,
                                path = skill.path,
                                token = skill.composerToken(),
                            ),
                        )
                    }
            }
            if (mentionKindFilter != ComposerMentionKind.SKILL) {
                state.plugins.asSequence()
                    .filter { it.enabled }
                    .filter {
                        query.isEmpty() || it.name.contains(query, true) ||
                            it.displayName.contains(query, true) || it.description.contains(query, true)
                    }
                    .forEach { plugin ->
                        add(
                            ComposerMentionOption(
                                kind = ComposerMentionKind.PLUGIN,
                                title = plugin.displayName,
                                name = plugin.displayName,
                                description = plugin.description.ifBlank { plugin.marketplace },
                                path = plugin.mentionPath,
                                token = plugin.composerToken(),
                            ),
                        )
                    }
            }
        }
    } else {
        emptyList()
    }

    fun replaceTrigger(replacement: String) {
        val activeTrigger = trigger ?: return
        val update = replaceComposerTrigger(text.text, activeTrigger, replacement)
        text = TextFieldValue(update.text, TextRange(update.cursor))
    }

    fun insertAtCursor(value: String) {
        val start = minOf(text.selection.start, text.selection.end).coerceIn(0, text.text.length)
        val end = maxOf(text.selection.start, text.selection.end).coerceIn(start, text.text.length)
        val updated = text.text.replaceRange(start, end, value)
        text = TextFieldValue(updated, TextRange(start + value.length))
    }

    fun insertMention(option: ComposerMentionOption) {
        insertAtCursor("${option.token} ")
        selectedMentions = (selectedMentions + ComposerMention(
            kind = option.kind,
            name = option.name,
            path = option.path,
            token = option.token,
        )).distinctBy { "${it.kind}:${it.path}" }
    }

    fun activateGoalMode() {
        goalModeActive = true
        if (state.selectedCollaborationMode == "plan") onSetCollaborationMode("default")
    }

    fun executeSlashCommand(command: SlashCommand) {
        when (command.action) {
            SlashCommandAction.MODEL -> {
                replaceTrigger("")
                onPanel(ComposerPanel.MODEL)
            }
            SlashCommandAction.REASONING -> {
                replaceTrigger("")
                onPanel(ComposerPanel.EFFORT)
            }
            SlashCommandAction.SERVICE_TIER -> {
                replaceTrigger("")
                onSetServiceTier(command.value.takeUnless { it == state.selectedServiceTier })
            }
            SlashCommandAction.PLAN_MODE -> {
                replaceTrigger("")
                goalModeActive = false
                onSetCollaborationMode("plan")
            }
            SlashCommandAction.PERMISSIONS -> {
                replaceTrigger("")
                onPanel(ComposerPanel.PERMISSIONS)
            }
            SlashCommandAction.SKILLS -> {
                replaceTrigger("\$")
                mentionKindFilter = ComposerMentionKind.SKILL
            }
            SlashCommandAction.PLUGINS -> {
                replaceTrigger("\$")
                mentionKindFilter = ComposerMentionKind.PLUGIN
            }
            SlashCommandAction.RENAME -> {
                replaceTrigger("")
                onRenameCurrentThread()
            }
            SlashCommandAction.ARCHIVE -> {
                replaceTrigger("")
                onArchiveCurrentThread()
            }
            SlashCommandAction.COMPACT -> {
                replaceTrigger("")
                onCompactThread()
            }
            SlashCommandAction.FORK -> {
                replaceTrigger("")
                onForkThread()
            }
            SlashCommandAction.REVIEW -> {
                replaceTrigger("")
                onOpenReview()
            }
            SlashCommandAction.INIT -> {
                replaceTrigger("")
                onRunInit()
            }
            SlashCommandAction.MCP -> {
                replaceTrigger("")
                onOpenMcpStatus()
            }
            SlashCommandAction.FEEDBACK -> {
                replaceTrigger("")
                onOpenFeedback()
            }
            SlashCommandAction.GOAL -> {
                replaceTrigger("")
                activateGoalMode()
            }
            SlashCommandAction.NEW_TASK -> {
                replaceTrigger("")
                onNewThread()
            }
            SlashCommandAction.STATUS -> {
                replaceTrigger("")
                onShowStatus()
            }
        }
    }

    Surface(modifier = modifier, color = MaterialTheme.colorScheme.background) {
        Column(
            Modifier.fillMaxWidth().windowInsetsPadding(WindowInsets.navigationBars.exclude(WindowInsets.ime)),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            if (trigger != null) {
                ComposerSuggestionPopup(
                    triggerKind = trigger.kind,
                    slashCommands = slashCommands,
                    mentionOptions = mentionOptions,
                    loading = state.isComposerCatalogLoading,
                    error = state.composerCatalogError,
                    mentionKindFilter = mentionKindFilter,
                    onSlashCommand = ::executeSlashCommand,
                    onMention = { option ->
                        replaceTrigger("${option.token} ")
                        selectedMentions = (selectedMentions + ComposerMention(
                            kind = option.kind,
                            name = option.name,
                            path = option.path,
                            token = option.token,
                        )).distinctBy { "${it.kind}:${it.path}" }
                        mentionKindFilter = null
                    },
                )
            }
            state.threadGoal?.let { goal ->
                GoalBar(
                    goal = goal,
                    loading = state.isGoalLoading,
                    onEdit = onEditGoal,
                    onSetStatus = onSetGoalStatus,
                    onClear = onClearGoal,
                )
            }
            Surface(
                modifier = Modifier.widthIn(max = 860.dp).fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
                shape = RoundedCornerShape(28.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                shadowElevation = 1.dp,
            ) {
                Column(Modifier.padding(horizontal = 10.dp, vertical = 8.dp)) {
                    if (attachments.isNotEmpty()) {
                        Row(
                            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())
                                .padding(bottom = 7.dp),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            attachments.forEach { attachment ->
                                Surface(
                                    shape = RoundedCornerShape(5.dp),
                                    color = MaterialTheme.colorScheme.surfaceVariant,
                                ) {
                                    Row(
                                        modifier = Modifier.height(30.dp).padding(start = 8.dp, end = 2.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Icon(Icons.Outlined.Image, contentDescription = null, modifier = Modifier.size(15.dp))
                                        Spacer(Modifier.width(5.dp))
                                        Text(
                                            attachment.displayName,
                                            modifier = Modifier.widthIn(max = 140.dp),
                                            style = MaterialTheme.typography.labelMedium,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        IconButton(
                                            onClick = { attachments = attachments.filterNot { it.id == attachment.id } },
                                            modifier = Modifier.size(28.dp),
                                        ) {
                                            Icon(Icons.Outlined.Close, contentDescription = "Remove image", modifier = Modifier.size(15.dp))
                                        }
                                    }
                                }
                            }
                        }
                    }
                    attachmentError?.let { error ->
                        Text(
                            error,
                            modifier = Modifier.padding(bottom = 5.dp),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                    BasicTextField(
                        value = text,
                        onValueChange = { updated ->
                            onPanel(null)
                            val previousTrigger = findComposerTrigger(text.text, text.selection.start)
                            val nextTrigger = findComposerTrigger(updated.text, updated.selection.start)
                            text = updated
                            selectedMentions = selectedMentions.filter { updated.text.contains(it.token) }
                            if (nextTrigger?.kind != ComposerTriggerKind.MENTION ||
                                previousTrigger?.kind != ComposerTriggerKind.MENTION
                            ) {
                                mentionKindFilter = null
                            }
                        },
                        modifier = Modifier.fillMaxWidth().heightIn(min = 44.dp).padding(horizontal = 6.dp, vertical = 6.dp).testTag("composer-input"),
                        textStyle = MaterialTheme.typography.bodyLarge.copy(color = MaterialTheme.colorScheme.onSurface),
                        cursorBrush = SolidColor(MaterialTheme.colorScheme.onSurface),
                        minLines = 1,
                        maxLines = 7,
                        enabled = true,
                        decorationBox = { innerTextField ->
                            Box(Modifier.fillMaxWidth()) {
                                if (text.text.isEmpty()) {
                                    Text(
                                        if (goalModeActive) {
                                            "描述你的目标，最好包含可衡量的结果"
                                        } else {
                                            "和 Codex 一起工作"
                                        },
                                        style = MaterialTheme.typography.bodyLarge,
                                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = .42f),
                                    )
                                }
                                innerTextField()
                            }
                        },
                    )
                    BoxWithConstraints(Modifier.fillMaxWidth()) {
                        val hasDraft = text.text.isNotBlank() || attachments.isNotEmpty()
                        val compact = maxWidth < 292.dp || goalModeActive || (state.isTurnRunning && hasDraft) ||
                            LocalDensity.current.fontScale > 1.18f
                        val colors = MaterialTheme.colorScheme
                        val full = permissionModeFor(state.selectedPermissionProfile,state.approvalPolicy,
                            state.approvalsReviewer) == PermissionMode.FULL_ACCESS
                        val tint = if(full) fullAccessColor() else colors.onSurface
                        Row(Modifier.fillMaxWidth().heightIn(min=38.dp),verticalAlignment=Alignment.CenterVertically) {
                            ComposerAddMenu(
                                modifier = Modifier.testTag("composer-add"),
                                expanded = addMenuOpen,
                                properties = composerMenuProperties,
                                skills = addMenuSkills.map { skill ->
                                    ComposerMentionOption(
                                        kind = ComposerMentionKind.SKILL,
                                        title = skill.displayName,
                                        name = skill.name,
                                        description = skill.description,
                                        path = skill.path,
                                        token = skill.composerToken(),
                                    )
                                },
                                plugins = addMenuPlugins.map { plugin ->
                                    ComposerMentionOption(
                                        kind = ComposerMentionKind.PLUGIN,
                                        title = plugin.displayName,
                                        name = plugin.displayName,
                                        description = plugin.description.ifBlank { plugin.marketplace },
                                        path = plugin.mentionPath,
                                        token = plugin.composerToken(),
                                    )
                                },
                                canBrowseRemoteFiles = cwd.isNotBlank(),
                                canAttachImage = supportsImages && attachments.size < MAX_COMPOSER_IMAGES,
                                planModeAvailable = planModeAvailable,
                                onOpen = { onPanel(null); addMenuOpen = true },
                                onDismiss = { addMenuOpen = false },
                                onBrowseRemoteFiles = {
                                    addMenuOpen = false
                                    showRemotePathPicker = true
                                    onLoadRemoteDirectory(cwd)
                                },
                                onAttachImage = {
                                    addMenuOpen = false
                                    imagePicker.launch("image/*")
                                },
                                onOpenGoal = {
                                    addMenuOpen = false
                                    activateGoalMode()
                                },
                                onPlanMode = {
                                    addMenuOpen = false
                                    goalModeActive = false
                                    onSetCollaborationMode("plan")
                                },
                                onMention = { option ->
                                    addMenuOpen = false
                                    insertMention(option)
                                },
                            )
                            Surface(onClick = {
                                onPanel(if(panel==ComposerPanel.PERMISSIONS) null else ComposerPanel.PERMISSIONS)
                            },modifier=Modifier.testTag("composer-permissions"),shape=CircleShape,
                                color=if(full) tint.copy(alpha=.08f) else colors.surfaceVariant) {
                                Box(Modifier.heightIn(min=32.dp).padding(horizontal=9.dp),
                                    contentAlignment=Alignment.Center) {
                                    if(compact) Icon(Icons.Outlined.Tune,permissionModeLabel(state),Modifier.size(17.dp),tint=tint)
                                    else Text(permissionModeLabel(state),Modifier.widthIn(max=64.dp),fontSize=13.sp,
                                        color=tint,maxLines=1,overflow=TextOverflow.Ellipsis)
                                }
                            }
                            if (goalModeActive) GoalModeIndicator(onClear = { goalModeActive=false },
                                modifier=Modifier.testTag("composer-goal-marker"))
                            if (isKeyboardVisible && this@BoxWithConstraints.maxWidth>390.dp && !compact) {
                                IconButton(onClick={keyboardController?.hide()},modifier=Modifier.size(32.dp)) {
                                    Icon(Icons.Outlined.KeyboardHide,"收起键盘",Modifier.size(18.dp))
                                }
                            }
                            ContextUsageRing(state.threadTokenUsage,onShowStatus,Modifier.testTag("composer-context"))
                            Box(Modifier.weight(1f),contentAlignment=Alignment.CenterEnd) {
                                val summary = modelSettingsSummary(state.selectedModel,state.selectedReasoningEffort,selectedServiceTier?.name)
                                Surface(onClick={onPanel(if(panel==null || panel==ComposerPanel.PERMISSIONS) ComposerPanel.EFFORT else null)},
                                    shape=CircleShape,color=colors.surfaceVariant,modifier=Modifier.testTag("composer-model")
                                        .semantics {contentDescription=summary}) {
                                    Row(Modifier.heightIn(min=32.dp).padding(horizontal=9.dp),verticalAlignment=Alignment.CenterVertically) {
                                        if(selectedServiceTier!=null) Icon(Icons.Outlined.Bolt,null,Modifier.size(14.dp),tint=ChatBlue)
                                        Text((state.selectedModel ?: "模型").modelTitle(),Modifier.weight(1f,fill=false),
                                            fontSize=13.sp,maxLines=1,overflow=TextOverflow.Ellipsis)
                                        state.selectedReasoningEffort?.let {
                                            Text(it.displayEffort(),Modifier.padding(start=5.dp).widthIn(max=42.dp),
                                                fontSize=12.sp,color=colors.onSurfaceVariant,maxLines=1,overflow=TextOverflow.Ellipsis)
                                        }
                                    }
                                }
                            }
                            Spacer(Modifier.width(6.dp))
                            if (state.isTurnRunning) {
                                IconButton(onClick=onStop,enabled=state.activeTurnId!=null,modifier=Modifier.size(34.dp)) {
                                    Box(Modifier.size(32.dp).background(colors.primary,CircleShape),contentAlignment=Alignment.Center) {
                                        Icon(Icons.Outlined.Stop,"停止",Modifier.size(19.dp),tint=colors.onPrimary)
                                    }
                                }
                            }
                            if (!state.isTurnRunning || hasDraft) {
                                Surface(
                                    modifier = Modifier.size(34.dp),
                                    shape = CircleShape,
                                    color = if(text.text.isNotBlank() || attachments.isNotEmpty()) ChatBlue else MaterialTheme.colorScheme.onSurface.copy(alpha=.34f),
                                ) {
                                    IconButton(
                                        onClick = {
                                            if (text.text.isNotBlank() || attachments.isNotEmpty()) {
                                                val exactCommand = text.text.trim().takeIf { attachments.isEmpty() }
                                                    ?.takeIf { it.startsWith('/') && it.drop(1).none(Char::isWhitespace) }
                                                    ?.drop(1)
                                                    ?.let { name -> allSlashCommands.firstOrNull { it.name.equals(name, true) } }
                                                if (exactCommand != null) {
                                                    executeSlashCommand(exactCommand)
                                                    text = TextFieldValue()
                                                } else {
                                                    val submittedText = inlineGoalObjective ?: text.text
                                                    val submittedMentions = selectedMentions
                                                    val submittedAttachments = attachments
                                                    val submitAsGoal = goalModeActive || inlineGoalObjective != null
                                                    text = TextFieldValue()
                                                    selectedMentions = emptyList()
                                                    attachments = emptyList()
                                                    attachmentError = null
                                                    mentionKindFilter = null
                                                    goalModeActive = false
                                                    onSend(
                                                        submittedText,
                                                        submittedMentions,
                                                        submittedAttachments,
                                                        submitAsGoal,
                                                    )
                                                }
                                            }
                                        },
                                        enabled = if (goalModeActive || inlineGoalObjective != null) {
                                            text.text.isNotBlank() && !state.isTurnRunning && !state.isGoalLoading
                                        } else {
                                            (text.text.isNotBlank() || attachments.isNotEmpty()) &&
                                                (!state.isTurnRunning || state.activeTurnId != null)
                                        },
                                        modifier = Modifier.testTag("composer-send"),
                                    ) {
                                        Icon(
                                            Icons.Outlined.ArrowUpward,
                                            contentDescription = if (state.isTurnRunning) "追加到当前任务" else "发送",
                                            tint = Color.White,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
    if (showRemotePathPicker) {
        RemotePathPickerDialog(
            state = state,
            projectRoot = cwd,
            onNavigate = onLoadRemoteDirectory,
            onSelect = { path ->
                insertAtCursor("${remotePathComposerToken(cwd, path)} ")
                showRemotePathPicker = false
                onClearRemoteDirectory()
            },
            onDismiss = {
                showRemotePathPicker = false
                onClearRemoteDirectory()
            },
        )
    }
}

@Composable
private fun ComposerAddMenu(
    modifier: Modifier = Modifier,
    expanded: Boolean,
    properties: PopupProperties,
    skills: List<ComposerMentionOption>,
    plugins: List<ComposerMentionOption>,
    canBrowseRemoteFiles: Boolean,
    canAttachImage: Boolean,
    planModeAvailable: Boolean,
    onOpen: () -> Unit,
    onDismiss: () -> Unit,
    onBrowseRemoteFiles: () -> Unit,
    onAttachImage: () -> Unit,
    onOpenGoal: () -> Unit,
    onPlanMode: () -> Unit,
    onMention: (ComposerMentionOption) -> Unit,
) {
    Box {
        IconButton(onClick = onOpen, modifier = modifier.size(32.dp)) {
            Icon(Icons.Outlined.Add, contentDescription = "添加", modifier = Modifier.size(20.dp))
        }
        DropdownMenu(
            expanded = expanded,
            onDismissRequest = onDismiss,
            modifier = Modifier.widthIn(max=330.dp).heightIn(max = 440.dp),
            shape = RoundedCornerShape(21.dp),
            containerColor = MaterialTheme.colorScheme.surface,
            properties = properties,
        ) {
            Text(
                "添加",
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            AddMenuItem(
                icon = Icons.Outlined.FolderOpen,
                title = "文件和文件夹",
                description = "选择远端项目中的路径",
                enabled = canBrowseRemoteFiles,
                onClick = onBrowseRemoteFiles,
            )
            AddMenuItem(
                icon = Icons.Outlined.Image,
                title = "图片",
                description = "从 Android 设备添加图片",
                enabled = canAttachImage,
                onClick = onAttachImage,
            )
            AddMenuItem(
                icon = Icons.Outlined.Flag,
                title = "目标",
                description = "设置要持续追求的目标",
                onClick = onOpenGoal,
            )
            AddMenuItem(
                icon = Icons.AutoMirrored.Outlined.List,
                title = "计划模式",
                description = "开启远端计划模式",
                enabled = planModeAvailable,
                onClick = onPlanMode,
            )
            if (skills.isNotEmpty() || plugins.isNotEmpty()) {
                HorizontalDivider(Modifier.padding(vertical = 4.dp))
                Text(
                    "技能和插件",
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                skills.forEach { option ->
                    AddMenuItem(
                        icon = Icons.Outlined.Psychology,
                        title = option.title,
                        description = option.description,
                        onClick = { onMention(option) },
                    )
                }
                plugins.forEach { option ->
                    AddMenuItem(
                        icon = Icons.Outlined.Extension,
                        title = option.title,
                        description = option.description,
                        onClick = { onMention(option) },
                    )
                }
            }
        }
    }
}

@Composable
private fun AddMenuItem(
    icon: ImageVector,
    title: String,
    description: String,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    DropdownMenuItem(
        text = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(icon, contentDescription = null, modifier = Modifier.size(19.dp))
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text(title, style = MaterialTheme.typography.bodyMedium, maxLines = 1)
                    if (description.isNotBlank()) {
                        Text(
                            description,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        },
        enabled = enabled,
        onClick = onClick,
    )
}

@Composable
private fun RemotePathPickerDialog(
    state: AppUiState,
    projectRoot: String,
    onNavigate: (String) -> Unit,
    onSelect: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val currentPath = state.remoteDirectoryPath ?: projectRoot
    val parentPath = remoteParentPath(currentPath)?.takeIf { parent ->
        remotePathIsWithinRoot(projectRoot, parent)
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("文件和文件夹") },
        text = {
            Column {
                Text(
                    currentPath,
                    style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(8.dp))
                when {
                    state.isRemoteDirectoryLoading -> Box(
                        Modifier.fillMaxWidth().height(160.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp)
                    }
                    state.remoteDirectoryError != null -> Column(
                        Modifier.fillMaxWidth().heightIn(min = 120.dp),
                        verticalArrangement = Arrangement.Center,
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Text(state.remoteDirectoryError, color = MaterialTheme.colorScheme.error)
                        TextButton(onClick = { onNavigate(currentPath) }) { Text("重试") }
                    }
                    else -> LazyColumn(Modifier.fillMaxWidth().heightIn(max = 360.dp)) {
                        if (parentPath != null) {
                            item(key = "parent") {
                                RemotePathRow("..", true) { onNavigate(parentPath) }
                            }
                        }
                        items(state.remoteDirectoryEntries, key = { "${it.name}:${it.isDirectory}" }) { entry ->
                            val childPath = appendRemotePath(currentPath, entry.name)
                            RemotePathRow(entry.name, entry.isDirectory) {
                                if (entry.isDirectory) onNavigate(childPath) else onSelect(childPath)
                            }
                        }
                        if (state.remoteDirectoryEntries.isEmpty() && parentPath == null) {
                            item { Text("该文件夹为空", Modifier.padding(vertical = 24.dp)) }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onSelect(currentPath) }, enabled = !state.isRemoteDirectoryLoading) {
                Text("选择此文件夹")
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } },
    )
}

@Composable
private fun RemotePathRow(name: String, directory: Boolean, onClick: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 4.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            if (directory) Icons.Outlined.FolderOpen else Icons.Outlined.Description,
            contentDescription = null,
            modifier = Modifier.size(20.dp),
        )
        Spacer(Modifier.width(10.dp))
        Text(name, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (directory) Icon(Icons.Outlined.ChevronRight, contentDescription = null, modifier = Modifier.size(18.dp))
    }
}

internal fun appendRemotePath(parent: String, child: String): String {
    val separator = if ('\\' in parent && '/' !in parent) '\\' else '/'
    return parent.trimEnd('/', '\\') + separator + child.trimStart('/', '\\')
}

internal fun remoteParentPath(path: String): String? {
    val trimmed = path.trim().trimEnd('/', '\\')
    if (trimmed.isEmpty() || trimmed == "/" || (trimmed.length == 2 && trimmed[1] == ':')) return null
    val separatorIndex = maxOf(trimmed.lastIndexOf('/'), trimmed.lastIndexOf('\\'))
    if (separatorIndex < 0) return null
    if (separatorIndex == 0) return "/"
    if (separatorIndex == 2 && trimmed.getOrNull(1) == ':') return trimmed.substring(0, 3)
    return trimmed.substring(0, separatorIndex)
}

private fun remotePathIsWithinRoot(root: String, path: String): Boolean {
    val windows = '\\' in root || root.getOrNull(1) == ':'
    val normalizedRoot = root.trimEnd('/', '\\')
    val normalizedPath = path.trimEnd('/', '\\')
    return if (windows) normalizedPath.startsWith(normalizedRoot, ignoreCase = true) else normalizedPath.startsWith(normalizedRoot)
}

internal fun remotePathComposerToken(root: String, path: String): String {
    val windows = '\\' in root || root.getOrNull(1) == ':'
    val separator = if (windows) '\\' else '/'
    val rootPrefix = root.trimEnd('/', '\\') + separator
    val relative = if (path.startsWith(rootPrefix, ignoreCase = windows)) path.substring(rootPrefix.length) else path
    val normalized = relative.replace('\\', '/')
    return if (' ' in normalized) "@\"$normalized\"" else "@$normalized"
}

@Composable
private fun GoalBar(
    goal: ThreadGoal,
    loading: Boolean,
    onEdit: () -> Unit,
    onSetStatus: (ThreadGoalStatus) -> Unit,
    onClear: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth().widthIn(max = 860.dp)
            .animateContentSize()
            .padding(horizontal = 14.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            Icons.Outlined.Flag,
            contentDescription = null,
            modifier = Modifier.size(18.dp),
            tint = MaterialTheme.colorScheme.primary,
        )
        Spacer(Modifier.width(9.dp))
        Column(Modifier.weight(1f)) {
            Text(
                goal.objective,
                style = MaterialTheme.typography.bodyMedium,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                "Goal · ${goal.status.displayGoalStatus()}",
                style = MaterialTheme.typography.labelSmall,
                color = goal.status.goalStatusColor(),
            )
        }
        if (loading) {
            CircularProgressIndicator(Modifier.size(17.dp), strokeWidth = 2.dp)
            Spacer(Modifier.width(7.dp))
        }
        IconButton(onClick = onEdit, enabled = !loading, modifier = Modifier.size(34.dp)) {
            Icon(Icons.Outlined.Edit, contentDescription = "Edit goal", modifier = Modifier.size(18.dp))
        }
        when (goal.status) {
            ThreadGoalStatus.ACTIVE -> IconButton(
                onClick = { onSetStatus(ThreadGoalStatus.PAUSED) },
                enabled = !loading,
                modifier = Modifier.size(34.dp),
            ) {
                Icon(Icons.Outlined.Pause, contentDescription = "Pause goal", modifier = Modifier.size(18.dp))
            }
            ThreadGoalStatus.PAUSED,
            ThreadGoalStatus.BLOCKED,
            ThreadGoalStatus.USAGE_LIMITED,
            -> IconButton(
                onClick = { onSetStatus(ThreadGoalStatus.ACTIVE) },
                enabled = !loading,
                modifier = Modifier.size(34.dp),
            ) {
                Icon(Icons.Outlined.PlayArrow, contentDescription = "Resume goal", modifier = Modifier.size(19.dp))
            }
            ThreadGoalStatus.BUDGET_LIMITED,
            ThreadGoalStatus.COMPLETE,
            -> Unit
        }
        IconButton(onClick = onClear, enabled = !loading, modifier = Modifier.size(34.dp)) {
            Icon(Icons.Outlined.Close, contentDescription = "Clear goal", modifier = Modifier.size(18.dp))
        }
    }
}

@Composable
private fun GoalEditorDialog(
    initialObjective: String,
    isSaving: Boolean,
    error: String?,
    onDismiss: () -> Unit,
    onSave: (String) -> Unit,
) {
    var objective by remember(initialObjective) { mutableStateOf(initialObjective) }
    AlertDialog(
        onDismissRequest = { if (!isSaving) onDismiss() },
        title = { Text(if (initialObjective.isBlank()) "Add goal" else "Edit goal") },
        text = {
            Column {
                OutlinedTextField(
                    value = objective,
                    onValueChange = { objective = it },
                    modifier = Modifier.fillMaxWidth().testTag("goal-editor-input"),
                    label = { Text("目标") },
                    minLines = 2,
                    maxLines = 5,
                    enabled = !isSaving,
                )
                if (!error.isNullOrBlank()) {
                    Spacer(Modifier.height(8.dp))
                    Text(error, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onSave(objective) },
                enabled = objective.isNotBlank() && !isSaving,
            ) {
                Text(if (isSaving) "Saving…" else "保存")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, enabled = !isSaving) { Text("取消") }
        },
    )
}

@Composable
private fun ReviewDialog(
    onDismiss: () -> Unit,
    onStart: (ReviewTargetKind, String) -> Unit,
) {
    var target by remember { mutableStateOf(ReviewTargetKind.UNCOMMITTED_CHANGES) }
    var targetValue by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("代码审查") },
        text = {
            Column {
                ReviewTargetOption(
                    label = "Uncommitted changes",
                    selected = target == ReviewTargetKind.UNCOMMITTED_CHANGES,
                    onSelect = { target = ReviewTargetKind.UNCOMMITTED_CHANGES },
                )
                ReviewTargetOption(
                    label = "Compare with base branch",
                    selected = target == ReviewTargetKind.BASE_BRANCH,
                    onSelect = { target = ReviewTargetKind.BASE_BRANCH },
                )
                ReviewTargetOption(
                    label = "Custom review",
                    selected = target == ReviewTargetKind.CUSTOM,
                    onSelect = { target = ReviewTargetKind.CUSTOM },
                )
                if (target != ReviewTargetKind.UNCOMMITTED_CHANGES) {
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = targetValue,
                        onValueChange = { targetValue = it },
                        modifier = Modifier.fillMaxWidth(),
                        label = {
                            Text(if (target == ReviewTargetKind.BASE_BRANCH) "Base branch" else "Instructions")
                        },
                        minLines = if (target == ReviewTargetKind.CUSTOM) 2 else 1,
                        maxLines = 4,
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onStart(target, targetValue) },
                enabled = target == ReviewTargetKind.UNCOMMITTED_CHANGES || targetValue.isNotBlank(),
            ) { Text("开始审查") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } },
    )
}

@Composable
private fun ReviewTargetOption(label: String, selected: Boolean, onSelect: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().selectable(selected = selected, onClick = onSelect)
            .padding(vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RadioButton(selected = selected, onClick = onSelect)
        Spacer(Modifier.width(8.dp))
        Text(label, style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
private fun FeedbackDialog(
    isSubmitting: Boolean,
    error: String?,
    onDismiss: () -> Unit,
    onSubmit: (String, String) -> Unit,
) {
    val classifications = listOf(
        "bug" to "遇到故障",
        "bad" to "回答有误",
        "good" to "回答有帮助",
        "other" to "其他",
    )
    var classification by remember { mutableStateOf("bug") }
    var reason by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Outlined.ErrorOutline, contentDescription = null) },
        title = { Text("发送反馈") },
        text = {
            Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState())) {
                Text(
                    "通过远程电脑上的 Codex 提交反馈类别、应用名称和你填写的内容。不会附加日志、对话 ID 或聊天记录。请勿填写密码、密钥等敏感信息。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(8.dp))
                classifications.forEach { (value, label) ->
                    Row(
                        modifier = Modifier.fillMaxWidth().selectable(
                            selected = classification == value,
                            onClick = { classification = value },
                        ).padding(vertical = 3.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(
                            selected = classification == value,
                            onClick = { classification = value },
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(label, style = MaterialTheme.typography.bodyMedium)
                    }
                }
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = reason,
                    onValueChange = { reason = it },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("补充说明（可选）") },
                    minLines = 3,
                    maxLines = 6,
                )
                if (!error.isNullOrBlank()) {
                    Spacer(Modifier.height(8.dp))
                    Text(error, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                }
            }
        },
        confirmButton = {
            Button(onClick = { onSubmit(classification, reason) }, enabled = !isSubmitting) {
                Text("发送")
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } },
    )
}

@Composable
private fun McpStatusDialog(
    state: AppUiState,
    onDismiss: () -> Unit,
    onRefresh: () -> Unit,
    onLogin: (String) -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("MCP 服务") },
        text = {
            Column(Modifier.fillMaxWidth().heightIn(max = 420.dp).verticalScroll(rememberScrollState())) {
                when {
                    state.isMcpStatusLoading -> Row(verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                        Spacer(Modifier.width(10.dp))
                        Text("正在读取 MCP 状态…")
                    }
                    !state.mcpStatusError.isNullOrBlank() -> Text(
                        state.mcpStatusError,
                        color = MaterialTheme.colorScheme.error,
                    )
                    state.mcpServers.isEmpty() -> Text("未配置 MCP 服务")
                    else -> state.mcpServers.forEachIndexed { index, server ->
                        if (index > 0) HorizontalDivider(Modifier.padding(vertical = 8.dp))
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Outlined.Hub, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(10.dp))
                            Column(Modifier.weight(1f)) {
                                Text(server.name, style = MaterialTheme.typography.labelLarge)
                                Text(
                                    "${server.toolCount} tools · ${server.resourceCount} resources",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            if (server.authStatus == "notLoggedIn") {
                                TextButton(
                                    onClick = { onLogin(server.name) },
                                    enabled = !state.isMcpLoginStarting,
                                ) {
                                    Icon(Icons.Outlined.Key, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(5.dp))
                                    Text("登录")
                                }
                            } else {
                                Text(
                                    server.authStatus.displayMcpAuthStatus(),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("关闭") }
        },
        dismissButton = {
            TextButton(onClick = onRefresh, enabled = !state.isMcpStatusLoading && !state.isMcpLoginStarting) {
                Icon(Icons.Outlined.Refresh, contentDescription = null, modifier = Modifier.size(17.dp))
                Spacer(Modifier.width(5.dp))
                Text("重新加载")
            }
        },
    )
}

@Composable
private fun ArchivedTasksDialog(
    state: AppUiState,
    onDismiss: () -> Unit,
    onRefresh: () -> Unit,
    onUnarchive: (RemoteThread) -> Unit,
    onDelete: (RemoteThread) -> Unit,
) {
    var searchQuery by remember(state.activeConnection?.id) { mutableStateOf("") }
    val filteredThreads = remember(state.archivedThreads, searchQuery) {
        val query = searchQuery.trim()
        if (query.isEmpty()) state.archivedThreads else state.archivedThreads.filter { thread ->
            thread.title.contains(query, true) || thread.cwd.contains(query, true)
        }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("已归档") },
        text = {
            Column(Modifier.fillMaxWidth()) {
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    modifier = Modifier.fillMaxWidth(),
                    placeholder = { Text("搜索已归档的对话") },
                    leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null) },
                    trailingIcon = {
                        if (searchQuery.isNotEmpty()) {
                            IconButton(onClick = { searchQuery = "" }) {
                                Icon(Icons.Outlined.Close, contentDescription = "Clear search")
                            }
                        }
                    },
                    singleLine = true,
                )
                Spacer(Modifier.height(10.dp))
                when {
                    state.isArchivedThreadsLoading -> Row(
                        modifier = Modifier.padding(vertical = 18.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                        Spacer(Modifier.width(10.dp))
                        Text("正在读取归档…")
                    }
                    !state.archivedThreadsError.isNullOrBlank() -> Text(
                        state.archivedThreadsError,
                        modifier = Modifier.padding(vertical = 12.dp),
                        color = MaterialTheme.colorScheme.error,
                    )
                    filteredThreads.isEmpty() -> Text(
                        if (searchQuery.isBlank()) "No archived tasks" else "No matching archived tasks",
                        modifier = Modifier.padding(vertical = 16.dp),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    else -> LazyColumn(
                        modifier = Modifier.fillMaxWidth().heightIn(max = 420.dp),
                    ) {
                        items(filteredThreads, key = { "archived-${it.id}" }) { thread ->
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(vertical = 7.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Icon(Icons.Outlined.Description, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(9.dp))
                                Column(Modifier.weight(1f)) {
                                    Text(
                                        thread.title,
                                        style = MaterialTheme.typography.bodyMedium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Text(
                                        "${thread.cwd} · ${formatThreadTime(thread.updatedAt)}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                IconButton(onClick = { onUnarchive(thread) }) {
                                    Icon(Icons.Outlined.Unarchive, contentDescription = "Restore task")
                                }
                                IconButton(onClick = { onDelete(thread) }) {
                                    Icon(
                                        Icons.Outlined.DeleteOutline,
                                        contentDescription = "Delete task permanently",
                                        tint = MaterialTheme.colorScheme.error,
                                    )
                                }
                            }
                            HorizontalDivider()
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("关闭") } },
        dismissButton = {
            TextButton(onClick = onRefresh, enabled = !state.isArchivedThreadsLoading) {
                Icon(Icons.Outlined.Refresh, contentDescription = null, modifier = Modifier.size(17.dp))
                Spacer(Modifier.width(5.dp))
                Text("刷新")
            }
        },
    )
}

@Composable
private fun DeleteArchivedThreadDialog(
    thread: RemoteThread,
    onDismiss: () -> Unit,
    onDelete: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Outlined.DeleteOutline, contentDescription = null) },
        title = { Text("永久删除此对话？") },
        text = { Text("${thread.title}\n\nThis removes the remote Codex history and cannot be undone.") },
        confirmButton = {
            Button(onClick = onDelete) {
                Icon(Icons.Outlined.DeleteOutline, contentDescription = null, modifier = Modifier.size(17.dp))
                Spacer(Modifier.width(6.dp))
                Text("删除")
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } },
    )
}

@Composable
private fun SavedHistoryBar(state: AppUiState, refresh: () -> Unit, retry: (() -> Unit)?, newThread: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Surface(Modifier.padding(horizontal=12.dp,vertical=10.dp), color=colors.surface,
        border=BorderStroke(1.dp,colors.outlineVariant),shape=RoundedCornerShape(22.dp),shadowElevation=1.dp) {
        Column(Modifier.fillMaxWidth().padding(start=16.dp,end=12.dp,top=12.dp,bottom=6.dp)) {
            Row(verticalAlignment=Alignment.CenterVertically) {
                Box(Modifier.size(7.dp).background(Color(0xffd99b44),CircleShape))
                Text("电脑正在使用此对话",Modifier.weight(1f).padding(start=7.dp),style=MaterialTheme.typography.titleMedium)
                if(state.refreshingSaved) CircularProgressIndicator(Modifier.size(15.dp),strokeWidth=1.5.dp,color=ChatBlue)
                else Text("只读",style=MaterialTheme.typography.bodySmall,color=colors.onSurfaceVariant)
            }
            Text(state.savedHistoryError ?: "每 8 秒同步已保存的问答和最近活动",
                Modifier.padding(top=4.dp),style=MaterialTheme.typography.bodySmall,color=colors.onSurfaceVariant)
            Row(verticalAlignment=Alignment.CenterVertically) {
                TextButton(onClick=refresh,enabled=!state.refreshingSaved) { Text("刷新记录",fontSize=13.sp) }
                TextButton(onClick=newThread) { Text("新对话",fontSize=13.sp) }
                Spacer(Modifier.weight(1f))
                if(retry!=null) {
                    Surface(onClick=retry,color=colors.onSurface,shape=CircleShape) {
                        Text("重试接手",Modifier.padding(horizontal=14.dp,vertical=9.dp),
                            fontSize=13.sp,color=colors.surface)
                    }
                }
            }
        }
    }
}

@Composable
private fun RemoteStatusDialog(state: AppUiState, onRefresh: () -> Unit, toggle: (Boolean) -> Unit, onDismiss: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val usage = state.threadTokenUsage
    val contextPercent = usage?.modelContextWindow?.takeIf { it > 0 }?.let { usage.totalTokens * 100.0 / it }
    androidx.compose.ui.window.Dialog(onDismissRequest = onDismiss,
        properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.padding(horizontal = 13.dp, vertical = 20.dp).widthIn(max = 424.dp).fillMaxWidth(),
            color = colors.surface, shape = RoundedCornerShape(26.dp),
            border = BorderStroke(.7.dp, colors.outlineVariant)) {
            Column {
                Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 9.dp, top = 8.dp, bottom = 5.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    Text(state.activeConnection?.displayAlias() ?: "远程状态", Modifier.weight(1f),
                        maxLines = 1, overflow = TextOverflow.Ellipsis,
                        fontSize = 17.sp, lineHeight = 23.sp, fontWeight = FontWeight.SemiBold)
                    if (state.isStatusLoading) {
                        CircularProgressIndicator(Modifier.padding(12.dp).size(18.dp), strokeWidth = 1.8.dp)
                    } else {
                        IconButton(onClick = onRefresh, modifier = Modifier.size(42.dp)) {
                            Icon(Icons.Outlined.Refresh, "刷新额度和响应时间", Modifier.size(20.dp), tint = colors.onSurfaceVariant)
                        }
                    }
                    IconButton(onClick = onDismiss, modifier = Modifier.size(42.dp)) {
                        Box(Modifier.size(30.dp).background(colors.surfaceVariant, CircleShape), contentAlignment = Alignment.Center) {
                            Icon(Icons.Outlined.Close, "关闭", Modifier.size(17.dp))
                        }
                    }
                }
                Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState())
                    .padding(start = 20.dp, end = 20.dp, bottom = 18.dp)) {
                    QuotaDetails(state)
                    HorizontalDivider(Modifier.padding(vertical = 15.dp), color = colors.outlineVariant, thickness = .7.dp)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("连接", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                        Text(state.routeLabel(), color = colors.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
                    }
                    Row(Modifier.fillMaxWidth().padding(vertical = 11.dp).clip(RoundedCornerShape(15.dp))
                        .background(colors.surfaceVariant).padding(vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        LatencyMetric("SSH 往返", state.sampleLatency(state.lastSshMs ?: state.latencyMs), Modifier.weight(1f))
                        Box(Modifier.width(.75.dp).height(31.dp).background(colors.onSurface.copy(alpha = .11f)))
                        LatencyMetric("Codex 响应", state.sampleLatency(state.serviceLatencyMs), Modifier.weight(1f))
                    }
                    Text("这里显示最近一次测量，顶部显示近 3 次 SSH 往返的中位数。",
                        Modifier.padding(bottom = 10.dp), color = colors.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
                    state.lastDropReason?.takeIf { it.isNotBlank() }?.let { StatusLine("上次中断原因", it) }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f).padding(end = 10.dp)) {
                            Text("后台保持连接", style = MaterialTheme.typography.titleSmall)
                            Text(when {
                                state.backgroundActive -> "连接期间显示系统通知"
                                state.backgroundEnabled -> "等待系统启动连接服务"
                                else -> "切回应用时检查连接"
                            }, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
                        }
                        Switch(checked = state.backgroundEnabled, onCheckedChange = toggle)
                    }
                    if (android.os.Build.VERSION.SDK_INT >= 29) {
                        val wifi = com.codex.remote.LocalWifiMode.current
                        Row(Modifier.padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f).padding(end = 10.dp)) {
                                Text("Wi-Fi 低延迟", style = MaterialTheme.typography.titleSmall)
                                Text("仅在前台使用，可能增加耗电", color = colors.onSurfaceVariant,
                                    style = MaterialTheme.typography.bodySmall)
                            }
                            Switch(checked = wifi?.enabled?.value ?: true, onCheckedChange = { wifi?.setEnabled(it) })
                        }
                    }
                    HorizontalDivider(Modifier.padding(vertical = 12.dp), color = colors.outlineVariant, thickness = .7.dp)
                    StatusLine("模型", state.selectedModel?.modelTitle() ?: "暂无数据")
                    StatusLine("上下文已用", contextPercent?.let { "${it.toInt().coerceIn(0, 100)}% · ${usage.totalTokens} tokens" } ?: "等待用量数据")
                    StatusLine("Codex 版本", state.remoteServer?.codexVersion?.ifBlank { "未知" } ?: "未知")
                    var expanded by remember(state.selectedThreadId) { mutableStateOf(false) }
                    if (state.selectedThreadId != null) {
                        Row(Modifier.fillMaxWidth().clickable { expanded = !expanded }.padding(vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically) {
                            Text(if (expanded) "收起对话 ID" else "查看对话 ID",
                                Modifier.weight(1f), fontSize = 13.sp, color = colors.onSurfaceVariant)
                            Icon(if (expanded) Icons.Outlined.KeyboardArrowUp else Icons.Outlined.KeyboardArrowDown,
                                null, Modifier.size(17.dp), tint = colors.onSurfaceVariant)
                        }
                        if (expanded) androidx.compose.foundation.text.selection.SelectionContainer {
                            Text(state.selectedThreadId, style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun LatencyMetric(label: String, sample: String?, modifier: Modifier) {
    Column(modifier.padding(horizontal = 14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(sample ?: "—", style = MaterialTheme.typography.titleMedium.copy(fontFeatureSettings = "tnum"))
    }
}

@Composable
private fun StatusLine(label: String, value: String) {
    Row(Modifier.fillMaxWidth().padding(vertical = 5.dp), verticalAlignment = Alignment.Top,
        horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(label, modifier = Modifier.width(88.dp), fontSize = 13.sp, lineHeight = 19.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, modifier = Modifier.weight(1f), fontSize = 13.sp, lineHeight = 19.sp, textAlign = TextAlign.End)
    }
}

private fun String.displayMcpAuthStatus(): String = when (this) {
    "notLoggedIn" -> "Not authenticated"
    "bearerToken" -> "API key"
    "oAuth" -> "OAuth"
    "unsupported" -> "No auth"
    else -> ifBlank { "Unknown" }
}

@Composable
private fun ThreadGoalStatus.goalStatusColor(): Color = when (this) {
    ThreadGoalStatus.ACTIVE, ThreadGoalStatus.COMPLETE -> MaterialTheme.colorScheme.secondary
    ThreadGoalStatus.BLOCKED, ThreadGoalStatus.USAGE_LIMITED, ThreadGoalStatus.BUDGET_LIMITED ->
        MaterialTheme.colorScheme.error
    ThreadGoalStatus.PAUSED -> MaterialTheme.colorScheme.onSurfaceVariant
}

private fun ThreadGoalStatus.displayGoalStatus(): String = when (this) {
    ThreadGoalStatus.ACTIVE -> "Active"
    ThreadGoalStatus.PAUSED -> "Paused"
    ThreadGoalStatus.BLOCKED -> "Blocked"
    ThreadGoalStatus.USAGE_LIMITED -> "Usage limited"
    ThreadGoalStatus.BUDGET_LIMITED -> "Budget limited"
    ThreadGoalStatus.COMPLETE -> "Complete"
}

internal val builtInPermissionProfiles = setOf(":workspace", ":danger-full-access", ":read-only")

internal fun permissionModeFor(
    permissionProfile: String?,
    approvalPolicy: String,
    approvalsReviewer: String,
): PermissionMode? {
    if (permissionProfile != null && permissionProfile !in builtInPermissionProfiles) return null
    return when {
        approvalsReviewer == "auto_review" -> PermissionMode.AUTO_REVIEW
        permissionProfile == ":read-only" -> PermissionMode.READ_ONLY
        permissionProfile == ":danger-full-access" || approvalPolicy == "never" -> PermissionMode.FULL_ACCESS
        else -> PermissionMode.ASK
    }
}

private fun permissionModeLabel(state: AppUiState): String = when (
    permissionModeFor(state.selectedPermissionProfile, state.approvalPolicy, state.approvalsReviewer)
) {
    PermissionMode.ASK -> "询问"
    PermissionMode.AUTO_REVIEW -> "替我审批"
    PermissionMode.FULL_ACCESS -> "完全访问"
    PermissionMode.READ_ONLY -> "只读"
    null -> state.selectedPermissionProfile?.removePrefix(":") ?: "询问"
}

@Composable
private fun ContextUsageRing(
    usage: RemoteThreadTokenUsage?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val fraction = if (usage?.modelContextWindow != null && usage.modelContextWindow > 0) {
        (usage.totalTokens.toFloat() / usage.modelContextWindow.toFloat()).coerceIn(0f, 1f)
    } else {
        0f
    }
    val percent = (fraction * 100).toInt()
    val track = MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)
    val progress = when {
        fraction >= 0.9f -> MaterialTheme.colorScheme.error
        fraction >= 0.7f -> fullAccessColor()
        else -> MaterialTheme.colorScheme.primary
    }
    IconButton(
        onClick = onClick,
        modifier = modifier.size(32.dp).semantics {
            contentDescription = if (usage == null) "上下文用量尚不可用" else "上下文已使用 $percent%"
        },
    ) {
        Canvas(Modifier.size(12.dp)) {
            val stroke = Stroke(width = 1.45.dp.toPx(), cap = StrokeCap.Round)
            drawCircle(track, style = stroke)
            if (fraction > 0f) {
                drawArc(
                    color = progress,
                    startAngle = -90f,
                    sweepAngle = 360f * fraction,
                    useCenter = false,
                    style = stroke,
                )
            }
        }
    }
}

internal fun modelSettingsSummary(
    modelId: String?,
    effort: String?,
    serviceTier: String?,
): String = listOfNotNull(
    modelId?.replaceFirst(Regex("^gpt-", RegexOption.IGNORE_CASE), "GPT-") ?: "模型",
    effort?.displayEffort(),
    serviceTier?.takeUnless { it.equals("standard", ignoreCase = true) },
).joinToString(" · ")

@Composable
private fun GoalModeIndicator(
    onClear: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier.height(32.dp)
            .clip(RoundedCornerShape(5.dp))
            .clickable(onClick = onClear)
            .padding(horizontal = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            Icons.Outlined.Flag,
            contentDescription = "取消目标标记",
            modifier = Modifier.size(15.dp),
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.width(5.dp))
        Text(
            "目标",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
        )
    }
}

internal fun extractGoalSlashObjective(text: String): String? {
    val trimmed = text.trimStart()
    if (!trimmed.startsWith("/goal", ignoreCase = true)) return null
    val suffix = trimmed.drop(5)
    if (suffix.isNotEmpty() && !suffix.first().isWhitespace()) return null
    return suffix.trim()
}

internal enum class SlashCommandAction {
    MODEL, REASONING, SERVICE_TIER, PLAN_MODE, PERMISSIONS, SKILLS, PLUGINS, RENAME, ARCHIVE, COMPACT,
    FORK, REVIEW, INIT, MCP, FEEDBACK,
    GOAL, NEW_TASK, STATUS,
}

internal data class SlashCommand(
    val name: String,
    val description: String,
    val icon: ImageVector,
    val action: SlashCommandAction,
    val value: String? = null,
)

private data class ComposerMentionOption(
    val kind: ComposerMentionKind,
    val title: String,
    val name: String,
    val description: String,
    val path: String,
    val token: String,
)

internal fun desktopSlashCommands(hasThread: Boolean): List<SlashCommand> = buildList {
    add(SlashCommand("model", "Choose the model for this task", Icons.Outlined.SmartToy, SlashCommandAction.MODEL))
    add(SlashCommand("reasoning", "Set reasoning effort", Icons.Outlined.Psychology, SlashCommandAction.REASONING))
    add(SlashCommand("plan", "Switch this task to Plan mode", Icons.Outlined.Flag, SlashCommandAction.PLAN_MODE))
    add(SlashCommand("permissions", "Change approval behavior", Icons.Outlined.Tune, SlashCommandAction.PERMISSIONS))
    add(SlashCommand("skills", "Mention a remote skill", Icons.Outlined.Psychology, SlashCommandAction.SKILLS))
    add(SlashCommand("plugins", "Mention an installed remote plugin", Icons.Outlined.Extension, SlashCommandAction.PLUGINS))
    add(SlashCommand("goal", "Set the next message as this task's goal", Icons.Outlined.Flag, SlashCommandAction.GOAL))
    add(SlashCommand("init", "Create AGENTS.md instructions for this project", Icons.Outlined.Description, SlashCommandAction.INIT))
    add(SlashCommand("mcp", "Show remote MCP server status", Icons.Outlined.Hub, SlashCommandAction.MCP))
    add(SlashCommand("feedback", "发送反馈，不附加日志和对话", Icons.Outlined.ErrorOutline, SlashCommandAction.FEEDBACK))
    add(SlashCommand("compact", "Compact this task's context", Icons.Outlined.Description, SlashCommandAction.COMPACT))
    if (hasThread) {
        add(SlashCommand("rename", "Rename the current task", Icons.Outlined.Edit, SlashCommandAction.RENAME))
        add(SlashCommand("archive", "Archive the current task", Icons.Outlined.Archive, SlashCommandAction.ARCHIVE))
        add(SlashCommand("fork", "Continue in a new task", Icons.AutoMirrored.Outlined.CallSplit, SlashCommandAction.FORK))
        add(SlashCommand("review-mode", "Review uncommitted changes or another target", Icons.Outlined.Code, SlashCommandAction.REVIEW))
    }
    add(SlashCommand("new", "Start a new task in this project", Icons.Outlined.Add, SlashCommandAction.NEW_TASK))
    add(SlashCommand("status", "Show remote Codex connection status", Icons.Outlined.Computer, SlashCommandAction.STATUS))
}

@Composable
private fun ComposerSuggestionPopup(
    triggerKind: ComposerTriggerKind,
    slashCommands: List<SlashCommand>,
    mentionOptions: List<ComposerMentionOption>,
    loading: Boolean,
    error: String?,
    mentionKindFilter: ComposerMentionKind?,
    onSlashCommand: (SlashCommand) -> Unit,
    onMention: (ComposerMentionOption) -> Unit,
) {
    Surface(
        modifier = Modifier.fillMaxWidth().widthIn(max = 836.dp).padding(horizontal = 12.dp),
        shape = RoundedCornerShape(7.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        shadowElevation = 5.dp,
    ) {
        LazyColumn(
            modifier = Modifier.fillMaxWidth().heightIn(max = 280.dp),
            contentPadding = PaddingValues(vertical = 6.dp),
        ) {
            if (triggerKind == ComposerTriggerKind.SLASH_COMMAND) {
                if (slashCommands.isEmpty()) item { ComposerPopupMessage("No commands found") }
                items(slashCommands, key = { "slash-${it.name}" }) { command ->
                    ComposerPopupRow(
                        icon = command.icon,
                        title = "/${command.name}",
                        description = command.description,
                        onClick = { onSlashCommand(command) },
                    )
                }
            } else {
                item {
                    Text(
                        when (mentionKindFilter) {
                            ComposerMentionKind.SKILL -> "SKILLS"
                            ComposerMentionKind.PLUGIN -> "PLUGINS"
                            null -> "SKILLS & PLUGINS"
                        },
                        modifier = Modifier.padding(horizontal = 13.dp, vertical = 6.dp),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                items(mentionOptions, key = { "mention-${it.kind}-${it.path}" }) { option ->
                    val detail = option.description.takeIf(String::isNotBlank)
                        ?.let { "${option.token} · $it" } ?: option.token
                    ComposerPopupRow(
                        icon = if (option.kind == ComposerMentionKind.SKILL) Icons.Outlined.Psychology else Icons.Outlined.Extension,
                        title = option.title,
                        description = detail,
                        onClick = { onMention(option) },
                    )
                }
                if (mentionOptions.isEmpty()) {
                    item {
                        ComposerPopupMessage(
                            when {
                                loading -> "Loading from remote Codex…"
                                !error.isNullOrBlank() -> error
                                else -> "No matching remote skills or installed plugins"
                            },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ComposerPopupRow(
    icon: ImageVector,
    title: String,
    description: String,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, contentDescription = null, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                description,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun ComposerPopupMessage(message: String) {
    Text(
        message,
        modifier = Modifier.fillMaxWidth().padding(horizontal = 13.dp, vertical = 14.dp),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

@Composable
private fun RemoteAuthenticationState(
    onRecheck: () -> Unit,
    modifier: Modifier,
) {
    Box(modifier, contentAlignment = Alignment.Center) {
        Column(Modifier.widthIn(max = 440.dp).verticalScroll(rememberScrollState()).padding(32.dp),
            horizontalAlignment = Alignment.CenterHorizontally) {
            RemoteGlyph(54.dp)
            Spacer(Modifier.height(24.dp))
            Text("已连接电脑", fontSize = 24.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(12.dp))
            Text("SSH 已连通。请先在这台电脑上配置好 Codex，再回来重新检查。手机无需登录 ChatGPT。",
                fontSize = 16.sp, lineHeight = 25.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(28.dp))
            SolidAction("重新检查", action = onRecheck)
        }
    }
}

@Composable
private fun ConnectionState(
    icon: ImageVector?,
    title: String,
    detail: String,
    loading: Boolean,
    modifier: Modifier,
    action: (() -> Unit)? = null,
    retry: (() -> Unit)? = null,
) {
    Box(modifier, contentAlignment = Alignment.Center) {
        Column(Modifier.widthIn(max = 440.dp).padding(28.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            if (loading) CircularProgressIndicator(Modifier.size(30.dp), strokeWidth = 2.5.dp)
            else icon?.let { Icon(it, contentDescription = null, modifier = Modifier.size(34.dp)) }
            Spacer(Modifier.height(16.dp))
            Text(title, style = MaterialTheme.typography.titleLarge)
            Spacer(Modifier.height(6.dp))
            Text(detail, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (action != null) {
                Spacer(Modifier.height(18.dp))
                if (retry != null) SolidAction("重新连接", action=retry)
                TextButton(onClick = action) { Text("管理电脑") }
            }
        }
    }
}

@Composable
private fun QuestionCard(
    request: com.codex.remote.domain.ApprovalRequest,
    reply: (String, Map<String, List<String>>) -> Unit,
) {
    val answers = remember(request.requestId) { mutableStateMapOf<String, String>() }
    val palette = MaterialTheme.colorScheme
    Surface(Modifier.imePadding().padding(12.dp).widthIn(max = 860.dp).fillMaxWidth(),
        shape = RoundedCornerShape(23.dp), color = palette.surface,
        border = BorderStroke(1.dp, palette.outline), shadowElevation = 2.dp) {
        Column(Modifier.heightIn(max = 360.dp).verticalScroll(rememberScrollState()).padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Outlined.HelpOutline, null, Modifier.size(18.dp), tint = palette.onSurfaceVariant)
                Spacer(Modifier.width(7.dp))
                Text("问题", style = MaterialTheme.typography.bodyMedium, color = palette.onSurfaceVariant)
            }
            request.questions.forEach { q ->
                Text(q.question.ifBlank { q.header }, style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.padding(vertical = 12.dp))
                q.options.forEach { option ->
                    val chosen = option == answers[q.id]
                    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp))
                        .background(if (chosen) palette.surfaceVariant else Color.Transparent)
                        .selectable(chosen, onClick = { answers[q.id] = option }).padding(10.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        Icon(if (chosen) Icons.Outlined.CheckCircle else Icons.Outlined.RadioButtonUnchecked,
                            null, Modifier.size(17.dp), tint = palette.onSurfaceVariant)
                        Spacer(Modifier.width(8.dp))
                        Text(option, style = MaterialTheme.typography.bodyMedium)
                    }
                }
                OutlinedTextField(answers[q.id].orEmpty(), { answers[q.id] = it }, Modifier.fillMaxWidth(),
                    placeholder = { Text("回复…") }, shape = RoundedCornerShape(16.dp), maxLines = 4,
                    colors = androidx.compose.material3.OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = Color(0xFF1684EB), unfocusedBorderColor = palette.outline))
            }
            Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.End) {
                OutlinedButton(onClick = { reply("decline", emptyMap()) }) { Text("跳过") }
                Spacer(Modifier.width(8.dp))
                Button(onClick = { reply("accept", answers.mapValues { listOf(it.value) }) },
                    enabled = request.questions.all { !answers[it.id].isNullOrBlank() }) { Text("发送") }
            }
        }
    }
}

@Composable
private fun ApprovalDialog(
    approval: com.codex.remote.domain.ApprovalRequest,
    onDecision: (String, Map<String, List<String>>) -> Unit,
) {
    val answers = remember(approval.requestId) {
        mutableStateMapOf<String, String>().apply {
            approval.questions.forEach { question ->
                this[question.id] = question.options.firstOrNull().orEmpty()
            }
        }
    }
    AlertDialog(
        onDismissRequest = {},
        icon = {
            Icon(
                if (approval.kind == ApprovalKind.FILE_CHANGE) Icons.Outlined.Code else Icons.Outlined.Terminal,
                contentDescription = null,
            )
        },
        title = { Text(approval.title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(approval.detail, style = MaterialTheme.typography.bodyMedium)
                if (approval.kind == ApprovalKind.USER_INPUT) {
                    approval.questions.forEach { question ->
                        if (question.header.isNotBlank()) {
                            Text(question.header, style = MaterialTheme.typography.labelLarge)
                        }
                        Text(question.question, style = MaterialTheme.typography.bodyMedium)
                        question.options.forEach { option ->
                            val selected = answers[question.id] == option
                            Row(
                                modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(5.dp))
                                    .selectable(selected = selected, onClick = { answers[question.id] = option })
                                    .background(if (selected) MaterialTheme.colorScheme.surfaceVariant else Color.Transparent)
                                    .padding(10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                if (selected) Icon(Icons.Outlined.Check, contentDescription = null, modifier = Modifier.size(17.dp))
                                else Spacer(Modifier.width(17.dp))
                                Spacer(Modifier.width(8.dp))
                                Text(option)
                            }
                        }
                        OutlinedTextField(
                            value = answers[question.id].orEmpty(),
                            onValueChange = { answers[question.id] = it },
                            label = { Text("回复") },
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                } else {
                    Surface(color = MaterialTheme.colorScheme.surfaceVariant, shape = RoundedCornerShape(5.dp)) {
                        SelectionContainer {
                            Text(approval.detail, Modifier.fillMaxWidth().padding(10.dp), style = MonoText)
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(onClick = {
                onDecision("accept", answers.mapValues { listOf(it.value) })
            }, enabled = approval.kind != ApprovalKind.USER_INPUT || answers.values.all { it.isNotBlank() }) {
                Text(if (approval.kind == ApprovalKind.USER_INPUT) "发送" else "允许一次")
            }
        },
        dismissButton = {
            Row {
                TextButton(onClick = { onDecision("decline", emptyMap()) }) { Text("拒绝") }
                if (approval.kind == ApprovalKind.COMMAND || approval.kind == ApprovalKind.FILE_CHANGE) {
                    TextButton(onClick = { onDecision("acceptForSession", emptyMap()) }) { Text("本次会话允许") }
                }
            }
        },
    )
}

@Composable
private fun RenameThreadDialog(
    thread: RemoteThread,
    onDismiss: () -> Unit,
    onRename: (String) -> Unit,
) {
    var name by remember(thread.id) { mutableStateOf(thread.title) }
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Outlined.Edit, contentDescription = null) },
        title = { Text("重命名对话") },
        text = {
            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                label = { Text("对话名称") },
            )
        },
        confirmButton = {
            Button(onClick = { onRename(name.trim()) }, enabled = name.isNotBlank()) { Text("保存") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } },
    )
}

@Composable
private fun ArchiveThreadDialog(
    thread: RemoteThread,
    onDismiss: () -> Unit,
    onArchive: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Outlined.Archive, contentDescription = null) },
        title = { Text("归档此对话？") },
        text = {
            Text("${thread.title} will be removed from Projects. Its remote Codex history is preserved in the archive.")
        },
        confirmButton = { Button(onClick = onArchive) { Text("归档") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } },
    )
}

@Composable
private fun HostKeyConfirmationDialog(
    host: String,
    fingerprint: String,
    onTrust: () -> Unit,
    onReject: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = {},
        icon = { Icon(Icons.Outlined.Key, contentDescription = null) },
        title = { Text("核对电脑指纹") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(host, style = MaterialTheme.typography.titleMedium)
                Surface(color = MaterialTheme.colorScheme.surfaceVariant, shape = RoundedCornerShape(5.dp)) {
                    SelectionContainer {
                        Text(fingerprint, Modifier.fillMaxWidth().padding(12.dp), style = MonoText)
                    }
                }
                Text(
                    "请与服务器管理员或 ssh-keygen 输出核对此指纹。确认前不会发送登录凭据。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        confirmButton = { Button(onClick = onTrust) { Text("信任并连接") } },
        dismissButton = { TextButton(onClick = onReject) { Text("取消") } },
    )
}

private fun formatThreadTime(epochSeconds: Long): String {
    if (epochSeconds <= 0) return ""
    return DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(Date(epochSeconds * 1000))
}

internal fun String.displayEffort(): String = when (lowercase()) {
    "none" -> "无"
    "minimal" -> "最低"
    "low" -> "低"
    "medium" -> "中"
    "high" -> "高"
    "xhigh" -> "很高"
    "ultra" -> "极高"
    "max" -> "最高"
    "persistent" -> "持续"
    else -> replaceFirstChar { character ->
        if (character.isLowerCase()) character.titlecase() else character.toString()
    }
}

private fun readComposerImageAttachment(context: Context, uri: Uri): ComposerImageAttachment {
    val resolver = context.contentResolver
    val mimeType = resolver.getType(uri)?.takeIf { it.startsWith("image/") }
        ?: throw IllegalArgumentException("Only image attachments are supported")
    var displayName = "image"
    var declaredSize: Long? = null
    resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use { cursor ->
        if (cursor.moveToFirst()) {
            val nameIndex = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
            if (nameIndex >= 0) displayName = cursor.getString(nameIndex)?.takeIf(String::isNotBlank) ?: displayName
            val sizeIndex = cursor.getColumnIndex(OpenableColumns.SIZE)
            if (sizeIndex >= 0 && !cursor.isNull(sizeIndex)) declaredSize = cursor.getLong(sizeIndex)
        }
    }
    if (declaredSize != null && declaredSize!! > MAX_COMPOSER_IMAGE_BYTES) {
        throw IllegalArgumentException("Image must be 20 MB or smaller")
    }
    val bytes = resolver.openInputStream(uri)?.use { it.readBytes() }
        ?: throw IllegalArgumentException("Unable to read selected image")
    if (bytes.size > MAX_COMPOSER_IMAGE_BYTES) throw IllegalArgumentException("Image must be 20 MB or smaller")
    return ComposerImageAttachment(
        displayName = displayName,
        mimeType = mimeType,
        dataUrl = "data:$mimeType;base64,${Base64.encodeToString(bytes, Base64.NO_WRAP)}",
    )
}

private const val MAX_COMPOSER_IMAGES = 4
private const val MAX_COMPOSER_IMAGE_BYTES = 20 * 1024 * 1024


private fun AppUiState.sampleLatency(value: Long?): String? = value
    ?.takeIf { it >= 0 && connectionStatus == ConnectionStatus.CONNECTED && !restoringSession }
    ?.let { "$it ms" }

@Composable
private fun ConnectionCaption(
    label: String,
    latency: String?,
    modifier: Modifier = Modifier,
    onlineDot: Boolean = false,
) {
    val ink = MaterialTheme.colorScheme.onSurfaceVariant
    val style = MaterialTheme.typography.bodySmall
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        if (onlineDot) {
            Box(Modifier.size(7.dp).background(Online, CircleShape))
            Spacer(Modifier.width(5.dp))
        }
        // Measure the response time first so only the name truncates on narrow displays.
        Text(label, Modifier.weight(1f, fill = false), color = ink, style = style,
            maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (latency != null) {
            Box(Modifier.padding(horizontal = 6.dp).size(2.dp).background(ink.copy(alpha = .65f), CircleShape))
            Text("SSH $latency", Modifier.semantics { contentDescription = "SSH 往返 $latency" },
                color = ink, style = style.copy(fontFeatureSettings = "tnum"), maxLines = 1, softWrap = false)
        }
    }
}

private fun AppUiState.routeLabel(): String = when {
    remoteServer?.viaLan == true && remoteServer.shared -> "局域网 · 共享服务"
    remoteServer?.viaLan == true -> "局域网直连"
    remoteServer?.shared == true -> "共享服务"
    else -> "SSH"
}

internal fun configWarningSummary(message: String): String? {
    val count = Regex("""^Codex is ignoring (\d+) unrecognized configuration settings?\.""")
        .find(message)?.groupValues?.get(1) ?: return null
    return "电脑端有 $count 项配置未生效"
}

internal fun configWarningDetail(message: String): String = buildString {
    append("远端 Codex 忽略了以下设置。")
    if ("disable_response_storage" in message) {
        append("\n\n响应存储 · disable_response_storage\n无法通过该项确认响应是否保存。")
    }
    if ("network_access" in message) {
        append("\n\n网络访问 · network_access\n无法通过该项确认当前任务能否联网。")
    }
    append("\n\n原始提示\n")
    append(message)
}
