package io.github.shajed99.straw.pipeline

import io.github.shajed99.straw.data.Progress
import io.github.shajed99.straw.errors.ErrorCode
import io.github.shajed99.straw.errors.StrawError
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.OutputStream
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.Executors

class FileDownloaderTest {
    @get:Rule val folder = TemporaryFolder()
    private val server = ServerSocket(0, 50, InetAddress.getByName("localhost"))
    private val threads = Executors.newCachedThreadPool()
    private val site get() = "http://localhost:${server.localPort}"
    private val asked = CopyOnWriteArrayList<Pair<String, Map<String, String>>>()
    private val body = ByteArray(300_000) { (it * 31).toByte() }
    private val part get() = File(folder.root, FileDownloader.PART)
    private val task = FileTask("report.pdf", userAgent = "Browser/1", referer = "https://page.example.org/a?b=1")
    private val downloader = FileDownloader({ "for=$it" }, { true }, { Long.MAX_VALUE / 4 })

    private val answers = ConcurrentHashMap<String, Exchange.() -> Unit>()

    /** One request and its answer. */
    private class Exchange(val headers: Map<String, String>, private val out: OutputStream) {
        fun head(code: Int, vararg headers: Pair<String, String>) =
            out.write(("HTTP/1.1 $code X\r\nConnection: close\r\n" + headers.joinToString("") { "${it.first}: ${it.second}\r\n" } + "\r\n").toByteArray())
        fun write(bytes: ByteArray) { out.write(bytes); out.flush() }
        fun send(code: Int, bytes: ByteArray, vararg headers: Pair<String, String>) { head(code, "Content-Length" to "${bytes.size}", *headers); write(bytes) }
    }

    @Before fun start() {
        threads.execute { while (!server.isClosed) runCatching { server.accept() }.getOrNull()?.let { s -> threads.execute { s.use { runCatching { serve(it) } } } } }
    }
    @After fun stop() { server.close(); threads.shutdownNow() }

    private fun serve(s: Socket) {
        val lines = s.getInputStream().bufferedReader().lineSequence().takeWhile { it.isNotEmpty() }.toList()
        val path = lines[0].split(' ')[1]
        val headers = lines.drop(1).associate { it.substringBefore(':').lowercase() to it.substringAfter(':').trim() }
        asked += path to headers
        Exchange(headers, s.getOutputStream()).(answers[path.substringBefore('?')]!!)()
    }
    private fun on(path: String, answer: Exchange.() -> Unit) { answers[path] = answer }
    /** Says it sends everything, and stops after [n] bytes. */
    private fun Exchange.cut(n: Int, vararg headers: Pair<String, String>) { head(200, "Content-Length" to "${body.size}", *headers); write(body.copyOf(n)) }
    private fun clear() = folder.root.listFiles()!!.forEach { it.delete() }
    /** A download of [path] that stopped after 1000 bytes. */
    private fun begun(path: String, version: String = "\"v1\"") {
        clear()
        part.writeBytes(body.copyOf(1000))
        File(folder.root, "file.version").writeText("$version\n${body.size}\n$site$path")
    }
    private fun get(path: String, request: FileTask = task, with: FileDownloader = downloader, progress: (Progress) -> Unit = {}) =
        runBlocking { with.download(site + path, request, folder.root, progress) }
    private fun fails(path: String, request: FileTask = task, with: FileDownloader = downloader): StrawError =
        assertThrows(StrawError::class.java) { get(path, request, with) }

    @Test fun savesTheFileAndSaysWhatABrowserSays() {
        on("/f") { send(200, body, "Content-Type" to "application/pdf") }
        val seen = mutableListOf<Progress>()
        assertArrayEquals(body, get("/f") { seen += it }.readBytes())
        assertEquals(Progress(body.size.toLong(), body.size.toLong(), null, null), seen.last())
        val h = asked.single().second
        assertEquals("Browser/1", h["user-agent"])
        assertEquals("identity", h["accept-encoding"])
        assertNull("a secure page is not named to an open address", h["referer"])
        assertEquals("for=$site/f", h["cookie"])
        assertNull(h["range"])
    }

    @Test fun aPrivateTabSendsNoCookies() {
        on("/f") { send(200, body) }
        get("/f", task.copy(secret = true))
        assertNull(asked.single().second["cookie"])
    }

    @Test fun everyAddressOfARedirectGetsItsOwnCookies() {
        on("/start") { send(302, ByteArray(0), "Location" to "/next?x=1") }
        on("/next") { send(307, ByteArray(0), "Location" to "$site/f") }
        on("/f") { send(200, body) }
        assertArrayEquals(body, get("/start").readBytes())
        assertEquals(listOf("for=$site/start", "for=$site/next?x=1", "for=$site/f"), asked.map { it.second["cookie"] })
    }

    @Test fun aRedirectToAPrivateAddressIsRefused() {
        on("/start") { send(302, ByteArray(0), "Location" to "/router") }
        on("/router") { send(200, body) }
        assertEquals(ErrorCode.E01, fails("/start", with = FileDownloader({ null }, { "router" !in it }, { Long.MAX_VALUE / 4 })).code)
        assertEquals(listOf("/start"), asked.map { it.first })
        val real = FileDownloader({ null }, free = { Long.MAX_VALUE / 4 })
        assertEquals("only public https", ErrorCode.E01, fails("/router", with = real).code)
    }

    @Test fun anEndlessRedirectStops() {
        on("/loop") { send(302, ByteArray(0), "Location" to "/loop") }
        assertEquals(ErrorCode.E99, fails("/loop").code)
        assertEquals(11, asked.size)
    }

    @Test fun goesOnWhereItStopped() {
        var first = true
        on("/f") {
            if (first) { first = false; return@on cut(100_000, "ETag" to "\"v1\"") }
            val from = headers.getValue("range").removePrefix("bytes=").removeSuffix("-").toInt()
            send(206, body.copyOfRange(from, body.size), "Content-Range" to "bytes $from-${body.size - 1}/${body.size}")
        }
        assertEquals("a lost connection is tried again", ErrorCode.E05, fails("/f").code)
        val had = part.length()
        assertTrue("$had", had in 1..100_000)
        val seen = mutableListOf<Progress>()
        assertArrayEquals(body, get("/f") { seen += it }.readBytes())
        assertEquals("bytes=$had-", asked[1].second["range"])
        assertEquals("\"v1\"", asked[1].second["if-range"])
        assertTrue("counted from the start", seen.first().downloadedBytes > had)
    }

    @Test fun anotherVersionStartsAgain() {
        begun("/f", "\"old\"")
        on("/f") { send(200, body, "ETag" to "\"new\"") }
        assertArrayEquals(body, get("/f").readBytes())
        assertEquals("bytes=1000-", asked.single().second["range"])
    }

    @Test fun aPartWithoutAVersionIsNotUsed() {
        var first = true
        on("/f") { if (first) { first = false; cut(100_000, "ETag" to "W/\"weak\"") } else send(200, body) }
        fails("/f")
        assertArrayEquals(body, get("/f").readBytes())
        assertNull(asked[1].second["range"])
    }

    @Test fun aRefusedRestStartsAgain() {
        begun("/f")
        on("/f") { if ("range" in headers) send(416, ByteArray(0)) else send(200, body) }
        assertArrayEquals(body, get("/f").readBytes())
    }

    /** Every one of these would put bytes of something else after the ones that are here. */
    @Test fun theWrongRestIsNeverJoined() {
        val rest = ByteArray(body.size - 1000) { 7 }
        val whole = "bytes 1000-${body.size - 1}/${body.size}"
        val wrong = listOf(
            arrayOf("Content-Range" to "bytes 0-9/${body.size}"),
            arrayOf("Content-Range" to "bytes 1000-1999/${body.size}"),
            arrayOf("Content-Range" to "bytes 1000-1999/*"),
            arrayOf("Content-Range" to "bytes 1000-${body.size}/${body.size + 1}"),
            arrayOf(),
            arrayOf("Content-Range" to whole, "ETag" to "\"v2\""),
            arrayOf("Content-Range" to whole, "ETag" to "W/\"other\""),
            arrayOf("Content-Range" to whole, "Content-Encoding" to "gzip"),
        )
        for (headers in wrong) {
            begun("/f")
            asked.clear()
            on("/f") { if ("range" in this.headers) send(206, rest, *headers) else send(200, body) }
            assertArrayEquals(headers.contentToString(), body, get("/f").readBytes())
            assertEquals(listOf(true, false), asked.map { "range" in it.second })
        }
    }

    @Test fun aServerThatHasAnotherFileIsNotToldAboutThePart() {
        begun("/one")
        asked.clear()
        on("/f") { send(302, ByteArray(0), "Location" to "/two") }
        on("/two") { send(200, body, "ETag" to "\"v1\"") }
        assertArrayEquals(body, get("/f").readBytes())
        assertTrue(asked.none { "range" in it.second || "if-range" in it.second })
    }

    @Test fun aLinkSignedAnewGoesOnWhenTheETagIsTheSame() {
        val answer: Exchange.() -> Unit = {
            if ("range" !in headers) send(200, body)
            else send(206, body.copyOfRange(1000, body.size), "Content-Range" to "bytes 1000-${body.size - 1}/${body.size}",
                (if (headers["if-range"]!!.startsWith('"')) "ETag" else "Last-Modified") to headers["if-range"]!!)
        }
        for ((version, goesOn) in listOf("\"v1\"" to true, "Thu, 31 Dec 2026 08:00:00 GMT" to false)) {
            begun("/f?key=1", version)
            asked.clear()
            on("/f", answer)
            assertArrayEquals(body, get("/f?key=2").readBytes())
            assertEquals("a date alone does not tell two files apart", goesOn, "range" in asked.single().second)
        }
    }

    /** Another key may mean another file, so silence is not enough there. */
    @Test fun aRestWithoutAVersionIsNotJoinedAtAnotherAddress() {
        for ((path, goesOn) in listOf("/f?id=100" to true, "/f?id=101" to false)) {
            begun("/f?id=100")
            asked.clear()
            on("/f") { if ("range" in headers) send(206, body.copyOfRange(1000, body.size), "Content-Range" to "bytes 1000-${body.size - 1}/${body.size}") else send(200, body) }
            assertArrayEquals(body, get(path).readBytes())
            assertEquals(path, if (goesOn) 1 else 2, asked.size)
        }
    }

    @Test fun addedAgainOnlyTheSameFileGoesOn() {
        val old = io.github.shajed99.straw.data.TaskEntity(normalisedUrl = "u", sourceUrl = "https://a.example.org/f", kind = io.github.shajed99.straw.bridge.MediaKind.FILE, fileRequest = task.toJson(), createdAtMs = 0, updatedAtMs = 0)
        fun FileTask.goesOn(from: io.github.shajed99.straw.data.TaskEntity = old, url: String = old.sourceUrl) = continues(from, url)
        assertTrue(task.copy(name = "other name.pdf").goesOn())
        assertFalse(task.goesOn(url = "https://a.example.org/g"))
        assertFalse("a private tab gets what the site gives to nobody in particular", task.copy(secret = true).goesOn())
        assertFalse(task.goesOn(old.copy(fileRequest = null)))
    }

    @Test fun aPartNobodyAskedForIsRefused() {
        on("/f") { send(206, ByteArray(10), "Content-Range" to "bytes 0-9/${body.size}") }
        assertEquals(ErrorCode.E05, fails("/f").code)
    }

    @Test fun aRefusalKeepsWhatIsThere() {
        begun("/f")
        on("/f") { send(503, ByteArray(0)) }
        assertEquals(ErrorCode.E05, fails("/f").code)
        assertEquals(1000, part.length())
        on("/f") { send(206, body.copyOfRange(1000, body.size), "Content-Range" to "bytes 1000-${body.size - 1}/${body.size}", "ETag" to "\"v1\"") }
        assertEquals(body.size.toLong(), get("/f").length())
        assertEquals("bytes=1000-", asked.last().second["range"])
    }

    @Test fun aFinishedFileIsNotAskedForAgain() {
        on("/f") { send(200, body) }
        get("/f")
        on("/f") { send(403, ByteArray(0)) }
        assertArrayEquals(body, get("/f").readBytes())
        assertEquals(1, asked.size)
    }

    @Test fun aFilePackedForTheWayIsUnpacked() {
        val zipped = java.io.ByteArrayOutputStream().also { o -> java.util.zip.GZIPOutputStream(o).use { it.write(body) } }.toByteArray()
        on("/f") { send(200, zipped, "Content-Encoding" to "gzip", "ETag" to "\"v1\"") }
        assertArrayEquals(body, get("/f").readBytes())
        assertFalse(File(folder.root, "file.version").exists())
        clear()
        assertArrayEquals("it is a .gz itself", zipped, get("/f", task.copy(name = "a.tar.gz")).readBytes())
        clear()
        on("/f") { send(200, zipped, "Content-Encoding" to "br") }
        assertEquals(ErrorCode.E99, fails("/f").code)
        assertEquals(ErrorCode.E99, fails("/f", task.copy(name = "a.tar.gz")).code)
    }

    @Test fun anOldPartMakesRoomBeforeSpaceIsCounted() {
        part.writeBytes(ByteArray(200_000))
        on("/f") { send(200, body) }
        val phone = { _: File -> 700_000L - part.length() }
        assertArrayEquals(body, get("/f", with = FileDownloader({ null }, { true }, phone)).readBytes())
    }

    @Test fun refusalsHaveTheirOwnCodes() {
        for ((status, code) in mapOf(401 to ErrorCode.E02, 403 to ErrorCode.E99, 404 to ErrorCode.E07, 410 to ErrorCode.E07,
            429 to ErrorCode.E09, 500 to ErrorCode.E05, 503 to ErrorCode.E05)) {
            on("/s$status") { send(status, "no".toByteArray()) }
            assertEquals("$status", code, fails("/s$status").code)
        }
        assertFalse("nothing is kept from a refusal", part.exists())
    }

    @Test fun aPageIsNotTheFile() {
        val page = "<h1>Log in</h1>".toByteArray()
        on("/f") { send(200, page, "Content-Type" to "text/html; charset=utf-8") }
        assertEquals(ErrorCode.E12, fails("/f").code)
        assertArrayEquals("asked for a page", page, get("/f", task.copy(name = "notes.html")).readBytes())
        clear()
        on("/g") { send(200, page, "Content-Type" to "text/html", "Content-Disposition" to "attachment; filename=x") }
        assertArrayEquals("offered as a file", page, get("/g").readBytes())
    }

    @Test fun aFullPhoneIsNoticedBeforeTheDownload() {
        on("/f") { send(200, body) }
        val e = fails("/f", with = FileDownloader({ null }, { true }, { 1000 }))
        assertEquals(ErrorCode.E06, e.code)
        assertTrue(e.requiredBytes!! > body.size)
        assertFalse(part.exists())
    }

    @Test fun anUnknownSizeAndAnEmptyFileWork() {
        on("/chunks") { head(200); write(body) }
        val seen = mutableListOf<Progress>()
        assertArrayEquals(body, get("/chunks") { seen += it }.readBytes())
        assertNull(seen.first().totalBytes)
        clear()
        on("/empty") { send(200, ByteArray(0)) }
        assertTrue(get("/empty").let { it.exists() && it.length() == 0L })
    }

    @Test fun theRefererShowsAPageOnlyToItsOwnSite() {
        val page = "https://a.example.org/p?q=1#top"
        assertEquals("https://a.example.org/p?q=1", FileDownloader.referer(page, "https://a.example.org/f"))
        assertEquals("https://a.example.org/", FileDownloader.referer(page, "https://b.example.org/f"))
        assertNull(FileDownloader.referer(page, "http://a.example.org/f"))
        assertNull(FileDownloader.referer(null, "https://a.example.org/f"))
        assertEquals("https://a.example.org/", FileDownloader.referer("https://a.example.org/", "https://a.example.org/f", true))
        assertNull("a private page is not named to another site", FileDownloader.referer("https://a.example.org/", "https://b.example.org/f", true))
    }

    @Test fun theTaskSurvivesTheDatabase() {
        val whole = FileTask("a.zip", "application/zip", 5, "UA", "https://e.org/", true)
        assertEquals(whole, FileTask.parse(whole.toJson()))
        assertNull(FileTask.parse(null))
        assertNull(FileTask.parse("{"))
        assertEquals("", FileTask("README").ext)
    }
}
