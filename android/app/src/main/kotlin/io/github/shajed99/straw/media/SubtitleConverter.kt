package io.github.shajed99.straw.media

/** WebVTT → SRT for subtitles saved beside the video (SDD 7.5, SRS-STO-05). Pure. */
object SubtitleConverter {

    private val TIMING = Regex(
        """^\s*((?:\d+:)?\d{1,2}:\d{2}[.,]\d{1,3})\s+-->\s+((?:\d+:)?\d{1,2}:\d{2}[.,]\d{1,3})""",
    )
    private val TAG = Regex("""</?([a-zA-Z0-9]+)(?:[.\s][^>]*)?>""")
    private val TIMESTAMP_TAG = Regex("""<\d+:\d{2}(?::\d{2})?[.,]\d{1,3}>""")
    private val KEPT = setOf("i", "b", "u")

    /**
     * Drops the header and NOTE, STYLE and REGION blocks and cue settings, renumbers cues from 1,
     * writes times as HH:MM:SS,mmm, strips tags except <i> <b> <u>, and decodes the common entities.
     * Cues left with no text are dropped.
     */
    fun vttToSrt(vtt: String): String {
        val blocks = vtt.removePrefix("\uFEFF").replace("\r\n", "\n").replace('\r', '\n')
            .split(Regex("\n\\s*\n"))
        val out = StringBuilder()
        var n = 0
        for (block in blocks) {
            val lines = block.split('\n').filter { it.isNotBlank() }
            val timingAt = lines.indexOfFirst { TIMING.containsMatchIn(it) }
            if (timingAt < 0) continue // header, NOTE, STYLE, REGION
            val m = TIMING.find(lines[timingAt])!!
            val text = lines.drop(timingAt + 1).map(::cleanText).filter { it.isNotBlank() }
            if (text.isEmpty()) continue
            n++
            out.append(n).append('\n')
                .append(srtTime(m.groupValues[1])).append(" --> ").append(srtTime(m.groupValues[2])).append('\n')
            text.forEach { out.append(it).append('\n') }
            out.append('\n')
        }
        return out.toString()
    }

    private fun cleanText(line: String): String {
        val noTimes = TIMESTAMP_TAG.replace(line, "")
        val tagsKept = TAG.replace(noTimes) { m ->
            val name = m.groupValues[1].lowercase()
            if (name in KEPT) (if (m.value.startsWith("</")) "</$name>" else "<$name>") else ""
        }
        return tagsKept
            .replace("&lt;", "<").replace("&gt;", ">").replace("&nbsp;", " ")
            .replace("&lrm;", "").replace("&rlm;", "").replace("&amp;", "&")
            .trim()
    }

    /** '1:02.5' or '01:02:03.456' → '00:01:02,500' / '01:02:03,456'. */
    internal fun srtTime(vtt: String): String {
        val (clock, fracRaw) = vtt.replace(',', '.').split('.').let { it[0] to it.getOrElse(1) { "0" } }
        val parts = clock.split(':').map { it.toInt() }
        val (h, m, s) = if (parts.size == 3) Triple(parts[0], parts[1], parts[2]) else Triple(0, parts[0], parts[1])
        val ms = fracRaw.padEnd(3, '0').take(3)
        return String.format(java.util.Locale.ROOT, "%02d:%02d:%02d,%s", h, m, s, ms)
    }
}
