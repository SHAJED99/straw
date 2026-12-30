package io.github.shajed99.straw.media

import android.media.AudioFormat
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMuxer
import java.io.File
import java.io.FileDescriptor
import java.io.OutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** Re-encodes an audio part to MP3 (LAME) or AAC (MediaCodec). Decoding uses MediaCodec. */
object AudioTranscoder {

    private const val TIMEOUT_US = 10_000L
    private const val EOS_WAIT_US = 10_000_000L

    /** Decodes the first audio track of [file] to 16-bit interleaved PCM. */
    fun decode(
        file: File,
        onFormat: (sampleRate: Int, channels: Int) -> Unit,
        onPcm: (pcm: ShortArray, frames: Int, ptsUs: Long) -> Unit,
        onProgress: (Double) -> Unit = {},
        cancelled: () -> Boolean = { false },
        inProcessOpus: Boolean = true,
        /** The four channels are front left, right, centre and rear centre, not two pairs. */
        onRearCentre: () -> Unit = {},
    ) {
        if (inProcessOpus) {
            // Fast path for yt-dlp's Opus WebM parts: our own reader plus libopus.
            val webm = try { WebmAudioReader(file) } catch (e: Exception) { null }
            if (webm != null) webm.use {
                if (it.codecId == "A_OPUS") {
                    decodeOpus(it.channels, it.codecPrivate?.let(ByteBuffer::wrap),
                        it.durationUs, { b, t -> it.readPacket(b).also { _ -> t[0] = it.timeUs } }, onFormat, onPcm, onProgress, cancelled)
                    return
                }
            }
        }
        val ex = MediaExtractor().apply { setDataSource(file.absolutePath) }
        val idx = (0 until ex.trackCount).first {
            ex.getTrackFormat(it).getString(MediaFormat.KEY_MIME)!!.startsWith("audio/")
        }
        ex.selectTrack(idx)
        val inFmt = ex.getTrackFormat(idx)
        val durationUs = if (inFmt.containsKey(MediaFormat.KEY_DURATION)) inFmt.getLong(MediaFormat.KEY_DURATION) else 0L
        if (inProcessOpus && inFmt.getString(MediaFormat.KEY_MIME) == MediaFormat.MIMETYPE_AUDIO_OPUS) {
            try {
                decodeOpus(inFmt.getInteger(MediaFormat.KEY_CHANNEL_COUNT), inFmt.getByteBuffer("csd-0"), durationUs,
                    { b, t -> t[0] = ex.sampleTime; ex.readSampleData(b, 0).also { if (it >= 0) ex.advance() } },
                    onFormat, onPcm, onProgress, cancelled)
            } finally { ex.release() }
            return
        }
        // AAC's channel configuration 4 is 4.0; every other source of four channels is two pairs.
        val csd = inFmt.getByteBuffer("csd-0")
        if (inFmt.getString(MediaFormat.KEY_MIME) == MediaFormat.MIMETYPE_AUDIO_AAC && csd != null && csd.remaining() >= 2 &&
            isFourZero(csd.get(csd.position()).toInt(), csd.get(csd.position() + 1).toInt())) onRearCentre()
        val dec = MediaCodec.createDecoderByType(inFmt.getString(MediaFormat.KEY_MIME)!!)
        try {
            dec.configure(inFmt, null, null, 0)
            dec.start()
            val info = MediaCodec.BufferInfo()
            var inputDone = false
            var channels = 2
            var float = false
            var shorts = ShortArray(0)
            var lastReport = 0L
            var outputDone = false
            while (!outputDone) {
                if (cancelled()) throw Remuxer.Cancelled()
                // Fill every free input buffer without waiting.
                var fed = false
                while (!inputDone) {
                    val i = dec.dequeueInputBuffer(0)
                    if (i < 0) break
                    fed = true
                    val n = ex.readSampleData(dec.getInputBuffer(i)!!, 0)
                    if (n < 0) {
                        dec.queueInputBuffer(i, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                        inputDone = true
                    } else {
                        dec.queueInputBuffer(i, 0, n, ex.sampleTime, 0)
                        ex.advance()
                    }
                }
                // Drain every ready output; wait only when nothing moved this round.
                var wait = if (fed) 0L else TIMEOUT_US
                while (true) {
                val o = dec.dequeueOutputBuffer(info, wait)
                wait = 0
                if (o == MediaCodec.INFO_TRY_AGAIN_LATER) break
                if (o == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                    val f = dec.outputFormat
                    channels = f.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
                    float = f.containsKey(MediaFormat.KEY_PCM_ENCODING) &&
                        f.getInteger(MediaFormat.KEY_PCM_ENCODING) == AudioFormat.ENCODING_PCM_FLOAT
                    onFormat(f.getInteger(MediaFormat.KEY_SAMPLE_RATE), channels)
                } else if (o >= 0) {
                    if (info.size > 0) {
                        val b = dec.getOutputBuffer(o)!!.order(ByteOrder.nativeOrder())
                        b.position(info.offset).limit(info.offset + info.size)
                        val count = if (float) info.size / 4 else info.size / 2
                        if (shorts.size < count) shorts = ShortArray(count)
                        if (float) {
                            val fb = b.asFloatBuffer()
                            for (k in 0 until count) shorts[k] = (fb.get(k).coerceIn(-1f, 1f) * 32767f).toInt().toShort()
                        } else {
                            b.asShortBuffer().get(shorts, 0, count)
                        }
                        onPcm(shorts, count / channels, info.presentationTimeUs)
                        if (durationUs > 0 && info.presentationTimeUs - lastReport > 1_000_000) {
                            lastReport = info.presentationTimeUs
                            onProgress((info.presentationTimeUs.toDouble() / durationUs).coerceIn(0.0, 1.0))
                        }
                    }
                    dec.releaseOutputBuffer(o, false)
                    if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) { outputDone = true; break }
                }
                }
            }
            onProgress(1.0)
        } finally {
            dec.release()
            ex.release()
        }
    }

    /**
     * Opus through libopus in this process. MediaCodec's Opus decoder lives in
     * another process and costs about 1.3 ms per 20 ms packet (S-09).
     */
    private fun decodeOpus(
        channels: Int,
        /** The track's OpusHead block. */
        head: ByteBuffer?,
        durationUs: Long,
        /** Reads one packet into the buffer, puts its time (us) in the array; returns its size or -1. */
        nextPacket: (ByteBuffer, LongArray) -> Int,
        onFormat: (Int, Int) -> Unit,
        onPcm: (ShortArray, Int, Long) -> Unit,
        onProgress: (Double) -> Unit,
        cancelled: () -> Boolean,
    ) {
        var skip = head?.let(OpusDecoder::preSkip) ?: 0
        val buf = ByteBuffer.allocateDirect(64 * 1024)
        OpusDecoder(channels, head).use { dec ->
            onFormat(OpusDecoder.SAMPLE_RATE, channels)
            var lastReport = 0L
            val time = LongArray(1)
            while (true) {
                if (cancelled()) throw Remuxer.Cancelled()
                val n = nextPacket(buf, time)
                if (n < 0) break
                val pts = time[0]
                var frames = dec.decode(buf, n)
                var pcm = dec.pcm
                if (skip > 0) {
                    val drop = minOf(skip, frames)
                    skip -= drop; frames -= drop
                    if (frames > 0) pcm = pcm.copyOfRange(drop * channels, (drop + frames) * channels)
                }
                if (frames > 0) onPcm(pcm, frames, pts)
                if (durationUs > 0 && pts - lastReport > 1_000_000) {
                    lastReport = pts
                    onProgress((pts.toDouble() / durationUs).coerceIn(0.0, 1.0))
                }
            }
        }
        onProgress(1.0)
    }

    /** [decode], with surround sound mixed down to stereo. */
    private fun decodeStereo(
        file: File, onFormat: (Int, Int) -> Unit, onPcm: (ShortArray, Int, Long) -> Unit,
        onProgress: (Double) -> Unit, cancelled: () -> Boolean,
    ) {
        var channels = 2
        var pairs = true
        decode(file,
            onFormat = { rate, ch -> channels = ch; onFormat(rate, minOf(ch, 2)) },
            onPcm = { pcm, frames, pts -> onPcm(if (channels > 2) downmix(pcm, frames, channels, pairs) else pcm, frames, pts) },
            onProgress = onProgress, cancelled = cancelled, onRearCentre = { pairs = false })
    }

    /** AAC's AudioSpecificConfig: 5 bits object type, 4 bits rate (15 = written out), 4 bits channels. */
    internal fun isFourZero(first: Int, second: Int): Boolean =
        (first and 7 shl 1 or (second shr 7 and 1)) != 15 && (second shr 3 and 0xF) == 4

    /**
     * Front left and right, plus the centre and the speakers of each side at -3 dB, scaled so that
     * nothing clips. Android's order is FL FR FC LFE BL BR SL SR; up to 5 channels have no LFE. Four
     * channels are two pairs ([quad]) or FL FR FC and a rear centre; 7 channels also end with one.
     */
    internal fun downmix(pcm: ShortArray, frames: Int, channels: Int, quad: Boolean = true): ShortArray {
        val twoPairs = channels == 4 && quad
        val centre = if (twoPairs) -1 else 2
        val sides = if (twoPairs) 2 else if (channels <= 5) 3 else 4
        val pairs = (channels - sides) / 2
        val rear = if ((channels - sides) % 2 == 1) channels - 1 else -1
        val part = 0.7071f
        val scale = 1f / (1f + part * (pairs + (if (centre >= 0) 1 else 0) + if (rear >= 0) 1 else 0))
        val out = ShortArray(frames * 2)
        for (i in 0 until frames) for (side in 0..1) {
            val at = i * channels
            var sum = pcm[at + side].toFloat()
            if (centre >= 0) sum += part * pcm[at + centre]
            if (rear >= 0) sum += part * pcm[at + rear]
            for (p in 0 until pairs) sum += part * pcm[at + sides + p * 2 + side]
            out[i * 2 + side] = (sum * scale).toInt().toShort()
        }
        return out
    }

    /** Audio part to MP3 at [kbps] (CBR), written to [out]. */
    fun toMp3(
        input: File, out: OutputStream, kbps: Int, quality: Int = 3,
        onProgress: (Double) -> Unit = {}, cancelled: () -> Boolean = { false },
    ) {
        var lame: LameEncoder? = null
        try {
            decodeStereo(input,
                onFormat = { rate, ch ->
                    lame?.close(); lame = LameEncoder(rate, ch, kbps, quality)
                },
                onPcm = { pcm, frames, _ ->
                    val (buf, n) = lame!!.encode(pcm, frames)
                    out.write(buf, 0, n)
                },
                onProgress = onProgress,
                cancelled = cancelled,
            )
            val (buf, n) = lame!!.flush()
            out.write(buf, 0, n)
            out.flush()
        } finally {
            lame?.close()
        }
    }

    /** Audio part to AAC-LC in an .m4a container at [kbps], written to [out]. */
    fun toAac(
        input: File, out: FileDescriptor, kbps: Int,
        onProgress: (Double) -> Unit = {}, cancelled: () -> Boolean = { false },
    ) {
        var enc: MediaCodec? = null
        val muxer = MediaMuxer(out, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
        var track = -1
        var channels = 2
        var rate = 48000
        var framesIn = 0L
        val info = MediaCodec.BufferInfo()

        var outputEnded = false

        /**
         * Moves encoded output into the muxer. With [endOfStream] it waits for the encoder's
         * end-of-stream buffer, which an earlier drain may already have taken ([outputEnded]),
         * and gives up after [EOS_WAIT_US] without output so a stuck codec cannot hang the task.
         */
        fun drain(endOfStream: Boolean) {
            val e = enc!!
            var idleUs = 0L
            while (!outputEnded) {
                val o = e.dequeueOutputBuffer(info, if (endOfStream) TIMEOUT_US else 0)
                when {
                    o == MediaCodec.INFO_TRY_AGAIN_LATER -> {
                        if (!endOfStream) return
                        idleUs += TIMEOUT_US
                        if (cancelled()) throw Remuxer.Cancelled()
                        check(idleUs < EOS_WAIT_US) { "the AAC encoder did not finish" }
                    }
                    o == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> { track = muxer.addTrack(e.outputFormat); muxer.start() }
                    o >= 0 -> {
                        idleUs = 0
                        if (info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG == 0 && info.size > 0 && track >= 0) {
                            muxer.writeSampleData(track, e.getOutputBuffer(o)!!, info)
                        }
                        e.releaseOutputBuffer(o, false)
                        if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) outputEnded = true
                    }
                }
            }
        }

        fun feed(pcm: ShortArray, frames: Int, eos: Boolean) {
            val e = enc!!
            var off = 0 // in shorts
            val total = frames * channels
            while (true) {
                val i = e.dequeueInputBuffer(TIMEOUT_US)
                if (i < 0) { if (cancelled()) throw Remuxer.Cancelled(); drain(false); continue }
                val buf = e.getInputBuffer(i)!!.order(ByteOrder.nativeOrder())
                buf.clear()
                val n = minOf(total - off, buf.capacity() / 2 / channels * channels)
                buf.asShortBuffer().put(pcm, off, n)
                val pts = framesIn * 1_000_000L / rate
                off += n; framesIn += n / channels
                val last = eos && off >= total
                e.queueInputBuffer(i, 0, n * 2, pts, if (last) MediaCodec.BUFFER_FLAG_END_OF_STREAM else 0)
                drain(false)
                if (off >= total) break
            }
        }

        try {
            decodeStereo(input,
                onFormat = { r, ch ->
                    rate = r; channels = ch
                    val f = MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_AAC, r, ch).apply {
                        setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC)
                        setInteger(MediaFormat.KEY_BIT_RATE, kbps * 1000)
                        setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, 64 * 1024)
                    }
                    enc = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_AAC).apply {
                        configure(f, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE); start()
                    }
                },
                onPcm = { pcm, frames, _ -> feed(pcm, frames, false) },
                onProgress = onProgress,
                cancelled = cancelled,
            )
            feed(ShortArray(0), 0, true)
            drain(true)
            muxer.stop()
        } finally {
            enc?.release()
            runCatching { muxer.release() }
        }
    }
}
