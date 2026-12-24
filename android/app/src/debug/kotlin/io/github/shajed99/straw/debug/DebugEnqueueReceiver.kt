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
import io.github.shajed99.straw.queue.QueueStarter
import kotlinx.coroutines.launch

/**
 * Debug builds only: queues a task without Flutter, to test the native engine.
 *
 *   adb shell am broadcast -n io.github.shajed99.straw/.debug.DebugEnqueueReceiver \
 *       --es url https://example.com/v [--ei height 720] [--es audio mp3|m4a]
 */
class DebugEnqueueReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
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
                Log.i("Straw", "debug: queued task $id for $url")
                QueueStarter.ensureRunning(context.applicationContext)
            } finally {
                pending.finish()
            }
        }
    }
}
