package io.github.shajed99.straw.browser

import org.junit.Assert.*
import org.junit.Test

class BrowserSourceTest {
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
