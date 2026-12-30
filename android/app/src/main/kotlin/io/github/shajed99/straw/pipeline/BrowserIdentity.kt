package io.github.shajed99.straw.pipeline

import io.github.shajed99.straw.browser.BrowserSource
import io.github.shajed99.straw.errors.ErrorCode
import io.github.shajed99.straw.errors.StrawError
import java.io.File
import kotlin.math.abs

/**
 * A successful extraction can describe an entirely different clip after a redirect. A file must be
 * exactly the one selected. A page may be answered by any extractor, so only its length is compared
 * with the length confirmed earlier.
 */
internal object BrowserIdentity {
    fun verify(url: String, durationSec: Long?, info: YtInfo, listAllowed: Boolean = false) {
        fun reject(reason: String): Nothing = throw StrawError(ErrorCode.E12, reason)
        val source = BrowserSource.selected(url)
        if (source == null && BrowserSource.page(url) == null) reject("Unrecognized source")
        if (info.isPlaylist) {
            if (source == null && listAllowed) return
            reject("Expected one video")
        }
        if (info.hasDrm == true || info.isLive == true || info.liveStatus in setOf("is_live", "is_upcoming")) return
        if (source != null && source.format in setOf("Youtube", "Vimeo")) {
            // The ID is stronger than the player's length, which may be an advert's.
            val id = if (source.format == "Youtube") url.substringAfter("?v=") else url.substringAfterLast('/')
            if (!info.extractorKey.equals(source.format, true) || info.id != id ||
                (info.webpageUrl != null && BrowserSource.videoPage(info.webpageUrl)?.url != url)) reject("Video ID changed")
            return
        }
        val actual = info.duration
        if (durationSec != null && durationSec > 0 && actual != null && actual.isFinite() && actual > 0 &&
            abs(durationSec - actual) > (durationSec * 0.01).coerceIn(2.0, 10.0)) {
            reject("Video duration changed")
        }
        if (source == null) return
        fun address(value: String?) = value?.let { BrowserSource.page(it.substringBefore('#'))?.uri() }
        val selected = address(source.url)
        val final = address(info.webpageUrl)
        // Storage servers often answer with a redirect. The file must then be the redirect's target.
        val expected = when {
            info.webpageUrl == null || final == selected -> selected
            final != null && address(info.originalUrl) == selected -> final
            else -> reject("Video address changed")
        }
        fun matches(value: String?): Boolean = value != null && address(value) == expected
        // A page's address can end like a file: a wiki page about "clip.webm". Then a site reader
        // answers for exactly this address, and none of its files is the address itself.
        // HTML5MediaEmbed is the generic reader too: a player in an error page sent instead of the file.
        val siteReader = info.extractorKey.lowercase() !in setOf("generic", "html5mediaembed")
        if (final == selected && siteReader && info.formats.isNotEmpty() &&
            info.formats.none { matches(it.manifestUrl) || matches(it.url) }) return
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

    private const val NAME = "source.id"
    private val COMMON = setOf("master", "index", "playlist", "manifest", "chunklist", "stream", "video")

    /** Which video a page showed. The generic reader's ID is only the page's, so add its file name. */
    internal fun of(info: YtInfo): String {
        val format = info.formats.orEmpty().firstOrNull()
        val file = if (info.extractorKey.equals("Generic", true))
            (format?.manifestUrl ?: format?.url).orEmpty().substringBefore('?').substringAfterLast('/') else ""
        // Every stream of a site may be called master.m3u8. Its folder can hold a key that changes
        // with each visit, so the page's title tells the videos apart.
        val name = if (file.substringBefore('.').lowercase() in COMMON) "$file:${info.title}" else file
        return "${info.extractorKey}:${info.id}:$name"
    }

    /** Called with the info the user confirmed. Parts of another video in [workDir] are dropped. */
    fun remember(url: String, info: YtInfo, workDir: File) = remember(url, of(info), workDir)

    /** The same with the identity [id] of the lookup, when the download is added. */
    fun remember(url: String, id: String, workDir: File) {
        if (BrowserSource.selected(url) != null) return
        val note = File(workDir, NAME)
        val before = if (note.exists()) note.readText() else null
        if (before == id) return
        if (before != null) workDir.listFiles()?.forEach { it.deleteRecursively() }
        workDir.mkdirs()
        // In one step: the queue may already be reading it.
        val tmp = File(workDir, "$NAME.tmp")
        tmp.writeText(id)
        tmp.renameTo(note)
    }

    /**
     * True when parts already in [workDir] may be continued for a download that is added again. With
     * no lookup ([id] null) the task checks it itself. Parts without a note are of an unknown video.
     */
    fun sameParts(url: String, id: String?, workDir: File): Boolean {
        if (BrowserSource.selected(url) != null) return true
        val note = File(workDir, NAME)
        return note.exists() && (id == null || note.readText() == id)
    }

    /**
     * Called before info is fetched again. A task from an older version has no note: its expired
     * info [old] says which video it was. Without that, its parts are of an unknown video and go.
     */
    fun adopt(url: String, old: YtInfo?, workDir: File) {
        if (BrowserSource.selected(url) != null || File(workDir, NAME).exists()) return
        if (old != null) remember(url, old, workDir)
        else workDir.listFiles()?.forEach { it.deleteRecursively() }
    }

    /** Called with newly fetched info. */
    fun sameVideo(url: String, info: YtInfo, workDir: File) {
        if (BrowserSource.selected(url) != null) return
        val note = File(workDir, NAME)
        val before = if (note.exists()) note.readText() else null
        if (before != null && before != of(info)) throw StrawError(ErrorCode.E12, "The page shows another video now")
        note.writeText(of(info))
    }
}
