package io.github.shajed99.straw.pipeline

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class PartDownloaderFilesTest {
    @get:Rule val tmp = TemporaryFolder()

    private fun File.put(name: String, bytes: Int = 10) = File(this, name).apply { writeBytes(ByteArray(bytes)) }

    @Test fun partialFilesAreNotFinished() {
        val dir = tmp.newFolder()
        dir.put("v.mp4.part"); dir.put("v.mp4.part-Frag3"); dir.put("a.m4a.ytdl"); dir.put("s.mp4.aria2")
        assertNull(PartDownloader.finishedFile(dir, "v"))
        assertNull(PartDownloader.finishedFile(dir, "a"))
        val done = dir.put("v.mp4")
        assertEquals(done, PartDownloader.finishedFile(dir, "v"))
        assertNull(PartDownloader.finishedFile(dir, "s"))
    }

    @Test fun bytesOfAnotherFormatAreNotContinued() {
        val dir = tmp.newFolder()
        fun spec(id: String) = PartSpec(PartRole.VIDEO, id, "mp4", null)
        PartDownloader.dropOtherFormats(dir, listOf(spec("137")))
        val partial = dir.put("v.mp4.part"); val audio = dir.put("a.m4a.part")
        PartDownloader.dropOtherFormats(dir, listOf(spec("137")))
        assertEquals(true, partial.exists())
        PartDownloader.dropOtherFormats(dir, listOf(spec("299")))
        assertEquals(false, partial.exists())
        assertEquals(true, audio.exists())
        assertNull(PartDownloader.finishedFile(dir, "v"))
    }

    /** After an update from 0.1.4, which did not write down the format. */
    @Test fun bytesOfAnUnknownFormatAreNotContinued() {
        val dir = tmp.newFolder()
        val old = listOf(dir.put("v.mp4.part"), dir.put("v.mp4.ytdl"), dir.put("a.m4a"), dir.put("conv.m4a"))
        val kept = listOf(dir.put("extra.jpg"), dir.put("extra.done"))
        val parts = listOf(PartSpec(PartRole.VIDEO, "137", "mp4", null), PartSpec(PartRole.AUDIO, "140", "m4a", null))
        PartDownloader.dropOtherFormats(dir, parts)
        assertEquals(true to false, kept.all { it.exists() } to old.any { it.exists() })
        val fresh = dir.put("v.mp4.part")
        PartDownloader.dropOtherFormats(dir, parts)
        assertEquals("only once", true, fresh.exists())
    }

    @Test fun aSwitchFromOneFileToTwoStreamsDropsTheFile() {
        val dir = tmp.newFolder()
        PartDownloader.dropOtherFormats(dir, listOf(PartSpec(PartRole.SINGLE, "22", "mp4", null)))
        val old = dir.put("s.mp4.part"); val conv = dir.put("conv.m4a"); val sub = dir.put("sub.en.srt")
        PartDownloader.dropOtherFormats(dir, listOf(PartSpec(PartRole.VIDEO, "137", "mp4", null), PartSpec(PartRole.AUDIO, "140", "m4a", null)))
        assertEquals(listOf(false, false, true), listOf(old, conv, sub).map { it.exists() })
    }

    @Test fun extrasAreFound() {
        val dir = tmp.newFolder()
        dir.put("v.webm")
        val thumb = dir.put("extra.webp")
        dir.put("extra.en.vtt"); val enSrt = dir.put("extra.en.srt"); val bn = dir.put("extra.bn.vtt")
        dir.put("extra.de.vtt", 0)
        assertEquals(thumb, PartDownloader.thumbnailIn(dir))
        assertEquals(mapOf("en" to enSrt, "bn" to bn), PartDownloader.subtitlesIn(dir))
    }

    @Test fun onlyMediaCountsAsBytes() {
        val dir = tmp.newFolder()
        assertEquals(false, PartDownloader.hasBytes(File(dir, "missing")))
        dir.put("format.s"); dir.put("extra.jpg"); dir.put("refused"); dir.put("source.id"); dir.put("s.mp4.ytdl"); dir.put("s.mp4.part", 0)
        assertEquals(false, PartDownloader.hasBytes(dir))
        dir.put("a.m4a.part")
        assertEquals(true, PartDownloader.hasBytes(dir))
    }
}
