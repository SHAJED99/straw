package io.github.shajed99.straw.browser

import java.net.URI

/** Only expose ordinary HTTPS media links. PlaylistRequest handles public HLS context separately. */
internal data class BrowserSource(val url: String, val format: String, val label: String) {
    companion object {
        private val formats = mapOf("mp4" to "MP4", "webm" to "WebM", "m3u8" to "HLS", "mpd" to "DASH")
        private val sensitive = Regex(
            "(?i)(?:^|[&;])(?:access_token|token|auth|authorization|session|sessionid|key|api_key|signature|sig|policy|x-amz-[^=]+|x-goog-[^=]+)="
        )

        fun page(raw: String?): URI? {
            if (raw == null || raw.length > 8192) return null
            val uri = runCatching { URI(raw) }.getOrNull() ?: return null
            val host = uri.host?.lowercase()?.trimEnd('.') ?: return null
            if (uri.scheme != "https" || uri.rawUserInfo != null || uri.port !in listOf(-1, 443)) return null
            if ('.' !in host || host.substringAfterLast('.') in setOf("localhost", "local", "internal", "lan", "home")) return null
            if (host.substringAfterLast('.').firstOrNull()?.isLetter() != true || host.startsWith("[")) return null
            return uri
        }

        fun address(value: String): String? {
            val text = value.trim()
            if (text.isBlank() || text.length > 2048) return null
            if (Regex("^[a-zA-Z][a-zA-Z0-9+.-]*:").containsMatchIn(text)) return page(text)?.toString()
            if (text.none { it.isWhitespace() } && ('.' in text || text == "localhost")) {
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
                    if (!Regex("[A-Za-z0-9_-]{11}").matches(id)) return null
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

        fun selected(url: String) = detect(url) ?: videoPage(url)?.takeIf { it.url == url }

        private val variantFolder = Regex("""url_\d+""")
        private val rendition = Regex(
            """(?:audio[-_]\d+|video[-_]\d{2,4}p?)\.m3u8""", RegexOption.IGNORE_CASE
        )
        fun choices(candidates: Collection<BrowserSource>): List<BrowserSource> {
            val unique = candidates.distinctBy { it.url }
            val children = mutableSetOf<String>()
            val hls = unique.filter { it.format == "HLS" }
            val directories = hls.groupBy { URI(it.url).resolve(".") }
            for (stream in hls) {
                val dir = URI(stream.url).resolve(".")
                if (!variantFolder.matches(dir.path.trimEnd('/').substringAfterLast('/'))) continue
                val root = directories[dir.resolve("../")]?.singleOrNull() ?: continue
                if (hls.indexOf(root) < hls.indexOf(stream)) children.add(stream.url)
            }
            unique.filter { it.format == "HLS" }.groupBy { URI(it.url).resolve(".") }.values.forEach { group ->
                val (tracks, roots) = group.partition {
                    rendition.matches(URI(it.url).path.substringAfterLast('/'))
                }
                if (roots.size == 1) children.addAll(tracks.map { it.url })
            }
            // Some players serve the master and the matching audio/video pair
            // from different directories. Keep ambiguous sets separate.
            val remaining = unique.filter { it.format == "HLS" && it.url !in children }
            if (remaining.size == 3 && children.isEmpty()) {
                val (tracks, roots) = remaining.partition {
                    rendition.matches(URI(it.url).path.substringAfterLast('/'))
                }
                if (roots.size == 1 && roots.single() == remaining.first() &&
                    tracks.map { URI(it.url).path.substringAfterLast('/').take(5).lowercase() }.toSet() == setOf("audio", "video") &&
                    remaining.map { URI(it.url).host }.distinct().size == 1) {
                    children.addAll(tracks.map { it.url })
                }
            }
            return unique.filterNot { it.url in children }
                .sortedByDescending { it.format == "HLS" || it.format == "DASH" }
        }

        fun detect(raw: String): BrowserSource? {
            val url = raw.substringBefore('#')
            val uri = page(url) ?: return null
            if (sensitive.containsMatchIn(uri.query.orEmpty())) return null
            val file = uri.path.substringAfterLast('/')
            val format = formats[file.substringAfterLast('.', "").lowercase()] ?: return null
            val name = file.replace(Regex("[\\p{Cc}\\p{Cf}]"), "").takeLast(54)
            return BrowserSource(url, format, "$format  ·  ${uri.host}\n$name")
        }
    }
}
