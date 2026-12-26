package io.github.shajed99.straw.browser

import java.net.URI

/** Only expose ordinary HTTPS media links. Never copy request headers to a download. */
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
