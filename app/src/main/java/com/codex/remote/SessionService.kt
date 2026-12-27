package com.codex.remote

import android.app.*
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import kotlinx.coroutines.flow.MutableStateFlow

/** The Activity owns the SSH session. Keep its process visible while a user
 * is controlling a computer, including during a short switch to another app. */
class SessionService : Service() {
    override fun onBind(intent: Intent?) = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val manager = getSystemService(NotificationManager::class.java)
        val channel = "remote_session"
        manager.createNotificationChannel(NotificationChannel(channel, "远程连接", NotificationManager.IMPORTANCE_LOW))
        val back = PendingIntent.getActivity(this, 0,
            Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val note = Notification.Builder(this,channel)
            .setSmallIcon(R.drawable.ic_remote_session)
            .setContentTitle("Codex 随行 · 远程连接")
            .setContentText("轻触返回对话，可在远程状态中关闭后台保持")
            .setContentIntent(back).setOngoing(true).setOnlyAlertOnce(true)
            .setVisibility(Notification.VISIBILITY_PRIVATE).build()
        try {
            if (Build.VERSION.SDK_INT >= 29) {
                startForeground(44, note, ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE)
            } else startForeground(44, note)
            active.value = true
        } catch (_: RuntimeException) {
            stopSelf()
        }
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        active.value = false
        super.onDestroy()
    }

    companion object {
        internal val active = MutableStateFlow(false)
    }
}
