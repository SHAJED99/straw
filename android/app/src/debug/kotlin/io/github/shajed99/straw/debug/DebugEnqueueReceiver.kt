package io.github.shajed99.straw.debug

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import io.github.shajed99.straw.bridge.AudioFormat
import io.github.shajed99.straw.bridge.EnqueueRequest
import io.github.shajed99.straw.bridge.FormatChoice
import io.github.shajed99.straw.bridge.MediaKind
import io.github.shajed99.straw.core.ServiceLocator
import io.github.shajed99.straw.errors.StrawError
import io.github.shajed99.straw.pipeline.FormatResolver
import io.github.shajed99.straw.pipeline.InfoFetcher
import io.github.shajed99.straw.queue.QueueStarter
import kotlinx.coroutines.launch
import com.yausername.youtubedl_android.YoutubeDL
import com.yausername.youtubedl_android.YoutubeDLRequest
import java.io.File

/**
 * Debug builds only: queues a task without Flutter, to test the native engine.
 *
 *   adb shell am broadcast -n io.github.shajed99.straw/.debug.DebugEnqueueReceiver \
 *       --es url https://example.com/v [--ei height 720] [--es audio mp3|m4a] [--es token <info token>]
 *
 * `token` is a cache token from the info mode below, as the share sheet would pass it.
 *
 * With `--es info <url> [--el timeout <ms>]` it fetches the info instead and logs the options and the plan (tag Straw).
 * With `--es ytdlp 'arg|arg|…'` it runs yt-dlp with those arguments (split on '|', no common options,
 * warnings shown) and logs every output line (tag StrawYtDlp).
 * With `--el pause <id>` or `--el cancel <id>` it stops a running task as the app's buttons will;
 * `--el resume <id>` puts a Paused or Failed task back in the queue.
 * With `--ez check true` it asks GitHub for the latest yt-dlp (EngineManager.check(force = true));
 * with `--ez update true` it installs it as the app's Update button will (checksum, backup, waits for
 * an idle queue). Both log the engine state (tag Straw).
 */
class DebugEnqueueReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        for (action in listOf("pause", "cancel")) {
            val id = intent.getLongExtra(action, -1L).takeIf { it >= 0 } ?: continue
            val ok = if (action == "pause") ServiceLocator.scheduler.pause(id) else ServiceLocator.scheduler.cancel(id)
            Log.i(TAG, "debug: $action task $id → $ok")
            return
        }
        intent.getLongExtra("resume", -1L).takeIf { it >= 0 }?.let { id ->
            val pending = goAsync()
            ServiceLocator.scope.launch {
                try {
                    val ok = ServiceLocator.tasks.transition(id, io.github.shajed99.straw.bridge.TaskStatus.QUEUED)
                    Log.i(TAG, "debug: resume task $id → $ok")
                    QueueStarter.ensureRunning(context.applicationContext)
                } finally {
                    pending.finish()
                }
            }
            return
        }
        val engineOp = when {
            intent.getBooleanExtra("update", false) -> "update"
            intent.getBooleanExtra("check", false) -> "check"
            else -> null
        }
        if (engineOp != null) {
            val pending = goAsync()
            ServiceLocator.scope.launch {
                val t0 = System.currentTimeMillis()
                try {
                    ServiceLocator.engineReady.await()
                    Log.i(TAG, "engine: before ${ServiceLocator.engine.state()}")
                    val state = if (engineOp == "update") ServiceLocator.engine.update() else ServiceLocator.engine.check(force = true)
                    Log.i(TAG, "engine: $engineOp done in ${System.currentTimeMillis() - t0} ms → $state")
                } catch (e: StrawError) {
                    Log.i(TAG, "engine: $engineOp failed: ${e.code} ${e.message}\n${e.raw?.take(2000)}")
                } finally {
                    pending.finish()
                }
            }
            return
        }
        intent.getStringExtra("ytdlp")?.let { raw ->
            val pending = goAsync()
            ServiceLocator.scope.launch {
                try { runRaw(raw.split('|').filter { it.isNotEmpty() }) } finally { pending.finish() }
            }
            return
        }
        intent.getStringExtra("info")?.let { infoUrl ->
            val pending = goAsync()
            ServiceLocator.scope.launch {
                try { logInfo(infoUrl, intent.getIntExtra("height", 1080), intent.getLongExtra("timeout", InfoFetcher.INFO_TIMEOUT_MS)) } finally { pending.finish() }
            }
            return
        }
        val url = intent.getStringExtra("url") ?: return
        val audio = intent.getStringExtra("audio")
        val choice = if (audio != null) {
            FormatChoice(MediaKind.AUDIO, audioFormat = if (audio == "mp3") AudioFormat.MP3 else AudioFormat.M4A)
        } else {
            FormatChoice(MediaKind.VIDEO, maxHeight = intent.getIntExtra("height", 0).takeIf { it > 0 }?.toLong())
        }
        val pending = goAsync()
        val sl = ServiceLocator
        sl.scope.launch {
            try {
                val id = sl.tasks.insert(listOf(EnqueueRequest(
                    url = url, normalisedUrl = url, choice = choice,
                    subtitleLangs = intent.getStringExtra("subs")?.split(",")?.map { it.trim() }?.filter { it.isNotEmpty() }.orEmpty(),
                    infoToken = intent.getStringExtra("token"),
                ))).single()
                Log.i(TAG, "debug: queued task $id for $url")
                QueueStarter.ensureRunning(context.applicationContext)
            } finally {
                pending.finish()
            }
        }
    }

    private suspend fun logInfo(url: String, height: Int, timeoutMs: Long) {
        val t0 = System.currentTimeMillis()
        try {
            val (info, token) = ServiceLocator.info.fetch(url, timeoutMs)
            Log.i(TAG, "info: ${System.currentTimeMillis() - t0} ms, \"${info.title}\" by ${info.uploader}, " +
                "${info.duration}s, extractor ${info.extractorKey}, formats ${info.formats.size}, " +
                "playlist ${info.isPlaylist} (${info.entries?.size}), token $token")
            if (info.isPlaylist) {
                info.entries.orEmpty().take(5).forEach { Log.i(TAG, "info:   entry ${it.title} ${it.availability} ${it.url}") }
                return
            }
            FormatResolver.videoOptions(info, av1InMp4 = false).forEach { Log.i(TAG, "info:   video $it") }
            FormatResolver.audioOptions(info).forEach { Log.i(TAG, "info:   audio $it") }
            Log.i(TAG, "info:   subtitles ${FormatResolver.subtitles(info).take(8)}")
            listOf(
                FormatChoice(MediaKind.VIDEO, maxHeight = height.toLong()),
                FormatChoice(MediaKind.AUDIO, audioFormat = AudioFormat.M4A),
                FormatChoice(MediaKind.AUDIO, audioFormat = AudioFormat.MP3),
            ).forEach { c ->
                val plan = runCatching { FormatResolver.plan(info, c, emptyList(), av1InMp4 = false) }
                Log.i(TAG, "info:   plan $c → ${plan.getOrElse { "error $it" }}")
            }
        } catch (e: StrawError) {
            Log.i(TAG, "info: failed after ${System.currentTimeMillis() - t0} ms: ${e.code} ${e.message}")
        }
    }

    private suspend fun runRaw(args: List<String>) {
        ServiceLocator.engineReady.await()
        val cache = File(ServiceLocator.app.cacheDir, "ytdlp").absolutePath
        val request = YoutubeDLRequest(emptyList<String>()).addCommands(args).addOption("--cache-dir", cache)
        val t0 = System.currentTimeMillis()
        try {
            val r = YoutubeDL.getInstance().execute(request, "debug-raw", false, null)
            (r.out.lines() + r.err.lines()).filter { it.isNotBlank() }.forEach { Log.i(RAW, it.take(1000)) }
            Log.i(RAW, "exit ${r.exitCode} after ${System.currentTimeMillis() - t0} ms")
        } catch (e: Exception) {
            (e.message ?: e.toString()).lines().forEach { Log.i(RAW, it.take(1000)) }
            Log.i(RAW, "failed after ${System.currentTimeMillis() - t0} ms")
        }
    }

    private companion object {
        const val RAW = "StrawYtDlp"
        const val TAG = "Straw"
    }
}
