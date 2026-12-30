package io.github.shajed99.straw.errors

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException
import java.net.UnknownHostException

/** SDD 8.6 table, with stderr samples. Add real samples here as they are seen. */
class ErrorMapperTest {
    private fun code(stderr: String) = ErrorMapper.fromEngine(stderr).code

    @Test fun samplesMapToTheirCodes() {
        val ffmpegNoise = "WARNING: ffmpeg-location /data/app/lib/libffmpeg.so does not exist! Continuing without ffmpeg.\n" +
            "WARNING: ffmpeg not found. The downloaded format may not be the best available.\n"
        mapOf(
            "ERROR: [youtube] BaW_jenozKc: This video is unavailable" to ErrorCode.E07,
            "ERROR: [generic] This video is DRM protected" to ErrorCode.E03,
            "ERROR: [vimeo] 76979871: The web client only works when logged-in." to ErrorCode.E02,
            "ERROR: [generic] Unable to download https://example.org/drm/test.mpd: HTTP Error 401: Unauthorized" to ErrorCode.E02,
            "ERROR: [youtube] x: This live event will begin in 3 hours." to ErrorCode.E11,
            "ERROR: [youtube] x: Sign in to confirm your age. This video may be inappropriate for some users." to ErrorCode.E08,
            "ERROR: [youtube] x: Private video. Sign in if you've been granted access to this video" to ErrorCode.E02,
            "ERROR: [youtube] x: The uploader has not made this video available in your country" to ErrorCode.E04,
            "ERROR: [youtube] x: Video unavailable. This video is not available in your country" to ErrorCode.E04,
            "ERROR: [youtube] x: Sign in to confirm you're not a bot. HTTP Error 429: Too Many Requests" to ErrorCode.E09,
            "ERROR: [youtube] x: Sign in to confirm you’re not a bot. This helps protect our community." to ErrorCode.E09,
            "ERROR: unable to write data: [Errno 28] No space left on device" to ErrorCode.E06,
            "ERROR: [youtube] x: Unable to download webpage: <urlopen error [Errno 7] No address associated with hostname>" to ErrorCode.E05,
            "ERROR: [vimeo] 1: Unable to download webpage: HTTP Error 404: Not Found" to ErrorCode.E07,
            "ERROR: Unsupported URL: https://example.com/page" to ErrorCode.E01,
            "ERROR: unable to download video data: 3911 bytes read" to ErrorCode.E05,
            "ERROR: unable to download video data: 3911 bytes read, 519353 more expected" to ErrorCode.E05,
            "ERROR: unable to download video data: [SSL] record layer failure (_ssl.c:2580)" to ErrorCode.E05,
            "ERROR: unable to download video data: ('Connection aborted.', RemoteDisconnected('Remote end closed connection without response'))" to ErrorCode.E05,
            "ERROR: \r[download] Got error: Downloaded 44000 bytes, expected 7041968 bytes. Giving up after 10 retries" to ErrorCode.E05,
            "ERROR: content too short (expected 100 bytes and served 40)" to ErrorCode.E05,
            // A refusal is not a dropped connection: it needs a newer engine, not a retry.
            "ERROR: unable to download video data: HTTP Error 403: Forbidden" to ErrorCode.E99,
            "ERROR: something new" to ErrorCode.E99,
        ).forEach { (stderr, expected) -> assertEquals(stderr, expected, code(ffmpegNoise + stderr)) }
    }

    @Test fun ffmpegWarningsAloneDoNotMatch() {
        // "does not exist" in the warning must not turn into E07.
        assertEquals(ErrorCode.E99, code("WARNING: ffmpeg-location x does not exist!\nERROR: boom"))
    }

    @Test fun messageIsTheLastErrorLineAndRawIsKept() {
        val e = ErrorMapper.fromEngine("[info] x\nERROR: first\nERROR: second\n")
        assertEquals("ERROR: second", e.message)
        assertTrue(e.raw!!.contains("[info] x"))
    }

    @Test fun throwables() {
        assertEquals(ErrorCode.E05, ErrorMapper.fromThrowable(IOException("x", UnknownHostException("h"))).code)
        assertEquals(ErrorCode.E06, ErrorMapper.fromThrowable(IOException("write failed: ENOSPC (No space left on device)")).code)
        assertEquals(ErrorCode.E99, ErrorMapper.fromThrowable(IllegalStateException("x")).code)
        val own = StrawError(ErrorCode.E10, "media")
        assertEquals(own, ErrorMapper.fromThrowable(own))
    }

    @Test fun onlyAServersNoIsARefusal() {
        fun refused(raw: String) = ErrorMapper.isRefusal(ErrorMapper.fromEngine(raw))
        for (n in listOf(403, 404, 410)) assertTrue(refused("ERROR: unable to download video data: HTTP Error $n: x"))
        for (raw in listOf("ERROR: HTTP Error 429: Too Many Requests", "ERROR: HTTP Error 503: x", "ERROR: boom",
            "ERROR: HTTP Error 4031", "ERROR: [x] This video is DRM protected. HTTP Error 403"))
            assertFalse(raw, refused(raw))
    }
}
