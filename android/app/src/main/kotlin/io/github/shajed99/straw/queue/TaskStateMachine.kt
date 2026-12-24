package io.github.shajed99.straw.queue

import io.github.shajed99.straw.bridge.TaskStatus
import io.github.shajed99.straw.bridge.TaskStatus.CANCELLED
import io.github.shajed99.straw.bridge.TaskStatus.COMPLETED
import io.github.shajed99.straw.bridge.TaskStatus.DOWNLOADING
import io.github.shajed99.straw.bridge.TaskStatus.FAILED
import io.github.shajed99.straw.bridge.TaskStatus.PAUSED
import io.github.shajed99.straw.bridge.TaskStatus.PROCESSING
import io.github.shajed99.straw.bridge.TaskStatus.QUEUED
import io.github.shajed99.straw.bridge.TaskStatus.WAITING_FOR_NETWORK

/** Allowed task status moves (SRS-DL-03, table in SDD 8.4). */
object TaskStateMachine {
    val allowed: Map<TaskStatus, Set<TaskStatus>> = mapOf(
        QUEUED to setOf(DOWNLOADING, PAUSED, CANCELLED),
        DOWNLOADING to setOf(PROCESSING, COMPLETED, PAUSED, WAITING_FOR_NETWORK, FAILED, CANCELLED, QUEUED),
        PROCESSING to setOf(COMPLETED, FAILED, CANCELLED, QUEUED),
        PAUSED to setOf(QUEUED, CANCELLED),
        WAITING_FOR_NETWORK to setOf(QUEUED, CANCELLED),
        FAILED to setOf(QUEUED, CANCELLED),
        COMPLETED to emptySet(),
        CANCELLED to emptySet(),
    )

    /** Statuses that never change again (SRS glossary: Completed or Cancelled). */
    val terminal: Set<TaskStatus> = setOf(COMPLETED, CANCELLED)

    /** Statuses in which a task holds a worker slot. */
    val running: Set<TaskStatus> = setOf(DOWNLOADING, PROCESSING)

    fun canMove(from: TaskStatus, to: TaskStatus): Boolean = to in allowed.getValue(from)
}
