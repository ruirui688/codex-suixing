package com.codex.remote

import com.codex.remote.data.rpc.CodexRpcClient
import com.codex.remote.data.rpc.RpcException
import com.codex.remote.domain.AppUiState
import org.junit.Assert.*
import org.junit.Test

class ReadOnlyTest {
    @Test fun writerLockOnly() {
        assertTrue(RpcException("thread 1 already has an active writer", -32600).isActiveWriterConflict())
        assertFalse(RpcException("thread not found", -32600).isActiveWriterConflict())
        val s = AppUiState(selectedThreadId = "desktop", readOnlyThreadId = "desktop")
        assertTrue(s.isViewingSavedHistory())
        assertFalse(s.copy(selectedThreadId = null).isViewingSavedHistory())
        assertFalse(s.copy(selectedThreadId = "new").isViewingSavedHistory())
    }

    @Test fun firstHistoryPageHasNoCursor() {
        val args = CodexRpcClient.threadTurnsListParams("t", null)
        assertFalse(args.containsKey("cursor"))
        assertTrue(args.containsKey("limit"))
    }
}
