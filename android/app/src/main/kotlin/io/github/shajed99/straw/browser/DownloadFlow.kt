package io.github.shajed99.straw.browser

/**
 * What the download sheet is doing: which address is looked up, what can be chosen and why something
 * cannot be saved. Knows nothing about views, so it runs in plain tests. Flutter answers [lookup]
 * (docs/SDD.md, "Lookup replies"). Nothing is downloaded before [confirm].
 */
internal class DownloadFlow(
    private val lookup: (url: String, seconds: Long?, answer: (Map<*, *>?) -> Unit) -> Unit,
    /** The address being looked up now, so its request details can be found. */
    private val onSource: (String) -> Unit,
    private val changed: (State) -> Unit,
) {
    sealed interface State
    /** [found] can be picked while the lookup runs. */
    data class Looking(val page: Boolean, val found: List<BrowserSource>) : State
    data class Files(val files: List<BrowserSource>, val canCheckPage: Boolean) : State
    data class Videos(val title: String?, val more: Boolean, val videos: List<Video>) : State
    data class Formats(
        val url: String, val title: String, val seconds: Long?, val labels: List<String>, val videoCount: Int,
        val notice: String?, val videoFolder: String, val audioFolder: String,
        /** Language code and name. */
        val subtitles: List<Pair<String, String>>, val selected: Set<String>, val canGoBack: Boolean,
        val rows: List<Row> = emptyList(),
        /** The positions that match Settings best, and whether Settings prefer sound. */
        val video: Int? = null, val audio: Int? = null, val sound: Boolean = false,
        val thumbnail: String? = null,
    ) : State
    /** [reason] is null when nothing is known beyond "not found"; [said] is the app's text for the code. */
    data class Failed(val code: String?, val reason: String?, val found: List<BrowserSource>, val canGoBack: Boolean,
        val said: String? = null, val canUpdate: Boolean = false) : State
    /** One quality. [position] is its place in the combined list that Flutter knows. */
    data class Row(val position: Int, val audio: Boolean, val name: String, val detail: String, val size: String?, val silent: Boolean)

    data class Video(val title: String, val url: String, val seconds: Long?)

    var state: State? = null
        private set
    /** The page's address before the site redirected it. The engine may know only that one. */
    var asked: String? = null

    /** One lookup counts at a time; the answer to an earlier one is ignored. */
    private var turn = 0
    private var closed = false
    private var others = emptyList<BrowserSource>()
    private val failedUrls = mutableSetOf<String>()
    /** Why the page's own video cannot be saved ("live"), for when the files found on it fail vaguely. */
    private var clearReason: String? = null
    private var again: (() -> Unit)? = null
    /** [again] leads to a list of separate videos, not to other files of the same page. */
    private var listed = false
    /** The page to fall back to while files are offered. */
    private var fallback: String? = null

    private val left get() = others.filter { it.url !in failedUrls }
    /** Lists with one video opened without asking. A list may name itself, so this has a limit. */
    private var followed = 0

    private var begin: () -> Unit = {}
    /** A newer engine exists that may read this site. */
    private var canUpdate = false
    private var said: String? = null

    fun start(offer: Offer, asked: String?) {
        this.asked = asked
        repeat = null
        begin = {
            val page = offer.page
            when {
                page != null && (offer.pageFirst || offer.files.isEmpty()) -> checkPage(page, offer.files)
                offer.files.size == 1 && !offer.pageFirst -> checkSource(offer.files.single(), offer.seconds, page, emptyList())
                else -> choose(offer.files, page)
            }
        }
        begin()
    }

    /** The file or video the user picked last, for [retry]. */
    private var repeat: (() -> Unit)? = null

    /** What the user picked last, else from the beginning; also what failed before. */
    fun retry() {
        failedUrls.clear()
        clearReason = null
        followed = 0
        repeat?.let { return it() }
        again = null
        listed = false
        begin()
    }

    private fun show(next: State) {
        if (closed) return
        state = next
        changed(next)
    }

    fun close() {
        closed = true
        turn++
    }

    private fun ask(url: String, seconds: Long?, page: Boolean, failed: (String?, String?) -> Unit) {
        if (closed) return
        val id = ++turn
        show(Looking(page, if (page) left else emptyList()))
        lookup(url, seconds) { data ->
            if (closed || id != turn) return@lookup
            val entries = (data?.get("entries") as? List<*>)?.filterIsInstance<List<*>>().orEmpty().mapNotNull {
                Video(it.getOrNull(0).toString(), it.getOrNull(1) as? String ?: return@mapNotNull null, (it.getOrNull(2) as? Number)?.toLong())
            }
            val labels = (data?.get("labels") as? List<*>)?.filterIsInstance<String>().orEmpty()
            when {
                data != null && entries.isNotEmpty() -> videos(data, entries)
                data != null && labels.isNotEmpty() -> formats(url, data, labels)
                else -> {
                    canUpdate = data?.get("engineUpdate") == true
                    said = data?.get("error") as? String
                    failed(data?.get("code") as? String, said)
                }
            }
        }
    }

    /**
     * Asks the engine about the page. Files already found can be picked while it looks. When it
     * fails they are offered and never tried by themselves: one file may well be an advert.
     */
    fun checkPage(page: String, found: List<BrowserSource>) {
        if (closed) return
        others = found.filter { it.url != page }
        fallback = page
        onSource(page)
        ask(page, null, true) { code, reason ->
            failedUrls += page
            if (code != null && code !in VAGUE && code != "E05") clearReason = reason?.takeIf { it.isNotBlank() }
            asked?.takeIf { it !in failedUrls && code !in FINAL }?.let { return@ask checkPage(it, others) }
            nothing(code, reason, null)
        }
    }

    /** Looks up one file. When it fails, the page is the next thing to try. */
    fun checkSource(source: BrowserSource, seconds: Long?, page: String?, found: List<BrowserSource>) {
        if (closed) return
        others = found
        onSource(source.url)
        ask(source.url, seconds, false) { code, reason ->
            failedUrls += source.url
            if (code !in FINAL && page != null && page !in failedUrls) checkPage(page, others)
            else nothing(code, reason, page)
        }
    }

    /** Several files belong to the video that was pressed or is playing. */
    fun choose(found: List<BrowserSource>, page: String?) {
        turn++
        others = found
        fallback = page
        show(Files(left, page != null && page !in failedUrls))
    }

    /** The user picked one of the files on offer. */
    fun pick(file: BrowserSource) {
        val page = fallback
        val files = others
        followed = 0
        repeat = { fallback = page; others = files; pick(file) }
        again = { choose(others, page) }
        listed = false
        checkSource(file, null, page, others)
    }

    /** From the list of files: look at the whole page instead. */
    fun checkPageInstead() {
        val page = fallback ?: return
        val files = others
        repeat = { fallback = page; others = files; checkPageInstead() }
        checkPage(page, files)
    }

    private fun videos(data: Map<*, *>, items: List<Video>) {
        if (items.size == 1) return if (followed++ < 2) look(items.single()) else nothing(null, null, null)
        again = { videos(data, items) }
        listed = true
        turn++
        show(Videos(data["title"] as? String, data["more"] == true, items))
    }

    /** The user picked one video of a page that has several. */
    fun pick(video: Video) {
        repeat = { pick(video) }
        followed = 0
        look(video)
    }

    private fun look(video: Video) {
        if (closed) return
        onSource(video.url)
        ask(video.url, null, false) { code, reason -> nothing(code, reason, null) }
    }

    private fun formats(url: String, data: Map<*, *>, labels: List<String>) {
        turn++
        val rest = others.filter { it.url != url && it.url !in failedUrls }
        back = again ?: if (rest.isEmpty()) null else ({ choose(rest, url) })
        show(Formats(url, data["title"] as? String ?: "Video", (data["duration"] as? Number)?.toLong(), labels,
            (data["videoCount"] as? Number)?.toInt() ?: 0, data["notice"] as? String,
            data["videoFolder"].toString(), data["audioFolder"].toString(),
            (data["subtitles"] as? List<*>)?.filterIsInstance<List<*>>().orEmpty().filter { it.size >= 2 }.map { it[0].toString() to it[1].toString() },
            (data["selected"] as? List<*>)?.filterIsInstance<String>().orEmpty().toSet(), back != null,
            (data["rows"] as? List<*>).orEmpty().mapIndexedNotNull { i, value ->
                val r = value as? Map<*, *> ?: return@mapIndexedNotNull null
                Row(i, r["audio"] == true, r["name"].toString(), r["detail"] as? String ?: "", r["size"] as? String, r["silent"] == true)
            },
            (data["video"] as? Number)?.toInt(), (data["audio"] as? Number)?.toInt(), data["sound"] == true, data["thumbnail"] as? String))
    }
    /** Where "Not this one? Choose another" leads from the formats. */
    private var back: (() -> Unit)? = null

    /** "Not this one? Choose another". */
    fun goBack() {
        repeat = null
        (if (state is Formats) back else again)?.invoke()
    }

    private fun nothing(code: String?, reason: String?, page: String?) {
        turn++
        fallback = page
        // The page itself loaded, so "check your internet connection" alone would look wrong.
        // "Unsupported" is about the engine; the user cares about the page.
        val known = if (code == "E05") "Straw's downloader could not reach this site. Check your internet connection, then try again."
            else reason?.takeIf { it.isNotBlank() && code != null && code !in VAGUE } ?: clearReason
        val more = code != PROTECTED && (left.isNotEmpty() || page != null && page !in failedUrls)
        show(Failed(code, known, if (code == PROTECTED) emptyList() else left, (listed || more) && again != null, said?.takeIf { code != null && it.isNotBlank() }, canUpdate))
    }

    /** The answer for Flutter, or null while the name cannot be used. */
    fun confirm(choice: Int, name: String, folder: String?, subtitles: Collection<String>): Map<String, Any?>? {
        val shown = state as? Formats ?: return null
        val value = name.trim()
        if (closed || !validName(value) || choice !in shown.labels.indices) return null
        close()
        return mapOf("url" to shown.url, "choice" to choice, "name" to value, "folder" to folder,
            "selected" to if (choice < shown.videoCount) subtitles.toList() else emptyList<String>())
    }

    companion object {
        /** Copy-protected. No other source of the page is offered then. */
        const val PROTECTED = "E03"
        /** Another address of the same video must not be tried after these. */
        private val FINAL = setOf(PROTECTED, "QUEUED")
        /** These say little about the video itself. */
        private val VAGUE = setOf("E01", "E12", "E99")
        private val invalid = Regex("""[\x00-\x1f\\/:*?"<>|]""")

        fun validName(value: String) = value.trim().let { v -> !v.all { it == '.' } && !invalid.containsMatchIn(v) }
        fun suggestName(title: String, pageTitle: String) = BrowserSource.fileName(title, pageTitle).replace(invalid, "").trim()
        fun clock(seconds: Long): String {
            val rest = "${(seconds / 60 % 60).toString().padStart(if (seconds >= 3600) 2 else 1, '0')}:${(seconds % 60).toString().padStart(2, '0')}"
            return if (seconds >= 3600) "${seconds / 3600}:$rest" else rest
        }
    }
}
