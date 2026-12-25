package com.mygenshin.app.worker

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.mygenshin.app.AppContainer
import com.mygenshin.app.MyGenshinApplication
import kotlinx.coroutines.flow.first
import java.time.LocalDate
import java.time.ZoneId
import java.util.concurrent.TimeUnit

class MiyousheAutoSignInWorker(
    appContext: Context,
    workerParams: WorkerParameters,
) : CoroutineWorker(appContext, workerParams) {

    override suspend fun doWork(): Result {
        val app = applicationContext as? MyGenshinApplication ?: return Result.success()
        MiyousheAutoSignInScheduler.runIfDue(app.container, force = false)
        return Result.success()
    }
}

object MiyousheAutoSignInScheduler {
    private const val UNIQUE_WORK_NAME = "mygenshin_miyoushe_daily_auto_signin"
    private val SHANGHAI_ZONE: ZoneId = ZoneId.of("Asia/Shanghai")

    fun todayDateCn(): String = LocalDate.now(SHANGHAI_ZONE).toString()

    fun syncSchedule(context: Context, enabled: Boolean) {
        val workManager = WorkManager.getInstance(context.applicationContext)
        if (!enabled) {
            workManager.cancelUniqueWork(UNIQUE_WORK_NAME)
            return
        }
        val constraints = Constraints.Builder()
            .setRequiredNetworkType(NetworkType.CONNECTED)
            .build()
        val request = PeriodicWorkRequestBuilder<MiyousheAutoSignInWorker>(6, TimeUnit.HOURS)
            .setConstraints(constraints)
            .build()
        workManager.enqueueUniquePeriodicWork(
            UNIQUE_WORK_NAME,
            ExistingPeriodicWorkPolicy.UPDATE,
            request,
        )
    }

    suspend fun runIfDue(container: AppContainer, force: Boolean = false): String? {
        val prefs = container.preferencesStore.autoSignInPrefs.first()
        if (!prefs.enabled && !force) return null

        val today = todayDateCn()
        val alreadySucceededToday = prefs.lastRunDate == today &&
            prefs.lastResultSummary.isNotBlank() &&
            !prefs.lastResultSummary.contains("需验证") &&
            !prefs.lastResultSummary.contains("失败")
        if (!force && alreadySucceededToday) {
            return prefs.lastResultSummary
        }

        val outcomes = container.playerDataRepository.performAutoSignInAllAccounts()
        if (outcomes.isEmpty()) return null

        val successCount = outcomes.count { it.second.success }
        val verifyCount = outcomes.count { it.second.needsVerification }
        val summary = when {
            outcomes.size == 1 -> {
                val res = outcomes.first().second
                when {
                    res.success -> res.message
                    res.needsVerification -> "需验证：请在「今日」页完成安全验证"
                    else -> "失败：${res.message}"
                }
            }
            verifyCount > 0 -> "已签 $successCount/${outcomes.size} 个账号（$verifyCount 个需验证）"
            successCount == outcomes.size -> "已签 $successCount/${outcomes.size} 个账号"
            else -> "已签 $successCount/${outcomes.size} 个账号（部分失败）"
        }
        container.preferencesStore.saveAutoSignInResult(
            date = today,
            summary = summary,
            runAtMillis = System.currentTimeMillis(),
        )
        return summary
    }
}
