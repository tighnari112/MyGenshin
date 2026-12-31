package com.mygenshin.core.model

import java.util.concurrent.CancellationException

/**
 * Coroutine-safe equivalent of [runCatching] that always rethrows [CancellationException]
 * so structured concurrency and WorkManager/ViewModel cancellations are never swallowed.
 */
inline fun <T> suspendRunCatching(block: () -> T): Result<T> = try {
    Result.success(block())
} catch (ce: CancellationException) {
    throw ce
} catch (t: Throwable) {
    Result.failure(t)
}
