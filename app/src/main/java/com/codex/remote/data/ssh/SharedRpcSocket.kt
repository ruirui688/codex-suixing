package com.codex.remote.data.ssh

import java.io.InputStream
import java.io.OutputStream
import java.net.Socket
import java.net.URI
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.channels.trySendBlocking
import org.java_websocket.client.WebSocketClient
import org.java_websocket.handshake.ServerHandshake

/** WebSocket framing over an authenticated SSH exec channel. No local listener or TCP connection. */
internal class SharedRpcSocket(source: InputStream, sink: OutputStream) :
    WebSocketClient(URI("ws://localhost/")) {
    private val incoming = Channel<String>(512)
    @Volatile var closeCode: Int? = null
        private set
    @Volatile var closedByPeer: Boolean? = null
        private set

    init {
        connectionLostTimeout = 0
        setSocket(object : Socket() {
            override fun isConnected() = true
            override fun getInputStream() = source
            override fun getOutputStream() = sink
            override fun setTcpNoDelay(on: Boolean) = Unit
            override fun setReuseAddress(on: Boolean) = Unit
            override fun close() {
                runCatching { sink.close() }
                runCatching { source.close() }
                super.close()
            }
        })
    }

    suspend fun read(): String? {
        val result = incoming.receiveCatching()
        result.exceptionOrNull()?.let { throw it }
        return result.getOrNull()
    }

    override fun onOpen(handshakedata: ServerHandshake) = Unit
    override fun onClose(code: Int, reason: String, remote: Boolean) {
        closedByPeer = remote
        closeCode = code
        incoming.close()
    }
    override fun onError(ex: Exception) { incoming.close(ex) }
    override fun onMessage(message: String) {
        // WebSocketClient invokes this on its reader thread. Apply backpressure
        // during a burst instead of disconnecting when Android resumes.
        incoming.trySendBlocking(message)
    }

    fun stopReading() {
        incoming.cancel()
        close()
    }
}
