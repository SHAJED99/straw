package io.github.shajed99.straw.queue

import android.util.Log
import io.github.shajed99.straw.bridge.DownloadConfig
import io.github.shajed99.straw.bridge.TaskStage
import io.github.shajed99.straw.bridge.MediaKind
import io.github.shajed99.straw.bridge.TaskStatus
import io.github.shajed99.straw.data.TaskEntity
import io.github.shajed99.straw.data.TaskRepository
import io.github.shajed99.straw.errors.ErrorCode
import io.github.shajed99.straw.errors.StrawError
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Starts queued tasks while slots and the network allow (SDD 8.3; SRS-DL-02, 05, 06, 08, 13).
 *
 * Each running task is a child coroutine of [runUntilIdle]. Stopping a task cancels it; the
 * reason recorded in [stops] decides its next status. A task cancelled with no recorded reason
 * was stopped by the system (worker cancelled) and goes back to QUEUED.
 */
class TaskScheduler(
    private val repo: TaskRepository,
    private val config: StateFlow<DownloadConfig>,
    private val network: StateFlow<NetworkMonitor.State>,
    private val runnerFactory: (TaskEntity) -> TaskRun,
    private val notifier: TaskNotifier,
    /** Runs after a running task is cancelled: deletes its work dir and leftovers (SRS-DL-12). */
    private val onCancelled: suspend (Long) -> Unit = {},
    /** Runs when a finished task is stored: what it still has in its work dir is no longer needed. */
    private val onCompleted: suspend (Long) -> Unit = {},
    /** Runs before a task starts while none is running: the engine may be replaced here (SRS-ENG-07). */
    private val beforeStart: suspend () -> Unit = {},
) {
    sealed interface IdleReason {
        data object Empty : IdleReason
        data class WaitingForNetwork(val unmetered: Boolean) : IdleReason
    }

    private enum class Stop(val next: TaskStatus) {
        PAUSE(TaskStatus.PAUSED),
        CANCEL(TaskStatus.CANCELLED),
        NETWORK(TaskStatus.WAITING_FOR_NETWORK),
        SYSTEM(TaskStatus.QUEUED),
    }

    private val lock = Any()
    private val running = HashMap<Long, Job>()       // guarded by lock
    private val stops = HashMap<Long, Stop>()        // guarded by lock
    private var accepting = false                    // guarded by lock

    private val busy = MutableStateFlow(false)

    /** True while any task is DOWNLOADING or PROCESSING here. */
    val isBusy: StateFlow<Boolean> = busy.asStateFlow()

    /**
     * True when a running loop will pick up new work by itself, so QueueStarter need not enqueue
     * another worker. The loop closes this before its last check for work, so a task inserted
     * before this call returns false is always seen by either the loop or the next worker.
     */
    fun offer(): Boolean = synchronized(lock) { accepting }

    /**
     * Runs until nothing can run. Never returns while a task is running. Cancellation (worker
     * stopped by the system) moves running tasks back to QUEUED and is rethrown.
     */
    suspend fun runUntilIdle(): IdleReason = coroutineScope {
        val wake = Channel<Unit>(Channel.CONFLATED)
        val watcher = launch {
            merge(repo.changes, config.map { }, network.map { }).collect { wake.trySend(Unit) }
        }
        synchronized(lock) { accepting = true }
        try {
            while (true) {
                wake.receive()
                val idle = step(this, wake) ?: continue
                // About to go idle: stop accepting, then look once more for work added meanwhile.
                synchronized(lock) { accepting = false }
                if (network.value.allows(config.value.wifiOnly) && repo.hasWork()) {
                    synchronized(lock) { accepting = true }
                    wake.trySend(Unit)
                    continue
                }
                return@coroutineScope idle
            }
            @Suppress("UNREACHABLE_CODE")
            error("unreachable")
        } finally {
            synchronized(lock) { accepting = false }
            watcher.cancel()
        }
    }

    /**
     * Stops a running task as Paused. False when the task is not running here, or is PROCESSING:
     * the PRD has no Processing → Paused move, and the media step takes seconds.
     */
    fun pause(id: Long): Boolean = if (repo.isProcessing(id)) false else stop(id, Stop.PAUSE)

    /** Stops a running task as Cancelled. False when the task is not running here. */
    fun cancel(id: Long): Boolean = stop(id, Stop.CANCEL)

    private fun stop(id: Long, reason: Stop): Boolean = synchronized(lock) {
        val job = running[id] ?: return false
        stops[id] = reason
        job.cancel()
        true
    }

    /** One pass of 8.3 steps 2–4 and 6. Returns why the loop may end, or null to keep going. */
    private suspend fun step(scope: CoroutineScope, wake: Channel<Unit>): IdleReason? {
        val cfg = config.value
        val allowed = network.value.allows(cfg.wifiOnly)
        if (allowed) {
            for (t in repo.byStatus(TaskStatus.WAITING_FOR_NETWORK)) repo.transition(t.id, TaskStatus.QUEUED)
            // The network is known to be up here; at worker start it may not be yet.
            if (runningCount() == 0 && repo.nextQueued(1).isNotEmpty()) beforeStart()
            val free = cfg.parallelDownloads.toInt() - runningCount()
            for (t in repo.nextQueued(free)) start(scope, t, wake)
        } else {
            synchronized(lock) {
                // The media step needs no network; it finishes and the loop waits after it.
                running.forEach { (id, job) ->
                    if (repo.isProcessing(id)) return@forEach
                    stops.putIfAbsent(id, Stop.NETWORK)
                    job.cancel()
                }
            }
        }
        val active = runningCount()
        if (active > 0) {
            notifier.summary(active, active + repo.byStatus(TaskStatus.QUEUED).size)
            return null
        }
        return when {
            !allowed -> if (repo.hasWork()) IdleReason.WaitingForNetwork(cfg.wifiOnly) else IdleReason.Empty
            repo.nextQueued(1).isEmpty() -> IdleReason.Empty
            else -> { wake.trySend(Unit); null }
        }
    }

    private suspend fun start(scope: CoroutineScope, t: TaskEntity, wake: Channel<Unit>) {
        if (!repo.transition(t.id, TaskStatus.DOWNLOADING, TaskStage.PREPARING)) return
        val job = scope.launch(start = CoroutineStart.LAZY) { runOne(t) }
        synchronized(lock) {
            running[t.id] = job
            stops.remove(t.id)
            busy.value = true
        }
        job.invokeOnCompletion {
            synchronized(lock) {
                // A quick resume may already have replaced this run; leave the new one alone.
                if (running[t.id] === job) {
                    running.remove(t.id)
                    stops.remove(t.id)
                }
                busy.value = running.isNotEmpty()
            }
            wake.trySend(Unit)
        }
        job.start()
    }

    private suspend fun runOne(t: TaskEntity) {
        val outcome = try {
            runnerFactory(t).run()
        } catch (e: CancellationException) {
            val reason = synchronized(lock) { stops[t.id] } ?: Stop.SYSTEM
            withContext(NonCancellable) {
                // A pause or network stop that raced the move to PROCESSING is refused; queue the
                // task again so it is not left PROCESSING with no run (its parts are kept).
                if (!repo.transition(t.id, reason.next) && reason != Stop.CANCEL) {
                    repo.transition(t.id, TaskStatus.QUEUED)
                }
                if (reason == Stop.CANCEL) {
                    notifier.cancelTask(t.id)
                    runCatching { onCancelled(t.id) }.onFailure { Log.w(TAG, "task ${t.id}: cleanup failed", it) }
                }
            }
            throw e
        } catch (e: Throwable) {
            Log.e(TAG, "task ${t.id} crashed", e)
            TaskOutcome.Failed(StrawError(ErrorCode.E99, e.message ?: e.javaClass.name, e.stackTraceToString()))
        }
        // The result must be stored even if a stop arrives now.
        withContext(NonCancellable) {
            val title = (repo.get(t.id) ?: t).let { it.customName ?: it.title ?: it.sourceUrl }
            when (outcome) {
                is TaskOutcome.Completed ->
                    if (repo.complete(t.id, outcome.file, outcome.thumbnailPath)) {
                        runCatching { onCompleted(t.id) }.onFailure { Log.w(TAG, "task ${t.id}: cleanup failed", it) }
                        // Of a file the ending says most.
                        val name = outcome.file.displayName.let { if (t.kind == MediaKind.FILE) it else it.substringBeforeLast('.') }
                        notifier.taskCompleted(t.id, name, outcome.file)
                    }
                is TaskOutcome.Failed ->
                    if (repo.transition(t.id, TaskStatus.FAILED, error = outcome.error)) {
                        notifier.taskFailed(t.id, title, outcome.error.code)
                    }
            }
        }
    }

    private fun runningCount(): Int = synchronized(lock) { running.size }

    private companion object {
        const val TAG = "Straw"
    }
}
