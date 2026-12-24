package com.plong.core.common.coroutines

import kotlinx.coroutines.CancellationException

/**
 * Coroutine-safe replacement for Kotlin's [runCatching] that ALWAYS rethrows
 * [CancellationException] so structured concurrency cancellation is never swallowed (Phase 3C).
 */
inline fun <T> runCatchingCancellable(block: () -> T): Result<T> {
    return try {
        Result.success(block())
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (throwable: Throwable) {
        Result.failure(throwable)
    }
}
