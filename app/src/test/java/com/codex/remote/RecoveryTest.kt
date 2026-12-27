package com.codex.remote

import com.codex.remote.domain.*
import com.codex.remote.ui.screens.configWarningSummary
import com.codex.remote.ui.screens.configWarningDetail
import org.junit.Assert.*
import org.junit.Test

class RecoveryTest {
    private val host = SavedConnection(id = "a", name = "PC", host = "example.invalid", username = "demo",
        authType = AuthType.PHONE, hostKeyFingerprint = "saved")
    private val dropped = AppUiState(activeConnection = host, connectionStatus = ConnectionStatus.ERROR)

    @Test fun onlyKnownAndSelectedHostMayResume() {
        assertTrue(dropped.mayRecover("a"))
        assertFalse(dropped.mayRecover("b"))
        assertFalse(dropped.copy(activeConnection = null).mayRecover("a"))
        assertFalse(dropped.copy(activeConnection = host.copy(hostKeyFingerprint = "")).mayRecover("a"))
        assertFalse(dropped.copy(pendingHostKeyFingerprint = "new").mayRecover("a"))
        assertFalse(dropped.copy(showConnections = true).mayRecover("a"))
        assertFalse(dropped.copy(showConnectionEditor = true).mayRecover("a"))
        assertFalse(dropped.copy(connectionStatus = ConnectionStatus.DISCONNECTED).mayRecover("a"))
        assertFalse(dropped.copy(connectionStatus = ConnectionStatus.CONNECTING).mayRecover("a"))
    }

    @Test fun onlyRunningAndEnabledServiceMaintainsTheBackgroundSession() {
        val list = dropped.copy(showConnections = true, backgroundActive = true)
        assertTrue(list.mayRecover("a"))
        assertFalse(list.copy(backgroundEnabled = false).mayRecover("a"))
        assertFalse(list.copy(backgroundActive = false).mayRecover("a"))
        assertFalse(list.copy(showConnectionEditor = true).mayRecover("a"))
        assertFalse(list.copy(pendingHostKeyFingerprint = "new").mayRecover("a"))
        assertFalse(list.mayRecover("b"))
    }

    @Test fun configurationNoticeNeverMasksOtherWarnings() {
        assertEquals("电脑端有 2 项配置未生效", configWarningSummary(
            "Codex is ignoring 2 unrecognized configuration settings. Check for typos or deprecated settings."))
        assertNull(configWarningSummary("SSH 连接已断开，请重新连接电脑。"))
        assertNull(configWarningSummary("SSH 主机密钥已变更"))
        val raw = "disable_response_storage and network_access"
        val detail = configWarningDetail(raw)
        assertTrue(detail.contains("响应存储") && detail.contains("网络访问") && detail.endsWith(raw))
    }
}
