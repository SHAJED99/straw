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

    /**
     * One input: a part file and which kind of track to take from it ("video/" or "audio/").
     * An optional input with no such track is skipped (an HLS stream may lack audio).
     */
    data class Input(val file: File, val mimePrefix: String, val optional: Boolean = false)

    /**
     * Writes the first matching track of every input to [out], interleaved by time.
     * [format] is a MediaMuxer.OutputFormat constant. [onProgress] gets 0..1. [cancelled] is
     * checked between samples; when it turns true the copy stops and throws [Cancelled].
     */
    fun mux(
        inputs: List<Input>,
        out: FileDescriptor,
        format: Int,
        onProgress: (Double) -> Unit = {},
        cancelled: () -> Boolean = { false },
    ) {
        val muxer = MediaMuxer(out, format)
        val sources = mutableListOf<Source>()
        try {
            var durationUs = 0L
            for (input in inputs) {
                val ex = MediaExtractor().apply { setDataSource(input.file.absolutePath) }
                val idx = (0 until ex.trackCount).firstOrNull {
                    ex.getTrackFormat(it).getString(MediaFormat.KEY_MIME)?.startsWith(input.mimePrefix) == true
                }
                if (idx == null) {
                    ex.release()
                    if (input.optional) continue
                    error("no ${input.mimePrefix} track in ${input.file.name}")
                }
                ex.selectTrack(idx)
                val fmt = ex.getTrackFormat(idx)
                if (fmt.containsKey(MediaFormat.KEY_DURATION)) durationUs = maxOf(durationUs, fmt.getLong(MediaFormat.KEY_DURATION))
                val cap = if (fmt.containsKey(MediaFormat.KEY_MAX_INPUT_SIZE)) fmt.getInteger(MediaFormat.KEY_MAX_INPUT_SIZE) else 0
                // Streamed AAC comes with a header on every frame; write() takes those off.
                if (fmt.getString(MediaFormat.KEY_MIME) == MediaFormat.MIMETYPE_AUDIO_AAC) fmt.setInteger(MediaFormat.KEY_IS_ADTS, 0)
                sources += Source(ex, muxer.addTrack(fmt), ByteBuffer.allocateDirect(maxOf(cap, 2 shl 20)), input.mimePrefix == "audio/")
            }
            check(sources.isNotEmpty()) { "no tracks to copy" }
            muxer.start()
            val clock = Clock(sources)
            sources.forEach(clock::next)
            val info = MediaCodec.BufferInfo()
            var lastReport = 0L
            while (true) {
                if (cancelled()) throw Cancelled()
                // Take the source whose next sample is earliest, so the output is interleaved.
                val s = sources.filter { !it.done }.minByOrNull { it.timeUs } ?: break
                val n = s.ex.readSampleData(s.buf, 0)
                if (n < 0) { s.done = true; continue }
                info.set(0, n, s.timeUs, toCodecFlags(s.ex.sampleFlags))
                write(muxer, s, info)
                if (durationUs > 0 && info.presentationTimeUs - lastReport > 1_000_000) {
                    lastReport = info.presentationTimeUs
                    onProgress((info.presentationTimeUs.toDouble() / durationUs).coerceIn(0.0, 1.0))
                }
                if (!s.wrote) s.writtenUs = maxOf(s.writtenUs, s.timeUs)
                s.ex.advance()
                clock.next(s)
            }
            muxer.stop()
            onProgress(1.0)
        } finally {
            sources.forEach { it.ex.release() }
            // release() stops a started muxer, which throws when the copy did not finish.
            runCatching { muxer.release() }
        }
    }

    /**
     * Writes the sample the source is at. MPEG-TS hands over many AAC frames as one sample, but an
     * MP4 holds one frame per sample; other players play only the first one.
     */
    private fun write(muxer: MediaMuxer, s: Source, info: MediaCodec.BufferInfo) {
        val frames = if (s.audio) AdtsFrame.split(s.buf, info.size) else emptyList()
        if (frames.isEmpty()) return muxer.writeSampleData(s.track, s.buf, info)
        val flags = info.flags
        var trueUs = s.trueUs
        for (frame in frames) {
            // Sound of the next clip that would play before the end of this one is left out: moved
            // to a later time it would stay behind the picture. Nobody hears a small overlap.
            val late = s.restarts > 0 && s.wrote && trueUs < s.writtenUs - LATE_US
            if (!late) {
                // Blocks may overlap by a rounding error; the time must still move forward.
                val at = maxOf(trueUs, s.writtenUs + if (s.wrote) 1 else 0)
                info.set(frame.offset, frame.size, at, flags)
                muxer.writeSampleData(s.track, s.buf, info)
                s.writtenUs = at
                s.wrote = true
            }
            trueUs += frame.durationUs
        }
    }

    private const val LATE_US = 30_000L

    /** The MIME type of the first track of [file] with this prefix, or null when it has none. */
    fun trackMime(file: File, mimePrefix: String): String? {
        val ex = MediaExtractor()
        return try {
            ex.setDataSource(file.absolutePath)
            (0 until ex.trackCount).firstNotNullOfOrNull { i ->
                ex.getTrackFormat(i).getString(MediaFormat.KEY_MIME)?.takeIf { it.startsWith(mimePrefix) }
            }
        } finally {
            ex.release()
        }
    }

    /** Thrown when the caller's cancelled flag stopped the work; the output is incomplete. */
    class Cancelled : Exception("cancelled")

    private fun toCodecFlags(extractorFlags: Int): Int {
        var f = 0
        if (extractorFlags and MediaExtractor.SAMPLE_FLAG_SYNC != 0) f = f or MediaCodec.BUFFER_FLAG_KEY_FRAME
        return f
    }

    private class Source(val ex: MediaExtractor, val track: Int, val buf: ByteBuffer, val audio: Boolean) {
        var done = false
        /** Output time of the sample the extractor is at. */
        var timeUs = 0L
        /** The same before it was moved behind the end of the clip before. */
        var trueUs = 0L
        /** Latest output time written so far. */
        var writtenUs = 0L
        var wrote = false
        var newestUs = Long.MIN_VALUE
        /** How many times this track's clock has started again. */
        var restarts = 0
    }

    /**
     * Streams joined from several clips (an intro or an advert before the video) start their clock
     * again at each join, which MediaMuxer refuses. The time then runs on from where the output is.
     * Every track uses the same shift for the same join, so picture and sound stay together.
     */
    private class Clock(private val sources: List<Source>) {
        private val shifts = mutableListOf(0L)

        fun next(s: Source) {
            val raw = s.ex.sampleTime
            if (raw < 0) return // the end; readSampleData reports it
            // Frames are stored out of order, but only by a fraction of a second.
            if (s.newestUs != Long.MIN_VALUE && s.newestUs - raw > RESTART_US) {
                s.restarts++
                if (shifts.size == s.restarts) shifts += sources.maxOf { it.writtenUs } + FRAME_US - raw
                s.newestUs = raw
            }
            s.newestUs = maxOf(s.newestUs, raw)
            s.timeUs = raw + shifts[s.restarts]
            s.trueUs = s.timeUs
            // The sound of one clip may run a little past its picture; it must still move forward.
            if (s.audio && s.restarts > 0) s.timeUs = maxOf(s.timeUs, s.writtenUs + 1)
        }

        private companion object {
            const val RESTART_US = 1_000_000L
            const val FRAME_US = 33_000L
        }
    }
}
