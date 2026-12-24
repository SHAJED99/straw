package io.github.shajed99.straw.queue

import io.github.shajed99.straw.errors.ErrorCode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** SRS-DL-07: 3 retries after 5 s, 30 s and 2 min; only network errors. */
class RetryPolicyTest {
    @Test fun delaysThenGiveUp() {
        assertEquals(5L, RetryPolicy.delayFor(0))
        assertEquals(30L, RetryPolicy.delayFor(1))
        assertEquals(120L, RetryPolicy.delayFor(2))
        assertNull(RetryPolicy.delayFor(3))
        assertNull(RetryPolicy.delayFor(-1))
    }

    @Test fun onlyNetworkErrorsRetry() {
        assertTrue(RetryPolicy.isRetryable(ErrorCode.E05))
        ErrorCode.entries.filter { it != ErrorCode.E05 }.forEach { assertFalse(it.name, RetryPolicy.isRetryable(it)) }
    }
}
