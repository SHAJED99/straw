package io.github.shajed99.straw.browser

import android.content.Context
import androidx.webkit.ProfileStore
import androidx.webkit.WebStorageCompat
import androidx.webkit.WebViewFeature
import java.util.UUID

/**
 * The open tabs, which one is shown and the profile private tabs share. The window shows what this
 * says; it never adds or removes a tab itself.
 */
internal class BrowserSession(
    private val context: Context,
    val store: BrowserStore,
    private val host: TabHost,
    /** Only the app's own browser remembers its tabs, not the one opened from the share sheet. */
    private val keeps: Boolean,
    private val message: (String) -> Unit,
    /** Another tab, or another side of it, must be shown. */
    private val show: (BrowserTab) -> Unit,
    /** The tab on screen is about to go, so full screen and a sheet about its page must end. */
    private val leave: (BrowserTab) -> Unit,
) {
    private val open = mutableListOf<BrowserTab>()
    val tabs: List<BrowserTab> get() = open
    /** Windows a page has opened in which nothing has come yet. In no list, because the user cannot use them. */
    internal val behind = mutableListOf<BrowserTab>()
    operator fun contains(tab: BrowserTab) = tab in open || tab in behind
    var current: BrowserTab? = null
        private set
    private var privateProfile: String? = null
    /** Nothing private is open any more. */
    var privateEnded: () -> Unit = {}

    /** Private tabs need a WebView with separate profiles that can be erased. */
    val canBePrivate by lazy {
        WebViewFeature.isFeatureSupported(WebViewFeature.MULTI_PROFILE) &&
            WebViewFeature.isFeatureSupported(WebViewFeature.DELETE_BROWSING_DATA)
    }

    init {
        live += this
        // Left over when Android closed the app with private tabs open.
        if (canBePrivate) ProfileStore.getInstance().run {
            allProfileNames.filter { it.startsWith(PREFIX) }.forEach { runCatching { deleteProfile(it) } }
        }
    }

    private fun tab(secret: Boolean) = BrowserTab(context, secret,
        if (secret) privateProfile ?: (PREFIX + UUID.randomUUID()).also { privateProfile = it } else null, host)

    /** Opens [page], or the tab that was shown before, or a new one. */
    fun start(page: String?) {
        // Do not contact restored sites until the user actually selects a tab.
        if (open.isEmpty() && keeps) store.session.take(MAX_TABS).forEach { url ->
            open += tab(false).apply { sessionUrl = url; deferredPage = url; home = false }
        }
        if (current == null && open.size == MAX_TABS) {
            open.first().pageAhead = true
            select(open.first(), true)
        }
        if (page != null) openLink(page) else if (current == null) add(false)
    }

    /** The app was opened again from its icon: a start page, without losing a tab. */
    fun startPage() {
        val start = open.firstOrNull { !it.privateTab && it.home }
        when {
            start != null -> select(start)
            open.size < MAX_TABS -> add(false)
            else -> current?.let { goHome(it) }
        }
    }

    /** A link from another app gets its own tab, or the empty start page when no more tabs fit. */
    fun openLink(url: String) {
        val start = open.firstOrNull { !it.privateTab && it.isEmpty }
        if (open.size < MAX_TABS || start == null) add(false, url)
        else {
            select(start)
            navigate(url)
        }
    }

    fun add(secret: Boolean, page: String? = null): BrowserTab? {
        if (secret && !canBePrivate) {
            message("Private tabs need a newer Android System WebView. Update it in your app store.")
            return null
        }
        if (open.size >= MAX_TABS) {
            message("Close a tab before opening another.")
            return null
        }
        finishClosing()
        val tab = tab(secret)
        open += tab
        select(tab, page == null)
        if (page != null) navigate(page)
        return tab
    }

    /** A window that a page opens. It stays behind until something has come into it. */
    fun addBehind(secret: Boolean): BrowserTab? {
        if (open.size >= MAX_TABS) return null
        // Forgotten ones must not pile up.
        while (behind.size >= MAX_BEHIND) behind.removeAt(0).destroy()
        return tab(secret).also { it.home = false; behind += it }
    }

    /** Puts it in the list. False when no more tabs fit, and it is gone. */
    fun bringIn(tab: BrowserTab): Boolean {
        if (!behind.remove(tab)) return false
        // The page that opened it was closed and only waits for Undo.
        if (open.size >= MAX_TABS || tab.opener != null && tab.opener !in open) {
            tab.destroy()
            return false
        }
        finishClosing()
        open += tab
        return true
    }

    fun select(tab: BrowserTab, home: Boolean = tab.home) {
        current?.let { old ->
            leave(old)
            // While the page is still on screen: a detached WebView draws nothing.
            old.snapshot()
            old.pause()
        }
        current = tab
        tab.home = home
        if (!home) {
            tab.returnFromHome = false
            tab.pageAhead = false
        }
        show(tab)
        resume()
        host.changed(tab)
    }

    /** Lets the shown page run. Nothing loads or plays while the browser is behind another screen. */
    fun resume() {
        val tab = current?.takeIf { host.visible } ?: return
        // Settings may have been open in the meantime. Also for the start page: a favourite opens in this tab.
        tab.followDesktopSetting()
        if (tab.home) return
        tab.web.onResume()
        tab.loadDeferred()
        tab.showWhole()
    }

    fun goHome(tab: BrowserTab) {
        // Already there: nothing new to return to.
        if (!tab.home) tab.returnFromHome = true
        select(tab, true)
    }

    /** Back from the first page of [tab]: to the page whose link opened it, else to its start page. True when [undo] can bring the tab back. */
    fun leaveFirstPage(tab: BrowserTab): Boolean {
        if (tab.opener in open) return closeWithUndo(tab)
        tab.pageAhead = true
        select(tab, true)
        return false
    }

    /** [url] must be a public https page. */
    fun navigate(url: String) {
        if (BrowserSource.page(url) == null) return message("Only public HTTPS pages are supported.")
        val tab = current ?: return
        val ahead = tab.pageAhead
        if (tab.home) {
            tab.deferredPage = null
            select(tab, false)
        }
        tab.load(url, startOver = ahead)
    }

    /** The tab beside the shown one in its group: +1 for the next, -1 for the one before. */
    fun beside(step: Int): BrowserTab? {
        val group = open.filter { it.privateTab == current?.privateTab }
        return group.getOrNull(group.indexOf(current) + step)
    }

    fun close(tab: BrowserTab) {
        val next = tab.opener?.takeIf { it in open }
        // A closed background tab changes nothing for the page on screen.
        if (drop(listOf(tab))) current?.let { host.changed(it) } ?: select(next ?: open.last())
    }

    /** A closed normal tab that Undo can bring back as it was, and the tab that filled its place. */
    private class Closed(var tab: BrowserTab, val at: Int, val shown: Boolean, val filler: BrowserTab?)
    private var closed: Closed? = null
    /** Called when Undo is no longer possible. */
    var undoEnded: () -> Unit = {}

    /** Closes [tab]. True when [undo] can bring it back; private tabs go at once. */
    fun closeWithUndo(tab: BrowserTab): Boolean {
        finishClosing()
        val at = open.indexOf(tab)
        if (at < 0) return false
        if (tab.privateTab || tab.isEmpty) {
            close(tab)
            return false
        }
        val shown = current === tab
        if (shown) {
            leave(tab)
            tab.snapshot()
            current = null
        }
        // Paused, silent and in no list: its callbacks find a tab that is not open.
        tab.pause()
        open.remove(tab)
        save()
        val filler = if (open.isEmpty()) add(false) else null
        closed = Closed(tab, at, shown, filler)
        current?.let { host.changed(it) } ?: select(tab.opener?.takeIf { it in open } ?: open.last())
        return true
    }

    fun undo() {
        val last = closed ?: return
        closed = null
        val filler = last.filler?.takeIf { it in open && it.isEmpty }
        if (filler != null) {
            open.remove(filler)
            if (current === filler) { leave(filler); current = null }
            filler.destroy()
        }
        if (open.size >= MAX_TABS) return last.tab.destroy()
        open.add(last.at.coerceAtMost(open.size), last.tab)
        if (last.shown || current == null) select(last.tab) else host.changed(current!!)
        save()
    }

    /** The time for Undo is over. */
    fun finishClosing() {
        val tab = closed?.tab ?: return
        closed = null
        behind.filter { it.opener === tab }.forEach { behind.remove(it); it.destroy() }
        open.forEach { if (it.opener === tab) it.opener = null }
        tab.destroy()
        undoEnded()
    }

    /**
     * The process that drew [tab] is gone, often together with those of the other tabs. A normal tab
     * stays in the list and loads again when the user asks for it, so a page that crashes cannot
     * crash in a loop. False when the tab is closed.
     */
    fun lost(tab: BrowserTab): Boolean {
        if (behind.remove(tab)) { tab.destroy(); return true }
        val url = tab.lostPage
        val at = open.indexOf(tab)
        if (at < 0) {
            if (closed?.tab === tab) { if (url == null) { finishClosing(); return false } else closed!!.tab = tab.replacement(url).also { reopenedBy(tab, it) } }
            tab.destroy()
            return true
        }
        if (tab.privateTab || url == null) { close(tab); return false }
        val next = tab.replacement(url)
        open[at] = next
        reopenedBy(tab, next)
        if (current === tab) {
            leave(tab)
            current = null
            next.returnFromHome = false
            next.pageAhead = true
            select(next, true)
        }
        tab.destroy()
        return true
    }
    /** Also the tab that waits for Undo must not keep a dead one. */
    private fun reopenedBy(old: BrowserTab, next: BrowserTab?) =
        (open + behind + listOfNotNull(closed?.tab)).forEach { if (it.opener === old) it.opener = next }
    private fun BrowserTab.replacement(url: String) = tab(false).also {
        // As it was: Clear history may have removed it.
        it.sessionUrl = sessionUrl
        it.deferredPage = url
        it.likeDesktop(this)
        it.home = home
        it.returnFromHome = returnFromHome
        it.pageAhead = pageAhead
        it.opener = opener
    }

    /** Closes a group without opening its other tabs on the way: restored pages must not load. */
    fun closeAll(group: List<BrowserTab>) {
        if (!drop(group.toList())) return
        current?.let { return host.changed(it) }
        val next = open.last()
        if (!next.home) next.returnFromHome = true
        select(next, true)
    }

    /** True when tabs remain to show; otherwise a new one is already open. */
    private fun drop(group: List<BrowserTab>): Boolean {
        val gone = group.filter { open.remove(it) }
        // Also those that only the closed pages could have filled.
        behind.filter { it in group || it.opener in gone }.forEach { behind.remove(it); it.destroy() }
        if (gone.isEmpty()) return open.isNotEmpty()
        current?.takeIf { it in gone }?.let { leave(it); current = null }
        gone.forEach { reopenedBy(it, null) }
        gone.forEach { it.destroy() }
        save()
        if (open.none { it.privateTab }) clearPrivate()
        if (open.isEmpty()) {
            add(false)
            return false
        }
        return true
    }

    /** Remembers the page for the next start and, when the user saw it, in the history. */
    fun visited(tab: BrowserTab, url: String) {
        if (tab.privateTab) return
        save()
        if (current === tab) store.visited(url, tab.title)
    }

    fun save() {
        if (keeps) store.saveSession(open.filterNot { it.privateTab }.mapNotNull { it.sessionUrl })
    }

    /** Clears history, also the way back in the open tabs. */
    fun clearHistory() {
        store.clearHistory()
        live.toList().forEach { it.finishClosing(); it.open.forEach { tab -> tab.forgetHistory() } }
        forgetPages()
    }

    fun dispose() {
        finishClosing()
        (open + behind).forEach { it.destroy() }
        open.clear()
        behind.clear()
        current = null
        clearPrivate()
    }

    private fun clearPrivate() {
        val name = privateProfile ?: return
        privateProfile = null
        privateEnded()
        val profiles = ProfileStore.getInstance()
        val storage = profiles.getOrCreateProfile(name).run {
            serviceWorkerController.setServiceWorkerClient(null)
            webStorage
        }
        // The data goes now. The empty profile stays in use by this process, so the next start removes it.
        WebStorageCompat.deleteBrowsingData(storage) { runCatching { profiles.deleteProfile(name) } }
    }

    companion object {
        /** The app and the share sheet can each have a browser, with the same history and site data. */
        private val live: MutableSet<BrowserSession> = java.util.Collections.newSetFromMap(java.util.WeakHashMap())
        /** Pages in memory may still show what was cleared, or load what is no longer wanted. */
        fun forgetPages() = live.toList().forEach { s -> (s.open + s.behind + listOfNotNull(s.closed?.tab)).forEach { it.forgetPages() } }
        const val MAX_TABS = 12
        private const val MAX_BEHIND = 3
        private const val PREFIX = "straw-private-"
    }
}
