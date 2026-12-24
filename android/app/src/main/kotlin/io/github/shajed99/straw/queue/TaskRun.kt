package io.github.shajed99.straw.queue

import io.github.shajed99.straw.errors.StrawError
import io.github.shajed99.straw.storage.FinalFile

/**
 * One run of one task, as the scheduler sees it (SDD 7.4). The pipeline's TaskRunner implements it.
 * [run] throws CancellationException when the scheduler stops it (pause, cancel, network, system).
 */
fun interface TaskRun {
    suspend fun run(): TaskOutcome
}

sealed interface TaskOutcome {
    data class Completed(val file: FinalFile, val thumbnailPath: String?) : TaskOutcome
    data class Failed(val error: StrawError) : TaskOutcome
}
