package io.github.shajed99.straw.data

import io.github.shajed99.straw.core.Clock
import java.io.File
import java.util.UUID

/**
 * Raw yt-dlp info JSON kept for reuse (D-07, SRS-DL-22): the format sheet fetches it once and the
 * task's parts load it with --load-info-json. Files are `<dir>/<token>.json`, dir = cacheDir/info.
 * A lookup stays in memory until its download is confirmed, so a cancelled one leaves nothing on
 * the phone (SRS-BRW-05).
 */
class InfoCache(private val dir: File, private val clock: Clock) {

    private class Lookup(val json: String, val atMs: Long)

    private val unconfirmed = LinkedHashMap<String, Lookup>()

    /** Remembers [json] in memory and returns its token (a random UUID). Only the latest few stay. */
    @Synchronized
    fun put(json: String): String {
        val token = UUID.randomUUID().toString()
        unconfirmed[token] = Lookup(json, clock.nowMs())
        while (unconfirmed.size > 1 &&
            (unconfirmed.size > MAX_LOOKUPS || unconfirmed.values.sumOf { it.json.length } > MAX_CHARS)
        ) unconfirmed.remove(unconfirmed.keys.first())
        return token
    }

    /** The user confirmed the download: writes the remembered lookup to its file, with its real age. */
    @Synchronized
    fun keep(token: String) {
        write(token, unconfirmed[token] ?: return)
        unconfirmed.remove(token)
    }

    /** Info fetched for a confirmed task goes straight to a file. */
    @Synchronized
    fun store(json: String): String =
        UUID.randomUUID().toString().also { write(it, Lookup(json, clock.nowMs())) }

    private fun write(token: String, lookup: Lookup) {
        dir.mkdirs()
        val tmp = File(dir, "$token.tmp")
        val file = File(dir, "$token.json")
        try {
            tmp.writeText(lookup.json)
            check(tmp.renameTo(file)) { "could not store info $token" }
            file.setLastModified(lookup.atMs)
        } finally {
            tmp.delete()
        }
    }

    /** The file for [token] if it exists and is younger than [maxAgeMs], else null. */
    fun get(token: String, maxAgeMs: Long = 30 * 60_000): File? {
        if (!TOKEN.matches(token)) return null
        val f = File(dir, "$token.json")
        if (!f.isFile) return null
        return if (clock.nowMs() - f.lastModified() < maxAgeMs) f else null
    }

    /** Drops everything: links found by an old engine may be refused by the site. */
    @Synchronized
    fun clear() {
        unconfirmed.clear()
        dir.listFiles()?.forEach { it.delete() }
    }

    fun deleteOlderThan(ageMs: Long = 24 * 3_600_000) {
        val now = clock.nowMs()
        dir.listFiles()?.forEach { if (now - it.lastModified() >= ageMs) it.delete() }
    }

    private companion object {
        const val MAX_LOOKUPS = 4
        const val MAX_CHARS = 8_000_000
        val TOKEN = Regex("^[0-9a-f-]{36}$")
    }
}
