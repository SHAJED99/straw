package io.github.shajed99.straw.media

import java.io.Closeable
import java.nio.ByteBuffer

/** In-process Opus decoder (libopus 1.4 in libstrawmedia.so), 48 kHz, mono or stereo. */
class OpusDecoder(val channels: Int) : Closeable {

    private var handle = nativeCreate(SAMPLE_RATE, channels)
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

        init { System.loadLibrary("strawmedia") }
        @JvmStatic private external fun nativeCreate(sampleRate: Int, channels: Int): Long
        @JvmStatic private external fun nativeDecode(h: Long, packet: ByteBuffer, len: Int, out: ShortArray, maxFrames: Int): Int
        @JvmStatic private external fun nativeDestroy(h: Long)
    }
}
