package com.mygenshin.app.worker

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.mygenshin.app.AppContainer
import com.mygenshin.app.MainActivity
import com.mygenshin.app.MyGenshinApplication
import com.mygenshin.core.model.GameReminderEvaluator
import com.mygenshin.core.model.GameReminderPrefs
import com.mygenshin.core.model.ReminderAlert
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.concurrent.TimeUnit

class GameReminderWorker(
    appContext: Context,
    workerParams: WorkerParameters,
) : CoroutineWorker(appContext, workerParams) {

    override suspend fun doWork(): Result {
        val app = applicationContext as? MyGenshinApplication ?: return Result.success()
        GameReminderScheduler.evaluateAndNotify(applicationContext, app.container)
        return Result.success()
    }
}

object GameReminderScheduler {
    private const val UNIQUE_WORK_NAME = "mygenshin_local_game_reminders"
    private const val CHANNEL_ID = "mygenshin_game_reminders"
    private const val CHANNEL_NAME = "原粹树脂与日常提醒"
    private const val REFRESH_STALE_THRESHOLD_MS = 25L * 60_000L
    private val checkMutex = Mutex()

    fun syncSchedule(context: Context, prefs: GameReminderPrefs) {
        val workManager = WorkManager.getInstance(context.applicationContext)
        if (!prefs.enabled) {
            workManager.cancelUniqueWork(UNIQUE_WORK_NAME)
            return
        }
        ensureChannel(context)
        val constraints = Constraints.Builder()
            .setRequiredNetworkType(NetworkType.NOT_REQUIRED)
            .build()
        val request = PeriodicWorkRequestBuilder<GameReminderWorker>(30, TimeUnit.MINUTES)
            .setConstraints(constraints)
            .build()
        workManager.enqueueUniquePeriodicWork(
            UNIQUE_WORK_NAME,
            ExistingPeriodicWorkPolicy.UPDATE,
            request,
        )
    }

    suspend fun evaluateAndNotify(context: Context, container: AppContainer): Int = checkMutex.withLock {
        val prefs = container.preferencesStore.reminderPrefs.first()
        if (!prefs.enabled) return@withLock 0

        val account = container.accountRepository.observeActiveAccount().first() ?: return@withLock 0
        val uid = account.activeGameUid
        var note = container.playerDataRepository.observeDailyNote(uid).first()

        // Best-effort refresh if cache is missing or older than 25 minutes; offline projection still works if network fails
        val now = System.currentTimeMillis()
        if (note == null || (now - note.fetchedAtMillis) >= REFRESH_STALE_THRESHOLD_MS) {
            try {
                container.playerDataRepository.refreshDailyNote(force = false)
                note = container.playerDataRepository.observeDailyNote(uid).first()
            } catch (ce: kotlinx.coroutines.CancellationException) {
                throw ce
            } catch (_: Throwable) {
                // Fall back to local ResinEstimator projection on cached DailyNote
            }
        }
        val activeNote = note ?: return@withLock 0

        val lastStamps = container.preferencesStore.getReminderLastNotifiedStamps()
        val alerts = GameReminderEvaluator.evaluate(
            note = activeNote,
            prefs = prefs,
            nowMillis = System.currentTimeMillis(),
            lastNotifiedByKind = lastStamps,
        )
        if (alerts.isEmpty()) return@withLock 0
        if (!canPostNotifications(context)) return@withLock 0

        ensureChannel(context)
        val postedAt = System.currentTimeMillis()
        var postedCount = 0
        alerts.forEach { alert ->
            if (postNotification(context, alert)) {
                container.preferencesStore.markReminderNotified(alert.kind.id, postedAt)
                postedCount++
            }
        }
        postedCount
    }

    private fun canPostNotifications(context: Context): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS,
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) return false
        }
        if (!NotificationManagerCompat.from(context).areNotificationsEnabled()) return false
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
        val channel = manager?.getNotificationChannel(CHANNEL_ID)
        return channel == null || channel.importance != NotificationManager.IMPORTANCE_NONE
    }

    private fun ensureChannel(context: Context) {
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
        if (manager.getNotificationChannel(CHANNEL_ID) == null) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                CHANNEL_NAME,
                NotificationManager.IMPORTANCE_DEFAULT,
            ).apply {
                description = "原粹树脂临近满溢、参量质变仪、洞天宝钱与探索派遣本地提醒"
            }
            manager.createNotificationChannel(channel)
        }
    }

    private fun postNotification(context: Context, alert: ReminderAlert): Boolean {
        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val pendingIntent = PendingIntent.getActivity(
            context,
            alert.kind.notificationId,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_popup_reminder)
            .setContentTitle(alert.title)
            .setContentText(alert.body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(alert.body))
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setAutoCancel(true)
            .setContentIntent(pendingIntent)
            .build()
        return try {
            NotificationManagerCompat.from(context).notify(alert.kind.notificationId, notification)
            true
        } catch (_: SecurityException) {
            false
        }
    }
}
