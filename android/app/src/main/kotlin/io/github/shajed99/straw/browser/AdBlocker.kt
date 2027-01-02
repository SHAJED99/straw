package io.github.shajed99.straw.browser

import android.content.Context
import android.webkit.ServiceWorkerClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import java.io.ByteArrayInputStream
import java.util.concurrent.ConcurrentHashMap

/**
 * Leaves out adverts and trackers by the name of their host ([BlockList]), and stops pages that open
 * or turn into an advert. It never touches the page the user asked for or what a site loads from
 * itself. Everything but the choices is asked from the threads that load pages.
 */
internal class AdBlocker(context: Context, private val store: BrowserStore) {
    private val app = context.applicationContext
    /** What was chosen in private tabs. Gone with the last of them. */
    private val secretChoices = ConcurrentHashMap<String, Boolean>()

    /** Null when the blocker is off or the tab shows no site. */
    fun blocksOn(page: String?, secret: Boolean): Boolean? = if (on) site(page)?.let { !spares(it, secret) } else null

    /** "Block ads on this site". A private tab changes nothing for the normal ones. */
    fun choose(page: String?, secret: Boolean, block: Boolean) {
        val site = site(page) ?: return
        if (secret) secretChoices[site] = block else store.allowAds(site, !block)
    }
    fun forgetPrivate() = secretChoices.clear()

    /** Whether a page of the host [site] may not load [request], while perhaps one of [coming] is about to take its place. */
    fun blocks(request: WebResourceRequest, site: String?, coming: String?, secret: Boolean): Boolean {
        if (!on) return false
        // Names the page, a frame in it or a service worker.
        val asker = BrowserSource.page(request.requestHeaders.entries.firstOrNull { it.key.equals("Referer", true) }?.value)?.host
        // The new page asks for its parts before Android says that it started. What holds for the old one is over.
        return blocks(request.url.toString(), if (asker != null && asker == coming) coming else site ?: coming, asker, secret)
    }

    /** The same for an address that was only found in a page. */
    fun blocks(url: String, site: String?, asker: String?, secret: Boolean): Boolean {
        if (!on) return false
        val from = setOfNotNull(site, asker).mapTo(HashSet(), ::plain)
        return list(app).blocks(plain(BrowserSource.page(url)?.host ?: return false), url, from) && from.none { spares(name(it), secret) }
    }

    /** Whether a page of [host] may not open [url] in its place or in a new tab. */
    fun blocksPage(url: android.net.Uri, host: String, secret: Boolean) =
        on && url.scheme in setOf("http", "https") && !spares(name(host), secret) &&
            list(app).blocksPage(plain(url.host.orEmpty()), url.toString(), setOf(plain(host)))

    private fun spares(site: String, secret: Boolean) =
        (if (secret) secretChoices[site] else null)?.not() ?: (site in store.adsAllowed)

    /** Loads of a site's service worker belong to no tab. They may go only where a page's may, also with the blocker off. */
    fun worker(secret: Boolean) = object : ServiceWorkerClient() {
        override fun shouldInterceptRequest(request: WebResourceRequest): WebResourceResponse? = when {
            BrowserSource.page(request.url.toString()) == null || blocks(request, null, null, secret) -> refusal()
            else -> BrowserFixture.answer?.invoke(request.url.toString())
        }
    }

    companion object {
        /** The setting "Block ads and trackers". */
        @Volatile var on = false
            private set
        /** Reads the list before a page needs it. */
        fun use(value: Boolean, context: Context) {
            on = value
            if (value) context.applicationContext.let { app -> Thread { list(app) }.start() }
        }
        private var packed: BlockList? = null

        /** A list that cannot be read blocks nothing. */
        private fun list(app: Context): BlockList = synchronized(this) {
            packed ?: runCatching { app.assets.open("blocklist.txt").bufferedReader().useLines { BlockList(it) } }
                .getOrElse { BlockList(emptySequence()) }.also { packed = it }
        }

        /** An error and not an empty success, so a player that waits for an advert goes on without it. */
        fun refusal() = WebResourceResponse("text/plain", "utf-8", 403, "Blocked", emptyMap(), ByteArrayInputStream(byteArrayOf()))

        /** "example.org." is the same host. */
        private fun plain(host: String) = host.lowercase().trimEnd('.')
        private fun name(host: String) = plain(host).removePrefix("www.")
        private fun site(page: String?) = BrowserSource.page(page)?.host?.let(::name)
    }
}
