package io.github.shajed99.straw.browser

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.PersistableBundle
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.view.accessibility.AccessibilityManager
import android.webkit.CookieManager
import android.webkit.WebChromeClient
import android.webkit.WebStorage
import android.widget.FrameLayout
import android.widget.Toast
import androidx.activity.ComponentDialog
import androidx.activity.OnBackPressedCallback
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.ComposeView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.lifecycleScope
import androidx.webkit.WebStorageCompat
import androidx.webkit.WebViewFeature
import io.flutter.plugin.common.MethodChannel
import io.github.shajed99.straw.bridge.FolderPick
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/**
 * The browser window (docs/BROWSER-DESIGN.md). It owns the tabs and turns what they report into the
 * state that the Compose screens draw. The screens call back here and never touch a WebView.
 */
internal class BrowserWindow(
    private val owner: Activity,
    private val dark: () -> Boolean,
    private val showPrivate: () -> Boolean,
    /** Null in the share sheet's browser, which only returns the chosen address. */
    private val channel: MethodChannel?,
    private val folderPicker: ((Result<FolderPick?>) -> Unit) -> Unit = {},
    /** Opens the system file picker for a page. False when it cannot. */
    private val filePicker: (Intent, (Int, Intent?) -> Unit) -> Boolean = { _, _ -> false },
    private val wantsDesktop: () -> Boolean = { false },
) : ComponentDialog(owner, BrowserColors.window(dark())), TabHost, Browser {

    /** What the bars show about the current tab. Equal values are not drawn again. */
    @Immutable
    data class Bar(
        val host: String = "", val secret: Boolean = false, val home: Boolean = true,
        val loading: Boolean = false, val progress: Int = 0,
        val problem: String? = null, val unreachable: Boolean = false,
        val canBack: Boolean = false, val canForward: Boolean = false, /** Of the kind shown: normal or private. */ val tabs: Int = 1,
    )

    /** A screen or sheet above the page. */
    enum class Layer { Tabs, Menu, History, Bookmarks, Speed, ClearData }

    private val prefs = owner.getSharedPreferences("browser", 0)
    private val clipboard = owner.getSystemService(ClipboardManager::class.java)
    /** Whatever is copied from a private page, also by the page's own text menu. See [isSecretClip]. */
    private val clipNoted = ClipboardManager.OnPrimaryClipChangedListener {
        if (visible && secretShown) prefs.edit().putLong(SECRET_CLIP, clipboard.primaryClipDescription?.timestamp ?: 0).apply()
    }
    val store = BrowserStore(prefs)
    override val ads = AdBlocker(owner, store)
    val icons = SiteIcons(java.io.File(owner.filesDir, "site_icons"))
    internal val session by lazy {
        BrowserSession(context, store, this, channel != null, ::message, ::display) { exitFull(); if (!it.home) closeSheets() }
    }
    val tabs: List<BrowserTab> get() = session.tabs
    override val current: BrowserTab? get() = session.current
    val hasDownloads = channel != null
    val canBePrivate get() = session.canBePrivate

    var palette by mutableStateOf(BrowserColors(owner, dark()))
        private set
    var bar by mutableStateOf(Bar())
        private set
    var downloads by mutableIntStateOf(0)
        private set
    var running by mutableStateOf<Running?>(null)
        private set
    private var shownLayer by mutableStateOf<Layer?>(null)
    var layer: Layer?
        get() = shownLayer
        set(value) {
            // While the page is on screen, so the list shows what the user just saw.
            if (value == Layer.Tabs && shownLayer == null) current?.snapshot()
            shownLayer = value
        }
    var download by mutableStateOf<DownloadPanel?>(null)
        private set
    /** The sheet for a file that is no video. */
    var file by mutableStateOf<FilePanel?>(null)
    private var fileFrom: BrowserTab? = null
    /** A link that was held. */
    var held by mutableStateOf<String?>(null)
    /** A page waits for an answer. */
    var question by mutableStateOf<PageQuestion?>(null)
        private set
    /** The address field is open. */
    var typing by mutableStateOf(false)
    var fullscreen by mutableStateOf<View?>(null)
        private set
    /** Counts touches on a full-screen video, to show its buttons again. */
    var touches by mutableIntStateOf(0)
        private set
    /** Changes when the tabs or the stored pages did, so an open list is read again. */
    var changes by mutableIntStateOf(0)
        private set
    val snackbars = SnackbarHostState()
    /** What the address field holds, for the suggestions. */
    var typed by mutableStateOf("")
    /** A text to put in the address field. */
    var fill by mutableStateOf<String?>(null)
    /** Counts taps on Home while the start page is open: each one scrolls it to its top. */
    var homeTaps by mutableIntStateOf(0)
        private set
    var finding by mutableStateOf(false)
        private set
    /** Find in page: the match that is marked and how many there are. */
    var matches by mutableStateOf<Pair<Int, Int>?>(null)
        private set
    /** "Hold a video to download it", once for each installation. */
    var showTip by mutableStateOf(false)
        private set
    /** The share sheet's browser asks which address to return. */
    var choices by mutableStateOf<Choices?>(null)
    class Choices(val names: List<String>, val secret: Boolean, val pick: (Int) -> Unit)

    /** Holds the current tab's WebView. It outlives the Compose screen, so drawing never touches a page. */
    val stage = FrameLayout(context)

    private val handler = Handler(Looper.getMainLooper())
    private var fullCallback: WebChromeClient.CustomViewCallback? = null
    private var complete: ((Any?) -> Unit)? = null
    private var notice: Job? = null
    private var noticeIsSecret = false
    private val goBack = object : OnBackPressedCallback(true) { override fun handleOnBackPressed() = back() }

    init {
        window?.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
        // Not tied to the lifecycle, which ends each time the window is hidden.
        onBackPressedDispatcher.addCallback(goBack)
        setContentView(ComposeView(context).apply { setContent { BrowserScreen(this@BrowserWindow) } })
        setCanceledOnTouchOutside(false)
        // Escape would close the window behind our back; Android's Back comes through the callback above.
        setCancelable(false)
        paint()
        session.undoEnded = { undoNotice?.cancel() }
        session.privateEnded = ads::forgetPrivate
        clipboard.addPrimaryClipChangedListener(clipNoted)
    }
    private var undoNotice: Job? = null

    // The app's side

    override var selectedRequest: PlaylistRequest? = null
        private set
    override val inPrivateTab get() = if (isShowing) current?.privateTab == true else leftPrivate
    private var leftPrivate = false

    override fun open(page: String?, result: (Any?) -> Unit) {
        selectedRequest = null
        away = false
        show()
        window?.setLayout(-1, -1)
        session.start(page)
        complete = result
        resumePage()
    }

    override fun route(destination: String) {
        closeSheets()
        typing = false
        when {
            destination == "browser" -> session.startPage()
            BrowserSource.page(destination) != null -> session.openLink(destination)
            else -> leave(mapOf("route" to destination))
        }
    }

    fun leave(value: Any?) {
        if (isShowing) leftPrivate = current?.privateTab == true
        exitFull()
        closeSheets()
        typing = false
        pausePage()
        dismiss()
        val callback = complete
        complete = null
        callback?.invoke(value)
    }

    override fun showCount(count: Int, first: Running?) { downloads = count; running = first }
    override fun pausePage() {
        away = true
        session.finishClosing()
        current?.pause()
    }
    override fun resumePage() {
        away = false
        session.resume()
    }
    /** Another app or screen is in front, also while this window still exists. */
    private var away = false

    /** Android forgets the colours of the system bars each time the window is hidden. */
    override fun onStart() {
        super.onStart()
        // Each time the window is shown it has a new back dispatcher, and only a change makes the
        // callback register again. Android 15 also works without this; later ones may not.
        goBack.isEnabled = false
        goBack.isEnabled = true
        paint()
        protect()
    }

    override fun dispose() {
        leave(null)
        clipboard.removePrimaryClipChangedListener(clipNoted)
        handler.removeCallbacksAndMessages(null)
        stage.removeAllViews()
        session.dispose()
    }

    override fun restyle() {
        val night = dark()
        if (night == palette.dark) return
        palette = BrowserColors(owner, night)
        context.setTheme(BrowserColors.window(night))
        paint()
        // Sites that offer both looks read the theme from their view.
        tabs.forEach { it.web.dispatchConfigurationChanged(context.resources.configuration) }
    }

    /** The list of tabs shows the private group, which may be opened from a normal tab. */
    private var privateList = false
    /** Something private is on screen: a page or the list of private tabs. */
    val secretShown get() = bar.secret || privateList
    fun listsPrivate(on: Boolean) {
        privateList = on
        protect()
        paint()
    }

    override fun protect() {
        val secret = current?.privateTab == true || privateList
        window?.blockCapture(secret && !showPrivate())
        // Android saves a picture for the recent apps list. Private pages never belong there.
        if (Build.VERSION.SDK_INT >= 33) owner.setRecentsScreenshotEnabled(!secret)
    }

    @Suppress("DEPRECATION")
    private fun paint() {
        val secret = current?.privateTab == true || privateList
        val light = !palette.dark && !secret
        window?.apply {
            WindowCompat.setDecorFitsSystemWindows(this, false)
            statusBarColor = Color.TRANSPARENT
            // Android 8.0 cannot be trusted with dark buttons: a black bar with white ones.
            navigationBarColor = if (light && Build.VERSION.SDK_INT < 27) Color.BLACK else Color.TRANSPARENT
            if (Build.VERSION.SDK_INT >= 29) isNavigationBarContrastEnforced = false
            setBackgroundDrawable(android.graphics.drawable.ColorDrawable(if (secret) palette.privateBar else palette.page))
            WindowCompat.getInsetsController(this, decorView).apply {
                isAppearanceLightStatusBars = light
                isAppearanceLightNavigationBars = light && Build.VERSION.SDK_INT >= 27
            }
        }
    }

    // What the screens ask for

    private fun closeSheets() {
        held = null
        question?.no()
        question = null
        endFinding()
        choices = null
        layer = null
        closeDownload()
        file = null
    }

    fun back() {
        val tab = current ?: return leave(null)
        when {
            typing -> typing = false
            finding -> endFinding()
            fullscreen != null -> exitFull()
            download != null -> closeDownload()
            file != null -> file = null
            choices != null -> choices = null
            held != null -> held = null
            layer != null -> layer = null
            tab.home && tab.returnFromHome -> session.select(tab, false)
            !tab.home && tab.canGoBack -> { tab.listenAgain(); tab.web.goBack() }
            !tab.home -> if (session.leaveFirstPage(tab)) offerUndo()
            channel == null -> leave(null)
            else -> owner.moveTaskToBack(true)
        }
    }

    /** The arrow in the bar. Only Android's own Back leaves the app, also after a quick second tap. */
    fun backArrow() { if (current?.run { !home || returnFromHome } == true) back() }

    fun forward() {
        val tab = current ?: return
        if (tab.home && tab.pageAhead) session.select(tab, false)
        else if (!tab.home && tab.canGoForward) { tab.listenAgain(); tab.web.goForward() }
    }

    fun reload() { current?.listenAgain(); current?.run { if (web.progress < 100) stop() else web.reload() } }
    /** "Try again" on a page with an error, also while the rest of it still loads. */
    fun tryAgain() { current?.listenAgain(); current?.web?.reload() }
    /** "Scan for videos". A sheet that is open belongs to the page as it was. */
    fun scan() {
        closeDownload()
        current?.pick()
    }
    fun home() {
        if (bar.home) homeTaps++ else current?.let { session.goHome(it) }
    }
    fun select(tab: BrowserTab) {
        if (!isOpen(tab)) return
        layer = null
        session.select(tab)
    }
    fun newTab(secret: Boolean = current?.privateTab == true) { layer = null; session.add(secret) }
    /** The tab beside this one in its group. */
    fun swipe(step: Int) { session.beside(step)?.let { session.select(it) } }

    /** The full address, for the address field. */
    val address: String get() = current?.takeIf { !it.home }?.shownUrl.orEmpty()

    /** False when [text] is no address that can be opened. */
    fun go(text: String): Boolean {
        val url = BrowserSource.address(text) ?: return false.also { message("Enter a public HTTPS address.") }
        typing = false
        layer = null
        session.navigate(url)
        return true
    }

    fun changeFavourite(old: String?, new: String?) {
        store.changeFavourite(old, new)
        changes++
    }

    override fun message(text: String) = message(text, null) {}

    /** A short line above the bar. A new one replaces the old one. */
    fun message(text: String, action: String?, run: () -> Unit) {
        // A sheet would cover the line.
        if (!isShowing || busy && layer != Layer.Tabs) return Toast.makeText(context, text, Toast.LENGTH_SHORT).show()
        notice?.cancel()
        noticeIsSecret = current?.privateTab == true
        notice = lifecycleScope.launch {
            val answer = withTimeoutOrNull(noticeTime(if (action == null) 4000 else 5000).toLong()) {
                snackbars.showSnackbar(text, action, duration = SnackbarDuration.Indefinite)
            }
            if (answer == SnackbarResult.ActionPerformed) run()
        }
    }

    val usesScreenReader get() = context.getSystemService(AccessibilityManager::class.java).isTouchExplorationEnabled

    /** The clipboard is read only here, after a tap. */
    fun paste() {
        val text = context.getSystemService(ClipboardManager::class.java).primaryClip?.takeIf { it.itemCount > 0 }
            ?.getItemAt(0)?.coerceToText(context)?.toString()?.trim()
        if (text.isNullOrEmpty()) message("Nothing to paste.") else fill = text.take(2048)
    }

    fun titleOf(tab: BrowserTab) = if (tab.home) "Start page"
        else tab.title ?: tab.deferredPage?.let { store.titleOf(it) } ?: BrowserSource.page(tab.url)?.host ?: "Page"

    /** Keeps the list of tabs open. */
    fun closeTab(tab: BrowserTab) {
        var undo = false
        keepLayer { undo = session.closeWithUndo(tab) }
        if (undo) offerUndo() else handler.removeCallbacks(forget)
    }
    private fun offerUndo() {
        handler.removeCallbacks(forget)
        message("Tab closed", "Undo") { handler.removeCallbacks(forget); keepLayer { session.undo() } }
        undoNotice = notice
        handler.postDelayed(forget, noticeTime(5000) + 300L)
    }
    private val forget = Runnable { session.finishClosing() }
    fun closeAll(secret: Boolean) = keepLayer { session.closeAll(tabs.filter { it.privateTab == secret }) }
    private fun keepLayer(change: () -> Unit) {
        val open = layer
        change()
        layer = open
        changes++
    }

    fun openNew(url: String, secret: Boolean) { layer = null; session.add(secret, url) }
    /** A held link. Back in the new tab returns to the page it came from. */
    fun openLink(url: String, secret: Boolean) {
        val from = current
        layer = null
        session.add(secret, url)?.let { if (from?.privateTab == secret) it.opener = from }
    }

    fun toggleBookmark() {
        val tab = current?.takeIf { !it.privateTab } ?: return
        val url = tab.url ?: return
        val saved = store.isBookmarked(url)
        if (saved) store.removeBookmark(url) else store.bookmark(url, tab.title)
        changes++
        message(if (saved) "Bookmark removed" else "Bookmark saved")
    }
    fun remove(page: SavedPage, history: Boolean) {
        if (history) store.forget(page.url) else store.removeBookmark(page.url)
        changes++
    }
    fun rename(page: SavedPage, name: String) { store.renameBookmark(page.url, name); changes++ }
    fun clearSaved(history: Boolean) {
        if (history) {
            session.clearHistory()
            // Which sites have an icon tells where the user was.
            icons.clear((store.favourites + store.bookmarks.map { it.url }).mapNotNull { BrowserSource.page(it)?.host })
        } else store.clearBookmarks()
        changes++
    }

    fun sharePage() {
        val url = current?.takeIf { !it.privateTab }?.url ?: return
        owner.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, url), "Share page"))
    }

    fun setSpeed(rate: String) {
        current?.setSpeed(rate) { message(if (it) "$rate×" else "This player does not expose speed controls.") }
    }

    /** "Block ads on this site": null where there is nothing to choose. */
    val adsBlocked: Boolean? get() = current?.takeIf { !it.home }?.let { ads.blocksOn(it.shownUrl, it.privateTab) }
    fun blockAds(on: Boolean) {
        val tab = current ?: return
        ads.choose(tab.shownUrl, tab.privateTab, on)
        tab.listenAgain()
        if (!tab.privateTab) BrowserSession.forgetPages()
        tab.openAgain()
        val site = if (tab.privateTab) "this site" else bar.host
        message(if (on) "Ads are blocked on $site" else "Ads are allowed on $site")
    }

    fun clearSiteData() {
        icons.clear()
        store.blockAllAds()
        BrowserSession.forgetPages()
        // Again at the end: a page may have come meanwhile.
        val done = Runnable { BrowserSession.forgetPages(); message("Site data cleared") }
        if (WebViewFeature.isFeatureSupported(WebViewFeature.DELETE_BROWSING_DATA)) {
            WebStorageCompat.deleteBrowsingData(WebStorage.getInstance(), done)
        } else {
            current?.web?.clearCache(true)
            WebStorage.getInstance().deleteAllData()
            CookieManager.getInstance().removeAllCookies { done.run() }
        }
    }

    fun startFinding() {
        val tab = current?.takeIf { !it.home } ?: return
        tab.web.setFindListener { at, count, done -> if (done) matches = (if (count == 0) 0 else at + 1) to count }
        finding = true
    }
    fun find(text: String) {
        matches = null
        current?.web?.run { if (text.isEmpty()) clearMatches() else findAllAsync(text) }
    }
    fun findNext(forward: Boolean) { current?.web?.findNext(forward) }
    fun endFinding() {
        if (!finding) return
        finding = false
        matches = null
        current?.web?.run { clearMatches(); setFindListener(null) }
    }

    /** People who need more time to read can ask Android for it. */
    private fun noticeTime(millis: Int) = if (Build.VERSION.SDK_INT < 29) millis
        else context.getSystemService(AccessibilityManager::class.java).getRecommendedTimeoutMillis(millis,
            AccessibilityManager.FLAG_CONTENT_TEXT or AccessibilityManager.FLAG_CONTENT_CONTROLS)

    // The page and the bar

    private fun display(tab: BrowserTab) {
        typing = false
        // It may name the private page, or open it again.
        if (noticeIsSecret && !tab.privateTab) notice?.cancel()
        stage.removeAllViews()
        if (!tab.home) stage.addView(tab.web, -1, -1)
        protect()
        paint()
        refresh()
    }

    private fun refresh() {
        val tab = current ?: return
        val web = tab.web
        bar = Bar(
            host = if (tab.home) "" else BrowserSource.page(tab.shownUrl)?.host?.removePrefix("www.") ?: "Loading…",
            secret = tab.privateTab, home = tab.home,
            loading = tab.loading, progress = web.progress,
            problem = tab.error.takeIf { !tab.home }, unreachable = !tab.home && tab.loadFailed,
            canBack = !tab.home || tab.returnFromHome,
            canForward = if (tab.home) tab.pageAhead else tab.canGoForward,
            tabs = tabs.count { it.privateTab == tab.privateTab },
        )
        // Hides Android's own error page, also from screen readers.
        stage.visibility = if (bar.unreachable || tab.home) View.INVISIBLE else View.VISIBLE
        changes++
    }

    /** The first page the user really sees explains how to download from it. */
    private fun giveTip(tab: BrowserTab) {
        if (tipGiven || channel == null || !isShown(tab) || away || tab.error != null || busy || typing || finding || pageTyping || fullscreen != null) return
        tipGiven = true
        prefs.edit().putBoolean("scan_tip", true).apply()
        showTip = true
        handler.postDelayed(::endTip, noticeTime(8000).toLong())
    }
    fun endTip() { showTip = false }
    /** The page's own keyboard is open, and the bar is hidden. */
    var pageTyping = false
    private var tipGiven = prefs.getBoolean("scan_tip", false)

    override fun touched(tab: BrowserTab) { if (typing) typing = false }

    /** The sheet disappears at once; the second tap of a double tap on Download must not reach what is behind it. */
    private var addedAt = -1000L
    override fun dispatchTouchEvent(event: MotionEvent): Boolean {
        if (event.actionMasked == MotionEvent.ACTION_DOWN && SystemClock.uptimeMillis() < addedAt + 500) return true
        if (event.actionMasked == MotionEvent.ACTION_DOWN && fullscreen != null) touches++
        return super.dispatchTouchEvent(event)
    }

    // Full-screen video

    override fun enterFullScreen(tab: BrowserTab, view: View, callback: WebChromeClient.CustomViewCallback) {
        if (fullscreen != null) return callback.onCustomViewHidden()
        endFinding()
        fullCallback = callback
        fullscreen = view
        window?.let {
            cutout(it, true)
            WindowCompat.getInsetsController(it, it.decorView).apply {
                systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                hide(WindowInsetsCompat.Type.systemBars())
            }
        }
    }

    override fun exitFullScreen(tab: BrowserTab) { if (current === tab) exitFull() }
    fun exitFull() {
        val view = fullscreen ?: return
        fullscreen = null
        (view.parent as? ViewGroup)?.removeView(view)
        window?.let {
            cutout(it, false)
            WindowCompat.getInsetsController(it, it.decorView).show(WindowInsetsCompat.Type.systemBars())
        }
        fullCallback.also { fullCallback = null }?.onCustomViewHidden()
    }

    private fun cutout(window: android.view.Window, use: Boolean) {
        if (Build.VERSION.SDK_INT < 28) return
        window.attributes = window.attributes.apply {
            layoutInDisplayCutoutMode = if (use) WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
                else WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_DEFAULT
        }
    }

    // What the tabs ask for

    override val visible get() = isShowing && !away
    override val desktopSites get() = wantsDesktop()
    override fun isShown(tab: BrowserTab) = current === tab && !tab.home && isShowing
    override fun isCurrent(tab: BrowserTab) = current === tab
    override fun isOpen(tab: BrowserTab) = tab in session
    override fun changed(tab: BrowserTab) { if (current === tab) refresh() }
    override fun replaced(tab: BrowserTab) {
        if (current !== tab) return
        // What belongs to the page goes with it. Lists stay: a page that keeps loading must not close them.
        held = null
        question?.no()
        question = null
        choices = null
        endFinding()
        closeDownload()
        if (layer == Layer.Speed) layer = null
        refresh()
    }
    override fun visited(tab: BrowserTab, url: String) {
        session.visited(tab, url)
        giveTip(tab)
    }
    override fun close(tab: BrowserTab) {
        // A window can close itself right after its file.
        val kept = file.takeUnless { tab.privateTab && tab === fileFrom }
        session.close(tab)
        file = kept
    }
    override fun lost(tab: BrowserTab) {
        val shown = current === tab
        val kept = session.lost(tab)
        changes++
        if (shown) message(if (kept) "This page stopped working. Tap Forward to load it again." else "This page stopped working, so its tab was closed.")
    }
    override fun held(tab: BrowserTab, link: String): Boolean {
        val url = BrowserSource.secure(link) ?: link.takeIf { BrowserSource.page(it) != null } ?: return false
        if (busy) return false
        held = url
        return true
    }
    override fun chooseFiles(tab: BrowserTab, params: WebChromeClient.FileChooserParams, done: (Array<Uri>?) -> Unit): Boolean =
        filePicker(params.createIntent()) { code, data -> done(WebChromeClient.FileChooserParams.parseResult(code, data)) }
    override fun asks(tab: BrowserTab, question: PageQuestion): Boolean {
        this.question?.no()
        this.question = question
        return true
    }
    fun answered() { question = null }
    override fun icon(tab: BrowserTab, picture: Bitmap) {
        val host = BrowserSource.page(tab.shownUrl)?.host ?: return
        icons.keep(host, picture)
        changes++
    }

    fun copyLink(url: String) {
        val clip = ClipData.newPlainText("Link", url)
        // Keeps the address out of the clipboard's preview on Android 13 and later, and out of Straw's
        // own "Download copied link?", which would store it.
        if (bar.secret) markSecret(clip)
        clipboard.setPrimaryClip(clip)
        if (Build.VERSION.SDK_INT < 33) message("Link copied")
    }
    fun shareLink(url: String) =
        owner.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, url), "Share link"))
    override fun popup(from: BrowserTab): BrowserTab? {
        if (current !== from || !isShowing || busy || tabs.size >= BrowserSession.MAX_TABS) return null
        return session.addBehind(from.privateTab)
    }
    override fun arrived(tab: BrowserTab) {
        if (!session.bringIn(tab)) return
        // The user has gone on in the meantime: the page waits in the list of tabs.
        if (isInFront(tab.opener) && visible && !busy && !typing) session.select(tab, false)
        else { tab.pause(); refresh() }
    }
    /** Not when the user has gone from its page to Home. */
    private fun isInFront(tab: BrowserTab?) = tab != null && tab === current && !tab.home
    override fun refused(tab: BrowserTab, url: String) {
        val page = BrowserSource.secure(url) ?: url
        if (!tab.isBlank) return if (!isInFront(tab)) Unit else afterUndo("Ad page blocked") { if (isOpen(tab)) { select(tab); tab.load(page) } }
        val from = tab.opener
        val shown = isInFront(tab)
        closeEmpty(tab)
        // About a page that is not on screen there is nothing to say.
        if (!shown && !isInFront(from) || current?.privateTab != tab.privateTab) return
        afterUndo("Pop-up blocked") {
            session.add(tab.privateTab, page)?.let { if (from != null && isOpen(from)) it.opener = from }
        }
    }
    /** Closes a window that got no page. The user stays where they are, and the video behind it goes on. */
    private fun closeEmpty(tab: BrowserTab) {
        val from = tab.opener
        val shown = isInFront(tab)
        val atHome = tab === current && tab.home
        session.close(tab)
        if (atHome) current?.let { session.goHome(it) }
        else if (shown && from === current) from?.goOn()
    }
    override fun onlyFile(tab: BrowserTab) = closeEmpty(tab)
    override fun file(tab: BrowserTab, file: LinkedFile) {
        if (channel == null) return message("Open this page in Straw itself to download files.")
        closeSheets()
        // The address of a file typed on the start page brought no page.
        if (tab.isBlank) session.select(tab, true)
        lateinit var panel: FilePanel
        panel = FilePanel(file, BrowserSource.page(file.url)?.host?.removePrefix("www.").orEmpty(), tab.privateTab, ::ask) {
            if (this.file === panel) this.file = null
            addedAt = SystemClock.uptimeMillis()
            message("Added to downloads", "View") { leave("downloads") }
        }
        this.file = panel
        fileFrom = tab
    }
    /** Undo for a closed tab is worth more than a word about an advert, so that waits. */
    private fun afterUndo(text: String, open: () -> Unit) {
        val here = current
        lifecycleScope.launch {
            undoNotice?.join()
            if (current === here) message(text, "Open anyway", open)
        }
    }
    private val busy get() = held != null || question != null || layer != null || choices != null || download != null || file != null
    override fun canOffer(tab: BrowserTab) = !busy

    override fun offer(tab: BrowserTab, offer: Offer) {
        // The sheet covers the page, so this is the result of a second tap.
        if (download != null) return
        if (channel == null) return offerToShare(tab, offer)
        closeSheets()
        tab.pause()
        selectedRequest = null
        lateinit var panel: DownloadPanel
        panel = DownloadPanel(BrowserSource.page(tab.url)?.host?.removePrefix("www.").orEmpty(), tab.web.title.orEmpty(), tab.privateTab,
            // A closed sheet that was still being added must not cancel the lookup of the next one.
            { method, args, answer -> if (method == "cancelLookup" && download != null && download !== panel) answer(null) else ask(method, args, answer) },
            onSource = { selectedRequest = tab.playlist(it) }) {
            if (download === panel) download = null
            addedAt = SystemClock.uptimeMillis()
            message("Added to downloads", "View") { leave("downloads") }
        }
        // The video stays paused; the page itself goes on.
        tab.web.onResume()
        download = panel
        panel.start(offer, tab.askedAddress)
    }

    private fun ask(method: String, args: Any?, answer: (Any?) -> Unit) {
        channel?.invokeMethod(method, args, object : MethodChannel.Result {
            override fun success(result: Any?) {
                // Opening a saved file answers only when that failed.
                if (method in setOf("openFile", "openSaved") && result is String) message(result)
                answer(result)
            }
            override fun error(code: String, message: String?, details: Any?) = answer(null)
            override fun notImplemented() = answer(null)
        })
    }

    /** The sheet of a file stays: it needs nothing from the page, and many sites go to a "thank you" page. */
    fun closeDownload() {
        download?.close()
        download = null
    }

    fun pickFolder(panel: DownloadPanel) = folderPicker { result ->
        result.getOrNull()?.let { panel.folder = it }
        if (result.isFailure) message("Cannot access folder")
    }

    /** Without the video's address; never offered for a private tab. */
    fun copyLog() = ask("copyLog", null) { message("Log copied") }

    /** The share sheet has its own picker, so the browser only returns the chosen address. */
    private fun offerToShare(tab: BrowserTab, offer: Offer) {
        val id = tab.generation
        val page = offer.page
        val files = offer.files
        val urls = listOfNotNull(page) + files.map { it.url }
        fun choose(i: Int) {
            choices = null
            if (!isShown(tab) || tab.generation != id) return
            selectedRequest = tab.playlist(urls[i])
            // The share sheet now shows the video's name, like the page did.
            owner.window.blockCapture(tab.privateTab && !showPrivate())
            val seconds = offer.seconds.takeIf { files.size == 1 && urls[i] == files.single().url }
            leave(mapOf("url" to urls[i], "duration" to seconds, "private" to tab.privateTab))
        }
        if (page != null && files.isEmpty()) return choose(0)
        choices = Choices(listOfNotNull(page?.let { "Video on this page" }) + BrowserSource.labels(files), tab.privateTab, ::choose)
    }

    companion object {
        /** ClipDescription.EXTRA_IS_SENSITIVE, which has a name only since Android 13. */
        const val SENSITIVE = "android.content.extra.IS_SENSITIVE"
        private const val SECRET_CLIP = "secret_clip"

        fun markSecret(clip: ClipData) {
            clip.description.extras = PersistableBundle().apply { putBoolean(SENSITIVE, true) }
        }

        /** What was copied last, or null when it is private or no text. */
        fun clipText(context: android.content.Context): String? {
            // Read once: another app may copy something else between two looks.
            val clip = context.getSystemService(ClipboardManager::class.java).primaryClip ?: return null
            return if (clip.itemCount == 0 || isSecretClip(context, clip.description)) null else clip.getItemAt(0).coerceToText(context)?.toString()
        }

        /** Marked by the app it was copied in, or copied in a private tab. */
        fun isSecretClip(context: android.content.Context, clip: android.content.ClipDescription): Boolean {
            return clip.extras?.getBoolean(SENSITIVE) == true ||
                clip.timestamp > 0 && clip.timestamp == context.getSharedPreferences("browser", 0).getLong(SECRET_CLIP, 0)
        }
    }
}
