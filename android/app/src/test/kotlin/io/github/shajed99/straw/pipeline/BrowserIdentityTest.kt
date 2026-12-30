package io.github.shajed99.straw.pipeline

import io.github.shajed99.straw.errors.ErrorCode
import io.github.shajed99.straw.errors.StrawError
import org.junit.Assert.*
import org.junit.Test

class BrowserIdentityTest {
    @Test fun checksPageExtractorAndIdEvenWithoutDuration() {
        val url = "https://www.youtube.com/watch?v=jNQXAC9IVRw"
        val result = YtInfo(id = "jNQXAC9IVRw", webpageUrl = url, extractorKey = "Youtube", duration = 19.0)
        BrowserIdentity.verify(url, 19, result)
        for (bad in listOf(result.copy(id = "other"),result.copy(extractorKey = "Generic"),
            result.copy(webpageUrl = "https://vimeo.com/1234"))) {
            assertThrows(StrawError::class.java) { BrowserIdentity.verify(url, null, bad) }
        }
    }
    private val master = "https://cdn.example.org/movie/master.m3u8"
    private val variant = "https://cdn.example.org/movie/video_1080p.m3u8"
    private val stream = YtFormat("1", protocol = "m3u8_native", url = variant, manifestUrl = master)
    private val movie = YtInfo(webpageUrl = master, extractorKey = "Generic", duration = 3577.4, formats = listOf(stream))

    private fun mismatch(info: YtInfo, duration: Long? = 3577) {
        val error = assertThrows(StrawError::class.java) { BrowserIdentity.verify(master, duration, info) }
        assertEquals(ErrorCode.E12, error.code)
    }

    @Test fun playerLengthGivesDashSizesOnlyWhenTheManifestHasNone() {
        val dash = YtInfo(extractorKey = "Generic", formats = listOf(
            YtFormat("v", "mp4", vcodec = "avc1.64001e", acodec = "none", height = 180, tbr = 800.0),
            YtFormat("a", "m4a", vcodec = "none", acodec = "mp4a.40.2", tbr = 80.0)))
        assertNull(FormatResolver.videoOptions(dash, true).single().estimatedBytes)
        assertEquals(1_100_000L, FormatResolver.videoOptions(dash.withDuration(10), true).single().estimatedBytes)
        assertEquals(12.5, dash.copy(duration = 12.5).withDuration(10).duration!!, 0.0)
        assertNull(dash.withDuration(null).duration)
    }

    @Test fun rejectsShortClipAndUnrelatedExtractor() {
        mismatch(movie.copy(title = "Remedy", duration = 13.0))
        mismatch(movie.copy(webpageUrl = "https://example.com/redirect"), null)
        mismatch(movie.copy(extractorKey = "Youtube"), null)
        mismatch(movie.copy(formats = listOf(stream.copy(manifestUrl = null, protocol = "https"))), null)
    }

    @Test fun rejectsMixedOrChangedPlaylists() {
        mismatch(movie.copy(formats = listOf(stream, stream.copy(manifestUrl = "https://cdn.example.org/ad.m3u8"))))
        mismatch(movie.copy(type = "playlist"))
    }

    @Test fun acceptsMatchingVideoAndAudioVariantsAndRounding() {
        val audio = stream.copy(formatId = "audio", vcodec = "none", url = "https://cdn.example.org/movie/audio_1.m3u8")
        BrowserIdentity.verify(master, 3577, movie.copy(formats = listOf(stream, audio)))
        BrowserIdentity.verify(master, 3577, movie.copy(duration = null))
        val file = "https://cdn.example.org/sample.mp4"
        BrowserIdentity.verify(file, 5, movie.copy(webpageUrl = file, duration = 5.1,
            formats = listOf(YtFormat("1", protocol = "https", url = file))))
    }

    @Test fun aRedirectedFileMustBeTheRedirectsTarget() {
        val chosen = "https://archive.example.org/download/a/film.mp4"
        val final = "https://ia800.example.org/1/film.mp4"
        val info = YtInfo(webpageUrl = final, originalUrl = chosen, extractorKey = "Generic",
            formats = listOf(YtFormat("1", protocol = "https", url = final)))
        BrowserIdentity.verify(chosen, null, info)
        for (bad in listOf(info.copy(originalUrl = null), info.copy(originalUrl = "https://example.org/other.mp4"),
            info.copy(webpageUrl = "http://ia800.example.org/1/film.mp4"),
            info.copy(formats = listOf(YtFormat("1", protocol = "https", url = "https://ads.example.org/ad.mp4"))))) {
            assertThrows(StrawError::class.java) { BrowserIdentity.verify(chosen, null, bad) }
        }
    }

    @Test fun aPageMayUseAnyExtractorAndAListOnlyWhenChoosing() {
        val page = "https://news.example.org/story/1"
        val info = YtInfo(id = "x", webpageUrl = "https://player.example.com/x", extractorKey = "JWPlatform", duration = 60.0)
        BrowserIdentity.verify(page, null, info)
        BrowserIdentity.verify(page, 60, info)
        assertThrows(StrawError::class.java) { BrowserIdentity.verify(page, 600, info) }
        val list = info.copy(type = "playlist")
        BrowserIdentity.verify(page, null, list, listAllowed = true)
        assertThrows(StrawError::class.java) { BrowserIdentity.verify(page, null, list) }
        assertThrows(StrawError::class.java) { BrowserIdentity.verify("http://192.168.0.1/a", null, info) }
        // A chosen file never becomes a list.
        assertThrows(StrawError::class.java) { BrowserIdentity.verify(master, null, list, listAllowed = true) }
    }

    @Test fun anAdvertsLengthDoesNotRejectTheRightVideo() {
        val url = "https://www.youtube.com/watch?v=jNQXAC9IVRw"
        BrowserIdentity.verify(url, 5, YtInfo(id = "jNQXAC9IVRw", webpageUrl = url, extractorKey = "Youtube", duration = 19.0))
    }

    @get:org.junit.Rule val tmp = org.junit.rules.TemporaryFolder()

    @Test fun aDelayedPageDownloadMustStillBeTheSameVideo() {
        val page = "https://news.example.org/"
        fun clip(name: String) = YtInfo(id = "news", extractorKey = "Generic",
            formats = listOf(YtFormat("1", url = "https://cdn.example.org/$name.mp4?t=${name.length}")))
        val dir = tmp.newFolder()
        BrowserIdentity.sameVideo(page, clip("a"), dir)
        BrowserIdentity.sameVideo(page, clip("a"), dir)
        assertEquals(ErrorCode.E12, assertThrows(StrawError::class.java) { BrowserIdentity.sameVideo(page, clip("b"), dir) }.code)
        assertThrows(StrawError::class.java) { val old = tmp.newFolder(); BrowserIdentity.adopt(page, clip("a"), old); BrowserIdentity.sameVideo(page, clip("b"), old) }
        // A new choice by the user replaces the old one and its parts.
        val part = java.io.File(dir, "video.mp4.part").apply { writeText("a") }
        BrowserIdentity.remember(page, clip("a"), dir)
        assertTrue(part.exists())
        BrowserIdentity.remember(page, clip("b"), dir)
        assertFalse(part.exists())
        BrowserIdentity.sameVideo(page, clip("b"), dir)
    }

    @Test fun aFailedDownloadContinuesOnlyWithTheSameVideo() {
        val page = "https://news.example.org/"
        val dir = java.io.File(tmp.newFolder(), "7")
        assertFalse("unknown parts", BrowserIdentity.sameParts(page, "News:1:", dir))
        BrowserIdentity.remember(page, "News:1:", dir)
        assertEquals(listOf("source.id"), dir.list()!!.toList())
        assertTrue(BrowserIdentity.sameParts(page, "News:1:", dir))
        assertFalse(BrowserIdentity.sameParts(page, "News:2:", dir))
        assertTrue("the task checks it", BrowserIdentity.sameParts(page, null, dir))
        // The confirmed identity is known before the first run, so a page that moved on is refused.
        val now = YtInfo(id = "2", extractorKey = "News")
        assertEquals(ErrorCode.E12, assertThrows(StrawError::class.java) { BrowserIdentity.sameVideo(page, now, dir) }.code)
        // The address of a file names the video by itself.
        assertTrue(BrowserIdentity.sameParts("https://cdn.example.org/a.mp4", "Generic:a:a.mp4", tmp.newFolder()))
    }

    @Test fun partsOfAnUnknownVideoAreNotContinued() {
        val page = "https://news.example.org/"
        val dir = tmp.newFolder()
        val part = java.io.File(dir, "video.mp4.part").apply { writeText("a") }
        val info = YtInfo(id = "1", extractorKey = "News")
        // The expired info still says which video it was.
        BrowserIdentity.adopt(page, info, dir)
        BrowserIdentity.adopt(page, null, dir)
        BrowserIdentity.sameVideo(page, info, dir)
        assertTrue(part.exists())
        java.io.File(dir, "source.id").delete()
        BrowserIdentity.adopt(page, null, dir)
        assertFalse(part.exists())
        // The address of a file names the video by itself.
        part.writeText("a")
        BrowserIdentity.adopt("https://cdn.example.org/a.mp4", null, dir)
        assertTrue(part.exists())
    }

    @Test fun streamsWithACommonNameDifferByTitle() {
        fun stream(title: String, path: String) = BrowserIdentity.of(YtInfo(id = "latest", title = title, extractorKey = "Generic",
            formats = listOf(YtFormat("1", manifestUrl = "https://cdn.example.org/$path"))))
        assertNotEquals(stream("A", "a/master.m3u8"), stream("B", "b/master.m3u8"))
        assertEquals(stream("A", "key1/master.m3u8?t=1"), stream("A", "key2/master.m3u8?t=2"))
        assertEquals(stream("A (1)", "a/story-a.m3u8"), stream("A (2)", "a/story-a.m3u8"))
    }

    @Test fun aPageAddressMayEndLikeAFile() {
        val page = "https://commons.example.org/wiki/File:Clip.webm"
        val info = YtInfo(id = "Clip", webpageUrl = page, extractorKey = "Wiki",
            formats = listOf(YtFormat("1", url = "https://upload.example.org/Clip.webm")))
        BrowserIdentity.verify(page, null, info)
        for (bad in listOf(info.copy(extractorKey = "Generic"), info.copy(extractorKey = "HTML5MediaEmbed"), info.copy(formats = emptyList()),
            info.copy(webpageUrl = "https://commons.example.org/wiki/Other")))
            assertThrows(StrawError::class.java) { BrowserIdentity.verify(page, null, bad) }
    }

    @Test fun oneAddressWithoutAListOfFormatsCounts() {
        val podcast = """{"id":"7","title":"Talk","extractor_key":"AudioBoom","url":"https://e.org/7.mp3","ext":"mp3",
            "acodec":"mp3","vcodec":"none","format_id":"0","protocol":"https","duration":60}"""
        val info = YtInfo.parse(podcast)
        assertEquals("0", info.formats.single().formatId)
        assertTrue(FormatResolver.videoOptions(info, true).isEmpty())
        assertEquals(2, FormatResolver.audioOptions(info).size)
        assertTrue(YtInfo.parse("""{"_type":"playlist","url":"https://e.org/a","format_id":"0","entries":[]}""").formats.isEmpty())
        assertTrue(YtInfo.parse("""{"id":"7"}""").formats.isEmpty())
        // The generic reader's guesses: a player page, and data of an unknown kind.
        for (ext in listOf("php", "html", "unknown_video", ""))
            assertTrue(ext, YtInfo.parse("""{"id":"7","url":"https://e.org/a","ext":"$ext","format_id":"0"}""").formats.isEmpty())
    }
}
