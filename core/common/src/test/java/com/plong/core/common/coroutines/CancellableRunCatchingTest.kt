package com.plong.core.common.coroutines

import kotlinx.coroutines.CancellationException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CancellableRunCatchingTest {

    @Test(expected = CancellationException::class)
    fun runCatchingCancellable_alwaysRethrowsCancellationException() {
        runCatchingCancellable {
            throw CancellationException("scan cancelled by user")
        }
    }

    @Test
    fun runCatchingCancellable_capturesNonCancellationFailuresAndSuccessValues() {
        val failure = runCatchingCancellable {
            throw SecurityException("permission revoked")
        }
        assertTrue(failure.isFailure)
        assertTrue(failure.exceptionOrNull() is SecurityException)

        val success = runCatchingCancellable { 42 }
        assertTrue(success.isSuccess)
        assertEquals(42, success.getOrNull())
    }
}
