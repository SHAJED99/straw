package io.github.shajed99.straw.pipeline

import io.github.shajed99.straw.browser.BrowserSource
import io.github.shajed99.straw.data.Progress
import io.github.shajed99.straw.data.TaskEntity
import io.github.shajed99.straw.errors.ErrorCode
import io.github.shajed99.straw.errors.StrawError
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.atomic.AtomicReference
import java.util.zip.GZIPInputStream

/** What the browser knew about a linked file (TaskEntity.fileRequest). Its address is the task's. */
@Serializable
data class FileTask(
    /** With its extension. */
    val name: String,
    val mime: String? = null,
    val size: Long? = null,
    val userAgent: String? = null,
    /** The page with the link. */
    val referer: String? = null,
    /** Chosen in a private tab: no cookies. */
    val secret: Boolean = false,
) {
    val ext: String get() = name.substringAfterLast('.', "")
    fun toJson() = json.encodeToString(serializer(), this)
    /** Whether the part [old] left belongs to this file at [url]. [FileDownloader] checks its version. */
    fun continues(old: TaskEntity, url: String) = old.sourceUrl == url && parse(old.fileRequest)?.secret == secret

    companion object {
        private val json = Json { ignoreUnknownKeys = true }
        fun parse(text: String?): FileTask? = text?.let { runCatching { json.decodeFromString(serializer(), it) }.getOrNull() }
    }
}

/**
 * Downloads a file that is no video, as a browser would (SDD 8.12): with the site's own cookies, by
 * public https addresses only, and going on where it stopped when the server can. The cookies are
 * read for each address of a redirect, so no site gets those of another.
 */
class FileDownloader(
    private val cookies: (url: String) -> String?,
    private val allowed: (url: String) -> Boolean = { BrowserSource.page(it) != null },
    private val free: (File) -> Long = { android.os.StatFs(it.absolutePath).availableBytes },
) {
    /** Returns the whole file in [workDir]. Network trouble is E05, so the caller tries again. */
    suspend fun download(url: String, request: FileTask, workDir: File, onProgress: (Progress) -> Unit): File = withContext(Dispatchers.IO) {
        // Saving it was interrupted. A link that works once would not give it again.
        val done = File(workDir, DONE)
        if (done.exists()) return@withContext done
        val part = File(workDir, PART)
        val connection = AtomicReference<HttpURLConnection?>()
        coroutineScope {
            // A read that waits for the network ends only when its connection does.
            val stopper = launch { try { awaitCancellation() } finally { connection.get()?.disconnect() } }
            try {
                transfer(url, request, part, connection, onProgress)
            } catch (e: IOException) {
                ensureActive()
                if (isFull(e)) throw e
                throw StrawError(ErrorCode.E05, e.message ?: "Connection lost", e.stackTraceToString())
            } finally {
                stopper.cancel()
            }
        }
        if (!part.renameTo(done)) throw IOException("cannot rename ${part.name}")
        done
    }

    private suspend fun transfer(url: String, request: FileTask, part: File, connection: AtomicReference<HttpURLConnection?>, onProgress: (Progress) -> Unit) = coroutineScope {
        val mark = File(part.parentFile, MARK)
        val old = Mark.read(mark)?.takeIf { part.length() in 1 until it.total }
        var have = if (old == null) 0L else part.length()
        var c = open(url, request, have, old, connection)
        if (old != null && c.responseCode in listOf(206, 416) && !continues(c, have, old)) {
            c.disconnect()
            c = open(url, request, 0, null, connection)
        }
        refuse(c.responseCode)
        if (c.responseCode != 206) have = 0
        else if (have == 0L) throw IOException("The server sent only a part of the file")
        if (isPage(c, request)) throw StrawError(ErrorCode.E12, "The site sent a web page instead of the file")
        // Packed only for the way, although it was asked not to. A file that is packed itself stays so.
        val coding = c.contentEncoding.orEmpty().trim().lowercase()
        val gzip = coding == "gzip" || coding == "x-gzip"
        val packed = gzip && request.ext.lowercase() !in setOf("gz", "tgz", "svgz")
        if (!gzip && coding !in setOf("", "identity")) throw StrawError(ErrorCode.E99, "The site packed the file in a way Straw cannot read: $coding")
        val total = if (have > 0) old!!.total else c.contentLengthLong.takeIf { it >= 0 && !packed }
        // Before the check for space, which may need the room of an old part.
        if (have == 0L) {
            part.delete()
            Mark.of(c, total).let { if (it == null) mark.delete() else it.write(mark) }
        }
        if (total != null) {
            // The finished file is copied from here to the Downloads folder.
            val missing = (total - have) + total + total / 10 - free(part.parentFile!!)
            if (missing > 0) throw StrawError(ErrorCode.E06, "Not enough free space: ${missing / 1_048_576 + 1} MB more needed", requiredBytes = missing)
        }
        FileOutputStream(part, have > 0).use { out ->
            val block = ByteArray(1 shl 16)
            var since = System.nanoTime()
            var before = have
            var speed: Long? = null
            (if (packed) GZIPInputStream(c.inputStream) else c.inputStream).use { input ->
                while (true) {
                    ensureActive()
                    val n = input.read(block)
                    if (n < 0) break
                    out.write(block, 0, n)
                    have += n
                    val passed = System.nanoTime() - since
                    if (passed >= 1_000_000_000) {
                        val now = (have - before) * 1_000_000_000 / passed
                        speed = speed?.let { (it * 2 + now) / 3 } ?: now
                        since += passed
                        before = have
                    }
                    onProgress(Progress(have, total, speed, speed?.takeIf { it > 0 }?.let { s -> total?.let { (it - have) / s } }))
                }
            }
        }
        c.disconnect()
        if (total != null && have != total) throw IOException("Received $have of $total bytes")
        onProgress(Progress(have, have, null, null))
    }

    private fun open(start: String, request: FileTask, from: Long, old: Mark?, connection: AtomicReference<HttpURLConnection?>): HttpURLConnection {
        var url = start
        repeat(MAX_REDIRECTS + 1) {
            if (!allowed(url)) throw StrawError(ErrorCode.E01, "The file is not at a public https address")
            val c = URL(url).openConnection() as HttpURLConnection
            connection.set(c)
            c.connectTimeout = 15_000
            c.readTimeout = 30_000
            c.instanceFollowRedirects = false
            c.useCaches = false
            request.userAgent?.let { c.setRequestProperty("User-Agent", it) }
            c.setRequestProperty("Accept", "*/*")
            // The bytes as they are: parts and the size count those.
            c.setRequestProperty("Accept-Encoding", "identity")
            referer(request.referer, url, request.secret)?.let { c.setRequestProperty("Referer", it) }
            if (!request.secret) cookies(url)?.let { c.setRequestProperty("Cookie", it) }
            // Another server would learn what this one said about the file.
            if (old?.isAt(url) == true) {
                c.setRequestProperty("Range", "bytes=$from-")
                c.setRequestProperty("If-Range", old.version)
            }
            if (c.responseCode !in listOf(301, 302, 303, 307, 308)) return c
            val next = c.getHeaderField("Location") ?: throw IOException("HTTP ${c.responseCode} without Location")
            c.disconnect()
            val to = URL(URL(url), next).toString()
            url = BrowserSource.secure(to) ?: to
        }
        throw StrawError(ErrorCode.E99, "Too many redirects")
    }

    /** Whether the answer is the whole rest of the same file. */
    private fun continues(c: HttpURLConnection, from: Long, old: Mark): Boolean {
        val (start, end, total) = RANGE.find(c.getHeaderField("Content-Range").orEmpty())?.destructured ?: return false
        // An answer may leave out the version it was asked about, but not at another address.
        val silent = c.getHeaderField("ETag") == null && c.getHeaderField("Last-Modified") == null && c.url.toString() == old.place
        return c.responseCode == 206 && start.toLongOrNull() == from && end.toLongOrNull() == old.total - 1 && total.toLongOrNull() == old.total &&
            old.isAt(c.url.toString()) && (silent || Mark.version(c) == old.version) && c.contentEncoding.orEmpty().lowercase() in setOf("", "identity")
    }

    /** Which file a part belongs to: its version, size and where it came from after redirects. */
    private class Mark(val version: String, val total: Long, val place: String) {
        /**
         * An ETag names the bytes, so only the keys behind the ? may differ: many sites sign each link anew. A date
         * alone can be the same for two files, so then the whole address must be.
         */
        fun isAt(url: String) = if (version.startsWith('"')) url.substringBefore('?') == place.substringBefore('?') else url == place

        fun write(to: File) = to.writeText("$version\n$total\n$place")

        companion object {
            /** Null when nobody could tell later whether a rest belongs to the same file. */
            fun of(c: HttpURLConnection, total: Long?) = version(c)?.let { v -> total?.let { Mark(v, it, c.url.toString()) } }
            fun read(from: File) = runCatching { from.readLines().let { Mark(it[0], it[1].toLong(), it[2]) } }.getOrNull()
            /** A weak ETag does not promise the same bytes. */
            fun version(c: HttpURLConnection): String? = c.getHeaderField("ETag")?.takeUnless { it.startsWith("W/") } ?: c.getHeaderField("Last-Modified")
        }
    }

    private fun refuse(code: Int) {
        if (code == 200 || code == 206) return
        // Worded like the engine's, which the app already reads.
        val text = "HTTP Error $code"
        throw StrawError(when (code) {
            401 -> ErrorCode.E02
            404, 410 -> ErrorCode.E07
            429 -> ErrorCode.E09
            408, in 500..599 -> ErrorCode.E05
            else -> ErrorCode.E99
        }, text, text)
    }

    /** A login page or a notice in place of the file. A page that is offered as a file is one. */
    private fun isPage(c: HttpURLConnection, request: FileTask): Boolean {
        val type = c.contentType.orEmpty().substringBefore(';').trim().lowercase()
        return type in PAGES && request.mime !in PAGES && request.ext.lowercase() !in setOf("html", "htm", "xhtml") &&
            c.getHeaderField("Content-Disposition")?.trimStart()?.startsWith("attachment", true) != true
    }

    companion object {
        const val PART = "file.part"
        const val DONE = "file.done"
        private const val MARK = "file.version"
        private const val MAX_REDIRECTS = 10
        private val PAGES = setOf("text/html", "application/xhtml+xml")
        private val RANGE = Regex("""bytes (\d+)-(\d+)/(\d+|\*)""")

        private fun isFull(e: IOException) = generateSequence<Throwable>(e) { it.cause }.take(8)
            .any { c -> c.message?.let { "ENOSPC" in it || "No space left" in it } == true }

        /** What browsers send by default: the page to its own site, only the site's address to others. A [secret] page is not named to others. */
        internal fun referer(page: String?, to: String, secret: Boolean = false): String? {
            val from = page?.let { runCatching { URL(it) }.getOrNull() } ?: return null
            val target = URL(to)
            if (from.protocol == "https" && target.protocol != "https") return null
            val origin = "${from.protocol}://${from.authority.substringAfterLast('@')}"
            return if (origin == "${target.protocol}://${target.authority.substringAfterLast('@')}") page.substringBefore('#') else "$origin/".takeUnless { secret }
        }
    }
}
