package com.codex.remote.data.ssh

import com.codex.remote.data.rpc.RpcTermination
import kotlinx.coroutines.runBlocking
import net.schmizz.concurrent.Promise
import net.schmizz.sshj.common.DisconnectReason
import net.schmizz.sshj.common.LoggerFactory
import net.schmizz.sshj.common.SSHPacket
import net.schmizz.sshj.connection.ConnectionException
import net.schmizz.sshj.connection.channel.direct.Signal
import org.junit.Assert.*
import org.junit.Test

class StreamEndTest {
    private val stdio = StreamEvidence(StreamEnd.EOF, shared = false, sshAlive = true)

    @Test fun confirmedSshDisconnectIsNotMislabeledAsProxyClosure() {
        val lost = stdio.copy(shared = true, sshReason = DisconnectReason.CONNECTION_LOST, wsCode = 1006)
        assertEquals("SSH 连接已中断", lost.explanation())
        assertEquals("SSH 连接已中断", stdio.copy(sshAlive = false).explanation())
    }

    @Test fun eofAloneIsNotProofOfSshLossOrProcessExit() {
        assertEquals("远端 Codex 已关闭输出流", stdio.explanation())
        assertEquals("远端 Codex 已退出（退出码 0）", stdio.copy(exitCode = 0).explanation())
        assertEquals("远端 Codex 已退出（退出码 7）", stdio.copy(exitCode = 7).explanation())
        assertEquals("远端 Codex 被终止（TERM）", stdio.copy(signal = Signal.TERM).explanation())
    }

    @Test fun proxyCarriesNumericStatusWithoutFreeFormReason() {
        val proxy = stdio.copy(shared = true, wsCode = 1001, wsRemote = true)
        assertEquals("共享代理连接已关闭（代码 1001）", proxy.explanation())
        assertEquals("共享代理已退出（退出码 3）", proxy.copy(exitCode = 3).explanation())
    }

    @Test fun parserAndWriteFailuresRemainDistinct() {
        assertEquals("无法解析远端 Codex 返回的数据", stdio.copy(kind = StreamEnd.PARSE).explanation())
        assertEquals("无法写入远端 Codex 通道", stdio.copy(kind = StreamEnd.WRITE).explanation())
        assertEquals("无法读取远端 Codex 通道", stdio.copy(kind = StreamEnd.READ).explanation())
    }

    @Test fun sharedSocketPreservesErrorInsteadOfReturningAnEmptyEof() {
        val socket = SharedRpcSocket(java.io.ByteArrayInputStream(byteArrayOf()), java.io.ByteArrayOutputStream())
        val failure = java.io.IOException("synthetic")
        socket.onError(failure)
        val actual = assertThrows(java.io.IOException::class.java) {
            kotlinx.coroutines.runBlocking { socket.read() }
        }
        assertSame(failure, actual)
    }

    @Test fun peerCloseCodeRemainsAvailableWhenReaderSeesEof() {
        val socket = SharedRpcSocket(java.io.ByteArrayInputStream(byteArrayOf()), java.io.ByteArrayOutputStream())
        socket.onClose(1001, "synthetic", true)
        assertNull(kotlinx.coroutines.runBlocking { socket.read() })
        assertEquals(1001, socket.closeCode)
        assertEquals(true, socket.closedByPeer)
    }

    @Test fun closingLocallyCannotCreateADrop() {
        val state = RpcTermination()
        assertFalse(state.ended)
        assertTrue(state.finish(null))
        assertFalse(state.finish("late EOF"))
        assertTrue(state.ended)
        assertNull(state.reason)
    }

    @Test fun subsequentEventsCannotOverwriteTheFirstCause() {
        val state = RpcTermination()
        assertTrue(state.finish("first"))
        assertFalse(state.finish("second"))
        assertFalse(state.finish(null))
        assertEquals("first", state.reason)
    }
}

class SshLatencySamplerTest {
    private fun promise() = Promise<SSHPacket, ConnectionException>(
        "global req for keepalive@openssh.com", ConnectionException.chainer, LoggerFactory.DEFAULT,
    )

    @Test fun successAndAnExplicitNegativeReplyBothCountAsRoundTrips() = runBlocking {
        val positive = SshLatencySampler({ true }, { promise().apply { deliver(SSHPacket()) } })
        val negative = SshLatencySampler({ true }, {
            promise().apply { deliverError(ConnectionException("Global request [$this] failed")) }
        })
        assertNotNull(positive.sample())
        assertNotNull(negative.sample())
    }

    @Test fun noNewProbeUntilLateResponseIsDrained() = runBlocking {
        val delayed = promise()
        var sent = 0
        val sampler = SshLatencySampler({ true }, {
            if (++sent == 1) delayed else promise().apply { deliver(SSHPacket()) }
        }, timeoutMs = 50L)
        assertNull(sampler.sample())
        assertNull(sampler.sample())
        assertEquals(1, sent)
        delayed.deliver(SSHPacket())
        assertNotNull(sampler.sample())
        assertEquals(2, sent)
    }

    @Test fun transportFailuresAndLocalCloseNeverCountAsReplies() = runBlocking {
        val failed = SshLatencySampler({ true }, {
            promise().apply { deliverError(ConnectionException("connection dropped")) }
        })
        val unavailable = SshLatencySampler({ false }, { error("Already closed") })
        val writeError = SshLatencySampler({ true }, { throw java.io.IOException("closed") })
        assertNull(failed.sample())
        assertNull(unavailable.sample())
        assertNull(writeError.sample())
    }
}
