package io.github.shajed99.straw.data

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.shajed99.straw.bridge.AudioFormat
import io.github.shajed99.straw.bridge.EnqueueRequest
import io.github.shajed99.straw.bridge.FormatChoice
import io.github.shajed99.straw.bridge.MediaKind
import io.github.shajed99.straw.bridge.TaskEvent
import io.github.shajed99.straw.bridge.TaskStage
import io.github.shajed99.straw.bridge.TaskStatus
import io.github.shajed99.straw.core.Clock
import io.github.shajed99.straw.errors.ErrorCode
import io.github.shajed99.straw.errors.StrawError
import io.github.shajed99.straw.queue.TaskEventBus
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** SDD 7.4 TaskRepository on in-memory Room (SRS-DL-03, DL-09, INP-08). */
@RunWith(AndroidJUnit4::class)
class TaskRepositoryTest {
    private lateinit var db: NativeDb
    private lateinit var bus: TaskEventBus
    private lateinit var repo: TaskRepository
    private var now = 1_000L

    @Before fun open() {
        db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), NativeDb::class.java).build()
        bus = TaskEventBus()
        repo = TaskRepository(db.tasks(), bus, Clock { now })
    }

    @After fun close() = db.close()

    private fun req(url: String, kind: MediaKind = MediaKind.VIDEO) = EnqueueRequest(
        url = url,
        normalisedUrl = url,
        title = "t-$url",
        choice = if (kind == MediaKind.VIDEO) FormatChoice(kind, maxHeight = 720)
        else FormatChoice(kind, audioFormat = AudioFormat.MP3),
        subtitleLangs = listOf("en", "bn"),
    )

    @Test fun aStopNeverOverridesATaskThatJustStarted() = runTest {
        val id = repo.insert(listOf(req("https://e.org/1"))).single()
        assertTrue(repo.transition(id, TaskStatus.DOWNLOADING))
        assertFalse(repo.transition(id, TaskStatus.PAUSED, from = setOf(TaskStatus.QUEUED)))
        assertEquals(TaskStatus.DOWNLOADING, repo.get(id)!!.status)
    }

    @Test fun onlyCancelledTasksAreForgotten() = runTest {
        val (a, b) = repo.insert(listOf(req("https://e.org/1"), req("https://e.org/2")))
        repo.transition(a, TaskStatus.CANCELLED)
        repo.removeCancelled(a)
        repo.removeCancelled(b)
        assertNull(repo.get(a))
        assertNotNull(repo.get(b))
    }

    @Test fun insertMapsFieldsKeepsOrderAndEmits() = runTest {
        val events = mutableListOf<TaskEvent>()
        val job = launch(UnconfinedTestDispatcher(testScheduler)) { bus.events.toList(events) }
        val ids = repo.insert(listOf(req("a"), req("b", MediaKind.AUDIO)))
        val a = repo.get(ids[0])!!
        assertEquals(TaskStatus.QUEUED, a.status)
        assertEquals(720, a.maxHeight)
        assertEquals("en,bn", a.subtitleLangs)
        assertEquals(AudioFormat.MP3, repo.get(ids[1])!!.audioFormat)
        assertEquals(listOf("a", "b"), repo.nextQueued(5).map { it.sourceUrl })
        assertEquals(ids, events.map { it.taskId })
        job.cancel()
    }

    @Test fun keepsDestinationOnRetry() = runTest {
        val folder = "content://example.org/tree/samples"
        val id = repo.insert(listOf(req("a").copy(outputName = "Garden", outputTreeUri = folder))).single()
        repo.transition(id, TaskStatus.DOWNLOADING)
        repo.transition(id, TaskStatus.FAILED)
        repo.transition(id, TaskStatus.QUEUED)
        val task = repo.get(id)!!
        assertEquals("Garden", task.customName)
        assertEquals(folder, task.customTreeUri)
        assertEquals(TaskStatus.QUEUED, task.status)
    }

    @Test fun retryRefreshesRejectedLinksButResumeKeepsMetadata() = runTest {
        val id = repo.insert(listOf(req("a").copy(infoToken = "cached"))).single()
        repo.transition(id, TaskStatus.DOWNLOADING)
        repo.transition(id, TaskStatus.PAUSED)
        repo.transition(id, TaskStatus.QUEUED)
        assertEquals("cached", repo.get(id)!!.infoToken)
        repo.transition(id, TaskStatus.DOWNLOADING)
        repo.transition(id, TaskStatus.FAILED, error = StrawError(ErrorCode.E99, "HTTP Error 403: Forbidden"))
        repo.transition(id, TaskStatus.QUEUED)
        assertNull(repo.get(id)!!.infoToken)
    }

    @Test fun refusesMovesOutsideTheTable() = runTest {
        val id = repo.insert(listOf(req("a"))).single()
        assertFalse(repo.transition(id, TaskStatus.COMPLETED))
        assertEquals(TaskStatus.QUEUED, repo.get(id)!!.status)
        assertTrue(repo.transition(id, TaskStatus.DOWNLOADING, TaskStage.PREPARING))
        assertEquals(TaskStage.PREPARING, repo.get(id)!!.stage)
        assertFalse(repo.transition(999, TaskStatus.DOWNLOADING))
    }

    @Test fun failureStoresErrorAndRetryClearsIt() = runTest {
        val id = repo.insert(listOf(req("a"))).single()
        repo.transition(id, TaskStatus.DOWNLOADING, TaskStage.DOWNLOADING)
        repo.setAttempt(id, 2)
        val raw = "x".repeat(30_000)
        repo.transition(id, TaskStatus.FAILED, error = StrawError(ErrorCode.E05, "net", raw))
        repo.get(id)!!.let {
            assertEquals("E05", it.errorCode)
            assertEquals(20 * 1024, it.rawError!!.length)
            assertNull(it.stage)
        }
        repo.transition(id, TaskStatus.QUEUED)
        repo.get(id)!!.let {
            assertNull(it.errorCode)
            assertNull(it.rawError)
            assertEquals(0, it.attempt)
        }
    }

    @Test fun duplicateCheckIgnoresTerminalTasks() = runTest {
        val id = repo.insert(listOf(req("a"))).single()
        assertEquals(id, repo.findActive("a"))
        repo.transition(id, TaskStatus.CANCELLED)
        assertNull(repo.findActive("a"))
    }

    @Test fun failedTaskIsNotADuplicateAndRequeuesWithTheNewChoice() = runTest {
        val id = repo.insert(listOf(req("a").copy(infoToken = "old"))).single()
        assertFalse(repo.requeueFailed(id, req("a", MediaKind.AUDIO)))   // still queued
        repo.transition(id, TaskStatus.DOWNLOADING)
        repo.transition(id, TaskStatus.FAILED, error = StrawError(ErrorCode.E99, "HTTP Error 403: Forbidden"))
        assertNull(repo.findActive("a"))
        assertEquals(id, repo.findFailed("a"))
        assertTrue(repo.requeueFailed(id, req("a", MediaKind.AUDIO).copy(infoToken = "new")))
        repo.get(id)!!.let {
            assertEquals(TaskStatus.QUEUED, it.status)
            assertEquals(MediaKind.AUDIO, it.kind)
            assertEquals(AudioFormat.MP3, it.audioFormat)
            assertNull(it.maxHeight)
            assertEquals("new", it.infoToken)
            assertNull(it.errorCode)
        }
        assertEquals(id, repo.findActive("a"))
        assertNull(repo.findFailed("a"))
    }

    @Test fun progressIsThrottledAndPersistedOnStatusChange() = runTest {
        val id = repo.insert(listOf(req("a"))).single()
        repo.transition(id, TaskStatus.DOWNLOADING, TaskStage.DOWNLOADING)
        val events = mutableListOf<TaskEvent>()
        val job = launch(UnconfinedTestDispatcher(testScheduler)) { bus.events.toList(events) }

        repo.progress(id, Progress(100, 1000, 50, 18))       // first: emit + persist
        now += 100; repo.progress(id, Progress(200, 1000, 50, 16))   // dropped
        now += 400; repo.progress(id, Progress(300, 1000, 50, 14))   // emit only
        assertEquals(listOf(100L, 300L), events.map { it.downloadedBytes })
        assertEquals(30.0, events.last().percent!!, 1e-9)
        assertEquals(14L, events.last().etaSec)
        assertEquals(100L, repo.get(id)!!.downloadedBytes)
        assertEquals(300L, repo.liveProgress(id)!!.downloadedBytes)

        repo.transition(id, TaskStatus.PAUSED)
        assertEquals(300L, repo.get(id)!!.downloadedBytes)
        assertNull(repo.liveProgress(id))
        // Progress arriving after the task stopped is ignored.
        now += 1000; repo.progress(id, Progress(400, 1000, 50, 12))
        assertEquals(300L, repo.get(id)!!.downloadedBytes)
        assertNull(repo.liveProgress(id))
        job.cancel()
    }

    @Test fun recoverMovesInterruptedTasksToQueued() = runTest {
        val ids = repo.insert(listOf(req("d"), req("p"), req("w"), req("paused"), req("f")))
        ids.forEach { repo.transition(it, TaskStatus.DOWNLOADING) }
        repo.transition(ids[1], TaskStatus.PROCESSING)
        repo.transition(ids[2], TaskStatus.WAITING_FOR_NETWORK)
        repo.transition(ids[3], TaskStatus.PAUSED)
        repo.transition(ids[4], TaskStatus.FAILED, error = StrawError(ErrorCode.E02, "x"))

        assertEquals(3, repo.recoverAfterProcessStart())
        assertEquals(
            listOf(TaskStatus.QUEUED, TaskStatus.QUEUED, TaskStatus.QUEUED, TaskStatus.PAUSED, TaskStatus.FAILED),
            ids.map { repo.get(it)!!.status },
        )
        assertTrue(repo.hasWork())
    }

    @Test fun concurrentMovesOfOneTaskLetOnlyOneWin() = runTest {
        val id = repo.insert(listOf(req("a"))).single()
        val wins = (1..20).map {
            async(start = CoroutineStart.UNDISPATCHED) { repo.transition(id, TaskStatus.DOWNLOADING) }
        }.awaitAll()
        assertEquals(1, wins.count { it })
    }

    @Test fun importAndRemoveDeleteRows() = runTest {
        val (a, b) = repo.insert(listOf(req("a"), req("b")))
        repo.transition(a, TaskStatus.DOWNLOADING)
        repo.transition(a, TaskStatus.COMPLETED)
        assertEquals(listOf(a), repo.takeCompleted().map { it.id })
        repo.markImported(listOf(a))
        assertNull(repo.get(a))
        repo.remove(b)
        assertNull(repo.get(b))
        assertFalse(repo.hasWork())
        assertNotNull(repo.visible())
    }

    @Test fun planAndOutputAreStored() = runTest {
        val id = repo.insert(listOf(req("p"))).single()
        val plan = io.github.shajed99.straw.pipeline.DownloadPlan(
            listOf(io.github.shajed99.straw.pipeline.PartSpec(io.github.shajed99.straw.pipeline.PartRole.SINGLE, "18", "mp4", 5000)),
            io.github.shajed99.straw.pipeline.Processing.None, "mp4", "video/mp4", MediaKind.VIDEO,
            emptyList(), 5000, false, "360p · H.264 · MP4",
        )
        repo.setPlan(id, plan, title = null, thumbnailUrl = "https://i/t.jpg", durationSec = 61)
        repo.get(id)!!.let {
            assertEquals("t-p", it.title)                 // null keeps the shared title
            assertEquals("https://i/t.jpg", it.thumbnailUrl)
            assertEquals(61L, it.durationSec)
            assertEquals(5000L, it.estimatedBytes)
            assertEquals(5000L, it.totalBytes)
            assertEquals("360p · H.264 · MP4", it.formatLabel)
        }
        val ctx = ApplicationProvider.getApplicationContext<android.content.Context>()
        val target = io.github.shajed99.straw.storage.OutputTarget.LegacyFile(
            ctx, java.io.File("/x/.a.mp4.part"), java.io.File("/x/a.mp4"), "video/mp4",
        )
        repo.setOutput(id, target)
        repo.get(id)!!.let {
            assertEquals("/x/.a.mp4.part", it.outputUri)
            assertEquals("a.mp4", it.outputName)
        }
        repo.clearOutput(id)
        assertNull(repo.get(id)!!.outputUri)
    }
}
