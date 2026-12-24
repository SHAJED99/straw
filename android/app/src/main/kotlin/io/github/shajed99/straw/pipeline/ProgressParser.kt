package io.github.shajed99.straw.pipeline

import io.github.shajed99.straw.data.Progress

/** One yt-dlp process's progress. [total] is the exact size, else yt-dlp's estimate. */
data class PartProgress(val downloaded: Long, val total: Long?, val speedBps: Long?, val etaSec: Long?)

/** Reads the progress lines YtDlpArgs.part asks yt-dlp to print (SDD 7.5). Pure. */
object ProgressParser {

    /**
     * Parses '[straw] <downloaded>/<total>/<estimate>/<speed>/<eta>'. Any value may be 'NA' or
     * 'None', and yt-dlp prints floats for some of them. Returns null for any other line.
     */
    fun parse(line: String): PartProgress? {
        val start = line.indexOf(YtDlpArgs.PROGRESS_PREFIX)
        if (start < 0) return null
        val fields = line.substring(start + YtDlpArgs.PROGRESS_PREFIX.length).trim().split('/')
        if (fields.size != 5) return null
        val downloaded = number(fields[0]) ?: return null
        val total = number(fields[1]) ?: number(fields[2])
        return PartProgress(
            downloaded = downloaded,
            total = total?.takeIf { it > 0 },
            speedBps = number(fields[3]),
            etaSec = number(fields[4]),
        )
    }

    private fun number(s: String): Long? {
        val d = s.trim().toDoubleOrNull() ?: return null
        return if (d.isNaN() || d.isInfinite() || d < 0) null else d.toLong()
    }
}

/**
 * The task's progress from its parts (SDD 8.2): bytes and speeds are summed; the total is
 * known only when every part has a total or an estimate.
 */
internal fun sumProgress(parts: List<PartSpec>, latest: Map<PartRole, PartProgress>): Progress {
    var downloaded = 0L
    var total: Long? = 0L
    var speed: Long? = null
    for (spec in parts) {
        val p = latest[spec.role]
        downloaded += p?.downloaded ?: 0L
        val partTotal = p?.total ?: spec.estimatedBytes
        total = if (total == null || partTotal == null) null else total + partTotal
        p?.speedBps?.let { speed = (speed ?: 0L) + it }
    }
    total = total?.coerceAtLeast(downloaded)
    val eta = speed?.takeIf { it > 0 }?.let { s -> total?.let { (it - downloaded) / s } }
    return Progress(downloaded, total, speed, eta)
}
