package io.github.shajed99.straw.media

import java.nio.ByteBuffer

/** One AAC frame inside a streamed block, without its ADTS header. */
internal data class AdtsFrame(val offset: Int, val size: Int, val durationUs: Long) {
    companion object {
        private val rates = intArrayOf(96000, 88200, 64000, 48000, 44100, 32000, 24000, 22050, 16000, 12000, 11025, 8000, 7350)

        /** The frames in the first [size] bytes, or nothing when they are not one whole row of ADTS frames. */
        fun split(b: ByteBuffer, size: Int): List<AdtsFrame> {
            val frames = mutableListOf<AdtsFrame>()
            var at = 0
            fun byte(i: Int) = b.get(at + i).toInt() and 0xff
            while (at < size) {
                if (size - at < 7 || byte(0) != 0xff || byte(1) and 0xf6 != 0xf0) return emptyList()
                val header = if (byte(1) and 1 == 1) 7 else 9
                val rate = rates.getOrNull((byte(2) shr 2) and 0x0f) ?: return emptyList()
                val length = ((byte(3) and 3) shl 11) or (byte(4) shl 3) or (byte(5) shr 5)
                if (length <= header || at + length > size) return emptyList()
                val blocks = (byte(6) and 3) + 1
                frames += AdtsFrame(at + header, length - header, blocks * 1024 * 1_000_000L / rate)
                at += length
            }
            return frames
        }
    }
}
