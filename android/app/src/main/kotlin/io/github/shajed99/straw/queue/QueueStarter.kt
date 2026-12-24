package io.github.shajed99.straw.queue

import android.content.Context
import androidx.work.Constraints
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import io.github.shajed99.straw.core.ServiceLocator

/** Starts the download worker (SDD 7.4). All work shares one unique name, so one runs at a time. */
object QueueStarter {
    const val WORK_NAME = "straw-queue"

    /**
     * Called after enqueue, resume, retry, configure and at process start when there is work.
     * Does nothing while a running scheduler loop will see the change itself; otherwise appends a
     * worker (APPEND_OR_REPLACE: after the current one, or instead of a finished or failed chain).
     */
    fun ensureRunning(context: Context) {
        if (ServiceLocator.scheduler.offer()) return
        enqueue(context, NetworkType.NOT_REQUIRED)
    }

    /** Runs the worker again once a suitable network is back (SRS-DL-06, DL-08). */
    fun runWhenNetwork(context: Context, unmetered: Boolean) =
        enqueue(context, if (unmetered) NetworkType.UNMETERED else NetworkType.CONNECTED)

    private fun enqueue(context: Context, network: NetworkType) {
        val request = OneTimeWorkRequestBuilder<DownloadWorker>()
            .setConstraints(Constraints.Builder().setRequiredNetworkType(network).build())
            .addTag(WORK_NAME)
            .build()
        WorkManager.getInstance(context)
            .enqueueUniqueWork(WORK_NAME, ExistingWorkPolicy.APPEND_OR_REPLACE, request)
    }
}
