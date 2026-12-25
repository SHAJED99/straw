package io.github.shajed99.straw.media

import java.io.Closeable

/** MP3 encoder: a thin wrapper over LAME 3.100 (libstrawmedia.so). Constant bit rate. */
class LameEncoder(sampleRate: Int, val channels: Int, kbps: Int, quality: Int = 3) : Closeable {

    private var handle: Long = nativeInit(sampleRate, channels, kbps, quality)
    private var out = ByteArray(8192)

    init {
        check(handle != 0L) { "LAME init failed ($sampleRate Hz, $channels ch, $kbps kbps)" }
    }

    /** Encodes [frames] frames of interleaved 16-bit PCM; returns the MP3 bytes produced (a shared buffer) and their count. */
    fun encode(pcm: ShortArray, frames: Int): Pair<ByteArray, Int> {
        val need = (1.25 * frames + 7200).toInt()
        if (out.size < need) out = ByteArray(need)
        val n = nativeEncode(handle, pcm, frames, out)
        check(n >= 0) { "LAME encode error $n" }
        return out to n
    }

    fun flush(): Pair<ByteArray, Int> {
        if (out.size < 7200) out = ByteArray(7200)
        val n = nativeFlush(handle, out)
        check(n >= 0) { "LAME flush error $n" }
        return out to n
    }

    override fun close() {
        if (handle != 0L) nativeClose(handle)
        handle = 0
    }

    private companion object {
        init { System.loadLibrary("strawmedia") }
        @JvmStatic external fun nativeInit(sampleRate: Int, channels: Int, kbps: Int, quality: Int): Long
        @JvmStatic external fun nativeEncode(h: Long, pcm: ShortArray, frames: Int, out: ByteArray): Int
        @JvmStatic external fun nativeFlush(h: Long, out: ByteArray): Int
        @JvmStatic external fun nativeClose(h: Long)
    }
}
