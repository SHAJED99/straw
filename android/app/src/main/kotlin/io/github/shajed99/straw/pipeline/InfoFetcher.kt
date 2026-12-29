package io.github.shajed99.straw.pipeline

import io.github.shajed99.straw.data.InfoCache
import io.github.shajed99.straw.browser.PlaylistRequest
import io.github.shajed99.straw.data.TaskEntity
import io.github.shajed99.straw.errors.ErrorCode
import io.github.shajed99.straw.errors.StrawError
import kotlinx.serialization.SerializationException
import java.io.File

/** Fetches video info with yt-dlp -J (SDD 7.5; SRS-INF-01, IF-09, DL-22). */
class InfoFetcher(private val ytdlp: YtDlpRunner, private val cache: InfoCache) {

    /** Info for the format sheet, and the cache token of its raw JSON. Times out after 30 s (E99). */
    internal suspend fun fetch(
        url: String, timeoutMs: Long = INFO_TIMEOUT_MS,
        browser: Boolean = false, durationSec: Long? = null,
        playlist: PlaylistRequest? = null,
    ): Pair<YtInfo, String> {
        val options = if (browser) playlist?.optionsFor(url).orEmpty() else emptyList()
        val json = ytdlp.run(options + YtDlpArgs.info(url), timeoutMs)
        val info = parse(json)
        if (browser) BrowserIdentity.verify(url, durationSec, info)
        return info.withDuration(durationSec) to cache.put(json)
    }

    /** One page of a list: entries [offset, offset + limit) and whether more may follow. */
    suspend fun fetchEntries(url: String, offset: Int, limit: Int): Pair<List<YtEntry>, Boolean> {
        val info = parse(ytdlp.run(YtDlpArgs.entries(url, offset, limit), INFO_TIMEOUT_MS))
        val entries = info.entries.orEmpty()
        val more = info.playlistCount?.let { offset + entries.size < it } ?: (entries.size >= limit)
        return entries to more
    }

    /** The task's info: the cached JSON if under 30 minutes old (D-07), else a fresh fetch. */
    suspend fun forTask(task: TaskEntity): Pair<YtInfo, File> {
        // Browser saves always include the confirmed output name. Revalidate the
        // selected media on cache hits and after a refresh (e.g. a delayed retry).
        val browser = task.customName != null
        task.infoToken?.let { cache.get(it) }?.let { file ->
            runCatching { parse(file.readText()) }.getOrNull()?.let {
                if (browser) BrowserIdentity.verify(task.sourceUrl, task.durationSec, it)
                return it.withDuration(task.durationSec) to file
            }
        }
        val (info, token) = fetch(task.sourceUrl, TASK_INFO_TIMEOUT_MS, browser, task.durationSec)
        val file = cache.get(token) ?: throw StrawError(ErrorCode.E99, "info cache lost $token")
        return info to file
    }

    private fun parse(json: String): YtInfo = try {
        YtInfo.parse(json)
    } catch (e: SerializationException) {
        throw StrawError(ErrorCode.E99, "yt-dlp returned info Straw cannot read", e.message)
    } catch (e: IllegalArgumentException) {
        throw StrawError(ErrorCode.E99, "yt-dlp returned info Straw cannot read", e.message)
    }

    companion object {
        /** SRS-IF-09. */
        const val INFO_TIMEOUT_MS = 30_000L
        /** Inside a running task nobody is waiting on screen, so the engine gets longer. */
        const val TASK_INFO_TIMEOUT_MS = 90_000L
    }
}
