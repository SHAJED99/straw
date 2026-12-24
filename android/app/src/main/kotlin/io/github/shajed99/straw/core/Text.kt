package io.github.shajed99.straw.core

/** Raw errors are stored and sent to Flutter cut to 20 KB (SRS error log). */
const val RAW_ERROR_MAX_BYTES = 20 * 1024

/** Cuts to at most [maxBytes] of UTF-8 without splitting a character. */
fun String.cutUtf8(maxBytes: Int): String {
    val bytes = toByteArray(Charsets.UTF_8)
    if (bytes.size <= maxBytes) return this
    var end = maxBytes
    // Step back over continuation bytes (10xxxxxx) so the cut lands on a character start.
    while (end > 0 && (bytes[end].toInt() and 0xC0) == 0x80) end--
    return String(bytes, 0, end, Charsets.UTF_8)
}
