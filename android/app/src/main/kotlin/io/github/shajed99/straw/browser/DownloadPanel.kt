package io.github.shajed99.straw.browser

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import io.github.shajed99.straw.bridge.FolderPick

/**
 * The open download sheet: the lookup ([DownloadFlow]) and what the user has chosen so far. The
 * choices stay when adding fails, so nothing has to be typed twice.
 */
@Stable
internal class DownloadPanel(
    val site: String,
    val pageTitle: String,
    /** No thumbnail, no error log. */
    val secret: Boolean,
    private val call: (method: String, args: Any?, answer: (Any?) -> Unit) -> Unit,
    onSource: (String) -> Unit,
    /** The queue has the task. */
    private val added: () -> Unit,
) {
    /** What became of the last tap on Download. */
    sealed interface Result
    data class Exists(val name: String) : Result
    data object Queued : Result
    data class Refused(val text: String, val folder: Boolean) : Result

    var state by mutableStateOf<DownloadFlow.State>(DownloadFlow.Looking(true, emptyList()))
        private set
    /** What is being added must not change meanwhile, so all setters wait for the queue's answer. */
    private var soundChosen by mutableStateOf(false)
    var sound: Boolean
        get() = soundChosen
        set(value) { if (!sending) { soundChosen = value; result = null } }
    private var video by mutableStateOf<Int?>(null)
    private var audio by mutableStateOf<Int?>(null)
    private var nameTyped by mutableStateOf("")
    var name: String
        get() = nameTyped
        set(value) { if (!sending) nameTyped = value }
    private var folderPicked by mutableStateOf<FolderPick?>(null)
    var folder: FolderPick?
        get() = folderPicked
        set(value) { if (!sending) { folderPicked = value; result = null } }
    private var tracks by mutableStateOf(emptySet<String>())
    var subtitles: Set<String>
        get() = tracks
        set(value) { if (!sending) tracks = value }
    var sending by mutableStateOf(false)
        private set
    var updating by mutableStateOf(false)
        private set
    var result by mutableStateOf<Result?>(null)
        private set

    /** The chosen position in the combined list. */
    val choice: Int? get() = if (sound) audio else video

    private var closed = false
    private val flow = DownloadFlow({ url, seconds, answer ->
        call("lookup", mapOf("url" to url, "duration" to seconds, "private" to secret)) { answer(it as? Map<*, *>) }
    }, onSource) { next ->
        state = next
        if (next is DownloadFlow.Formats) {
            video = next.video
            audio = next.audio
            soundChosen = audio != null && (next.sound || video == null)
            nameTyped = DownloadFlow.suggestName(next.title, pageTitle)
            folderPicked = null
            tracks = next.selected
            result = null
        }
    }

    fun start(offer: Offer, asked: String?) = flow.start(offer, asked)
    fun retry() = flow.retry()
    fun back() { if (!sending) flow.goBack() }
    fun pick(file: BrowserSource) = flow.pick(file)
    fun pick(video: DownloadFlow.Video) = flow.pick(video)
    fun checkPage() = flow.checkPageInstead()
    fun pick(row: DownloadFlow.Row) {
        if (sending) return
        if (row.audio) audio = row.position else video = row.position
        result = null
    }

    /** The lookup belongs to the sheet and ends with it. */
    fun close() {
        if (closed) return
        closed = true
        flow.close()
        if (!sending) call("cancelLookup", null) {}
    }

    /** One tap, one task: nothing happens while the queue has not answered. */
    fun download(again: Boolean = false) {
        val formats = state as? DownloadFlow.Formats ?: return
        val position = choice ?: return
        if (sending || closed || !DownloadFlow.validName(name)) return
        sending = true
        result = null
        call("confirm", mapOf("url" to formats.url, "choice" to position, "name" to name.trim(), "folder" to folder?.treeUri,
            "selected" to if (sound) emptyList() else subtitles.toList(), "again" to again)) { reply ->
            sending = false
            val data = reply as? Map<*, *>
            when (data?.get("status")) {
                "added" -> { closed = true; flow.close(); added() }
                "exists" -> result = Exists(data["name"].toString())
                "queued" -> result = Queued
                else -> result = Refused(data?.get("error") as? String ?: "Could not add this download.", data?.get("status") == "folder")
            }
            // Closed while the queue was busy.
            if (closed && data?.get("status") != "added") call("cancelLookup", null) {}
        }
    }

    fun openSaved() {
        val formats = state as? DownloadFlow.Formats ?: return
        call("openSaved", mapOf("url" to formats.url, "choice" to (choice ?: return))) {}
    }

    fun updateEngine(done: (String?) -> Unit) {
        if (updating) return
        updating = true
        call("updateEngine", null) { reply ->
            updating = false
            val data = reply as? Map<*, *>
            when {
                data?.get("changed") == true -> {
                    done(null)
                    // The user may have gone on with another file meanwhile.
                    if (!closed && state is DownloadFlow.Failed) retry()
                }
                else -> done(data?.get("error") as? String ?: "Engine is up to date")
            }
        }
    }

    /** What to say about a failure and what can be done about it (docs/BROWSER-DESIGN.md, "Download sheet"). */
    data class Advice(val text: String, val detail: String?, /** Look at the page as it is now. */ val scan: Boolean, val retry: Boolean, val update: Boolean, val log: Boolean, val view: Boolean)

    companion object {
        fun advice(f: DownloadFlow.Failed, secret: Boolean): Advice {
            val unknown = f.reason == null && f.code !in setOf("E12", "E99")
            val text = when {
                f.code == "QUEUED" -> "Already in downloads"
                f.found.isNotEmpty() && f.reason == null -> "Straw could not read this page's video by itself."
                unknown -> "No video found on this page."
                else -> f.reason ?: f.said ?: "Could not read this page."
            }
            return Advice(text,
                if (unknown && f.found.isEmpty() && f.code != "QUEUED")
                    "Start playing it, then scan again. Live, copy-protected and login-only videos can't be saved." else null,
                // Trying the same address again finds no video that started later.
                scan = f.code in setOf(null, "E01"),
                retry = f.code in setOf("E05", "E06", "E09", "E99"),
                update = f.canUpdate && f.code in setOf("E01", "E07", "E99"),
                log = !secret && f.code != null && f.code != "QUEUED", view = f.code == "QUEUED")
        }
    }
}
