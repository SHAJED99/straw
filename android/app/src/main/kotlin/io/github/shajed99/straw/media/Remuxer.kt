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
                sources += Source(ex, muxer.addTrack(fmt), ByteBuffer.allocateDirect(maxOf(cap, 2 shl 20)), input.mimePrefix == "audio/", TsJoins.isTs(input.file))
            }
            check(sources.isNotEmpty()) { "no tracks to copy" }
            muxer.start()
            val clock = Clock(sources)
            sources.forEach(clock::next)
            val info = MediaCodec.BufferInfo()
            var lastReport = 0L
            while (true) {
                if (cancelled()) throw Cancelled()
                clock.settle()
                // Take the source whose next sample is earliest, so the output is interleaved.
                val s = sources.filter { !it.done && !it.waiting }.minByOrNull { it.timeUs } ?: break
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
            // Sound that would play before the end of what is written is left out: of the next clip, or
            // from before the first picture, which Android gives the time 0. Moved to a later time it
            // would stay behind the picture. Nobody hears a small overlap.
            val late = s.wrote && trueUs < s.writtenUs - LATE_US
            if (!late) {
                // Blocks may overlap by a rounding error; the time must still move forward.
                val at = maxOf(trueUs, s.writtenUs + if (s.wrote) STEP_US else 0)
                info.set(frame.offset, frame.size, at, flags)
                muxer.writeSampleData(s.track, s.buf, info)
                s.writtenUs = at
                s.wrote = true
            }
            trueUs += frame.durationUs
        }
        // A block of sound lasts up to 0.7 s; a small step back shows only from where it ends.
        s.endUs = maxOf(s.endUs, s.ex.sampleTime + frames.sumOf { it.durationUs })
    }

    private const val LATE_US = 30_000L
    /** The smallest step an MP4 can hold at any sound rate. With less Android refuses the file. */
    private const val STEP_US = 200L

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

    private class Source(val ex: MediaExtractor, val track: Int, val buf: ByteBuffer, val audio: Boolean, val ts: Boolean) {
        var done = false
        /** Output time of the sample the extractor is at. */
        var timeUs = 0L
        /** The same before it was moved behind the end of the clip before. */
        var trueUs = 0L
        /** Latest output time written so far. */
        var writtenUs = 0L
        var wrote = false
        /** The clip's own time of the latest sample, and where that sample ends. */
        var newestUs = Long.MIN_VALUE
        var endUs = Long.MIN_VALUE
        var rawUs = 0L
        /** The next clip seems to begin here; the other tracks may still have samples of the one before. */
        var waiting = false
        /** The clock went back so far that nothing but a new clip explains it. */
        var sure = false
        /** How far the output was when the waiting began. */
        var heldFromUs = 0L
        /** A small step back turned out to be none of a new clip; the clock must first pass this again. */
        var refusedUs = Long.MIN_VALUE
        var newestBeforeUs = 0L
        var endBeforeUs = 0L
        /** How many times this track's clock has started again. */
        var restarts = 0
    }

    /**
     * Streams joined from several clips (an intro or an advert before the video) start their clock
     * again at each join, which MediaMuxer refuses. The time then runs on from where the output is.
     * Every track uses the same shift for the same join, so picture and sound stay together. The
     * first track at a join waits for the others: a clip's picture and sound rarely end together,
     * and the next clip must begin after both.
     *
     * After a clip of a second or less the clock goes back only a little. That alone proves nothing:
     * Android gives sound from before the first picture the time 0 as well. It counts as a join only
     * when every track goes back at about the same place, and only in MPEG-TS.
     */
    private class Clock(private val sources: List<Source>) {
        private val shifts = mutableListOf(0L)

        fun next(s: Source) {
            val raw = s.ex.sampleTime
            if (raw < 0) return // the end; readSampleData reports it
            var joined = false
            if (s.newestUs != Long.MIN_VALUE) {
                if (raw >= s.refusedUs) s.refusedUs = Long.MIN_VALUE
                // Pictures are stored out of order, but only by a fraction of a second.
                val sure = s.newestUs - raw > RESTART_US
                if (sure || s.refusedUs == Long.MIN_VALUE && stepsBack(s, raw)) {
                    joined = true
                    s.sure = sure
                    s.restarts++
                    s.newestBeforeUs = s.newestUs
                    s.endBeforeUs = s.endUs
                    s.newestUs = raw
                    s.endUs = raw
                }
            }
            s.newestUs = maxOf(s.newestUs, raw)
            s.endUs = maxOf(s.endUs, if (s.audio) raw else raw + FRAME_US)
            s.rawUs = raw
            s.waiting = shifts.size == s.restarts
            if (s.waiting) {
                s.heldFromUs = sources.maxOf { it.writtenUs }
                return
            }
            // The other track did not wait this long; the picture must still not go back.
            if (joined && !s.audio) shifts[s.restarts] = maxOf(shifts[s.restarts], s.writtenUs + FRAME_US - raw)
            place(s)
        }

        /** Sound and key frames always come after all that is stored before them; other pictures do not. */
        private fun stepsBack(s: Source, raw: Long) = s.ts && sources.size > 1 && s.endUs - raw > OVERLAP_US &&
            (s.audio || s.ex.sampleFlags and MediaExtractor.SAMPLE_FLAG_SYNC != 0)

        /** Lets the waiting tracks go on when all have reached the join, or one seems to have none. */
        fun settle() {
            val waiting = sources.filter { it.waiting }
            if (waiting.isEmpty()) return
            val written = sources.maxOf { it.writtenUs }
            val held = waiting.minOf { it.heldFromUs }
            val sure = waiting.any { it.sure }
            val all = sources.all { it.done || it.waiting }
            if (!all && written - held < if (sure) LONGEST_WAIT_US else SHORT_WAIT_US) return
            if (!sure && !sources.all { it.waiting || it.restarts >= shifts.size }) return waiting.forEach {
                // Only this track went back, so it was no join.
                it.restarts--
                it.newestUs = it.newestBeforeUs
                it.endUs = it.endBeforeUs
                it.refusedUs = it.endBeforeUs
                it.waiting = false
                place(it)
            }
            shifts += (if (all) written else held) + FRAME_US - waiting.minOf { it.rawUs }
            waiting.forEach { it.waiting = false; place(it) }
        }

        private fun place(s: Source) {
            s.timeUs = s.rawUs + shifts[s.restarts]
            s.trueUs = s.timeUs
            // The sound of one clip may run a little past its picture; it must still move forward.
            if (s.audio && s.restarts > 0) s.timeUs = maxOf(s.timeUs, s.writtenUs + STEP_US)
        }

        private companion object {
            const val RESTART_US = 1_000_000L
            /** Blocks of sound may overlap by a rounding error. */
            const val OVERLAP_US = 100_000L
            const val FRAME_US = 33_000L
            const val LONGEST_WAIT_US = 10_000_000L
            const val SHORT_WAIT_US = 1_000_000L
        }
    }
}
