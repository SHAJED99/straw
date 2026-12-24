package io.github.shajed99.straw.media

import java.io.BufferedInputStream
import java.io.Closeable
import java.io.EOFException
import java.io.File
import java.io.FileInputStream
import java.nio.ByteBuffer

/**
 * Reads the packets of a single-track audio WebM file (yt-dlp's Opus parts),
 * front to back. Android's Matroska extractor needs about 0.33 ms per packet,
 * ten times this reader (S-09). Throws [Unsupported] for files it does not
 * handle (more than one track, laced blocks); callers then use MediaExtractor.
 */
class WebmAudioReader(file: File) : Closeable {

    class Unsupported(msg: String) : Exception(msg)

    private val input = BufferedInputStream(FileInputStream(file), 1 shl 16)

    var codecId = ""; private set
    var codecPrivate: ByteArray? = null; private set
    var channels = 0; private set
    var sampleRate = 0.0; private set
    private var trackNumber = -1L
    private var tracks = 0
    private var timecodeScaleNs = 1_000_000L
    private var clusterTimecode = 0L

    /** Duration from the Info block in microseconds, 0 if absent. */
    var durationUs = 0L; private set
    private var durationTicks = 0.0

    /** Presentation time of the packet last returned by [readPacket], in microseconds. */
    var timeUs = 0L; private set

    init {
        // Walk the headers up to the first Cluster; Tracks always come before it.
        while (true) {
            val id = readId()
            val size = readSize()
            when (id) {
                EBML, SEEK_HEAD, CUES, TAGS, CHAPTERS, ATTACHMENTS, VOID -> skip(size)
                SEGMENT, TRACKS, AUDIO -> Unit // descend
                INFO -> readInfo(size)
                TRACK_ENTRY -> { tracks++; if (tracks > 1) throw Unsupported("more than one track") }
                TRACK_NUMBER -> trackNumber = readUInt(size)
                CODEC_ID -> codecId = String(readBytes(size))
                CODEC_PRIVATE -> codecPrivate = readBytes(size)
                CHANNELS -> channels = readUInt(size).toInt()
                SAMPLING_FREQUENCY -> sampleRate = readFloat(size)
                CLUSTER -> break
                else -> skip(size)
            }
        }
        if (trackNumber < 0 || codecId.isEmpty()) throw Unsupported("no audio track before first cluster")
    }

    /** Reads the next packet into [buf] (from position 0); returns its size, or -1 at the end. */
    fun readPacket(buf: ByteBuffer): Int {
        while (true) {
            val id = try { readId() } catch (e: EOFException) { return -1 }
            val size = readSize()
            when (id) {
                CLUSTER, BLOCK_GROUP -> Unit // descend
                TIMECODE -> clusterTimecode = readUInt(size)
                SIMPLE_BLOCK, BLOCK -> {
                    var left = size
                    val (track, n) = readVint(stripMarker = true); left -= n
                    val rel = ((read() shl 8) or read()).toShort().toLong(); left -= 2
                    val flags = read(); left -= 1
                    if (track != trackNumber) { skip(left); continue }
                    if (flags and 0x06 != 0) throw Unsupported("laced block")
                    timeUs = (clusterTimecode + rel) * timecodeScaleNs / 1000
                    buf.clear()
                    if (left > buf.capacity()) throw Unsupported("packet of $left bytes")
                    val tmp = scratch(left.toInt())
                    readFully(tmp, left.toInt())
                    buf.put(tmp, 0, left.toInt()).flip()
                    return left.toInt()
                }
                else -> skip(size)
            }
        }
    }

    override fun close() = input.close()

    // ---------------------------------------------------------------- EBML

    private fun readInfo(size: Long) {
        var left = size
        while (left > 0) {
            val (id, a) = readVint(stripMarker = false)
            val (len, b) = readVint(stripMarker = true)
            left -= a + b + len
            when (id) {
                TIMECODE_SCALE -> timecodeScaleNs = readUInt(len)
                DURATION -> durationTicks = readFloat(len)
                else -> skip(len)
            }
        }
        durationUs = (durationTicks * timecodeScaleNs / 1000).toLong()
    }

    private fun read(): Int {
        val b = input.read()
        if (b < 0) throw EOFException()
        return b
    }

    /** Returns the value and the number of bytes it took. */
    private fun readVint(stripMarker: Boolean): Pair<Long, Int> {
        val first = read()
        val len = Integer.numberOfLeadingZeros(first) - 23
        if (len !in 1..8) throw Unsupported("bad EBML length")
        var v = (if (stripMarker) first and (0xFF shr len) else first).toLong()
        repeat(len - 1) { v = (v shl 8) or read().toLong() }
        return v to len
    }

    private fun readId() = readVint(stripMarker = false).first

    /** Element size; an all-ones size means "unknown" (live files) and is treated as "descend". */
    private fun readSize(): Long {
        val (v, len) = readVint(stripMarker = true)
        return if (v == (1L shl (7 * len)) - 1) 0 else v
    }

    private fun readUInt(size: Long): Long {
        var v = 0L
        repeat(size.toInt()) { v = (v shl 8) or read().toLong() }
        return v
    }

    private fun readFloat(size: Long): Double {
        val bits = readUInt(size)
        return if (size == 4L) java.lang.Float.intBitsToFloat(bits.toInt()).toDouble() else java.lang.Double.longBitsToDouble(bits)
    }

    private var scratchBuf = ByteArray(4096)
    private fun scratch(n: Int): ByteArray {
        if (scratchBuf.size < n) scratchBuf = ByteArray(n)
        return scratchBuf
    }

    private fun readBytes(size: Long) = ByteArray(size.toInt()).also { readFully(it, size.toInt()) }

    private fun readFully(b: ByteArray, n: Int) {
        var off = 0
        while (off < n) {
            val r = input.read(b, off, n - off)
            if (r < 0) throw EOFException()
            off += r
        }
    }

    private fun skip(size: Long) {
        var left = size
        while (left > 0) {
            val s = input.skip(left)
            if (s <= 0) { read(); left-- } else left -= s
        }
    }

    private companion object {
        const val EBML = 0x1A45DFA3L
        const val SEGMENT = 0x18538067L
        const val SEEK_HEAD = 0x114D9B74L
        const val INFO = 0x1549A966L
        const val TIMECODE_SCALE = 0x2AD7B1L
        const val DURATION = 0x4489L
        const val TRACKS = 0x1654AE6BL
        const val TRACK_ENTRY = 0xAEL
        const val TRACK_NUMBER = 0xD7L
        const val CODEC_ID = 0x86L
        const val CODEC_PRIVATE = 0x63A2L
        const val AUDIO = 0xE1L
        const val SAMPLING_FREQUENCY = 0xB5L
        const val CHANNELS = 0x9FL
        const val CUES = 0x1C53BB6BL
        const val TAGS = 0x1254C367L
        const val CHAPTERS = 0x1043A770L
        const val ATTACHMENTS = 0x1941A469L
        const val VOID = 0xECL
        const val CLUSTER = 0x1F43B675L
        const val TIMECODE = 0xE7L
        const val SIMPLE_BLOCK = 0xA3L
        const val BLOCK_GROUP = 0xA0L
        const val BLOCK = 0xA1L
    }
}
