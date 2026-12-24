package io.github.shajed99.straw.queue

import io.github.shajed99.straw.errors.ErrorCode

/** Network retries: 3 tries after waits of 5 s, 30 s and 2 min, then Failed (SRS-DL-07). */
object RetryPolicy {
    val delaysSec = listOf(5L, 30L, 120L)

    /** Only network errors are retried; ErrorMapper maps timeouts to E05. */
    fun isRetryable(code: ErrorCode): Boolean = code == ErrorCode.E05

    /** Wait before retry number [attempt] + 1, or null when all retries are used. */
    fun delayFor(attempt: Int): Long? = delaysSec.getOrNull(attempt)
}
