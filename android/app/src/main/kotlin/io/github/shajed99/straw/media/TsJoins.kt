package io.github.shajed99.straw.media

import java.io.File
import java.io.RandomAccessFile

/**
 * Makes the pieces of a downloaded HLS stream follow each other without a break.
 *
 * yt-dlp puts the pieces (MPEG-TS) one after the other, and many sites number the packets of each
 * piece from the start again. Android's reader takes such a jump for lost data and throws away the
 * block it holds: the last picture and up to a second of sound of every piece. The packets are
 * therefore renumbered in place, only where a new block begins. A jump in the middle of a block is
 * really lost data and stays as it is.
 *
 * The reader also hands over a block only when the next one begins, so the last one of the file
 * would be lost too. An empty block (a padding packet, part of the standard) at the end of every
 * stream prevents that.
 */
object TsJoins {
    private const val PACKET = 188
    private const val SYNC = 0x47.toByte()
    private val PADDING = byteArrayOf(0, 0, 1, 0xbe.toByte())

    /** Renumbers [file] when it is MPEG-TS. Returns how many jumps it closed. Safe to run again. */
    fun close(file: File, cancelled: () -> Boolean = { false }): Int {
        val numbers = Numbers()
        val buffer = ByteArray(PACKET * 8192)
        // Where a stopped run got to. Not beside the part's name, which marks it as downloaded.
        val stop = File(file.parentFile, "joins-${file.name}.txt")
        val resumed = numbers.resume(stop, file)
        stop.delete()
        var base = resumed ?: 0L // place of the buffer in the file
        RandomAccessFile(file, "rw").use { raf ->
            var held = 0 // bytes left from the previous round
            var known = resumed != null
            while (!cancelled()) {
                raf.seek(base + held)
                val n = raf.read(buffer, held, buffer.size - held)
                val end = held + maxOf(n, 0)
                if (!known && !isTs(buffer, end)) return 0
                known = true
                var at = 0
                var locked = false
                var changed = false
                while (at + PACKET <= end) {
                    if (buffer[at] == SYNC && (locked || row(buffer, at, end, 3))) {
                        if (numbers.follow(buffer, at)) changed = true
                        locked = true
                        at += PACKET
                    } else {
                        // A piece may start with a tag or end early; go on at the next real packet.
                        locked = false
                        at++
                    }
                }
                if (changed) {
                    raf.seek(base)
                    raf.write(buffer, 0, at)
                }
                if (n <= 0) {
                    val tail = numbers.closers()
                    if (tail.isNotEmpty()) {
                        raf.seek(base + at)
                        tail.forEach(raf::write)
                    }
                    return numbers.closed
                }
                held = end - at
                buffer.copyInto(buffer, 0, at, end)
                base += at
            }
        }
        numbers.save(stop, file, base)
        return numbers.closed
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

        /** Half of the file has new numbers after a stop, so the next run must go on with this state. */
        fun save(to: File, part: File, base: Long) = to.writeText(buildString {
            appendLine("${part.length()} ${part.lastModified()} $base $closed")
            next.indices.filter { next[it] >= 0 }.forEach { appendLine("$it ${next[it]} ${shift[it]} ${it in open}") }
        })
        fun resume(from: File, part: File): Long? = runCatching {
            val lines = from.takeIf { it.isFile }?.readLines() ?: return null
            val (size, time, base, joins) = lines.first().split(' ').map { it.toLong() }
            if (size != part.length() || time != part.lastModified()) return null
            for (line in lines.drop(1)) line.split(' ').let { (pid, number, moved, isOpen) ->
                next[pid.toInt()] = number.toInt()
                shift[pid.toInt()] = moved.toInt()
                if (isOpen.toBoolean()) open += pid.toInt()
            }
            closed = joins.toInt()
            base
        }.getOrNull()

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
