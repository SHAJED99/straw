package io.github.shajed99.straw.data

import io.github.shajed99.straw.core.Clock
import java.io.File
import java.util.UUID

/**
 * Raw yt-dlp info JSON kept for reuse (D-07, SRS-DL-22): the format sheet fetches it once and the
 * task's parts load it with --load-info-json. Files are `<dir>/<token>.json`, dir = cacheDir/info.
 */
class InfoCache(private val dir: File, private val clock: Clock) {

    /** Stores [json] and returns its token (a random UUID). */
    fun put(json: String): String {
        dir.mkdirs()
        val token = UUID.randomUUID().toString()
        val tmp = File(dir, "$token.tmp")
        tmp.writeText(json)
        check(tmp.renameTo(File(dir, "$token.json"))) { "could not store info $token" }
        return token
    }

    /** The file for [token] if it exists and is younger than [maxAgeMs], else null. */
    fun get(token: String, maxAgeMs: Long = 30 * 60_000): File? {
        if (!TOKEN.matches(token)) return null
        val f = File(dir, "$token.json")
        if (!f.isFile) return null
        return if (clock.nowMs() - f.lastModified() < maxAgeMs) f else null
    }

    /** Drops everything: links found by an old engine may be refused by the site. */
    fun clear() {
        dir.listFiles()?.forEach { it.delete() }
    }

    fun deleteOlderThan(ageMs: Long = 24 * 3_600_000) {
        val now = clock.nowMs()
        dir.listFiles()?.forEach { if (now - it.lastModified() >= ageMs) it.delete() }
    }

    private companion object {
        val TOKEN = Regex("^[0-9a-f-]{36}$")
    }
}
