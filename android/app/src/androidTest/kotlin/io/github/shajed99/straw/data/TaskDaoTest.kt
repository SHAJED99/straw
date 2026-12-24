package io.github.shajed99.straw.data

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.shajed99.straw.bridge.AudioFormat
import io.github.shajed99.straw.bridge.MediaKind
import io.github.shajed99.straw.bridge.TaskStatus
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** SDD 7.3 queries on an in-memory Room database. */
@RunWith(AndroidJUnit4::class)
class TaskDaoTest {
    private lateinit var db: NativeDb
    private lateinit var dao: TaskDao

    @Before fun open() {
        db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), NativeDb::class.java).build()
        dao = db.tasks()
    }

    @After fun close() = db.close()

    private fun task(url: String, created: Long, status: TaskStatus = TaskStatus.QUEUED, imported: Boolean = false) =
        TaskEntity(
            sourceUrl = url, normalisedUrl = url, kind = MediaKind.VIDEO, maxHeight = 1080,
            status = status, importedToLibrary = imported, createdAtMs = created, updatedAtMs = created,
        )

    @Test fun enumsAndDefaultsRoundTrip() = runTest {
        val id = dao.insertAll(listOf(task("u", 1).copy(kind = MediaKind.AUDIO, audioFormat = AudioFormat.MP3, maxHeight = null))).single()
        val t = dao.get(id)!!
        assertEquals(MediaKind.AUDIO, t.kind)
        assertEquals(AudioFormat.MP3, t.audioFormat)
        assertEquals(TaskStatus.QUEUED, t.status)
        assertEquals(0L, t.downloadedBytes)
        assertEquals("", t.subtitleLangs)
        assertNull(t.stage)
    }

    @Test fun nextQueuedIsFifoAndSkipsOtherStatuses() = runTest {
        dao.insertAll(listOf(
            task("c", 30), task("a", 10), task("p", 5, TaskStatus.PAUSED), task("b", 20),
        ))
        assertEquals(listOf("a", "b"), dao.nextQueued(2).map { it.sourceUrl })
    }

    @Test fun findByUrlOnlyMatchesActiveStatuses() = runTest {
        val ids = dao.insertAll(listOf(task("x", 1, TaskStatus.FAILED), task("x", 2, TaskStatus.DOWNLOADING)))
        val active = listOf(TaskStatus.QUEUED, TaskStatus.DOWNLOADING, TaskStatus.PROCESSING, TaskStatus.PAUSED, TaskStatus.WAITING_FOR_NETWORK)
        assertEquals(ids[1], dao.findByUrl("x", active))
        assertNull(dao.findByUrl("y", active))
    }

    @Test fun visibleHidesImportedAndCancelled() = runTest {
        dao.insertAll(listOf(
            task("q", 1),
            task("done-new", 2, TaskStatus.COMPLETED),
            task("done-imported", 3, TaskStatus.COMPLETED, imported = true),
            task("cancelled", 4, TaskStatus.CANCELLED),
            task("failed", 5, TaskStatus.FAILED),
        ))
        assertEquals(listOf("q", "done-new", "failed"), dao.visible().map { it.sourceUrl })
        assertEquals(listOf("done-new"), dao.completedNotImported().map { it.sourceUrl })
    }

    @Test fun workCountAndDelete() = runTest {
        val ids = dao.insertAll(listOf(
            task("1", 1), task("2", 2, TaskStatus.DOWNLOADING), task("3", 3, TaskStatus.WAITING_FOR_NETWORK),
            task("4", 4, TaskStatus.PAUSED), task("5", 5, TaskStatus.FAILED),
        ))
        assertEquals(3, dao.workCount())
        dao.delete(ids.take(2))
        assertEquals(1, dao.workCount())
    }
}
