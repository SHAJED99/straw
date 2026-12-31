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
    @Test fun theCountLeavesOutQualitiesOfOneVideo() {
        fun count(vararg paths: String) =
            BrowserSource.count(paths.map { BrowserSource.detect("https://cdn.example.org/$it")!! })
        val name = "Die_Temperaturkurve_(ZDF)_720p_HD_50FPS.webm"
        assertEquals(1, count("a/$name", "transcoded/a/$name/$name.240p.vp9.webm", "transcoded/a/$name/$name.1080p.vp9.webm",
            "transcoded/a/$name/$name.480p.webm"))
        assertEquals(1, count("v/flower.webm", "v/flower.mp4", "v/flower-1280x720.mp4"))
        assertEquals(1, count("v/12/1080p/video.mp4", "v/12/480p/video.mp4"))
        assertEquals(2, count("v/12/720p.mp4", "v/12/360p.mp4", "v/13/720p.mp4"))
        assertEquals(2, count("v/12/video.mp4", "v/13/video.mp4"))
        assertEquals(3, count("v/lesson-1.mp4", "v/lesson-2.mp4", "v/lesson-10.mp4"))
        assertEquals(1, count("v/12/video.mp4", "v/12/720p/video.mp4", "v/hd/12/video.webm"))
        assertEquals(1, count("v/clip-en.mp4", "v/clip-720p-en.mp4", "v/clip_480p_en.webm"))
        assertEquals(2, count("lesson-1/compressed_video.mp4", "lesson-2/compressed_video.mp4"))
        assertEquals(2, count("get/video.mp4?id=1", "get/video.mp4?id=2", "get/video.mp4?id=2&start=5"))
        assertEquals(2, BrowserSource.count(listOf("a", "b").map { BrowserSource.detect("https://$it.example.org/video.mp4")!! }))
        assertEquals(2, count("v/2160.mp4", "v/2161.mp4"))
        assertEquals(2, count("a/one.m3u8", "b/two.m3u8"))
        assertEquals(0, count())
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
        assertEquals("https://site.org/a", BrowserSource.address("http://site.org:80/a"))
        assertEquals("https://site.org:443/a", BrowserSource.address("site.org:443/a"))
        for (search in listOf("site:youtube.com cats", "define:word", "3.5", "12"))
            assertTrue(search, BrowserSource.address(search)!!.startsWith("https://www.google.com/search?q="))
        for (value in listOf("", "http://192.168.0.1/", "ftp://site.org", "file:///a", "javascript:alert(1)", "localhost",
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

    @Test fun acceptsAddressesBrowsersAccept() {
        assertEquals("https://e.org/css?f=A%7CB", BrowserSource.page("https://e.org/css?f=A|B").toString())
        assertEquals("my_shop.example.com", BrowserSource.page("https://my_shop.example.com/v.mp4")?.host)
        for (ok in listOf("https://e.org/a?q={x}", "https://e.org/50%", "https://e.org/[a]?x[]=1", "https://e.org/#a#b"))
            assertNotNull(ok, BrowserSource.page(ok))
        for (unsafe in listOf("https://u:p@my_shop.example.com/", "https://my_shop.example.com:8443/", "https://my_host/",
            "https://a.org\\@b.org/", "https://my_nas.local/"))
            assertNull(unsafe, BrowserSource.page(unsafe))
        val piped = BrowserSource.detect("https://cdn_1.example.org/m.m3u8?a=1|2")!!
        assertEquals(listOf(piped), BrowserSource.choices(listOf(piped)))
        assertTrue(io.github.shajed99.straw.bridge.isWebUrl("http://my_shop.example.com/a|b"))
        assertFalse(io.github.shajed99.straw.bridge.isWebUrl("https://u:p@example.com/"))
    }

    @Test fun noticesWhenATabMovesToAnotherVideo() {
        val base = "https://e.org/watch?v=1"
        val app = "https://site.example.org/app"
        for (hash in listOf("#/watch/2", "#!/watch/2", "#/watch/1?v=2", "")) assertFalse(hash, BrowserSource.sameVideoPage("$app#/watch/1", app + hash))
        assertTrue(BrowserSource.sameVideoPage("$app#/watch/1", "$app#/watch/1?t=20"))
        assertTrue(BrowserSource.sameVideoPage(base, "$base&t=90#c"))
        for (other in listOf("https://e.org/watch?v=2", "https://e.org/watch?v=1&season=2", "https://e.org/watch?v=1&part=2", "https://e.org/watch?v=1&episode=2", "https://e.org/clip/9?v=1", "https://f.org/watch?v=1"))
            assertFalse(other, BrowserSource.sameVideoPage(base, other))
    }

    @Test fun aRouteBelongsToTheAddressButAPlaceInThePageDoesNot() {
        val app = "https://site.example.org/app"
        for ((a, b) in listOf("" to "#top", "#a" to "#b", "#/watch?route=a" to "#/watch?route=a")) assertTrue("$a $b", BrowserSource.sameAddress(app + a, app + b))
        for ((a, b) in listOf("" to "?q=1", "#/watch?route=a" to "#/watch?route=b", "#!a" to "#!b", "#/a" to "")) assertFalse("$a $b", BrowserSource.sameAddress(app + a, app + b))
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

    @Test fun pagesForTheEngineCarryNoKeysOrSections() {
        assertEquals("https://e.org/a?id=1", BrowserSource.lookupPage("https://e.org/a?id=1#part"))
        assertEquals("https://e.org/#/watch/1", BrowserSource.lookupPage("https://e.org/#/watch/1"))
        assertEquals("https://www.youtube.com/watch?v=jNQXAC9IVRw", BrowserSource.lookupPage("https://m.youtube.com/watch?v=jNQXAC9IVRw&t=3"))
        for (bad in listOf(null, "about:blank", "http://e.org/a", "https://192.168.0.1/", "https://e.org/a?token=1",
            "https://e.org/app#/watch/1?token=abc", "https://e.org/#!/watch?v=1&%74oken=abc",
            "https://e.org/app#!access_token=abc&video=1", "https://e.org/app#/watch/token=abc"))
            assertNull(BrowserSource.lookupPage(bad))
    }

    @Test fun hidesPiecesOfOneStreamAndTellsSameNamesApart() {
        fun link(path: String) = BrowserSource.detect("https://hls.example.org/$path")!!
        val main = link("1/manifest.m3u8")
        assertEquals(listOf(main), BrowserSource.choices(listOf(main, link("1/index-f1-v1.m3u8"), link("1/index-f8-a1.m3u8"))))
        val labels = BrowserSource.labels(listOf(main, link("2/manifest.m3u8"), link("2/other.m3u8")))
        assertEquals(3, labels.distinct().size)
        assertTrue(labels[0].endsWith("in 1") && labels[1].endsWith("in 2"))
        assertFalse("in 2" in labels[2])
    }

    @Test fun filesWithoutARealNameGetThePagesTitle() {
        for (name in listOf("master", "index", "360p", "manifest_2", "BV3YZtogl89mg9VcNBhhnHm02Y34zI1nlMuMQfAbl3dM",
            "31c9291ab41fac05471db4e73aa11717", "02-fallback-205ee8e097b99d0525eab0a0dd9b7bb0-1200k"))
            assertEquals(name, "Sea and sky", BrowserSource.fileName(name, " Sea and sky "))
        for (name in listOf("flower", "mov_bbb", "big_buck_bunny_720p_surround", "Office Christmas Party Review 2016"))
            assertEquals(name, BrowserSource.fileName(name, "Sea and sky"))
        assertEquals("Sea and sky", BrowserSource.fileName("FlIG3TvQCBQ", "Sea and sky"))
        for (name in listOf("MyShow-S01E02", "ShowS01E02", "Episode1234", "Trailer2024", "GOPR0042",
            "Part2TheEnd", "Sony4KDemo", "MySong2HD", "Day3InRome"))
            assertEquals(name, BrowserSource.fileName(name, "Sea and sky"))
        assertEquals("GoPro4KHD", BrowserSource.fileName("GoPro4KHD", "Sea and sky"))
        assertEquals("master", BrowserSource.fileName("master", ""))
        assertEquals("master", BrowserSource.fileName("master", "https://e.org/master.m3u8"))
    }

    @Test fun playlistAndLivePlayersAreNotVideoIds() {
        for (url in listOf("https://www.youtube.com/embed/videoseries?list=PL1", "https://www.youtube.com/embed/live_stream?channel=UC1")) {
            assertNull(BrowserSource.videoPage(url))
            assertEquals(url, BrowserSource.player(url)?.url)
        }
    }
}
