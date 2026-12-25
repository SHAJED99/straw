package io.github.shajed99.straw.update

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URI
import java.net.URL

/**
 * Straw's own HTTPS requests: GitHub only (SRS-COM-01, 03, 04). Plain HttpURLConnection, https only,
 * a generic User-Agent, and redirects followed by hand so every hop is checked against [allowed].
 * Open so tests can replace it.
 */
open class HttpsClient(private val userAgent: String) {

    /** Inspect a public release redirect without downloading the whole release page. */
    open suspend fun redirect(url: String): String? = withContext(Dispatchers.IO) {
        require(allowed(url))
        val c = URL(url).openConnection() as HttpURLConnection
        try {
            c.connectTimeout = 15_000
            c.readTimeout = 15_000
            c.instanceFollowRedirects = false
            c.requestMethod = "HEAD"
            c.setRequestProperty("User-Agent", userAgent)
            if (c.responseCode in 300..399) c.getHeaderField("Location") else null
        } finally { c.disconnect() }
    }

    /** GET as UTF-8 text (JSON or a checksum file). */
    open suspend fun getText(url: String): String = withContext(Dispatchers.IO) {
        open(url).let { c ->
            try {
                c.inputStream.bufferedReader().use { it.readText() }
            } finally {
                c.disconnect()
            }
        }
    }

    /** Streams [url] into [to] (replaced). [onProgress] gets (bytes so far, total or null). */
    open suspend fun download(url: String, to: File, onProgress: (Long, Long?) -> Unit = { _, _ -> }) =
        withContext(Dispatchers.IO) {
            val c = open(url)
            try {
                val total = c.contentLengthLong.takeIf { it >= 0 }
                c.inputStream.use { input ->
                    to.outputStream().use { out ->
                        val buf = ByteArray(1 shl 16)
                        var done = 0L
                        while (true) {
                            ensureActive()
                            val n = input.read(buf)
                            if (n < 0) break
                            out.write(buf, 0, n)
                            done += n
                            onProgress(done, total)
                        }
                    }
                }
            } finally {
                c.disconnect()
            }
        }

    private fun open(start: String): HttpURLConnection {
        var url = start
        repeat(MAX_REDIRECTS + 1) {
            if (!allowed(url)) throw IOException("Refused request to a host outside GitHub: ${hostOf(url)}")
            val c = (URL(url).openConnection() as HttpURLConnection).apply {
                connectTimeout = 15_000
                readTimeout = 30_000
                instanceFollowRedirects = false
                setRequestProperty("User-Agent", userAgent)
                setRequestProperty("Accept", "*/*")
            }
            val code = c.responseCode
            if (code in 300..399) {
                val next = c.getHeaderField("Location") ?: throw IOException("HTTP $code without Location")
                c.disconnect()
                url = URL(URL(url), next).toString()
                return@repeat
            }
            if (code !in 200..299) {
                c.disconnect()
                throw IOException("HTTP $code from ${hostOf(url)}")
            }
            return c
        }
        throw IOException("Too many redirects")
    }

    companion object {
        private const val MAX_REDIRECTS = 5

        /** https to github.com, api.github.com or a *.githubusercontent.com download host (SRS-COM-03). */
        fun allowed(url: String): Boolean {
            val uri = runCatching { URI(url) }.getOrNull() ?: return false
            if (!uri.scheme.equals("https", ignoreCase = true)) return false
            val host = uri.host?.lowercase() ?: return false
            return host == "github.com" || host == "api.github.com" || host.endsWith(".githubusercontent.com")
        }

        private fun hostOf(url: String) = runCatching { URI(url).host }.getOrNull() ?: "?"
    }
}
