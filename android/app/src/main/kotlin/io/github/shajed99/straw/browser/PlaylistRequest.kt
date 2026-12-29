package io.github.shajed99.straw.browser

/** Only the public request context observed on this exact WebView playlist GET. */
internal class PlaylistRequest private constructor(
    private val url: String,
    private val referrer: String?,
    private val origin: String?,
    private val agent: String?,
    private val pageTitle: String?,
) {
    fun displayTitle(media: String, original: String?): String? =
        if (url == media && !original.isNullOrBlank() && original.all { it.isDigit() }) pageTitle ?: original else original

    fun optionsFor(media: String): List<String> = buildList {
        if (url != media) return@buildList
        referrer?.let { add("--referer"); add(it) }
        origin?.let { add("--add-header"); add("Origin:$it") }
        agent?.let { add("--user-agent"); add(it) }
    }

    companion object {
        fun observed(source: BrowserSource, page: String?, headers: Map<String, String>, privateTab: Boolean,
                     title: String? = null): PlaylistRequest? {
            if (privateTab || source.format != "HLS") return null
            val host = BrowserSource.page(page)?.host ?: return null
            fun value(name: String) = headers.entries.singleOrNull { it.key.equals(name, true) }?.value
            if (headers.keys.any { it.equals("Authorization", true) || it.equals("Cookie", true) }) return null
            fun publicOrigin(raw: String?): String? {
                val uri = BrowserSource.page(raw) ?: return null
                if (!host.equals(uri.host, true)) return null
                return "https://" + uri.rawAuthority
            }
            val referrer = publicOrigin(value("Referer"))?.plus("/")
            val origin = publicOrigin(value("Origin"))
            val agent = value("User-Agent")?.takeIf { s ->
                s.startsWith("Mozilla/") && s.length <= 512 && s.all { it.code in 32..126 }
            }
            if (referrer == null && origin == null && agent == null) return null
            val name = title?.replace(Regex("[\\p{Cc}\\p{Cf}]"), " ")?.trim()?.take(150)
                ?.takeIf { it.isNotEmpty() && !it.contains("://") }
            return PlaylistRequest(source.url, referrer, origin, agent, name)
        }
    }
}

