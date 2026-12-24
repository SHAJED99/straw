package io.github.shajed99.straw.spike

import android.app.Activity
import android.content.ContentValues
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMuxer
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.MediaStore
import com.yausername.youtubedl_android.YoutubeDL
import com.yausername.youtubedl_android.YoutubeDLRequest
import io.github.shajed99.straw.media.AudioTranscoder
import io.github.shajed99.straw.media.Remuxer
import org.json.JSONObject
import java.io.File
import kotlin.concurrent.thread

/**
 * S-09: no FFmpeg. Download parts with yt-dlp (no FFmpeg, no aria2c in the APK),
 * then merge with MediaMuxer and convert audio with MediaCodec / LAME, writing
 * straight into MediaStore items.
 */
class S09(private val a: Activity, private val log: (String) -> Unit) {

    private val dir = File(a.cacheDir, "spike/s09")
    private val keep = a.intent.getBooleanExtra("keep", false)
    private fun mb(b: Long) = "%.1f MB".format(b / 1_048_576.0)

    fun run() {
        val reuse = a.intent.getBooleanExtra("reuse", false)
        if (!reuse) download()
        val parts = dir.listFiles()!!.filter { !it.name.endsWith(".json") && !it.name.endsWith(".part") }
        parts.sortedBy { it.name }.forEach { log("  part ${it.name} ${mb(it.length())} tracks=${tracks(it)}") }
        fun p(name: String) = parts.firstOrNull { it.name.startsWith("$name.") }

        val mp4 = MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4
        val webm = MediaMuxer.OutputFormat.MUXER_OUTPUT_WEBM
        // Is the slow part MediaMuxer's small writes through MediaProvider's FUSE layer?
        if (a.intent.getBooleanExtra("tempOnly", false)) {
            viaTemp("avc1+m4a->mp4(temp)", p("avc"), p("m4a"), mp4, "mp4", "video/mp4")
            viaTemp("m4a->m4a(temp)", null, p("m4a"), mp4, "m4a", "audio/mp4")
            return
        }
        if (a.intent.getBooleanExtra("audioOnly", false)) {
            for (n in listOf("opus", "m4a")) {
                val ex = MediaExtractor().apply { setDataSource(p(n)!!.absolutePath); selectTrack(0) }
                val buf = java.nio.ByteBuffer.allocateDirect(1 shl 16)
                val t = System.currentTimeMillis(); var k = 0
                while (ex.readSampleData(buf, 0) >= 0) { k++; ex.sampleTime; ex.advance() }
                ex.release()
                log("RESULT S09 extract-only-$n ${System.currentTimeMillis() - t} ms packets=$k")
            }
            run {
                val bytes = p("opus")!!.readBytes()
                val src = object : android.media.MediaDataSource() {
                    override fun readAt(pos: Long, b: ByteArray, off: Int, size: Int): Int {
                        if (pos >= bytes.size) return -1
                        val n = minOf(size.toLong(), bytes.size - pos).toInt()
                        System.arraycopy(bytes, pos.toInt(), b, off, n); return n
                    }
                    override fun getSize() = bytes.size.toLong()
                    override fun close() {}
                }
                val ex = MediaExtractor().apply { setDataSource(src); selectTrack(0) }
                val buf = java.nio.ByteBuffer.allocateDirect(1 shl 16)
                val t = System.currentTimeMillis(); var k = 0
                while (ex.readSampleData(buf, 0) >= 0) { k++; ex.sampleTime; ex.advance() }
                ex.release()
                log("RESULT S09 extract-only-opus(memory) ${System.currentTimeMillis() - t} ms packets=$k")
            }
            run {
                val t = System.currentTimeMillis(); var k = 0; var last = 0L
                val buf = java.nio.ByteBuffer.allocateDirect(1 shl 16)
                io.github.shajed99.straw.media.WebmAudioReader(p("opus")!!).use { r ->
                    log("  webm reader: ${r.codecId} ${r.channels}ch ${r.sampleRate}Hz dur=${r.durationUs / 1000} ms head=${r.codecPrivate?.size}")
                    while (r.readPacket(buf) >= 0) { k++; last = r.timeUs }
                }
                log("RESULT S09 extract-only-opus(own reader) ${System.currentTimeMillis() - t} ms packets=$k lastUs=$last")
            }
            if (a.intent.getBooleanExtra("extractOnly", false)) return
            for (fast in listOf(true, false)) for (n in listOf("opus", "m4a")) {
                val t = System.currentTimeMillis(); var frames = 0L
                AudioTranscoder.decode(p(n)!!, { _, _ -> }, { _, f, _ -> frames += f }, inProcessOpus = fast)
                log("RESULT S09 decode-$n inProcess=$fast ${System.currentTimeMillis() - t} ms frames=$frames")
            }
            if (a.intent.getBooleanExtra("decodeOnly", false)) return
            for (q in listOf(2, 3)) {
                val t = System.currentTimeMillis()
                java.io.OutputStream.nullOutputStream().use { AudioTranscoder.toMp3(p("opus")!!, it, 192, q) }
                log("RESULT S09 opus->mp3 q$q ${System.currentTimeMillis() - t} ms")
            }
            return
        }
        merge("avc1+m4a->mp4", p("avc"), p("m4a"), mp4, "mp4", "video/mp4")
        merge("vp9+opus->webm", p("vp9"), p("opus"), webm, "webm", "video/webm")
        merge("vp9+m4a->mp4", p("vp9"), p("m4a"), mp4, "mp4", "video/mp4")
        merge("vp9+opus->mp4", p("vp9"), p("opus"), mp4, "mp4", "video/mp4")
        merge("av1+m4a->mp4", p("av1"), p("m4a"), mp4, "mp4", "video/mp4")
        merge("av1+opus->webm", p("av1"), p("opus"), webm, "webm", "video/webm")

        audio("opus->mp3(192)", p("opus"), "mp3", "audio/mpeg") { inp, pfd ->
            ParcelFileDescriptor.AutoCloseOutputStream(pfd.dup()).buffered(1 shl 16).use {
                AudioTranscoder.toMp3(inp, it, 192)
            }
        }
        audio("m4a->mp3(192)", p("m4a"), "mp3", "audio/mpeg") { inp, pfd ->
            ParcelFileDescriptor.AutoCloseOutputStream(pfd.dup()).buffered(1 shl 16).use {
                AudioTranscoder.toMp3(inp, it, 192)
            }
        }
        val opus = p("opus")
        viaTemp("opus->aac(128)", null, opus, mp4, "m4a", "audio/mp4") { fd -> AudioTranscoder.toAac(opus!!, fd, 128) }
    }

    // ------------------------------------------------------------ download

    private fun download() {
        dir.deleteRecursively(); dir.mkdirs()
        val url = a.intent.getStringExtra("url") ?: SpikeActivity.TEST_URL
        val ok = JscBridge.start(a.applicationContext)
        val plugin = if (ok) JscBridge.ytDlpArgs(a.applicationContext) else emptyList()
        var t = System.currentTimeMillis()
        val req = YoutubeDLRequest(emptyList<String>())
            .addCommands(listOf("--newline", "-J", "--no-playlist") + plugin + url)
            .addOption("--cache-dir", File(a.cacheDir, "ytdlp").absolutePath)
        val res = YoutubeDL.execute(req, "s09-info-$t", false, null)
        val infoFile = File(dir, "info.json").apply { writeText(res.out) }
        log("info ${System.currentTimeMillis() - t} ms (v8=$ok)")
        res.err.lines().filter { it.contains("ffmpeg", true) || it.contains("ERROR") }
            .forEach { log("  info err: ${it.take(200)}") }

        val formats = JSONObject(res.out).getJSONArray("formats")
        fun pick(test: (JSONObject) -> Boolean, rank: (JSONObject) -> Double): String? {
            var best: JSONObject? = null
            for (i in 0 until formats.length()) {
                val f = formats.getJSONObject(i)
                if (f.optString("protocol").startsWith("http") && !f.optString("format_id").contains("drc") &&
                    f.optInt("audio_channels", 2) <= 2 && test(f) && (best == null || rank(f) > rank(best))
                ) best = f
            }
            return best?.let { log("  pick ${it.getString("format_id")} ${it.optString("vcodec")}/${it.optString("acodec")} ${it.optInt("height")}p ${it.optString("ext")}"); it.getString("format_id") }
        }
        fun vid(prefix: String, maxH: Int): (JSONObject) -> Boolean = {
            it.optString("vcodec").startsWith(prefix) && it.optString("acodec", "none") == "none" && it.optInt("height") <= maxH
        }
        val h = { f: JSONObject -> f.optInt("height").toDouble() }
        val abr = { f: JSONObject -> f.optDouble("abr", 0.0) }
        val jobs = linkedMapOf(
            "avc" to pick(vid("avc1", 1080), h),
            "vp9" to (pick(vid("vp09", 720), h) ?: pick(vid("vp9", 720), h)),
            "av1" to pick(vid("av01", 720), h),
            "m4a" to pick({ it.optString("vcodec") == "none" && it.optString("ext") == "m4a" }, abr),
            "opus" to pick({ it.optString("vcodec") == "none" && it.optString("acodec") == "opus" }, abr),
        )

        t = System.currentTimeMillis()
        val threads = jobs.mapNotNull { (name, fmt) ->
            fmt ?: return@mapNotNull null.also { log("RESULT S09 dl-$name SKIP no format") }
            thread {
                val t0 = System.currentTimeMillis()
                try {
                    val r = YoutubeDLRequest(emptyList<String>()).addCommands(listOf(
                        "--newline", "--no-mtime", "--load-info-json", infoFile.absolutePath, "-f", fmt,
                        "-o", "${dir.absolutePath}/$name.%(ext)s", "--continue", "--part", "-N", "4",
                        "--fixup", "never"))
                    val out = YoutubeDL.execute(r, "s09-$name-$t0", false, null)
                    val warn = out.err.lines().filter { it.contains("ffmpeg", true) || it.contains("aria2", true) }
                    log("RESULT S09 dl-$name ok ${System.currentTimeMillis() - t0} ms ffmpegLines=${warn.size}")
                    warn.take(3).forEach { log("    ${it.take(200)}") }
                } catch (e: Exception) {
                    log("RESULT S09 dl-$name FAIL ${e.message?.lines()?.takeLast(3)?.joinToString(" | ")?.take(300)}")
                }
            }.also { it.join().let { } } // one at a time: keeps timings readable
        }
        threads.forEach { it.join() }
        log("downloads ${System.currentTimeMillis() - t} ms")
    }

    // ------------------------------------------------------------ helpers

    private fun tracks(f: File): String = extractorTracks { it.setDataSource(f.absolutePath) }

    private fun tracks(uri: Uri): String = extractorTracks { it.setDataSource(a, uri, null) }

    private fun extractorTracks(src: (MediaExtractor) -> Unit): String {
        val ex = MediaExtractor()
        return try {
            src(ex)
            (0 until ex.trackCount).joinToString(",") {
                val f = ex.getTrackFormat(it)
                val d = if (f.containsKey(MediaFormat.KEY_DURATION)) f.getLong(MediaFormat.KEY_DURATION) / 1_000_000 else -1
                "${f.getString(MediaFormat.KEY_MIME)}:${d}s"
            }
        } catch (e: Exception) { "error ${e.message}" } finally { ex.release() }
    }

    private fun pending(name: String, mime: String, video: Boolean): Uri {
        val coll = if (video) MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        else MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        return a.contentResolver.insert(coll, ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, name)
            put(MediaStore.MediaColumns.MIME_TYPE, mime)
            put(MediaStore.MediaColumns.RELATIVE_PATH, if (video) "Movies/Straw" else "Music/Straw")
            put(MediaStore.MediaColumns.IS_PENDING, 1)
        })!!
    }

    private fun writeItem(case: String, name: String, mime: String, video: Boolean, body: (ParcelFileDescriptor) -> Unit) {
        val uri = pending(name, mime, video)
        val t = System.currentTimeMillis()
        try {
            a.contentResolver.openFileDescriptor(uri, "rw")!!.use { body(it) }
            val ms = System.currentTimeMillis() - t
            a.contentResolver.update(uri, ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }, null, null)
            val size = a.contentResolver.query(uri, arrayOf(MediaStore.MediaColumns.SIZE), null, null, null)!!
                .use { it.moveToFirst(); it.getLong(0) }
            log("RESULT S09 $case ok $ms ms ${mb(size)} out=${tracks(uri)}")
        } catch (e: Throwable) {
            log("RESULT S09 $case FAIL ${System.currentTimeMillis() - t} ms ${e.javaClass.simpleName}: ${e.message?.take(200)}")
        } finally {
            if (keep) log("  kept $uri") else a.contentResolver.delete(uri, null, null)
        }
    }

    private fun merge(case: String, v: File?, au: File?, fmt: Int, ext: String, mime: String) {
        if (v == null || au == null) { log("RESULT S09 $case SKIP missing part"); return }
        viaTemp(case, v, au, fmt, ext, mime)
    }

    /** Mux into a cache file, then copy it into the MediaStore item in 1 MB blocks. */
    private fun viaTemp(
        case: String, v: File?, au: File?, fmt: Int, ext: String, mime: String,
        writer: ((java.io.FileDescriptor) -> Unit)? = null,
    ) {
        if (au == null || (v == null && ext == "mp4")) { log("RESULT S09 $case SKIP missing part"); return }
        val tmp = File(a.cacheDir, "spike/mux.tmp")
        writeItem(case, "straw-s09-${case.replace(Regex("[^a-z0-9]+"), "-")}.$ext", mime, v != null) { pfd ->
            val t0 = System.currentTimeMillis()
            java.io.RandomAccessFile(tmp, "rw").use { raf ->
                raf.setLength(0)
                if (writer != null) writer(raf.fd) else {
                    val inputs = listOfNotNull(v?.let { Remuxer.Input(it, "video/") }, Remuxer.Input(au, "audio/"))
                    Remuxer.mux(inputs, raf.fd, fmt)
                }
            }
            val t1 = System.currentTimeMillis()
            java.io.FileOutputStream(pfd.fileDescriptor).channel.use { out ->
                java.io.FileInputStream(tmp).channel.use { inp ->
                    val buf = java.nio.ByteBuffer.allocateDirect(1 shl 20)
                    while (inp.read(buf) > 0) { buf.flip(); while (buf.hasRemaining()) out.write(buf); buf.clear() }
                }
            }
            log("  $case: mux ${t1 - t0} ms, copy ${System.currentTimeMillis() - t1} ms")
            tmp.delete()
        }
    }

    private fun audio(case: String, inp: File?, ext: String, mime: String, body: (File, ParcelFileDescriptor) -> Unit) {
        if (inp == null) { log("RESULT S09 $case SKIP missing part"); return }
        writeItem(case, "straw-s09-${case.replace(Regex("[^a-z0-9]+"), "-")}.$ext", mime, false) { body(inp, it) }
    }
}
