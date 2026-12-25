package com.mygenshin.core.genui.runtime

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.ceil

/**
 * Adaptive frame-rate scheduler for L2 reactive UI computation.
 *
 * Replaces any fixed tick-rate cap:
 * - Native Compose inputs update immediately at device refresh rate (60 / 90 / 120 Hz).
 * - Compute cadence dynamically adapts to [displayRefreshRateHz] and EMA of actual script
 *   execution time (`emaComputeMs`):
 *     * Fast scripts (<= 45% of 1 frame) execute with 0ms delay (true real-time)
 *     * Moderate scripts (<= 1.2 frames) coalesce to 1 frame tail-edge
 *     * Heavy scripts back off dynamically to `ceil(ema * 2.0)` (capped at 120ms)
 * - Strict latest-wins coalescing: rapid slider drags only compute the newest revision.
 */
class AdaptiveComputeScheduler(
    private val scope: CoroutineScope,
    displayRefreshRateHz: Float = 60f,
    private val emaAlpha: Double = 0.35,
    private val maxBackoffMs: Long = 120L,
) {
    private val safeHz: Double = displayRefreshRateHz.toDouble().coerceIn(30.0, 240.0)
    val frameBudgetMs: Double = 1000.0 / safeHz

    @Volatile
    var emaComputeMs: Double = 0.0
        private set

    private var scheduledJob: Job? = null
    private var inFlight: Boolean = false
    private var latestPendingRevision: Long = -1L
    private var pendingTask: (suspend (Long) -> Long)? = null

    fun computeRecommendedDelayMs(): Long {
        val ema = emaComputeMs
        return when {
            ema <= frameBudgetMs * 0.45 -> 0L
            ema <= frameBudgetMs * 1.2 -> ceil(frameBudgetMs).toLong()
            else -> ceil(ema * 2.0).toLong().coerceAtMost(maxBackoffMs)
        }
    }

    fun recordExecutionDuration(durationMs: Long) {
        val sample = durationMs.coerceAtLeast(0L).toDouble()
        emaComputeMs = if (emaComputeMs == 0.0) {
            sample
        } else {
            emaAlpha * sample + (1.0 - emaAlpha) * emaComputeMs
        }
    }

    /**
     * Schedules a latest-wins compute pass for [revision].
     * [block] receives the revision being executed and returns its execution duration in ms.
     */
    fun schedule(
        revision: Long,
        block: suspend (revision: Long) -> Long,
    ) {
        latestPendingRevision = revision
        pendingTask = block
        if (inFlight) {
            // Will automatically pick up latestPendingRevision right when current run completes
            return
        }
        scheduledJob?.cancel()
        val delayMs = computeRecommendedDelayMs()
        scheduledJob = scope.launch {
            if (delayMs > 0L) {
                delay(delayMs)
            }
            drainLatest()
        }
    }

    private suspend fun drainLatest() {
        while (true) {
            val rev = latestPendingRevision
            val task = pendingTask ?: return
            if (rev < 0L) return
            latestPendingRevision = -1L
            inFlight = true
            val durationMs = try {
                task(rev)
            } finally {
                inFlight = false
            }
            recordExecutionDuration(durationMs)
            if (latestPendingRevision < 0L) break
            val nextDelay = computeRecommendedDelayMs()
            if (nextDelay > 0L) delay(nextDelay)
        }
    }

    fun cancel() {
        scheduledJob?.cancel()
        scheduledJob = null
        latestPendingRevision = -1L
        pendingTask = null
        inFlight = false
    }
}
