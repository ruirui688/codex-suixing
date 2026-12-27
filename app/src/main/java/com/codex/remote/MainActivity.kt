// Modified for Codex Suixing, based on Codex Remote for Android v0.1.2.
package com.codex.remote

import android.app.NotificationManager
import android.content.Intent
import android.net.ConnectivityManager
import android.net.Network
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.compose.BackHandler
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.collectAsState
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.flow.combine
import com.codex.remote.ui.CodexRemoteApp
import com.codex.remote.ui.theme.CodexRemoteTheme
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
class MainActivity : ComponentActivity() {
    private val appViewModel by viewModels<DeviceSessions>()
    private val notificationPermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) { }
    private val wifi by lazy { WifiLatencyMode(applicationContext) }
    private var visible = false
    private var serviceRequested = false
    private val networkListener = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) {
            lifecycleScope.launch { appViewModel.networkAvailable() }
        }
    }

    private fun syncService() {
        val state = appViewModel.current.value.state.value
        val needed = state.backgroundEnabled && appViewModel.statuses.value.needsService()
        val intent = Intent(this,SessionService::class.java)
        if (!needed) {
            if (serviceRequested || SessionService.active.value) stopService(intent)
            serviceRequested = false
        } else if (visible && !serviceRequested) {
            serviceRequested = runCatching { startForegroundService(intent) != null }.getOrDefault(false)
            val preferences = getSharedPreferences("session",0)
            if (serviceRequested && Build.VERSION.SDK_INT >= 33 &&
                !getSystemService(NotificationManager::class.java).areNotificationsEnabled() &&
                !preferences.getBoolean("askedForNotifications",false)) {
                preferences.edit().putBoolean("askedForNotifications",true).apply()
                notificationPermission.launch(android.Manifest.permission.POST_NOTIFICATIONS)
            }
        }
    }

    override fun onStart() {
        super.onStart()
        visible = true
        wifi.update(appViewModel.statuses.value.any { it.value.status == com.codex.remote.domain.ConnectionStatus.CONNECTED })
        appViewModel.setForeground(true)
        serviceRequested = SessionService.active.value
        syncService()
    }

    override fun onStop() {
        visible = false
        wifi.update(false)
        appViewModel.setForeground(false)
        super.onStop()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        runCatching { getSystemService(ConnectivityManager::class.java).registerDefaultNetworkCallback(networkListener) }
        lifecycleScope.launch {
            SessionService.active.collect { appViewModel.backgroundChanged(it) }
        }
        lifecycleScope.launch {
            combine(appViewModel.current.flatMapLatest { it.state }, appViewModel.statuses) { state, hosts ->
                state.backgroundEnabled && hosts.needsService()
            }
                .distinctUntilChanged().collect { syncService() }
        }
        lifecycleScope.launch {
            appViewModel.statuses.map { hosts -> hosts.values.any { it.status == com.codex.remote.domain.ConnectionStatus.CONNECTED } }
                .distinctUntilChanged().collect { wifi.update(it && visible) }
        }
        setContent {
            CodexRemoteTheme {
                val state = appViewModel.current.collectAsState().value.state.collectAsState().value
                BackHandler(enabled = !state.showConnections && state.backgroundEnabled &&
                    appViewModel.statuses.collectAsState().value.needsService()) {
                    moveTaskToBack(true)
                }
                androidx.compose.runtime.CompositionLocalProvider(LocalWifiMode provides wifi) {
                    CodexRemoteApp(appViewModel)
                }
            }
        }
    }

    override fun onDestroy() {
        runCatching { getSystemService(ConnectivityManager::class.java).unregisterNetworkCallback(networkListener) }
        if (isFinishing) stopService(Intent(this, SessionService::class.java))
        super.onDestroy()
    }
}
