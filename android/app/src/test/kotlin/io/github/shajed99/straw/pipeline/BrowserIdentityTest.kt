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
}
