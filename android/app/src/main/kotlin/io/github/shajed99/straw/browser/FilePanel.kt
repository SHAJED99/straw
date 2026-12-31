package io.github.shajed99.straw.browser

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import io.github.shajed99.straw.storage.FileNamer

/** The open sheet for a [file] that is no video. Nothing is downloaded before [download]. */
@Stable
internal class FilePanel(
    val file: LinkedFile,
    val site: String,
    val secret: Boolean,
    private val call: (method: String, args: Any?, answer: (Any?) -> Unit) -> Unit,
    /** The queue has the task. */
    private val added: () -> Unit,
) {
    private var typed by mutableStateOf(file.base)
    /** Without the ending. */
    var name: String
        get() = typed
        set(value) { if (!sending) typed = value }
    var sending by mutableStateOf(false)
        private set
    var result by mutableStateOf<DownloadPanel.Result?>(null)
        private set
    val valid get() = DownloadFlow.validName(name) && FileNamer.fits(name)
    val tooLong get() = !FileNamer.fits(name)
    /** As it will be saved. Also without an ending from the site, "x.apk" is an app. */
    private val fullName get() = FileNamer.sanitize(name, "") + file.end
    val isApp get() = file.isApp(fullName)

    /** One tap, one task: nothing happens while the queue has not answered. */
    fun download(again: Boolean = false) {
        if (sending || !valid) return
        sending = true
        result = null
        call("saveFile", mapOf("url" to file.url, "name" to fullName, "mime" to file.mime, "size" to file.size,
            "userAgent" to file.userAgent, "referer" to file.referer, "private" to secret, "again" to again)) { reply ->
            sending = false
            val data = reply as? Map<*, *>
            when (data?.get("status")) {
                "added" -> added()
                "exists" -> result = DownloadPanel.Exists(data["name"].toString())
                "queued" -> result = DownloadPanel.Queued
                else -> result = DownloadPanel.Refused(data?.get("error") as? String ?: "Could not add this download.", false)
            }
        }
    }

    fun openSaved() = call("openFile", file.url) {}
}
