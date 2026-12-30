package io.github.shajed99.straw.queue

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import io.github.shajed99.straw.core.ServiceLocator

/**
 * Starts the download worker (SDD 7.4). Download workers share one unique name, so one runs at a
 * time. Waiting for a network has its own name: a worker appended behind a request that waits for
 * Wi-Fi would wait too, even after Wi-Fi only is turned off.
 */
object QueueStarter {
    const val WORK_NAME = "straw-downloads"
    const val WAIT_NAME = "straw-network"
    /** Up to 0.3.0 network waits were queued here too and could block it. */
    private const val OLD_NAME = "straw-queue"

    fun dropOldQueue(context: Context) {
        WorkManager.getInstance(context).cancelUniqueWork(OLD_NAME)
    }

    /**
     * Called after enqueue, resume, retry, configure and at process start when there is work.
     * Does nothing while a running scheduler loop will see the change itself; otherwise appends a
     * worker (APPEND_OR_REPLACE: after the current one, or instead of a finished or failed chain).
     * When the app was killed during a download, WorkManager keeps that worker and runs it again
     * only after a delay that doubles each time. A new worker must not wait behind it, so it is
     * replaced when no worker is alive in this process.
     */
    fun ensureRunning(context: Context) {
        if (ServiceLocator.scheduler.offer()) return
        val request = OneTimeWorkRequestBuilder<DownloadWorker>().addTag(WORK_NAME).build()
        WorkManager.getInstance(context)
            .enqueueUniqueWork(WORK_NAME, policy(DownloadWorker.alive.get()), request)
    }

    internal fun policy(workersAlive: Int) =
        if (workersAlive > 0) ExistingWorkPolicy.APPEND_OR_REPLACE else ExistingWorkPolicy.REPLACE

    /** Runs the worker again once a suitable network is back (SRS-DL-06, DL-08). */
    fun runWhenNetwork(context: Context, unmetered: Boolean) {
        val network = if (unmetered) NetworkType.UNMETERED else NetworkType.CONNECTED
        val request = OneTimeWorkRequestBuilder<NetworkWaiter>()
            .setConstraints(Constraints.Builder().setRequiredNetworkType(network).build())
            .build()
        WorkManager.getInstance(context)
            .enqueueUniqueWork(WAIT_NAME, ExistingWorkPolicy.REPLACE, request)
    }
}

/** Starts the queue once the network its constraint asks for is there. Downloads nothing itself. */
class NetworkWaiter(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {
    override suspend fun doWork(): Result {
        ServiceLocator.recovered.await()
        if (ServiceLocator.tasks.hasWork()) QueueStarter.ensureRunning(applicationContext)
        return Result.success()
    }
}
