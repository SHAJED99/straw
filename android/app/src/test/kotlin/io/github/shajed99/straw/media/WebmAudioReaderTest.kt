package io.github.shajed99.straw.media

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer

class WebmAudioReaderTest {

    @get:Rule val tmp = TemporaryFolder()

    @Test fun readsHeaderAndPackets() {
        val file = tmp.newFile("a.webm").apply { writeBytes(webm(tracks = 1, laced = false)) }
        WebmAudioReader(file).use { r ->
            assertEquals("A_OPUS", r.codecId)
            assertEquals(2, r.channels)
            assertEquals(48000.0, r.sampleRate, 0.0)
            assertEquals(40_000L, r.durationUs)
            assertEquals(312, OpusDecoderHead.preSkip(r.codecPrivate!!))

            val buf = ByteBuffer.allocateDirect(64)
            assertEquals(3, r.readPacket(buf))
            assertEquals(0L, r.timeUs)
            assertArrayEquals(byteArrayOf(1, 2, 3), ByteArray(3).also { buf.get(it) })
            assertEquals(2, r.readPacket(buf))
            assertEquals(20_000L, r.timeUs)
            assertEquals(-1, r.readPacket(buf))
        }
    }

    @Test(expected = WebmAudioReader.Unsupported::class)
    fun refusesTwoTracks() {
        val file = tmp.newFile("b.webm").apply { writeBytes(webm(tracks = 2, laced = false)) }
        WebmAudioReader(file).close()
    }

    @Test(expected = WebmAudioReader.Unsupported::class)
    fun refusesLacedBlocks() {
        val file = tmp.newFile("c.webm").apply { writeBytes(webm(tracks = 1, laced = true)) }
        WebmAudioReader(file).use { it.readPacket(ByteBuffer.allocateDirect(64)) }
    }

    // ------------------------------------------------------------ a tiny WebM writer

    /** OpusHead pre-skip without loading libstrawmedia (OpusDecoder's companion loads it). */
    private object OpusDecoderHead {
        fun preSkip(head: ByteArray) = (head[10].toInt() and 0xFF) or ((head[11].toInt() and 0xFF) shl 8)
    }

    private fun webm(tracks: Int, laced: Boolean): ByteArray {
        val opusHead = "OpusHead".toByteArray() + byteArrayOf(1, 2, 0x38, 0x01, 0x80.toByte(), 0xBB.toByte(), 0, 0, 0, 0, 0)
        val entry = { n: Int ->
            el(0xAE, uint(0xD7, n.toLong()) + el(0x86, "A_OPUS".toByteArray()) + el(0x63A2, opusHead) +
                el(0xE1, el(0xB5, ByteBuffer.allocate(8).putDouble(48000.0).array()) + uint(0x9F, 2)))
        }
        val info = el(0x1549A966, uint(0x2AD7B1, 1_000_000) + el(0x4489, ByteBuffer.allocate(4).putFloat(40f).array()))
        val trackEls = (1..tracks).fold(ByteArray(0)) { acc, n -> acc + entry(n) }
        val flags = if (laced) 0x82 else 0x80
        val block = { rel: Int, data: ByteArray ->
            el(0xA3, byteArrayOf(0x81.toByte(), (rel shr 8).toByte(), rel.toByte(), flags.toByte()) + data)
        }
        val cluster = id(0x1F43B675) + UNKNOWN_SIZE + uint(0xE7, 0) + block(0, byteArrayOf(1, 2, 3)) + block(20, byteArrayOf(4, 5))
        return el(0x1A45DFA3, el(0x4282, "webm".toByteArray())) +
            id(0x18538067) + UNKNOWN_SIZE + info + el(0x1654AE6B, trackEls) + cluster
    }

    private val UNKNOWN_SIZE = byteArrayOf(0x01, -1, -1, -1, -1, -1, -1, -1)

    private fun id(v: Long): ByteArray {
        val out = ByteArrayOutputStream()
        var started = false
        for (shift in 24 downTo 0 step 8) {
            val b = ((v shr shift) and 0xFF).toInt()
            if (b != 0 || started) { out.write(b); started = true }
        }
        return out.toByteArray()
    }

    private fun size(n: Int): ByteArray =
        if (n < 0x7F) byteArrayOf((0x80 or n).toByte())
        else byteArrayOf((0x40 or (n shr 8)).toByte(), n.toByte())

    private fun el(id: Long, body: ByteArray) = id(id) + size(body.size) + body
    private fun el(id: Int, body: ByteArray) = el(id.toLong(), body)

    private fun uint(id: Int, v: Long): ByteArray {
        val bytes = ByteBuffer.allocate(8).putLong(v).array().dropWhile { it == 0.toByte() }.toByteArray()
        return el(id, if (bytes.isEmpty()) byteArrayOf(0) else bytes)
    }
}
