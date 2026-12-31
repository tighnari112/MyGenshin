package com.mygenshin.app.service

import android.Manifest
import android.app.ForegroundServiceStartNotAllowedException
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import com.mygenshin.app.MainActivity

class AiStreamKeepAliveService : Service() {
    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        starting = false
        try {
            // A short request may already have ended while Android was creating this service.
            startForeground(
                NOTIFICATION_ID,
                notification(status ?: "生成回复中…"),
                ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC,
            )
            active = this
            if (status == null) finishStream()
        } catch (_: RuntimeException) {
            finishStream()
        }
        return START_NOT_STICKY
    }

    override fun onTimeout(startId: Int, fgsType: Int) {
        timedOut = true
        finishStream()
    }

    private fun finishStream() {
        starting = false
        if (active === this) active = null
        try {
            stopForeground(STOP_FOREGROUND_REMOVE)
        } catch (_: RuntimeException) {
            // Still request shutdown if the foreground notification has already been revoked.
        }
        try {
            stopSelf()
        } catch (_: RuntimeException) {
            // The system may already have stopped the service.
        }
    }

    override fun onDestroy() {
        starting = false
        if (active === this) active = null
        super.onDestroy()
    }

    private fun notification(text: String): Notification =
        Notification.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_notify_chat)
            .setContentTitle("MyGenshin 助手正在分析…")
            .setContentText(text)
            .setContentIntent(
                PendingIntent.getActivity(
                    this, 0, Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
                    PendingIntent.FLAG_IMMUTABLE,
                ),
            )
            .setForegroundServiceBehavior(Notification.FOREGROUND_SERVICE_IMMEDIATE)
            .setOnlyAlertOnce(true)
            .setOngoing(true)
            .build()

    companion object {
        private const val CHANNEL_ID = "assistant_stream"
        private const val NOTIFICATION_ID = 41001

        // Serialize requests with service lifecycle callbacks. Never start a second service for updates.
        private var active: AiStreamKeepAliveService? = null
        private var starting = false
        private var timedOut = false
        private var status: String? = null

        fun startOrUpdate(context: Context, statusText: String) {
            val app = context.applicationContext
            context.mainExecutor.execute {
                try {
                    if (timedOut) return@execute
                    val manager = app.getSystemService(NotificationManager::class.java) ?: return@execute
                    status = statusText
                    val canShowNotif = (
                        Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
                            app.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
                        ) && manager.areNotificationsEnabled() &&
                        manager.getNotificationChannel(CHANNEL_ID)?.importance != NotificationManager.IMPORTANCE_NONE
                    val service = active
                    if (service != null) {
                        if (canShowNotif) {
                            manager.notify(NOTIFICATION_ID, service.notification(statusText))
                        }
                    } else if (!starting) {
                        manager.createNotificationChannel(
                            NotificationChannel(CHANNEL_ID, "助手流式回复", NotificationManager.IMPORTANCE_LOW),
                        )
                        starting = app.startForegroundService(Intent(app, AiStreamKeepAliveService::class.java)) != null
                    }
                } catch (_: ForegroundServiceStartNotAllowedException) {
                    starting = false
                } catch (_: RuntimeException) {
                    starting = false
                }
            }
        }

        fun stop(context: Context) {
            context.mainExecutor.execute {
                status = null
                timedOut = false
                starting = false
                active?.finishStream()
            }
        }
    }
}
