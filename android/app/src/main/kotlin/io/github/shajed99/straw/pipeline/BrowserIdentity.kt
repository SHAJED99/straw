package io.github.shajed99.straw.pipeline

import io.github.shajed99.straw.browser.BrowserSource
import io.github.shajed99.straw.errors.ErrorCode
import io.github.shajed99.straw.errors.StrawError
import kotlin.math.abs

/** A successful extraction can describe an entirely different clip after a redirect. */
internal object BrowserIdentity {
    fun verify(url: String, durationSec: Long?, info: YtInfo) {
        fun reject(reason: String): Nothing = throw StrawError(ErrorCode.E12, reason)
        val source = BrowserSource.selected(url) ?: reject("Unrecognized source")
        if (info.isPlaylist) reject("Expected one video")
        if (info.hasDrm == true || info.isLive == true || info.liveStatus in setOf("is_live", "is_upcoming")) return
        val expected = BrowserSource.page(source.url)?.uri()
        fun matches(value: String?): Boolean = value?.let { BrowserSource.page(it.substringBefore('#'))?.uri() } == expected
        val actual = info.duration
        if (durationSec != null && durationSec > 0 && actual != null && actual.isFinite() && actual > 0 &&
            abs(durationSec - actual) > (durationSec * 0.01).coerceIn(2.0, 10.0)) {
            reject("Video duration changed")
        }
        if (source.format in setOf("Youtube", "Vimeo")) {
            val id = if (source.format == "Youtube") url.substringAfter("?v=") else url.substringAfterLast('/')
            if (!info.extractorKey.equals(source.format, true) || info.id != id ||
                (info.webpageUrl != null && BrowserSource.videoPage(info.webpageUrl)?.url != url)) reject("Video ID changed")
            return
        }
        if (info.webpageUrl != null && !matches(info.webpageUrl)) reject("Video address changed")
        if (!info.extractorKey.equals("Generic", ignoreCase = true)) reject("Source resolved to another site")
        val formats = info.formats.filter { it.ext != "mhtml" && it.hasDrm != true }
        if (formats.isEmpty()) return // existing protected/no-format handling
        val aligned = formats.all { f ->
            when (source.format) {
                "HLS" -> f.protocol in setOf("m3u8", "m3u8_native") &&
                    (matches(f.manifestUrl) || matches(f.url))
                "DASH" -> matches(f.manifestUrl) || matches(f.url)
                else -> matches(f.url)
            }
        }
        if (!aligned) reject("Unrelated media returned")
    }
}
