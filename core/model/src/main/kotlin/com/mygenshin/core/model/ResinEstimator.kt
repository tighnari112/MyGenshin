package com.mygenshin.core.model

import kotlin.math.floor

object ResinEstimator {
    const val SECONDS_PER_RESIN = 480L // 8 minutes per resin

    fun estimate(note: DailyNote, nowMillis: Long): LiveDailyNoteEstimate {
        val elapsedSeconds = ((nowMillis - note.fetchedAtMillis) / 1000L).coerceAtLeast(0L)
        val remainingFromSnapshot = note.resinRecoveryTimeSeconds.coerceAtLeast(0L)

        val (liveResin, remainingSeconds) = if (note.currentResin >= note.maxResin || remainingFromSnapshot == 0L) {
            note.currentResin.coerceAtLeast(note.maxResin) to 0L
        } else if (elapsedSeconds >= remainingFromSnapshot) {
            note.maxResin to 0L
        } else {
            val newRemaining = remainingFromSnapshot - elapsedSeconds
            val missingResin = ((newRemaining + SECONDS_PER_RESIN - 1) / SECONDS_PER_RESIN).toInt()
            val computedResin = (note.maxResin - missingResin).coerceIn(note.currentResin, note.maxResin)
            computedResin to newRemaining
        }

        val isFull = liveResin >= note.maxResin || remainingSeconds == 0L
        val fullAtMillis = if (isFull) nowMillis else nowMillis + remainingSeconds * 1000L

        // Estimate home coin recovery conservatively (linear interpolation toward max)
        val liveHomeCoin: Int
        val remainingCoinSec: Long
        if (note.currentHomeCoin >= note.maxHomeCoin || note.homeCoinRecoveryTimeSeconds <= 0L) {
            liveHomeCoin = note.currentHomeCoin.coerceAtMost(note.maxHomeCoin)
            remainingCoinSec = 0L
        } else if (elapsedSeconds >= note.homeCoinRecoveryTimeSeconds) {
            liveHomeCoin = note.maxHomeCoin
            remainingCoinSec = 0L
        } else {
            remainingCoinSec = note.homeCoinRecoveryTimeSeconds - elapsedSeconds
            val missing = (note.maxHomeCoin - note.currentHomeCoin).coerceAtLeast(0)
            val progress = elapsedSeconds.toDouble() / note.homeCoinRecoveryTimeSeconds.toDouble()
            liveHomeCoin = (note.currentHomeCoin + floor(missing * progress).toInt()).coerceIn(note.currentHomeCoin, note.maxHomeCoin)
        }

        return LiveDailyNoteEstimate(
            currentResin = liveResin,
            maxResin = note.maxResin,
            remainingResinSeconds = remainingSeconds,
            estimatedFullAtMillis = fullAtMillis,
            isResinFull = isFull,
            resinRecoverySummary = formatRecoverySummary(remainingSeconds),
            currentHomeCoin = liveHomeCoin,
            maxHomeCoin = note.maxHomeCoin,
            remainingHomeCoinSeconds = remainingCoinSec,
            syncedAgoText = formatSyncedAgo(elapsedSeconds),
        )
    }

    fun formatRecoverySummary(remainingSeconds: Long): String {
        if (remainingSeconds <= 0L) return "原粹树脂已回满"
        val totalMinutes = (remainingSeconds + 59L) / 60L
        val hours = totalMinutes / 60L
        val minutes = totalMinutes % 60L
        return when {
            hours > 0L && minutes > 0L -> "约 ${hours} 小时 ${minutes} 分钟回满"
            hours > 0L -> "约 ${hours} 小时回满"
            else -> "约 ${minutes.coerceAtLeast(1)} 分钟回满"
        }
    }

    fun formatDurationClock(remainingSeconds: Long): String {
        val clamped = remainingSeconds.coerceAtLeast(0L)
        val hours = clamped / 3600L
        val minutes = (clamped % 3600L) / 60L
        val seconds = clamped % 60L
        return "%02d:%02d:%02d".format(hours, minutes, seconds)
    }

    fun formatSyncedAgo(elapsedSeconds: Long): String = when {
        elapsedSeconds < 60L -> "刚刚同步"
        elapsedSeconds < 3600L -> "${elapsedSeconds / 60L} 分钟前同步"
        elapsedSeconds < 86400L -> "${elapsedSeconds / 3600L} 小时前同步"
        else -> "${elapsedSeconds / 86400L} 天前同步"
    }
}
