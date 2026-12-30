package io.github.shajed99.straw.browser

import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.webkit.ProfileStore
import androidx.webkit.WebStorageCompat
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import java.util.UUID
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

/** Real WebView storage, two disposable profiles and no external traffic. */
@RunWith(AndroidJUnit4::class)
class BrowserProfileTest {
    private val runner = InstrumentationRegistry.getInstrumentation()

    private fun storage(profile: String?, expression: String, html: String = "<p>Test</p>"): String {
        val latch = CountDownLatch(1)
        var result = ""
        lateinit var view: WebView
        runner.runOnMainSync {
            view = WebView(runner.targetContext)
            if (profile != null) WebViewCompat.setProfile(view, profile)
            view.settings.domStorageEnabled = true
            view.settings.javaScriptEnabled = true
            view.webViewClient = object : WebViewClient() {
                override fun onPageFinished(web: WebView, url: String) {
                    web.evaluateJavascript(expression) { result = it; latch.countDown() }
                }
            }
            view.layout(0,0,720,900)
            view.loadDataWithBaseURL("https://fixture.example.org/", html, "text/html", "UTF-8", null)
        }
        try { assertTrue(latch.await(12, TimeUnit.SECONDS)) }
        finally { runner.runOnMainSync { view.destroy() } }
        return result
    }

    @Test fun longPressSelectsOnlyTheCoveredVideo() {
        val page = """<html><style>body{margin:0}video,div{position:fixed;top:0;width:50vw;height:70vh}</style>
            <video preload="none" style="left:0" src="/one.mp4"></video>
            <video preload="none" style="left:50vw" src="/two.webm"></video>
            <div style="left:50vw">player controls</div></html>"""
        val second = storage(null, mediaProbe(true,.75f,.4f), page)
        assertTrue(second, second.contains("two.webm"))
        assertFalse(second.contains("one.mp4"))
        val first = storage(null, mediaProbe(true,.25f,.4f), page)
        assertTrue(first, first.contains("one.mp4"))
        assertFalse(first.contains("two.webm"))
        assertTrue(storage(null, mediaProbe(true,.25f,.95f), page).contains("miss"))
    }

    /** Addresses a page keeps in its code rather than in a <video> element. */
    /**
     * The save sheet may look up the address before a redirect, never the previous video's. After
     * replaceState WebView still gives the old address, so StrawBrowser compares with where the page landed.
     */
    @Test fun theOriginalAddressCanBeStaleAfterReplaceState() {
        val latch = CountDownLatch(1)
        val main = android.os.Handler(android.os.Looper.getMainLooper())
        var pushed = ""; var replaced = ""
        lateinit var view: WebView
        runner.runOnMainSync {
            view = WebView(runner.targetContext)
            view.settings.javaScriptEnabled = true
            view.webViewClient = object : WebViewClient() {
                override fun shouldInterceptRequest(web: WebView, request: android.webkit.WebResourceRequest) =
                    android.webkit.WebResourceResponse("text/html", "utf-8", "<p>One</p>".byteInputStream())
                override fun onPageFinished(web: WebView, url: String) {
                    if (!url.endsWith("/one")) return
                    web.evaluateJavascript("history.pushState(0,'','/two')") { main.postDelayed({
                        pushed = web.url + " " + web.originalUrl
                        web.evaluateJavascript("history.replaceState(0,'','/three')") { main.postDelayed({
                            replaced = web.url + " " + web.originalUrl; latch.countDown()
                        }, 500) }
                    }, 500) }
                }
            }
            view.loadUrl("https://fixture.example.org/one")
        }
        try { assertTrue(latch.await(12, TimeUnit.SECONDS)) }
        finally { runner.runOnMainSync { view.destroy() } }
        assertEquals("https://fixture.example.org/two https://fixture.example.org/two | https://fixture.example.org/three https://fixture.example.org/two",
            "$pushed | $replaced")
    }

    @Test fun pageSearchFindsPlayersAndHiddenFiles() {
        val page = """<html><head><meta property="og:video" content="https://cdn.example.org/share.mp4">
            <meta name="twitter:player" content="https://player.example.org/card/1">
            <script type="application/ld+json">{"@graph":[{"@type":"VideoObject","contentUrl":"/files/ld.mp4","embedUrl":"https://player.example.org/embed/2"}]}</script>
            <script type="application/ld+json">{broken</script></head><body>
            <script>var c={"src":"https:\/\/cdn.example.org\/live\/main.m3u8?a=1\u0026b=2","key":"https:\/\/cdn.example.org\/x.mp4?token=1"}</script>
            <iframe width="640" height="360" src="https://www.youtube.com/embed/jNQXAC9IVRw"></iframe>
            <iframe width="640" height="360" src="https://redirector.gvt1.com/player/ad"></iframe>
            <iframe width="1" height="1" allowfullscreen src="https://player.example.org/pixel"></iframe>
            <div data-setup="{&quot;poster&quot;:&quot;https://cdn.example.org/p.jpg&quot;,&quot;src&quot;:&quot;https://cdn.example.org/data.webm&quot;}"></div>
            <p>https://cdn.example.org/image.mp4.jpg</p></body></html>"""
        val found = PageSearch.read(storage(null, PageSearch.SCRIPT, page)).map { it.url }
        assertEquals(setOf("https://cdn.example.org/share.mp4", "https://fixture.example.org/files/ld.mp4",
            "https://cdn.example.org/live/main.m3u8?a=1&b=2", "https://cdn.example.org/data.webm", "https://player.example.org/card/1",
            "https://player.example.org/embed/2", "https://www.youtube.com/watch?v=jNQXAC9IVRw"), found.toSet())
        assertTrue(PageSearch.read(storage(null, PageSearch.SCRIPT)).isEmpty())
        for (bad in listOf(null, "null", "{}", "[]", "x")) assertTrue(PageSearch.read(bad).isEmpty())
    }

    @Test fun privateStorageIsSeparateAndCanBeCleared() {
        assumeTrue(WebViewFeature.isFeatureSupported(WebViewFeature.MULTI_PROFILE))
        assumeTrue(WebViewFeature.isFeatureSupported(WebViewFeature.DELETE_BROWSING_DATA))
        val normal = "test-normal-" + UUID.randomUUID()
        val secret = "test-private-" + UUID.randomUUID()
        val read = "localStorage.getItem('sample')"
        try {
            assertEquals("1", storage(normal, "localStorage.setItem('sample', '1'); localStorage.length"))
            assertEquals("null", storage(secret, read))
            assertEquals("1", storage(secret, "localStorage.setItem('sample', '2'); localStorage.length"))
            val done = CountDownLatch(1)
            runner.runOnMainSync {
                val store = ProfileStore.getInstance().getOrCreateProfile(secret).webStorage
                WebStorageCompat.deleteBrowsingData(store) { done.countDown() }
            }
            assertTrue(done.await(12, TimeUnit.SECONDS))
            assertEquals("null", storage(secret, read))
            assertEquals("\"1\"", storage(normal, read))
        } finally {
            runner.runOnMainSync {
                for (name in listOf(normal, secret)) runCatching { ProfileStore.getInstance().deleteProfile(name) }
            }
        }
    }
}
