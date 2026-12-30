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
                sources += Source(ex, muxer.addTrack(fmt), ByteBuffer.allocateDirect(maxOf(cap, 2 shl 20)), input.mimePrefix == "audio/", TsJoins.isTs(input.file), input.file)
            }
            check(sources.isNotEmpty()) { "no tracks to copy" }
            muxer.start()
            val clock = if (sources.distinctBy { it.file }.size < sources.size) SharedClock(sources) else OwnClocks(sources)
            val info = MediaCodec.BufferInfo()
            earlySound(inputs, sources)?.let { (sound, startUs) -> writeEarly(muxer, sound, startUs, info) }
            sources.forEach(clock::next)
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
     * In MPEG-TS the sound often begins before the first picture. Android gives all of it the time 0,
     * so it would play late and push away the sound that belongs there. Returns the source of the
     * sound and when it really begins, before 0; null when that is not so.
     */
    private fun earlySound(inputs: List<Input>, sources: List<Source>): Pair<Source, Long>? {
        val sound = sources.singleOrNull { it.audio && it.ts } ?: return null
        val file = inputs.first { it.mimePrefix == "audio/" }.file
        if (inputs.none { it.mimePrefix == "video/" && it.file == file }) return null
        var lengthUs = 0L
        val firstUs = peek(file, "audio/") { ex ->
            while (ex.sampleTime == 0L) {
                val frames = AdtsFrame.split(sound.buf, ex.readSampleData(sound.buf, 0))
                if (frames.isEmpty() || lengthUs > LONGEST_LEAD_US) return@peek null
                lengthUs += frames.sumOf { it.durationUs }
                ex.advance()
            }
            ex.sampleTime.takeIf { it > 0 }
        } ?: return null
        val startUs = firstUs - lengthUs
        if (startUs > -LATE_US) return null
        // After a very short clip the sound starts again at 0 as well, but then so does the picture.
        val joined = peek(file, "video/") { ex ->
            var newestUs = 0L
            while (ex.sampleTime in 0..lengthUs + 1_000_000) {
                if (newestUs - ex.sampleTime > 1_000_000 ||
                    newestUs - ex.sampleTime > 100_000 && ex.sampleFlags and MediaExtractor.SAMPLE_FLAG_SYNC != 0) return@peek true
                newestUs = maxOf(newestUs, ex.sampleTime)
                ex.advance()
            }
            false
        }
        return if (joined == false) sound to startUs else null
    }

    /** Reads ahead in a track without moving the extractor that copies it. */
    private fun <T> peek(file: File, mimePrefix: String, read: (MediaExtractor) -> T?): T? {
        val ex = MediaExtractor()
        try {
            ex.setDataSource(file.absolutePath)
            val track = (0 until ex.trackCount).firstOrNull {
                ex.getTrackFormat(it).getString(MediaFormat.KEY_MIME)?.startsWith(mimePrefix) == true
            } ?: return null
            ex.selectTrack(track)
            return read(ex)
        } finally {
            ex.release()
        }
    }

    /** Writes what [earlySound] found, at its own time. What is from before the picture is left out. */
    private fun writeEarly(muxer: MediaMuxer, s: Source, startUs: Long, info: MediaCodec.BufferInfo) {
        s.trueUs = startUs
        while (s.ex.sampleTime == 0L) {
            val n = s.ex.readSampleData(s.buf, 0)
            if (n < 0) break
            info.set(0, n, 0, toCodecFlags(s.ex.sampleFlags))
            write(muxer, s, info)
            s.ex.advance()
        }
        s.endUs = Long.MIN_VALUE
    }

    /**
     * Writes the sample the source is at. MPEG-TS hands over many AAC frames as one sample, but an
     * MP4 holds one frame per sample; other players play only the first one.
     */
    private fun write(muxer: MediaMuxer, s: Source, info: MediaCodec.BufferInfo) {
        val frames = if (s.audio) AdtsFrame.split(s.buf, info.size) else emptyList()
        if (frames.isEmpty()) return muxer.writeSampleData(s.track, s.buf, info)
        val flags = info.flags
        for (frame in frames) {
            // Sound that would play before the end of what is written, or before the picture, is left
            // out. Moved to a later time it would stay behind the picture. Nobody hears a small overlap.
            val late = s.trueUs < if (s.wrote) s.writtenUs - LATE_US else -frame.durationUs / 2
            if (!late) {
                // Blocks may overlap by a rounding error; the time must still move forward.
                val at = maxOf(s.trueUs, s.writtenUs + if (s.wrote) STEP_US else 0)
                info.set(frame.offset, frame.size, at, flags)
                muxer.writeSampleData(s.track, s.buf, info)
                s.writtenUs = at
                s.wrote = true
            }
            s.trueUs += frame.durationUs
            s.frameUs = frame.durationUs
        }
        // A block of sound lasts up to 0.7 s; a small step back shows only from where it ends.
        s.endUs = maxOf(s.endUs, s.ex.sampleTime + frames.sumOf { it.durationUs })
    }

    private const val LATE_US = 30_000L
    /** More sound than this at the time 0 is no beginning but a broken clock. */
    private const val LONGEST_LEAD_US = 20_000_000L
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

    private class Source(
        val ex: MediaExtractor, val track: Int, val buf: ByteBuffer, val audio: Boolean, val ts: Boolean, val file: File,
    ) {
        var done = false
        /** Output time of the sample the extractor is at. */
        var timeUs = 0L
        /** The same before it was moved behind the end of the clip before. In a block of sound it goes from frame to frame. */
        var trueUs = 0L
        /** Latest output time written so far. */
        var writtenUs = 0L
        var wrote = false
        /** The clip's own time of the latest sample, and where that sample ends. */
        var newestUs = Long.MIN_VALUE
        var endUs = Long.MIN_VALUE
        var rawUs = 0L
        /** How long the latest frame of sound lasts; 0 for pictures and sound that is not in blocks. */
        var frameUs = 0L
        /** The next clip seems to begin here; the other tracks may still have samples of the one before. */
        var waiting = false
        /** How many times this track's clock has started again. */
        var restarts = 0
        /** The clock went back in a way that nothing but a new clip explains. */
        var sure = false
        /** A small step back turned out to be none of a new clip; the clock must first pass this again. */
        var refusedUs = Long.MIN_VALUE
        var newestBeforeUs = 0L
        var endBeforeUs = 0L

        // Only for tracks of one file.
        /** How far the output was when the waiting began. */
        var heldFromUs = 0L

        // Only for tracks with a file of their own.
        var shiftUs = 0L
        /** The samples of the clip and its first time, for how long one picture stays. */
        var samples = 0
        var firstUs = Long.MAX_VALUE
        var samplesBefore = 0
        var firstBeforeUs = 0L
        /** Where this track's next clip begins when it just goes on. */
        var followUs = 0L

        fun place(shiftUs: Long) {
            timeUs = rawUs + shiftUs
            trueUs = timeUs
            // The sound of one clip may run a little past its picture; it must still move forward.
            if (audio && restarts > 0) timeUs = maxOf(timeUs, writtenUs + STEP_US)
        }
    }

    /**
     * Streams joined from several clips (an intro or an advert before the video) start their clock
     * again at each join, which MediaMuxer refuses. The time then runs on from where the output is.
     */
    private interface Clock {
        /** The source is at a new sample: finds its output time, or lets it wait at a join. */
        fun next(s: Source)
        /** Lets waiting tracks go on when it is clear where their next clip begins. */
        fun settle()
    }

    /**
     * Each track has its own file, so its clips may begin at other places than those of the other
     * track. A track simply runs on from its own end. Only when both start again at about the same
     * place it is the same join: then both use one shift, and the next clip begins after both.
     */
    private class OwnClocks(private val sources: List<Source>) : Clock {
        override fun next(s: Source) {
            val raw = s.ex.sampleTime
            if (raw < 0) return // the end; readSampleData reports it
            if (raw >= s.refusedUs) s.refusedUs = Long.MIN_VALUE
            val first = s.newestUs == Long.MIN_VALUE
            val sure = !first && startsAgain(s, raw)
            if (sure || !first && s.refusedUs == Long.MIN_VALUE && stepsBack(s, raw)) {
                s.sure = sure
                s.newestBeforeUs = s.newestUs
                s.endBeforeUs = s.endUs
                s.samplesBefore = s.samples
                s.firstBeforeUs = s.firstUs
                s.followUs = s.writtenUs + when {
                    s.frameUs > 0 -> s.frameUs
                    s.samples > 1 -> (s.newestUs - s.firstUs) / (s.samples - 1)
                    else -> FRAME_US
                }
                s.restarts++
                s.waiting = true
                s.samples = 0
                s.firstUs = Long.MAX_VALUE
                s.newestUs = raw
                s.endUs = raw
            }
            s.samples++
            s.firstUs = minOf(s.firstUs, raw)
            s.newestUs = maxOf(s.newestUs, raw)
            s.endUs = maxOf(s.endUs, if (s.audio) raw else raw + FRAME_US)
            s.rawUs = raw
            if (!s.waiting) s.place(s.shiftUs)
        }

        /**
         * A clip of a second or less takes the clock back only a little: to its beginning. Elsewhere
         * a small step back is an overlap of two pieces, and what is there twice is left out, unless
         * both tracks step back at the same place.
         */
        private fun startsAgain(s: Source, raw: Long): Boolean {
            // Pictures are stored out of order, but only by a fraction of a second.
            if (s.newestUs - raw > RESTART_US) return true
            if (!stepsBack(s, raw) || raw >= s.firstUs + BEGINNING_US) return false
            if (!s.audio) return true
            // Android gives the time 0 to all sound from before the first time in the file. It shows as
            // blocks that begin at the same time. Without a picture beside it all of it can stay.
            return raw < s.newestUs || sources.size == 1 || s.restarts == 0 && !hasPicture(s)
        }

        private fun hasPicture(s: Source) = (0 until s.ex.trackCount).any {
            s.ex.getTrackFormat(it).getString(MediaFormat.KEY_MIME)?.startsWith("video/") == true
        }

        override fun settle() {
            val waiting = sources.filter { it.waiting }
            val s = waiting.minByOrNull { it.followUs } ?: return
            // The other track may still reach the same join.
            if (sources.any { !it.done && !it.waiting && it.writtenUs <= s.followUs + NEAR_US }) return
            val together = waiting.filter { it.followUs <= s.followUs + NEAR_US }
            if (together.none { it.sure } && together.size == 1) {
                s.restarts--
                s.newestUs = s.newestBeforeUs
                s.endUs = s.endBeforeUs
                s.samples = s.samplesBefore
                s.firstUs = s.firstBeforeUs
                s.refusedUs = s.endBeforeUs
                s.waiting = false
                return s.place(s.shiftUs)
            }
            val shiftUs = together.maxOf { it.followUs } - together.minOf { it.rawUs }
            together.forEach { it.shiftUs = shiftUs; it.waiting = false; it.place(shiftUs) }
        }
    }

    /**
     * Picture and sound come from one file. Every track uses the same shift for the same join, so picture and sound stay together. The
     * first track at a join waits for the others: a clip's picture and sound rarely end together,
     * and the next clip must begin after both.
     *
     * After a clip of a second or less the clock goes back only a little. That alone proves nothing:
     * Android gives sound from before the first picture the time 0 as well. It counts as a join only
     * when every track goes back at about the same place, and only in MPEG-TS.
     */
    private class SharedClock(private val sources: List<Source>) : Clock {
        private val shifts = mutableListOf(0L)

        override fun next(s: Source) {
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
            s.place(shifts[s.restarts])
        }

        /** Lets the waiting tracks go on when all have reached the join, or one seems to have none. */
        override fun settle() {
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
                it.place(shifts[it.restarts])
            }
            shifts += (if (all) written else held) + FRAME_US - waiting.minOf { it.rawUs }
            waiting.forEach { it.waiting = false; it.place(shifts[it.restarts]) }
        }
    }

    /** Sound and key frames always come after all that is stored before them; other pictures do not. */
    private fun stepsBack(s: Source, raw: Long) = s.ts && s.endUs - raw > OVERLAP_US &&
        (s.audio || s.ex.sampleFlags and MediaExtractor.SAMPLE_FLAG_SYNC != 0)

    private const val RESTART_US = 1_000_000L
    /** Blocks of sound may overlap by a rounding error. */
    private const val OVERLAP_US = 100_000L
    private const val FRAME_US = 33_000L
    /** A new clip begins at about the time the one before began. */
    private const val BEGINNING_US = 500_000L
    /** The picture and the sound of one clip rarely end together, but not further apart than this. */
    private const val NEAR_US = 1_000_000L
    private const val LONGEST_WAIT_US = 10_000_000L
    private const val SHORT_WAIT_US = 1_000_000L
}
