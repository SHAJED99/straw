package io.github.shajed99.straw.browser

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.net.Uri
import android.net.http.SslError
import android.os.Message
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.webkit.*
import androidx.webkit.Navigation
import androidx.webkit.NavigationListener
import androidx.webkit.Page
import androidx.webkit.ScriptHandler
import androidx.webkit.WebSettingsCompat
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import org.json.JSONArray
import java.io.ByteArrayInputStream

/** Tests answer page requests here, so they need no network. Always null in the app. */
internal object BrowserFixture {
    @Volatile var answer: ((String) -> WebResourceResponse?)? = null
}

/** A video the user asked to save: the [page] to look up, the [files] of the pressed or playing video, or both. */
internal class Offer(val page: String?, val files: List<BrowserSource>, val seconds: Long?, val pageFirst: Boolean = false)

/** alert(), confirm(), prompt() or "leave this page?" of a page. Exactly one of the answers must be given. */
internal class PageQuestion(
    /** Null for a frame without an address of its own. */
    val site: String?,
    val text: String, val kind: Kind, val initial: String, private val result: JsResult,
    /** Ends all further messages of this page. Offered when it keeps asking. */
    val silence: (() -> Unit)?,
    private val refused: () -> Unit = {},
) {
    enum class Kind { Alert, Confirm, Prompt, Leave }
    private var open = true
    fun yes(text: String = "") { if (open) { open = false; (result as? JsPromptResult)?.confirm(text) ?: result.confirm() } }
    fun no() { if (open) { open = false; result.cancel(); refused() } }
}

/** What a tab needs from the window around it. */
internal interface TabHost {
    /** The browser is on screen, not behind Downloads. */
    val visible: Boolean
    /** The setting for tabs in which the user chose nothing else. */
    val desktopSites: Boolean get() = false
    val ads: AdBlocker? get() = null
    /** The tab is on screen with its page, not with the start page. */
    fun isShown(tab: BrowserTab): Boolean
    fun isCurrent(tab: BrowserTab): Boolean
    fun isOpen(tab: BrowserTab): Boolean
    /** Something a screen may show has changed. */
    fun changed(tab: BrowserTab)
    /** Another document replaced the page, so a sheet about it must close. */
    fun replaced(tab: BrowserTab)
    fun visited(tab: BrowserTab, url: String)
    fun message(text: String)
    /** A new tab for a link the user tapped, or null when none may open. It may stay behind until [arrived]. */
    fun popup(from: BrowserTab): BrowserTab?
    /** The new tab opens a page, not an advert, so it can be shown. */
    fun arrived(tab: BrowserTab) {}
    /** An advert wanted to take the place of the page, or to open as [tab], which now has nothing to show. */
    fun refused(tab: BrowserTab, url: String) {}
    fun close(tab: BrowserTab)
    fun offer(tab: BrowserTab, offer: Offer)
    /** The page offers a file that is no video. */
    fun file(tab: BrowserTab, file: LinkedFile) = message("Straw can't save this file. It saves videos and their sound.")
    /** The new [tab] brought only a file, so it closes. */
    fun onlyFile(tab: BrowserTab) = close(tab)
    /** A media file the site wants to download by itself. */
    fun canOffer(tab: BrowserTab): Boolean
    fun enterFullScreen(tab: BrowserTab, view: View, callback: WebChromeClient.CustomViewCallback)
    fun exitFullScreen(tab: BrowserTab)
    fun touched(tab: BrowserTab)
    fun scrolled(tab: BrowserTab, y: Int, before: Int) {}
    /** A link was held. False leaves it to the page. */
    fun held(tab: BrowserTab, link: String): Boolean = false
    /** The page's process died. */
    fun lost(tab: BrowserTab)
    /** The page asks for files to upload. False when nothing can be chosen here. */
    fun chooseFiles(tab: BrowserTab, params: WebChromeClient.FileChooserParams, done: (Array<Uri>?) -> Unit): Boolean = false
    /** The page shows a message, asks a question or for a text. False leaves it to Android. */
    fun asks(tab: BrowserTab, question: PageQuestion): Boolean = false
    fun icon(tab: BrowserTab, picture: Bitmap) {}
}

/** One page with its WebView, the media found on it and its request details. Lives as long as the tab. */
@SuppressLint("SetJavaScriptEnabled", "ClickableViewAccessibility")
internal class BrowserTab(context: Context, val privateTab: Boolean, profile: String?, private val host: TabHost) {
    val id = nextId++
    val web = WebView(context)
    private val mobileUA: String
    val sources = linkedMapOf<String, BrowserSource>()
    private val playlists = mutableMapOf<String, PlaylistRequest>()
    /** The last page of a normal tab that loaded; saved for the next start. */
    var sessionUrl: String? = null
    /** Restored but not contacted yet. Loaded when the tab is chosen. */
    var deferredPage: String? = null
    var desktop = false
        private set
    /** Whether the page now here was opened that way. */
    private var pageDesktop = false
    val showsDesktop get() = chosen ?: if (pageUrl == null) desktop else pageDesktop
    /** The choice from the menu until a page starts with it, so a second tap undoes the first. */
    private var chosen: Boolean? = null
    /** What the user chose for this tab in the menu. Null follows the setting. */
    private var ownDesktop: Boolean? = null
    private var wideView: ScriptHandler? = null
    /** The playback speed the page accepted. A new page starts at the normal one. */
    var speed: String? = null
        private set
    var home = true
    /** The start page was opened over the page: Back returns to it. */
    var returnFromHome = false
    /** The user went back from the first page to the start page: Forward returns to it. */
    var pageAhead = false
    /** A new address was opened with a page still ahead. As in any browser, what was ahead is gone. */
    private var startsOver = false
    val canGoBack get() = !startsOver && web.canGoBack()
    val canGoForward get() = !startsOver && web.canGoForward()
    var error: String? = null
        private set
    var loadFailed = false
        private set
    /** The tab whose link opened this one; it comes back when a pop-up closes itself. */
    var opener: BrowserTab? = null
    /** A page opened this tab and nothing has come into it yet. */
    @Volatile var waiting = false
        private set
    /** The user asked for the page on its way, so it opens also when it is an advert. */
    @Volatile private var wanted = false
    private var upgraded: String? = null
    private var pageUrl: String? = null
    /** The address the page itself was asked from last. */
    @Volatile private var asked: String? = null
    /** The page that sent the user to [asked], as far as it wants to be named. Empty: not at all. Null: nothing was asked. */
    @Volatile private var askedFrom: String? = null
    /** A page or frame that was asked for: the page then on its way ([documents]), and who asked, empty when it did not want to be named. */
    private class Asked(val document: Int, val from: String, val frame: Boolean)
    private val askedFor: MutableMap<String, Asked> = java.util.Collections.synchronizedMap(LinkedHashMap())
    /** The user opened the last of them, also without a touch. */
    @Volatile private var opened = false
    /** The same when a form sent it. Asked for again without the form, it would be something else. */
    private val posted: MutableSet<String> = java.util.Collections.synchronizedSet(LinkedHashSet())
    /** The site of the page, for the threads that load its parts. Before the first page, the one that opened this tab. */
    @Volatile private var site: String? = null
    /** The site of the page on its way. It can ask for its parts before Android says that it started. */
    @Volatile private var coming: String? = null
    /** The site that [coming] replaces when it had not started yet itself. */
    @Volatile private var overtaken: String? = null
    private var refused = 0
    /** Questions since the user last touched the page; negative when they want no more from [silenced]. */
    private var questions = 0
    private var questionsAt = 0L
    private var silenced: String? = null
    /** The user went somewhere: the next page may ask again. */
    fun listenAgain() {
        questions = 0
        offeredFor = -1
    }
    /** Opens [url]. With [startOver] the pages this tab had before can no longer be reached. */
    fun load(url: String, startOver: Boolean = false) {
        startsOver = startOver && web.url != null
        listenAgain()
        wanted = true
        web.loadUrl(url)
    }
    fun stop() {
        startsOver = false
        stays()
        web.stopLoading()
    }
    /** Only the start page, with no page to lose. */
    val isEmpty get() = home && !returnFromHome && !pageAhead && deferredPage == null && !web.canGoBack()
    /** One sheet for each touch, so a page cannot open it again and again. */
    private var offeredFor = -1L
    /** Where the last full load ended, after redirects. */
    private var landedUrl: String? = null
    private val seenAt = mutableMapOf<String, Long>()
    /** Seen around a change of video, so they may belong to the one before. Never chosen by themselves. */
    private val uncertain = mutableSetOf<String>()
    var preview: Bitmap? = null
        private set
    /** What is known about a page that Android keeps in memory. It asks for nothing when it comes back. */
    private class Kept(val sources: Map<String, BrowserSource>, val playlists: Map<String, PlaylistRequest>, val seenAt: Map<String, Long>,
        val uncertain: Set<String>, val speed: String?, val desktop: Boolean, val landedUrl: String?)
    private val kept = LinkedHashMap<Page, Kept>()
    private val keeps = !privateTab && keepsPages && !context.getSystemService(android.app.ActivityManager::class.java).isLowRamDevice
    /** The page on screen, as Android names it. Only where pages are kept. */
    private var here: Page? = null
    /** The page that starts now comes from memory. */
    private var returning: Kept? = null
    /** Of a page that failed to open when the one before was still here. */
    private var leaving: Kept? = null
    /** The page on screen must not be kept either; the next one may. */
    private var forgotten = false
    /** Media asked for as a page of its own, with the request's details. Not of the page on screen, unless it turns out to be a file. */
    private val ownPages = mutableMapOf<BrowserSource, Map<String, String>>()
    /** The page ([generation]) on which history was cleared. It is not written down again. */
    private var unwritten = -1
    fun forgetHistory() {
        sessionUrl = null
        unwritten = generation
        web.clearHistory()
    }
    private fun keep() = Kept(sources.toMap(), playlists.toMap(), seenAt.toMap(),
        // What came since the next page was asked for may already be that one's.
        uncertain + early.map { it.source.url }, speed, pageDesktop, landedUrl)
    /** Counts documents: an answer for an earlier one is dropped. */
    @Volatile var generation = 0
        private set
    /** Counts videos inside one document, for pages that change them without loading. */
    @Volatile private var part = 0
    /** Counts the pages asked for. [document] is the one that has started; a later one is still on its way. */
    private val documents = java.util.concurrent.atomic.AtomicInteger()
    private var document = 0
    /** Asked for after a page was requested and before Android said that it started: probably its own. */
    private class Early(val document: Int, val source: BrowserSource, val headers: Map<String, String>, val again: Boolean)
    private val early = mutableListOf<Early>()
    /** The site before this page. What it still asked for at the end must not count for this one. */
    private var leftHost: String? = null
    /** The page (its [generation]) that came with another look and still must be shown whole. */
    private var fitPage = -1
    private var overVideo = false
    private var lastTouch = 0L
    private val talking get() = web.context.getSystemService(android.view.accessibility.AccessibilityManager::class.java).isTouchExplorationEnabled
    /** A finger rests on the page and has not moved. */
    private var resting = false
    private val slop = android.view.ViewConfiguration.get(context).scaledTouchSlop
    /** The address the site answered with an error (HTTP 404), and what to say, until its page starts. */
    private var refusal: Pair<String, String>? = null
    /** The page waits for files the user is choosing. */
    private var upload: ValueCallback<Array<Uri>>? = null
    private var x = 0f
    private var y = 0f

    val url: String? get() = deferredPage ?: web.url
    /** The address of what is on screen, not of a page that is still on its way. */
    val shownUrl: String? get() = deferredPage ?: if (loadFailed) web.url else pageUrl ?: web.url
    /** What to load again when the page's process is gone. Its WebView is not asked any more. */
    val lostPage: String? get() = deferredPage ?: pageUrl?.takeIf { BrowserSource.page(it) != null } ?: sessionUrl
    /** Null for a page that could not load: its title would be that of Android's error page. */
    val title: String? get() = web.title?.takeIf { it.isNotBlank() && deferredPage == null && !loadFailed }
    val loading get() = !home && web.progress < 100
    /** How many videos the old browser's button announces. */
    val mediaCount get() = if (BrowserSource.videoPage(web.url) != null) 1 else BrowserSource.count(sources.values)
    /** The page's address before a redirect. After a move inside the page it may be the previous video's. */
    val askedAddress get() = if (web.url == landedUrl) BrowserSource.lookupPage(web.originalUrl) else null
    fun playlist(url: String) = playlists[url]

    init {
        if (privateTab) {
            WebViewCompat.setProfile(web, requireNotNull(profile))
            WebViewCompat.getProfile(web).cookieManager.setAcceptCookie(false)
        } else {
            CookieManager.getInstance().apply {
                setAcceptCookie(true)
                setAcceptThirdPartyCookies(web, false)
            }
        }
        mobileUA = web.settings.userAgentString
        web.settings.apply {
            allowFileAccess = false
            allowContentAccess = false
            mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
            safeBrowsingEnabled = true
            javaScriptCanOpenWindowsAutomatically = false
            setSupportMultipleWindows(true)
            mediaPlaybackRequiresUserGesture = true
            cacheMode = if (privateTab) WebSettings.LOAD_NO_CACHE else WebSettings.LOAD_DEFAULT
            domStorageEnabled = true
            javaScriptEnabled = true
            builtInZoomControls = true
            displayZoomControls = false
        }
        host.ads?.let {
            (if (privateTab) WebViewCompat.getProfile(web).serviceWorkerController else ServiceWorkerController.getInstance()).run {
                setServiceWorkerClient(it.worker(privateTab))
                serviceWorkerWebSettings.allowFileAccess = false
                serviceWorkerWebSettings.allowContentAccess = false
            }
        }
        if (keeps) keepPages()
        if (WebViewFeature.isFeatureSupported(WebViewFeature.NAVIGATION_LISTENER)) follow()
        followDesktopSetting()
        web.importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS
        web.setOnScrollChangeListener { _, _, y, _, old -> if (host.isCurrent(this) && !home) host.scrolled(this, y, old) }
        web.setOnTouchListener { _, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    host.touched(this)
                    wanted = false
                    fitPage = -1
                    x = event.x
                    y = event.y
                    overVideo = false
                    resting = true
                    val touch = event.downTime
                    lastTouch = touch
                    // The page is asked only for a finger that stays, just before Android calls it a long press.
                    web.postDelayed({
                        if (resting && lastTouch == touch) web.evaluateJavascript(mediaProbe(true, x / web.width.coerceAtLeast(1), y / web.height.coerceAtLeast(1))) { result ->
                            if (lastTouch == touch) overVideo = result != null && result.startsWith("[") && !result.startsWith("[\"miss\"")
                        }
                    }, 120)
                }
                MotionEvent.ACTION_MOVE -> if (maxOf(kotlin.math.abs(event.x - x), kotlin.math.abs(event.y - y)) > slop) resting = false
                else -> resting = false
            }
            false
        }
        web.setOnKeyListener { _, _, event ->
            if (event.action == android.view.KeyEvent.ACTION_DOWN) lastTouch = event.eventTime
            false
        }
        web.setOnLongClickListener {
            val hit = web.hitTestResult
            val file = hit.extra?.let { BrowserSource.detect(it) }
            val link = hit.extra?.takeIf { hit.type == WebView.HitTestResult.SRC_ANCHOR_TYPE }
            if (file != null) {
                offer(null, listOf(file), null, generation)
                true
            } else if (overVideo && hit.type == WebView.HitTestResult.UNKNOWN_TYPE) {
                scan(true)
                true
            } else if (hit.type == WebView.HitTestResult.SRC_IMAGE_ANCHOR_TYPE) {
                // For a picture inside a link the result names the picture; the link comes later.
                val id = generation
                web.requestFocusNodeHref(android.os.Handler(android.os.Looper.getMainLooper()) { m ->
                    m.data.getString("url")?.let { if (id == generation && host.isShown(this)) host.held(this, it) }
                    true
                }.obtainMessage())
                true
            } else link != null && host.held(this, link)
        }
        web.webChromeClient = Chrome()
        web.webViewClient = Client()
        web.setDownloadListener { url, agent, disposition, type, length ->
            // Closed, but kept for Undo: nobody waits for its file.
            if (!host.isOpen(this)) return@setDownloadListener
            startsOver = false // A file replaces no page.
            // Android asks for some files without a word, and tells only the first address of a redirect. Then the site
            // is all that is sure, unless something here did not want to be named. An address the user typed has no page before it.
            val recent = synchronized(askedFor) { askedFor.filterValues { it.document == documents.get() } }
            val named = recent[url]?.from ?: askedFrom ?: BrowserSource.page(pageUrl)
                ?.takeUnless { wanted || recent.values.any { it.frame && it.from.isEmpty() } }?.let { "https://${it.rawAuthority}/" }
            val inFrame = askedFor.remove(url)?.frame == true
            askedFrom = null
            // The file of a hidden frame says nothing about another page on its way.
            if (!inFrame) stays()
            val from = opener?.takeIf { isBlank && host.isOpen(it) }
            if (from == null) arrive()
            // The new window has nothing to show: the file belongs to the page with the link. Not from inside its own callback.
            else main.post { if (isBlank && host.isOpen(this)) { waiting = false; host.onlyFile(this) } }
            // Only the user opens a window.
            val byUser = opened || from != null
            opened = false
            val offered = { (from ?: this).offered(url, url in posted, byUser, disposition, type, length, agent, named) }
            if (from == null) offered() else main.post { if (host.isOpen(from)) offered() }
        }
    }

    /** Back and Forward show a page as it was left instead of loading it again. A new look or script makes Android drop them. */
    @androidx.annotation.OptIn(WebSettingsCompat.ExperimentalBackForwardCacheSettings::class)
    private fun keepPages() {
        WebSettingsCompat.setBackForwardCacheEnabled(web.settings, true)
        WebSettingsCompat.getBackForwardCacheSettings(web.settings).run {
            maxPagesInCache = KEPT_PAGES
            timeoutSeconds = KEPT_SECONDS
        }
    }

    /** Called at once, so that it comes before onPageStarted. */
    private fun follow() {
        WebViewCompat.addNavigationListener(web, { it.run() }, object : NavigationListener {
            override fun onNavigationStarted(navigation: Navigation) {
                // Answered only after the page is gone, a newer WebView would never ask for files again.
                if (navigation.isSameDocument) return
                leaving = null
                endUpload()
            }
            override fun onNavigationCompleted(navigation: Navigation) {
                if (!keeps || !navigation.didCommit() || navigation.isSameDocument) return
                val page = navigation.page
                here?.takeIf { it !== page && !forgotten }?.let { kept[it] = leaving ?: keep() }
                leaving = null
                if (forgotten) { forgotten = false; WebSettingsCompat.setBackForwardCacheEnabled(web.settings, true) }
                returning = page?.let { kept.remove(it) }
                here = page
            }
            override fun onPageDeleted(page: Page) {
                kept.remove(page)
                if (here === page) here = null
            }
        })
    }

    /** The user cleared what the pages know, or changed what they may load: Back loads them again. */
    fun forgetPages() {
        if (!keeps || destroyed) return
        kept.clear()
        // Android has no word for it, but drops them all when this is off. On again when the page here has gone.
        forgotten = web.url != null
        WebSettingsCompat.setBackForwardCacheEnabled(web.settings, false)
        if (!forgotten) WebSettingsCompat.setBackForwardCacheEnabled(web.settings, true)
    }

    /** The site wants to download [url], which this page or a window it opened asked for. */
    private fun offered(url: String, fromForm: Boolean, byUser: Boolean, disposition: String?, type: String?, length: Long, agent: String?, page: String?) {
        val media = BrowserSource.detect(url)
        media?.let { m -> ownPages.entries.firstOrNull { it.key.url == m.url }?.let { seen(it.key, it.value) } ?: add(generation, m) }
        if (!host.isShown(this)) return
        val address = BrowserSource.secure(url) ?: url
        if (media == null) when {
            fromForm -> return host.message("This file is the answer to a form. Straw can't save it.")
            BrowserSource.page(address) == null -> return host.message("This page makes the file itself. Straw can't save it.")
        }
        // TalkBack opens links without a touch.
        if (!host.canOffer(this) || offeredFor == lastTouch && !(talking && byUser)) return
        offeredFor = lastTouch
        if (media != null) return offer(null, listOf(media), null, generation)
        // The queue outlives the tab, so of a private page it learns nothing that the file's address does not say.
        val named = BrowserSource.page(page)?.let {
            if (!privateTab) page?.substringBefore('#') else "https://${it.rawAuthority}/".takeIf { _ -> it.host == BrowserSource.page(address)?.host }
        }
        host.file(this, LinkedFile.of(address, disposition, type, length, agent, named,
            android.webkit.MimeTypeMap.getSingleton()::getExtensionFromMimeType, android.webkit.MimeTypeMap.getSingleton()::hasExtension))
    }

    private inner class Chrome : WebChromeClient() {
        override fun onCreateWindow(view: WebView, isDialog: Boolean, isUserGesture: Boolean, resultMsg: Message): Boolean {
            // Only a user-initiated link may create a tab. Never launch an external app.
            val target = (if (isUserGesture) host.popup(this@BrowserTab) else null) ?: return false
            target.opener = this@BrowserTab
            target.site = site
            target.waiting = true
            target.watch()
            (resultMsg.obj as WebView.WebViewTransport).webView = target.web
            resultMsg.sendToTarget()
            return true
        }
        override fun onCloseWindow(window: WebView) {
            // Not from inside its own callback: closing destroys the WebView.
            main.post { host.close(this@BrowserTab) }
        }
        override fun onProgressChanged(view: WebView, value: Int) = host.changed(this@BrowserTab)
        override fun onReceivedTitle(view: WebView, title: String?) = host.changed(this@BrowserTab)
        override fun onShowCustomView(view: View, callback: CustomViewCallback) {
            if (host.isShown(this@BrowserTab)) host.enterFullScreen(this@BrowserTab, view, callback)
            else callback.onCustomViewHidden()
        }
        override fun onReceivedIcon(view: WebView, icon: Bitmap?) {
            if (icon != null && !privateTab && host.isOpen(this@BrowserTab)) host.icon(this@BrowserTab, icon)
        }

        override fun onShowFileChooser(view: WebView, done: ValueCallback<Array<Uri>>, params: FileChooserParams): Boolean {
            endUpload()
            if (!host.isShown(this@BrowserTab)) return false
            upload = done
            val opened = host.chooseFiles(this@BrowserTab, params) { files ->
                // Another page may be here by now. The one that asked got its answer when it left.
                if (upload === done) { upload = null; done.onReceiveValue(files) }
            }
            if (!opened && upload === done) upload = null
            return opened
        }

        override fun onPermissionRequest(request: PermissionRequest) {
            request.deny()
            val wants = request.resources.mapNotNull {
                when (it) {
                    PermissionRequest.RESOURCE_VIDEO_CAPTURE -> "the camera"
                    PermissionRequest.RESOURCE_AUDIO_CAPTURE -> "the microphone"
                    else -> null
                }
            }
            if (wants.isNotEmpty()) refuse(request.origin?.host, wants.joinToString(" and "))
        }
        override fun onGeolocationPermissionsShowPrompt(origin: String, callback: GeolocationPermissions.Callback) {
            callback.invoke(origin, false, false)
            refuse(Uri.parse(origin).host, "your location")
        }

        private fun ask(url: String?, text: String?, kind: PageQuestion.Kind, result: JsResult, initial: String? = null): Boolean {
            val here = BrowserSource.page(pageUrl)?.host
            // Not reset by a new document: a page that asks and reloads itself would never offer to stop.
            if (questionsAt != lastTouch && (questions >= 0 || here != silenced)) questions = 0
            questionsAt = lastTouch
            val leave = kind == PageQuestion.Kind.Leave
            // Silence must not keep the user on the page.
            if (!host.isShown(this@BrowserTab) || questions < 0) { if (leave) result.confirm() else result.cancel(); return true }
            val silence = if (!leave && ++questions > 2) ({ questions = -1; silenced = here }) else null
            return host.asks(this@BrowserTab, PageQuestion(BrowserSource.page(url)?.host?.removePrefix("www."),
                text.orEmpty().take(2000), kind, initial.orEmpty(), result, silence, refused = { if (leave) stays() }))
        }
        override fun onJsAlert(view: WebView, url: String?, text: String?, result: JsResult) = ask(url, text, PageQuestion.Kind.Alert, result)
        override fun onJsConfirm(view: WebView, url: String?, text: String?, result: JsResult) = ask(url, text, PageQuestion.Kind.Confirm, result)
        override fun onJsPrompt(view: WebView, url: String?, text: String?, initial: String?, result: JsPromptResult) =
            ask(url, text, PageQuestion.Kind.Prompt, result, initial)
        override fun onJsBeforeUnload(view: WebView, url: String?, text: String?, result: JsResult) =
            ask(url, "What you entered on this page may be lost.", PageQuestion.Kind.Leave, result)
        override fun onHideCustomView() = host.exitFullScreen(this@BrowserTab)
    }

    private inner class Client : WebViewClient() {
        override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
            val raw = request.url.toString()
            if (request.isForMainFrame && leadsToAdvert(request.url, if (request.isRedirect) site else coming ?: site)) {
                stays()
                // Not from inside its own callback: a tab without a page is destroyed.
                main.post { if (host.isOpen(this@BrowserTab)) host.refused(this@BrowserTab, raw) }
                return true
            }
            val secure = BrowserSource.secure(raw)
            // A site that sends https back to http would loop, so each redirect is upgraded once.
            if (secure != null && request.isForMainFrame && !(request.isRedirect && secure == upgraded)) {
                upgraded = secure
                arriveSoon(secure)
                view.loadUrl(secure)
                return true
            }
            val blocked = BrowserSource.page(raw) == null
            if (blocked && request.isForMainFrame && request.hasGesture() && (waiting || host.isCurrent(this@BrowserTab))) {
                host.message("This link needs another app. Only HTTPS pages open here.")
            }
            if (request.isForMainFrame) {
                // Only the first address of a redirect is asked for in shouldInterceptRequest.
                if (!blocked && request.isRedirect && coming != null) coming = BrowserSource.page(raw)?.host
                if (!blocked) arriveSoon(raw)
                // Nothing will ever come into the new tab. Not from inside its own callback.
                else if (waiting) { waiting = false; main.post { host.close(this@BrowserTab) } }
            }
            return blocked
        }

        override fun onPageStarted(view: WebView, url: String, favicon: Bitmap?) {
            val late = returning == null && isLate(url)
            // Android also says about:blank for a new window that is still waiting. It belongs to the page behind it.
            // Before [coming] goes: the threads that load parts read it first, so they never see only the old site.
            BrowserSource.page(url)?.let { site = it.host }
            if (!late) stays()
            val left = pageUrl
            val back = returning
            returning = null
            // It asked for nothing, and what another page on its way asked for is not its own.
            if (back != null) { asked = url; documents.incrementAndGet(); early.clear() }
            val newLook = back == null && left != null && pageDesktop != desktop
            pageDesktop = back?.desktop ?: desktop
            chosen = null
            widen()
            leftHost = BrowserSource.page(left)?.host
            askedFrom = null
            pageUrl = url
            landedUrl = if (back != null) back.landedUrl else url
            // The site's answer is known before its page starts. One for another address belongs to a page that never came.
            resetPage(refusal?.takeIf { back == null && it.first == url.substringBefore('#') }?.second)
            back?.let(::putBack)
            refusal = null
            fitPage = if (newLook) generation else -1
            document = documents.get()
            if (url != "about:blank") filled = true
            if (filled) arrive()
            // A live player of the page before asks for its list again and again.
            early.filter { it.document == document && (!it.again || BrowserSource.sameVideoPage(left, url)) }.forEach(::fromStart)
            early.clear()
            // Android does not say it for a page from memory.
            if (back != null) finished(url)
        }

        override fun doUpdateVisitedHistory(view: WebView, url: String, isReload: Boolean) {
            val before = pageUrl
            pageUrl = url
            // Android does not call a move inside the page a start.
            if (!isLate(url)) stays()
            if (startsOver) main.post {
                if (!startsOver || !host.isOpen(this@BrowserTab)) return@post
                startsOver = false
                web.clearHistory()
                host.changed(this@BrowserTab)
            }
            val moved = before != null && !BrowserSource.sameVideoPage(before, url)
            // Some sites answer 404 with a page that works. The answer was about the address before.
            if (!loadFailed && before != null && !BrowserSource.sameAddress(before, url)) error = null
            if (moved) dropOldSources()
            // A page can add addresses without loading again; the arrows must follow.
            else host.changed(this@BrowserTab)
        }

        override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse? {
            val id = generation
            val video = part
            val raw = request.url.toString()
            val page = if (request.isForMainFrame) documents.incrementAndGet() else documents.get()
            val address = BrowserSource.page(raw)
            fun header(name: String) = request.requestHeaders.entries.firstOrNull { it.key.equals(name, true) }?.value.orEmpty()
            if (request.isForMainFrame) {
                asked = raw
                overtaken = coming
                coming = address?.host
                askedFrom = header("Referer")
            }
            // Also a hidden frame, which many sites use for files.
            if (request.isForMainFrame || "text/html" in header("Accept")) {
                opened = request.hasGesture()
                if (askedFor.size > 30) askedFor.clear()
                askedFor[raw] = Asked(page, header("Referer"), !request.isForMainFrame)
                // Not for a script that asks how the form is doing.
                if (request.method == "GET") posted.remove(raw) else {
                    if (posted.size > 30) posted.clear()
                    posted += raw
                }
            }
            if (address == null) {
                return WebResourceResponse("text/plain", "utf-8", ByteArrayInputStream(byteArrayOf()))
            }
            // A form that opens a window: Android asks nothing before it sends one.
            if (request.isForMainFrame && waiting) {
                if (leadsToAdvert(request.url, site)) {
                    main.post { if (host.isOpen(this@BrowserTab)) host.refused(this@BrowserTab, raw) }
                    return AdBlocker.refusal()
                }
                main.post { arriveSoon(raw) }
            }
            // Before the search for media: an advert's clip is not a video of the page.
            val next = coming // Before [site], see onPageStarted.
            if (!request.isForMainFrame && host.ads?.blocks(request, site, next, privateTab) == true) return AdBlocker.refusal()
            if (request.method == "GET" && request.requestHeaders.keys.none { it.equals("Authorization", true) }) {
                BrowserSource.detect(raw)?.let { source ->
                    val headers = request.requestHeaders
                    main.post {
                        val again = source.url in sources
                        if (request.isForMainFrame && !again && pageUrl != null) return@post ownPages.set(source, headers)
                        if (id == generation) {
                            seen(source, headers)
                            if (video != part) uncertain += source.url
                        } else if (page == document && !request.isForMainFrame) fromStart(Early(page, source, headers, again))
                        // The next page is on its way. Its start clears what was seen before.
                        if (page > document && !request.isForMainFrame) {
                            early.removeAll { it.document != page }
                            if (early.size < 32) early += Early(page, source, headers, again)
                        }
                    }
                }
            }
            return BrowserFixture.answer?.invoke(raw)
        }

        override fun onPageCommitVisible(view: WebView, url: String) {
            // An older WebView cannot run it before the page.
            if (desktop && wideView == null) view.evaluateJavascript(WIDE_VIEW, null)
        }

        override fun onPageFinished(view: WebView, url: String) = finished(url)
        private fun finished(url: String) {
            followDesktopSetting()
            showWhole()
            // Also when the answer was no page (HTTP 204) and the old one stays.
            if (!loading) stays()
            if (url == due) { due = null; main.removeCallbacks(show) }
            upgraded = null
            refusal = null
            // An error answer without a page of its own: Android put its error page there.
            val id = generation
            if (error != null && !loadFailed) web.evaluateJavascript("location.protocol") {
                if (it == "\"chrome-error:\"" && id == generation && error != null) { loadFailed = true; host.changed(this@BrowserTab) }
            }
            if (error != null || url != web.url || !host.isOpen(this@BrowserTab)) return
            if (generation == unwritten) return
            if (!privateTab) sessionUrl = url.takeIf { BrowserSource.page(it) != null }
            host.visited(this@BrowserTab, url)
        }

        override fun onReceivedError(view: WebView, request: WebResourceRequest, err: WebResourceError) {
            if (request.isForMainFrame) { arrive(); resetPage("Could not load page.", unreachable = true) }
        }
        override fun onReceivedSslError(view: WebView, handler: SslErrorHandler, err: SslError) {
            handler.cancel()
            if (err.url == asked) arrive()
            if (err.url == asked) resetPage("This site's security certificate is not valid, so the page was not opened.", unreachable = true)
        }
        override fun onReceivedHttpError(view: WebView, request: WebResourceRequest, response: WebResourceResponse) {
            if (!request.isForMainFrame) return
            val url = request.url.toString().substringBefore('#')
            refusal = url to "Page unavailable (HTTP ${response.statusCode})."
            if (url == pageUrl?.substringBefore('#')) resetPage(refusal?.second)
        }
        override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean {
            host.lost(this@BrowserTab)
            return true
        }
    }

    /** No other page is on its way any more. */
    private fun stays() {
        wanted = false
        coming = null
        overtaken = null
    }
    /** Android says something about the page being left while the next one, of another site, already asks for its parts. */
    private fun isLate(url: String): Boolean {
        val next = coming ?: return false
        val host = BrowserSource.page(url)?.host ?: return false
        return host != next && (host == site || host == overtaken)
    }

    /**
     * A page can fill its new window itself, without an address and without a word from Android. An
     * empty one is not shown, because an advert may still come. It would hide the page and stop its video.
     */
    private fun watch(times: Int = 0) {
        main.postDelayed({
            // It may also come after the empty window had to be shown, or was closed and brought back.
            if (filled || destroyed) return@postDelayed
            web.evaluateJavascript("!!document.body && !!(document.body.innerText.trim() || document.querySelector('img,video,audio[controls],iframe,embed,object,canvas,svg,form,input:not([type=hidden]),textarea,select,button'))") {
                if (it == "true") { filled = true; arrive() }
            }
            watch(times + 1)
        }, if (times < 20) 500 else 3000)
    }

    /** A page is on its way. It may still lead to an advert, but a slow one must not look like a lost tap. */
    private fun arriveSoon(url: String) {
        if (!waiting) return
        if (due == null) main.postDelayed(show, 1500)
        due = url
    }
    private val show = Runnable { arrive() }
    /** The address a new window waits for. None when the answer was no page (HTTP 204). */
    private var due: String? = null

    /** Shows a new tab that a page opened. */
    private fun arrive() {
        if (!waiting) return
        waiting = false
        if (host.isOpen(this)) host.arrived(this)
    }

    /** Whether the page here, or the one that opened this tab, sends the user to an advert. */
    private fun leadsToAdvert(url: Uri, from: String?) =
        !wanted && from != null && host.ads?.blocksPage(url, from, privateTab) == true
    /** No page has come yet, so the tab is only the advert's. */
    val isBlank get() = !filled
    /** A page has started here, or the one that opened this tab has written into it. */
    private var filled = false

    private fun resetPage(problem: String? = null, unreachable: Boolean = false) {
        if (unreachable && here != null) leaving = leaving ?: keep()
        ownPages.clear()
        generation++
        sources.clear()
        seenAt.clear()
        uncertain.clear()
        playlists.clear()
        endUpload()
        error = problem
        speed = null
        loadFailed = unreachable
        host.replaced(this)
    }

    private fun putBack(page: Kept) {
        sources += page.sources
        playlists += page.playlists
        seenAt += page.seenAt
        uncertain += page.uncertain
        speed = page.speed
        host.changed(this)
    }

    /** A page that is gone needs no files any more. Each request must get exactly one answer. */
    private fun endUpload() { upload?.let { upload = null; it.onReceiveValue(null) } }

    /**
     * The page moved to another video without loading again. A stream seen just before the
     * address changed usually belongs to the new video, but only the user can tell. An open save
     * sheet keeps its own link.
     */
    private fun dropOldSources() {
        part++
        val limit = SystemClock.elapsedRealtime() - 2000
        val old = sources.keys.filter { (seenAt[it] ?: 0L) < limit }
        old.forEach { sources.remove(it); playlists.remove(it); seenAt.remove(it) }
        uncertain.clear()
        uncertain += sources.keys
        host.changed(this)
    }

    /** Says once per page that a request was refused. */
    private fun refuse(site: String?, what: String) {
        if (!host.isShown(this) || refused == generation) return
        refused = generation
        host.message("${site ?: "This site"} asked for $what. Straw does not share it.")
    }

    fun pause() {
        if (!home) eachPlayer("v.strawPlayed = !v.paused; v.pause()")
        web.onPause()
    }
    private fun eachPlayer(code: String) = web.evaluateJavascript("""
        [document, ...Array.from(document.querySelectorAll('iframe')).slice(0,8)
          .map(f=>f.contentDocument).filter(Boolean)].forEach(d=>
            d.querySelectorAll('video,audio').forEach(v=>{ $code }))
    """, null)
    /** An advert came between: what [pause] stopped goes on. */
    fun goOn() = eachPlayer("if (v.strawPlayed) v.play()")

    private var destroyed = false
    fun destroy() {
        destroyed = true
        generation++
        endUpload()
        (web.parent as? ViewGroup)?.removeView(web)
        web.destroy()
        preview = null
    }

    /** Loads the page of a restored tab; does nothing for the others. */
    fun loadDeferred() {
        deferredPage?.let { deferredPage = null; web.loadUrl(it) }
    }

    fun snapshot() {
        if (privateTab || home || web.width <= 0 || web.height <= 0) return
        val bitmap = Bitmap.createBitmap(PREVIEW_WIDTH, PREVIEW_HEIGHT, Bitmap.Config.RGB_565)
        val scale = PREVIEW_WIDTH.toFloat() / web.width
        web.draw(Canvas(bitmap).apply { scale(scale, scale); translate(-web.scrollX.toFloat(), -web.scrollY.toFloat()) })
        preview = bitmap
    }

    fun setDesktop(value: Boolean) {
        ownDesktop = value
        chosen = value
        dress(value)
        openAgain()
    }

    /** Takes the place of [lost]: what the user chose for that tab stays. */
    fun likeDesktop(lost: BrowserTab) {
        ownDesktop = lost.ownDesktop
        followDesktopSetting()
    }

    /**
     * Applies the setting, unless the user chose something else for this tab. A page already here
     * stays as it is, with whatever was typed into it; the next one has the new look. While a page
     * loads, a change would make Android start it again, so the setting waits until it is there.
     */
    fun followDesktopSetting() {
        fun wanted() = ownDesktop ?: host.desktopSites
        if (wanted() == desktop) return
        if (web.url == null) return dress(wanted())
        if (web.progress < 100) return followLater()
        val id = generation
        // The progress can say 100 while something is still on its way; the page itself knows.
        web.evaluateJavascript("document.readyState") {
            if (!host.isOpen(this) || wanted() == desktop) return@evaluateJavascript
            if (it == "\"complete\"" && id == generation && web.progress == 100) dress(wanted()) else followLater()
        }
    }
    /** Android does not always say when the last part of a page has come. */
    private fun followLater() {
        main.removeCallbacks(followSetting)
        main.postDelayed(followSetting, 500)
    }
    private val followSetting = Runnable { if (host.isCurrent(this) && host.visible) followDesktopSetting() }

    /**
     * Not with loadUrl: Android ignores that for an address with a # part, and it would replace the
     * result of a sent form. The page of a form stays as it is; the next page has the new look.
     */
    fun openAgain() {
        if (web.url != null) web.reload()
    }

    /**
     * Zooms out after [openAgain], because a page that loads again keeps the zoom of its other look.
     * Android ignores it until the page is drawn and does not say when that is, so it is asked for a
     * second, and only while the page is on screen. A touch ends it: the user may be zooming in.
     */
    fun showWhole(times: Int = 10) {
        if (fitPage != generation || loading || !host.isOpen(this) || !host.isShown(this)) return
        if (web.canZoomOut()) web.zoomBy(0.02f)
        if (times > 1) main.postDelayed({ showWhole(times - 1) }, 100) else fitPage = -1
    }

    private fun dress(value: Boolean) {
        desktop = value
        // Many sites do not ask what the browser is; they fit themselves to the width of the screen.
        wideView?.remove()
        wideView = if (value && WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT))
            WebViewCompat.addDocumentStartJavaScript(web, WIDE_VIEW, setOf("*")) else null
        web.settings.userAgentString = if (value) mobileUA.replace(Regex("Linux; Android[^)]*"), "X11; Linux x86_64")
            .replace(" Mobile", "") else mobileUA
        if (pageUrl == null) widen()
    }

    /** Changes the page on screen at once, so it waits for the next one ([onPageStarted][Client.onPageStarted]). */
    private fun widen() = web.settings.run {
        if (useWideViewPort != desktop) useWideViewPort = desktop
        if (loadWithOverviewMode != desktop) loadWithOverviewMode = desktop
    }

    /** Sets the speed of the page's video. [done] says whether the player accepted it. */
    fun setSpeed(rate: String, done: (Boolean) -> Unit) = web.evaluateJavascript("""
        (() => {
          const players = Array.from(document.querySelectorAll('video'));
          const v = players.find(v=>!v.paused) || (players.length===1 && players[0]);
          if (!v) return false;
          v.playbackRate = ${rate.toDouble()};
          return true;
        })()
    """) {
        if (it == "true") speed = rate
        done(it == "true")
    }

    /** The page asked for [source]. */
    private fun seen(source: BrowserSource, headers: Map<String, String>, title: String? = web.title) {
        add(generation, source)
        if (source.url !in sources || !host.isOpen(this)) return
        val context = PlaylistRequest.observed(source, web.url, headers, privateTab, title)
        if (context == null) playlists.remove(source.url) else playlists[source.url] = context
    }

    /** The page before, or a player inside it, may still have asked for it, unless the request names the new page or only its site. */
    private fun fromStart(e: Early) {
        // The title may still be that of the page before.
        seen(e.source, e.headers, null)
        val from = BrowserSource.page(e.headers.entries.firstOrNull { it.key.equals("Referer", true) }?.value)
        val own = when {
            from == null -> false
            // Only the site is named; the page before must be of another one.
            from.path.trim('/').isEmpty() && from.rawQuery == null -> from.host != leftHost && from.host == BrowserSource.page(pageUrl)?.host
            else -> BrowserSource.sameAddress(from.toString(), pageUrl.orEmpty())
        }
        if (leftHost != null && !own) uncertain += e.source.url
    }

    private fun add(id: Int, source: BrowserSource) {
        if (!host.isOpen(this) || error != null || generation != id || sources.size >= 32 && source.url !in sources) return
        seenAt[source.url] = SystemClock.elapsedRealtime()
        if (sources.putIfAbsent(source.url, source) == null) host.changed(this)
        else uncertain -= source.url // Asked for again, so the page still uses it.
    }

    /** "Scan for videos": offers the page's video, or loads a failed page again. */
    fun pick() {
        if (error != null) return web.reload()
        // Nothing has arrived yet. A sheet opened now would close again when the page appears.
        val id = generation
        if (pageUrl == null) {
            // The address was a file, so no page will ever arrive.
            if (sources.isNotEmpty()) return offer(null, BrowserSource.choices(sources.values), null, id)
            if (loading) return host.message("The page is still loading. Try again in a moment.")
        }
        var answered = false
        scan(false) { answered = true }
        // A page that is busy answers nothing, and a tap must never seem lost.
        main.postDelayed({
            if (!answered && id == generation && host.isShown(this)) host.message("The page is still loading. Try again in a moment.")
        }, 1500)
    }

    /** What it finds counts for this search only; [sources] holds what the page really asked for. */
    private fun scan(pressed: Boolean, answered: () -> Unit = {}) {
        val id = generation
        val video = part
        val px = x / web.width.coerceAtLeast(1)
        val py = y / web.height.coerceAtLeast(1)
        web.evaluateJavascript(mediaProbe(pressed, px, py)) { json ->
            answered()
            if (!host.isOpen(this) || id != generation || video != part || error != null) return@evaluateJavascript
            val data = runCatching { JSONArray(json) }.getOrNull() ?: JSONArray()
            val scope = data.optString(0)
            val found = (3 until minOf(35, data.length())).mapNotNull {
                BrowserSource.detect(data.optString(it))
            }.distinctBy { it.url }.filterNot(::isAdvert)
            if ( !host.isShown(this) || scope == "miss") return@evaluateJavascript
            if (scope == "protected") return@evaluateJavascript host.message("Protected video is unsupported.")
            val duration = data.optLong(1).takeIf { it > 0 }
            val page = BrowserSource.lookupPage(web.url)
            // These sites play from pieces that mean nothing alone; the page address is the video.
            val known = BrowserSource.videoPage(web.url) != null && found.isEmpty() && data.optInt(2) <= 1
            val exact = when {
                known -> emptyList()
                scope == "target" -> BrowserSource.choices(found)
                scope == "blob" && data.optInt(2) <= 1 ->
                    BrowserSource.choices(sources.values.filter { it.format in setOf("HLS", "DASH") })
                        .takeIf { it.size == 1 && it.single().url !in uncertain }.orEmpty()
                else -> emptyList()
            }
            if (known) return@evaluateJavascript offer(page, emptyList(), null, id)
            if (exact.isNotEmpty()) return@evaluateJavascript offer(page, exact, duration, id)
            web.evaluateJavascript(PageSearch.SCRIPT) { more ->
                if (!host.isShown(this) || id != generation || video != part || error != null) return@evaluateJavascript
                val all = BrowserSource.choices(found + sources.values + PageSearch.read(more).filterNot(::isAdvert)).filter { it.url != page }
                offer(page, all, null, id, pageFirst = true)
            }
        }
    }

    /** The page only names it, and its request was or would be refused. */
    private fun isAdvert(source: BrowserSource) = source.url !in sources && host.ads?.blocks(source.url, site, null, privateTab) == true

    private fun offer(page: String?, files: List<BrowserSource>, seconds: Long?, id: Int, pageFirst: Boolean = false) {
        if (!host.isShown(this) || generation != id) return
        if (page == null && files.isEmpty()) return host.message("No video found on this page. Start playing it, then scan again.")
        host.offer(this, Offer(page, files, seconds, pageFirst))
    }

    internal companion object {
        /** Not on an older WebView. There Back loads the page again. */
        val keepsPages by lazy {
            listOf(WebViewFeature.BACK_FORWARD_CACHE, WebViewFeature.BACK_FORWARD_CACHE_SETTINGS, WebViewFeature.NAVIGATION_LISTENER)
                .all(WebViewFeature::isFeatureSupported)
        }
        /** For each tab. A page in memory costs about as much as one on screen. */
        private const val KEPT_PAGES = 3
        private const val KEPT_SECONDS = 600L
        private var nextId = 1
        private const val PREVIEW_WIDTH = 160
        private const val PREVIEW_HEIGHT = 180
        /** Replaces the width a page asks for, now and when it asks again. */
        private const val WIDE_VIEW = """
            (() => {
              if (window !== top) return;
              const wide = 'width=1024';
              const fit = m => { if (/^viewport$/i.test(m.name) && m.content !== wide) m.content = wide; };
              new MutationObserver(all => all.forEach(r => r.type === 'attributes' ? r.target.nodeName === 'META' && fit(r.target)
                : r.addedNodes.forEach(n => n.nodeName === 'META' && fit(n))))
                .observe(document, {childList: true, subtree: true, attributes: true, attributeFilter: ['content']});
              document.querySelectorAll('meta').forEach(fit);
            })()
        """
        private val main = android.os.Handler(android.os.Looper.getMainLooper())
    }
}
