package io.github.shajed99.straw.queue

import io.github.shajed99.straw.bridge.TaskStatus
import io.github.shajed99.straw.bridge.TaskStatus.*
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** SRS-DL-03: only the moves in the SDD 8.4 table are allowed. */
class TaskStateMachineTest {
    private val table = mapOf(
        QUEUED to setOf(DOWNLOADING, PAUSED, CANCELLED),
        DOWNLOADING to setOf(PROCESSING, COMPLETED, PAUSED, WAITING_FOR_NETWORK, FAILED, CANCELLED, QUEUED),
        PROCESSING to setOf(COMPLETED, FAILED, CANCELLED, QUEUED),
        PAUSED to setOf(QUEUED, CANCELLED),
        WAITING_FOR_NETWORK to setOf(QUEUED, CANCELLED),
        FAILED to setOf(QUEUED, CANCELLED),
        COMPLETED to emptySet(),
        CANCELLED to emptySet(),
    )

    @Test fun everyPairMatchesTheTable() {
        for (from in TaskStatus.entries) for (to in TaskStatus.entries) {
            assertEquals("$from → $to", to in table.getValue(from), TaskStateMachine.canMove(from, to))
        }
    }

    @Test fun noStatusMovesToItself() {
        TaskStatus.entries.forEach { assertFalse(TaskStateMachine.canMove(it, it)) }
    }

    @Test fun terminalStatusesAreCompletedAndCancelled() {
        assertEquals(setOf(COMPLETED, CANCELLED), TaskStateMachine.terminal)
        TaskStateMachine.terminal.forEach { assertTrue(TaskStateMachine.allowed.getValue(it).isEmpty()) }
    }
}
