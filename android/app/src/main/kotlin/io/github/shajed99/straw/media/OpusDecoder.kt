package io.github.shajed99.straw.media

import java.io.Closeable
import java.nio.ByteBuffer

/**
 * In-process Opus decoder (libopus 1.4 in libstrawmedia.so), 48 kHz, 1 to 8 channels. Surround sound
 * needs [head], the track's OpusHead block, and comes out in Android's order: FL FR FC LFE BL BR SL SR. */
class OpusDecoder(val channels: Int, head: ByteBuffer? = null) : Closeable {

    private var handle = layout(channels, head)?.let { nativeCreate(SAMPLE_RATE, channels, it.streams, it.coupled, it.mapping) } ?: 0L
    /** Room for the longest Opus packet: 120 ms. */
    val pcm = ShortArray(MAX_FRAMES * channels)

    init {
        check(handle != 0L) { "Opus decoder init failed ($channels channels)" }
    }

    /** Decodes one packet from a direct buffer into [pcm]; returns frames per channel. */
    fun decode(packet: ByteBuffer, len: Int): Int {
        val n = nativeDecode(handle, packet, len, pcm, MAX_FRAMES)
        check(n >= 0) { "Opus decode error $n" }
        return n
    }

    override fun close() {
        if (handle != 0L) nativeDestroy(handle)
        handle = 0
    }

    companion object {
        const val SAMPLE_RATE = 48_000
        private const val MAX_FRAMES = 5760

        /** Pre-skip in frames from the OpusHead block (the track's csd-0). */
        fun preSkip(opusHead: ByteBuffer): Int {
            val b = opusHead.duplicate().order(java.nio.ByteOrder.LITTLE_ENDIAN)
            return b.getShort(b.position() + 10).toInt() and 0xFFFF
        }

        internal class Layout(val streams: Int, val coupled: Int, val mapping: ByteArray)

        /** Where Android's channel i sits in Opus's own order (RFC 7845, section 5.1.1.2). */
        private val ORDER = mapOf(3 to "021", 4 to "0123", 5 to "02134", 6 to "021534", 7 to "0216345", 8 to "02175634")

        internal fun layout(channels: Int, head: ByteBuffer?): Layout? {
            if (channels in 1..2) return Layout(1, channels - 1, ByteArray(channels) { it.toByte() })
            val order = ORDER[channels] ?: return null
            val at = head?.position() ?: return null
            if (head.remaining() < 21 + channels || head.get(at + 9).toInt() != channels || head.get(at + 18).toInt() != 1) return null
            return Layout(head.get(at + 19).toInt(), head.get(at + 20).toInt(),
                ByteArray(channels) { head.get(at + 21 + order[it].digitToInt()) })
        }

        init { System.loadLibrary("strawmedia") }
        @JvmStatic private external fun nativeCreate(sampleRate: Int, channels: Int, streams: Int, coupled: Int, mapping: ByteArray): Long
        @JvmStatic private external fun nativeDecode(h: Long, packet: ByteBuffer, len: Int, out: ShortArray, maxFrames: Int): Int
        @JvmStatic private external fun nativeDestroy(h: Long)
    }
}
