package io.github.shajed99.straw.spike

import android.app.Activity
import android.content.ContentValues
import android.media.MediaMetadataRetriever
import android.os.Build
import android.os.Bundle
import android.provider.MediaStore
import android.util.Log
import android.view.WindowManager
import android.widget.ScrollView
import android.widget.TextView
import com.yausername.aria2c.Aria2c
import com.yausername.ffmpeg.FFmpeg
import com.yausername.youtubedl_android.YoutubeDL
import com.yausername.youtubedl_android.YoutubeDLRequest
import com.yausername.youtubedl_android.YoutubeDLResponse
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import kotlin.concurrent.thread

/**
 * Throw-away harness for the spikes in SDD section 14. Debug builds only.
 * Each spike logs lines starting with "RESULT" to logcat tag STRAW_SPIKE.
 */
class SpikeActivity : Activity() {

    private lateinit var out: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        out = TextView(this).apply {
            textSize = 11f
            setPadding(24, 48, 24, 24)
            setTextIsSelectable(true)
        }
        setContentView(ScrollView(this).apply { addView(out) })
        val which = intent.getStringExtra("spike") ?: "S01"
        if (!running.compareAndSet(false, true)) {
            log("already running; ignoring second start")
            return
        }
        thread(name = "spike") {
            try {
                val t0 = System.currentTimeMillis()
                initEngine()
                log("engine init ${System.currentTimeMillis() - t0} ms")
                when (which) {
                    "S01" -> s01()
                    "S02" -> s02()
                    "S03" -> s03()
                    "S04" -> s04()
                    "S06" -> s06()
                    "INFO" -> engineInfo()
                    "INFOV" -> infoVerbose()
                    else -> log("unknown spike $which")
                }
            } catch (t: Throwable) {
                log("RESULT $which CRASH ${t.javaClass.simpleName}: ${t.message}")
                Log.e(TAG, "crash", t)
            }
            log("DONE $which")
            running.set(false)
        }
    }

    // ---------------------------------------------------------------- helpers

    private fun log(s: String) {
        Log.i(TAG, s)
        runOnUiThread { out.append(s + "\n") }
    }

    private fun initEngine() {
        YoutubeDL.init(applicationContext)
        FFmpeg.init(applicationContext)
        Aria2c.init(applicationContext)
    }

    private val common = listOf(
        "--no-warnings", "--newline", "--no-mtime", "--socket-timeout", "20",
    )

    private fun yt(
        args: List<String>,
        pid: String? = null,
        onLine: ((String) -> Unit)? = null,
    ): YoutubeDLResponse {
        val req = YoutubeDLRequest(emptyList<String>()).addCommands(common + args)
        return YoutubeDL.execute(req, pid) { _, _, line -> onLine?.invoke(line) }
    }

    private val packagesDir get() = File(noBackupFilesDir, "youtubedl-android/packages")
    private val ffmpegBin get() = File(applicationInfo.nativeLibraryDir, "libffmpeg.so")
    private val ytDlpFile get() = File(noBackupFilesDir, "youtubedl-android/yt-dlp/yt-dlp")

    /** Runs the bundled FFmpeg directly, as Straw's FfmpegRunner will (SDD 7.5). */
    private fun ffmpeg(args: List<String>): Pair<Int, String> {
        val pb = ProcessBuilder(listOf(ffmpegBin.absolutePath) + args).redirectErrorStream(true)
        pb.environment()["LD_LIBRARY_PATH"] =
            "$packagesDir/ffmpeg/usr/lib:$packagesDir/python/usr/lib"
        val p = pb.start()
        val text = p.inputStream.bufferedReader().readText()
        return p.waitFor() to text
    }

    /** Stream lines from `ffmpeg -i file`, used as a cheap ffprobe. */
    private fun probe(f: String): List<String> =
        ffmpeg(listOf("-hide_banner", "-i", f)).second.lines()
            .filter { it.trimStart().startsWith("Stream #") || it.contains("Duration:") }
            .map { it.trim() }

    private fun mb(bytes: Long) = "%.1f MB".format(bytes / 1_048_576.0)

    private fun work(name: String) =
        File(cacheDir, "spike/$name").apply { deleteRecursively(); mkdirs() }

    private val partsDir get() = File(cacheDir, "spike/parts")

    // ----------------------------------------------------------------- INFO

    private fun engineInfo() {
        log("nativeLibraryDir=${applicationInfo.nativeLibraryDir}")
        File(applicationInfo.nativeLibraryDir).listFiles()?.sortedBy { it.name }?.forEach {
            log("  ${it.name} ${mb(it.length())}")
        }
        log("yt-dlp file=$ytDlpFile ${mb(ytDlpFile.length())}")
        log("yt-dlp --version: ${yt(listOf("--version")).out.trim()}")
    }

    /** Where do the seconds of an info call go? Every verbose line, timestamped. */
    private fun infoVerbose() {
        val url = intent.getStringExtra("url") ?: TEST_URL
        var extra = intent.getStringExtra("args")?.split(' ')?.filter { it.isNotBlank() } ?: emptyList()
        if (intent.getBooleanExtra("v8", false)) {
            val ok = JscBridge.start(applicationContext)
            log("S08 bridge started=$ok port=${JscBridge.port}")
            if (ok) extra = extra + JscBridge.ytDlpArgs(applicationContext)
        }
        val t = System.currentTimeMillis()
        val req = YoutubeDLRequest(emptyList<String>())
            .addCommands(common + listOf("-v", "-J", "--no-playlist") + extra + url)
        if (intent.getBooleanExtra("cache", false)) {
            req.addOption("--cache-dir", File(cacheDir, "ytdlp").absolutePath)
        }
        try {
            val res = YoutubeDL.execute(req, "infov-$t", false) { _, _, line ->
                if (!line.startsWith("{")) log("+${System.currentTimeMillis() - t} ${line.take(160)}")
            }
            val fm = JSONObject(res.out).optJSONArray("formats")
            var maxH = 0; var n = 0; var audio = 0
            if (fm != null) for (i in 0 until fm.length()) {
                val f = fm.getJSONObject(i); n++
                if (f.optString("vcodec") != "none") maxH = maxOf(maxH, f.optInt("height", 0))
                else if (f.optString("acodec", "none") != "none") audio++
            }
            log("RESULT INFOV ok ${System.currentTimeMillis() - t} ms formats=$n maxHeight=$maxH audioOnly=$audio args=$extra")
            res.err.lines().filter { it.contains("Solving") || it.contains("WARNING") || it.contains("lugin") || it.contains("JS Challenge") || it.contains("strawv8") }
                .forEach { log("  err: ${it.take(150)}") }
        } catch (e: Exception) {
            log("RESULT INFOV failed ${System.currentTimeMillis() - t} ms ${e.message?.take(200)}")
        }
    }

    // ----------------------------------------------------------------- S-01

    /**
     * S-01: two yt-dlp processes at once from one saved info JSON, each with its
     * own process id; destroy the video part midway and check it resumes.
     */
    private fun s01() {
        val dir = partsDir.apply { deleteRecursively(); mkdirs() }
        var t = System.currentTimeMillis()
        val infoText = yt(listOf("-J", "--no-playlist", TEST_URL)).out
        val infoFile = File(dir, "info.json").apply { writeText(infoText) }
        log("info: ${System.currentTimeMillis() - t} ms, json ${mb(infoFile.length())}")

        val formats = JSONObject(infoText).getJSONArray("formats")
        var video: JSONObject? = null
        var audio: JSONObject? = null
        for (i in 0 until formats.length()) {
            val f = formats.getJSONObject(i)
            val vc = f.optString("vcodec", "none")
            val ac = f.optString("acodec", "none")
            val h = f.optInt("height", 0)
            if (vc.startsWith("avc1") && ac == "none" && h <= 720 &&
                f.optString("protocol").startsWith("http") &&
                (video == null || h > video.optInt("height"))
            ) video = f
            if (vc == "none" && f.optString("ext") == "m4a" &&
                !f.getString("format_id").contains("drc") && f.optInt("audio_channels", 2) <= 2 &&
                (audio == null || f.optDouble("abr", 0.0) > audio.optDouble("abr", 0.0))
            ) audio = f
        }
        requireNotNull(video) { "no avc1 <=720p format" }
        requireNotNull(audio) { "no m4a audio format" }
        log("video ${video.getString("format_id")} ${video.optInt("height")}p, " +
            "audio ${audio.getString("format_id")} ${audio.optDouble("abr")}k")

        fun partArgs(fmt: String, letter: String) = listOf(
            "--load-info-json", infoFile.absolutePath, "-f", fmt,
            "-o", "${dir.absolutePath}/$letter.%(ext)s", "--continue", "--part", "-N", "4",
            "--fixup", "never",
            "--progress-template",
            "download:[straw] %(progress.downloaded_bytes)s/%(progress.total_bytes)s/" +
                "%(progress.total_bytes_estimate)s/%(progress.speed)s/%(progress.eta)s",
        )

        fun bytesOf(line: String): Long? =
            if (line.startsWith("[straw] ")) line.removePrefix("[straw] ").substringBefore('/')
                .toLongOrNull() else null

        val vFmt = video.getString("format_id")
        val aFmt = audio.getString("format_id")
        var vStart = 0L; var vEnd = 0L; var aStart = 0L; var aEnd = 0L
        var killedAt = 0L
        var killed = false

        t = System.currentTimeMillis()
        val vPid = "v-$t"
        var lastLog = 0L
        val vThread = thread {
            vStart = System.currentTimeMillis()
            try {
                yt(partArgs(vFmt, "v"), vPid) { line ->
                    val b = bytesOf(line) ?: return@yt
                    val now = System.currentTimeMillis()
                    if (now - lastLog > 5000) { lastLog = now; log("  v ${mb(b)}") }
                    if (!killed && b > 8_000_000) {
                        killed = true
                        killedAt = b
                        thread { log("destroy v: ${YoutubeDL.destroyProcessById(vPid)}") }
                    }
                }
                log("v finished before kill")
            } catch (e: YoutubeDL.CanceledException) {
                log("v cancelled at ${mb(killedAt)}")
            } catch (e: Exception) {
                log("v error ${e.message?.take(200)}")
            }
            vEnd = System.currentTimeMillis()
        }
        var aError: String? = null
        val aThread = thread {
            aStart = System.currentTimeMillis()
            try {
                yt(partArgs(aFmt, "a"), "a-$t")
            } catch (e: Exception) {
                aError = e.message?.take(200)
            }
            aEnd = System.currentTimeMillis()
            log("a done in ${aEnd - aStart} ms error=$aError")
        }
        vThread.join()
        val overlap = aStart in 1 until vEnd
        log("RESULT S01 parallel=${overlap} (v started ${vStart - t} ms, killed ${vEnd - t} ms; a started ${aStart - t} ms)")

        Thread.sleep(500)
        val part = dir.listFiles()?.firstOrNull { it.name.startsWith("v.") && it.name.endsWith(".part") }
        log("v .part after destroy: ${part?.name} ${part?.let { mb(it.length()) }}")

        var resumedLine: String? = null
        var firstBytes: Long? = null
        val r0 = System.currentTimeMillis()
        yt(partArgs(vFmt, "v"), "v2-$t") { line ->
            if (line.contains("Resuming download", ignoreCase = true)) resumedLine = line
            if (firstBytes == null) firstBytes = bytesOf(line)
        }
        aThread.join()
        log("v second run ${System.currentTimeMillis() - r0} ms; first progress at ${firstBytes?.let { mb(it) }}")
        log("resume line: $resumedLine")
        val files = dir.listFiles()!!.sortedBy { it.name }
        files.forEach { log("  ${it.name} ${mb(it.length())}") }
        val resumed = resumedLine != null || (firstBytes ?: 0) >= 1_000_000
        val complete = files.any { it.name == "v.mp4" } && files.any { it.name == "a.m4a" } &&
            files.none { it.name.endsWith(".part") }
        log("RESULT S01 resume=$resumed complete=$complete")
    }

    // ----------------------------------------------------------------- S-02

    /** S-02: run FFmpeg directly with every command in SDD 8.7. Needs S01's parts. */
    private fun s02() {
        val p = partsDir
        val v = File(p, "v.mp4"); val a = File(p, "a.m4a")
        require(v.exists() && a.exists()) { "run S01 first" }
        val dir = work("s02")

        val (ec, enc) = ffmpeg(listOf("-hide_banner", "-encoders"))
        for (name in listOf("libmp3lame", "aac", "mov_text", "mjpeg", "libopus")) {
            log("encoder $name: ${enc.lines().any { it.contains(" $name ") }}")
        }
        log("ffmpeg -encoders exit=$ec")

        // Thumbnail through yt-dlp (extras builder in SDD 8.5).
        yt(listOf("--load-info-json", "${p}/info.json", "--skip-download", "--write-thumbnail",
            "--convert-thumbnails", "jpg", "-o", "${dir}/extra.%(ext)s"))
        val thumb = dir.listFiles()!!.firstOrNull { it.name.endsWith(".jpg") }
        log("thumbnail: ${thumb?.name} ${thumb?.let { mb(it.length()) }}")
        requireNotNull(thumb)
        val srt = File(dir, "sub.en.srt").apply {
            writeText("1\n00:00:01,000 --> 00:00:04,000\nStraw spike subtitle\n\n")
        }
        val head = listOf("-hide_banner", "-y", "-nostdin")
        val meta = listOf("-metadata", "title=Straw spike", "-metadata", "artist=Blender")

        val cases = linkedMapOf(
            "merge-copy+cover+sub.mp4" to listOf(
                "-i", v.path, "-i", a.path, "-i", thumb.path, "-i", srt.path,
                "-map", "0:v:0", "-map", "1:a:0", "-map", "2", "-map", "3",
                "-c:v", "copy", "-c:a", "copy", "-disposition:v:1", "attached_pic",
                "-c:s", "mov_text", "-metadata:s:s:0", "language=eng"),
            "merge-aac.mp4" to listOf(
                "-i", v.path, "-i", a.path, "-map", "0:v:0", "-map", "1:a:0",
                "-c:v", "copy", "-c:a", "aac", "-b:a", "128k"),
            "audio-mp3+cover.mp3" to listOf(
                "-i", a.path, "-i", thumb.path, "-map", "0:a:0", "-map", "1",
                "-c:v", "copy", "-disposition:v", "attached_pic", "-id3v2_version", "3",
                "-c:a", "libmp3lame", "-b:a", "192k"),
            "audio-aac+cover.m4a" to listOf(
                "-i", a.path, "-i", thumb.path, "-map", "0:a:0", "-map", "1",
                "-c:v", "copy", "-disposition:v", "attached_pic", "-c:a", "aac", "-b:a", "128k"),
            "audio-copy+cover.m4a" to listOf(
                "-i", a.path, "-i", thumb.path, "-map", "0:a:0", "-map", "1",
                "-c:v", "copy", "-disposition:v", "attached_pic", "-c:a", "copy"),
        )
        var allOk = true
        for ((name, args) in cases) {
            val outFile = File(dir, name)
            val t = System.currentTimeMillis()
            val (code, text) = ffmpeg(head + args + meta + outFile.path)
            val ms = System.currentTimeMillis() - t
            val mmr = MediaMetadataRetriever()
            var dur: String? = null; var pic = false
            try {
                mmr.setDataSource(outFile.path)
                dur = mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                pic = mmr.embeddedPicture != null
            } catch (e: Exception) { /* reported below */ } finally { mmr.release() }
            val ok = code == 0 && outFile.length() > 0 && dur != null
            if (!ok) allOk = false
            log("RESULT S02 $name ok=$ok exit=$code ${ms} ms ${mb(outFile.length())} durMs=$dur cover=$pic")
            if (code != 0) log(text.lines().takeLast(6).joinToString("\n"))
            probe(outFile.path).forEach { log("    $it") }
        }
        log("RESULT S02 all=$allOk")
    }

    // ----------------------------------------------------------------- S-03

    /** S-03: replace yt-dlp with a checksum-verified download, then test rollback. */
    private fun s03() {
        log("yt-dlp at $ytDlpFile")
        val before = yt(listOf("--version")).out.trim()
        log("version before: $before")

        val rel = JSONObject(httpText("https://api.github.com/repos/yt-dlp/yt-dlp/releases/latest"))
        val tag = rel.getString("tag_name")
        val assets = rel.getJSONArray("assets")
        var binUrl = ""; var sumsUrl = ""
        for (i in 0 until assets.length()) {
            val asset = assets.getJSONObject(i)
            when (asset.getString("name")) {
                "yt-dlp" -> binUrl = asset.getString("browser_download_url")
                "SHA2-256SUMS" -> sumsUrl = asset.getString("browser_download_url")
            }
        }
        log("latest $tag bin=${binUrl.isNotEmpty()} sums=${sumsUrl.isNotEmpty()}")
        val expected = httpText(sumsUrl).lines()
            .map { it.trim().split(Regex("\\s+")) }
            .firstOrNull { it.size == 2 && it[1] == "yt-dlp" }?.get(0)
        log("expected sha256 $expected")

        val dir = ytDlpFile.parentFile!!
        val tmp = File(dir, "yt-dlp.new")
        httpDownload(binUrl, tmp)
        val actual = sha256(tmp)
        val match = actual.equals(expected, ignoreCase = true)
        log("downloaded ${mb(tmp.length())} sha256 match=$match")
        require(match) { "checksum mismatch" }

        val backup = File(dir, "yt-dlp.bak")
        ytDlpFile.copyTo(backup, overwrite = true)
        check(tmp.renameTo(ytDlpFile) || run { tmp.copyTo(ytDlpFile, true); tmp.delete() })
        val after = yt(listOf("--version")).out.trim()
        log("RESULT S03 swap ok, version $before -> $after (latest $tag)")

        // Rollback: a broken new engine is detected and the previous one restored.
        val good = File(dir, "yt-dlp.good")
        ytDlpFile.copyTo(good, overwrite = true)
        ytDlpFile.writeText("not a zipapp")
        val broken = runCatching { yt(listOf("--version")).out.trim() }
        log("broken engine runs: ${broken.isSuccess}")
        good.copyTo(ytDlpFile, overwrite = true)
        val restored = yt(listOf("--version")).out.trim()
        log("RESULT S03 rollback ok=${broken.isFailure && restored == after} version=$restored")
        good.delete(); backup.delete()
    }

    private fun open(url: String): HttpURLConnection =
        (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = 15_000; readTimeout = 30_000
            setRequestProperty("User-Agent", "Straw-spike")
            instanceFollowRedirects = true
        }

    private fun httpText(url: String) = open(url).inputStream.bufferedReader().use { it.readText() }

    private fun httpDownload(url: String, to: File) =
        open(url).inputStream.use { i -> to.outputStream().use { o -> i.copyTo(o) } }

    private fun sha256(f: File): String {
        val md = MessageDigest.getInstance("SHA-256")
        f.inputStream().use { i ->
            val buf = ByteArray(1 shl 16)
            while (true) { val n = i.read(buf); if (n < 0) break; md.update(buf, 0, n) }
        }
        return md.digest().joinToString("") { "%02x".format(it) }
    }

    // ----------------------------------------------------------------- S-04

    /** S-04: can FFmpeg write to the file path of our own pending MediaStore item? */
    private fun s04() {
        val v = File(partsDir, "v.mp4"); val a = File(partsDir, "a.m4a")
        require(v.exists() && a.exists()) { "run S01 first" }
        check(Build.VERSION.SDK_INT >= 30) { "needs API 30+" }

        val coll = MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, "straw-spike-s04.mp4")
            put(MediaStore.MediaColumns.MIME_TYPE, "video/mp4")
            put(MediaStore.MediaColumns.RELATIVE_PATH, "Movies/Straw")
            put(MediaStore.MediaColumns.IS_PENDING, 1)
        }
        val uri = contentResolver.insert(coll, values)!!
        try {
            val path = contentResolver.query(uri, arrayOf(MediaStore.MediaColumns.DATA), null, null, null)!!
                .use { it.moveToFirst(); it.getString(0) }
            log("pending item $uri path=$path exists=${File(path).exists()}")
            // Create the backing file through MediaProvider before FFmpeg opens the path.
            contentResolver.openFileDescriptor(uri, "rw")!!.use { }
            log("after openFileDescriptor: exists=${File(path).exists()} canWrite=${File(path).canWrite()}")

            val t = System.currentTimeMillis()
            val (code, text) = ffmpeg(listOf("-hide_banner", "-y", "-nostdin", "-i", v.path, "-i", a.path,
                "-map", "0:v:0", "-map", "1:a:0", "-c", "copy", "-f", "mp4", path))
            log("ffmpeg exit=$code ${System.currentTimeMillis() - t} ms size=${mb(File(path).length())}")
            if (code != 0) log(text.lines().takeLast(6).joinToString("\n"))

            contentResolver.update(uri, ContentValues().apply {
                put(MediaStore.MediaColumns.IS_PENDING, 0)
            }, null, null)
            val (size, finalPath) = contentResolver.query(uri,
                arrayOf(MediaStore.MediaColumns.SIZE, MediaStore.MediaColumns.DATA), null, null, null)!!
                .use { it.moveToFirst(); it.getLong(0) to it.getString(1) }
            val mmr = MediaMetadataRetriever()
            val dur = try {
                mmr.setDataSource(this, uri)
                mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
            } catch (e: Exception) { "error ${e.message}" } finally { mmr.release() }
            log("after publish: size=${mb(size)} path=$finalPath durMs=$dur")
            log("RESULT S04 ok=${code == 0 && size > 0 && dur?.toLongOrNull() != null}")
        } finally {
            if (intent.getBooleanExtra("keep", false)) log("kept $uri")
            else log("deleted test item: ${contentResolver.delete(uri, null, null)}")
        }
    }

    // ----------------------------------------------------------------- S-06

    /** S-06: start the foreground worker; then swipe the app away and watch the beats. */
    private fun s06() {
        val minutes = intent.getIntExtra("minutes", 10)
        val req = androidx.work.OneTimeWorkRequestBuilder<SpikeWorker>()
            .setInputData(androidx.work.workDataOf("minutes" to minutes))
            .build()
        androidx.work.WorkManager.getInstance(applicationContext)
            .enqueueUniqueWork("s06", androidx.work.ExistingWorkPolicy.REPLACE, req)
        java.io.File(filesDir, "s06-heartbeat.txt").delete()
        log("S06 enqueued ${req.id} for $minutes min")
    }

    companion object {
        const val TAG = "STRAW_SPIKE"
        private val running = java.util.concurrent.atomic.AtomicBoolean(false)
        /** "Big Buck Bunny" by the Blender Foundation, CC BY 3.0. */
        const val TEST_URL = "https://www.youtube.com/watch?v=aqz-KE-bpKQ"
    }
}
