package io.github.shajed99.straw.queue

import io.github.shajed99.straw.core.Clock

/**
 * Rate limits progress per task: events at most every [emitMs], database writes at most every
 * [persistMs]. The first update of a task does both. Thread-safe.
 */
class ProgressThrottle(
    private val clock: Clock,
    private val emitMs: Long = 500,
    private val persistMs: Long = 5_000,
) {
    data class Decision(val emit: Boolean, val persist: Boolean)

    private class Last(var emitAt: Long, var persistAt: Long)

    private val last = HashMap<Long, Last>()

    @Synchronized
    fun check(taskId: Long): Decision {
        val now = clock.nowMs()
        val l = last[taskId] ?: return Decision(emit = true, persist = true)
            .also { last[taskId] = Last(now, now) }
        val emit = now - l.emitAt >= emitMs
        val persist = now - l.persistAt >= persistMs
        if (emit) l.emitAt = now
        if (persist) l.persistAt = now
        return Decision(emit, persist)
    }

    /** Called when the task leaves DOWNLOADING or PROCESSING, so its next run starts fresh. */
    @Synchronized
    fun forget(taskId: Long) {
        last.remove(taskId)
    }
}
