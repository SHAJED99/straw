package io.github.shajed99.straw.engine

import io.github.shajed99.straw.update.HttpsClient
import io.github.shajed99.straw.update.Sha256
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.File
import java.io.IOException

/**
 * Replaces yt-dlp with a checksum-verified release from GitHub (SDD 7.8, SRS-ENG-04; S-03).
 * youtubedl-android's own updater checks no hash and deletes the old file first, so Straw does not
 * use it. The engine file is a Python zipapp of about 3 MB.
 *
 * @param engineFile <noBackupFilesDir>/youtubedl-android/yt-dlp/yt-dlp
 * @param runVersion runs 'yt-dlp --version' on the installed file and returns its output
 */
open class EngineUpdater(
    private val http: HttpsClient,
    private val engineFile: File,
    private val runVersion: suspend () -> String,
) {
    data class Release(val tag: String, val binaryUrl: String, val sumsUrl: String)

    /** Latest stable release tag (= version), e.g. '2026.12.12'. */
    suspend fun latestVersion(): String = latestRelease().tag

    open suspend fun latestRelease(): Release {
        // The stable release page is independent of the shared GitHub REST quota.
        // Pin both assets to one validated tag, even if a new release lands mid-update.
        val location = http.redirect("$RELEASES/latest")
        return location?.let(::releaseFromLocation) ?: parseRelease(http.getText(LATEST_URL))
    }

    /**
     * Downloads [release]'s 'yt-dlp' asset to yt-dlp.new, checks it against SHA2-256SUMS, keeps the
     * current file as yt-dlp.bak, moves the new one into place and runs '--version'. If that fails or
     * names another version, yt-dlp.bak goes back and this throws. On a hash mismatch the current
     * engine is never touched. The caller makes sure no yt-dlp process is running (EngineGate).
     */
    open suspend fun install(release: Release) {
        val dir = engineFile.parentFile ?: throw IOException("engine file has no folder")
        val fresh = File(dir, "yt-dlp.new")
        val backup = File(dir, "yt-dlp.bak")
        try {
            val expected = checksumFor(http.getText(release.sumsUrl), BINARY)
                ?: throw IOException("SHA2-256SUMS has no line for $BINARY")
            http.download(release.binaryUrl, fresh)
            val actual = withContext(Dispatchers.IO) { Sha256.ofFile(fresh) }
            if (!actual.equals(expected, ignoreCase = true)) {
                throw IOException("checksum mismatch: expected $expected, got $actual")
            }
            withContext(Dispatchers.IO) {
                engineFile.copyTo(backup, overwrite = true)
                move(fresh, engineFile)
            }
        } finally {
            fresh.delete()
        }
        val reported = try {
            runVersion().trim()
        } catch (e: CancellationException) {
            restore(backup)
            throw e
        } catch (t: Throwable) {
            restore(backup)
            throw IOException("the new engine does not run: ${t.message}", t)
        }
        if (reported != release.tag) {
            restore(backup)
            throw IOException("the new engine reports '$reported', expected '${release.tag}'")
        }
        backup.delete()
    }

    private suspend fun restore(backup: File) = withContext(Dispatchers.IO) {
        if (backup.exists()) move(backup, engineFile)
    }

    private fun move(from: File, to: File) {
        if (!from.renameTo(to)) {
            from.copyTo(to, overwrite = true)
            from.delete()
        }
    }

    companion object {
        private const val RELEASES = "https://github.com/yt-dlp/yt-dlp/releases"
        internal fun releaseFromLocation(location: String): Release? {
            val prefix = "$RELEASES/tag/"
            if (!location.startsWith(prefix)) return null
            val tag = location.removePrefix(prefix)
            if (!Regex("""[0-9]{4}\.[0-9]{2}\.[0-9]{2}(\.[0-9]+)?""").matches(tag)) return null
            return Release(tag, "$RELEASES/download/$tag/$BINARY", "$RELEASES/download/$tag/$SUMS")
        }

        const val LATEST_URL = "https://api.github.com/repos/yt-dlp/yt-dlp/releases/latest"
        const val BINARY = "yt-dlp"
        private const val SUMS = "SHA2-256SUMS"
        private val json = Json { ignoreUnknownKeys = true }

        /** Tag and the URLs of the 'yt-dlp' and 'SHA2-256SUMS' assets from a GitHub release JSON. */
        fun parseRelease(body: String): Release {
            val root = json.parseToJsonElement(body).jsonObject
            val tag = root["tag_name"]?.jsonPrimitive?.content ?: throw IOException("release has no tag")
            var bin: String? = null
            var sums: String? = null
            root["assets"]?.jsonArray?.forEach { a ->
                val o = a.jsonObject
                val url = o["browser_download_url"]?.jsonPrimitive?.content ?: return@forEach
                when (o["name"]?.jsonPrimitive?.content) {
                    BINARY -> bin = url
                    SUMS -> sums = url
                }
            }
            return Release(
                tag,
                bin ?: throw IOException("release $tag has no $BINARY asset"),
                sums ?: throw IOException("release $tag has no $SUMS asset"),
            )
        }

        /** The hash for [name] in a 'sha256  name' file (an optional '*' marks binary mode). */
        fun checksumFor(sums: String, name: String): String? = sums.lineSequence()
            .map { it.trim().split(Regex("\\s+")) }
            .firstOrNull { it.size == 2 && it[1].removePrefix("*") == name && it[0].length == 64 }
            ?.get(0)?.lowercase()

        /** Compares yt-dlp versions such as '2026.12.12' and '2026.12.12.1' part by part. */
        fun compareVersions(a: String, b: String): Int {
            val x = a.trim().split('.').map { it.toIntOrNull() ?: 0 }
            val y = b.trim().split('.').map { it.toIntOrNull() ?: 0 }
            for (i in 0 until maxOf(x.size, y.size)) {
                val c = (x.getOrElse(i) { 0 }).compareTo(y.getOrElse(i) { 0 })
                if (c != 0) return c
            }
            return 0
        }
    }
}
