package io.github.shajed99.straw.browser

import android.app.Activity
import android.app.Dialog
import android.content.Intent
import android.graphics.Point
import android.os.SystemClock
import android.view.View
import android.view.ViewGroup
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.BySelector
import androidx.test.uiautomator.Direction
import androidx.test.uiautomator.StaleObjectException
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
import kotlin.math.abs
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
abstract class BrowserBehaviour {
    /** The new sheet waits for the queue and the browser stays on the page. */
    protected open val staysOpen = false
    internal abstract fun make(activity: Activity, dark: () -> Boolean, channel: MethodChannel?): Browser

    internal val runner = InstrumentationRegistry.getInstrumentation()
    internal val device = UiDevice.getInstance(runner)
    internal lateinit var activity: BrowserTestActivity
    internal lateinit var browser: Browser
    internal val results = CopyOnWriteArrayList<Any?>()
    internal val requests = CopyOnWriteArrayList<String>()
    internal val pages = java.util.concurrent.ConcurrentHashMap<String, String>()
    internal val lookups = CopyOnWriteArrayList<Map<*, *>>()
    internal val cancelled = java.util.concurrent.atomic.AtomicInteger()
    @Volatile internal var answer: (Map<*, *>) -> Any? = { formats() }
    /** What the new sheet sent to the queue, and the queue's answer. */
    internal val confirmed = CopyOnWriteArrayList<Map<*, *>>()
    @Volatile internal var queue: (Map<*, *>) -> Any? = { mapOf("status" to "added") }
    /** Answers the last lookup that got none. */
    @Volatile internal var late: ((Any?) -> Unit)? = null

    internal val site = "https://site.example.org"
    internal fun formats(title: String = "Harbour ferries") = mapOf("title" to title, "duration" to 61, "videoCount" to 2,
        "labels" to listOf("1080p", "720p", "M4A"), "video" to 0, "audio" to 2,
        "rows" to listOf("1080p", "720p", "M4A").mapIndexed { i, n -> mapOf("name" to n, "audio" to (i == 2), "detail" to "MP4", "size" to null) }, "videoFolder" to "Movies/Straw", "audioFolder" to "Music/Straw",
        "subtitles" to emptyList<Any>(), "selected" to emptyList<String>())

    /** Stands in for the Flutter side of the browser channel. */
    internal val flutter = object : BinaryMessenger {
        override fun send(channel: String, message: ByteBuffer?) = send(channel, message, null)
        override fun send(channel: String, message: ByteBuffer?, callback: BinaryMessenger.BinaryReply?) {
            message!!.flip()
            val call: MethodCall = StandardMethodCodec.INSTANCE.decodeMethodCall(message)
            if (call.method == "cancelLookup") cancelled.incrementAndGet()
            if (call.method == "confirm" || call.method == "saveFile") {
                confirmed += call.arguments as Map<*, *>
                return callback?.reply(StandardMethodCodec.INSTANCE.encodeSuccessEnvelope(queue(call.arguments as Map<*, *>)).apply { flip() }) ?: Unit
            }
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
            val html = pages[url.substringBefore('#').substringBefore('?')]
            if (html != null) WebResourceResponse("text/html", "utf-8", html.byteInputStream())
            else WebResourceResponse("text/plain", "utf-8", 404, "Missing", emptyMap(), "".byteInputStream())
        }
        runner.targetContext.getSharedPreferences("test-browser", 0).edit().clear().putBoolean("scan_tip", true).commit()
        activity = runner.startActivitySync(Intent(runner.targetContext, BrowserTestActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) as BrowserTestActivity
        // A phone on a desk goes to sleep between two runs, and then nothing is drawn. Its lock stays.
        if (android.os.Build.VERSION.SDK_INT >= 27) main { activity.setShowWhenLocked(true); activity.setTurnScreenOn(true) }
        create()
    }

    @After fun stop() {
        main { browser.dispose(); activity.finish() }
        BrowserFixture.answer = null
        AdBlocker.use(false, runner.targetContext)
        runner.targetContext.getSharedPreferences("test-browser", 0).edit().clear().commit()
        device.setOrientationNatural()
        device.unfreezeRotation()
    }

    internal fun create(share: Boolean = false, dark: () -> Boolean = { false }) = main {
        browser = make(activity, dark, if (share) null else MethodChannel(flutter, "test"))
    }
    internal fun page(path: String, body: String) {
        pages[site + path] = "<html><head><title>Title $path</title><meta name=viewport content='width=device-width'></head>" +
            "<body style='margin:0;font-size:20px'>$body</body></html>"
    }
    internal fun <T> main(block: () -> T): T {
        var value: Result<T>? = null
        runner.runOnMainSync { value = runCatching(block) }
        return value!!.getOrThrow()
    }
    internal fun open(path: String? = "/one") = main { browser.open(path?.let { site + it }) { results += it } }
        .also { if (path != null) waitFor("page $path") { url() == site + path && loaded() } }

    internal fun waitFor(what: String, millis: Long = 8000, check: () -> Boolean) {
        val end = SystemClock.uptimeMillis() + millis
        while (!check()) {
            if (SystemClock.uptimeMillis() > end) fail("Timed out: $what. Shown: ${url()}; lookups $lookups; results $results")
            SystemClock.sleep(60)
        }
    }
    internal fun web(): WebView? {
        fun search(view: View): WebView? = when {
            view.visibility != View.VISIBLE -> null
            view is WebView -> view
            view is ViewGroup -> (0 until view.childCount).firstNotNullOfOrNull { search(view.getChildAt(it)) }
            else -> null
        }
        return (browser as Dialog).window?.decorView?.let { search(it) }
    }
    internal fun url() = main { web()?.url }
    internal fun loaded() = main { web()?.progress == 100 }
    internal fun js(code: String): String {
        val done = CountDownLatch(1)
        var value = "no page"
        main { web()?.evaluateJavascript(code) { value = it; done.countDown() } ?: done.countDown() }
        done.await(5, TimeUnit.SECONDS)
        return value
    }
    /** The middle of an element of the page, on the screen. */
    internal fun spot(selector: String): Point {
        val box = JSONArray(js("(()=>{const r=document.querySelector('$selector').getBoundingClientRect();" +
            "return [(r.left+r.width/2)/innerWidth,(r.top+r.height/2)/innerWidth]})()"))
        return main {
            val at = IntArray(2); val view = web()!!; view.getLocationOnScreen(at)
            Point((at[0] + box.getDouble(0) * view.width).toInt(), (at[1] + box.getDouble(1) * view.width).toInt())
        }
    }
    /** Android drops a tap on a page that has not been drawn yet. */
    internal fun tapPage(selector: String) {
        drawn()
        spot(selector).let { device.click(it.x, it.y) }
    }
    internal fun drawn() {
        js("window.drawn=0;requestAnimationFrame(()=>requestAnimationFrame(()=>window.drawn=1))")
        waitFor("the page is drawn") { js("window.drawn") == "1" }
    }
    internal fun hold(p: Point) = device.swipe(p.x, p.y, p.x, p.y, 200)

    /** Only in Straw: the phone's own buttons are also called Back and Home. */
    internal fun said(words: String): BySelector = By.desc(Pattern.compile(words, Pattern.DOTALL)).pkg(runner.targetContext.packageName)
    internal fun written(words: String): BySelector = By.text(Pattern.compile(words, Pattern.DOTALL))
    internal fun find(by: BySelector): UiObject2 =
        device.wait(Until.findObject(by), 8000) ?: throw AssertionError("Not on the screen: $by")
    /** The field may be drawn anew between finding it and typing. */
    internal fun type(field: BySelector, words: String) {
        repeat(4) { try { find(field).text = words; return } catch (_: StaleObjectException) { SystemClock.sleep(200) } }
        find(field).text = words
    }
    internal fun shown(by: BySelector) = device.wait(Until.hasObject(by), 8000) == true
    internal fun gone(by: BySelector) = device.wait(Until.gone(by), 8000) == true
    internal fun tabs(count: Int) = assertTrue("$count tabs", shown(said("$count (private )?tabs?")))

    /** Looks for videos on the page. The old browser has a button for it, which also says what is there. */
    internal open fun scan() = find(said("Find video.*|Download|Media \\(\\d+\\)|Download, .*")).click()
    internal fun sources() = main { browser.current!!.sources.keys.toList() }
    /** The new button also says what will be saved. */
    internal val confirm get() = if (staysOpen) said("Download 1080p.*|Download 720p.*") else By.text("Download").clickable(true)
    internal val video = "<video src='https://media.example.org/%s.mp4' style='width:100vw;height:50vw;background:#000'></video>"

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
        // The field closes a moment after the keyboard, not for a finger that is this fast.
        SystemClock.sleep(1000)
        assertEquals("$site/one", url())
        find(said(".*Search or enter address.*")).click()
        type(By.focused(true).clazz("android.widget.EditText"), "site.example.org/two")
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
        assertFalse(main { browser.isShowing() })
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
        SystemClock.sleep(300)
        hold(spot("video:nth-of-type(2)"))
        waitFor("lookup") { lookups.isNotEmpty() }
        assertEquals("https://media.example.org/second.mp4", lookups.single()["url"])
        assertTrue(shown(written("Harbour ferries")))
        assertTrue("nothing is saved before Download", results.isEmpty())
        find(written("720p.*")).click()
        val button = find(confirm).visibleCenter
        device.click(button.x, button.y); device.click(button.x, button.y)
        val sent = { if (staysOpen) confirmed else results }
        waitFor("result") { sent().isNotEmpty() }
        SystemClock.sleep(300)
        assertEquals(1, sent().size)
        val result = sent().single() as Map<*, *>
        assertEquals("https://media.example.org/second.mp4", result["url"])
        assertEquals(1, result["choice"])
        assertEquals("Harbour ferries", result["name"])
        assertTrue(result.containsKey("folder"))
        assertEquals(staysOpen, main { browser.isShowing() })
        if (staysOpen) assertTrue(shown(written("Added to downloads")))
    }

    @Test fun aPageWithSeveralVideosIsLookedUpAndClosingCancels() {
        page("/one", video.format("first") + video.format("second"))
        answer = { null }
        open("/one")
        scan()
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
        scan()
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
        scan()
        assertTrue(shown(written("This video is copy-protected\\.")))
        assertFalse(device.hasObject(written(".*first\\.mp4.*")))
        find(written("Back to page")).click()
        assertTrue(gone(written("This video is copy-protected\\.")))
    }

    @Test fun aNewVideoOnTheSamePageDropsTheOldOne() {
        page("/one", video.format("first"))
        open("/one")
        waitFor("the page's own request") { sources() == listOf("https://media.example.org/first.mp4") }
        SystemClock.sleep(2200)
        js("document.body.innerHTML='<p>Next</p>';history.pushState(0,'','/next')")
        waitFor("old media is gone") { sources().isEmpty() }
    }

    /** Episodes of one page: the first one's stream must not be offered for the second. */
    @Test fun theNextEpisodeOnTheSamePageDropsTheOldStream() {
        page("/one", video.format("x"))
        open("/one?part=1")
        js("fetch('https://media.example.org/a.m3u8').catch(()=>{})")
        waitFor("the stream") { "https://media.example.org/a.m3u8" in sources() }
        SystemClock.sleep(2200)
        js("history.pushState(0,'','/one?part=2')")
        waitFor("old media is gone") { sources().isEmpty() }
    }

    /** A stream seen around the change may still be the old video's. */
    @Test fun aStreamFromBeforeAChangeIsNotChosenByItself() {
        page("/one", video.format("x").replace("<video", "<video id=v").replace("src='https://media.example.org/x.mp4'", "") +
            "<script>v.src=URL.createObjectURL(new MediaSource());fetch('https://media.example.org/a.m3u8').catch(()=>{})</script>")
        answer = { null }
        open("/one")
        waitFor("the stream") { sources().isNotEmpty() }
        scan()
        waitFor("the stream is certain") { lookups.isNotEmpty() }
        assertEquals("https://media.example.org/a.m3u8", lookups[0]["url"])
        device.pressBack()
        // Two seconds after its request a stream counts as the old video's.
        SystemClock.sleep(2200)
        js("history.pushState(0,'','/next')")
        js("fetch('https://media.example.org/b.m3u8').catch(()=>{})")
        waitFor("the new stream alone") { sources() == listOf("https://media.example.org/b.m3u8") }
        js("history.pushState(0,'','/last')")
        waitFor("only what was seen just before") { sources() == listOf("https://media.example.org/b.m3u8") }
        scan()
        waitFor("the page is asked first") { lookups.size == 2 }
        assertEquals("$site/last", lookups[1]["url"])
        assertTrue(shown(written(".*b\\.m3u8.*")))
    }

    /** A page may ask for its video before Android has said that the page started. */
    @Test fun aStreamAskedForAtOnceIsFound() {
        val stream = "https://media.example.org/early.m3u8"
        page("/early", "").also { pages["$site/early"] = "<script>fetch('$stream').catch(()=>{})</script>" + pages["$site/early"] }
        open("/early")
        repeat(4) {
            // The app is busy, so it hears of the page only after the request.
            main { web()!!.loadUrl("$site/early?$it"); SystemClock.sleep(400) }
            waitFor("load $it") { url() == "$site/early?$it" && loaded() }
            waitFor("the stream of load $it") { sources() == listOf(stream) }
        }
    }

    /** Android's calls in the order that goes wrong: page asked for, stream asked for, page started. */
    @Test fun anEarlyStreamIsKeptAndChosenOnlyWhenThePageAskedForIt() {
        val stream = "https://media.example.org/early.m3u8"
        page("/one", video.format("x").replace("<video", "<video id=v").replace("src='https://media.example.org/x.mp4'", "") +
            "<script>v.src=URL.createObjectURL(new MediaSource())</script>")
        answer = { null }
        open("/one")
        fun request(url: String, page: Boolean, from: String) = object : WebResourceRequest {
            override fun getUrl() = android.net.Uri.parse(url)
            override fun isForMainFrame() = page
            override fun isRedirect() = false
            override fun hasGesture() = false
            override fun getMethod() = "GET"
            override fun getRequestHeaders() = mapOf("Referer" to from)
        }
        for ((from, first) in listOf(
            "$site/" to stream,
            // A player inside the page before, and that page itself.
            "https://player.example.com/" to "$site/one",
            "$site/preview" to "$site/one",
            "$site/one?episode=1" to "$site/one",
            "$site/one" to stream,
            "https://before.example.net/" to "$site/one",
        )) {
            lookups.clear()
            main {
                val web = web()!!
                val client = web.webViewClient
                client.onPageStarted(web, "https://before.example.net/", null)
                client.shouldInterceptRequest(web, request("$site/one", true, from))
                client.shouldInterceptRequest(web, request(stream, false, from))
            }
            main { web()!!.let { it.webViewClient.onPageStarted(it, "$site/one", null) } }
            waitFor("the stream asked for by $from") { sources() == listOf(stream) }
            scan()
            waitFor("lookup") { lookups.isNotEmpty() }
            assertEquals(from, first, lookups[0]["url"])
            val before = cancelled.get()
            device.pressBack()
            waitFor("the sheet is closed") { cancelled.get() > before }
        }
    }

    /** The live player of the page before asks for its list until the next page is there. */
    @Test fun aRunningStreamIsNotTakenAlongToTheNextPage() {
        val live = "https://media.example.org/live.m3u8"
        open("/one")
        js("setInterval(()=>fetch('$live').catch(()=>{}),50)")
        waitFor("the stream") { sources() == listOf(live) }
        val answers = BrowserFixture.answer!!
        BrowserFixture.answer = { if (it == "$site/two") SystemClock.sleep(600); answers(it) }
        js("location.href='/two'")
        waitFor("the next page") { url() == "$site/two" && loaded() }
        SystemClock.sleep(300)
        assertEquals(emptyList<String>(), sources())
    }

    @Test fun anAnswerDuringClosingDoesNotBringTheSheetBack() {
        answer = { null }
        open("/one")
        scan()
        waitFor("the lookup") { late != null }
        main { (browser as Dialog).onBackPressed(); late!!(formats()) }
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
        scan()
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
        main { browser.route("downloads"); (browser as TabHost).close(browser.current!!) }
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
        scan()
        find(written(".*first\\.mp4.*")).click()
        waitFor("result") { results.isNotEmpty() }
        assertEquals(mapOf("url" to "https://media.example.org/first.mp4", "duration" to null, "private" to false), results.single())
        assertTrue("Flutter looks it up", lookups.isEmpty())
    }

    @Test fun anInvalidFileNameIsRefused() {
        page("/one", video.format("first"))
        open("/one")
        hold(spot("video"))
        if (staysOpen) find(written("File name")).click()
        type(By.clazz("android.widget.EditText").text("Harbour ferries"), "a/b")
        find(confirm).click()
        assertTrue(shown(written("Enter a valid file name\\.")))
        assertTrue(results.isEmpty() && confirmed.isEmpty())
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
        assertTrue(shown(written("Clear all history\\?")))
        // The list behind the question has a Clear of its own.
        device.findObjects(written("Clear")).minBy { abs(it.visibleCenter.y - device.displayHeight * 6 / 10) }.click()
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
        assertTrue(main { (browser as Dialog).window!!.attributes.flags and secure != 0 })
        find(written("Search or enter address")).click()
        type(By.focused(true).clazz("android.widget.EditText"), "site.example.org/two")
        device.pressEnter()
        waitFor("private page") { url() == "$site/two" && loaded() }
        val prefs = activity.getSharedPreferences("browser", 0)
        for (key in listOf("history", "session", "titles")) assertFalse(key, prefs.getString(key, "")!!.contains("two"))
        scan()
        waitFor("lookup") { lookups.isNotEmpty() }
        assertEquals(true, lookups.single()["private"])
    }
}

@RunWith(AndroidJUnit4::class)
class OldBrowserTest : BrowserBehaviour() {
    override fun make(activity: Activity, dark: () -> Boolean, channel: MethodChannel?): Browser =
        StrawBrowser(activity, dark, { false }, channel)
}

@RunWith(AndroidJUnit4::class)
class NewBrowserTest : BrowserBehaviour() {
    override val staysOpen = true
    override fun scan() {
        find(said("Menu.*")).click()
        find(written("Scan for videos")).click()
    }
    override fun make(activity: Activity, dark: () -> Boolean, channel: MethodChannel?): Browser =
        BrowserWindow(activity, dark, { false }, channel, wantsDesktop = { desktopSites })
    private var desktopSites = false
    private fun width() = js("innerWidth").toFloat()

    @Test fun desktopSiteGivesThePageAWideScreen() {
        open("/one")
        val narrow = width()
        assertTrue("$narrow", narrow < 700)
        find(said("Menu.*")).click()
        find(written("Desktop site")).click()
        waitFor("the wide page") { loaded() && width() >= 1000 }
        // The whole width is on the screen, not a corner of the page.
        fun seen() = js("visualViewport.width").toFloat()
        waitFor("fits: ${seen()} of ${width()}") { seen() >= 1000 }
        val agent = js("navigator.userAgent")
        assertTrue(agent, "X11" in agent && "Mobile" !in agent)
        // Also the next page of the tab.
        main { web()!!.loadUrl("$site/two") }
        waitFor("the next page") { url() == "$site/two" && loaded() && width() >= 1000 && seen() >= 1000 }
        // A page can ask for another width later.
        js("document.querySelector('meta[name=viewport]').content='width=device-width'")
        SystemClock.sleep(500)
        assertTrue("still wide", width() >= 1000)
        find(said("Menu.*")).click()
        find(written("Desktop site")).click()
        waitFor("the narrow page") { loaded() && width() == narrow && seen() in narrow - 1..narrow + 1 }
        assertTrue("Mobile" in js("navigator.userAgent"))
    }

    @Test fun aSecondTapOnDesktopSiteUndoesTheFirst() {
        open("/one")
        val narrow = width()
        main { browser.current!!.run { setDesktop(!showsDesktop); setDesktop(!showsDesktop) } }
        SystemClock.sleep(1500)
        waitFor("as before") { loaded() && width() == narrow }
        assertFalse(main { browser.current!!.showsDesktop })
        assertTrue("Mobile" in js("navigator.userAgent"))
    }

    /** With the page behind another screen the zoom has to wait. */
    @Test fun desktopSiteFitsAlsoWhenThePageWasLeftMeanwhile() {
        open("/one")
        main { browser.current!!.setDesktop(true); (browser as BrowserWindow).leave("settings") }
        SystemClock.sleep(2500)
        main { browser.open(null) { results += it } }
        waitFor("the whole page: ${js("visualViewport.width")}") { loaded() && js("visualViewport.width").toFloat() >= 1000 }
    }

    /** What the user zooms while a new tab loads stays. */
    @Test fun desktopSiteLeavesTheZoomOfANewPageAlone() {
        desktopSites = true
        val answers = BrowserFixture.answer!!
        page("/slow", "<p>Slow</p><img src='/late.png'>")
        BrowserFixture.answer = { if (it.endsWith("late.png")) SystemClock.sleep(2500); answers(it) }
        main { browser.open("$site/slow") { results += it } }
        waitFor("the page") { url() == "$site/slow" && js("innerWidth+''") == "\"1024\"" }
        SystemClock.sleep(500)
        main { web()!!.zoomBy(3f) }
        waitFor("zoomed") { js("visualViewport.width").toFloat() < 600 }
        waitFor("finished") { loaded() }
        SystemClock.sleep(1500)
        assertTrue(js("visualViewport.width"), js("visualViewport.width").toFloat() < 600)
    }

    @Test fun desktopSiteWorksWithASectionOrRouteInTheAddress() {
        open("/one")
        val narrow = width()
        for (part in listOf("part", "/watch/1")) {
            js("location.hash='$part'")
            waitFor("the address") { url() == "$site/one#$part" }
            for (on in listOf(true, false)) {
                js("window.old=1")
                main { browser.current!!.setDesktop(on) }
                waitFor("$part, desktop $on: ${width()}") {
                    loaded() && js("String(window.old)") == "\"undefined\"" && js("visualViewport.width").toFloat().let { if (on) it >= 1000 else it in narrow - 1..narrow + 1 }
                }
                assertEquals("$site/one#$part", url())
            }
        }
    }

    @Test fun suggestionsFollowWhatIsTyped() {
        open("/one")
        main { web()!!.loadUrl("$site/two") }
        waitFor("second page") { url() == "$site/two" && loaded() }
        find(said(".*Search or enter address.*")).click()
        val field = By.focused(true).clazz("android.widget.EditText")
        waitFor("whole address") { device.findObject(field)?.text == "$site/two" }
        type(field, "harbour")
        assertTrue(shown(written("Search for .harbour.")))
        type(field, "site.example.org/on")
        assertTrue(shown(written("Open this address")))
        assertTrue("the other search is gone", gone(written("Search for .harbour.")))
        find(said("Clear")).click()
        assertTrue("nothing typed", gone(written("Open this address")))
        type(field, "nowhere-to-be-found")
        assertTrue(shown(written("Search for .nowhere-to-be-found.")))
        assertFalse("no page fits", device.hasObject(written("History")))
    }

    /** Opening the address again would lose what the site answered to the form. */
    @Test fun desktopSiteKeepsTheAnswerToAForm() {
        page("/form", "<form id=f method=post action='/one'><input name=q value=1></form>")
        open("/form")
        js("f.submit()")
        waitFor("the answer") { url() == "$site/one" && loaded() }
        js("window.old=1")
        main { browser.current!!.setDesktop(true) }
        SystemClock.sleep(1500)
        assertEquals("1", js("window.old"))
        assertEquals("$site/one", url())
        main { web()!!.loadUrl("$site/two") }
        waitFor("the next page is wide") { url() == "$site/two" && loaded() && width() >= 1000 }
    }

    @Test fun desktopSettingIsForAllTabsWithoutAnOwnChoice() {
        desktopSites = true
        open("/one")
        waitFor("a new tab follows") { loaded() && width() >= 1000 }
        // As when the user goes to Settings and comes back.
        fun change(on: Boolean) {
            main { (browser as BrowserWindow).leave("settings") }
            desktopSites = on
            main { browser.open(null) { results += it } }
        }
        // What was typed into an open page stays; the next page follows.
        js("window.typed=1")
        change(false)
        SystemClock.sleep(1500)
        assertEquals("1", js("window.typed"))
        assertEquals("$site/one", url())
        assertTrue("and keeps its look: ${width()}", width() >= 1000)
        main { web()!!.loadUrl("$site/two") }
        waitFor("the next page follows") { url() == "$site/two" && loaded() && width() < 700 }
        change(true)
        SystemClock.sleep(500)
        find(said("Menu.*")).click()
        find(written("Desktop site")).click()
        waitFor("the menu changes the open page") { loaded() && width() >= 1000 && js("visualViewport.width").toFloat() >= 1000 }
        main { browser.current!!.setDesktop(false) }
        main { web()!!.loadUrl("$site/one") }
        waitFor("the tab's own choice stays") { url() == "$site/one" && loaded() && width() < 700 }
        main { (browser as BrowserWindow).openNew("$site/two", false) }
        waitFor("another tab follows") { url() == "$site/two" && loaded() && width() >= 1000 }
    }

    @Test fun theSettingWaitsForAPageThatStillLoads() {
        open("/one")
        val pagesOnly = BrowserFixture.answer
        page("/slow", "<img src='$site/late.png'><p>Slow</p>")
        val late = CountDownLatch(1)
        BrowserFixture.answer = { url ->
            if (url.endsWith("/late.png")) late.await(20, TimeUnit.SECONDS)
            pagesOnly!!(url)
        }
        main { web()!!.loadUrl("$site/slow") }
        waitFor("the page is there but not finished") { js("document.querySelector('p')?.innerText") == "\"Slow\"" }
        fun complete() = js("document.readyState") == "\"complete\""
        js("window.typed=1")
        main { (browser as BrowserWindow).leave("settings") }
        desktopSites = true
        main { browser.open(null) { results += it } }
        SystemClock.sleep(500)
        assertFalse("still loading", complete())
        assertEquals("1", js("window.typed"))
        late.countDown()
        waitFor("finished") { loaded() && complete() }
        SystemClock.sleep(1500)
        assertEquals("the same page", "1", js("window.typed"))
        assertEquals(1, requests.count { it == "$site/slow" })
        assertFalse("the menu tells how this page was opened", main { browser.current!!.showsDesktop })
        main { web()!!.loadUrl("$site/two") }
        waitFor("the next page follows") { url() == "$site/two" && loaded() && width() >= 1000 }
        assertTrue(main { browser.current!!.showsDesktop })
    }

    @Test fun theSettingReachesAFavouriteOpenedFromTheStartPage() {
        open("/one")
        // The start page over the page: the tab keeps it, and the favourite takes its place.
        main { (browser as BrowserWindow).run { home(); leave("settings") } }
        desktopSites = true
        main { browser.open(null) { results += it } }
        assertTrue(shown(written("Favourites")))
        SystemClock.sleep(300)
        go("/two")
        waitFor("the new look") { loaded() && width() >= 1000 }
    }

    @Test fun theSettingComesWhenALateFrameHasLoaded() {
        open("/one")
        val pagesOnly = BrowserFixture.answer
        val late = CountDownLatch(1)
        val asked = CountDownLatch(1)
        BrowserFixture.answer = { url ->
            if (url.endsWith("/two")) { asked.countDown(); late.await(20, TimeUnit.SECONDS) }
            pagesOnly!!(url)
        }
        js("window.typed=1;const f=document.createElement('iframe');f.src='$site/two';document.body.append(f)")
        assertTrue(asked.await(8, TimeUnit.SECONDS))
        main { (browser as BrowserWindow).leave("settings") }
        desktopSites = true
        main { browser.open(null) { results += it } }
        SystemClock.sleep(800)
        late.countDown()
        waitFor("the setting") { main { browser.current!!.desktop } }
        SystemClock.sleep(800)
        assertEquals("the same page", "1", js("window.typed"))
        assertEquals(1, requests.count { it == "$site/one" })
    }

    @Test fun theMenuKnowsTheLookOfAPageThatIsStillComing() {
        desktopSites = true
        val pagesOnly = BrowserFixture.answer
        val asked = CountDownLatch(1)
        val answer = CountDownLatch(1)
        BrowserFixture.answer = { url ->
            if (url.endsWith("/one")) { asked.countDown(); answer.await(20, TimeUnit.SECONDS) }
            pagesOnly!!(url)
        }
        main { browser.open("$site/one") { results += it } }
        assertTrue(asked.await(8, TimeUnit.SECONDS))
        assertTrue("before the page is there", main { browser.current!!.showsDesktop })
        answer.countDown()
        waitFor("the page") { loaded() && width() >= 1000 }
        assertTrue(main { browser.current!!.showsDesktop })
    }

    /** Two lines of 88 dp together that a scroll leaves alone. */
    @Test fun theAddressAndTheButtonsStayWhileScrolling() {
        org.junit.Assume.assumeTrue("one row on a wide screen", activity.resources.configuration.screenWidthDp < 600)
        page("/one", "<div style='height:400vh'>Long</div>")
        open("/one")
        val dp = activity.resources.displayMetrics.density
        fun address() = find(said("one\\.example\\.org\\. Search.*|.*\\. Search or enter address")).visibleBounds
        val before = address()
        val menu = find(said("Menu.*")).visibleBounds
        val page = main { web()!!.height }
        assertTrue("the address is above the buttons", before.bottom <= menu.top)
        // The button is named on its icon, which is in the middle of a line of 44 dp.
        val edge = main { IntArray(2).also { web()!!.getLocationOnScreen(it) }[1] + page }
        assertEquals("the bar is 88 dp high", 88f, (menu.centerY() - edge) / dp + 22, 1.5f)
        val x = device.displayWidth / 2
        repeat(3) { device.swipe(x, device.displayHeight * 6 / 10, x, device.displayHeight * 2 / 10, 12) }
        waitFor("scrolled") { main { web()!!.scrollY } > page / 2 }
        SystemClock.sleep(600)
        assertEquals("the address did not move", before, address())
        assertEquals("nor the buttons", menu, find(said("Menu.*")).visibleBounds)
        assertEquals("the page keeps its height", page, main { web()!!.height })
        device.click(before.centerX(), before.centerY())
        assertTrue("and it can be tapped there", shown(By.clazz("android.widget.EditText")))
    }

    @Test fun theMenuHasNoAddLink() {
        open("/one")
        find(said("Menu.*")).click()
        for (row in listOf("Desktop site", "Bookmarks", "History", "Settings")) assertTrue(row, shown(written(row)))
        assertFalse(device.hasObject(written("Add link")))
    }

    @Test fun homeStandsInTheMiddleAndLeadsToTheTop() {
        open(null)
        fun home() = find(said("Home"))
        assertEquals("exactly in the middle", device.displayWidth / 2f, home().visibleCenter.x.toFloat(), 2f)
        // Compose reports a selected button as a checked one; TalkBack says "selected".
        assertTrue("marked on the start page", home().isChecked)
        go("/one")
        assertFalse(home().isChecked)
        assertEquals("the same place on a page", device.displayWidth / 2f, home().visibleCenter.x.toFloat(), 2f)
        home().click()
        assertTrue(shown(written("Favourites")))
        // Enough for a page that scrolls.
        main { repeat(8) { (browser as BrowserWindow).changeFavourite(null, "https://site$it.example.org") } }
        device.setOrientationLeft()
        waitFor("turned") { main { (browser as Dialog).window!!.decorView.run { width > height } } }
        val menu = find(said("Menu.*"))
        val top = find(written("Favourites")).visibleBounds.top
        device.swipe(device.displayWidth / 2, device.displayHeight * 7 / 10, device.displayWidth / 2, device.displayHeight / 10, 20)
        waitFor("scrolled") { (device.findObject(written("Favourites"))?.visibleBounds?.top ?: -1) < top }
        home().click()
        waitFor("the top again") { device.findObject(written("Favourites"))?.visibleBounds?.top == top }
        assertTrue(menu.visibleBounds.height() > 0)
    }

    @Test fun nothingIsAnnouncedAndOnlyAScanLooks() {
        // Counts how often anything searches the page.
        page("/one", "<script>var asked=0;const q=document.querySelectorAll.bind(document);document.querySelectorAll=s=>{asked++;return q(s)}</script>" +
            video.format("first") + video.format("second"))
        open("/one")
        waitFor("the page's own requests") { sources().size == 2 }
        SystemClock.sleep(1800)
        assertEquals("nobody searched", "0", js("asked"))
        assertFalse(device.hasObject(said(".*(Download|video|media).*")) || device.hasObject(written(".*(Straw found|Download).*")))
        find(said("Menu.*")).click()
        assertTrue(shown(written("Look for videos on this page")))
        assertFalse(device.hasObject(written("Home")))
        find(written("Scan for videos")).click()
        waitFor("lookup") { lookups.isNotEmpty() }
        assertTrue("the counter works", js("asked").toInt() > 0)
    }

    /** The emulator's WebView has no private tabs, so only the bar says that this is one. */
    private fun secret(on: Boolean) = main {
        val w = browser as BrowserWindow
        BrowserWindow::class.java.getDeclaredMethod("setBar", BrowserWindow.Bar::class.java).apply { isAccessible = true }.invoke(w, w.bar.copy(secret = on))
    }

    @Test fun whatAPrivateTabCopiesIsNotOffered() {
        val clipboard = activity.getSystemService(android.content.ClipboardManager::class.java)
        fun hidden() = BrowserWindow.clipText(activity) == null
        fun copy(text: String) = main { clipboard.setPrimaryClip(android.content.ClipData.newPlainText("", text)) }
        open("/one")
        copy("normal")
        SystemClock.sleep(300)
        assertFalse(main { hidden() })
        secret(true)
        copy("private")
        waitFor("the private copy is known") { main { hidden() } }
        copy("private again")
        SystemClock.sleep(300)
        assertTrue(main { hidden() })
        secret(false)
        copy("normal")
        SystemClock.sleep(300)
        assertFalse(main { hidden() })
    }

    @Test fun textCopiedFromAFieldOfAPrivateTabIsMarked() {
        val clipboard = activity.getSystemService(android.content.ClipboardManager::class.java)
        open("/one")
        // Not with a tap: Android's preview of the copied text lies over the address.
        main { (browser as BrowserWindow).typing = true }
        find(By.clazz("android.widget.EditText"))
        secret(true)
        // At the moment of copying: an emulator puts the PC's copy of the clip in its place.
        val marked = CopyOnWriteArrayList<Boolean>()
        val seen = android.content.ClipboardManager.OnPrimaryClipChangedListener {
            clipboard.primaryClipDescription?.takeIf { it.label != "host clipboard" }?.let { marked += it.extras?.getBoolean(BrowserWindow.SENSITIVE) == true }
        }
        main { clipboard.addPrimaryClipChangedListener(seen) }
        device.pressKeyCode(android.view.KeyEvent.KEYCODE_A, android.view.KeyEvent.META_CTRL_ON)
        // That can happen before anyone sees the first one, so copy until it was seen.
        for (i in 1..15) {
            if (marked.isNotEmpty()) break
            main { (browser as BrowserWindow).typing = true }
            secret(true)
            device.pressKeyCode(android.view.KeyEvent.KEYCODE_A, android.view.KeyEvent.META_CTRL_ON)
            device.pressKeyCode(android.view.KeyEvent.KEYCODE_C, android.view.KeyEvent.META_CTRL_ON)
            SystemClock.sleep(300)
        }
        main { clipboard.removePrimaryClipChangedListener(seen) }
        org.junit.Assume.assumeTrue("the emulator was faster each time", marked.isNotEmpty())
        assertFalse("is marked", false in marked)
    }

    @Test fun scanIsOnlyOfferedWhereThereIsAPage() {
        open(null)
        find(said("Menu.*")).click()
        assertTrue(shown(written("Settings")))
        assertFalse(device.hasObject(written("Scan for videos")))
        device.pressBack()
        assertTrue(gone(written("Settings")))
        main { (browser as BrowserWindow).go("$site/missing") }
        // The site sent no page, so Android's own error page is covered.
        assertTrue(shown(written("Could not load this page")))
        assertTrue(shown(written("Page unavailable \\(HTTP 404\\)\\.")))
        assertTrue(shown(written("Try again")))
        find(said("Menu.*")).click()
        assertTrue(shown(written("Settings")))
        assertFalse(device.hasObject(written("Scan for videos")))
    }

    /** The site's own page for a missing address stays, with the reason in the bar. */
    @Test fun anErrorPageOfTheSiteStaysWithItsReason() {
        val answers = BrowserFixture.answer
        BrowserFixture.answer = { url ->
            if (url == "$site/gone") WebResourceResponse("text/html", "utf-8", 410, "Gone", emptyMap(), "<h1>Nothing here</h1>".byteInputStream()) else answers!!(url)
        }
        open(null)
        main { (browser as BrowserWindow).go("$site/gone") }
        assertTrue(shown(written("Page unavailable \\(HTTP 410\\)\\.")))
        assertTrue(shown(written("Nothing here")))
        waitFor("loaded") { loaded() }
        SystemClock.sleep(500)
        assertTrue(shown(written("Page unavailable \\(HTTP 410\\)\\.")))
        assertFalse(device.hasObject(written("Could not load this page")))
        // The reason goes with the page, and a later answer counts.
        go("/one")
        assertTrue(gone(written("Page unavailable.*")))
        device.pressBack()
        assertTrue(shown(written("Page unavailable \\(HTTP 410\\)\\.")))
        BrowserFixture.answer = answers
        page("/gone", "<p>Back again</p>")
        find(written("Try again")).click()
        assertTrue(gone(written("Page unavailable.*")))
    }

    /** Many sites answer 404 with the app that shows every page of the site. */
    @Test fun aPageThatWorksAfterAnErrorAnswerCanBeScanned() {
        val answers = BrowserFixture.answer
        BrowserFixture.answer = { url ->
            if (url == "$site/deep") WebResourceResponse("text/html", "utf-8", 404, "Missing", emptyMap(), "<p>App</p>".byteInputStream()) else answers!!(url)
        }
        open(null)
        main { (browser as BrowserWindow).go("$site/deep") }
        assertTrue(shown(written("Page unavailable \\(HTTP 404\\)\\.")))
        waitFor("loaded") { loaded() }
        js("history.pushState(0,'','/video')")
        assertTrue(gone(written("Page unavailable.*")))
        js("fetch('https://media.example.org/a.m3u8').catch(()=>{})")
        waitFor("its stream") { sources().isNotEmpty() }
        scan()
        waitFor("lookup") { lookups.isNotEmpty() }
    }

    /** The same, on a site that names its pages only in the query. */
    @Test fun anErrorAnswerGoesWithItsQuery() {
        val answers = BrowserFixture.answer
        BrowserFixture.answer = { url ->
            if (url == "$site/app?route=missing") WebResourceResponse("text/html", "utf-8", 404, "Missing", emptyMap(), "<p>App</p>".byteInputStream()) else answers!!(url)
        }
        open(null)
        main { (browser as BrowserWindow).go("$site/app?route=missing") }
        assertTrue(shown(written("Page unavailable \\(HTTP 404\\)\\.")))
        waitFor("loaded") { loaded() }
        js("history.pushState(0,'','#top')")
        SystemClock.sleep(500)
        assertTrue("a place in the same page", device.hasObject(written("Page unavailable.*")))
        js("history.pushState(0,'','/app?route=watch')")
        assertTrue(gone(written("Page unavailable.*")))
    }

    @Test fun scanAgainLooksAtThePageAsItIsNow() {
        answer = { mapOf("error" to "Not supported", "code" to "E01") }
        open("/one")
        scan()
        assertTrue(shown(written("No video found on this page\\.")))
        js("document.body.innerHTML=\"" + video.format("late") + "\"")
        find(written("Scan again")).click()
        waitFor("a new lookup") { lookups.size > 1 }
        assertEquals("https://media.example.org/late.mp4", lookups[1]["url"])
    }

    @Test fun theTipComesOnceOnAPageTheUserSees() {
        val prefs = activity.getSharedPreferences("browser", 0)
        prefs.edit().remove("scan_tip").commit()
        main { browser.dispose() }
        create()
        val tip = written("Hold a video to download it, or use Scan in the menu\\.")
        open(null)
        SystemClock.sleep(500)
        assertFalse(device.hasObject(tip) || prefs.contains("scan_tip"))
        go("/one")
        assertTrue(shown(tip))
        find(said("Close tip")).click()
        assertTrue(gone(tip))
        go("/two")
        SystemClock.sleep(700)
        assertFalse(device.hasObject(tip))
    }

    @Test fun nothingLoadsWhileAnotherAppIsInFront() {
        activity.getSharedPreferences("browser", 0).edit().putString("session", JSONArray(listOf("$site/one")).toString()).commit()
        open("/two")
        tabs(2)
        main { browser.pausePage(); (browser as TabHost).close(browser.current!!) }
        SystemClock.sleep(700)
        assertFalse("loaded behind another app", "$site/one" in requests)
        main { browser.resumePage() }
        waitFor("the restored tab") { url() == "$site/one" && loaded() }
    }

    @Test fun chosenFilesDoNotReachAnotherPage() {
        val picks = CopyOnWriteArrayList<(Int, Intent?) -> Unit>()
        main { browser.dispose(); browser = BrowserWindow(activity, { false }, { false }, MethodChannel(flutter, "test"), filePicker = { _, done -> picks += done; true }) }
        page("/one", "<input id=f type=file style='display:block;width:90vw;height:120px'>")
        open("/one")
        val file = Intent().setData(android.net.Uri.parse("content://test/file.txt"))
        tapPage("#f")
        waitFor("the picker") { picks.size == 1 }
        main { web()!!.loadUrl("$site/two") }
        waitFor("another page") { url() == "$site/two" && loaded() }
        // A second answer for the same request would crash the WebView.
        main { picks[0](Activity.RESULT_OK, file) }
        go("/one")
        tapPage("#f")
        waitFor("the picker again") { picks.size == 2 }
        main { picks[1](Activity.RESULT_OK, file); picks[1](Activity.RESULT_OK, file) }
        waitFor("the file") { js("document.querySelector('#f').files.length") == "1" }
        tapPage("#f")
        waitFor("a third time") { picks.size == 3 }
        main { browser.dispose(); picks[2](Activity.RESULT_OK, file) }
        create()
        open("/two")
    }

    @Test fun aClosedTabComesBackAsItWas() {
        open("/one")
        main { web()!!.loadUrl("$site/two") }
        waitFor("second page") { url() == "$site/two" && loaded() }
        find(said("1 tab.*")).click()
        find(said("Close.*Title /two.*")).click()
        assertTrue(shown(written("Tab closed")))
        waitFor("no page") { web() == null }
        find(written("Undo")).click()
        assertTrue(shown(said("Close.*Title /two.*")))
        find(written("Title /two")).click()
        waitFor("page is back") { url() == "$site/two" }
        assertEquals("no reload", 1, requests.count { it == "$site/two" })
        device.pressBack()
        waitFor("with its way back") { url() == "$site/one" }
    }

    /** Closing a tab in the background changes nothing on the page but the number in the bar. */
    @Test fun theNumberOfTabsFollowsAClosedBackgroundTab() {
        open("/one")
        main { (browser as BrowserWindow).newTab() }
        go("/two")
        tabs(2)
        main { (browser as BrowserWindow).run { closeTab(tabs.first { it !== current }) } }
        // The value itself, because the search uses a remembered one when nothing else changed.
        fun number() = device.findObject(said("\\d+ tabs?"))?.contentDescription
        waitFor("one tab") { number() == "1 tab" }
        find(written("Undo")).click()
        waitFor("two tabs") { number() == "2 tabs" }
        assertEquals("$site/two", url())
    }

    @Test fun theBarsKeepTheirColoursAfterDownloads() {
        fun dark() = main { androidx.core.view.WindowCompat.getInsetsController((browser as Dialog).window!!, (browser as Dialog).window!!.decorView).isAppearanceLightStatusBars }
        open("/one")
        waitFor("dark icons") { dark() }
        main { browser.route("downloads") }
        waitFor("Downloads") { !main { browser.isShowing() } }
        open(null)
        SystemClock.sleep(300)
        assertTrue("dark icons on the light page", dark())
        find(said("1 tab.*")).click()
        waitFor("a picture of the open page") { main { browser.current!!.preview != null } }
    }

    /** Android 16 and later, and earlier ones with the new back behaviour, give each window its own dispatcher. */
    @Test fun backStillWorksAfterDownloads() {
        open("/one")
        main { (browser as BrowserWindow).go("$site/two") }
        waitFor("second page") { url() == "$site/two" && loaded() }
        repeat(2) {
            main { browser.route("downloads") }
            waitFor("Downloads") { !main { browser.isShowing() } }
            open(null)
        }
        find(said("1 tab.*")).click()
        assertTrue(shown(written("New tab")))
        device.pressBack()
        assertTrue("Tabs closed", device.wait(Until.gone(written("New tab")), 4000) == true)
        device.pressBack()
        waitFor("first page") { url() == "$site/one" }
        assertTrue(main { browser.isShowing() })
    }

    // The words are on the icon; the button around it is the one that can be off.
    private fun arrows() = find(said("Back")).parent.isEnabled to find(said("Forward")).parent.isEnabled
    private fun arrowsBecome(back: Boolean, forward: Boolean) = waitFor("Back $back, Forward $forward") { arrows() == back to forward }
    private fun go(path: String) {
        main { (browser as BrowserWindow).go(site + path) }
        waitFor("page $path") { url() == site + path && loaded() }
    }

    @Test fun theArrowsNeverLeaveTheApp() {
        open(null)
        arrowsBecome(back = false, forward = false)
        go("/one")
        arrowsBecome(back = true, forward = false)
        find(said("Back")).click()
        arrowsBecome(back = false, forward = true)
        main { repeat(3) { (browser as BrowserWindow).backArrow() } }
        SystemClock.sleep(500)
        assertTrue("still in front", activity.hasWindowFocus() || main { (browser as Dialog).window!!.decorView.hasWindowFocus() })
        find(said("Forward")).click()
        waitFor("the page again") { url() == "$site/one" }
        assertEquals("no reload", 1, requests.count { it == "$site/one" })
    }

    @Test fun homeKeepsThePageBehindIt() {
        open("/one")
        go("/two")
        main { (browser as BrowserWindow).run { home(); home() } }
        arrowsBecome(back = true, forward = false)
        find(said("Back")).click()
        waitFor("second page") { url() == "$site/two" }
        find(said("Back")).click()
        waitFor("first page") { url() == "$site/one" }
        arrowsBecome(back = true, forward = true)
        find(said("Forward")).click()
        waitFor("second page again") { url() == "$site/two" }
        arrowsBecome(back = true, forward = false)
    }

    @Test fun aNewAddressFromTheStartPageReplacesWhatWasAhead() {
        open("/one")
        find(said("Back")).click()
        arrowsBecome(back = false, forward = true)
        go("/two")
        arrowsBecome(back = true, forward = false)
        SystemClock.sleep(300)
        find(said("Back")).click()
        arrowsBecome(back = false, forward = true)
        find(said("Forward")).click()
        waitFor("the new page") { url() == "$site/two" }
        arrowsBecome(back = true, forward = false)
    }

    @Test fun theArrowsFollowAPageThatChangesItsAddress() {
        open("/one")
        tapPage("p")
        js("history.pushState(1,'','/one?part=2')")
        waitFor("new address") { url() == "$site/one?part=2" }
        find(said("Back")).click()
        waitFor("old address") { url() == "$site/one" }
        arrowsBecome(back = true, forward = true)
        find(said("Forward")).click()
        waitFor("new address again") { url() == "$site/one?part=2" }
        assertEquals("no reload", 1, requests.count { it == "$site/one" })
    }

    @Test fun backInALinksTabReturnsToThePageItCameFrom() {
        page("/one", "<a id=a target=_blank href='$site/two' style='display:block;padding:40px'>Open</a>")
        open("/one")
        tapPage("#a")
        waitFor("new tab") { url() == "$site/two" }
        find(said("Back")).click()
        waitFor("the page with the link") { url() == "$site/one" }
        tabs(1)
        find(written("Undo")).click()
        waitFor("the closed tab") { url() == "$site/two" }
        tabs(2)
    }

    @Test fun aLinkNeverReplacesATabThatStillHasToLoad() {
        val saved = (1..12).map { "$site/two?$it" }
        activity.getSharedPreferences("browser", 0).edit().putString("session", JSONArray(saved).toString()).commit()
        open(null)
        tabs(12)
        main { browser.route("$site/one") }
        SystemClock.sleep(1500)
        assertEquals(saved, main { (browser as BrowserWindow).tabs.map { it.deferredPage ?: it.sessionUrl } })
        assertFalse("$site/one" in requests)
    }

    @Test fun aTabWhoseAddressIsAFileCanOfferItAgain() {
        val pagesOnly = BrowserFixture.answer
        BrowserFixture.answer = { url ->
            if (!url.endsWith(".mp4")) pagesOnly!!(url)
            else WebResourceResponse("application/octet-stream", null, 200, "OK", mapOf("Content-Disposition" to "attachment"), ByteArray(64).inputStream())
        }
        open("/one")
        main { browser.route("$site/harbour.mp4") }
        assertTrue(shown(written("Harbour ferries")))
        device.pressBack()
        assertTrue(device.wait(Until.gone(written("Harbour ferries")), 4000) == true)
        scan()
        assertTrue("offered again", shown(written("Harbour ferries")))
        device.pressBack()
        assertTrue(device.wait(Until.gone(written("Harbour ferries")), 4000) == true)
        // Typed into the same tab, without touching a page.
        main { (browser as BrowserWindow).go("$site/second.mp4") }
        assertTrue("a second file opens its own sheet", shown(written("Harbour ferries")))
    }

    @Test fun autofillServicesSeeNoTextField() {
        fun fields(view: android.view.View): List<Any?> {
            val own = (view as? androidx.compose.ui.node.RootForTest)?.semanticsOwner?.unmergedRootSemanticsNode?.let { root ->
                fun walk(n: androidx.compose.ui.semantics.SemanticsNode): List<androidx.compose.ui.semantics.SemanticsNode> = listOf(n) + n.children.flatMap(::walk)
                walk(root).filter { androidx.compose.ui.semantics.SemanticsActions.SetText in it.config }
                    .map { it.config.getOrElseNullable(androidx.compose.ui.semantics.SemanticsProperties.ContentDataType) { null } }
            }.orEmpty()
            return own + ((view as? android.view.ViewGroup)?.let { g -> (0 until g.childCount).flatMap { fields(g.getChildAt(it)) } }.orEmpty())
        }
        val none = listOf<Any?>(androidx.compose.ui.autofill.ContentDataType.None)
        val decor = main { (browser as Dialog).window!!.decorView }
        open("/one")
        find(said(".*Search or enter address")).click()
        waitFor("address field") { main { fields(decor) } == none }
        main { (browser as BrowserWindow).run { typing = false; startFinding() } }
        waitFor("find field") { main { fields(decor) } == none }
    }

    @Test fun aSlowPageAnswersATapAndAMissingOneHasNoTitle() {
        open("/one")
        val pagesOnly = BrowserFixture.answer
        BrowserFixture.answer = { url ->
            if (url.endsWith("/slow")) Thread.sleep(6000)
            if ("missing.example.org" in url) null else pagesOnly!!(url)
        }
        main { browser.route("$site/slow") }
        SystemClock.sleep(500)
        scan()
        assertTrue(shown(written("The page is still loading.*")))
        main { browser.route("https://missing.example.org/") }
        assertTrue(shown(written("Could not load this page")))
        find(said("3 tabs.*")).click()
        assertTrue(shown(said("Close missing\\.example\\.org")))
    }

    @Test fun aCrashedPageWaitsForForward() {
        open("/one")
        main { web()!!.loadUrl("chrome://crash") }
        assertTrue(device.wait(Until.hasObject(written("Search or enter address")), 25000) == true)
        find(said("Forward")).click()
        waitFor("loaded again") { url() == "$site/one" && loaded() }
        tabs(1)
    }

    @Test fun aHeldLinkOpensInANewTab() {
        page("/one", "<a id=a href='$site/two' style='display:block;padding:40px'>Open</a>")
        open("/one")
        drawn()
        hold(spot("#a"))
        assertTrue(shown(written("$site/two")))
        assertTrue(shown(written("Copy link")) && shown(written("Open in private tab")))
        find(written("Open in new tab")).click()
        waitFor("second page") { url() == "$site/two" }
        tabs(2)
    }

    @Test fun aPageCanAskButNotForever() {
        page("/one", "<p id=b onclick='document.title=confirm(\"Sure?\")' style='padding:40px'>Ask</p>" +
            "<p id=c onclick='for(let i=0;i<9;i++)alert(\"Hello \"+i);document.title=\"over\"' style='padding:40px'>Nag</p>")
        open("/one")
        tapPage("#b")
        assertTrue(shown(written("site\\.example\\.org says")))
        find(written("OK")).click()
        waitFor("yes") { main { web()!!.title } == "true" }
        tapPage("#c")
        for (i in 0..1) { assertTrue(shown(written("Hello $i"))); find(written("OK")).click(); gone(written("Hello $i")) }
        find(written("Stop messages from this page")).click()
        waitFor("no more") { main { web()!!.title } == "over" }
    }

    @Test fun aSilencedPageCanStillBeLeft() {
        page("/one", "<p id=c onclick='window.onbeforeunload=e=>{e.preventDefault();return 1};for(let i=0;i<9;i++)alert(\"Hello \"+i)' style='padding:40px'>Nag</p>")
        open("/one")
        tapPage("#c")
        for (i in 0..1) { assertTrue(shown(written("Hello $i"))); find(written("OK")).click(); gone(written("Hello $i")) }
        find(written("Stop messages from this page")).click()
        gone(written("Hello 2"))
        js("location.href='$site/two'")
        waitFor("left") { url() == "$site/two" && loaded() }
    }

    @Test fun aPageThatAsksAndReloadsCanBeStopped() {
        page("/nag", "<script>alert('Again '+(sessionStorage.n=+(sessionStorage.n||0)+1));if(sessionStorage.n<20)location.reload()</script>")
        open("/one")
        js("location.href='$site/nag'")
        for (i in 1..2) { assertTrue(shown(written("Again $i"))); find(written("OK")).click(); gone(written("Again $i")) }
        find(written("Stop messages from this page")).click()
        waitFor("quiet") { js("sessionStorage.n") == "\"20\"" }
    }

    @Test fun escapeActsLikeBack() {
        open("/one")
        find(said("Menu.*")).click()
        assertTrue(shown(written("Settings")))
        device.pressKeyCode(android.view.KeyEvent.KEYCODE_ESCAPE)
        gone(written("Settings"))
        device.pressKeyCode(android.view.KeyEvent.KEYCODE_ESCAPE)
        SystemClock.sleep(500)
        assertTrue("the window never closes on its own", main { browser.isShowing() })
        assertTrue(results.isEmpty())
    }

    @Test fun aLinkUsesTheEmptyStartPageWhenTabsAreFull() {
        open("/one")
        main { repeat(10) { browser.route("$site/two") }; browser.route("browser") }
        tabs(12)
        main { browser.route("$site/one") }
        waitFor("link opened") { url() == "$site/one" }
        tabs(12)
    }

    @Test fun aCrashAfterClearingHistoryKeepsTheTab() {
        open("/one")
        main { browser.current!!.setDesktop(true) }
        waitFor("the wide page") { loaded() && width() >= 1000 }
        main { (browser as BrowserWindow).clearSaved(true) }
        main { web()!!.loadUrl("chrome://crash") }
        assertTrue(device.wait(Until.hasObject(written("Search or enter address")), 25000) == true)
        val prefs = activity.getSharedPreferences("browser", 0)
        assertFalse("not stored again", prefs.getString("session", "[]")!!.contains("one"))
        find(said("Forward")).click()
        waitFor("loaded again") { url() == "$site/one" && loaded() }
        assertTrue("still the desktop site", width() >= 1000)
    }

    @Test fun aBackgroundTabThatClosesKeepsTheOpenSheet() {
        page("/one", video.format("first") + "<a id=a target=_blank href='$site/pop' style='display:block;padding:40px'>Open</a>")
        page("/pop", "<script>setTimeout(()=>window.close(),4000)</script>")
        open("/one")
        tapPage("#a")
        tabs(2)
        find(said("2 tabs")).click()
        find(written("Title /one")).click()
        waitFor("first tab") { url() == "$site/one" }
        hold(spot("video"))
        assertTrue(shown(written("Harbour ferries")))
        waitFor("pop-up is gone", 9000) { main { (browser as BrowserWindow).tabs.size } == 1 }
        SystemClock.sleep(300)
        assertTrue("the sheet stays", device.hasObject(written("Harbour ferries")))
    }

    @Test fun thePrivateListBlocksCapture() {
        open("/one")
        find(said("1 tab.*")).click()
        fun secure() = main { (browser as Dialog).window!!.attributes.flags and android.view.WindowManager.LayoutParams.FLAG_SECURE != 0 }
        assertFalse(secure())
        find(said("Private tabs, 0")).click()
        waitFor("blocked") { secure() }
        device.pressBack()
        waitFor("page can be captured") { !secure() }
    }

    @Test fun cameraAndPlaceAreRefusedWithAReason() {
        page("/one", "<p id=b onclick='navigator.geolocation.getCurrentPosition(()=>{},()=>document.title=\"no\")' style='padding:40px'>Where</p>")
        open("/one")
        tapPage("#b")
        assertTrue(shown(written("site\\.example\\.org asked for your location.*")))
        waitFor("refused") { main { web()!!.title } == "no" }
    }

    // Adverts and trackers. The hosts are in the packed list; nothing is really asked from them.

    private val advert = "https://ads.exoclick.com"
    private fun ads(on: Boolean) = AdBlocker.use(on, runner.targetContext)
    private fun asked(part: String) = requests.any { part in it }

    @Test fun advertsAreNotLoadedAndTheirClipsAreNoVideos() {
        ads(true)
        page("/one", """<script>window.failed=0</script><img onerror='failed++' src='$advert/a.png'>
            <script onerror='failed++' src='https://www.google-analytics.com/analytics.js'></script>
            <script>fetch('$advert/clip.mp4').catch(()=>failed++)</script>
            <iframe src='$advert/frame'></iframe><img src='https://pictures.example.org/own.png'>""" + video.format("film"))
        open("/one")
        waitFor("the parts") { js("failed") == "3" && asked("own.png") }
        waitFor("the film") { sources().isNotEmpty() }
        assertEquals(listOf("https://media.example.org/film.mp4"), sources())
        assertFalse("$requests", asked("exoclick") || asked("google-analytics"))
    }

    @Test fun aScanOffersNoAdvert() {
        ads(true)
        // A dot at the end names the same host.
        page("/one", "<video src='$advert/clip.mp4'></video><video src='https://ads.exoclick.com./dot.mp4'></video>" + video.format("film") +
            "<meta property='og:video' content='$advert/meta.mp4'>")
        open("/one")
        waitFor("the film") { sources().isNotEmpty() }
        scan()
        waitFor("lookup") { lookups.isNotEmpty() }
        assertTrue(shown(written(".*film.*|.*1080p.*")))
        assertFalse("$lookups", "exoclick" in "$lookups")
        assertFalse(device.hasObject(written(".*(clip|dot|meta).*")))
        assertFalse("$requests", asked("exoclick"))
    }

    @Test fun theSwitchOffLoadsEverything() {
        page("/one", "<img src='$advert/a.png'>")
        open("/one")
        waitFor("the advert") { asked("exoclick") }
        find(said("Menu.*")).click()
        assertTrue(shown(written("Scan for videos")))
        assertFalse(device.hasObject(written("Block ads on this site")))
    }

    /** The page left behind still says that it started or ended when the next one already asks for its parts. */
    @Test fun leavingASiteWithAllowedAdsAtOnceAllowsNoneOnTheNext() {
        ads(true)
        page("/one", "<img src='$advert/a.png'>")
        pages["https://other.example.net/"] = "<img src='$advert/b.png'><p>Other</p>"
        open("/one")
        find(said("Menu.*")).click()
        find(written("Block ads on this site")).click()
        waitFor("allowed") { asked("/a.png") && loaded() }
        val answers = BrowserFixture.answer!!
        repeat(24) { round ->
            requests.clear()
            val left = java.util.concurrent.atomic.AtomicBoolean()
            BrowserFixture.answer = { url ->
                if ("/a.png" in url && left.compareAndSet(false, true)) android.os.Handler(android.os.Looper.getMainLooper()).postDelayed({
                    web()!!.loadUrl("https://other.example.net/")
                    if (round % 2 == 1) SystemClock.sleep(60) // a busy phone
                }, round / 2L * 4)
                answers(url)
            }
            main { web()!!.loadUrl("$site/one") }
            waitFor("the other site") { url() == "https://other.example.net/" && loaded() && asked("other.example.net") }
            SystemClock.sleep(150)
            assertFalse("round $round: $requests", asked("/b.png"))
        }
    }

    @Test fun aFileOfTheSiteLeftBehindAllowsNoAdsOnTheNext() {
        ads(true)
        page("/one", "<img src='$advert/a.png'>")
        pages["https://other.example.net/"] = "<img src='$advert/b.png'><p>Other</p>"
        open("/one")
        find(said("Menu.*")).click()
        find(written("Block ads on this site")).click()
        waitFor("allowed") { asked("/a.png") && loaded() }
        val answers = BrowserFixture.answer!!
        val looper = android.os.Handler(android.os.Looper.getMainLooper())
        BrowserFixture.answer = { url ->
            when {
                "/hidden" in url -> {
                    requests += url
                    SystemClock.sleep(400)
                    WebResourceResponse("application/pdf", null, 200, "OK", mapOf("Content-Disposition" to "attachment"), ByteArray(64).inputStream())
                }
                url == "https://other.example.net/" -> {
                    SystemClock.sleep(1500)
                    looper.postDelayed({ SystemClock.sleep(80) }, 5) // a busy phone
                    answers(url)
                }
                else -> answers(url)
            }
        }
        js("document.body.append(Object.assign(document.createElement('iframe'), {src: '/hidden'}))")
        waitFor("the hidden frame") { asked("/hidden") }
        main { web()!!.loadUrl("https://other.example.net/") }
        assertTrue("the file came first", shown(written("hidden.*")) && !asked("other.example.net"))
        waitFor("the other site") { url() == "https://other.example.net/" && loaded() }
        SystemClock.sleep(300)
        assertFalse("$requests", asked("/b.png"))
    }

    @Test fun theMenuAllowsAdsOnOneSiteAndRemembersIt() {
        ads(true)
        page("/one", "<img src='$advert/a.png'>")
        pages["https://other.example.net/"] = "<img src='$advert/b.png'>"
        open("/one")
        SystemClock.sleep(500)
        assertFalse(asked("exoclick"))
        find(said("Menu.*")).click()
        find(written("Block ads on this site")).click()
        assertTrue(shown(written("Ads are allowed on site\\.example\\.org")))
        waitFor("the page came again with its advert") { asked("/a.png") }
        main { web()!!.loadUrl("https://other.example.net/") }
        waitFor("the other site") { url() == "https://other.example.net/" && loaded() }
        SystemClock.sleep(500)
        assertFalse(asked("/b.png"))
        main { browser.dispose() }
        create()
        requests.clear()
        open("/one")
        waitFor("still allowed") { asked("/a.png") }
        find(said("Menu.*")).click()
        find(written("Block ads on this site")).click()
        assertTrue(shown(written("Ads are blocked on .*")))
        waitFor("came again") { loaded() }
        requests.clear()
        js("document.body.append(Object.assign(new Image(), {src: '$advert/c.png', onerror: () => window.gone = 1}))")
        waitFor("refused") { js("window.gone") == "1" }
        assertFalse(asked("exoclick"))
    }

    @Test fun anAdvertHostOpensWhenTheUserGoesThere() {
        ads(true)
        pages["https://exoclick.com/"] = "<p>Company</p><img src='https://static.exoclick.com/logo.png'>"
        open("/one")
        main { (browser as BrowserWindow).go("exoclick.com") }
        waitFor("the page itself, with its own picture") { url()?.startsWith("https://exoclick.com") == true && asked("logo.png") }
    }

    private val popup = "https://www.popads.net/x"
    @Test fun aPopUpAdNeverTakesTheScreen() {
        ads(true)
        pages[popup] = "<p>Advert</p>"
        page("/one", "<div id=a onclick=\"window.open('$popup')\" style='padding:40px'>Play</div>")
        open("/one")
        js("window.hidden=0;document.addEventListener('visibilitychange',()=>hidden++)")
        tapPage("#a")
        assertTrue(shown(written("Pop-up blocked")))
        assertEquals("$site/one", url())
        assertEquals("the page was never left", "0", js("hidden"))
        tabs(1)
        assertFalse(asked("popads"))
        find(written("Open anyway")).click()
        waitFor("the user wants it") { url() == popup && loaded() }
        tabs(2)
        find(said("Back")).click()
        waitFor("back to the page") { url() == "$site/one" }
    }

    @Test fun aPopUpThatGetsItsAddressLaterIsBlockedToo() {
        ads(true)
        page("/one", "<div id=a onclick=\"w=window.open('about:blank');setTimeout(()=>w.location='$popup',2500)\" style='padding:40px'>Play</div>")
        open("/one")
        js("window.hidden=0;document.addEventListener('visibilitychange',()=>hidden++)")
        tapPage("#a")
        assertTrue(shown(written("Pop-up blocked")))
        waitFor("the page is back") { url() == "$site/one" }
        tabs(1)
        assertFalse(asked("popads"))
        assertEquals("the page was never left", "0", js("hidden"))
    }

    @Test fun aFormThatOpensAnAdvertIsBlockedAndAnotherOpens() {
        ads(true)
        pages[popup] = "<p>Advert</p>"
        fun form(to: String) = "<form method=post target=_blank action='$to'><button style='display:block;width:90vw;height:120px'>Go</button></form>"
        page("/one", form(popup))
        page("/form", form("$site/two"))
        open("/one")
        tapPage("button")
        assertTrue(shown(written("Pop-up blocked")))
        assertEquals("$site/one", url())
        assertFalse(asked("popads"))
        main { web()!!.loadUrl("$site/form") }
        waitFor("the other form") { url() == "$site/form" && loaded() }
        tapPage("button")
        waitFor("its answer in a new tab") { url() == "$site/two" }
        tabs(2)
    }

    @Test fun goingToAPlaceInThePageDoesNotOpenTheWayForAdverts() {
        ads(true)
        open("/one")
        main { (browser as BrowserWindow).go("$site/one#part") }
        waitFor("the place") { url() == "$site/one#part" }
        SystemClock.sleep(300)
        js("location='http://www.popads.net/x'")
        assertTrue(shown(written("Ad page blocked")))
        pages[popup] = "<p>Advert</p>"
        find(written("Open anyway")).click()
        waitFor("opened over https") { url() == popup && loaded() }
    }

    @Test fun aSiteWithAdsAllowedMayOpenThemAndTheNextIsBlockedAgain() {
        ads(true)
        val spared = "https://spared.example.net/"
        main { (browser as BrowserWindow).store.allowAds("spared.example.net", true) }
        pages[popup] = "<p>Advert</p>"
        pages[spared] = "<script>location='$popup'</script>"
        open("/one")
        js("location='$spared'")
        waitFor("a site with ads allowed goes where it wants") { asked("popads") }
        main { web()!!.loadUrl("$site/one") }
        waitFor("back") { url() == "$site/one" && loaded() }
        js("document.body.append(Object.assign(new Image(), {src: '$advert/c.png', onerror: () => window.gone = 1}))")
        waitFor("refused") { js("window.gone") == "1" }
        assertFalse(asked("exoclick"))
    }

    /** Without a tab, because the emulator's WebView is too old for private ones. */
    @Test fun aPrivateChoiceIsNotKeptAndChangesNoNormalTab() {
        ads(true)
        val store = main { (browser as BrowserWindow).store }
        val blocker = AdBlocker(runner.targetContext, store)
        blocker.choose("$site/one", true, false)
        assertEquals(false, blocker.blocksOn("https://www.site.example.org/x", true))
        assertEquals(true, blocker.blocksOn("$site/one", false))
        assertTrue(store.adsAllowed.isEmpty())
        blocker.choose("$site/one", false, false)
        blocker.choose("$site/one", true, true)
        assertEquals(true, blocker.blocksOn("$site/one", true))
        assertEquals(false, blocker.blocksOn("$site/one", false))
        blocker.forgetPrivate()
        assertEquals("a private tab follows the normal choice", false, blocker.blocksOn("$site/one", true))
        ads(false)
        assertNull(blocker.blocksOn("$site/one", false))
    }

    @Test fun aServiceWorkerIsAskedToo() {
        ads(true)
        BrowserFixture.answer.let { before ->
            BrowserFixture.answer = { url ->
                if (url.endsWith("/sw.js")) { requests += url; WebResourceResponse("text/javascript", "utf-8",
                    "onmessage=e=>Promise.allSettled([fetch('$advert/w.js',{mode:'no-cors'}),fetch('https://pictures.example.org/w.png',{mode:'no-cors'})]).then(()=>e.source.postMessage('done'))".byteInputStream()) }
                else before!!(url)
            }
        }
        open("/one")
        js("navigator.serviceWorker.onmessage=e=>window.worked=e.data;navigator.serviceWorker.register('/sw.js').then(()=>navigator.serviceWorker.ready).then(r=>r.active.postMessage('go'))")
        waitFor("the worker") { js("window.worked") == "\"done\"" }
        assertTrue("$requests", asked("w.png"))
        assertFalse("$requests", asked("exoclick"))
        js("navigator.serviceWorker.getRegistrations().then(a=>a.forEach(r=>r.unregister()))")
        SystemClock.sleep(300)
    }

    /** Also with the blocker off: a worker may ask for nothing that its page may not. */
    @Test fun aServiceWorkerReachesOnlyPublicAddresses() {
        ads(false)
        val inside = listOf("https://127.0.0.1/in.png", "https://192.168.0.1/in.png", "https://router.local/in.png", "https://site.example.org:8443/in.png")
        BrowserFixture.answer.let { before ->
            BrowserFixture.answer = { url ->
                if (url.endsWith("/sw2.js")) { requests += url; WebResourceResponse("text/javascript", "utf-8",
                    ("onmessage=e=>Promise.allSettled([" + (inside + "https://pictures.example.org/w.png").joinToString(",") { "fetch('$it',{mode:'no-cors'})" } +
                        "]).then(()=>e.source.postMessage('done'))").byteInputStream()) }
                else before!!(url)
            }
        }
        open("/one")
        js("navigator.serviceWorker.onmessage=e=>window.worked=e.data;navigator.serviceWorker.register('/sw2.js').then(()=>navigator.serviceWorker.ready).then(r=>r.active.postMessage('go'))")
        waitFor("the worker") { js("window.worked") == "\"done\"" }
        assertTrue("$requests", asked("w.png"))
        assertFalse("$requests", asked("in.png"))
        js("navigator.serviceWorker.getRegistrations().then(a=>a.forEach(r=>r.unregister()))")
        SystemClock.sleep(300)
    }

    @Test fun anEmptyWindowIsNoTabUntilItsPageComes() {
        page("/one", "<div id=a onclick=\"w=window.open('about:blank')\" style='padding:40px'>Pay</div>")
        open("/one")
        tapPage("#a")
        waitFor("the window") { main { (browser as BrowserWindow).session.behind.size } == 1 }
        SystemClock.sleep(1200)
        assertEquals("$site/one", url())
        tabs(1)
        js("w.location='$site/two'")
        waitFor("its page") { url() == "$site/two" }
        tabs(2)
        find(said("Back")).click()
        waitFor("the first page") { url() == "$site/one" }
        // Without its opener nothing can ever come into it.
        tapPage("#a")
        waitFor("another") { main { (browser as BrowserWindow).session.behind.size } == 1 }
        main { (browser as BrowserWindow).run { closeTab(current!!); session.finishClosing() } }
        assertEquals(0, main { (browser as BrowserWindow).session.behind.size })
    }

    @Test fun aRedirectToAnAdvertDoesNotShowTheWindow() = redirect(300) {
        assertEquals("the page was never left", "0", js("hidden"))
    }
    /** The window is shown by then, so a slow page does not look like a lost tap. */
    @Test fun aLateRedirectToAnAdvertLetsTheVideoGoOn() = redirect(2200) {
        waitFor("the video plays on") { js("document.querySelector('video').paused") == "false" }
    }
    private fun redirect(after: Long, then: () -> Unit) {
        ads(true)
        val slow = CountDownLatch(1)
        BrowserFixture.answer.let { before ->
            BrowserFixture.answer = { url -> if (url == "$site/go") slow.await(4, TimeUnit.SECONDS); before!!(url) }
        }
        page("/one", "<div id=a onclick=\"window.open('$site/go')\" style='padding:40px'>Play</div><canvas></canvas><video muted></video>" +
            "<script>c=document.querySelector('canvas');setInterval(()=>c.getContext('2d').fillRect(0,0,Math.random()*99,9),50);v=document.querySelector('video');v.srcObject=c.captureStream();v.play()</script>")
        open("/one")
        waitFor("a playing video") { js("v.paused") == "false" }
        js("window.hidden=0;document.addEventListener('visibilitychange',()=>hidden++)")
        tapPage("#a")
        waitFor("the window") { main { (browser as BrowserWindow).session.behind.size } == 1 }
        val web = main { (browser as BrowserWindow).session.behind.single().web }
        SystemClock.sleep(after)
        assertEquals(if (after > 1500) 2 else 1, main { (browser as BrowserWindow).tabs.size })
        // Pages made up by a test cannot redirect, so WebView's question is asked here.
        val refused = main {
            web.webViewClient.shouldOverrideUrlLoading(web, object : WebResourceRequest {
                override fun getUrl() = android.net.Uri.parse(popup)
                override fun isForMainFrame() = true
                override fun isRedirect() = true
                override fun hasGesture() = false
                override fun getMethod() = "GET"
                override fun getRequestHeaders() = emptyMap<String, String>()
            })
        }
        assertTrue(refused)
        assertTrue(shown(written("Pop-up blocked")))
        slow.countDown()
        waitFor("the page") { url() == "$site/one" }
        then()
        SystemClock.sleep(1800)
        tabs(1)
    }

    @Test fun aSlowPageInANewWindowIsShownWhileItLoads() {
        val slow = CountDownLatch(1)
        BrowserFixture.answer.let { before ->
            BrowserFixture.answer = { url -> if (url == "$site/two") slow.await(6, TimeUnit.SECONDS); before!!(url) }
        }
        page("/one", "<a id=a target=_blank href='$site/two' style='display:block;padding:40px'>Open</a>")
        open("/one")
        tapPage("#a")
        waitFor("the tab", 4000) { main { (browser as BrowserWindow).tabs.size } == 2 }
        slow.countDown()
        waitFor("its page") { url() == "$site/two" }
    }

    /** A page must not stand under the address of a site that is still on its way. */
    @Test fun theAddressNeverNamesAPageThatHasNotCome() {
        val bank = "https://bank.example.net/login"
        val slow = CountDownLatch(1)
        BrowserFixture.answer.let { before ->
            BrowserFixture.answer = { url -> if (url == bank) slow.await(7, TimeUnit.SECONDS); before!!(url) }
        }
        pages[bank] = "<p id=bank>The bank</p>"
        fun host() = main { (browser as BrowserWindow).bar.host }
        open("/one")
        js("location='$bank'")
        repeat(4) {
            SystemClock.sleep(500)
            assertEquals("the old page stands there", "site.example.org", host())
        }
        slow.countDown()
        waitFor("the bank") { host() == "bank.example.net" && js("!!document.querySelector('#bank')") == "true" }
    }

    /** The page that opened a window may fill it while the site is on its way. */
    @Test fun aWindowFilledByAnotherPageDoesNotBearTheSitesAddress() {
        val bank = "https://bank.example.net/login"
        val slow = CountDownLatch(1)
        BrowserFixture.answer.let { before ->
            BrowserFixture.answer = { url -> if (url == bank) slow.await(7, TimeUnit.SECONDS); before!!(url) }
        }
        page("/one", "<div id=a onclick=\"w=window.open('$bank');setTimeout(()=>{try{w.document.write('<p id=fake>Your password?')}catch(e){}},800)\" style='padding:40px'>Open</div>")
        open("/one")
        tapPage("#a")
        repeat(6) {
            SystemClock.sleep(500)
            val fake = js("!!document.querySelector('#fake')") == "true"
            val host = main { (browser as BrowserWindow).bar.host }
            if (fake) assertTrue("fake page under $host", host != "bank.example.net")
        }
        slow.countDown()
    }

    @Test fun aWindowThePageFillsItselfIsShown() {
        ads(true)
        page("/one", "<div id=a onclick=\"w=window.open('');w.document.write('<p id=b>Ticket')\" style='padding:40px'>Print</div>")
        open("/one")
        tapPage("#a")
        waitFor("the new window") { js("document.querySelector('#b')?.textContent") == "\"Ticket\"" }
        tabs(2)
        js("location='$popup'")
        assertTrue(shown(written("Ad page blocked")))
        assertEquals("the ticket stays", "\"Ticket\"", js("document.querySelector('#b')?.textContent"))
    }

    @Test fun aWindowWithOnlyAVideoIsShown() {
        page("/one", "<div id=a onclick=\"w=window.open('');w.document.write('<video id=b controls></video>')\" style='padding:40px'>Play</div>")
        open("/one")
        tapPage("#a")
        waitFor("the player") { js("!!document.querySelector('#b')") == "true" }
        tabs(2)
    }

    @Test fun anAnswerWithoutAPageOpensNoEmptyTab() {
        BrowserFixture.answer.let { before ->
            BrowserFixture.answer = { url ->
                if (url.startsWith("$site/none")) { if ("slow" in url) SystemClock.sleep(1000); requests += url; WebResourceResponse("text/plain", "utf-8", 204, "No Content", emptyMap(), "".byteInputStream()) } else before!!(url)
            }
        }
        page("/one", "<div id=a onclick=\"w=window.open('$site/none')\" style='padding:40px'>Count</div>")
        open("/one")
        js("window.hidden=0;document.addEventListener('visibilitychange',()=>hidden++)")
        tapPage("#a")
        waitFor("the answer") { asked("/none") }
        SystemClock.sleep(800)
        js("w.location='$site/none?slow'")
        SystemClock.sleep(2500)
        assertEquals("$site/one", url())
        assertEquals("the page was never left", "0", js("hidden"))
        tabs(1)
        js("w.location='$site/two'")
        waitFor("a page after all") { url() == "$site/two" }
    }

    @Test fun aWindowThatComesLateLeavesTheUserAtHome() {
        page("/one", "<div id=a onclick=\"w=window.open('about:blank')\" style='padding:40px'>Open</div>")
        open("/one")
        tapPage("#a")
        waitFor("the window") { main { (browser as BrowserWindow).session.behind.size } == 1 }
        val page = main { (browser as BrowserWindow).current!! }
        find(said("Home")).click()
        waitFor("Home") { main { page.home } }
        main { page.web.onResume(); page.web.evaluateJavascript("w.location='$site/two'", null) }
        waitFor("the page is in the list") { main { (browser as BrowserWindow).tabs.size } == 2 }
        SystemClock.sleep(300)
        assertTrue("still at Home", main { (browser as BrowserWindow).current === page && page.home })
    }

    /** Opens a window whose page takes [seconds], and waits until it is shown empty. */
    private fun slowWindow(seconds: Long): BrowserTab {
        ads(true)
        BrowserFixture.answer.let { before ->
            BrowserFixture.answer = { url -> if (url == "$site/go") SystemClock.sleep(seconds * 1000); before!!(url) }
        }
        page("/one", "<div id=a onclick=\"w=window.open('$site/go')\" style='padding:40px'>Play</div>")
        open("/one")
        tapPage("#a")
        waitFor("the window", 4000) { main { (browser as BrowserWindow).tabs.size } == 2 }
        return main { (browser as BrowserWindow).current!! }
    }

    @Test fun aWindowClosedForItsAdvertLeavesTheUserAtHome() {
        val window = slowWindow(6)
        find(said("Home")).click()
        waitFor("Home") { main { window.home } }
        main { (browser as BrowserWindow).refused(window, popup) }
        tabs(1)
        assertTrue("still at Home", main { (browser as BrowserWindow).current!!.home })
        assertFalse(device.hasObject(written("Pop-up blocked")))
        find(said("Back")).click()
        waitFor("the page again") { url() == "$site/one" }
    }

    @Test fun aWindowClosedForItsAdvertSaysSoWithoutItsOpener() {
        val window = slowWindow(6)
        main { (browser as BrowserWindow).run { closeTab(window.opener!!); session.finishClosing(); refused(window, popup) } }
        assertTrue(shown(written("Pop-up blocked")))
    }

    @Test fun aWindowFilledLateIsNoEmptyOne() {
        val window = slowWindow(6)
        val from = main { window.opener!! }
        main { (browser as BrowserWindow).closeTab(window) }
        SystemClock.sleep(1000)
        find(written("Undo")).click()
        waitFor("it is back") { main { (browser as BrowserWindow).current === window } }
        main { from.web.onResume(); from.web.evaluateJavascript("w.stop();w.document.write('<input id=b value=typed>');w.document.close()", null) }
        waitFor("it counts as filled") { main { !window.isBlank } }
        js("location='$popup'")
        assertTrue(shown(written("Ad page blocked")))
        assertEquals("\"typed\"", js("document.querySelector('#b')?.value"))
        tabs(2)
    }

    @Test fun aBlockedPopUpLeavesUndo() {
        ads(true)
        page("/one", "<div id=a onclick=\"w=window.open('about:blank')\" style='padding:40px'>Play</div>")
        open("/one")
        val other = main { (browser as BrowserWindow).run { session.add(false, "$site/two").also { select(tabs.first()) } } }!!
        tapPage("#a")
        waitFor("the window") { main { (browser as BrowserWindow).session.behind.size } == 1 }
        main { (browser as BrowserWindow).closeTab(other) }
        assertTrue(shown(written("Undo")))
        js("w.location='$popup'")
        waitFor("refused") { main { (browser as BrowserWindow).session.behind.size } == 0 }
        find(written("Undo")).click()
        assertTrue("told afterwards", shown(written("Pop-up blocked")))
        tabs(2)
    }

    @Test fun aLongAddressDoesNotMakeAPageAnEmptyWindow() {
        ads(true)
        page("/one", "<input id=a value=typed>")
        open("/one")
        js("history.replaceState(null,'','#'+'x'.repeat(9000))")
        SystemClock.sleep(300)
        js("location='$popup'")
        assertTrue(shown(written("Ad page blocked")))
        assertEquals("\"typed\"", js("document.querySelector('#a')?.value"))
        tabs(1)
    }

    @Test fun aPageCannotTurnIntoAnAdvert() {
        ads(true)
        pages[popup] = "<p>Advert</p>"
        page("/one", "<div id=a onclick=\"window.open('$site/two');location='$popup'\" style='padding:40px'>Play</div>")
        open("/one")
        tapPage("#a")
        waitFor("the real page opened") { url() == "$site/two" }
        find(said("Back")).click()
        waitFor("the first page is still there") { url() == "$site/one" }
        assertFalse(asked("popads"))
        js("location='$popup'")
        assertTrue(shown(written("Ad page blocked")))
        find(written("Open anyway")).click()
        waitFor("the user wants it") { url() == popup && loaded() }
        tabs(1)
    }

    @Test fun aLinkForAnotherAppLeavesNoEmptyTab() {
        page("/one", "<a id=a target=_blank href='intent://scan/#Intent;scheme=zxing;end' style='display:block;padding:40px'>App</a>")
        open("/one")
        tapPage("#a")
        assertTrue(shown(written("This link needs another app.*")))
        assertEquals("$site/one", url())
        tabs(1)
    }

    // Pages kept in memory

    private fun loads(path: String) = requests.count { it == site + path }
    private fun back(path: String) { main { (browser as BrowserWindow).back() }; waitFor("back on $path") { url() == site + path && loaded() } }
    private fun ahead(path: String) { main { browser.current!!.load(site + path) }; waitFor("page $path") { url() == site + path && loaded() } }
    private fun keeps() = org.junit.Assume.assumeTrue("this WebView keeps no pages", BrowserTab.keepsPages)

    @Test fun backShowsThePageAsItWasLeft() {
        keeps()
        page("/one", "<input id=i><p style='height:4000px'>One</p>")
        open("/one")
        js("window.mark='live';i.value='typed';scrollTo(0,1500)")
        waitFor("the scroll") { js("Math.round(scrollY)") == "1500" }
        ahead("/two")
        val before = loads("/one")
        back("/one")
        assertEquals("\"live typed 1500\"", js("[window.mark,i.value,Math.round(scrollY)].join(' ')"))
        assertEquals("the site is not asked again", before, loads("/one"))
        assertEquals("the page to open at the next start", "$site/one", main { browser.current!!.sessionUrl })
        assertFalse(main { browser.current!!.loading })
        main { (browser as BrowserWindow).forward() }
        waitFor("forward") { url() == "$site/two" }
        assertEquals("$site/two", main { browser.current!!.sessionUrl })
    }

    /** The page asks for nothing when it comes back, so Straw must remember. */
    @Test fun aPageFromMemoryStillHasItsVideos() {
        keeps()
        page("/one", "<script>fetch('https://media.example.org/a.m3u8').catch(()=>{})</script>")
        page("/two", "<script>fetch('https://media.example.org/b.m3u8').catch(()=>{})</script>")
        val a = listOf("https://media.example.org/a.m3u8"); val b = listOf("https://media.example.org/b.m3u8")
        open("/one")
        waitFor("the first stream") { sources() == a }
        ahead("/two")
        waitFor("the second stream") { sources() == b }
        back("/one")
        waitFor("the first again") { sources() == a }
        assertTrue("with its request details", main { browser.current!!.playlist(a[0]) != null })
        main { (browser as BrowserWindow).forward() }
        waitFor("the second again") { sources() == b }
        main { web()!!.reload() }
        waitFor("a reload asks again") { requests.count { it == b[0] } == 2 && sources() == b }
        // A move inside the page, then away and back to it.
        js("history.pushState(0,'','/three')")
        waitFor("the move") { url() == "$site/three" }
        ahead("/one")
        back("/three")
        waitFor("the stream of the moved page") { sources() == b }
    }

    @Test fun clearedPagesAreLoadedAgain() {
        keeps()
        open("/one")
        val w = browser as BrowserWindow
        for ((what, clear) in listOf<Pair<String, () -> Unit>>("site data" to { w.clearSiteData() }, "ads on the site" to { w.blockAds(false) })) {
            js("window.mark='live'")
            ahead("/two")
            val before = loads("/one")
            main(clear)
            waitFor("two is there after $what") { url() == "$site/two" && loaded() }
            back("/one")
            waitFor("loaded again after $what") { loads("/one") > before }
            assertEquals(what, "true", js("window.mark===undefined"))
            if (what == "site data") {
                // The page on screen knows it too.
                js("window.mark='live'")
                main(clear)
                ahead("/two")
                back("/one")
                assertEquals("true", js("window.mark===undefined"))
                js("window.mark='live'")
                ahead("/two")
                back("/one")
                assertEquals("later pages are kept again", "false", js("window.mark===undefined"))
            }
        }
    }

    /** The next page is asked for, and fails, while the one before is still here. */
    @Test fun whatTheNextPageAsksForIsNotThePagesOwn() {
        keeps()
        page("/one", "<script>fetch('https://media.example.org/a.m3u8').catch(()=>{})</script>")
        page("/login", "Log in")
        open("/one")
        val a = listOf("https://media.example.org/a.m3u8")
        waitFor("the stream") { sources() == a }
        val before = BrowserFixture.answer!!
        BrowserFixture.answer = { url -> if (url == "$site/list.m3u8") { SystemClock.sleep(600); before("$site/login") } else before(url) }
        main { browser.current!!.load("$site/list.m3u8") }
        waitFor("the page in its place") { url() == "$site/list.m3u8" && loaded() }
        back("/one")
        waitFor("only its own") { sources() == a }
        SystemClock.sleep(300)
        assertEquals(a, sources())
    }

    /** Not kept, so also on an older WebView. */
    @Test fun aPageThatNeverCameLeavesNoVideo() {
        page("/one", "<p>One</p>")
        open("/one")
        val before = BrowserFixture.answer!!
        BrowserFixture.answer = { url -> if (url == "$site/list.m3u8") SystemClock.sleep(1500); before(url) }
        main { browser.current!!.load("$site/list.m3u8") }
        waitFor("the request") { "$site/list.m3u8" in requests }
        SystemClock.sleep(200)
        main { browser.current!!.stop() }
        SystemClock.sleep(300)
        assertEquals(emptyList<String>(), sources())
    }

    @Test fun clearedHistoryStaysCleared() {
        open("/one")
        waitFor("history") { main { browser.current!!.sessionUrl } == "$site/one" }
        main { (browser as BrowserWindow).clearSaved(history = true) }
        js("location.hash='x'")
        waitFor("the move") { url() == "$site/one#x" }
        SystemClock.sleep(500)
        assertNull(main { browser.current!!.sessionUrl })
        ahead("/two")
        waitFor("the next page counts") { main { browser.current!!.sessionUrl } == "$site/two" }
    }

    @Test fun anotherLookIsNotLostOnTheWayBack() {
        keeps()
        open("/one")
        js("window.mark='live'")
        ahead("/two")
        main { browser.current!!.setDesktop(true) }
        waitFor("desktop") { js("navigator.userAgent.includes('X11')") == "true" && loaded() }
        back("/one")
        waitFor("the new look here too") { js("navigator.userAgent.includes('X11') && window.mark===undefined") == "true" }
        assertTrue(main { browser.current!!.showsDesktop })
    }

    @Test fun onlyAFewPagesAreKept() {
        keeps()
        for (i in 1..5) page("/p$i", "$i")
        open("/p1")
        for (i in 1..5) { if (i > 1) ahead("/p$i"); js("window.mark='live'") }
        for (i in 4 downTo 1) {
            back("/p$i")
            assertEquals("page $i", (i > 1).toString(), js("window.mark==='live'"))
        }
    }

    // Files that are no video

    /** Links to files: the server says what they are. */
    private fun files() {
        val pagesOnly = BrowserFixture.answer
        fun file(type: String, disposition: String?) = WebResourceResponse(type, null, 200, "OK",
            disposition?.let { mapOf("Content-Disposition" to it) } ?: emptyMap(), ByteArray(3_565_158).inputStream())
        BrowserFixture.answer = { url ->
            requests += url
            when {
                url.endsWith("/report.pdf") -> file("application/pdf", null)
                "/get" in url -> file("application/octet-stream", "attachment; filename=\"Game one.apk\"")
                else -> pagesOnly!!(url)
            }
        }
    }
    private val save = By.text("Download")
    private val fileSheet = "Download this file\\?"

    @Test fun aLinkedFileShowsItsNameAndSizeAndIsAddedOnce() {
        files()
        page("/one", "<a id=a href='/report.pdf' style='display:block;padding:40px'>Report</a>")
        open("/one?x=1")
        tapPage("#a")
        assertTrue(shown(written(fileSheet)))
        assertTrue(shown(written("report\\.pdf")))
        assertTrue(shown(written("PDF  ·  3\\.4 MB  ·  site\\.example\\.org")))
        assertTrue("nothing is saved before Download", confirmed.isEmpty())
        assertFalse(device.hasObject(written(".*harm your phone.*")))
        find(written("File name")).click()
        type(By.clazz("android.widget.EditText"), "Mine")
        assertTrue("typed", shown(By.clazz("android.widget.EditText").text(Pattern.compile("Mine.*"))))
        assertTrue("the ending stays", shown(written("(Mine)?\\.pdf")))
        find(save).click()
        waitFor("the file") { confirmed.size == 1 }
        val sent = confirmed.single()
        assertEquals("$site/report.pdf", sent["url"])
        assertEquals("Mine.pdf", sent["name"])
        assertEquals("$site/one?x=1", sent["referer"])
        assertEquals(false, sent["private"])
        assertTrue("Mozilla" in sent["userAgent"].toString())
        assertTrue(shown(written("Added to downloads")))
        assertEquals("the page stays", "$site/one?x=1", url())
    }

    @Test fun anAppWarnsAndBackSavesNothing() {
        files()
        page("/one", "<a id=a href='/get' style='display:block;padding:40px'>Game</a>")
        open("/one")
        tapPage("#a")
        assertTrue(shown(written("Download this app\\?")))
        assertTrue(shown(written("Game one\\.apk")))
        assertTrue(shown(written(".*harm your phone.*")))
        assertTrue(device.hasObject(written("Download anyway")))
        device.pressBack()
        assertTrue(device.wait(Until.gone(written("Download this app\\?")), 4000) == true)
        assertEquals("$site/one", url())
        assertTrue(confirmed.isEmpty())
        tapPage("#a")
        find(written("Download anyway")).click()
        waitFor("the app") { confirmed.size == 1 }
        assertEquals("Game one.apk", confirmed.single()["name"])
    }

    @Test fun aFileInANewWindowLeavesNoEmptyTab() {
        files()
        page("/one", "<a id=a href='/report.pdf' target=_blank style='display:block;padding:40px'>Report</a>")
        open("/one")
        tapPage("#a")
        assertTrue(shown(written(fileSheet)))
        SystemClock.sleep(1200)
        assertEquals("$site/one", url())
        assertEquals(0, main { (browser as BrowserWindow).session.behind.size })
        find(save).click()
        waitFor("the file") { confirmed.size == 1 }
        assertEquals("$site/one", confirmed.single()["referer"])
        tabs(1)
    }

    @Test fun theSheetStaysWhenThePageMovesOn() {
        files()
        page("/one", "<a id=a href='/report.pdf' onclick=\"setTimeout(()=>location='/two',1200)\" style='display:block;padding:40px'>Report</a>")
        open("/one")
        tapPage("#a")
        assertTrue(shown(written(fileSheet)))
        waitFor("the thank-you page") { url() == "$site/two" }
        SystemClock.sleep(500)
        find(save).click()
        waitFor("the file") { confirmed.size == 1 }
        assertEquals("$site/one", confirmed.single()["referer"])
    }

    @Test fun aSiteThatWantsNoNameIsNotNamed() {
        files()
        page("/one", "<a id=a rel=noreferrer href='/report.pdf' style='display:block;padding:40px'>Report</a>")
        open("/one")
        tapPage("#a")
        find(save).click()
        waitFor("the file") { confirmed.size == 1 }
        assertNull(confirmed.single()["referer"])
        assertTrue(shown(written("Added to downloads")))
        main { (browser as BrowserWindow).go("https://other.example.org/report.pdf") }
        find(save).click()
        waitFor("the typed file") { confirmed.size == 2 }
        assertNull("the page before a typed address is nobody's business", confirmed.last()["referer"])
    }

    @Test fun aSavedFileCanBeSavedAgain() {
        files()
        queue = { if (it["again"] == true) mapOf("status" to "added") else mapOf("status" to "exists", "name" to "report.pdf") }
        page("/one", "<a id=a href='/report.pdf' style='display:block;padding:40px'>Report</a>")
        open("/one")
        tapPage("#a")
        find(save).click()
        assertTrue(shown(written("Open")))
        find(written("Download again")).click()
        assertTrue(shown(written("Added to downloads")))
        assertEquals(listOf(false, true), confirmed.map { it["again"] })
    }

    @Test fun aFileTheSiteStartsAsksOncePerTouch() {
        files()
        page("/one", "<p>Page one</p>")
        open("/one")
        js("location='$site/report.pdf'")
        assertTrue(shown(written(fileSheet)))
        device.pressBack()
        assertTrue(device.wait(Until.gone(written(fileSheet)), 4000) == true)
        js("location='$site/get'")
        SystemClock.sleep(1200)
        assertFalse("not a second time by itself", device.hasObject(written("Download this app\\?")))
    }

    @Test fun aTypedAddressOfAFileStaysAtHome() {
        files()
        open("/one")
        main { (browser as BrowserWindow).run { newTab(); go("$site/report.pdf") } }
        assertTrue(shown(written(fileSheet)))
        device.pressBack()
        assertTrue(device.wait(Until.gone(written(fileSheet)), 4000) == true)
        assertTrue(main { browser.isShowing() })
        assertTrue("Home is behind it", main { (browser as BrowserWindow).current!!.home })
    }

    @Test fun whatCannotBeSavedSaysWhy() {
        files()
        page("/one", "<div id=a onclick=\"let l=document.createElement('a');l.href=window.URL.createObjectURL(new Blob(['hi']));l.download='a.txt';l.click()\" style='padding:40px'>Make</div>" +
            "<form method=post action='/get'><button id=b style='padding:40px'>Send</button></form>")
        open("/one")
        tapPage("#a")
        assertTrue(shown(written("This page makes the file itself.*")))
        tapPage("#b")
        assertTrue(shown(written("This file is the answer to a form.*")))
        assertFalse(device.hasObject(written("Download this.*")))
    }

    @Test fun aFormInAHiddenFrameSaysWhyToo() {
        files()
        page("/one", "<iframe name=f style='display:none'></iframe><form method=post action='/get' target=f><button id=b style='padding:40px'>Send</button></form>")
        open("/one")
        tapPage("#b")
        assertTrue(shown(written("This file is the answer to a form.*")))
        assertFalse(device.hasObject(written("Download this.*")))
    }

    /** A page may ask the same address how its form is doing. */
    @Test fun aQuestionAboutAFormDoesNotHideIt() {
        files()
        val before = BrowserFixture.answer
        BrowserFixture.answer = { url -> if ("/get" in url && requests.none { "/get" in it }) before!!(url).also { SystemClock.sleep(1500) } else before!!(url) }
        page("/one", "<iframe name=f style='display:none'></iframe><form method=post action='/get' target=f onsubmit=\"setTimeout(()=>fetch('/get'),400)\"><button id=b style='padding:40px'>Send</button></form>")
        open("/one")
        tapPage("#b")
        waitFor("the question") { requests.count { "/get" in it } == 2 }
        assertFalse("before the answer", device.hasObject(written("This file is the answer to a form.*")))
        assertTrue(shown(written("This file is the answer to a form.*")))
        assertFalse(device.hasObject(written("Download this.*")))
    }

    @Test fun aRefusedDownloadKeepsTheSheet() {
        page("/one", video.format("first"))
        queue = { if (it["again"] == true) mapOf("status" to "added") else mapOf("status" to "exists", "name" to "Harbour ferries.mp4") }
        open("/one")
        hold(spot("video"))
        find(confirm).click()
        find(written("Download again")).click()
        assertTrue(shown(written("Added to downloads")))
        assertEquals(listOf(false, true), confirmed.map { it["again"] })
    }
}
