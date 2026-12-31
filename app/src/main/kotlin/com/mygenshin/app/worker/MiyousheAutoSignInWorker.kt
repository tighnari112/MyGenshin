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
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.time.LocalDate
import java.time.ZoneId
import java.util.concurrent.TimeUnit

class MiyousheAutoSignInWorker(
    appContext: Context,
    workerParams: WorkerParameters,
) : CoroutineWorker(appContext, workerParams) {

    override suspend fun doWork(): Result {
        val app = applicationContext as? MyGenshinApplication ?: return Result.success()
        val outcome = MiyousheAutoSignInScheduler.runIfDueWithStatus(app.container, force = false)
        return if (outcome.shouldRetry && runAttemptCount < 3) Result.retry() else Result.success()
    }
}

data class AutoSignInRunOutcome(
    val summary: String? = null,
    val shouldRetry: Boolean = false,
)

object MiyousheAutoSignInScheduler {
    private const val UNIQUE_WORK_NAME = "mygenshin_miyoushe_daily_auto_signin"
    private val SHANGHAI_ZONE: ZoneId = ZoneId.of("Asia/Shanghai")
    private val runMutex = Mutex()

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

    suspend fun runIfDue(container: AppContainer, force: Boolean = false): String? =
        runIfDueWithStatus(container, force).summary

    suspend fun runIfDueWithStatus(
        container: AppContainer,
        force: Boolean = false,
    ): AutoSignInRunOutcome = runMutex.withLock {
        val prefs = container.preferencesStore.autoSignInPrefs.first()
        if (!prefs.enabled && !force) return@withLock AutoSignInRunOutcome()

        val today = todayDateCn()
        val currentUids = container.accountRepository.observeAccounts().first()
            .map { it.activeGameUid }
            .filter { it.isNotBlank() }
            .toSet()
        if (currentUids.isEmpty()) return@withLock AutoSignInRunOutcome()

        val persistedCompletedUids = container.preferencesStore.getCompletedSignInUidsForDate(today)
        val allCurrentUidsCompleted = persistedCompletedUids.isNotEmpty() && currentUids.all { it in persistedCompletedUids }
        if (!force && allCurrentUidsCompleted) {
            return@withLock AutoSignInRunOutcome(
                summary = prefs.lastResultSummary.ifBlank { "今日已完成自动签到" },
                shouldRetry = false,
            )
        }

        val outcomes = container.playerDataRepository.performAutoSignInAllAccounts()
        if (outcomes.isEmpty()) return@withLock AutoSignInRunOutcome()

        val successUids = outcomes.filter { it.second.success }.map { it.first.activeGameUid }.toSet()
        val successCount = successUids.size
        val verifyCount = outcomes.count { it.second.needsVerification }
        val nonVerifyFailures = outcomes.count { !it.second.success && !it.second.needsVerification }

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
            completedUids = successUids,
        )
        AutoSignInRunOutcome(
            summary = summary,
            shouldRetry = nonVerifyFailures > 0,
        )
    }
}
