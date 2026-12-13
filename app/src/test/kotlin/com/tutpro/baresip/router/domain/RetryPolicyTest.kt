package com.tutpro.baresip.router.domain

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException

class RetryPolicyTest {

    @Test
    fun retriesTransientFailuresAndSucceeds() = runTest {
        var attempts = 0
        val result = retryWithBackoff(
            config = RetryConfig(maxAttempts = 4, initialDelayMs = 10L, maxDelayMs = 50L)
        ) { attempt ->
            attempts = attempt
            if (attempt < 3) throw IOException("Temporary Wi-Fi drop")
            "connected"
        }
        assertEquals("connected", result)
        assertEquals(3, attempts)
    }

    @Test
    fun propagatesCancellationImmediately() = runTest {
        var attempts = 0
        var cancelled = false
        try {
            retryWithBackoff(
                config = RetryConfig(maxAttempts = 5, initialDelayMs = 10L)
            ) { attempt ->
                attempts = attempt
                throw CancellationException("User paused")
            }
        } catch (_: CancellationException) {
            cancelled = true
        }
        assertTrue(cancelled)
        assertEquals(1, attempts)
    }
}
