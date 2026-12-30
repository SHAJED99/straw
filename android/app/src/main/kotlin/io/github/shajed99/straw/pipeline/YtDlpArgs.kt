package io.github.shajed99.straw.pipeline

import java.io.File

/**
 * yt-dlp argument lists (SDD 8.5). Pure. Every value is its own list element: nothing goes
 * through a shell (SRS-NFR-10). The common options are added by YtDlpRunner.
 */
object YtDlpArgs {
    const val PROGRESS_PREFIX = "[straw]"

    /** Options on every call. */
    val common = listOf("--no-warnings", "--newline", "--no-mtime", "--socket-timeout", "20")

    private const val PROGRESS_TEMPLATE = "download:$PROGRESS_PREFIX " +
        "%(progress.downloaded_bytes)s/%(progress.total_bytes)s/%(progress.total_bytes_estimate)s/" +
        "%(progress.speed)s/%(progress.eta)s"

    fun info(url: String): List<String> =
        listOf("-J", "--no-playlist", "--flat-playlist", "--playlist-end", "50", url)

    fun entries(url: String, offset: Int, limit: Int): List<String> =
        listOf("-J", "--flat-playlist", "--playlist-items", "${offset + 1}-${offset + limit}", url)

    fun part(infoJson: File, part: PartSpec, outDir: File, useAria2c: Boolean, failOnMissingPieces: Boolean = false, fragments: Int = 4): List<String> {
        val args = mutableListOf(
            "--load-info-json", infoJson.absolutePath,
            "-f", part.formatId,
            "-o", File(outDir, "${part.role.stem}.%(ext)s").absolutePath,
            "--continue", "--part",
            "-N", fragments.toString(),
            "--fixup", "never",
            "--progress-template", PROGRESS_TEMPLATE,
        )
        if (failOnMissingPieces) args += "--abort-on-unavailable-fragments"
        if (useAria2c) args += listOf("--downloader", "aria2c", "--downloader-args", "aria2c:-x 4 -s 4 -k 1M")
        return args
    }

    fun extras(infoJson: File, outDir: File, subtitleLangs: List<String>): List<String> {
        val args = mutableListOf(
            "--load-info-json", infoJson.absolutePath,
            "--skip-download",
            "-o", File(outDir, "extra.%(ext)s").absolutePath,
            "--write-thumbnail",
        )
        if (subtitleLangs.isNotEmpty()) {
            args += listOf(
                "--write-subs", "--write-auto-subs",
                "--sub-langs", subtitleLangs.joinToString(","),
                "--sub-format", "srt/vtt/best",
            )
        }
        return args
    }
}
