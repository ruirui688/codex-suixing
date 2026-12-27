package com.codex.remote

import android.content.Context
import android.net.wifi.WifiManager
import android.os.Build
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.staticCompositionLocalOf

/** A single Wi-Fi radio hint for every visible workspace. Never takes a CPU wake lock. */
internal class WifiLatencyMode(context: Context) {
    private val preferences = context.getSharedPreferences("session", 0)
    private val manager = context.applicationContext.getSystemService(WifiManager::class.java)
    private var lock: WifiManager.WifiLock? = null
    val enabled = mutableStateOf(preferences.getBoolean("lowLatency", true))
    private var active = false

    fun setEnabled(value: Boolean) {
        enabled.value = value
        preferences.edit().putBoolean("lowLatency", value).apply()
        update(active)
    }

    fun update(needed: Boolean) {
        active = needed
        if (Build.VERSION.SDK_INT < 29 || manager == null) return
        if (!needed || !enabled.value) {
            lock?.let { if (it.isHeld) runCatching { it.release() } }
            lock = null
        } else if (lock == null) {
            lock = runCatching {
                manager.createWifiLock(WifiManager.WIFI_MODE_FULL_LOW_LATENCY, "Suixing:interactive").apply {
                    setReferenceCounted(false)
                    acquire()
                }
            }.getOrNull()
        }
    }
}

internal val LocalWifiMode = staticCompositionLocalOf<WifiLatencyMode?> { null }
