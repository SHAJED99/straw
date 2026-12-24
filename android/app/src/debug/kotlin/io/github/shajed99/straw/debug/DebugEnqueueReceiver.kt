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

/**
 * Debug builds only: queues a task without Flutter, to test the native engine.
 *
 *   adb shell am broadcast -n io.github.shajed99.straw/.debug.DebugEnqueueReceiver \
 *       --es url https://example.com/v [--ei height 720] [--es audio mp3|m4a]
 *
 * With `--es info <url> [--el timeout <ms>]` it fetches the info instead and logs the options and the plan (tag Straw).
 */
class DebugEnqueueReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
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
                    url = url, normalisedUrl = url, choice = choice, subtitleLangs = emptyList(),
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

    private companion object {
        const val TAG = "Straw"
    }
}
