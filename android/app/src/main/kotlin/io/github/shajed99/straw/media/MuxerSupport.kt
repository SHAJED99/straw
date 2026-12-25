package io.github.shajed99.straw.media

import android.content.SharedPreferences
import android.media.MediaFormat
import android.media.MediaMuxer
import android.os.Build
import android.util.Log
import java.io.File
import java.io.RandomAccessFile

/**
 * Whether this phone's MediaMuxer takes a video codec in MP4 (SDD 7.5, D-05). S-09 found AV1 in
 * MP4 works on Android 15; older versions may refuse it. Probed once by adding a track with that
 * MIME type to a muxer on a scratch file, and cached per Android build.
 */
class MuxerSupport(private val prefs: SharedPreferences, private val scratchDir: File) {

    fun mp4Accepts(videoCodec: String): Boolean {
        val mime = mimeOf(videoCodec) ?: return false
        val key = "muxer.mp4.$mime.${Build.FINGERPRINT.hashCode()}"
        if (prefs.contains(key)) return prefs.getBoolean(key, false)
        val ok = probe(mime)
        prefs.edit().putBoolean(key, ok).apply()
        Log.i(TAG, "MediaMuxer MP4 + $mime: $ok")
        return ok
    }

    private fun probe(mime: String): Boolean {
        scratchDir.mkdirs()
        val file = File(scratchDir, "muxer-probe.mp4")
        return try {
            RandomAccessFile(file, "rw").use { raf ->
                val muxer = MediaMuxer(raf.fd, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
                try {
                    muxer.addTrack(MediaFormat.createVideoFormat(mime, 1280, 720))
                    true
                } finally {
                    runCatching { muxer.release() }
                }
            }
        } catch (e: Exception) {
            false
        } finally {
            file.delete()
        }
    }

    companion object {
        private const val TAG = "Straw"

        /** yt-dlp's vcodec prefix → MediaFormat MIME type, or null for codecs Straw never muxes. */
        fun mimeOf(videoCodec: String): String? = when (videoCodec.substringBefore('.').lowercase()) {
            "avc1", "h264" -> MediaFormat.MIMETYPE_VIDEO_AVC
            "hev1", "hvc1", "h265" -> MediaFormat.MIMETYPE_VIDEO_HEVC
            "vp09", "vp9" -> MediaFormat.MIMETYPE_VIDEO_VP9
            "av01" -> "video/av01"
            else -> null
        }
    }
}
