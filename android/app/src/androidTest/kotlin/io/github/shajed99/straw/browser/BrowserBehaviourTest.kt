package io.github.shajed99.straw.browser

import android.app.Dialog
import android.content.Intent
import android.graphics.Point
import android.os.SystemClock
import android.view.View
import android.view.ViewGroup
import android.webkit.WebResourceResponse
import android.webkit.WebView
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.BySelector
import androidx.test.uiautomator.Direction
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.UiObject2
import androidx.test.uiautomator.Until
import io.flutter.plugin.common.BinaryMessenger
import io.flutter.plugin.common.MethodCall
import io.flutter.plugin.common.MethodChannel
import io.flutter.plugin.common.StandardMethodCodec
import io.github.shajed99.straw.debug.BrowserTestActivity
import java.nio.ByteBuffer
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.regex.Pattern
import org.json.JSONArray
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * What the browser must keep doing whatever its screens look like (docs/BROWSER-DESIGN.md, "Behaviour
 * that must survive"). Pages come from [pages], never from the network. Buttons are found by the words
 * a screen reader says.
 */
@RunWith(AndroidJUnit4::class)
class BrowserBehaviourTest {
    private val runner = InstrumentationRegistry.getInstrumentation()
    private val device = UiDevice.getInstance(runner)
    private lateinit var activity: BrowserTestActivity
    private lateinit var browser: StrawBrowser
    private val results = CopyOnWriteArrayList<Any?>()
    private val requests = CopyOnWriteArrayList<String>()
    private val pages = java.util.concurrent.ConcurrentHashMap<String, String>()
    private val lookups = CopyOnWriteArrayList<Map<*, *>>()
    private val cancelled = java.util.concurrent.atomic.AtomicInteger()
    @Volatile private var answer: (Map<*, *>) -> Any? = { formats() }
    /** Answers the last lookup that got none. */
    @Volatile private var late: ((Any?) -> Unit)? = null

    private val site = "https://site.example.org"
    private fun formats(title: String = "Harbour ferries") = mapOf("title" to title, "duration" to 61, "videoCount" to 2,
        "labels" to listOf("1080p", "720p", "M4A"), "videoFolder" to "Movies/Straw", "audioFolder" to "Music/Straw",
        "subtitles" to emptyList<Any>(), "selected" to emptyList<String>())

    /** Stands in for the Flutter side of the browser channel. */
    private val flutter = object : BinaryMessenger {
        override fun send(channel: String, message: ByteBuffer?) = send(channel, message, null)
        override fun send(channel: String, message: ByteBuffer?, callback: BinaryMessenger.BinaryReply?) {
            message!!.flip()
            val call: MethodCall = StandardMethodCodec.INSTANCE.decodeMethodCall(message)
            if (call.method == "cancelLookup") cancelled.incrementAndGet()
            if (call.method != "lookup") return callback?.reply(null) ?: Unit
            val args = call.arguments as Map<*, *>
            lookups += args
            val send = { value: Any? -> callback?.reply(StandardMethodCodec.INSTANCE.encodeSuccessEnvelope(value).apply { flip() }) ?: Unit }
            val reply = answer(args) ?: return run { late = send } // null: still looking
            send(reply)
        }
        override fun setMessageHandler(channel: String, handler: BinaryMessenger.BinaryMessageHandler?) = Unit
    }

    @Before fun start() {
        page("/one", "<p>Page one</p>")
        page("/two", "<p>Page two</p>")
        BrowserFixture.answer = { url ->
            requests += url
            val html = pages[url.substringBefore('?')]
            if (html != null) WebResourceResponse("text/html", "utf-8", html.byteInputStream())
            else WebResourceResponse("text/plain", "utf-8", 404, "Missing", emptyMap(), "".byteInputStream())
        }
        runner.targetContext.getSharedPreferences("test-browser", 0).edit().clear().commit()
        activity = runner.startActivitySync(Intent(runner.targetContext, BrowserTestActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) as BrowserTestActivity
        create()
    }

    @After fun stop() {
        main { browser.dispose(); activity.finish() }
        BrowserFixture.answer = null
        runner.targetContext.getSharedPreferences("test-browser", 0).edit().clear().commit()
        device.setOrientationNatural()
        device.unfreezeRotation()
    }

    private fun create(share: Boolean = false, dark: () -> Boolean = { false }) = main {
        browser = StrawBrowser(activity, dark, { false }, if (share) null else MethodChannel(flutter, "test"))
    }
    private fun page(path: String, body: String) {
        pages[site + path] = "<html><head><title>Title $path</title><meta name=viewport content='width=device-width'></head>" +
            "<body style='margin:0;font-size:20px'>$body</body></html>"
    }
    private fun <T> main(block: () -> T): T {
        var value: Result<T>? = null
        runner.runOnMainSync { value = runCatching(block) }
        return value!!.getOrThrow()
    }
    private fun open(path: String? = "/one") = main { browser.open(path?.let { site + it }) { results += it } }
        .also { if (path != null) waitFor("page $path") { url() == site + path && loaded() } }

    private fun waitFor(what: String, millis: Long = 8000, check: () -> Boolean) {
        val end = SystemClock.uptimeMillis() + millis
        while (!check()) {
            if (SystemClock.uptimeMillis() > end) fail("Timed out: $what. Shown: ${url()}; lookups $lookups; results $results")
            SystemClock.sleep(60)
        }
    }
    private fun web(): WebView? {
        fun search(view: View): WebView? = when {
            view.visibility != View.VISIBLE -> null
            view is WebView -> view
            view is ViewGroup -> (0 until view.childCount).firstNotNullOfOrNull { search(view.getChildAt(it)) }
            else -> null
        }
        return (browser as Dialog).window?.decorView?.let { search(it) }
    }
    private fun url() = main { web()?.url }
    private fun loaded() = main { web()?.progress == 100 }
    private fun js(code: String): String {
        val done = CountDownLatch(1)
        var value = "no page"
        main { web()?.evaluateJavascript(code) { value = it; done.countDown() } ?: done.countDown() }
        done.await(5, TimeUnit.SECONDS)
        return value
    }
    /** The middle of an element of the page, on the screen. */
    private fun spot(selector: String): Point {
        val box = JSONArray(js("(()=>{const r=document.querySelector('$selector').getBoundingClientRect();" +
            "return [(r.left+r.width/2)/innerWidth,(r.top+r.height/2)/innerWidth]})()"))
        return main {
            val at = IntArray(2); val view = web()!!; view.getLocationOnScreen(at)
            Point((at[0] + box.getDouble(0) * view.width).toInt(), (at[1] + box.getDouble(1) * view.width).toInt())
        }
    }
    private fun tapPage(selector: String) = spot(selector).let { device.click(it.x, it.y) }
    private fun hold(p: Point) = device.swipe(p.x, p.y, p.x, p.y, 200)

    private fun said(words: String): BySelector = By.desc(Pattern.compile(words, Pattern.DOTALL))
    private fun written(words: String): BySelector = By.text(Pattern.compile(words, Pattern.DOTALL))
    private fun find(by: BySelector): UiObject2 =
        device.wait(Until.findObject(by), 8000) ?: throw AssertionError("Not on the screen: $by")
    private fun shown(by: BySelector) = device.wait(Until.hasObject(by), 8000) == true
    private fun gone(by: BySelector) = device.wait(Until.gone(by), 8000) == true
    private fun tabs(count: Int) = assertTrue("$count tabs", shown(said("$count tabs?")))

    private val download = said("Download|Media \\(\\d+\\)|Download, .*")
    private val findVideo = said("Find video.*")
    private val confirm = By.text("Download").clickable(true)
    private val video = "<video src='https://media.example.org/%s.mp4' style='width:100vw;height:50vw;background:#000'></video>"

    // Tabs and navigation

    @Test fun backClosesASheetThenLeavesThePage() {
        open("/one")
        tapPage("p")
        main { web()!!.loadUrl("$site/two") }
        waitFor("second page") { url() == "$site/two" && loaded() }
        find(said("Menu.*")).click()
        assertTrue(shown(written("Settings")))
        device.pressBack()
        assertTrue(gone(written("Settings")))
        assertEquals("$site/two", url())
        device.pressBack()
        waitFor("first page") { url() == "$site/one" }
        device.pressBack()
        assertTrue("home", shown(written("Search or enter address")))
    }

    @Test fun typingAnAddressOpensItAndBackOnlyEndsTyping() {
        open("/one")
        find(said(".*Search or enter address.*")).click()
        waitFor("whole address") { device.findObject(By.focused(true).clazz("android.widget.EditText"))?.text == "$site/one" }
        device.pressBack()
        device.waitForIdle()
        assertEquals("$site/one", url())
        find(said(".*Search or enter address.*")).click()
        find(By.focused(true).clazz("android.widget.EditText")).text = "site.example.org/two"
        device.pressEnter()
        waitFor("typed page") { url() == "$site/two" }
    }

    @Test fun twelveTabsAreTheLimit() {
        open("/one")
        main { repeat(11) { browser.route("$site/two") } }
        tabs(12)
        main { browser.route("$site/one") }
        device.waitForIdle()
        tabs(12)
    }

    @Test fun restoredTabsLoadOnlyWhenChosen() {
        activity.getSharedPreferences("browser", 0).edit()
            .putString("session", JSONArray(listOf("$site/one", "$site/two")).toString()).commit()
        open(null)
        tabs(3)
        SystemClock.sleep(700)
        assertTrue("$requests", requests.isEmpty())
        find(said("3 tabs")).click()
        find(written("site.example.org")).click()
        waitFor("chosen tab") { loaded() && requests.any { it.startsWith(site) } }
        assertEquals("only one page", 1, requests.filter { it == "$site/one" || it == "$site/two" }.distinct().size)
    }

    @Test fun aHeldTabsButtonOpensATabAndASwipeReturns() {
        open("/one")
        val button = find(said("1 tab.*"))
        hold(button.visibleCenter)
        tabs(2)
        val menu = find(said("Menu.*")).visibleCenter
        // From left to right shows the earlier tab.
        device.swipe(device.displayWidth / 4, menu.y, device.displayWidth * 3 / 4, menu.y, 20)
        waitFor("first tab") { url() == "$site/one" }
        assertEquals("no reload", 1, requests.count { it == "$site/one" })
    }

    @Test fun aLinkForANewWindowOpensATabAndBackReturns() {
        page("/one", "<a id=a target=_blank href='$site/two' style='display:block;padding:40px'>Open</a>")
        open("/one")
        tapPage("#a")
        tabs(2)
        waitFor("new tab") { url() == "$site/two" }
        js("window.close()")
        waitFor("opener is back") { url() == "$site/one" }
    }

    @Test fun theTabListShowsAPictureOfThePage() {
        page("/one", "<div style='height:200vh;background:#ff0000'></div>")
        open("/one")
        SystemClock.sleep(500)
        main { browser.route("browser") }
        find(said("2 tabs")).click()
        waitFor("a red picture") {
            val shot = runner.uiAutomation.takeScreenshot()
            (0 until shot.width step 8).sumOf { x -> (0 until shot.height step 8).count { y -> shot.getPixel(x, y) == 0xffff0000.toInt() } } > 50
        }
    }

    @Test fun leavingForDownloadsKeepsThePage() {
        open("/one")
        js("document.title='changed'")
        find(said("Menu.*")).click()
        find(written("Downloads")).click()
        waitFor("result") { results.isNotEmpty() }
        assertEquals(listOf<Any?>("downloads"), results.toList())
        assertFalse(main { browser.isShowing })
        main { browser.open(null) { results += it } }
        waitFor("same page") { url() == "$site/one" }
        assertEquals("\"changed\"", js("document.title"))
        assertEquals(1, requests.count { it == "$site/one" })
    }

    @Test fun rotationAndThemeNeverReloadThePage() {
        main { browser.dispose() }
        var night = false
        create(dark = { night })
        open("/one")
        js("window.kept=1")
        night = true
        main { browser.restyle() }
        device.setOrientationLeft()
        waitFor("turned") { main { web()!!.let { it.width > it.height } } }
        assertEquals("1", js("window.kept"))
        assertEquals(1, requests.count { it == "$site/one" })
    }

    @Test fun onlyPublicHttpsPagesOpen() {
        page("/one", "<a id=a href='http://site.example.org/two' style='display:block;padding:40px'>Up</a>" +
            "<a id=b href='intent://x#Intent;scheme=x;end' style='display:block;padding:40px'>App</a>")
        open("/one")
        tapPage("#b")
        SystemClock.sleep(400)
        assertEquals("$site/one", url())
        tapPage("#a")
        waitFor("secure page") { url() == "$site/two" }
        main { web()!!.settings.run { assertFalse(allowFileAccess); assertFalse(allowContentAccess) } }
    }

    @Test fun aLostPageProcessClosesOnlyThatTab() {
        open("/one")
        main { web()!!.loadUrl("chrome://crash") }
        // Android writes a crash report first, which is slow on a busy computer.
        assertTrue(device.wait(Until.hasObject(written("Search or enter address")), 25000) == true)
        tabs(1)
        main { browser.route("$site/two") }
        waitFor("works again") { url() == "$site/two" && loaded() }
    }

    // Finding and saving a video

    @Test fun aPressedVideoOpensItsFormatsAndConfirmsOnce() {
        page("/one", video.format("first") + video.format("second"))
        open("/one")
        assertTrue(shown(download))
        SystemClock.sleep(300)
        hold(spot("video:nth-of-type(2)"))
        waitFor("lookup") { lookups.isNotEmpty() }
        assertEquals("https://media.example.org/second.mp4", lookups.single()["url"])
        assertTrue(shown(written("Harbour ferries")))
        assertTrue("nothing is saved before Download", results.isEmpty())
        find(written("720p.*")).click()
        val button = find(confirm).visibleCenter
        device.click(button.x, button.y); device.click(button.x, button.y)
        waitFor("result") { results.isNotEmpty() }
        SystemClock.sleep(300)
        assertEquals(1, results.size)
        val result = results.single() as Map<*, *>
        assertEquals("https://media.example.org/second.mp4", result["url"])
        assertEquals(1, result["choice"])
        assertEquals("Harbour ferries", result["name"])
        assertTrue(result.containsKey("folder"))
        assertFalse(main { browser.isShowing })
    }

    @Test fun aPageWithSeveralVideosIsLookedUpAndClosingCancels() {
        page("/one", video.format("first") + video.format("second"))
        answer = { null }
        open("/one")
        find(download).click()
        waitFor("lookup") { lookups.isNotEmpty() }
        assertEquals("$site/one", lookups.single()["url"])
        assertTrue("found files stay selectable", shown(written(".*first\\.mp4.*")))
        device.pressBack()
        waitFor("cancelled") { cancelled.get() > 0 }
        assertTrue(results.isEmpty())
        assertEquals("$site/one", url())
    }

    @Test fun aListLetsTheUserChooseAndGoBackToIt() {
        answer = { args -> if (args["url"] == "$site/one") mapOf("title" to "Two clips", "more" to false,
            "entries" to listOf(listOf("Clip A", "$site/a", 5), listOf("Clip B", "$site/b", 6))) else formats("Clip B") }
        open("/one")
        find(findVideo).click()
        find(written("Clip B.*")).click()
        waitFor("second lookup") { lookups.size == 2 }
        assertEquals("$site/b", lookups[1]["url"])
        find(written(".*[Cc]hoose another.*|Change")).click()
        assertTrue(shown(written("Clip A.*")))
    }

    @Test fun protectedVideoOffersNoOtherSource() {
        page("/one", video.format("first") + video.format("second"))
        answer = { mapOf("error" to "This video is copy-protected.", "code" to "E03") }
        open("/one")
        find(download).click()
        assertTrue(shown(written("This video is copy-protected\\.")))
        assertFalse(device.hasObject(written(".*first\\.mp4.*")))
        find(written("Back to page")).click()
        assertTrue(gone(written("This video is copy-protected\\.")))
    }

    @Test fun aNewVideoOnTheSamePageDropsTheOldOne() {
        page("/one", video.format("first"))
        open("/one")
        assertTrue(shown(download))
        SystemClock.sleep(2200)
        js("document.body.innerHTML='<p>Next</p>';history.pushState(0,'','/next')")
        assertTrue("old media is gone", shown(findVideo))
        main { web()!!.loadUrl("$site/two") }
        waitFor("other page") { url() == "$site/two" && loaded() }
        assertTrue(shown(findVideo))
    }

    @Test fun anAnswerDuringClosingDoesNotBringTheSheetBack() {
        answer = { null }
        open("/one")
        find(findVideo).click()
        waitFor("the lookup") { late != null }
        main { (browser as StrawBrowser).onBackPressed(); late!!(formats()) }
        SystemClock.sleep(800)
        assertFalse(device.hasObject(confirm))
        assertEquals("$site/one", url())
    }

    @Test fun aTabThatClosesItselfTakesItsSheetAlong() {
        page("/one", "<a id=a target=_blank rel=opener href='$site/two' style='display:block;padding:40px'>Open</a>")
        answer = { null }
        open("/one")
        tapPage("#a")
        waitFor("the new tab") { url() == "$site/two" && loaded() }
        find(findVideo).click()
        waitFor("the lookup") { late != null }
        js("window.close()")
        waitFor("the first tab") { url() == "$site/one" }
        main { late!!(formats()) }
        SystemClock.sleep(800)
        assertFalse(device.hasObject(confirm))
        assertTrue(cancelled.get() > 0)
    }

    @Test fun nothingLoadsWhileTheBrowserIsHidden() {
        activity.getSharedPreferences("browser", 0).edit()
            .putString("session", JSONArray(listOf("$site/one")).toString()).commit()
        open("/two")
        tabs(2)
        // A page may close itself, or its process may end, while Downloads is open.
        main { browser.route("downloads"); browser.close(browser.current!!) }
        SystemClock.sleep(700)
        assertFalse("loaded behind Downloads", "$site/one" in requests)
        main { browser.open(null) { results += it } }
        waitFor("the restored tab") { url() == "$site/one" && loaded() }
    }

    @Test fun theShareSheetGetsTheChosenAddress() {
        main { browser.dispose() }
        create(share = true)
        page("/one", video.format("first"))
        open("/one")
        find(download).click()
        find(written(".*first\\.mp4.*")).click()
        waitFor("result") { results.isNotEmpty() }
        assertEquals(mapOf("url" to "https://media.example.org/first.mp4", "duration" to null, "private" to false), results.single())
        assertTrue("Flutter looks it up", lookups.isEmpty())
    }

    @Test fun anInvalidFileNameIsRefused() {
        page("/one", video.format("first"))
        open("/one")
        hold(spot("video"))
        find(written("Harbour ferries").clazz("android.widget.EditText")).text = "a/b"
        find(confirm).click()
        assertTrue(shown(written("Enter a valid file name\\.")))
        assertTrue(results.isEmpty())
    }

    // What is remembered

    @Test fun historyAndSessionAreKeptAndCanBeCleared() {
        open("/one")
        main { web()!!.loadUrl("$site/two") }
        waitFor("second page") { url() == "$site/two" && loaded() }
        val prefs = activity.getSharedPreferences("browser", 0)
        waitFor("history") { prefs.getString("history", "")!!.contains("two") }
        assertTrue(prefs.getString("session", "")!!.contains("two"))
        find(said("Menu.*")).click()
        find(written("History")).click()
        find(written("Clear")).click()
        find(By.text("Clear").clazz("android.widget.Button")).click()
        waitFor("cleared") { !prefs.getString("history", "[]")!!.contains("site") }
    }

    @Test fun aPrivateTabKeepsNoAddressAndBlocksCapture() {
        open("/one")
        main { browser.route("browser") }
        find(said("New private tab")).click()
        SystemClock.sleep(500)
        val secret = main { browser.inPrivateTab }
        // An old WebView refuses private tabs and must not open a normal one instead.
        if (!secret) return tabs(2)
        val secure = android.view.WindowManager.LayoutParams.FLAG_SECURE
        assertTrue(main { browser.window!!.attributes.flags and secure != 0 })
        find(written("Search or enter address")).click()
        find(By.focused(true).clazz("android.widget.EditText")).text = "site.example.org/two"
        device.pressEnter()
        waitFor("private page") { url() == "$site/two" && loaded() }
        val prefs = activity.getSharedPreferences("browser", 0)
        for (key in listOf("history", "session", "titles")) assertFalse(key, prefs.getString(key, "")!!.contains("two"))
        find(findVideo).click()
        waitFor("lookup") { lookups.isNotEmpty() }
        assertEquals(true, lookups.single()["private"])
    }
}
