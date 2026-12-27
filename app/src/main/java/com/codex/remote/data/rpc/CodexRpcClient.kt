// Modified for Codex Suixing, based on Codex Remote for Android v0.1.2.
package com.codex.remote.data.rpc

import com.codex.remote.BuildConfig
import com.codex.remote.data.ssh.ActiveSshTransport
import com.codex.remote.data.ssh.StreamEnd
import com.codex.remote.domain.ApprovalKind
import com.codex.remote.domain.ApprovalQuestion
import com.codex.remote.domain.ApprovalRequest
import com.codex.remote.domain.ComposerMention
import com.codex.remote.domain.ComposerMentionKind
import com.codex.remote.domain.ComposerImageAttachment
import com.codex.remote.domain.FileChangeSummary
import com.codex.remote.domain.ForkedRemoteThread
import com.codex.remote.domain.RateLimitWindowSnapshot
import com.codex.remote.domain.ReasoningEffortOption
import com.codex.remote.domain.RemoteAccount
import com.codex.remote.domain.RemoteAttachment
import com.codex.remote.domain.RemoteCollaborationMode
import com.codex.remote.domain.RemoteModel
import com.codex.remote.domain.RemoteMcpServerStatus
import com.codex.remote.domain.RemotePlugin
import com.codex.remote.domain.RemotePermissionProfile
import com.codex.remote.domain.RemotePathEntry
import com.codex.remote.domain.RemoteRateLimits
import com.codex.remote.domain.RemoteServerInfo
import com.codex.remote.domain.RemoteSkill
import com.codex.remote.domain.RemoteThread
import com.codex.remote.domain.RemoteThreadHistoryPage
import com.codex.remote.domain.RemoteThreadSession
import com.codex.remote.domain.RemoteThreadSettingsSnapshot
import com.codex.remote.domain.RemoteThreadTokenUsage
import com.codex.remote.domain.ReviewTargetKind
import com.codex.remote.domain.StartedRemoteReview
import com.codex.remote.domain.StartedRemoteThread
import com.codex.remote.domain.TimelineItem
import com.codex.remote.domain.TimelineKind
import com.codex.remote.domain.ThreadGoal
import com.codex.remote.domain.ThreadGoalStatus
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import java.io.Closeable
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong

sealed interface AppServerEvent {
    data class ItemUpsert(val threadId: String?, val item: TimelineItem) : AppServerEvent
    data class ItemDelta(
        val threadId: String?,
        val turnId: String?,
        val itemId: String,
        val kind: TimelineKind,
        val delta: String,
    ) : AppServerEvent
    data class TurnDiffUpdated(val threadId: String, val turnId: String, val diff: String) : AppServerEvent {
        override fun toString() = "TurnDiffUpdated(length=${diff.length})"
    }
    data class TurnRunning(
        val threadId: String?,
        val running: Boolean,
        val turnId: String? = null,
        val items: List<TimelineItem> = emptyList(),
    ) : AppServerEvent
    data class Approval(val threadId: String?, val request: ApprovalRequest) : AppServerEvent
    data class RequestResolved(val id: String) : AppServerEvent
    data object AccountChanged : AppServerEvent
    data object ThreadsChanged : AppServerEvent
    data object SkillsChanged : AppServerEvent
    data class GoalUpdated(val threadId: String, val goal: ThreadGoal) : AppServerEvent
    data class GoalCleared(val threadId: String) : AppServerEvent
    data class TokenUsageUpdated(val threadId: String, val usage: RemoteThreadTokenUsage) : AppServerEvent
    data class RateLimitsUpdated(val rateLimits: RemoteRateLimits) : AppServerEvent
    data class ContextCompacted(val threadId: String) : AppServerEvent
    data class McpLoginCompleted(val name: String, val success: Boolean, val error: String?) : AppServerEvent
    data class ThreadSettingsUpdated(
        val threadId: String,
        val settings: RemoteThreadSettingsSnapshot,
    ) : AppServerEvent
    data class LoginCompleted(val success: Boolean, val error: String?) : AppServerEvent
    data class Disconnected(val message: String) : AppServerEvent
    data class Failure(val message: String, val threadId: String? = null) : AppServerEvent
    data class Warning(val message: String) : AppServerEvent
    data class Diagnostic(val message: String) : AppServerEvent
}

class RpcException(message: String, val code: Int? = null) : Exception(message)

// Whichever operation finishes first owns the cause, including a local close.
// Reader EOF, a pending write and cancellation can race on different threads.
internal class RpcTermination {
    private data class End(val reason: String?)
    private val state = java.util.concurrent.atomic.AtomicReference<End?>(null)
    val ended get() = state.get() != null
    val reason get() = state.get()?.reason
    fun finish(reason: String?) = state.compareAndSet(null, End(reason))
}

class CodexRpcClient(
    private val transport: ActiveSshTransport,
) : Closeable {
    private val json = Json { ignoreUnknownKeys = true; explicitNulls = false }
    private val requestId = AtomicLong(1)
    private val pending = ConcurrentHashMap<String, CompletableDeferred<JsonObject>>()
    private val writeMutex = Mutex()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val _events = MutableSharedFlow<AppServerEvent>(extraBufferCapacity = 128)
    val events: SharedFlow<AppServerEvent> = _events
    private var readerJob: Job? = null
    private val terminal = RpcTermination()
    internal val hasEnded: Boolean get() = terminal.ended
    val lastDropReason: String? get() = terminal.reason

    suspend fun measureSshLatencyMs(): Long? {
        if (hasEnded) return null
        return transport.measureSshLatencyMs()?.takeUnless { hasEnded }
    }

    private fun endRequests(reason: String? = null): Boolean {
        if (!terminal.finish(reason)) return false
        val error = java.io.EOFException(reason ?: "远端连接已关闭")
        pending.values.forEach { it.completeExceptionally(error) }
        pending.clear()
        return true
    }

    suspend fun initialize(): RemoteServerInfo {
        readerJob = scope.launch { readLoop() }
        scope.launch { stderrLoop() }
        val result = request(
            "initialize",
            initializeParams(),
        )
        notify("initialized", buildJsonObject {})
        return RemoteServerInfo(
            userAgent = result.string("userAgent").orEmpty(),
            codexHome = result.string("codexHome").orEmpty(),
            platformFamily = result.string("platformFamily") ?: transport.remotePlatform.name.lowercase(),
            platformOs = result.string("platformOs") ?: transport.remotePlatform.name.lowercase(),
            codexVersion = transport.codexVersion,
            shared = transport.socket != null,
            viaLan = transport.viaLan,
        )
    }

    suspend fun listThreads(): List<RemoteThread> = listThreads(archived = false)

    suspend fun listArchivedThreads(): List<RemoteThread> = listThreads(archived = true)

    private suspend fun listThreads(archived: Boolean): List<RemoteThread> = collectAllThreadPages { cursor ->
        val result = request("thread/list", threadListParams(cursor, archived))
        ThreadPage(
            threads = result.array("data").mapNotNull(::parseThread),
            nextCursor = result.string("nextCursor"),
        )
    }

    suspend fun listModels(): List<RemoteModel> = collectAllModelPages { cursor ->
        val result = request("model/list", buildJsonObject {
            put("limit", MODEL_PAGE_SIZE)
            if (!cursor.isNullOrBlank()) put("cursor", cursor)
        })
        ModelPage(
            models = result.array("data").mapNotNull(::parseModel),
            nextCursor = result.string("nextCursor"),
        )
    }

    suspend fun readRemoteDirectory(path: String): List<RemotePathEntry> {
        val result = request("fs/readDirectory", buildJsonObject { put("path", path) })
        return result.array("entries").mapNotNull { element ->
            val entry = element.asObject() ?: return@mapNotNull null
            val name = entry.string("fileName") ?: return@mapNotNull null
            RemotePathEntry(
                name = name,
                isDirectory = entry.boolean("isDirectory"),
                isFile = entry.boolean("isFile"),
            )
        }
    }

    suspend fun listCollaborationModes(): List<RemoteCollaborationMode> {
        val result = request("collaborationMode/list")
        return result.array("data").mapNotNull(::parseCollaborationMode)
    }

    suspend fun listPermissionProfiles(cwd: String?): List<RemotePermissionProfile> {
        val profiles = mutableListOf<RemotePermissionProfile>()
        val seenCursors = mutableSetOf<String>()
        var cursor: String? = null
        do {
            val result = request("permissionProfile/list", buildJsonObject {
                put("limit", PERMISSION_PROFILE_PAGE_SIZE)
                cwd?.takeIf(String::isNotBlank)?.let { put("cwd", it) }
                cursor?.let { put("cursor", it) }
            })
            profiles += result.array("data").mapNotNull(::parsePermissionProfile)
            cursor = result.string("nextCursor")?.takeIf(String::isNotBlank)
            if (cursor != null && !seenCursors.add(cursor)) {
                throw RpcException("permissionProfile/list returned a repeated nextCursor")
            }
        } while (cursor != null)
        return profiles.distinctBy { it.id }
    }

    suspend fun listSkills(cwds: List<String>, forceReload: Boolean = false): List<RemoteSkill> {
        val result = request("skills/list", skillsListParams(cwds, forceReload))
        return result.array("data")
            .flatMap { entryElement ->
                val entry = entryElement.asObject() ?: return@flatMap emptyList()
                val cwd = entry.string("cwd").orEmpty()
                entry.array("skills").mapNotNull { parseSkill(it, cwd) }
            }
            .groupBy { "${it.name}\u0000${it.path}" }
            .values
            .map { matches -> matches.first().copy(cwds = matches.flatMapTo(linkedSetOf()) { it.cwds }) }
            .sortedWith(compareBy<RemoteSkill> { it.displayName.lowercase() }.thenBy { it.name })
    }

    suspend fun listInstalledPlugins(cwds: List<String>): List<RemotePlugin> {
        val result = request("plugin/installed", pluginInstalledParams(cwds))
        return result.array("marketplaces")
            .flatMap { marketplaceElement ->
                val marketplace = marketplaceElement.asObject() ?: return@flatMap emptyList()
                val marketplaceName = marketplace.string("name").orEmpty()
                marketplace.array("plugins").mapNotNull { parsePlugin(it, marketplaceName) }
            }
            .filter { it.enabled }
            .distinctBy { it.id }
            .sortedWith(compareBy<RemotePlugin> { it.displayName.lowercase() }.thenBy { it.id })
    }

    suspend fun readAccount(): RemoteAccount {
        val result = request("account/read", buildJsonObject { put("refreshToken", false) })
        return parseAccount(result)
    }

    suspend fun renameThread(threadId: String, name: String) {
        request("thread/name/set", threadSetNameParams(threadId, name))
    }

    suspend fun archiveThread(threadId: String) {
        request("thread/archive", threadArchiveParams(threadId))
    }

    suspend fun unarchiveThread(threadId: String): RemoteThread {
        val result = request("thread/unarchive", threadMutationParams(threadId))
        return result["thread"]?.let(::parseThread)
            ?: throw RpcException("thread/unarchive did not return thread")
    }

    suspend fun deleteThread(threadId: String) {
        request("thread/delete", threadMutationParams(threadId))
    }

    suspend fun setThreadPinned(threadId: String, isPinned: Boolean): RemoteThread {
        val result = request("thread/metadata/update", buildJsonObject {
            put("threadId", threadId)
            put("isPinned", isPinned)
        })
        return result["thread"]?.let(::parseThread)
            ?: throw RpcException("thread/metadata/update did not return thread")
    }

    suspend fun compactThread(threadId: String) {
        request("thread/compact/start", buildJsonObject { put("threadId", threadId) })
    }

    suspend fun getThreadGoal(threadId: String): ThreadGoal? {
        val result = request("thread/goal/get", threadGoalGetParams(threadId))
        return parseThreadGoal(result["goal"] ?: JsonNull)
    }

    suspend fun setThreadGoal(
        threadId: String,
        objective: String? = null,
        status: ThreadGoalStatus? = null,
        tokenBudget: Long? = null,
    ): ThreadGoal {
        val result = request(
            "thread/goal/set",
            threadGoalSetParams(threadId, objective, status, tokenBudget),
        )
        return parseThreadGoal(result["goal"] ?: JsonNull)
            ?: throw RpcException("thread/goal/set 未返回 goal")
    }

    suspend fun clearThreadGoal(threadId: String): Boolean {
        val result = request("thread/goal/clear", threadGoalClearParams(threadId))
        return result.boolean("cleared")
    }

    suspend fun forkThread(
        threadId: String,
        cwd: String,
        model: String?,
        serviceTier: String?,
        approvalPolicy: String,
        approvalsReviewer: String,
        permissionProfile: String?,
    ): ForkedRemoteThread {
        val result = request(
            "thread/fork",
            threadForkParams(
                threadId,
                cwd,
                model,
                serviceTier,
                approvalPolicy,
                approvalsReviewer,
                permissionProfile,
            ),
        )
        val threadElement = result["thread"] ?: throw RpcException("thread/fork 未返回 thread")
        val thread = parseThread(threadElement) ?: throw RpcException("thread/fork 返回了无效 thread")
        val threadObject = threadElement.asObject()
        return ForkedRemoteThread(
            thread = thread,
            session = RemoteThreadSession(
                timeline = withContext(Dispatchers.Default) {
                    parseTurnsTimeline(threadObject?.array("turns").orEmpty(), descending = false)
                },
                model = result.string("model") ?: model,
                reasoningEffort = result.string("reasoningEffort"),
                serviceTier = result.string("serviceTier") ?: serviceTier,
                cwd = result.string("cwd") ?: thread.cwd,
                collaborationMode = result.obj("collaborationMode")?.string("mode"),
                approvalPolicy = result.string("approvalPolicy") ?: approvalPolicy,
                approvalsReviewer = result.string("approvalsReviewer") ?: approvalsReviewer,
                permissionProfile = result.obj("activePermissionProfile")?.string("id") ?: permissionProfile,
            ),
        )
    }

    suspend fun startReview(
        threadId: String,
        targetKind: ReviewTargetKind,
        targetValue: String = "",
    ): StartedRemoteReview {
        val result = request("review/start", reviewStartParams(threadId, targetKind, targetValue))
        return StartedRemoteReview(
            turnId = result.obj("turn")?.string("id") ?: throw RpcException("review/start 未返回 turn.id"),
            threadId = result.string("reviewThreadId") ?: threadId,
        )
    }

    suspend fun listMcpServerStatuses(threadId: String?): List<RemoteMcpServerStatus> {
        val servers = mutableListOf<RemoteMcpServerStatus>()
        val seenCursors = mutableSetOf<String>()
        var cursor: String? = null
        do {
            val result = request("mcpServerStatus/list", buildJsonObject {
                put("limit", MCP_STATUS_PAGE_SIZE)
                put("detail", "toolsAndAuthOnly")
                threadId?.let { put("threadId", it) }
                cursor?.let { put("cursor", it) }
            })
            servers += result.array("data").mapNotNull(::parseMcpServerStatus)
            cursor = result.string("nextCursor")?.takeIf(String::isNotBlank)
            if (cursor != null && !seenCursors.add(cursor)) {
                throw RpcException("mcpServerStatus/list 返回了重复的 nextCursor")
            }
        } while (cursor != null)
        return servers.distinctBy { it.name }.sortedBy { it.name.lowercase() }
    }

    suspend fun startMcpOauthLogin(name: String, threadId: String?): String {
        val result = request("mcpServer/oauth/login", buildJsonObject {
            put("name", name)
            threadId?.let { put("threadId", it) }
        })
        return result.string("authorizationUrl")
            ?: throw RpcException("mcpServer/oauth/login did not return authorizationUrl")
    }

    suspend fun reloadMcpServers() {
        request("config/mcpServer/reload")
    }

    suspend fun submitFeedback(classification: String, reason: String) {
        request("feedback/upload", feedbackUploadParams(classification, reason))
    }

    suspend fun readRateLimits(): RemoteRateLimits {
        val result = request("account/rateLimits/read")
        return parseAccountLimits(result)
            ?: throw RpcException("account/rateLimits/read 未返回 rateLimits")
    }

    internal suspend fun loadAttachment(
        attachment: RemoteAttachment,
        threadId: String,
        stillSelected: () -> Boolean,
    ): ByteArray = readAttachment(attachment, transport.remotePlatform, stillSelected, threadId) { method, params ->
        request(method, params)
    }

    suspend fun remotePathExists(path: String): Boolean = try {
        request("fs/getMetadata", buildJsonObject { put("path", path) })
        true
    } catch (error: RpcException) {
        val message = error.message.orEmpty()
        if (message.contains("ENOENT", true) || message.contains("No such file", true) ||
            message.contains("cannot find", true) || message.contains("not found", true)
        ) {
            false
        } else {
            throw error
        }
    }

    suspend fun startThread(
        cwd: String,
        model: String?,
        serviceTier: String?,
        approvalPolicy: String,
        approvalsReviewer: String,
        permissionProfile: String?,
    ): StartedRemoteThread {
        val result = request(
            "thread/start",
            threadStartParams(cwd, model, serviceTier, approvalPolicy, approvalsReviewer, permissionProfile),
        )
        return StartedRemoteThread(
            id = result.obj("thread")?.string("id") ?: throw RpcException("thread/start 未返回 thread.id"),
            model = result.string("model") ?: model,
            reasoningEffort = result.string("reasoningEffort"),
            serviceTier = result.string("serviceTier") ?: serviceTier,
            cwd = result.string("cwd") ?: cwd,
        )
    }

    suspend fun resumeThread(threadId: String, cwd: String): RemoteThreadSession {
        val params = threadResumeParams(threadId, cwd, paginated = true)
        val result = try {
            request("thread/resume", params)
        } catch (error: RpcException) {
            if (!error.isHistoryPaginationUnavailable()) throw error
            if (!error.message.orEmpty().contains("initialTurnsPage", true)) return resumeThreadLegacy(threadId, cwd)
            // Stable servers may support excludeTurns but reject the experimental bundled page.
            try {
                request("thread/resume", JsonObject(params - "initialTurnsPage"))
            } catch (legacy: RpcException) {
                if (!legacy.isHistoryPaginationUnavailable()) throw legacy
                return resumeThreadLegacy(threadId, cwd)
            }
        }
        val thread = result.obj("thread")
        val initialPage = savedHistory.firstPage(threadId, result)
        if (initialPage != null) {
            return sessionFromResume(
                result = JsonObject(result + ("initialTurnsPage" to initialPage)),
                thread = thread,
                fallbackCwd = cwd,
                timeline = savedHistory.project(threadId, initialPage.array("data")),
                olderHistoryCursor = selectOlderHistoryCursor(
                    initialPageCursor = initialPage.string("nextCursor"),
                    turnsBackwardsCursor = result.string("turnsBackwardsCursor"),
                ),
            )
        }

        // Older servers may ignore the experimental fields. Read their legacy history
        // without issuing a second resume against an already-loaded thread.
        val inlineTurns = thread?.array("turns").orEmpty()
        val legacyThread = if (inlineTurns.isNotEmpty()) {
            thread
        } else {
            request("thread/read", buildJsonObject {
                put("threadId", threadId)
                put("includeTurns", true)
            }).obj("thread") ?: thread
        }
        return sessionFromResume(
            result = result,
            thread = legacyThread,
            fallbackCwd = cwd,
            timeline = withContext(Dispatchers.Default) { parseTurnsTimeline(legacyThread?.array("turns").orEmpty(), descending = false) },
        )
    }

    private suspend fun resumeThreadLegacy(threadId: String, cwd: String): RemoteThreadSession {
        val result = request("thread/resume", threadResumeParams(threadId, cwd, paginated = false))
        val thread = result.obj("thread")
        return sessionFromResume(
            result = result,
            thread = thread,
            fallbackCwd = cwd,
            timeline = withContext(Dispatchers.Default) { parseTurnsTimeline(thread?.array("turns").orEmpty(), descending = false) },
        )
    }

    private fun sessionFromResume(
        result: JsonObject,
        thread: JsonObject?,
        fallbackCwd: String,
        timeline: List<TimelineItem>,
        olderHistoryCursor: String? = null,
    ) = RemoteThreadSession(
        timeline = timeline,
        activeTurnId = resumedTurnId(result, thread),
        model = result.string("model"),
        reasoningEffort = result.string("reasoningEffort"),
        serviceTier = result.string("serviceTier"),
        cwd = result.string("cwd") ?: thread?.string("cwd") ?: fallbackCwd,
        olderHistoryCursor = olderHistoryCursor,
        collaborationMode = result.obj("collaborationMode")?.string("mode"),
        approvalPolicy = result.string("approvalPolicy"),
        approvalsReviewer = result.string("approvalsReviewer"),
        permissionProfile = result.obj("activePermissionProfile")?.string("id"),
    )

    private val savedHistory = SavedHistoryReader { method, params -> request(method, params) }

    suspend fun latestSavedHistory(threadId: String): RemoteThreadHistoryPage =
        savedHistory.latest(threadId)

    suspend fun loadOlderThreadHistory(threadId: String, cursor: String): RemoteThreadHistoryPage {
        val result = savedHistory.fullPage(threadId, cursor)
        return RemoteThreadHistoryPage(
            timeline = savedHistory.project(threadId, result.array("data")),
            nextCursor = checkedNextHistoryCursor(
                returnedCursor = result.string("nextCursor"),
                consumedCursors = setOf(cursor),
            ),
        )
    }

    suspend fun startTurn(
        threadId: String,
        text: String,
        cwd: String,
        model: String?,
        reasoningEffort: String?,
        serviceTier: String?,
        approvalPolicy: String,
        approvalsReviewer: String,
        permissionProfile: String?,
        collaborationMode: RemoteCollaborationMode?,
        mentions: List<ComposerMention> = emptyList(),
        attachments: List<ComposerImageAttachment> = emptyList(),
        clientUserMessageId: String? = null,
    ) {
        request(
            "turn/start",
            turnStartParams(
                threadId,
                text,
                cwd,
                model,
                reasoningEffort,
                serviceTier,
                approvalPolicy,
                approvalsReviewer,
                permissionProfile,
                collaborationMode,
                mentions,
                attachments,
                clientUserMessageId,
            ),
        )
    }

    suspend fun steerTurn(
        threadId: String,
        expectedTurnId: String,
        text: String,
        mentions: List<ComposerMention> = emptyList(),
        attachments: List<ComposerImageAttachment> = emptyList(),
        clientUserMessageId: String? = null,
    ) {
        request(
            "turn/steer",
            turnSteerParams(threadId, expectedTurnId, text, mentions, attachments, clientUserMessageId),
        )
    }

    suspend fun interruptTurn(threadId: String, turnId: String) {
        request("turn/interrupt", buildJsonObject {
            put("threadId", threadId)
            put("turnId", turnId)
        })
    }

    suspend fun respondToApproval(
        request: ApprovalRequest,
        decision: String,
        answers: Map<String, List<String>> = emptyMap(),
    ) {
        val result = when (request.kind) {
            ApprovalKind.USER_INPUT -> buildJsonObject {
                put("answers", buildJsonObject {
                    request.questions.forEach { question ->
                        val values = answers[question.id].orEmpty()
                        if (values.isEmpty()) return@forEach
                        put(question.id, buildJsonObject {
                            put("answers", buildJsonArray { values.forEach { add(JsonPrimitive(it)) } })
                        })
                    }
                })
            }
            ApprovalKind.PERMISSION -> buildJsonObject {
                val original = runCatching { json.parseToJsonElement(request.rawParams).jsonObject }.getOrNull()
                put(
                    "permissions",
                    if (decision == "accept") original?.obj("permissions") ?: buildJsonObject {}
                    else buildJsonObject {},
                )
                put("scope", if (decision == "acceptForSession") "session" else "turn")
            }
            else -> buildJsonObject { put("decision", decision) }
        }
        respond(request.requestId, result)
    }

    suspend fun request(method: String, params: JsonObject = buildJsonObject {}): JsonObject {
        val id = requestId.getAndIncrement().toString()
        val deferred = CompletableDeferred<JsonObject>()
        pending[id] = deferred
        try {
            if (hasEnded) throw java.io.EOFException(lastDropReason ?: "远端连接已关闭")
            send(buildJsonObject {
                put("method", method)
                put("id", id.toLong())
                put("params", params)
            })
            return deferred.await()
        } finally {
            pending.remove(id)
        }
    }

    private suspend fun notify(method: String, params: JsonObject) = send(buildJsonObject {
        put("method", method)
        put("params", params)
    })

    private suspend fun respond(id: String, result: JsonObject) = send(buildJsonObject {
        id.toLongOrNull()?.let { put("id", it) } ?: put("id", id)
        put("result", result)
    })

    private suspend fun send(message: JsonObject) {
        try {
            writeMutex.withLock {
                withContext(Dispatchers.IO) {
                    if (hasEnded) throw java.io.EOFException(lastDropReason ?: "远端连接已关闭")
                    val encoded = json.encodeToString(JsonObject.serializer(), message)
                    val socket = transport.socket
                    if (socket != null) {
                        socket.send(encoded)
                    } else {
                        transport.writer.write(encoded)
                        transport.writer.newLine()
                        transport.writer.flush()
                    }
                }
            }
        } catch (e: Exception) {
            if (e is java.io.IOException || e is org.java_websocket.exceptions.WebsocketNotConnectedException) {
                withContext(Dispatchers.IO) { reportDrop(StreamEnd.WRITE, e) }
            }
            throw e
        }
    }

    private suspend fun reportDrop(kind: StreamEnd, error: Throwable? = null) {
        if (hasEnded || transport.closingLocally) return
        val evidence = transport.evidence(kind)
        val reason = evidence.explanation()
        if (transport.closingLocally || !endRequests(reason)) return
        transport.trace.mark("rpc dropped evidence=$evidence exception=${error?.javaClass?.simpleName}")
        _events.emit(AppServerEvent.Disconnected(reason))
    }

    private suspend fun readLoop() {
        var malformed = 0
        var receivedFrame = false
        try {
            while (!hasEnded) {
                val line = (if (transport.socket != null) transport.socket.read() else transport.reader.readLine()) ?: break
                if (line.isBlank()) continue
                try {
                    val message = json.parseToJsonElement(line).jsonObject
                    dispatchFrame(message)
                    if (!receivedFrame) transport.trace.mark("rpc first frame")
                    receivedFrame = true
                    malformed = 0
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (error: IllegalArgumentException) {
                    // Some login shells write banner lines before stdio starts.
                    // A single malformed notification must not tear down SSH.
                    if (!receivedFrame && !line.trimStart().startsWith("{")) continue
                    malformed++
                    transport.trace.mark("rpc invalid frame count=$malformed")
                    if (malformed >= 3) {
                        reportDrop(StreamEnd.PARSE, error)
                        return
                    }
                }
            }
            reportDrop(if (malformed == 0) StreamEnd.EOF else StreamEnd.PARSE)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            reportDrop(StreamEnd.READ, error)
        } finally {
            endRequests()
        }
    }

    private suspend fun dispatchFrame(message: JsonObject) {
        val id = message.string("id")
        if (id != null && (message.containsKey("result") || message.containsKey("error"))) {
            val deferred = pending.remove(id) ?: return
            val error = message.obj("error")
            if (error != null) {
                deferred.completeExceptionally(
                    RpcException(
                        error.string("message") ?: "RPC 请求失败",
                        error.string("code")?.toIntOrNull(),
                    ),
                )
            } else {
                deferred.complete(message.obj("result") ?: buildJsonObject {})
            }
            return
        }
        val method = message.string("method") ?: return
        val params = message.obj("params") ?: buildJsonObject {}
        if (id != null) handleServerRequest(id, method, params) else handleNotification(method, params)
    }

    private suspend fun stderrLoop() {
        runCatching {
            while (true) {
                val line = transport.errorReader.readLine() ?: break
                if (line.contains("codex", true) &&
                    (line.contains("not found", true) || line.contains("not recognized", true))) {
                    _events.emit(AppServerEvent.Diagnostic("codex not found"))
                }
            }
        }
    }

    private suspend fun handleNotification(method: String, params: JsonObject) {
        when (method) {
            "serverRequest/resolved" -> params.string("requestId")?.let { _events.emit(AppServerEvent.RequestResolved(it)) }
            "item/started", "item/completed" -> params.obj("item")?.let(::parseTimelineItem)?.let { item ->
                val status = item.status.ifBlank {
                    if (method == "item/started") "inProgress" else "completed"
                }
                _events.emit(AppServerEvent.ItemUpsert(params.string("threadId"),
                    item.copy(status = status, turnId = params.string("turnId"))))
            }
            "item/agentMessage/delta", "item/plan/delta", "item/commandExecution/outputDelta",
            "item/reasoning/summaryPartAdded", "item/reasoning/summaryTextDelta", "item/reasoning/textDelta",
            "item/fileChange/outputDelta", "item/mcpToolCall/progress" -> {
                val id = params.string("itemId")?.takeIf { it.isNotBlank() } ?: return
                val kind = when (method) {
                    "item/agentMessage/delta" -> TimelineKind.AGENT
                    "item/plan/delta" -> TimelineKind.PLAN
                    "item/commandExecution/outputDelta" -> TimelineKind.COMMAND
                    "item/fileChange/outputDelta" -> TimelineKind.FILE_CHANGE
                    "item/mcpToolCall/progress" -> TimelineKind.TOOL
                    else -> TimelineKind.REASONING
                }
                val delta = when (method) {
                    "item/mcpToolCall/progress" -> params.string("message")?.let { "$it\n" }
                    "item/reasoning/summaryPartAdded" ->
                        if ((params.string("summaryIndex")?.toIntOrNull() ?: 0) > 0) "\n" else null
                    else -> params.string("delta")
                } ?: return
                _events.emit(AppServerEvent.ItemDelta(params.string("threadId"), params.string("turnId"), id, kind, delta))
            }
            "item/fileChange/patchUpdated" -> {
                val id = params.string("itemId") ?: return
                val patch = parseTimelineItem(buildJsonObject {
                    put("id", id)
                    put("type", "fileChange")
                    put("changes", params.array("changes"))
                    put("status", "inProgress")
                }) ?: return
                _events.emit(AppServerEvent.ItemUpsert(params.string("threadId"), patch.copy(turnId = params.string("turnId"))))
            }
            "turn/plan/updated" -> {
                val turnId = params.string("turnId") ?: return
                val lines = params.array("plan").mapNotNull {
                    val entry = it.asObject() ?: return@mapNotNull null
                    val step = entry.string("step") ?: return@mapNotNull null
                    val mark = if (entry.string("status") == "completed") "[x]" else "[ ]"
                    "- $mark $step"
                }
                val body = (listOfNotNull(params.string("explanation")) + lines).joinToString("\n")
                _events.emit(AppServerEvent.ItemUpsert(params.string("threadId"),
                    TimelineItem("plan-$turnId", TimelineKind.PLAN, title = "计划", body = body, turnId = turnId)))
            }
            "turn/diff/updated" -> _events.emit(AppServerEvent.TurnDiffUpdated(
                params.string("threadId")?.takeIf { it.isNotBlank() } ?: return,
                params.string("turnId")?.takeIf { it.isNotBlank() } ?: return,
                (params["diff"] as? JsonPrimitive)?.takeIf { it.isString }?.content ?: return,
            ))
            "turn/started", "turn/completed" -> {
                val turn = params.obj("turn") ?: return
                val event = parseTurnEvent(params.string("threadId"), turn, method == "turn/started")
                val failure = turn.obj("error")?.string("message")
                if (!failure.isNullOrBlank()) _events.emit(AppServerEvent.Failure(failure, event.threadId))
                _events.emit(event)
            }
            "account/updated" -> _events.emit(AppServerEvent.AccountChanged)
            "thread/started", "thread/status/changed", "thread/archived", "thread/deleted", "thread/closed",
            "thread/name/updated", "thread/unarchived" ->
                _events.emit(AppServerEvent.ThreadsChanged)
            "skills/changed" -> _events.emit(AppServerEvent.SkillsChanged)
            "thread/goal/updated" -> {
                val goal = params["goal"]?.let(::parseThreadGoal) ?: return
                val threadId = params.string("threadId") ?: goal.threadId
                _events.emit(AppServerEvent.GoalUpdated(threadId, goal))
            }
            "thread/goal/cleared" -> params.string("threadId")?.let { threadId ->
                _events.emit(AppServerEvent.GoalCleared(threadId))
            }
            "thread/tokenUsage/updated" -> {
                val usage = params["tokenUsage"]?.let(::parseThreadTokenUsage) ?: return
                params.string("threadId")?.let { threadId ->
                    _events.emit(AppServerEvent.TokenUsageUpdated(threadId, usage))
                }
            }
            "account/rateLimits/updated" -> {
                parseAccountLimits(params)?.let { rateLimits ->
                    _events.emit(AppServerEvent.RateLimitsUpdated(rateLimits))
                }
            }
            "thread/compacted" -> params.string("threadId")?.let { threadId ->
                _events.emit(AppServerEvent.ContextCompacted(threadId))
            }
            "mcpServer/oauthLogin/completed" -> _events.emit(
                AppServerEvent.McpLoginCompleted(
                    name = params.string("name").orEmpty(),
                    success = params.boolean("success"),
                    error = params.string("error"),
                ),
            )
            "thread/settings/updated" -> {
                val threadId = params.string("threadId") ?: return
                val settings = params.obj("threadSettings") ?: return
                _events.emit(
                    AppServerEvent.ThreadSettingsUpdated(
                        threadId = threadId,
                        settings = RemoteThreadSettingsSnapshot(
                            model = settings.string("model"),
                            reasoningEffort = settings.string("effort"),
                            serviceTier = settings.string("serviceTier"),
                            collaborationMode = settings.obj("collaborationMode")?.string("mode"),
                            permissionProfile = settings.obj("activePermissionProfile")?.string("id"),
                            approvalPolicy = settings.string("approvalPolicy"),
                            approvalsReviewer = settings.string("approvalsReviewer"),
                        ),
                    ),
                )
            }
            "account/login/completed" -> _events.emit(
                AppServerEvent.LoginCompleted(
                    success = params.boolean("success"),
                    error = params.string("error"),
                ),
            )
            "error" -> {
                val error = params.obj("error")
                _events.emit(
                    AppServerEvent.Failure(
                        error?.string("message") ?: "Codex turn 执行失败",
                        params.string("threadId"),
                    ),
                )
            }
            "warning", "guardianWarning", "deprecationNotice", "configWarning" -> {
                val message = params.string("message") ?: params.obj("warning")?.string("message")
                if (!message.isNullOrBlank()) _events.emit(AppServerEvent.Warning(message))
            }
        }
    }

    private suspend fun handleServerRequest(id: String, method: String, params: JsonObject) {
        val request = when (method) {
            "item/commandExecution/requestApproval", "execCommandApproval" -> ApprovalRequest(
                requestId = id,
                kind = ApprovalKind.COMMAND,
                title = "允许执行命令？",
                detail = params.string("command") ?: params.string("reason") ?: "远端 Codex 请求执行命令",
                rawMethod = method,
                rawParams = params.toString(),
            )
            "item/fileChange/requestApproval", "applyPatchApproval" -> ApprovalRequest(
                requestId = id,
                kind = ApprovalKind.FILE_CHANGE,
                title = "允许修改文件？",
                detail = params.string("reason") ?: params.string("grantRoot") ?: "远端 Codex 请求写入项目",
                rawMethod = method,
                rawParams = params.toString(),
            )
            "item/permissions/requestApproval" -> ApprovalRequest(
                requestId = id,
                kind = ApprovalKind.PERMISSION,
                title = "允许额外权限？",
                detail = params.string("reason") ?: "远端 Codex 请求额外文件或网络权限",
                rawMethod = method,
                rawParams = params.toString(),
            )
            "item/tool/requestUserInput" -> {
                val questions = params.array("questions").mapNotNull { element ->
                    val question = element.asObject() ?: return@mapNotNull null
                    val questionId = question.string("id") ?: return@mapNotNull null
                    ApprovalQuestion(
                        id = questionId,
                        header = question.string("header").orEmpty(),
                        question = question.string("question") ?: "请输入回复",
                        options = question.array("options").mapNotNull { it.asObject()?.string("label") },
                    )
                }
                ApprovalRequest(
                    requestId = id,
                    kind = ApprovalKind.USER_INPUT,
                    title = questions.firstOrNull()?.header?.ifBlank { null } ?: "Codex 需要你的输入",
                    detail = questions.firstOrNull()?.question ?: "请输入回复",
                    rawMethod = method,
                    rawParams = params.toString(),
                    questions = questions,
                )
            }
            else -> ApprovalRequest(id, ApprovalKind.UNKNOWN, "远端请求", method, method, params.toString())
        }
        _events.emit(AppServerEvent.Approval(params.string("threadId"), request))
    }

    companion object {
        internal fun initializeParams(): JsonObject = buildJsonObject {
            put("clientInfo", buildJsonObject {
                put("name", "codex_remote_android")
                put("title", "Codex Remote for Android")
                put("version", BuildConfig.VERSION_NAME)
            })
            put("capabilities", buildJsonObject {
                put("experimentalApi", true)
                put("requestAttestation", false)
            })
        }

        internal fun threadResumeParams(
            threadId: String,
            cwd: String,
            paginated: Boolean,
        ): JsonObject = buildJsonObject {
            put("threadId", threadId)
            if (cwd.isNotBlank()) put("cwd", cwd)
            if (paginated) {
                put("excludeTurns", true)
                put("initialTurnsPage", buildJsonObject {
                    put("limit", THREAD_HISTORY_PAGE_SIZE)
                    put("sortDirection", "desc")
                    put("itemsView", "full")
                })
            }
        }

        internal fun threadTurnsListParams(
            threadId: String,
            cursor: String?,
            limit: Int = THREAD_HISTORY_PAGE_SIZE,
            summary: Boolean = false,
        ): JsonObject = buildJsonObject {
            put("threadId", threadId)
            if (cursor != null) put("cursor", cursor)
            put("limit", limit)
            put("sortDirection", "desc")
            put("itemsView", if (summary) "summary" else "full")
        }

        internal fun parseTurnEvent(threadId: String?, turn: JsonObject, running: Boolean): AppServerEvent.TurnRunning {
            val items = parseTurnsTimeline(listOf(turn)).map { item ->
                if (running || item.status.isNotBlank()) item else item.copy(status = "completed")
            }
            return AppServerEvent.TurnRunning(threadId, running, turn.string("id"), items)
        }

        internal fun parseTurnsTimeline(
            turns: List<JsonElement>,
            descending: Boolean = true,
        ): List<TimelineItem> = (if (descending) turns.asReversed() else turns)
            .flatMap { value ->
                val turn = value.asObject() ?: return@flatMap emptyList()
                val turnId = turn.string("id")
                turn.array("items").mapNotNull { parseTimelineItem(it)?.copy(turnId = turnId) }
            }

        internal fun checkedNextHistoryCursor(
            returnedCursor: String?,
            consumedCursors: Set<String>,
        ): String? {
            val cursor = returnedCursor?.takeIf(String::isNotBlank) ?: return null
            if (cursor in consumedCursors) {
                throw RpcException("thread/turns/list 返回了重复的 nextCursor")
            }
            return cursor
        }

        internal fun threadListParams(cursor: String?, archived: Boolean = false): JsonObject = buildJsonObject {
            put("limit", THREAD_PAGE_SIZE)
            put("sortKey", "updated_at")
            put("sortDirection", "desc")
            put("archived", archived)
            // Desktop passes an empty filter so app-server includes every interactive source.
            put("sourceKinds", buildJsonArray {})
            if (!cursor.isNullOrBlank()) put("cursor", cursor)
        }

        internal fun threadStartParams(
            cwd: String,
            model: String?,
            serviceTier: String? = null,
            approvalPolicy: String,
            approvalsReviewer: String = "user",
            permissionProfile: String? = null,
        ): JsonObject = buildJsonObject {
            put("cwd", cwd)
            put("approvalPolicy", approvalPolicy)
            put("approvalsReviewer", approvalsReviewer)
            if (permissionProfile.isNullOrBlank()) {
                put("sandbox", if (approvalPolicy == "never") "danger-full-access" else "workspace-write")
            }
            else put("permissions", permissionProfile)
            if (!model.isNullOrBlank()) put("model", model)
            if (!serviceTier.isNullOrBlank()) put("serviceTier", serviceTier)
        }

        internal fun threadSetNameParams(threadId: String, name: String): JsonObject = buildJsonObject {
            put("threadId", threadId)
            put("name", name)
        }

        internal fun threadArchiveParams(threadId: String): JsonObject = buildJsonObject {
            put("threadId", threadId)
        }

        internal fun threadMutationParams(threadId: String): JsonObject = buildJsonObject {
            put("threadId", threadId)
        }

        internal fun feedbackUploadParams(
            classification: String,
            reason: String,
        ): JsonObject = buildJsonObject {
            put("classification", classification)
            reason.trim().takeIf(String::isNotEmpty)?.let { put("reason", it) }
            put("includeLogs", false)
            put("tags", buildJsonObject { put("client", "codex_remote_android") })
        }

        internal fun threadGoalGetParams(threadId: String): JsonObject = buildJsonObject {
            put("threadId", threadId)
        }

        internal fun threadGoalSetParams(
            threadId: String,
            objective: String? = null,
            status: ThreadGoalStatus? = null,
            tokenBudget: Long? = null,
        ): JsonObject = buildJsonObject {
            put("threadId", threadId)
            objective?.let { put("objective", it) }
            status?.let { put("status", it.wireValue()) }
            tokenBudget?.let { put("tokenBudget", it) }
        }

        internal fun threadGoalClearParams(threadId: String): JsonObject = buildJsonObject {
            put("threadId", threadId)
        }

        internal fun threadForkParams(
            threadId: String,
            cwd: String,
            model: String?,
            serviceTier: String? = null,
            approvalPolicy: String,
            approvalsReviewer: String = "user",
            permissionProfile: String? = null,
        ): JsonObject = buildJsonObject {
            put("threadId", threadId)
            if (cwd.isNotBlank()) put("cwd", cwd)
            if (!model.isNullOrBlank()) put("model", model)
            if (!serviceTier.isNullOrBlank()) put("serviceTier", serviceTier)
            put("approvalPolicy", approvalPolicy)
            put("approvalsReviewer", approvalsReviewer)
            if (permissionProfile.isNullOrBlank()) {
                put("sandbox", if (approvalPolicy == "never") "danger-full-access" else "workspace-write")
            }
            else put("permissions", permissionProfile)
            put("ephemeral", false)
        }

        internal fun reviewStartParams(
            threadId: String,
            targetKind: ReviewTargetKind,
            targetValue: String,
        ): JsonObject = buildJsonObject {
            put("threadId", threadId)
            put("delivery", "inline")
            put("target", buildJsonObject {
                when (targetKind) {
                    ReviewTargetKind.UNCOMMITTED_CHANGES -> put("type", "uncommittedChanges")
                    ReviewTargetKind.BASE_BRANCH -> {
                        put("type", "baseBranch")
                        put("branch", targetValue.trim())
                    }
                    ReviewTargetKind.CUSTOM -> {
                        put("type", "custom")
                        put("instructions", targetValue.trim())
                    }
                }
            })
        }

        internal fun skillsListParams(cwds: List<String>, forceReload: Boolean): JsonObject = buildJsonObject {
            if (cwds.isNotEmpty()) {
                put("cwds", buildJsonArray { cwds.distinct().forEach { add(JsonPrimitive(it)) } })
            }
            if (forceReload) put("forceReload", true)
        }

        internal fun pluginInstalledParams(cwds: List<String>): JsonObject = buildJsonObject {
            if (cwds.isNotEmpty()) {
                put("cwds", buildJsonArray { cwds.distinct().forEach { add(JsonPrimitive(it)) } })
            }
        }

        internal fun turnStartParams(
            threadId: String,
            text: String,
            cwd: String,
            model: String?,
            reasoningEffort: String?,
            serviceTier: String? = null,
            approvalPolicy: String,
            approvalsReviewer: String = "user",
            permissionProfile: String? = null,
            collaborationMode: RemoteCollaborationMode? = null,
            mentions: List<ComposerMention>,
            attachments: List<ComposerImageAttachment> = emptyList(),
            clientUserMessageId: String? = null,
        ): JsonObject = buildJsonObject {
            put("threadId", threadId)
            clientUserMessageId?.let { put("clientUserMessageId", it) }
            if (cwd.isNotBlank()) put("cwd", cwd)
            put("approvalPolicy", approvalPolicy)
            put("approvalsReviewer", approvalsReviewer)
            if (!permissionProfile.isNullOrBlank()) {
                put("permissions", permissionProfile)
            } else if (approvalPolicy == "never") {
                put("sandboxPolicy", buildJsonObject { put("type", "dangerFullAccess") })
            }
            if (!model.isNullOrBlank()) put("model", model)
            if (!reasoningEffort.isNullOrBlank()) put("effort", reasoningEffort)
            if (!serviceTier.isNullOrBlank()) put("serviceTier", serviceTier)
            if (collaborationMode != null && !model.isNullOrBlank()) {
                put("collaborationMode", collaborationModeParam(collaborationMode, model, reasoningEffort))
            }
            put("input", userInputs(text, mentions, attachments))
        }

        internal fun turnSteerParams(
            threadId: String,
            expectedTurnId: String,
            text: String,
            mentions: List<ComposerMention>,
            attachments: List<ComposerImageAttachment>,
            clientUserMessageId: String? = null,
        ): JsonObject = buildJsonObject {
            put("threadId", threadId)
            clientUserMessageId?.let { put("clientUserMessageId", it) }
            put("expectedTurnId", expectedTurnId)
            put("input", userInputs(text, mentions, attachments))
        }

        // Render the optimistic row from the same ordered input as the server echo.
        internal fun pendingUserMessage(
            clientId: String,
            text: String,
            mentions: List<ComposerMention>,
            attachments: List<ComposerImageAttachment>,
        ): TimelineItem {
            val id = "local-$clientId"
            val wire = buildJsonObject {
                put("type", "userMessage")
                put("id", id)
                put("clientId", clientId)
                put("content", userInputs(text, mentions, attachments))
            }
            return parseTimelineItem(wire)?.copy(clientId = clientId)
                ?: TimelineItem(id, TimelineKind.USER, body = text, clientId = clientId)
        }

        private fun userInputs(
            text: String,
            mentions: List<ComposerMention>,
            attachments: List<ComposerImageAttachment>,
        ): JsonArray = buildJsonArray {
            if (text.isNotBlank()) {
                add(buildJsonObject {
                    put("type", "text")
                    put("text", text)
                    put("text_elements", buildJsonArray {})
                })
            }
            attachments.distinctBy { it.id }.forEach { attachment ->
                add(buildJsonObject {
                    put("type", "image")
                    put("url", attachment.dataUrl)
                })
            }
            mentions.distinctBy { "${it.kind}:${it.path}" }.forEach { mention ->
                add(buildJsonObject {
                    put("type", if (mention.kind == ComposerMentionKind.SKILL) "skill" else "mention")
                    put("name", mention.name)
                    put("path", mention.path)
                })
            }
        }

        private fun collaborationModeParam(
            collaborationMode: RemoteCollaborationMode,
            model: String,
            reasoningEffort: String?,
        ): JsonObject = buildJsonObject {
            put("mode", collaborationMode.mode)
            put("settings", buildJsonObject {
                put("model", collaborationMode.model ?: model)
                val effort = collaborationMode.reasoningEffort ?: reasoningEffort
                if (effort == null) put("reasoning_effort", JsonNull) else put("reasoning_effort", effort)
                put("developer_instructions", JsonNull)
            })
        }

        internal fun parseModel(element: JsonElement): RemoteModel? {
            val model = element.asObject() ?: return null
            val id = model.string("model") ?: model.string("id") ?: return null
            val serviceTiers = model.array("serviceTiers").mapNotNull { tierElement ->
                val tier = tierElement.asObject() ?: return@mapNotNull null
                val tierId = tier.string("id") ?: return@mapNotNull null
                com.codex.remote.domain.RemoteServiceTier(
                    id = tierId,
                    name = tier.string("name") ?: tierId,
                    description = tier.string("description").orEmpty(),
                )
            }.ifEmpty {
                model.array("additionalSpeedTiers").mapNotNull { tier ->
                    tier.jsonPrimitive.contentOrNull?.let {
                        com.codex.remote.domain.RemoteServiceTier(it, it, "")
                    }
                }
            }
            return RemoteModel(
                id = id,
                displayName = model.string("displayName") ?: id,
                description = model.string("description").orEmpty(),
                isDefault = model.boolean("isDefault"),
                hidden = model.boolean("hidden"),
                supportedReasoningEfforts = model.array("supportedReasoningEfforts").mapNotNull { option ->
                    val item = option.asObject() ?: return@mapNotNull null
                    val value = item.string("reasoningEffort") ?: return@mapNotNull null
                    ReasoningEffortOption(value = value, description = item.string("description").orEmpty())
                },
                defaultReasoningEffort = model.string("defaultReasoningEffort"),
                inputModalities = model.array("inputModalities")
                    .mapNotNullTo(linkedSetOf()) { it.jsonPrimitive.contentOrNull },
                serviceTiers = serviceTiers,
                defaultServiceTier = model.string("defaultServiceTier"),
            )
        }

        internal fun parseCollaborationMode(element: JsonElement): RemoteCollaborationMode? {
            val mode = element.asObject() ?: return null
            val wireMode = mode.string("mode") ?: return null
            return RemoteCollaborationMode(
                name = mode.string("name") ?: wireMode,
                mode = wireMode,
                model = mode.string("model"),
                reasoningEffort = mode.string("reasoning_effort") ?: mode.string("reasoningEffort"),
            )
        }

        internal fun parsePermissionProfile(element: JsonElement): RemotePermissionProfile? {
            val profile = element.asObject() ?: return null
            val id = profile.string("id") ?: return null
            return RemotePermissionProfile(
                id = id,
                description = profile.string("description").orEmpty(),
                allowed = profile.booleanOrDefault("allowed", true),
            )
        }

        internal fun parseAccount(result: JsonObject): RemoteAccount {
            val account = result.obj("account")
            return RemoteAccount(
                type = account?.string("type"),
                email = account?.string("email"),
                planType = account?.string("planType"),
                requiresOpenaiAuth = result.boolean("requiresOpenaiAuth"),
            )
        }

        internal fun parseThreadGoal(element: JsonElement): ThreadGoal? {
            val goal = element.asObject() ?: return null
            val threadId = goal.string("threadId") ?: return null
            val objective = goal.string("objective") ?: return null
            val status = goal.string("status")?.toThreadGoalStatus() ?: return null
            return ThreadGoal(
                threadId = threadId,
                objective = objective,
                status = status,
                tokenBudget = goal["tokenBudget"]?.jsonPrimitive?.longOrNull,
                tokensUsed = goal["tokensUsed"]?.jsonPrimitive?.longOrNull ?: 0,
                timeUsedSeconds = goal["timeUsedSeconds"]?.jsonPrimitive?.longOrNull ?: 0,
                createdAt = goal["createdAt"]?.jsonPrimitive?.longOrNull ?: 0,
                updatedAt = goal["updatedAt"]?.jsonPrimitive?.longOrNull ?: 0,
            )
        }

        internal fun parseMcpServerStatus(element: JsonElement): RemoteMcpServerStatus? {
            val status = element.asObject() ?: return null
            val name = status.string("name") ?: return null
            return RemoteMcpServerStatus(
                name = name,
                authStatus = status.string("authStatus").orEmpty(),
                toolCount = status.obj("tools")?.size ?: 0,
                resourceCount = status.array("resources").size + status.array("resourceTemplates").size,
            )
        }

        internal fun parseThreadTokenUsage(element: JsonElement): RemoteThreadTokenUsage? {
            val usage = element.asObject() ?: return null
            val total = usage.obj("total") ?: return null
            return RemoteThreadTokenUsage(
                totalTokens = total["totalTokens"]?.jsonPrimitive?.longOrNull ?: 0,
                inputTokens = total["inputTokens"]?.jsonPrimitive?.longOrNull ?: 0,
                outputTokens = total["outputTokens"]?.jsonPrimitive?.longOrNull ?: 0,
                modelContextWindow = usage["modelContextWindow"]?.jsonPrimitive?.longOrNull,
            )
        }

        internal fun parseSkill(element: JsonElement, cwd: String): RemoteSkill? {
            val skill = element.asObject() ?: return null
            val name = skill.string("name") ?: return null
            val path = skill.string("path") ?: return null
            val interfaceData = skill.obj("interface")
            return RemoteSkill(
                name = name,
                displayName = interfaceData?.string("displayName") ?: name,
                description = interfaceData?.string("shortDescription")
                    ?: skill.string("shortDescription")
                    ?: skill.string("description").orEmpty(),
                path = path,
                enabled = skill.booleanOrDefault("enabled", true),
                cwds = setOf(cwd),
            )
        }

        internal fun parsePlugin(element: JsonElement, marketplace: String): RemotePlugin? {
            val plugin = element.asObject() ?: return null
            val id = plugin.string("id") ?: return null
            val name = plugin.string("name") ?: id.substringBefore('@')
            val interfaceData = plugin.obj("interface")
            val available = plugin.string("availability")?.equals("DISABLED_BY_ADMIN", ignoreCase = true) != true
            return RemotePlugin(
                id = id,
                name = name,
                displayName = interfaceData?.string("displayName") ?: name,
                description = interfaceData?.string("shortDescription").orEmpty(),
                marketplace = marketplace,
                mentionPath = "plugin://$id",
                enabled = plugin.booleanOrDefault("installed", true) &&
                    plugin.booleanOrDefault("enabled", true) && available,
            )
        }

        internal fun parseTimelineItem(element: JsonElement): TimelineItem? {
            val item = element.asObject() ?: return null
            val type = item.string("type") ?: return null
            val id = item.string("id") ?: "$type-${item.hashCode()}"
            return when (type) {
                "userMessage" -> userMessageItem(id, item)
                "agentMessage" -> agentMessageItem(id, item)
                "hookPrompt" -> TimelineItem(
                    id, TimelineKind.TOOL, title = "Hook",
                    body = item.array("fragments").mapNotNull { it.asObject()?.string("text") }.joinToString("\n"),
                )
                "functionCallOutput", "dynamicToolCall", "mcpToolCall" -> toolOutputItem(id, type, item)
                "reasoning" -> TimelineItem(
                    id,
                    TimelineKind.REASONING,
                    title = "思考过程",
                    body = (item.array("summary").ifEmpty { item.array("content") })
                        .mapNotNull { (it as? JsonPrimitive)?.contentOrNull ?: it.asObject()?.string("text") }
                        .joinToString("\n"),
                )
                "plan" -> TimelineItem(id, TimelineKind.PLAN, title = "计划", body = item.string("text").orEmpty())
                "commandExecution" -> TimelineItem(
                    id,
                    TimelineKind.COMMAND,
                    title = item.string("command").orEmpty(),
                    body = item.string("aggregatedOutput").orEmpty(),
                    status = item.string("status").orEmpty(),
                )
                "fileChange" -> {
                    val changes = item.array("changes").mapNotNull { changeElement ->
                        val change = changeElement.asObject() ?: return@mapNotNull null
                        val path = change.string("path")?.takeIf(String::isNotBlank) ?: return@mapNotNull null
                        val kind = change.obj("kind")?.string("type")
                            ?: change.string("kind")
                            ?: "update"
                        FileChangeSummary(
                            path = path,
                            kind = kind,
                            diff = change.string("diff").orEmpty(),
                        )
                    }
                    TimelineItem(
                        id,
                        TimelineKind.FILE_CHANGE,
                        title = changes.joinToString(", ") { it.path },
                        status = item.string("status").orEmpty(),
                        fileChanges = changes,
                    )
                }
                "collabAgentToolCall" -> TimelineItem(
                    id,
                    TimelineKind.TOOL,
                    title = item.string("tool") ?: "协作任务",
                    body = listOfNotNull(item.string("prompt"))
                        .plus(item.obj("agentsStates")?.values.orEmpty().mapNotNull { it.asObject()?.string("message") })
                        .joinToString("\n"),
                    status = item.string("status").orEmpty(),
                )
                "subAgentActivity" -> TimelineItem(
                    id,
                    TimelineKind.TOOL,
                    title = "Sub-agent ${item.string("kind").orEmpty()}",
                    body = item.string("agentPath").orEmpty(),
                )
                "webSearch" -> webSearchItem(id, item)
                "imageView", "imageGeneration" -> imageTimelineItem(id, item, generated = type == "imageGeneration")
                "enteredReviewMode", "exitedReviewMode" -> TimelineItem(
                    id,
                    TimelineKind.REVIEW,
                    title = if (type == "enteredReviewMode") "Code review started" else "Code review completed",
                    body = item.string("review").orEmpty(),
                )
                "contextCompaction" -> TimelineItem(
                    id,
                    TimelineKind.COMPACTION,
                    title = "Context compacted",
                )
                "sleep" -> TimelineItem(
                    id, TimelineKind.TOOL, title = "等待",
                    body = (item["durationMs"] as? JsonPrimitive)?.longOrNull?.let { "$it ms" }.orEmpty(),
                )
                else -> null
            }
        }

        internal fun parseThread(element: JsonElement): RemoteThread? {
        val item = element.asObject() ?: return null
        val id = item.string("id") ?: return null
        return RemoteThread(
            id = id,
            title = item.string("name") ?: item.string("preview")?.take(80).orEmpty().ifBlank { "新会话" },
            cwd = item.string("cwd").orEmpty(),
            updatedAt = item["updatedAt"]?.jsonPrimitive?.longOrNull ?: 0,
            isPinned = item.boolean("isPinned"),
            status = when (val status = item["status"]) {
                is JsonPrimitive -> status.contentOrNull.orEmpty()
                is JsonObject -> status.string("type") ?: status.keys.firstOrNull().orEmpty()
                else -> ""
            },
        )
        }
    }

    override fun close() {
        if (endRequests()) transport.trace.mark("rpc local close")
        readerJob?.cancel()
        scope.cancel()
        transport.close()
    }
}

// A locked desktop conversation can still be inspected via read-only methods.
// The server owns the projection. Reuse the same page and cursor conventions for
// metadata-only resume, read-only snapshots and requests for older history.
internal class SavedHistoryReader(
    private val rpc: suspend (String, JsonObject) -> JsonObject,
) {
    private enum class Mode { SUMMARY, FULL, INLINE }
    private var mode = Mode.SUMMARY
    private var deferImages = true
    private var itemPagesAvailable = true
    private var previousThread: String? = null

    private suspend fun page(method: String, params: JsonObject): JsonObject {
        if (!deferImages) return rpc(method, params)
        return try {
            rpc(method, JsonObject(params + ("deferImages" to JsonPrimitive(true))))
        } catch (error: RpcException) {
            // Read methods are idempotent. Never replay a write or a denied request.
            val unsupported = error.message.orEmpty().contains("deferImages", true) &&
                error.isHistoryPaginationUnavailable()
            if (error.code != -32602 && !unsupported) throw error
            val legacy = rpc(method, params)
            deferImages = false
            legacy
        }
    }

    suspend fun fullPage(threadId: String, cursor: String?, limit: Int = THREAD_HISTORY_PAGE_SIZE): JsonObject =
        page("thread/turns/list", CodexRpcClient.threadTurnsListParams(threadId, cursor, limit)).also {
            if (it["data"] !is JsonArray) throw RpcException("电脑未返回有效的历史分页")
        }

    // A successful metadata-only resume must never be repeated just to fetch history.
    suspend fun firstPage(threadId: String, resume: JsonObject): JsonObject? {
        resume.obj("initialTurnsPage")?.takeIf { it["data"] is JsonArray }?.let { return it }
        if (!resume.obj("thread")?.array("turns").isNullOrEmpty()) return null
        return try {
            fullPage(threadId, null)
        } catch (error: RpcException) {
            if (!error.unsupportedHistoryRequest()) throw error
            null
        }
    }

    suspend fun latest(threadId: String): RemoteThreadHistoryPage = withContext(Dispatchers.Default) {
        if (mode == Mode.INLINE) return@withContext inlineHistory(threadId)
        val result = try {
            if (mode == Mode.FULL) fullPage(threadId, null, limit = 1)
            else page("thread/turns/list", CodexRpcClient.threadTurnsListParams(threadId, null, summary = true))
        } catch (error: RpcException) {
            if (error.requiresInlineHistory()) return@withContext inlineHistory(threadId)
            if (!error.unsupportedHistoryRequest()) throw error
            null
        }
        if (result == null || result["data"] !is JsonArray) return@withContext singleTurnOrInline(threadId)
        val turns = result.array("data")
        val timeline = try {
            project(threadId, turns, refresh = previousThread == threadId)
        } catch (error: RpcException) {
            // Older services may expose turn summaries without item APIs. Request a
            // full saved turn instead of publishing the summary as complete history.
            if (mode != Mode.SUMMARY || !error.unsupportedHistoryRequest()) throw error
            return@withContext singleTurnOrInline(threadId)
        }
        previousThread = threadId
        if (timeline.isEmpty() && turns.isNotEmpty()) return@withContext singleTurnOrInline(threadId)
        RemoteThreadHistoryPage(timeline, result.string("nextCursor")?.takeIf(String::isNotBlank))
    }

    suspend fun project(
        threadId: String,
        turns: List<JsonElement>,
        refresh: Boolean = false,
    ): List<TimelineItem> = withContext(Dispatchers.Default) {
        val timeline = mutableListOf<TimelineItem>()
        for (element in turns.asReversed()) {
            val turn = element.asObject() ?: throw RpcException("电脑返回了无效的历史轮次")
            val summary = CodexRpcClient.parseTurnsTimeline(listOf(turn))
            val turnId = turn.string("id")
            val view = turn.string("itemsView")
            // Old servers sometimes omit itemsView. Keep their fast summary on first open.
            val incomplete = view == "notLoaded" || view == "summary" ||
                (view == null && (summary.isEmpty() || refresh && element === turns.firstOrNull() &&
                    summary.none { it.kind == TimelineKind.AGENT }))
            val details = if (incomplete) {
                if (turnId.isNullOrBlank()) throw RpcException("历史轮次缺少编号，无法加载完整记录")
                val items = if (itemPagesAvailable) turnItems(threadId, turnId) else null
                // Legacy snapshots without itemsView do not assert that data was omitted.
                if (items == null && view != null) {
                    throw RpcException("电脑上的 Codex 不支持读取完整的历史条目", -32601)
                }
                items.orEmpty()
            } else emptyList()
            if (details.isEmpty()) timeline += summary
            else {
                val byId = summary.associateBy { it.id }
                val ids = details.mapTo(mutableSetOf()) { it.id }
                timeline += summary.filterNot { it.id in ids }
                timeline += details.map { detail ->
                    // An old server can return a placeholder for the initial user message.
                    if (detail.kind == TimelineKind.USER && detail.body.isBlank() &&
                        detail.attachments.isEmpty() && detail.attachment == null) byId[detail.id] ?: detail
                    else detail
                }
            }
        }
        timeline
    }

    // Only expand the requested visible turn. Descending cursors are opaque and
    // exclusive; reverse the accumulated results once to restore creation order.
    private suspend fun turnItems(threadId: String, turnId: String): List<TimelineItem>? {
        val rows = linkedMapOf<String, JsonObject>()
        val seen = mutableSetOf<String>()
        var cursor: String? = null
        // Resume and history callers already impose deadlines. Cancellation, a
        // missing page or a repeated cursor must not commit a truncated turn.
        do {
            currentCoroutineContext().ensureActive()
            val result = try {
                page("thread/items/list", buildJsonObject {
                    put("threadId", threadId)
                    put("turnId", turnId)
                    put("limit", 50)
                    put("sortDirection", "desc")
                    cursor?.let { put("cursor", it) }
                })
            } catch (error: RpcException) {
                if (cursor != null || !error.unsupportedHistoryRequest()) throw error
                itemPagesAvailable = false
                return null
            }
            for ((id, entry) in result.entriesForTurn(turnId)) {
                if (id !in rows || rows.getValue(id).boolean("outputDeferred")) rows[id] = entry
            }
            cursor = result.string("nextCursor")?.takeIf(String::isNotBlank)
            if (cursor != null && !seen.add(cursor)) throw RpcException("历史条目的分页游标重复，请刷新重试")
        } while (cursor != null)

        // thread/items/read returns canonical order, not the order requested.
        // Resolve only the IDs explicitly deferred by this turn, in batches of
        // at most 100, retaining the positions from thread/items/list.
        val deferred = rows.filterValues { it.boolean("outputDeferred") }.keys
        for (batch in deferred.chunked(100)) {
            val result = page("thread/items/read", buildJsonObject {
                put("threadId", threadId)
                put("turnId", turnId)
                put("itemIds", buildJsonArray { batch.forEach { add(JsonPrimitive(it)) } })
            })
            val missing = batch.toMutableSet()
            for ((id, entry) in result.entriesForTurn(turnId)) {
                if (id !in missing || entry.boolean("outputDeferred")) continue
                if (entry.obj("item")?.string("type") != rows[id]?.obj("item")?.string("type")) continue
                rows[id] = entry
                missing.remove(id)
            }
            if (missing.isNotEmpty()) throw RpcException("电脑未返回完整的历史输出，请刷新重试")
        }
        return rows.values.mapNotNull { row ->
            CodexRpcClient.parseTimelineItem(row.getValue("item"))?.copy(turnId = turnId)
        }.asReversed()
    }

    private fun JsonObject.entriesForTurn(turnId: String): List<Pair<String, JsonObject>> {
        val data = this["data"] as? JsonArray ?: throw RpcException("电脑未返回有效的历史条目分页")
        return data.mapNotNull { raw ->
            val entry = raw.asObject() ?: throw RpcException("电脑返回了无效的历史条目")
            val owner = entry.string("turnId") ?: throw RpcException("历史条目缺少轮次编号")
            if (owner != turnId) return@mapNotNull null
            val id = entry.obj("item")?.string("id")?.takeIf(String::isNotBlank)
                ?: throw RpcException("历史条目缺少编号")
            id to entry
        }
    }

    private suspend fun singleTurnOrInline(threadId: String): RemoteThreadHistoryPage {
        val result = try {
            fullPage(threadId, null, limit = 1)
        } catch (error: RpcException) {
            if (!error.requiresInlineHistory() && !error.unsupportedHistoryRequest()) throw error
            return inlineHistory(threadId)
        }
        val timeline = project(threadId, result.array("data"))
        if (timeline.isEmpty() && result.array("data").isNotEmpty()) return inlineHistory(threadId)
        mode = Mode.FULL
        return RemoteThreadHistoryPage(timeline, result.string("nextCursor")?.takeIf(String::isNotBlank))
    }

    private suspend fun inlineHistory(threadId: String): RemoteThreadHistoryPage {
        val result = rpc("thread/read", buildJsonObject {
            put("threadId", threadId)
            put("includeTurns", true)
        })
        val turns = result.obj("thread")?.get("turns") as? JsonArray
            ?: throw RpcException("电脑未返回已保存的聊天记录")
        mode = Mode.INLINE
        return RemoteThreadHistoryPage(CodexRpcClient.parseTurnsTimeline(turns, descending = false), null)
    }

    private fun RpcException.requiresInlineHistory(): Boolean =
        code == -32601 || message.orEmpty().contains("already has an active writer", ignoreCase = true)

    private fun RpcException.unsupportedHistoryRequest(): Boolean =
        isHistoryPaginationUnavailable() || message.orEmpty().let {
            it.contains("unknown variant", ignoreCase = true) ||
                it.contains("method not found", ignoreCase = true) ||
                it.contains("unknown method", ignoreCase = true)
        }
}

internal data class ThreadPage(
    val threads: List<RemoteThread>,
    val nextCursor: String?,
)

internal data class ModelPage(
    val models: List<RemoteModel>,
    val nextCursor: String?,
)

internal suspend fun collectAllThreadPages(
    loadPage: suspend (cursor: String?) -> ThreadPage,
): List<RemoteThread> {
    val threadsById = linkedMapOf<String, RemoteThread>()
    val usedCursors = mutableSetOf<String>()
    var cursor: String? = null
    do {
        val page = loadPage(cursor)
        page.threads.forEach { thread ->
            val current = threadsById[thread.id]
            if (current == null || thread.updatedAt >= current.updatedAt) threadsById[thread.id] = thread
        }
        cursor = page.nextCursor?.takeIf(String::isNotBlank)
        if (cursor != null && !usedCursors.add(cursor)) {
            throw RpcException("thread/list 返回了重复的 nextCursor")
        }
    } while (cursor != null)
    return threadsById.values.sortedWith(compareByDescending<RemoteThread> { it.updatedAt }.thenBy { it.id })
}

internal suspend fun collectAllModelPages(
    loadPage: suspend (cursor: String?) -> ModelPage,
): List<RemoteModel> {
    val modelsById = linkedMapOf<String, RemoteModel>()
    val usedCursors = mutableSetOf<String>()
    var cursor: String? = null
    do {
        val page = loadPage(cursor)
        page.models.forEach { model -> modelsById[model.id] = model }
        cursor = page.nextCursor?.takeIf(String::isNotBlank)
        if (cursor != null && !usedCursors.add(cursor)) {
            throw RpcException("model/list 返回了重复的 nextCursor")
        }
    } while (cursor != null)
    return modelsById.values.toList()
}

private const val THREAD_PAGE_SIZE = 100
private const val MODEL_PAGE_SIZE = 100
private const val MCP_STATUS_PAGE_SIZE = 100
private const val PERMISSION_PROFILE_PAGE_SIZE = 100
internal const val THREAD_HISTORY_PAGE_SIZE = 5

internal fun selectOlderHistoryCursor(
    initialPageCursor: String?,
    turnsBackwardsCursor: String?,
): String? = initialPageCursor?.takeIf(String::isNotBlank)
    ?: turnsBackwardsCursor?.takeIf(String::isNotBlank)

private fun RpcException.isHistoryPaginationUnavailable(): Boolean {
    if (code == -32601 || code == -32602) return true
    return message.orEmpty().let { message ->
        message.contains("unknown field", ignoreCase = true) ||
            message.contains("invalid params", ignoreCase = true) ||
            message.contains("initialTurnsPage", ignoreCase = true) ||
            message.contains("excludeTurns", ignoreCase = true) ||
            message.contains("experimental", ignoreCase = true) &&
            message.contains("not supported", ignoreCase = true)
    }
}

private fun JsonElement.asObject(): JsonObject? = this as? JsonObject
private fun JsonObject.obj(key: String): JsonObject? = this[key] as? JsonObject
private fun JsonObject.array(key: String): JsonArray = this[key] as? JsonArray ?: JsonArray(emptyList())
private fun JsonObject.string(key: String): String? = (this[key] as? JsonPrimitive)?.contentOrNull
private fun JsonObject.boolean(key: String): Boolean = (this[key] as? JsonPrimitive)?.contentOrNull?.toBooleanStrictOrNull() ?: false
private fun JsonObject.booleanOrDefault(key: String, default: Boolean): Boolean =
    (this[key] as? JsonPrimitive)?.contentOrNull?.toBooleanStrictOrNull() ?: default

private fun ThreadGoalStatus.wireValue(): String = when (this) {
    ThreadGoalStatus.ACTIVE -> "active"
    ThreadGoalStatus.PAUSED -> "paused"
    ThreadGoalStatus.BLOCKED -> "blocked"
    ThreadGoalStatus.USAGE_LIMITED -> "usageLimited"
    ThreadGoalStatus.BUDGET_LIMITED -> "budgetLimited"
    ThreadGoalStatus.COMPLETE -> "complete"
}

private fun String.toThreadGoalStatus(): ThreadGoalStatus? = when (lowercase().replace("_", "").replace("-", "")) {
    "active" -> ThreadGoalStatus.ACTIVE
    "paused" -> ThreadGoalStatus.PAUSED
    "blocked" -> ThreadGoalStatus.BLOCKED
    "usagelimited" -> ThreadGoalStatus.USAGE_LIMITED
    "budgetlimited" -> ThreadGoalStatus.BUDGET_LIMITED
    "complete" -> ThreadGoalStatus.COMPLETE
    else -> null
}

// Paginated history is newest first. Inline turns use chronological order.
internal fun resumedTurnId(result: JsonObject, thread: JsonObject?): String? {
    val page = result.obj("initialTurnsPage")
    val latest = if (page != null) page.array("data").firstOrNull() else thread?.array("turns")?.lastOrNull()
    return latest?.asObject()?.takeIf { it.string("status") == "inProgress" }?.string("id")?.takeIf { it.isNotBlank() }
}
