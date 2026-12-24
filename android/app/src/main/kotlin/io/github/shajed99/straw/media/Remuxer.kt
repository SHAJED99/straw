package io.github.shajed99.straw.media

import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMuxer
import java.io.File
import java.io.FileDescriptor
import java.nio.ByteBuffer

/**
 * Copies tracks from downloaded parts into one container without re-encoding,
 * using Android's MediaExtractor and MediaMuxer (no FFmpeg).
 */
object Remuxer {

    /** One input: a part file and which kind of track to take from it ("video/" or "audio/"). */
    data class Input(val file: File, val mimePrefix: String)

    /**
     * Writes the first matching track of every input to [out], interleaved by time.
     * [format] is a MediaMuxer.OutputFormat constant. [onProgress] gets 0..1.
     */
    fun mux(
        inputs: List<Input>,
        out: FileDescriptor,
        format: Int,
        onProgress: (Double) -> Unit = {},
    ) {
        val muxer = MediaMuxer(out, format)
        val sources = mutableListOf<Source>()
        try {
            var durationUs = 0L
            for (input in inputs) {
                val ex = MediaExtractor().apply { setDataSource(input.file.absolutePath) }
                val idx = (0 until ex.trackCount).firstOrNull {
                    ex.getTrackFormat(it).getString(MediaFormat.KEY_MIME)?.startsWith(input.mimePrefix) == true
                } ?: run { ex.release(); error("no ${input.mimePrefix} track in ${input.file.name}") }
                ex.selectTrack(idx)
                val fmt = ex.getTrackFormat(idx)
                if (fmt.containsKey(MediaFormat.KEY_DURATION)) durationUs = maxOf(durationUs, fmt.getLong(MediaFormat.KEY_DURATION))
                val cap = if (fmt.containsKey(MediaFormat.KEY_MAX_INPUT_SIZE)) fmt.getInteger(MediaFormat.KEY_MAX_INPUT_SIZE) else 0
                sources += Source(ex, muxer.addTrack(fmt), ByteBuffer.allocateDirect(maxOf(cap, 2 shl 20)))
            }
            muxer.start()
            val info = MediaCodec.BufferInfo()
            var lastReport = 0L
            while (true) {
                // Take the source whose next sample is earliest, so the output is interleaved.
                val s = sources.filter { !it.done }.minByOrNull { it.ex.sampleTime } ?: break
                val n = s.ex.readSampleData(s.buf, 0)
                if (n < 0) { s.done = true; continue }
                info.set(0, n, s.ex.sampleTime, toCodecFlags(s.ex.sampleFlags))
                muxer.writeSampleData(s.track, s.buf, info)
                if (durationUs > 0 && info.presentationTimeUs - lastReport > 1_000_000) {
                    lastReport = info.presentationTimeUs
                    onProgress((info.presentationTimeUs.toDouble() / durationUs).coerceIn(0.0, 1.0))
                }
                s.ex.advance()
            }
            muxer.stop()
            onProgress(1.0)
        } finally {
            sources.forEach { it.ex.release() }
            muxer.release()
        }
    }

    private fun toCodecFlags(extractorFlags: Int): Int {
        var f = 0
        if (extractorFlags and MediaExtractor.SAMPLE_FLAG_SYNC != 0) f = f or MediaCodec.BUFFER_FLAG_KEY_FRAME
        return f
    }

    private class Source(val ex: MediaExtractor, val track: Int, val buf: ByteBuffer) {
        var done = false
    }
}
