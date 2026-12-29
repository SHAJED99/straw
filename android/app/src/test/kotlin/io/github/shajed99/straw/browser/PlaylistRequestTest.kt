package io.github.shajed99.straw.browser

import org.junit.Assert.*
import org.junit.Test

class PlaylistRequestTest {
    private val url = "https://cdn.example.org/v/master.m3u8"
    private val source = BrowserSource.detect(url)!!
    private val page = "https://video.example.org/watch/123?private=yes"
    private val headers = mapOf("referer" to page, "ORIGIN" to "https://video.example.org",
        "User-Agent" to "Mozilla/5.0 (Mobile)", "X-Other" to "private")

    @Test fun limitsContextToTheSelectedPublicPlaylist() {
        val request = PlaylistRequest.observed(source, page, headers, false)!!
        assertEquals(listOf("--referer", "https://video.example.org/", "--add-header",
            "Origin:https://video.example.org", "--user-agent", "Mozilla/5.0 (Mobile)"), request.optionsFor(url))
        assertTrue(request.optionsFor("$url?other=1").isEmpty())
        assertNull(PlaylistRequest.observed(source, page, headers, true))
        assertNull(PlaylistRequest.observed(BrowserSource.detect("https://cdn.example.org/video.mp4")!!, page, headers, false))
    }

    @Test fun dropsCredentialsAndUnrelatedOrigins() {
        for (key in listOf("cookie", "Authorization")) {
            assertNull(PlaylistRequest.observed(source, page, headers + (key to "secret"), false))
        }
        assertNull(PlaylistRequest.observed(source, "https://other.example.org",
            headers + ("User-Agent" to "Mozilla/5.0\r\nCookie: secret"), false))
        assertNull(PlaylistRequest.observed(source, page, emptyMap(), false))
    }
}

