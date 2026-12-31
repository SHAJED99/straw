package io.github.shajed99.straw.pipeline

import android.net.Uri
import android.provider.MediaStore
import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.shajed99.straw.bridge.EnqueueRequest
import io.github.shajed99.straw.bridge.FileRequest
import io.github.shajed99.straw.bridge.FormatChoice
import io.github.shajed99.straw.bridge.MediaKind
import io.github.shajed99.straw.core.Clock
import io.github.shajed99.straw.core.ServiceLocator
import io.github.shajed99.straw.data.NativeDb
import io.github.shajed99.straw.data.TaskRepository
import io.github.shajed99.straw.errors.ErrorCode
import io.github.shajed99.straw.queue.TaskEventBus
import io.github.shajed99.straw.queue.TaskOutcome
import io.github.shajed99.straw.storage.FileNamer
import io.github.shajed99.straw.storage.WorkDirs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.net.InetAddress
import java.net.ServerSocket
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.concurrent.thread

/** From the queue to the phone's Downloads folder, with a server on the phone itself (SDD 8.12). */
@RunWith(AndroidJUnit4::class)
class FileDownloadTest {
    private val ctx = InstrumentationRegistry.getInstrumentation().targetContext
    private val server = ServerSocket(0, 50, InetAddress.getByName("localhost"))
    private val db = Room.inMemoryDatabaseBuilder(ctx, NativeDb::class.java).build()
    private val repo = TaskRepository(db.tasks(), TaskEventBus(), Clock.SYSTEM)
    private val dirs = WorkDirs(File(ctx.cacheDir, "file-tasks"))
    private val downloader = FileDownloader({ null }, { true })
    private val url = "http://localhost:${server.localPort}/get"
    private val asked = CopyOnWriteArrayList<String>()
    private val saved = mutableListOf<Uri>()
    private val body = "straw ".repeat(5000).toByteArray()
    /** Null: the size is told, but only half of the file comes and nothing more. */
    @Volatile private var answer: String? = "200 OK"

    @Before fun start() {
        thread {
            while (!server.isClosed) runCatching {
                val s = server.accept()
                thread {
                    runCatching {
                        asked += s.getInputStream().bufferedReader().lineSequence().takeWhile { it.isNotEmpty() }.joinToString("\n")
                        val status = answer
                        s.getOutputStream().run {
                            write("HTTP/1.1 ${status ?: "200 OK"}\r\nContent-Length: ${body.size}\r\nETag: \"1\"\r\nConnection: close\r\n\r\n".toByteArray())
                            write(if (status == null) body.copyOf(body.size / 2) else body)
                            flush()
                        }
                        if (status == null) Thread.sleep(60_000)
                        s.close()
                    }
                }
            }
        }
    }

    @After fun stop() {
        server.close()
        saved.forEach { ctx.contentResolver.delete(it, null, null) }
        db.close()
        File(ctx.cacheDir, "file-tasks").deleteRecursively()
    }

    private suspend fun run(name: String): TaskOutcome {
        org.junit.Assume.assumeTrue("Android 8 and 9 ask for a permission first", android.os.Build.VERSION.SDK_INT >= 29)
        val id = repo.insert(listOf(EnqueueRequest(url = url, normalisedUrl = "$url#${asked.size}$name", title = name,
            choice = FormatChoice(MediaKind.FILE), subtitleLangs = emptyList(), outputName = name, outputTreeUri = FileNamer.STANDARD_FOLDER,
            file = FileRequest(name = name, userAgent = "Browser/1", isPrivate = false)))).single()
        val task = db.tasks().get(id)!!
        assertEquals(name, FileTask.parse(task.fileRequest)!!.name)
        return ServiceLocator.run { TaskRunner(task, repo, info, this.downloader, processor, targets, dirs, thumbsDir, false, this@FileDownloadTest.downloader) }
            .run().also { if (it is TaskOutcome.Completed) saved += Uri.parse(it.file.uri) }
    }

    @androidx.annotation.RequiresApi(29)
    private fun folder(uri: String) = ctx.contentResolver.query(Uri.parse(uri), arrayOf(MediaStore.MediaColumns.RELATIVE_PATH, MediaStore.MediaColumns.DISPLAY_NAME), null, null, null)!!
        .use { it.moveToFirst(); it.getString(0) to it.getString(1) }

    @Test fun aFileLandsInDownloads() = runBlocking {
        for (name in listOf("straw test.pdf", "straw test.apk", "straw test.unknownkind", "straw-test-plain")) {
            val file = (run(name) as TaskOutcome.Completed).file
            if (android.os.Build.VERSION.SDK_INT >= 29) assertEquals("Download/" to name, folder(file.uri))
            assertArrayEquals(body, ctx.contentResolver.openInputStream(Uri.parse(file.uri))!!.use { it.readBytes() })
            assertEquals(body.size.toLong(), file.sizeBytes)
        }
        assertTrue("User-Agent: Browser/1" in asked[0])
        // The queue deletes these once it knows that the task is done.
        assertEquals(4, File(ctx.cacheDir, "file-tasks").listFiles()!!.count { File(it, FileDownloader.DONE).exists() })
    }

    @Test fun aSecondFileOfThatNameKeepsBoth() = runBlocking {
        run("straw twice.pdf")
        assertEquals("straw twice (2).pdf", (run("straw twice.pdf") as TaskOutcome.Completed).file.displayName)
        run("straw-twice")
        assertEquals("straw-twice (2)", (run("straw-twice") as TaskOutcome.Completed).file.displayName)
    }

    /** The way of Android 8 and 9, in a folder of the app. */
    @Test fun anOldPhoneNeverReplacesAFile() = runBlocking {
        val dir = File(ctx.cacheDir, "file-tasks").apply { mkdirs() }
        val source = File(dir, "source").apply { writeText("new") }
        fun target() = io.github.shajed99.straw.storage.OutputTarget.LegacyFile(ctx, File.createTempFile(".straw", ".part", dir), File(dir, "a.pdf"), "application/pdf")
        val two = listOf(target(), target())
        File(dir, "a.pdf").writeText("somebody else's")
        two.map { async(Dispatchers.IO) { it.commit(source) {} } }.forEach { assertEquals(3L, it.await().sizeBytes) }
        assertEquals("somebody else's", File(dir, "a.pdf").readText())
        assertEquals(setOf("a (2).pdf", "a (3).pdf"), two.map { it.displayName }.toSet())
        two[0].abort()
        assertFalse("a stop leaves nothing", two[0].finalFile.exists())
        assertEquals(0, dir.listFiles()!!.count { it.name.endsWith(".part") })
    }

    /** Straw was closed after the file got its name and before the queue knew it. */
    @Test fun anOldPhoneFindsAFileItAlreadySaved() = runBlocking {
        val dir = File(ctx.cacheDir, "file-tasks").apply { mkdirs() }
        val source = File(dir, "done").apply { writeText("new") }
        fun target() = io.github.shajed99.straw.storage.OutputTarget.LegacyFile(ctx, File.createTempFile(".straw", ".part", dir), File(dir, "b.pdf"), "application/pdf")
        suspend fun found() = io.github.shajed99.straw.storage.OutputTarget.LegacyFile.published(ctx, source, "application/pdf")
        assertNull(found())
        val first = target().also { it.commit(source) {} }
        assertEquals("b.pdf", found()?.displayName)
        assertEquals("also after a second try", 3L, found()?.sizeBytes)
        first.finalFile.writeText("old")
        assertNull("another file of the same size", found())
        val second = target().also { it.commit(source) {} }
        second.finalFile.writeText("")
        assertNull(found())
        assertTrue("an empty file may be somebody else's", second.finalFile.exists())
        target().also { it.commit(source) {}; it.abort() }
        assertNull("a stop leaves nothing", found())
    }

    @Test fun aMissingFileSaysSo() = runBlocking {
        answer = "404 Not Found"
        assertEquals(ErrorCode.E07, (run("straw gone.pdf") as TaskOutcome.Failed).error.code)
    }

    @Test fun pausingEndsAWaitingConnection() = runBlocking {
        answer = null
        val dir = File(ctx.cacheDir, "file-tasks/9").apply { mkdirs() }
        val part = File(dir, FileDownloader.PART)
        val work = async(Dispatchers.IO) { downloader.download(url, FileTask("a.pdf"), dir) {} }
        while (part.length() < body.size / 2) delay(20)
        val start = System.nanoTime()
        work.cancelAndJoin()
        assertTrue("within a moment", System.nanoTime() - start < 3_000_000_000)
        assertTrue(work.isCancelled)
        assertEquals("what came is kept", body.size / 2L, part.length())
    }
}
