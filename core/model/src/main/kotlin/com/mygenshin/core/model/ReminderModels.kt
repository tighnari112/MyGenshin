package com.mygenshin.core.model

enum class ReminderKind(val id: String, val notificationId: Int, val cooldownMillis: Long) {
    RESIN("resin", 4101, 4L * 3600_000L),
    TRANSFORMER("transformer", 4102, 24L * 3600_000L),
    HOME_COIN("home_coin", 4103, 12L * 3600_000L),
    EXPEDITION("expedition", 4104, 6L * 3600_000L),
}

data class GameReminderPrefs(
    val enabled: Boolean = false,
    val resinThreshold: Int = 180,
    val notifyTransformer: Boolean = true,
    val notifyHomeCoin: Boolean = true,
    val notifyExpeditions: Boolean = true,
) {
    val clampedResinThreshold: Int
        get() = resinThreshold.coerceIn(120, 200)
}

data class ReminderAlert(
    val kind: ReminderKind,
    val title: String,
    val body: String,
)

/**
 * Pure local decision engine that projects cached [DailyNote] timers to [nowMillis]
 * and determines which notifications are due without spamming within each cooldown window.
 */
object GameReminderEvaluator {

    fun evaluate(
        note: DailyNote,
        prefs: GameReminderPrefs,
        nowMillis: Long,
        lastNotifiedByKind: Map<String, Long> = emptyMap(),
    ): List<ReminderAlert> {
        if (!prefs.enabled) return emptyList()

        val live = ResinEstimator.estimate(note, nowMillis)
        val elapsedSeconds = ((nowMillis - note.fetchedAtMillis) / 1000L).coerceAtLeast(0L)
        val alerts = mutableListOf<ReminderAlert>()

        // 1. Original Resin threshold
        val threshold = prefs.clampedResinThreshold.coerceAtMost(live.maxResin)
        if (live.currentResin >= threshold && isCooledDown(ReminderKind.RESIN, nowMillis, lastNotifiedByKind)) {
            val statusText = if (live.isResinFull) {
                "原粹树脂已回满 (${live.currentResin}/${live.maxResin})，请及时消耗避免溢出"
            } else {
                "当前原粹树脂已达 ${live.currentResin}/${live.maxResin}（${live.resinRecoverySummary}）"
            }
            alerts += ReminderAlert(
                kind = ReminderKind.RESIN,
                title = if (live.isResinFull) "原粹树脂已满" else "原粹树脂即将满溢",
                body = statusText,
            )
        }

        // 2. Parametric Transformer (supports offline countdown projection via transformerRecoverySeconds)
        val transformerReady = note.transformerReached ||
            (note.transformerRecoverySeconds > 0L && elapsedSeconds >= note.transformerRecoverySeconds)
        if (prefs.notifyTransformer &&
            note.transformerObtained &&
            transformerReady &&
            isCooledDown(ReminderKind.TRANSFORMER, nowMillis, lastNotifiedByKind)
        ) {
            alerts += ReminderAlert(
                kind = ReminderKind.TRANSFORMER,
                title = "参量质变仪已就绪",
                body = "本周参量质变仪冷却已完毕，记得上线转化材料。",
            )
        }

        // 3. Serenitea Pot Home Coin (>= 95% full or full)
        if (prefs.notifyHomeCoin &&
            live.maxHomeCoin > 0 &&
            live.currentHomeCoin >= (live.maxHomeCoin * 0.95).toInt() &&
            isCooledDown(ReminderKind.HOME_COIN, nowMillis, lastNotifiedByKind)
        ) {
            alerts += ReminderAlert(
                kind = ReminderKind.HOME_COIN,
                title = "洞天宝钱即将存满",
                body = "尘歌壶洞天宝钱当前 ${live.currentHomeCoin}/${live.maxHomeCoin}，建议尽快领取。",
            )
        }

        // 4. Expeditions (all active expeditions finished)
        if (prefs.notifyExpeditions &&
            note.expeditions.isNotEmpty() &&
            isCooledDown(ReminderKind.EXPEDITION, nowMillis, lastNotifiedByKind)
        ) {
            val finishedCount = note.expeditions.count { exp ->
                exp.status.equals("Finished", ignoreCase = true) ||
                    (exp.remainedTimeSeconds - elapsedSeconds) <= 0L
            }
            if (finishedCount == note.expeditions.size) {
                alerts += ReminderAlert(
                    kind = ReminderKind.EXPEDITION,
                    title = "探索派遣全部完成",
                    body = "全部 $finishedCount 项探索派遣均已结束，可上线一键领取并重派。",
                )
            }
        }

        return alerts
    }

    private fun isCooledDown(
        kind: ReminderKind,
        nowMillis: Long,
        lastNotifiedByKind: Map<String, Long>,
    ): Boolean {
        val last = lastNotifiedByKind[kind.id] ?: 0L
        return last <= 0L || (nowMillis - last) >= kind.cooldownMillis
    }
}
