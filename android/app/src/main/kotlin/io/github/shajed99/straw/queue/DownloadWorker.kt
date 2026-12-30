package io.github.shajed99.straw.queue

import android.content.Context
import android.util.Log
import androidx.work.CoroutineWorker
import androidx.work.ForegroundInfo
import androidx.work.WorkInfo
import androidx.work.WorkerParameters
import io.github.shajed99.straw.core.ServiceLocator
import kotlinx.coroutines.CancellationException
import java.util.concurrent.atomic.AtomicInteger

/**
 * Foreground (dataSync) worker that runs the queue until it is idle (SDD 7.4, 8.3;
 * SRS-DL-01, DL-13, DL-14).
 */
class DownloadWorker(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {

    override suspend fun doWork(): Result {
        alive.incrementAndGet()
        try {
            return runQueue()
        } finally {
            alive.decrementAndGet()
        }
    }

    private suspend fun runQueue(): Result {
        val sl = ServiceLocator
        sl.recovered.await()
        try {
            setForeground(getForegroundInfo())
            sl.notifications.clearTimeLimit()
        } catch (e: IllegalStateException) {
            // ForegroundServiceStartNotAllowedException (API 31+): started from the background, or
            // the Android 15 time limit is used up. Run as a plain job; when the system stops it,
            // the tasks go back to Queued and WorkManager runs the worker again.
            Log.w(TAG, "foreground not allowed, running as a plain job: ${e.message}")
        }
        return try {
            when (val idle = sl.scheduler.runUntilIdle()) {
                TaskScheduler.IdleReason.Empty -> Result.success()
                is TaskScheduler.IdleReason.WaitingForNetwork -> {
                    QueueStarter.runWhenNetwork(applicationContext, idle.unmetered)
                    Result.success()
                }
            }
        } catch (e: CancellationException) {
            // S-06: the Android 15 dataSync limit arrives as this stop reason and is not rescheduled.
            if (stopReason == WorkInfo.STOP_REASON_FOREGROUND_SERVICE_TIMEOUT) {
                Log.i(TAG, "worker stopped by the foreground service time limit")
                sl.notifications.timeLimitReached()
            }
            throw e
        } finally {
            sl.notifications.clearSummary()
        }
    }

    override suspend fun getForegroundInfo(): ForegroundInfo =
        ServiceLocator.notifications.foregroundInfo(active = 0, total = 0)

    companion object {
        /** Workers between start and end in this process; an earlier process does not count. */
        internal val alive = AtomicInteger()
        private const val TAG = "Straw"
    }
}
