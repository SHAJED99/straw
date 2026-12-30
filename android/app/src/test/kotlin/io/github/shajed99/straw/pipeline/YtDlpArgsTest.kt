package io.github.shajed99.straw.pipeline

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** SDD 8.5 argument table. */
class YtDlpArgsTest {
    private val json = File("/w/info.json")
    private val dir = File("/w/tasks/7")

    @Test fun info() = assertEquals(
        listOf("-J", "--no-playlist", "--flat-playlist", "--playlist-end", "50", "https://x/y"),
        YtDlpArgs.info("https://x/y"),
    )

    @Test fun entriesAreOneBased() = assertEquals(
        listOf("-J", "--flat-playlist", "--playlist-items", "51-100", "u"),
        YtDlpArgs.entries("u", 50, 50),
    )

    @Test fun partNamesByRoleAndNeverFixes() {
        val args = YtDlpArgs.part(json, PartSpec(PartRole.VIDEO, "137", "mp4", null), dir, useAria2c = false)
        assertEquals(json.absolutePath, args[args.indexOf("--load-info-json") + 1])
        assertEquals("137", args[args.indexOf("-f") + 1])
        assertEquals(File(dir, "v.%(ext)s").absolutePath, args[args.indexOf("-o") + 1])
        assertEquals("never", args[args.indexOf("--fixup") + 1])
        assertEquals("4", args[args.indexOf("-N") + 1])
        assertTrue(args[args.indexOf("--progress-template") + 1].startsWith("download:[straw] %(progress.downloaded_bytes)s/"))
        assertFalse("--downloader" in args)
        val aria = YtDlpArgs.part(json, PartSpec(PartRole.SINGLE, "mp4", "mp4", null), dir, useAria2c = true)
        assertEquals(File(dir, "s.%(ext)s").absolutePath, aria[aria.indexOf("-o") + 1])
        assertEquals("aria2c:-x 4 -s 4 -k 1M", aria[aria.indexOf("--downloader-args") + 1])
        assertFalse("--abort-on-unavailable-fragments" in aria)
        assertTrue("--abort-on-unavailable-fragments" in YtDlpArgs.part(json, PartSpec(PartRole.SINGLE, "h", "mp4", null), dir, false, true))
    }

    @Test fun extrasWithAndWithoutSubtitles() {
        val plain = YtDlpArgs.extras(json, dir, emptyList())
        assertTrue("--write-thumbnail" in plain && "--skip-download" in plain)
        assertFalse("--write-subs" in plain)
        val subs = YtDlpArgs.extras(json, dir, listOf("en", "bn"))
        assertEquals("en,bn", subs[subs.indexOf("--sub-langs") + 1])
        assertEquals("srt/vtt/best", subs[subs.indexOf("--sub-format") + 1])
        assertFalse(subs.any { it.startsWith("--convert") })
    }
}
