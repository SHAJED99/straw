package io.github.shajed99.straw.browser

import java.net.URI

/** A web address parsed the way browsers do: java.net.URI alone refuses many that work. */
internal data class WebAddress(
    val url: String, val scheme: String, val host: String, val port: Int, val rawAuthority: String,
    val path: String, val query: String?, val rawQuery: String?,
) {
    override fun toString() = url
    fun uri() = URI(url)

    companion object {
        private val plainHost = Regex("([A-Za-z0-9._-]+)(?::([0-9]{1,5}))?")

        /** Percent-encodes what java.net.URI refuses after the host. The host itself is never repaired. */
        fun encode(raw: String): String {
            val start = raw.indexOf("://").let { if (it < 0) return raw else it + 3 }
            val tail = raw.indexOfAny(charArrayOf('/', '?', '#'), start).let { if (it < 0) return raw else it }
            val out = StringBuilder(raw.substring(0, tail))
            var query = false
            var fragment = false
            for (i in tail until raw.length) {
                val c = raw[i]
                val bad = when (c) {
                    ' ', '"', '<', '>', '\\', '^', '`', '{', '|', '}' -> true
                    '[', ']' -> !query && !fragment
                    '#' -> fragment
                    '%' -> !(i + 2 < raw.length && raw[i + 1].isHex() && raw[i + 2].isHex())
                    else -> false
                }
                if (c == '?') query = true
                if (c == '#') fragment = true
                if (bad) out.append("%%%02X".format(c.code)) else out.append(c)
            }
            return out.toString()
        }

        private fun Char.isHex() = this in '0'..'9' || this in 'a'..'f' || this in 'A'..'F'

        /** Null when it is not a hierarchical address, or carries a user name or password. */
        fun parse(raw: String): WebAddress? {
            val uri = runCatching { URI(encode(raw)) }.getOrNull() ?: return null
            val authority = uri.rawAuthority ?: return null
            if (uri.rawUserInfo != null || '@' in authority) return null
            // URI leaves the host empty for names with an underscore.
            val plain = if (uri.host == null) plainHost.matchEntire(authority) ?: return null else null
            val host = uri.host ?: plain!!.groupValues[1]
            val port = if (plain == null) uri.port else plain.groupValues[2].toIntOrNull() ?: -1
            return WebAddress(uri.toString(), uri.scheme ?: return null, host, port, authority,
                uri.path.orEmpty(), uri.query, uri.rawQuery)
        }
    }
}

/** Only expose ordinary HTTPS media links. PlaylistRequest handles public HLS context separately. */
internal data class BrowserSource(val url: String, val format: String, val label: String) {
    companion object {
        private val formats = mapOf("mp4" to "MP4", "webm" to "WebM", "m3u8" to "HLS", "mpd" to "DASH")
        private val sensitive = Regex(
            "(?i)(?:^|[&;])(?:access_token|token|auth|authorization|session|sessionid|key|api_key|signature|sig|policy|x-amz-[^=]+|x-goog-[^=]+)="
        )

        /** Advert servers. Their clips are never the video the user came for. */
        private val adverts = Regex(
            """(?:^|\.)(?:gvt1\.com|2mdn\.net|doubleclick\.net|googlesyndication\.com|imasdk\.googleapis\.com)$""",
            RegexOption.IGNORE_CASE,
        )

        fun page(raw: String?): WebAddress? {
            if (raw == null || raw.length > 8192) return null
            val uri = WebAddress.parse(raw) ?: return null
            val host = uri.host.lowercase().trimEnd('.')
            if (uri.scheme != "https" || uri.port !in listOf(-1, 443)) return null
            if ('.' !in host || host.substringAfterLast('.') in setOf("localhost", "local", "internal", "lan", "home")) return null
            if (host.substringAfterLast('.').firstOrNull()?.isLetter() != true || host.startsWith("[")) return null
            return uri
        }

        /** The https form of an http link, or null when it is not a public http page. */
        fun secure(raw: String?): String? {
            if (raw == null || !raw.startsWith("http://", ignoreCase = true)) return null
            val rest = raw.substring(7).replace(Regex("^([^/?#]*):80(?=[/?#]|$)"), "$1")
            return page("https://$rest")?.toString()
        }

        private val identity = setOf("v", "id", "video", "video_id", "vid", "clip", "watch", "p", "part", "season", "episode", "ep")
        /** Whether two addresses of one tab show the same video page; seek times and tracking don't count. */
        fun sameVideoPage(a: String?, b: String?): Boolean {
            val x = page(a) ?: return a == b
            val y = page(b) ?: return false
            fun ids(query: String) = query.split('&').filter { it.substringBefore('=').lowercase() in identity }.toSet()
            // Some sites route with #/ or #!. Any other #section is a place in the same page.
            fun route(p: WebAddress) = p.url.substringAfter('#', "").takeIf { it.startsWith("/") || it.startsWith("!") }.orEmpty()
                .let { it.substringBefore('?') to ids(it.substringAfter('?', "")) }
            return x.host.equals(y.host, true) && x.path == y.path && ids(x.rawQuery.orEmpty()) == ids(y.rawQuery.orEmpty()) && route(x) == route(y)
        }

        /** Whether two addresses differ at most in a place in the page. A route after # is part of the address. */
        fun sameAddress(a: String, b: String): Boolean {
            fun whole(url: String) = if (url.substringAfter('#', "").let { it.startsWith("/") || it.startsWith("!") }) url else url.substringBefore('#')
            return whole(a) == whole(b)
        }

        private val otherSchemes = setOf("javascript", "data", "file", "content", "intent", "about", "blob",
            "mailto", "tel", "sms", "market", "view-source", "chrome")
        fun address(value: String): String? {
            val text = value.trim()
            if (text.isBlank() || text.length > 2048) return null
            secure(text)?.let { return it }
            val scheme = Regex("^([a-zA-Z][a-zA-Z0-9+.-]*):").find(text)?.groupValues?.get(1)?.lowercase()
            if (scheme == "https" || scheme in otherSchemes || text.contains("://")) return page(text)?.toString()
            // 'site:example.com cats' and '3.5' are searches; 'example.com:443' and '192.168.0.1' are not.
            val number = Regex("[0-9]+([.][0-9]+)?").matches(text)
            if (!number && text.none { it.isWhitespace() } && (scheme == null || '.' in scheme) &&
                ('.' in text || text == "localhost")) {
                return page("https://$text")?.toString()
            }
            return "https://www.google.com/search?q=" + java.net.URLEncoder.encode(text, "UTF-8")
        }

        // Pass only a single public video ID to a site extractor. Drop tracking,
        // playlist, session and start-time parameters from the address bar.
        fun videoPage(raw: String?): BrowserSource? {
            val uri = page(raw) ?: return null
            val parts = uri.path.trim('/').split('/')
            return when (uri.host.lowercase()) {
                "youtube.com", "www.youtube.com", "m.youtube.com", "youtu.be" -> {
                    val id = when {
                        uri.host == "youtu.be" -> parts.singleOrNull()
                        uri.path == "/watch" -> uri.rawQuery?.split('&')?.singleOrNull { it.startsWith("v=") }?.drop(2)
                        parts.size == 2 && parts.first() in setOf("shorts", "embed") -> parts.last()
                        else -> null
                    } ?: return null
                    // Players for a playlist or a live channel use these words in place of an ID.
                    if (!Regex("[A-Za-z0-9_-]{11}").matches(id) || id in setOf("videoseries", "live_stream")) return null
                    BrowserSource("https://www.youtube.com/watch?v=$id", "Youtube", "YouTube")
                }
                "vimeo.com", "www.vimeo.com", "player.vimeo.com" -> {
                    val id = if (parts.size == 2 && parts.first() == "video") parts.last() else parts.singleOrNull()
                    if (id == null || !Regex("[0-9]{1,15}").matches(id)) return null
                    BrowserSource("https://vimeo.com/$id", "Vimeo", "Vimeo")
                }
                else -> null
            }
        }

        /** The address the engine may look up for the page being shown; null when it carries a key. */
        fun lookupPage(raw: String?): String? {
            videoPage(raw)?.let { return it.url }
            val uri = page(raw) ?: return null
            if (sensitive.containsMatchIn(uri.query.orEmpty())) return null
            // A plain #section is not part of the page; some sites route with #/ or #!.
            val hash = uri.url.substringAfter('#', "")
            if (!hash.startsWith("/") && !hash.startsWith("!")) return uri.url.substringBefore('#')
            val route = runCatching { java.net.URLDecoder.decode(hash, "UTF-8") }.getOrDefault(hash)
            // Every part of a route may hold a value: #!token=…, #/watch/token=…, #/watch?token=….
            return uri.url.takeIf { !sensitive.containsMatchIn(route.replace(Regex("[!/?#]"), "&")) }
        }

        /** A player from another site inside the page. The engine looks it up like a page. */
        fun player(raw: String?): BrowserSource? {
            videoPage(raw)?.let { return it }
            val url = lookupPage(raw) ?: return null
            detect(url)?.let { return it }
            val uri = page(url)!!
            if (adverts.containsMatchIn(uri.host)) return null
            val name = uri.path.trim('/').replace(Regex("[\\p{Cc}\\p{Cf}]"), "").takeLast(54)
            return BrowserSource(url, "Player", "Embedded player  ·  ${uri.host}\n$name".trim())
        }

        private val emptyName = Regex(
            """(?:master|index|main|playlist|manifest|video|media|stream|file|output|chunklist|hls|dash|\d+p?)(?:[-_.]?\d+)?""",
            RegexOption.IGNORE_CASE,
        )
        private val shortCode = Regex("""(?!.*[Ss]\d+[Ee]\d)(?!.*[a-z]{3})(?=.*\d[A-Za-z])[A-Za-z0-9]{8,12}""")
        private val quality = Regex("(?i)[248]K|HD|FPS")
        /** Files called "master" or a code get the page's title instead. */
        fun fileName(title: String, pageTitle: String): String {
            val name = title.trim()
            val code = name.length >= 16 && name.none { it.isWhitespace() } &&
                name.split('-', '_', '.').any { p -> p.length >= 16 && p.any { it.isDigit() } && p.any { it.isLetter() } } ||
                // Short codes like "FlIG3TvQCBQ": mixed letters with a digit between them, and no part of a word.
                // "GoPro4KHD" is a name.
                shortCode.matches(name) && name.count { it.isUpperCase() } >= 3 && name.any { it.isLowerCase() } && !quality.containsMatchIn(name)
            val page = pageTitle.trim().take(100)
            return if ((code || emptyName.matches(name)) && page.isNotEmpty() && "://" !in page) page else name
        }

        /** Labels for a list: files with the same name also show the folder they are in. */
        fun labels(items: List<BrowserSource>): List<String> {
            val same = items.groupingBy { it.label }.eachCount()
            return items.map { item ->
                val folder = page(item.url)?.path.orEmpty().substringBeforeLast('/').substringAfterLast('/')
                if (same[item.label] == 1 || folder.isEmpty()) item.label else item.label + "\nin " + folder.takeLast(40)
            }
        }

        fun selected(url: String) = detect(url) ?: videoPage(url)?.takeIf { it.url == url }

        private val variantFolder = Regex("""url_\d+""")
        private val rendition = Regex(
            """(?:audio[-_]\d+|video[-_]\d{2,4}p?|index(?:-[a-z]\d+)+)\.m3u8""", RegexOption.IGNORE_CASE
        )
        fun choices(candidates: Collection<BrowserSource>): List<BrowserSource> {
            val unique = candidates.distinctBy { it.url }
            val children = mutableSetOf<String>()
            val hls = unique.filter { it.format == "HLS" }
            fun link(source: BrowserSource) = URI(WebAddress.encode(source.url))
            val directories = hls.groupBy { link(it).resolve(".") }
            for (stream in hls) {
                val dir = link(stream).resolve(".")
                if (!variantFolder.matches(dir.path.trimEnd('/').substringAfterLast('/'))) continue
                val root = directories[dir.resolve("../")]?.singleOrNull() ?: continue
                if (hls.indexOf(root) < hls.indexOf(stream)) children.add(stream.url)
            }
            unique.filter { it.format == "HLS" }.groupBy { link(it).resolve(".") }.values.forEach { group ->
                val (tracks, roots) = group.partition {
                    rendition.matches(link(it).path.substringAfterLast('/'))
                }
                if (roots.size == 1) children.addAll(tracks.map { it.url })
            }
            // Some players serve the master and the matching audio/video pair
            // from different directories. Keep ambiguous sets separate.
            val remaining = unique.filter { it.format == "HLS" && it.url !in children }
            if (remaining.size == 3 && children.isEmpty()) {
                val (tracks, roots) = remaining.partition {
                    rendition.matches(link(it).path.substringAfterLast('/'))
                }
                if (roots.size == 1 && roots.single() == remaining.first() &&
                    tracks.map { link(it).path.substringAfterLast('/').take(5).lowercase() }.toSet() == setOf("audio", "video") &&
                    remaining.map { link(it).rawAuthority }.distinct().size == 1) {
                    children.addAll(tracks.map { it.url })
                }
            }
            return unique.filterNot { it.url in children }
                .sortedByDescending { it.format == "HLS" || it.format == "DASH" }
        }

        private val version = Regex(
            """(?<=^|[-_. ])(?:\d{3,4}p\d{0,2}|\d{3,4}x\d{3,4}|\d{2,3}fps|[248]k|u?hd|sd|h\.?26[45]|hevc|avc|vp[89]|av1|mp4|webm)(?=[-_. ]|$)""",
            RegexOption.IGNORE_CASE,
        )

        private val inFolder = Regex("""/(?:\d{3,4}p\d{0,2}|\d{3,4}x\d{3,4}|u?hd|sd|mp4|webm)(?=/|$)""", RegexOption.IGNORE_CASE)

        /** How many media the button shows. Files that differ only in quality or format are one. */
        fun count(candidates: Collection<BrowserSource>): Int {
            fun plain(name: String) = name.replace(version, "").replace(Regex("[-_. ]+"), "-").trim('-').lowercase()
            val all = choices(candidates)
            // Wikimedia keeps the versions of a file in a folder with the file's name.
            val folders = all.mapNotNull { page(it.url)?.path?.substringBeforeLast('/')?.substringAfterLast('/') }.map(::plain).toSet()
            return all.distinctBy { item ->
                val uri = page(item.url)
                if (uri == null || item.format == "HLS" || item.format == "DASH") return@distinctBy item.url
                val name = plain(uri.path.substringAfterLast('/'))
                val folder = if (name.isNotEmpty() && name in folders) "" else uri.path.substringBeforeLast('/').replace(inFolder, "").lowercase()
                val which = uri.rawQuery.orEmpty().split('&').filter { it.substringBefore('=').lowercase() in identity }.sorted()
                listOf(uri.host.lowercase(), folder, name, which)
            }.size
        }

        fun detect(raw: String): BrowserSource? {
            val url = raw.substringBefore('#')
            val uri = page(url) ?: return null
            if (sensitive.containsMatchIn(uri.query.orEmpty()) || adverts.containsMatchIn(uri.host)) return null
            val file = uri.path.substringAfterLast('/')
            val format = formats[file.substringAfterLast('.', "").lowercase()] ?: return null
            val name = file.replace(Regex("[\\p{Cc}\\p{Cf}]"), "").takeLast(54)
            return BrowserSource(url, format, "$format  ·  ${uri.host}\n$name")
        }
    }
}
