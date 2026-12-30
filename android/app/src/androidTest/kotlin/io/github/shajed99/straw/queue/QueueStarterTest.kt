package io.github.shajed99.straw.queue

import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkInfo
import androidx.work.WorkManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import java.util.concurrent.TimeUnit

/** A worker that waits for a network must not hold back downloads that may run now (SRS-DL-08). */
@RunWith(AndroidJUnit4::class)
class QueueStarterTest {
    private val context = ApplicationProvider.getApplicationContext<android.content.Context>()
    private val work = WorkManager.getInstance(context)

    /** Does not start within the test, like Wi-Fi only on mobile data. */
    private val blocked = OneTimeWorkRequestBuilder<NetworkWaiter>()
        .setInitialDelay(1, TimeUnit.HOURS)
        .build()

    @After fun clean() {
        work.cancelUniqueWork(QueueStarter.WAIT_NAME)
        work.cancelUniqueWork("straw-queue")
    }

    private suspend fun state(id: java.util.UUID) = withContext(Dispatchers.IO) { work.getWorkInfoById(id).get()?.state }

    @Test fun downloadsRunWhileANetworkWaitIsPending() = runBlocking {
        work.enqueueUniqueWork(QueueStarter.WAIT_NAME, ExistingWorkPolicy.REPLACE, blocked).result.get()
        val before = work.getWorkInfosForUniqueWork(QueueStarter.WORK_NAME).get().map { it.id }.toSet()
        QueueStarter.ensureRunning(context)
        withTimeout(30_000) {
            while (withContext(Dispatchers.IO) { work.getWorkInfosForUniqueWork(QueueStarter.WORK_NAME).get() }
                    .none { it.id !in before && it.state == WorkInfo.State.SUCCEEDED }) delay(200)
        }
        assertEquals(WorkInfo.State.ENQUEUED, state(blocked.id))
    }

    @Test fun theQueueOfOlderVersionsIsDropped() = runBlocking {
        work.enqueueUniqueWork("straw-queue", ExistingWorkPolicy.REPLACE, blocked).result.get()
        QueueStarter.dropOldQueue(context)
        withTimeout(10_000) { while (state(blocked.id) != WorkInfo.State.CANCELLED) delay(100) }
    }

    /** Killing the app during a download leaves a worker that waits longer after every kill. */
    @Test fun aWorkerLeftByAKilledAppDoesNotHoldBackDownloads() = runBlocking {
        val left = OneTimeWorkRequestBuilder<DownloadWorker>().setInitialDelay(1, TimeUnit.HOURS).build()
        work.enqueueUniqueWork(QueueStarter.WORK_NAME, ExistingWorkPolicy.REPLACE, left).result.get()
        QueueStarter.ensureRunning(context)
        withTimeout(30_000) {
            while (withContext(Dispatchers.IO) { work.getWorkInfosForUniqueWork(QueueStarter.WORK_NAME).get() }
                    .none { it.id != left.id && it.state == WorkInfo.State.SUCCEEDED }) delay(200)
        }
    }
}
