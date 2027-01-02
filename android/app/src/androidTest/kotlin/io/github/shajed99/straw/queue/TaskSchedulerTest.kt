package io.github.shajed99.straw.queue

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.shajed99.straw.bridge.DownloadConfig
import io.github.shajed99.straw.bridge.EnqueueRequest
import io.github.shajed99.straw.bridge.FormatChoice
import io.github.shajed99.straw.bridge.MediaKind
import io.github.shajed99.straw.bridge.TaskStage
import io.github.shajed99.straw.bridge.TaskStatus
import io.github.shajed99.straw.core.Clock
import io.github.shajed99.straw.data.NativeDb
import io.github.shajed99.straw.data.TaskRepository
import io.github.shajed99.straw.errors.ErrorCode
import io.github.shajed99.straw.errors.StrawError
import io.github.shajed99.straw.storage.FinalFile
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.yield
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.util.Collections
import java.util.concurrent.ConcurrentHashMap

/** SDD 8.3 scheduler loop with fake task runs on in-memory Room (SRS-DL-02, 05, 06, 08, 13). */
@RunWith(AndroidJUnit4::class)
class TaskSchedulerTest {
    private lateinit var db: NativeDb
    private lateinit var repo: TaskRepository
    private val config = MutableStateFlow(DownloadConfig(parallelDownloads = 2, wifiOnly = false))
    private val net = MutableStateFlow(NetworkMonitor.State(connected = true, unmetered = true))
    private val started = Channel<Long>(Channel.UNLIMITED)
    private val results = ConcurrentHashMap<Long, CompletableDeferred<TaskOutcome>>()
    private val notes = Collections.synchronizedList(mutableListOf<String>())
    /** Fake runs of these ids move to PROCESSING before they wait for their result. */
    private val processing = Collections.synchronizedSet(mutableSetOf<Long>())
    private val titles = ConcurrentHashMap<Long, String>()
    private lateinit var scheduler: TaskScheduler

    private val notifier = object : TaskNotifier {
        override fun summary(active: Int, total: Int) { notes += "summary $active/$total" }
        override fun taskCompleted(taskId: Long, title: String, file: FinalFile) { notes += "done $taskId"; titles[taskId] = title }
        override fun taskFailed(taskId: Long, title: String, code: ErrorCode) { notes += "failed $taskId $code"; titles[taskId] = title }
        override fun cancelTask(taskId: Long) { notes += "cancel $taskId" }
    }

    private fun result(id: Long) = results.getOrPut(id) { CompletableDeferred() }

    @Before fun open() {
        db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), NativeDb::class.java).build()
        repo = TaskRepository(db.tasks(), TaskEventBus(), Clock.SYSTEM)
        scheduler = TaskScheduler(repo, config, net, { t ->
            TaskRun {
                if (t.id in processing) repo.transition(t.id, TaskStatus.PROCESSING, TaskStage.MERGING)
                started.send(t.id)
                result(t.id).await()
            }
        }, notifier)
    }

    @After fun close() = db.close()

    private suspend fun add(vararg urls: String): List<Long> = repo.insert(urls.map {
        EnqueueRequest(url = it, normalisedUrl = it, choice = FormatChoice(MediaKind.VIDEO), subtitleLangs = emptyList())
    })

    private fun done(id: Long) = TaskOutcome.Completed(FinalFile("content://x/$id", "$id.mp4", "video/mp4", 10), null)

    private fun test(block: suspend CoroutineScope.() -> Unit) = runBlocking(Dispatchers.Default) {
        withTimeout(15_000) { block() }
    }

    private suspend fun status(id: Long) = repo.get(id)!!.status

    private suspend fun awaitStatus(id: Long, s: TaskStatus) {
        while (status(id) != s) delay(10)
    }

    @Test fun runsUpToTheParallelLimitInFifoOrder() = test {
        val (a, b, c) = add("a", "b", "c")
        val loop = async { scheduler.runUntilIdle() }
        assertEquals(setOf(a, b), setOf(started.receive(), started.receive()))
        assertEquals(TaskStatus.QUEUED, status(c))
        assertTrue(scheduler.isBusy.value)
        result(a).complete(done(a))
        assertEquals(c, started.receive())
        result(b).complete(done(b))
        result(c).complete(TaskOutcome.Failed(StrawError(ErrorCode.E02, "unsupported")))
        assertEquals(TaskScheduler.IdleReason.Empty, loop.await())
        assertEquals(TaskStatus.COMPLETED, status(a))
        assertEquals("content://x/$a", repo.get(a)!!.outputUri)
        assertEquals(TaskStatus.FAILED, status(c))
        assertEquals("E02", repo.get(c)!!.errorCode)
        assertTrue("done $a" in notes && "failed $c E02" in notes)
        assertTrue(notes.any { it.startsWith("summary 2/3") })
        assertFalse(scheduler.isBusy.value)
    }

    @Test fun preparesOnceTheNetworkIsUpAndBeforeTheFirstTask() = test {
        val order = Collections.synchronizedList(mutableListOf<String>())
        net.value = NetworkMonitor.State(connected = false, unmetered = false)
        add("a")
        val s = TaskScheduler(repo, config, net, { t -> TaskRun { order += "run"; done(t.id) } }, notifier,
            beforeStart = { order += "prepare" })
        s.runUntilIdle()
        assertTrue(order.isEmpty())
        net.value = NetworkMonitor.State(connected = true, unmetered = true)
        assertEquals(TaskScheduler.IdleReason.Empty, s.runUntilIdle())
        assertEquals(listOf("prepare", "run"), order.toList())
    }

    /** Others may see a notification. */
    @Test fun notificationsNameNoPrivateDownloadAndNoLink() = test {
        fun request(url: String, title: String?, secret: Boolean?) = EnqueueRequest(url = url, normalisedUrl = url, title = title,
            choice = FormatChoice(MediaKind.VIDEO), subtitleLangs = emptyList(), isPrivate = secret)
        val ids = repo.insert(listOf(request("https://e.org/1", "Hidden", true), request("https://e.org/2", "Hidden too", true),
            request("https://e.org/3?key=abc", null, null), request("https://e.org/4", "Shown", false),
            request("https://e.org/5?key=abc", "https://e.org/5?key=abc", false)))
        TaskScheduler(repo, config, net, { t ->
            TaskRun { if (t.id == ids[0]) done(t.id) else TaskOutcome.Failed(StrawError(ErrorCode.E05, "lost")) }
        }, notifier).runUntilIdle()
        assertEquals(listOf("Private download", "Private download", "e.org", "Shown", "e.org"), ids.map { titles[it] })
        assertTrue(repo.requeueFailed(ids[1], request("https://e.org/2", "Now normal", false)))
        assertEquals("Now normal", repo.get(ids[1])!!.publicName)
        // The old title came from the private tab.
        val again = repo.insert(listOf(request("https://e.org/6", "Hidden", true))).single()
        repo.transition(again, TaskStatus.DOWNLOADING)
        repo.transition(again, TaskStatus.FAILED, error = StrawError(ErrorCode.E05, "lost"))
        assertTrue(repo.requeueFailed(again, request("https://e.org/6", null, false)))
        assertEquals("e.org", repo.get(again)!!.publicName)
    }

    /** Only then may the last copy of a one-time download go. */
    @Test fun aFinishedTaskIsStoredBeforeItsWorkDirGoes() = test {
        val seen = mutableListOf<TaskStatus?>()
        val id = add("a").single()
        TaskScheduler(repo, config, net, { t -> TaskRun { done(t.id) } }, notifier, onCompleted = { seen += repo.get(it)?.status }).runUntilIdle()
        assertEquals(listOf<TaskStatus?>(TaskStatus.COMPLETED), seen)
        assertEquals(TaskStatus.COMPLETED, repo.get(id)?.status)
    }

    @Test fun crashInRunFailsWithE99() = test {
        val id = add("a").single()
        val s = TaskScheduler(repo, config, net, { TaskRun { error("boom") } }, notifier)
        assertEquals(TaskScheduler.IdleReason.Empty, s.runUntilIdle())
        assertEquals("E99", repo.get(id)!!.errorCode)
    }

    @Test fun pauseAndCancelStopRunningTasks() = test {
        val (a, b) = add("a", "b")
        val loop = async { scheduler.runUntilIdle() }
        started.receive(); started.receive()
        assertTrue(scheduler.pause(a))
        assertTrue(scheduler.cancel(b))
        assertEquals(TaskScheduler.IdleReason.Empty, loop.await())
        assertEquals(TaskStatus.PAUSED, status(a))
        assertEquals(TaskStatus.CANCELLED, status(b))
        assertTrue("cancel $b" in notes)
        assertFalse(scheduler.pause(a))   // not running any more
    }

    @Test fun aQuickResumeKeepsTheNewRunUnderControl() = test {
        // A free slot lets the new run start before the paused one has left the scheduler.
        config.value = DownloadConfig(parallelDownloads = 3, wifiOnly = false)
        val (id, _) = add("a", "keeps-the-loop-alive")
        val loop = async { scheduler.runUntilIdle() }
        repeat(2) { started.receive() }
        repeat(100) {
            assertTrue("pause $it", scheduler.pause(id))
            while (status(id) != TaskStatus.PAUSED) yield()
            assertTrue(repo.transition(id, TaskStatus.QUEUED))
            assertEquals(id, started.receive())
            delay(2)
        }
        assertTrue(scheduler.cancel(id))
        awaitStatus(id, TaskStatus.CANCELLED)
        loop.cancel()
    }

    @Test fun completionUsesTheSavedFileName() = test {
        val id = add("a").single()
        val loop = async { scheduler.runUntilIdle() }
        started.receive()
        result(id).complete(TaskOutcome.Completed(FinalFile("content://x/1", "My.name.mp4", "video/mp4", 10), null))
        loop.await()
        assertEquals("My.name", titles[id])
    }

    @Test fun processingCannotBePausedAndOutlivesNetworkLoss() = test {
        val (a, b) = add("a", "b")
        processing += a
        val loop = async { scheduler.runUntilIdle() }
        started.receive(); started.receive()
        assertFalse(scheduler.pause(a))
        assertEquals(TaskStatus.PROCESSING, status(a))

        net.value = NetworkMonitor.State(connected = false, unmetered = false)
        awaitStatus(b, TaskStatus.WAITING_FOR_NETWORK)
        assertEquals(TaskStatus.PROCESSING, status(a))
        result(a).complete(done(a))
        assertEquals(TaskScheduler.IdleReason.WaitingForNetwork(unmetered = false), loop.await())
        assertEquals(TaskStatus.COMPLETED, status(a))
        assertFalse(scheduler.cancel(a))   // finished
    }

    @Test fun networkLossWaitsAndReturnRequeues() = test {
        val (a, b) = add("a", "b")
        config.value = config.value.copy(parallelDownloads = 1)
        val loop = async { scheduler.runUntilIdle() }
        assertEquals(a, started.receive())
        net.value = NetworkMonitor.State(connected = false, unmetered = false)
        assertEquals(TaskScheduler.IdleReason.WaitingForNetwork(unmetered = false), loop.await())
        assertEquals(TaskStatus.WAITING_FOR_NETWORK, status(a))
        assertEquals(TaskStatus.QUEUED, status(b))

        net.value = NetworkMonitor.State(connected = true, unmetered = false)
        val loop2 = async { scheduler.runUntilIdle() }
        // a was moved back to QUEUED; b is older in the queue only if created earlier — both share
        // createdAtMs, so FIFO falls back to id: a first.
        assertEquals(a, started.receive())
        result(a).complete(done(a))
        assertEquals(b, started.receive())
        result(b).complete(done(b))
        assertEquals(TaskScheduler.IdleReason.Empty, loop2.await())
    }

    @Test fun wifiOnlyStopsOnMeteredNetwork() = test {
        val a = add("a").single()
        config.value = config.value.copy(wifiOnly = true)
        val loop = async { scheduler.runUntilIdle() }
        assertEquals(a, started.receive())
        net.value = NetworkMonitor.State(connected = true, unmetered = false)
        assertEquals(TaskScheduler.IdleReason.WaitingForNetwork(unmetered = true), loop.await())
        assertEquals(TaskStatus.WAITING_FOR_NETWORK, status(a))
    }

    @Test fun systemStopPutsRunningTasksBackInTheQueue() = test {
        val a = add("a").single()
        val loop = async { scheduler.runUntilIdle() }
        started.receive()
        loop.cancel()
        runCatching { loop.await() }
        awaitStatus(a, TaskStatus.QUEUED)
        assertFalse(scheduler.offer())
    }

    @Test fun picksUpTasksAddedWhileRunningAndAcceptsOffers() = test {
        val a = add("a").single()
        val loop = async { scheduler.runUntilIdle() }
        started.receive()
        assertTrue(scheduler.offer())
        val b = add("b").single()
        assertEquals(b, started.receive())
        result(a).complete(done(a))
        result(b).complete(done(b))
        assertEquals(TaskScheduler.IdleReason.Empty, loop.await())
        assertFalse(scheduler.offer())
    }
}
