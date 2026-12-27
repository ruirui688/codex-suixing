// Modified for Codex Suixing, based on Codex Remote for Android v0.1.2.
package com.codex.remote.data.ssh

import android.content.Context
import com.codex.remote.data.security.PhoneKey
import com.codex.remote.domain.AuthType
import com.codex.remote.domain.ConnectionSecrets
import com.codex.remote.domain.RemotePlatform
import com.codex.remote.domain.SavedConnection
import com.codex.remote.domain.preferredLanHost
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import net.schmizz.concurrent.Promise
import net.schmizz.sshj.common.SSHPacket
import net.schmizz.sshj.connection.ConnectionException
import net.schmizz.sshj.SSHClient
import net.schmizz.sshj.DefaultSecurityProviderConfig
import net.schmizz.sshj.common.Buffer
import net.schmizz.sshj.connection.channel.direct.Session
import net.schmizz.sshj.transport.verification.HostKeyVerifier
import net.schmizz.sshj.userauth.password.PasswordUtils
import java.io.BufferedReader
import java.io.BufferedWriter
import java.io.Closeable
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.security.MessageDigest
import java.security.PublicKey
import java.util.Base64
import java.util.concurrent.TimeUnit

class HostKeyChangedException(
    expected: String,
    actual: String,
) : SecurityException("SSH 主机密钥已变更。已保存 $expected，当前为 $actual")

class UnknownHostKeyException(val fingerprint: String) :
    SecurityException("首次连接需要确认 SSH 主机指纹：$fingerprint")

class RemoteCodexUnavailableException(message: String) : IllegalStateException(message)

// All trace fields are local counters, enum constants, booleans, numeric status
// codes, or fixed labels. Never log a server's free-form reason or error output.
internal class SessionTrace {
    private val id = sequence.incrementAndGet()
    private val started = System.nanoTime()

    fun mark(event: String) {
        val ms = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - started)
        android.util.Log.i("SuixingSession", "session=$id t=${ms}ms $event")
    }

    private companion object { val sequence = java.util.concurrent.atomic.AtomicLong() }
}

internal enum class StreamEnd { EOF, READ, WRITE, PARSE }

internal data class StreamEvidence(
    val kind: StreamEnd,
    val shared: Boolean,
    val sshAlive: Boolean,
    val sshReason: net.schmizz.sshj.common.DisconnectReason? = null,
    val exitCode: Int? = null,
    val signal: net.schmizz.sshj.connection.channel.direct.Signal? = null,
    val wsCode: Int? = null,
    val wsRemote: Boolean? = null,
) {
    fun explanation(): String {
        val program = if (shared) "共享代理" else "远端 Codex "
        return when {
            kind == StreamEnd.PARSE -> "无法解析远端 Codex 返回的数据"
            !sshAlive || sshReason != null -> "SSH 连接已中断"
            signal != null -> "${program}被终止（${signal.name}）"
            exitCode != null -> "${program}已退出（退出码 $exitCode）"
            wsCode != null -> "共享代理连接已关闭（代码 $wsCode）"
            shared -> "共享代理的数据流已中断"
            kind == StreamEnd.EOF -> "远端 Codex 已关闭输出流"
            kind == StreamEnd.WRITE -> "无法写入远端 Codex 通道"
            else -> "无法读取远端 Codex 通道"
        }
    }
}

// SSHJ's replies are matched in FIFO order, without request IDs. A timed out
// promise stays in that queue until its late reply or transport shutdown. Do
// not enqueue new probes behind it, mutate it or let it become a fresh sample.
internal class SshLatencySampler(
    private val connected: () -> Boolean,
    private val request: () -> Promise<SSHPacket, ConnectionException>,
    private val timeoutMs: Long = 2_500L,
) {
    private val measuring = java.util.concurrent.atomic.AtomicBoolean()
    private var overdue: Promise<SSHPacket, ConnectionException>? = null

    suspend fun sample(): Long? = withContext(Dispatchers.IO) {
        if (!measuring.compareAndSet(false, true)) return@withContext null
        try {
            if (!connected() || overdue?.isFulfilled == false) return@withContext null
            overdue = null
            val started = System.nanoTime()
            val pending = request()
            overdue = pending
            val reply = try {
                pending.tryRetrieve(timeoutMs, TimeUnit.MILLISECONDS) != null
            } catch (e: ConnectionException) {
                // An SSH_MSG_REQUEST_FAILURE from OpenSSH is still a round trip.
                // SSHJ 0.39 emits this precise error only for a negative reply.
                e.message == "Global request [$pending] failed"
            }
            val elapsed = System.nanoTime() - started
            if (pending.isFulfilled) overdue = null
            if (reply && connected() && elapsed <= TimeUnit.MILLISECONDS.toNanos(timeoutMs)) {
                TimeUnit.NANOSECONDS.toMillis(elapsed)
            } else null
        } catch (_: java.io.IOException) {
            null
        } finally {
            measuring.set(false)
        }
    }
}

class ActiveSshTransport internal constructor(
    private val ssh: SSHClient,
    private val session: Session,
    private val command: Session.Command,
    val fingerprint: String,
    val remotePlatform: RemotePlatform,
    val codexVersion: String,
    internal val socket: SharedRpcSocket? = null,
    val viaLan: Boolean = false,
    internal val trace: SessionTrace = SessionTrace(),
) : Closeable {
    val reader: BufferedReader = BufferedReader(InputStreamReader(command.inputStream, Charsets.UTF_8))
    val writer: BufferedWriter = BufferedWriter(OutputStreamWriter(command.outputStream, Charsets.UTF_8))
    val errorReader: BufferedReader = BufferedReader(InputStreamReader(command.errorStream, Charsets.UTF_8))

    private val closing = java.util.concurrent.atomic.AtomicBoolean()
    @Volatile private var sshReason: net.schmizz.sshj.common.DisconnectReason? = null
    internal val closingLocally get() = closing.get()
    private val latency = SshLatencySampler(
        connected = { !closingLocally && sshReason == null && ssh.isConnected },
        request = { ssh.connection.sendGlobalRequest("keepalive@openssh.com", true, ByteArray(0)) },
    )

    suspend fun measureSshLatencyMs(): Long? = latency.sample()

    init {
        ssh.transport.setDisconnectListener { reason, _ ->
            if (!closing.get()) {
                sshReason = reason
                trace.mark("ssh ended reason=$reason")
            }
        }
        trace.mark("channel ready shared=${socket != null} lan=$viaLan")
    }

    internal fun evidence(kind: StreamEnd): StreamEvidence {
        // Channel EOF and SSH exit-status are separate messages. Allow a short
        // grace period on the I/O thread, never a full SSH operation timeout.
        if (kind != StreamEnd.PARSE && !closing.get() && command.isOpen && command.exitStatus == null) {
            runCatching { command.join(150, TimeUnit.MILLISECONDS) }
        }
        return StreamEvidence(kind, socket != null, ssh.isConnected, sshReason,
            command.exitStatus, command.exitSignal, socket?.closeCode, socket?.closedByPeer)
    }

    override fun close() {
        if (!closing.compareAndSet(false, true)) return
        trace.mark("channel cleanup")
        runCatching { socket?.stopReading() ?: writer.close() }
        runCatching { command.close() }
        runCatching { session.close() }
        runCatching { ssh.disconnect() }
        runCatching { ssh.close() }
    }
}

class SshAppServerTransportFactory(@Suppress("UNUSED_PARAMETER") context: Context) {
    suspend fun open(
        connection: SavedConnection,
        secrets: ConnectionSecrets,
        requireShared: Boolean = false,
    ): ActiveSshTransport = withContext(Dispatchers.IO) {
        val trace = SessionTrace()
        trace.mark("connecting")
        var observedFingerprint = ""
        val local = connection.preferredLanHost()?.let { address ->
            try {
                authenticatedClient(connection.copy(host = address), secrets, local = true) { observedFingerprint = it }
            } catch (error: Exception) {
                // DHCP may have reassigned this address. Both routes enforce the same host key.
                if (error is net.schmizz.sshj.userauth.UserAuthException ||
                    (error !is java.io.IOException && error !is HostKeyChangedException)) throw error
                null
            }
        }
        val ssh = local ?: authenticatedClient(connection, secrets) { observedFingerprint = it }
        try {
            trace.mark("ssh authenticated")
            val remotePlatform = resolvePlatform(ssh, connection.platform)
            val codexVersion = readCodexVersion(ssh, remotePlatform)
            val shared = runCatching {
                val probe = runCommand(ssh, sharedCodexCommand(remotePlatform, probe = true))
                probe.exitStatus == 0 && isRunningDaemon(probe.stdout)
            }.getOrDefault(false)
            trace.mark("codex probe shared=$shared")
            if (shared) {
                val transport = runCatching {
                    val proxy = ssh.startSession()
                    var socket: SharedRpcSocket? = null
                    try {
                        val command = proxy.exec(sharedCodexCommand(remotePlatform, probe = false))
                        socket = SharedRpcSocket(command.inputStream, command.outputStream)
                        check(socket.connectBlocking(12, java.util.concurrent.TimeUnit.SECONDS))
                        ActiveSshTransport(ssh, proxy, command, observedFingerprint, remotePlatform, codexVersion, socket, viaLan = local != null, trace = trace)
                    } catch (error: Throwable) {
                        runCatching { socket?.stopReading() }
                        runCatching { proxy.close() }
                        throw error
                    }
                }.getOrNull()
                if (transport != null) return@withContext transport
            }
            if (requireShared) throw java.io.IOException("原共享服务暂时无法连接")
            val session = ssh.startSession()
            try {
                val command = session.exec(appServerCommand(remotePlatform))
                ActiveSshTransport(
                    ssh = ssh,
                    session = session,
                    command = command,
                    fingerprint = observedFingerprint,
                    remotePlatform = remotePlatform,
                    codexVersion = codexVersion,
                    viaLan = local != null,
                    trace = trace,
                )
            } catch (error: Throwable) {
                runCatching { session.close() }
                throw error
            }
        } catch (error: Throwable) {
            runCatching { ssh.disconnect() }
            runCatching { ssh.close() }
            throw error
        }
    }

    private fun authenticatedClient(
        connection: SavedConnection,
        secrets: ConnectionSecrets,
        local: Boolean = false,
        onFingerprint: (String) -> Unit,
    ): SSHClient {
        val ssh = SSHClient(androidCompatibleSshConfig())
        var unknownFingerprint: String? = null
        var changedFingerprint: String? = null
        ssh.connectTimeout = if (local) 1_200 else 15_000
        // SSHJ starts its keepalive thread at connect time. The socket read
        // timeout is copied once and must not expire between Codex events.
        ssh.timeout = if (local) 2_500 else 30_000
        ssh.connection.keepAlive.keepAliveInterval = 15
        ssh.addHostKeyVerifier(object : HostKeyVerifier {
            override fun verify(hostname: String, port: Int, key: PublicKey): Boolean {
                val actual = sha256Fingerprint(key)
                onFingerprint(actual)
                val expected = connection.hostKeyFingerprint
                if (expected.isBlank()) {
                    unknownFingerprint = actual
                    return false
                }
                if (expected != actual) {
                    changedFingerprint = actual
                    return false
                }
                return true
            }

            override fun findExistingAlgorithms(hostname: String, port: Int): List<String> = emptyList()
        })

        try {
            ssh.connect(connection.host, connection.port)
            ssh.socket.soTimeout = 0
            ssh.socket.keepAlive = true
            when (connection.authType) {
                AuthType.PHONE -> ssh.authPublickey(connection.username, ssh.loadKeys(PhoneKey.getOrCreate()))
                AuthType.PASSWORD -> ssh.authPassword(connection.username, secrets.password)
                AuthType.PRIVATE_KEY -> authenticatePrivateKey(ssh, connection.username, secrets)
            }
            return ssh
        } catch (error: Throwable) {
            runCatching { ssh.disconnect() }
            runCatching { ssh.close() }
            unknownFingerprint?.let { throw UnknownHostKeyException(it) }
            changedFingerprint?.let { throw HostKeyChangedException(connection.hostKeyFingerprint, it) }
            if (error is net.schmizz.sshj.userauth.UserAuthException && connection.authType == AuthType.PHONE)
                throw IllegalStateException("电脑尚未接受这台手机的公钥。请检查用户名，并确认已在该电脑授权手机公钥。", error)
            throw error
        }
    }

    private fun authenticatePrivateKey(
        ssh: SSHClient,
        username: String,
        secrets: ConnectionSecrets,
    ) {
        // SSHJ's three-argument overload reads the key text directly. The provider
        // can defer decryption until authentication, so keep the finder alive until then.
        val passphrase = secrets.passphrase.takeIf { it.isNotEmpty() }?.toCharArray()
        try {
            val finder = passphrase?.let { PasswordUtils.createOneOff(it) }
            val provider = ssh.loadKeys(secrets.privateKey, null, finder)
            ssh.authPublickey(username, provider)
        } finally {
            passphrase?.fill('\u0000')
        }
    }

    private fun sha256Fingerprint(key: PublicKey): String {
        val wireKey = Buffer.PlainBuffer().putPublicKey(key).compactData
        val digest = MessageDigest.getInstance("SHA-256").digest(wireKey)
        return "SHA256:" + Base64.getEncoder().withoutPadding().encodeToString(digest)
    }

    private fun resolvePlatform(ssh: SSHClient, configured: RemotePlatform): RemotePlatform {
        if (configured != RemotePlatform.AUTO) return configured
        val probe = runCommand(ssh, "printf '__CODEX_POSIX__'")
        return if (probe.exitStatus == 0 && probe.stdout.contains("__CODEX_POSIX__")) {
            RemotePlatform.POSIX
        } else {
            RemotePlatform.WINDOWS
        }
    }

    private fun readCodexVersion(ssh: SSHClient, platform: RemotePlatform): String {
        val probe = runCommand(ssh, codexVersionCommand(platform))
        val version = probe.stdout.lineSequence()
            .map(String::trim)
            .firstOrNull { it.startsWith("codex-cli ") || it.startsWith("codex ") }
        if (probe.exitStatus != 0 || version == null) {
            val detail = probe.stderr.lineSequence().lastOrNull { it.isNotBlank() }
                ?: probe.stdout.lineSequence().lastOrNull { it.isNotBlank() }
                ?: "codex --version 未返回版本"
            throw RemoteCodexUnavailableException(
                "远端登录 shell 找不到可用的 Codex CLI。请先在远端运行 codex --version 并完成安装。$detail",
            )
        }
        return version.substringAfter(' ').trim()
    }

    private fun runCommand(ssh: SSHClient, commandLine: String): ProbeResult {
        val session = ssh.startSession()
        return try {
            val command = session.exec(commandLine)
            try {
                command.join(PROBE_TIMEOUT_SECONDS, TimeUnit.SECONDS)
                if (command.isOpen) {
                    throw RemoteCodexUnavailableException("远端 Codex 预检超时")
                }
                ProbeResult(
                    exitStatus = command.exitStatus ?: -1,
                    stdout = command.inputStream.bufferedReader(Charsets.UTF_8).readText(),
                    stderr = command.errorStream.bufferedReader(Charsets.UTF_8).readText(),
                )
            } finally {
                runCatching { command.close() }
            }
        } finally {
            runCatching { session.close() }
        }
    }

    private data class ProbeResult(
        val exitStatus: Int,
        val stdout: String,
        val stderr: String,
    )

    companion object {
        private const val PROBE_TIMEOUT_SECONDS = 15L
    }
}

internal fun codexVersionCommand(platform: RemotePlatform): String = when (platform) {
    RemotePlatform.AUTO -> error("AUTO platform must be resolved before building a Codex command")
    RemotePlatform.POSIX -> "exec \"\${SHELL:-/bin/sh}\" -lc 'codex --version'"
    RemotePlatform.WINDOWS -> windowsCodexCommand("--version")
}

internal fun appServerCommand(platform: RemotePlatform): String = when (platform) {
    RemotePlatform.AUTO -> error("AUTO platform must be resolved before building a Codex command")
    RemotePlatform.POSIX ->
        "exec \"\${SHELL:-/bin/sh}\" -lc 'exec codex app-server --listen stdio://'"
    RemotePlatform.WINDOWS -> windowsCodexCommand("app-server --listen stdio://")
}

internal fun isRunningDaemon(stdout: String): Boolean = runCatching {
    val obj = kotlinx.serialization.json.Json.parseToJsonElement(stdout.trim()) as kotlinx.serialization.json.JsonObject
    obj["status"] == kotlinx.serialization.json.JsonPrimitive("running")
}.getOrDefault(false)

internal fun sharedCodexCommand(platform: RemotePlatform, probe: Boolean): String {
    val args = if (probe) "app-server daemon version" else "app-server proxy"
    return when (platform) {
        RemotePlatform.AUTO -> error("Resolve platform first")
        RemotePlatform.POSIX -> "exec \"\${SHELL:-/bin/sh}\" -lc 'exec codex $args'"
        RemotePlatform.WINDOWS -> windowsCodexCommand(args)
    }
}

// Only fixed arguments. Encoding preserves quotes through cmd and PowerShell login shells.
private fun windowsCodexCommand(arguments: String): String {
    val script = """
        ${'$'}ProgressPreference='SilentlyContinue'
        ${'$'}ErrorActionPreference='Stop'
        ${'$'}cli=Get-Command codex.exe,codex.cmd -CommandType Application -ErrorAction SilentlyContinue | Select-Object -First 1 -ExpandProperty Source
        if (-not ${'$'}cli) {
            ${'$'}package=Get-AppxPackage -Name OpenAI.Codex -ErrorAction SilentlyContinue | Select-Object -First 1
            if (${'$'}package) { ${'$'}cli=Join-Path ${'$'}package.InstallLocation 'app\resources\codex.exe' }
        }
        if (-not ${'$'}cli -or -not (Test-Path -LiteralPath ${'$'}cli -PathType Leaf)) {
            [Console]::Error.WriteLine('CODEX_NOT_FOUND')
            exit 127
        }
        & ${'$'}cli $arguments
        exit ${'$'}LASTEXITCODE
    """.trimIndent()
    val encoded = Base64.getEncoder().encodeToString(script.toByteArray(Charsets.UTF_16LE))
    return "powershell.exe -NoLogo -NoProfile -NonInteractive -EncodedCommand $encoded"
}

internal fun androidCompatibleSshConfig() = DefaultSecurityProviderConfig().apply {
    keyExchangeFactories = keyExchangeFactories.filterNot {
        it.name.contains("curve25519", ignoreCase = true)
    }
}
