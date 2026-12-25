package io.github.shajed99.straw.engine

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Keeps yt-dlp processes and an engine swap apart (SRS-ENG-05). Every process runs inside [use];
 * [exclusive] stops new ones from starting, waits for running ones to end, then runs the swap.
 * EngineManager waits for an idle queue before [exclusive], so a task that starts meanwhile waits
 * here instead of deadlocking the swap.
 */
class EngineGate {
    private data class State(val swapping: Boolean, val active: Int)

    private val state = MutableStateFlow(State(swapping = false, active = 0))
    private val swaps = Mutex()

    suspend fun <T> use(block: suspend () -> T): T {
        while (true) {
            val s = state.first { !it.swapping }
            if (state.compareAndSet(s, s.copy(active = s.active + 1))) break
        }
        try {
            return block()
        } finally {
            while (true) {
                val s = state.value
                if (state.compareAndSet(s, s.copy(active = s.active - 1))) break
            }
        }
    }

    suspend fun <T> exclusive(block: suspend () -> T): T = swaps.withLock {
        while (true) {
            val s = state.value
            if (state.compareAndSet(s, s.copy(swapping = true))) break
        }
        try {
            state.first { it.active == 0 }
            block()
        } finally {
            while (true) {
                val s = state.value
                if (state.compareAndSet(s, s.copy(swapping = false))) break
            }
        }
    }

    val swapping: Boolean get() = state.value.swapping
}
