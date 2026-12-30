package io.github.shajed99.straw.media

import org.junit.Assert.*
import org.junit.Test

class DownmixTest {
    @Test fun surroundBecomesStereoWithoutClipping() {
        for (channels in 3..8) {
            val loud = AudioTranscoder.downmix(ShortArray(channels * 2) { Short.MAX_VALUE }, 2, channels)
            assertEquals(4, loud.size)
            for (s in loud) assertTrue("$channels: $s", s in 32700..32767)
        }
        assertTrue(AudioTranscoder.downmix(ShortArray(4) { Short.MAX_VALUE }, 1, 4, quad = false).all { it > 32700 })
        // FL FR FC LFE BL BR: the left side holds the front left, centre and back left, never the bass.
        fun only(index: Int) = AudioTranscoder.downmix(ShortArray(6) { if (it == index) 10_000 else 0 }, 1, 6).map { it > 0 }
        assertEquals(listOf(true, false), only(0))
        assertEquals(listOf(false, true), only(1))
        assertEquals(listOf(true, true), only(2))
        assertEquals(listOf(false, false), only(3))
        assertEquals(listOf(true, false), only(4))
        assertEquals(listOf(false, true), only(5))
    }

    @Test fun everySpeakerButTheBassIsHeard() {
        fun only(index: Int, channels: Int, quad: Boolean = true) =
            AudioTranscoder.downmix(ShortArray(channels) { if (it == index) 10_000 else 0 }, 1, channels, quad).map { it > 0 }
        val left = listOf(true, false); val right = listOf(false, true); val both = listOf(true, true)
        assertEquals(listOf(left, right, both), (0 until 3).map { only(it, 3) })
        assertEquals(listOf(left, right, left, right), (0 until 4).map { only(it, 4) })
        assertEquals(listOf(left, right, both, both), (0 until 4).map { only(it, 4, quad = false) })
        assertEquals(listOf(left, right, both, left, right), (0 until 5).map { only(it, 5) })
        assertEquals(listOf(left, right, both, listOf(false, false), left, right, both), (0 until 7).map { only(it, 7) })
        assertEquals(listOf(left, right, both, listOf(false, false), left, right, left, right), (0 until 8).map { only(it, 8) })
    }

    @Test fun aacNamesItsFourChannelLayout() {
        assertTrue(AudioTranscoder.isFourZero(0x11, 0xA0)) // AAC-LC, 48 kHz, 4 channels
        assertFalse(AudioTranscoder.isFourZero(0x11, 0x90.toByte().toInt())) // stereo
        assertTrue(AudioTranscoder.isFourZero(0x11, 0xA0.toByte().toInt()))
        assertFalse(AudioTranscoder.isFourZero(0x17, 0xA0)) // the rate is written out, so the bits mean something else
    }
}
