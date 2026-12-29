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
        PartDownloader.dropOtherFormat(dir, spec("137"))
        val partial = dir.put("v.mp4.part"); val audio = dir.put("a.m4a.part")
        PartDownloader.dropOtherFormat(dir, spec("137"))
        assertEquals(true, partial.exists())
        PartDownloader.dropOtherFormat(dir, spec("299"))
        assertEquals(false, partial.exists())
        assertEquals(true, audio.exists())
        assertNull(PartDownloader.finishedFile(dir, "v"))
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
}
