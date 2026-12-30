package io.github.shajed99.straw.media

import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.nio.ByteBuffer

class TsJoinsTest {
    @get:Rule val folder = TemporaryFolder()

    private fun packet(pid: Int, number: Int, start: Boolean = false, data: Boolean = true) = ByteArray(188) { 0x11 }.also {
        it[0] = 0x47
        it[1] = ((if (start) 0x40 else 0) or (pid shr 8)).toByte()
        it[2] = pid.toByte()
        it[3] = ((if (data) 0x10 else 0x20) or (number and 15)).toByte()
    }
    private fun piece(blocks: Int = 5, first: Int = 0): ByteArray {
        var out = byteArrayOf()
        for (i in 0 until blocks * 3) out += packet(256, first + i, start = i % 3 == 0) + packet(257, first + i, start = true)
        return out
    }
    private fun numbers(b: ByteArray, pid: Int, from: Int = 0) = (from until b.size step 188)
        .filter { b[it + 1].toInt() and 0x1f == pid shr 8 && b[it + 2] == pid.toByte() }.map { b[it + 3].toInt() and 15 }
    private fun closed(bytes: ByteArray): Pair<Int, ByteArray> {
        val file = folder.newFile().apply { writeBytes(bytes) }
        val n = TsJoins.close(file)
        assertEquals(bytes.size.toLong(), file.length())
        return n to file.readBytes()
    }

    @Test fun piecesRunOnFromEachOther() {
        val (jumps, out) = closed(piece() + piece() + piece(first = 7))
        assertEquals(4, jumps)
        for (pid in listOf(256, 257)) assertEquals(List(45) { it % 16 }, numbers(out, pid))
        // Nothing but the numbers changed, and a second run finds nothing to do.
        val source = piece() + piece() + piece(first = 7)
        for (i in out.indices) if (i % 188 != 3) assertEquals(source[i], out[i])
        assertEquals(0 to out.toList(), closed(out).let { it.first to it.second.toList() })
    }

    @Test fun aStreamWithoutJumpsAndOtherFilesStayAsTheyAre() {
        val whole = piece(20)
        val mp4 = ByteArray(400_000) { (it * 7).toByte() }
        for (bytes in listOf(whole, mp4, byteArrayOf(), byteArrayOf(0x47), ByteArray(3000))) {
            val (jumps, out) = closed(bytes)
            assertEquals(0, jumps)
            assertArrayEquals(bytes, out)
        }
    }

    @Test fun theLastBlockOfEveryStreamIsClosedOnce() {
        fun block(pid: Int, number: Int) = packet(pid, number, true).also { byteArrayOf(0, 0, 1, 0xe0.toByte()).copyInto(it, 4) }
        val bytes = (0 until 6).fold(byteArrayOf()) { all, i -> all + packet(0, i, true) + block(256, i) + block(257, i) }
        val file = folder.newFile().apply { writeBytes(bytes + ByteArray(20) { 0x47 }) }
        TsJoins.close(file)
        val out = file.readBytes()
        assertArrayEquals(bytes, out.copyOf(bytes.size))
        assertEquals(bytes.size + 2 * 188, out.size)
        assertEquals(listOf(6), numbers(out, 256, bytes.size))
        assertEquals(listOf(6), numbers(out, 257, bytes.size))
        assertArrayEquals(byteArrayOf(0, 0, 1, 0xbe.toByte(), 0, 178.toByte()), out.copyOfRange(bytes.size + 4, bytes.size + 10))
        TsJoins.close(file)
        assertArrayEquals(out, file.readBytes())
    }

    @Test fun aStoppedRunChangesNothingAndTheNextOneIsComplete() {
        val one = piece(700)
        val bytes = java.io.ByteArrayOutputStream().apply { repeat(9) { write(one) } }.toByteArray()
        val (_, whole) = closed(bytes)
        assertTrue("several rounds", bytes.size > 4 * 188 * 8192)
        for (rounds in 1..4) {
            val file = folder.newFile().apply { writeBytes(bytes) }
            var asked = 0
            TsJoins.close(file) { ++asked > rounds }
            assertArrayEquals(bytes, file.readBytes())
            TsJoins.close(file)
            assertArrayEquals("stopped after $rounds", whole, file.readBytes())
            assertTrue("nothing left over", file.parentFile!!.listFiles()!!.none { it.name.startsWith("joins-") })
        }
    }

    @Test fun aStopAtTheLastMomentChangesNothing() {
        // Only the padding at the end is new, so nothing else asks after the copy is complete.
        val bytes = (0 until 6).fold(byteArrayOf()) { all, i ->
            all + packet(0, i, true) + packet(256, i, true).also { byteArrayOf(0, 0, 1, 0xe0.toByte()).copyInto(it, 4) }
        }
        val file = folder.newFile().apply { writeBytes(bytes) }
        val copy = java.io.File(file.parentFile, "joins-${file.name}.tmp")
        var stopped = false
        TsJoins.close(file) { (copy.length() == bytes.size + 188L).also { stopped = stopped || it } }
        assertTrue("asked when the copy was complete", stopped)
        assertArrayEquals(bytes, file.readBytes())
        assertFalse(copy.exists())
    }

    @Test fun aLeftoverOfAKilledRunIsNotUsed() {
        val file = folder.newFile().apply { writeBytes(piece() + piece()) }
        val leftover = java.io.File(file.parentFile, "joins-${file.name}.tmp").apply { writeText("half") }
        assertEquals(2, TsJoins.close(file))
        assertFalse(leftover.exists())
        assertEquals(List(30) { it % 16 }, numbers(file.readBytes(), 256))
    }

    @Test fun whatNeedsNoChangeIsKeptBeforeALateJump() {
        val start = piece(6001)
        val (jumps, out) = closed(start + piece())
        assertEquals(2, jumps)
        assertArrayEquals(start, out.copyOf(start.size))
        assertEquals(List(18_018) { it % 16 }, numbers(out, 256))
    }

    @Test fun aPacketSentTwiceIsNotANewPiece() {
        val first = packet(256, 0, true) + packet(256, 1) + packet(256, 2)
        val twice = packet(256, 3, true) + packet(256, 3, true) + packet(256, 4) + packet(256, 5, true)
        val (jumps, out) = closed(first + twice + first + twice)
        assertEquals(1, jumps)
        assertEquals(listOf(0, 1, 2, 3, 3, 4, 5, 6, 7, 8, 9, 9, 10, 11), numbers(out, 256))
    }

    @Test fun lostDataInsideABlockStaysVisible() {
        val lost = packet(256, 0, true) + packet(256, 1) + packet(256, 4) + packet(256, 5) + packet(256, 6, true) + packet(256, 7) + packet(256, 8)
        val (jumps, out) = closed(lost)
        assertEquals(0, jumps)
        assertArrayEquals(lost, out)
    }

    @Test fun packetsWithoutDataAndTagsBetweenPiecesAreAllowed() {
        val bytes = piece() + packet(256, 14, data = false) + "ID3-tag of a piece".toByteArray() + piece()
        val (jumps, out) = closed(bytes)
        assertEquals(2, jumps)
        assertEquals(List(15) { (15 + it) % 16 }, numbers(out, 256, piece().size + 188 + 18))
    }

    @Test fun aLongFileIsReadInParts() {
        var bytes = byteArrayOf()
        val one = piece(100)
        val all = java.io.ByteArrayOutputStream().apply { repeat(30) { write(one) } }
        bytes += all.toByteArray()
        val (_, out) = closed(bytes)
        assertEquals(List(9000) { it % 16 }, numbers(out, 256))
    }

    private fun frame(size: Int, rate: Int = 7) = ByteArray(size + 7) { 0x22 }.also {
        val length = size + 7
        it[0] = 0xff.toByte(); it[1] = 0xf1.toByte(); it[2] = (0x40 or (rate shl 2)).toByte()
        it[3] = (0x80 or (length shr 11)).toByte(); it[4] = (length shr 3).toByte()
        it[5] = ((length and 7 shl 5) or 0x1f).toByte(); it[6] = 0xfc.toByte()
    }
    private fun split(b: ByteArray, size: Int = b.size) = AdtsFrame.split(ByteBuffer.wrap(b), size)

    @Test fun aBlockOfSoundIsSplitIntoItsFrames() {
        assertEquals(listOf(AdtsFrame(7, 300, 46439), AdtsFrame(314, 9, 46439), AdtsFrame(330, 2100, 46439)),
            split(frame(300) + frame(9) + frame(2100)))
        assertEquals(21333, split(frame(10, rate = 3)).single().durationUs)
    }

    @Test fun soundWithoutHeadersIsLeftAlone() {
        assertTrue(split(byteArrayOf()).isEmpty())
        assertTrue(split(ByteArray(500) { 0x21 }).isEmpty())
        assertTrue(split(frame(300) + byteArrayOf(1, 2, 3)).isEmpty())
        assertTrue(split(frame(300), 200).isEmpty())
    }
}
