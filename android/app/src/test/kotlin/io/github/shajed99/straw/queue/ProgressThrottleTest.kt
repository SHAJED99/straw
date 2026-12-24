package io.github.shajed99.straw.queue

import io.github.shajed99.straw.core.Clock
import org.junit.Assert.assertEquals
import org.junit.Test

class ProgressThrottleTest {
    private var now = 1_000L
    private val throttle = ProgressThrottle(Clock { now })

    private fun at(ms: Long, id: Long = 1): ProgressThrottle.Decision { now = ms; return throttle.check(id) }

    @Test fun firstUpdateEmitsAndPersists() {
        assertEquals(ProgressThrottle.Decision(emit = true, persist = true), at(1_000))
    }

    @Test fun emitsEvery500msPersistsEvery5s() {
        at(1_000)
        assertEquals(ProgressThrottle.Decision(false, false), at(1_499))
        assertEquals(ProgressThrottle.Decision(true, false), at(1_500))
        assertEquals(ProgressThrottle.Decision(false, false), at(1_900))
        assertEquals(ProgressThrottle.Decision(true, false), at(2_000))
        assertEquals(ProgressThrottle.Decision(true, true), at(6_000))
    }

    @Test fun tasksAreIndependentAndForgetResets() {
        at(1_000, id = 1)
        assertEquals(ProgressThrottle.Decision(true, true), at(1_100, id = 2))
        throttle.forget(1)
        assertEquals(ProgressThrottle.Decision(true, true), at(1_200, id = 1))
    }
}
