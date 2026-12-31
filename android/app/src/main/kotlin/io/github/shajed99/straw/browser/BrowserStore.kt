package io.github.shajed99.straw.browser

import android.content.SharedPreferences
import org.json.JSONArray
import org.json.JSONObject

/** A page the user visited or bookmarked. [visitedAt] is null for entries saved before dates were kept. */
internal data class SavedPage(val url: String, val title: String?, val visitedAt: Long? = null)

/** History, bookmarks, favourites and the addresses of normal tabs. Callers never pass a private page. */
internal class BrowserStore(private val prefs: SharedPreferences, private val now: () -> Long = System::currentTimeMillis) {
    init {
        // Older versions kept plain addresses and the titles apart.
        if (prefs.contains(TITLES)) {
            val old = runCatching { JSONObject(prefs.getString(TITLES, "{}")!!) }.getOrElse { JSONObject() }
            for (key in listOf(HISTORY, BOOKMARKS)) {
                write(key, pages(key).map { it.copy(title = it.title ?: old.optString(it.url).ifBlank { null }) })
            }
            prefs.edit().remove(TITLES).apply()
        }
    }

    val history get() = pages(HISTORY)
    val bookmarks get() = pages(BOOKMARKS)
    val session get() = pages(SESSION).map { it.url }
    val favourites get() = if (prefs.contains(FAVOURITES)) pages(FAVOURITES).map { it.url } else DEFAULTS

    /** An entry is [address, title, time], or a plain address from an older version. */
    private fun pages(key: String): List<SavedPage> {
        val data = runCatching { JSONArray(prefs.getString(key, "[]")) }.getOrNull() ?: return emptyList()
        return (0 until data.length()).mapNotNull { i ->
            val entry = data.optJSONArray(i)
            val url = entry?.optString(0) ?: data.optString(i)
            if (BrowserSource.page(url) == null) null
            else SavedPage(url, entry?.optString(1)?.ifBlank { null },
                entry?.optLong(2)?.takeIf { it > 0 })
        }
    }

    private fun write(key: String, items: List<SavedPage>) {
        val data = JSONArray()
        for (p in items) data.put(JSONArray().put(p.url).put(p.title.orEmpty()).put(p.visitedAt ?: 0))
        prefs.edit().putString(key, data.toString()).apply()
    }

    private fun title(value: String?) = value?.trim()?.take(150)?.ifEmpty { null }

    fun visited(url: String, title: String?) {
        if (BrowserSource.page(url) == null) return
        val before = history
        write(HISTORY, (listOf(SavedPage(url, title(title) ?: before.firstOrNull { it.url == url }?.title, now())) + before.filter { it.url != url }).take(MAX_HISTORY))
    }

    /** The title may change after the page was entered in the history. */
    fun retitle(url: String, title: String?) {
        val name = title(title) ?: return
        val items = history
        if (items.any { it.url == url && it.title != name }) write(HISTORY, items.map { if (it.url == url) it.copy(title = name) else it })
    }

    fun forget(url: String) = write(HISTORY, history.filter { it.url != url })
    fun clearHistory() = prefs.edit().remove(HISTORY).remove(SESSION).apply()

    fun isBookmarked(url: String) = bookmarks.any { it.url == url }
    fun bookmark(url: String, title: String?) {
        if (BrowserSource.page(url) == null) return
        write(BOOKMARKS, listOf(SavedPage(url, title(title))) + bookmarks.filter { it.url != url })
    }
    fun renameBookmark(url: String, title: String) =
        write(BOOKMARKS, bookmarks.map { if (it.url == url) it.copy(title = title(title)) else it })
    fun removeBookmark(url: String) = write(BOOKMARKS, bookmarks.filter { it.url != url })
    fun clearBookmarks() = prefs.edit().remove(BOOKMARKS).apply()

    /** Puts [value] in the place of [old]; null [old] adds, null [value] removes. */
    fun changeFavourite(old: String?, value: String?) {
        val items = favourites.toMutableList()
        val index = items.indexOf(old)
        if (index >= 0) items.removeAt(index)
        if (value != null) items.add(if (index < 0) items.size else index, value)
        prefs.edit().putString(FAVOURITES, JSONArray(items.distinct().take(maxOf(MAX_FAVOURITES, favourites.size))).toString()).apply()
    }

    /** Sites on which the user turned "Block ads on this site" off. Also read while pages load. */
    val adsAllowed: Set<String> get() = prefs.getStringSet(ADS_ALLOWED, null).orEmpty()
    fun allowAds(site: String, allow: Boolean) = prefs.edit().putStringSet(ADS_ALLOWED, if (allow) adsAllowed + site else adsAllowed - site).apply()
    fun blockAllAds() = prefs.edit().remove(ADS_ALLOWED).apply()

    fun saveSession(urls: List<String>) = prefs.edit().putString(SESSION, JSONArray(urls).toString()).apply()

    /** The best name for a page: its title, else the site and the end of its path. */
    fun nameOf(page: SavedPage) = page.title ?: (siteName(page.url) + "  ·  " + BrowserSource.page(page.url)?.path.orEmpty().takeLast(40))
    fun titleOf(url: String) = history.firstOrNull { it.url == url }?.title ?: bookmarks.firstOrNull { it.url == url }?.title

    companion object {
        const val MAX_FAVOURITES = 12
        private const val MAX_HISTORY = 100
        private const val HISTORY = "history"
        private const val BOOKMARKS = "bookmarks"
        private const val TITLES = "titles"
        private const val SESSION = "session"
        private const val ADS_ALLOWED = "ads_allowed"
        private const val FAVOURITES = "shortcuts"
        val DEFAULTS = listOf("https://www.google.com/", "https://www.youtube.com/",
            "https://www.wikipedia.org/", "https://github.com/")

        fun siteName(url: String) = BrowserSource.page(url)?.host.orEmpty().removePrefix("www.").let {
            when (it) {
                "youtube.com" -> "YouTube"
                "github.com" -> "GitHub"
                else -> it.substringBefore('.').replaceFirstChar { c -> c.uppercase() }
            }
        }
    }
}
