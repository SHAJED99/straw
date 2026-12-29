package io.github.shajed99.straw.browser

import org.junit.Assert.*
import org.junit.Test

class BrowserSourceTest {
    @Test fun publicPagesKeepOnlyTheVideoId() {
        val expected = "https://www.youtube.com/watch?v=jNQXAC9IVRw"
        for (url in listOf("https://m.youtube.com/watch?list=foo&v=jNQXAC9IVRw",
            "https://youtu.be/jNQXAC9IVRw?t=3", "https://www.youtube.com/shorts/jNQXAC9IVRw")) {
            assertEquals(expected, BrowserSource.videoPage(url)?.url)
        }
        assertEquals("https://vimeo.com/1234", BrowserSource.videoPage("https://player.vimeo.com/video/1234")?.url)
        for (url in listOf("https://example.org/watch?v=jNQXAC9IVRw", "https://youtube.com/feed",
            "https://vimeo.com/1234/private", "https://www.youtube.com/watch?v=bad", "$expected&v=jNQXAC9IVRw")) {
            assertNull(BrowserSource.videoPage(url))
        }
    }

    @Test fun numberedHlsVariantsStayWithTheirRoot() {
        fun link(path: String) = BrowserSource.detect("https://cdn.example.org/$path")!!
        val root = link("movie/main.m3u8")
        val other = link("other/url_1/variant.m3u8")
        val variants = listOf(link("movie/url_0/a.m3u8"), link("movie/url_8/b.m3u8"))
        assertEquals(listOf(root, other), BrowserSource.choices(listOf(root, other) + variants))
        assertEquals(4, BrowserSource.choices(listOf(root, link("movie/second.m3u8")) + variants).size)
    }
    @Test fun groupsOnlyClearHlsSiblings() {
        fun source(path: String) = BrowserSource.detect("https://cdn.example.org/$path")!!
        val main = source("one/210896.m3u8")
        val tracks = listOf(source("one/audio_1.m3u8"), source("one/video_1080p.m3u8"))
        val other = source("two/video_1080p.m3u8")
        assertEquals(listOf(main, other), BrowserSource.choices(listOf(main, other) + tracks))
        val nested = listOf(source("two/audio_1.m3u8"), other)
        assertEquals(listOf(main), BrowserSource.choices(listOf(main) + nested))
        assertEquals(3, BrowserSource.choices(nested + main).size)
        assertEquals(tracks, BrowserSource.choices(tracks))
        assertEquals(4, BrowserSource.choices(listOf(main, source("one/other.m3u8")) + tracks).size)
    }

    @Test fun addressOrSearch() {
        assertEquals("https://example.org/a", BrowserSource.address(" example.org/a "))
        assertEquals("https://www.google.com/search?q=video+sample", BrowserSource.address("video sample"))
        for (value in listOf("", "http://site.org", "file:///a", "javascript:alert(1)", "localhost",
            "192.168.0.1", "https://u:p@example.org")) assertNull(BrowserSource.address(value))
    }

    @Test fun acceptsOnlyPublicWebPages() {
        assertNotNull(BrowserSource.page("https://example.org/watch/1"))
        for (unsafe in listOf("file:///a", "http://example.org", "https://127.0.0.1/a", "https://[::1]/",
            "https://abc.local", "https://localhost", "https://user@example.org", "https://a.org:1234/",
            "javascript:alert(1)", "content://a.b/video.mp4", "intent://example.org", "blob:https://example.org/x")) {
            assertNull(unsafe, BrowserSource.page(unsafe))
        }
    }

    @Test fun mediaTypesAreMatchedByPathOnly() {
        for ((ext, label) in mapOf("MP4" to "MP4", "webm" to "WebM", "m3u8" to "HLS", "mpd" to "DASH")) {
            val base = "https://cdn.example.org/sample.$ext?quality=hd"
            val item = BrowserSource.detect("$base#t=2")!!
            assertEquals(base, item.url)
            assertEquals(label, item.format)
            assertFalse(item.label.contains("quality"))
        }
        for (file in listOf("page?clip=a.mp4", "segment.m4s", "clip.mp4?Token=test",
            "master.m3u8?%73ig=secret", "video.mp4?X-Amz-Signature=secret", "page.html")) {
            assertNull(file, BrowserSource.detect("https://cdn.example.org/$file"))
        }
    }
}
