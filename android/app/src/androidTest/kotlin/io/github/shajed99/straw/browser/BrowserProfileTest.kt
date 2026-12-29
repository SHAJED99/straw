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
