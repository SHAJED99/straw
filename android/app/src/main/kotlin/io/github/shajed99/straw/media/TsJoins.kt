package io.github.shajed99.straw.media

import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.RandomAccessFile
import java.nio.file.Files
import java.nio.file.StandardCopyOption

/**
 * Makes the pieces of a downloaded HLS stream follow each other without a break.
 *
 * yt-dlp puts the pieces (MPEG-TS) one after the other, and many sites number the packets of each
 * piece from the start again. Android's reader takes such a jump for lost data and throws away the
 * block it holds: the last picture and up to a second of sound of every piece. The packets are
 * therefore renumbered, only where a new block begins. A jump in the middle of a block is really
 * lost data and stays as it is. A lost last packet of a block looks like a new piece; the block is
 * then kept with a small fault, which is better than losing all of it.
 *
 * The reader also hands over a block only when the next one begins, so the last one of the file
 * would be lost too. An empty block (a padding packet, part of the standard) at the end of every
 * stream prevents that.
 */
object TsJoins {
    private const val PACKET = 188
    private const val SYNC = 0x47.toByte()
    private val PADDING = byteArrayOf(0, 0, 1, 0xbe.toByte())

    /**
     * Renumbers [file] when it is MPEG-TS. Returns how many jumps it closed. The new numbers go into
     * a copy that takes the file's place when it is complete, so a stop at any moment does no harm.
     */
    fun close(file: File, cancelled: () -> Boolean = { false }): Int {
        // Not beside the part's name, which marks it as downloaded.
        val copy = File(file.parentFile, "joins-${file.name}.tmp")
        copy.delete()
        val numbers = Numbers()
        try {
            val done = RandomAccessFile(file, "r").use { from ->
                var to: FileOutputStream? = null
                try {
                    renumber(from, numbers, cancelled) { upTo ->
                        // What needs no change is not copied, unless something after it does.
                        to ?: FileOutputStream(copy).also { to = it; copyStart(from, it, upTo, cancelled) }
                    }.also { if (it && !cancelled()) to?.fd?.sync() } && to != null
                } finally {
                    to?.close()
                }
            }
            if (!done) return 0
            if (cancelled()) throw Remuxer.Cancelled()
            Files.move(copy.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
            return numbers.closed
        } catch (_: Remuxer.Cancelled) {
            return 0
        } finally {
            copy.delete()
        }
    }

    /** False when it was stopped or [from] is no MPEG-TS. [output] gives the copy, filled up to a place in the file. */
    private fun renumber(from: RandomAccessFile, numbers: Numbers, cancelled: () -> Boolean, output: (Long) -> FileOutputStream): Boolean {
        val buffer = ByteArray(PACKET * 8192)
        var base = 0L // place of the buffer in the file
        var held = 0 // bytes left from the previous round
        var known = false
        var copying = false
        while (!cancelled()) {
            from.seek(base + held)
            val n = from.read(buffer, held, buffer.size - held)
            val end = held + maxOf(n, 0)
            if (!known && !isTs(buffer, end)) return false
            known = true
            var at = 0
            var locked = false
            while (at + PACKET <= end) {
                if (buffer[at] == SYNC && (locked || row(buffer, at, end, 3))) {
                    if (numbers.follow(buffer, at)) copying = true
                    locked = true
                    at += PACKET
                } else {
                    // A piece may start with a tag or end early; go on at the next real packet.
                    locked = false
                    at++
                }
            }
            if (copying) output(base).write(buffer, 0, at)
            held = end - at
            buffer.copyInto(buffer, 0, at, end)
            base += at
            if (n <= 0) {
                val tail = numbers.closers()
                if (tail.isNotEmpty()) output(base).let { tail.forEach(it::write) }
                return true
            }
        }
        return false
    }

    private fun copyStart(from: RandomAccessFile, to: FileOutputStream, size: Long, cancelled: () -> Boolean) {
        var at = 0L
        while (at < size) {
            if (cancelled()) throw Remuxer.Cancelled()
            val n = from.channel.transferTo(at, minOf(size - at, 8L shl 20), to.channel)
            if (n <= 0) throw IOException("cannot copy")
            at += n
        }
    }

    fun isTs(file: File): Boolean {
        val start = ByteArray(PACKET * 8)
        val n = file.inputStream().use { it.fill(start) }
        return isTs(start, n)
    }
    private fun java.io.InputStream.fill(into: ByteArray): Int {
        var at = 0
        while (at < into.size) at += read(into, at, into.size - at).also { if (it < 0) return at }
        return at
    }

    /** Five packets in a row near the start; an MP4 or WebM never has them. */
    private fun isTs(b: ByteArray, end: Int) =
        end >= PACKET * 6 && (0 until PACKET).any { row(b, it, end, 5) }

    /** Whether [count] packets follow each other from here, as far as the data goes. */
    private fun row(b: ByteArray, at: Int, end: Int, count: Int): Boolean =
        (0 until count).all { val i = at + it * PACKET; i >= end || b[i] == SYNC }

    /** The running number of every stream in the file. */
    private class Numbers {
        private val next = IntArray(8192) { -1 }
        private val shift = IntArray(8192)
        private val open = sortedSetOf<Int>()
        private val starts = arrayOfNulls<ByteArray>(8192)
        var closed = 0

        /** One padding packet for every stream that ends with a real block. */
        fun closers(): List<ByteArray> = open.map { pid ->
            ByteArray(PACKET) { -1 }.also {
                it[0] = SYNC
                it[1] = (0x40 or (pid shr 8)).toByte()
                it[2] = pid.toByte()
                it[3] = (0x10 or next[pid]).toByte()
                PADDING.copyInto(it, 4)
                it[8] = 0
                it[9] = (PACKET - 10).toByte()
            }
        }

        /** Writes the number the packet at [at] should have; true when that changed it. */
        fun follow(b: ByteArray, at: Int): Boolean {
            val head = b[at + 1].toInt()
            val pid = ((head and 0x1f) shl 8) or (b[at + 2].toInt() and 0xff)
            val flags = b[at + 3].toInt()
            // Filler packets and packets without data do not count.
            if (pid == 0x1fff || flags and 0x10 == 0) return false
            val was = flags and 0x0f
            // A packet may be sent twice in a row; the copy keeps the number of the first.
            val copy = head and 0x40 != 0 && b.copyOfRange(at, at + PACKET).let { packet ->
                (starts[pid]?.contentEquals(packet) == true).also { starts[pid] = packet }
            }
            if (head and 0x40 == 0) starts[pid] = null
            if (!copy && next[pid] >= 0 && (was + shift[pid]) and 0x0f != next[pid] && head and 0x40 != 0) {
                shift[pid] = (next[pid] - was) and 0x0f
                closed++
            }
            if (head and 0x40 != 0) {
                val data = at + 4 + if (flags and 0x20 != 0) 1 + (b[at + 4].toInt() and 0xff) else 0
                fun starts(with: ByteArray, count: Int) =
                    data + count <= at + PACKET && (0 until count).all { b[data + it] == with[it] }
                if (starts(PADDING, 4)) open.remove(pid) else if (starts(PADDING, 3)) open.add(pid)
            }
            val now = (was + shift[pid]) and 0x0f
            next[pid] = (now + 1) and 0x0f
            if (now == was) return false
            b[at + 3] = ((flags and 0xf0) or now).toByte()
            return true
        }
    }
}
