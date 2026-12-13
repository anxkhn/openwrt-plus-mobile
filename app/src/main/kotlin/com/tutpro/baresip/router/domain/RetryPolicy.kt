package com.tutpro.baresip.router.domain

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlin.math.min

data class RetryConfig(
    val maxAttempts: Int = 4,
    val initialDelayMs: Long = 1_500L,
    val maxDelayMs: Long = 15_000L,
    val factor: Double = 2.0
)

suspend fun <T> retryWithBackoff(
    config: RetryConfig = RetryConfig(),
    shouldRetry: (Throwable) -> Boolean = { true },
    onRetry: suspend (attempt: Int, error: Throwable, nextDelayMs: Long) -> Unit = { _, _, _ -> },
    block: suspend (attempt: Int) -> T
): T {
    require(config.maxAttempts >= 1) { "maxAttempts must be >= 1" }
    var currentDelay = config.initialDelayMs
    var lastError: Throwable? = null

    for (attempt in 1..config.maxAttempts) {
        try {
            return block(attempt)
        } catch (ce: CancellationException) {
            throw ce
        } catch (t: Throwable) {
            lastError = t
            if (attempt >= config.maxAttempts || !shouldRetry(t)) {
                throw t
            }
            val delayMs = min(currentDelay, config.maxDelayMs)
            onRetry(attempt, t, delayMs)
            delay(delayMs)
            currentDelay = min((currentDelay * config.factor).toLong(), config.maxDelayMs)
        }
    }
    throw lastError ?: IllegalStateException("Retry exhausted without exception")
}
