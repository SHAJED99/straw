package io.github.shajed99.straw.queue

import io.github.shajed99.straw.bridge.TaskEvent
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow

/**
 * Task events for Flutter and notifications. Never suspends the sender: when a slow collector
 * falls 64 events behind, the oldest are dropped. Status changes are also in Room, so a dropped
 * event is repaired by the next snapshot.
 */
class TaskEventBus {
    private val flow = MutableSharedFlow<TaskEvent>(
        extraBufferCapacity = 64,
        onBufferOverflow = BufferOverflow.DROP_OLDEST,
    )
    val events: SharedFlow<TaskEvent> = flow.asSharedFlow()

    fun emit(event: TaskEvent) {
        flow.tryEmit(event)
    }
}
