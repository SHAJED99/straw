package io.github.shajed99.straw.bridge

import io.github.shajed99.straw.data.TaskEntity
import io.github.shajed99.straw.pipeline.FormatResolver
import io.github.shajed99.straw.pipeline.YtEntry
import io.github.shajed99.straw.pipeline.YtInfo

internal fun List<YtEntry>.page(offset: Long) = mapIndexed { i, item ->
    val unavailable = when {
        item.availability in setOf("private", "needs_auth", "premium_only", "subscriber_only") -> "E02"
        !isWebUrl(item.url) -> "E07"
        else -> null
    }
    MultiEntry(offset + i + 1, item.url.orEmpty(), item.title, item.thumbnail, item.duration?.toLong(), unavailable)
}

internal fun isWebUrl(value: String?): Boolean =
    value?.let { io.github.shajed99.straw.browser.WebAddress.parse(it) }?.scheme?.lowercase() in setOf("https", "http")

internal fun YtInfo.media(url: String, token: String, av1: Boolean): MediaInfo {
    val list = entries.orEmpty()
    val video = if (single) FormatResolver.videoOptions(this, av1) else emptyList()
    return MediaInfo(
        if (isPlaylist) InfoKind.MULTI else InfoKind.SINGLE, url, id, extractorKey,
        // The title becomes a file name and stands in notifications; an address can hold more than a name.
        title?.takeIf { it.isNotBlank() } ?: io.github.shajed99.straw.browser.WebAddress.parse(url)?.host ?: "Video", uploader, duration?.toLong(), thumbnail, live, protected,
        video,
        if (single) FormatResolver.audioOptions(this) else emptyList(),
        if (single) FormatResolver.subtitles(this) else emptyList(),
        token.takeIf { single }, playlistCount?.toLong(), list.page(0),
        isPlaylist && (playlistCount?.let { it > list.size } ?: (list.size >= 50)),
        isPlaylist && (playlistCount == null || extractorKey.contains("channel", true)),
        videoUnavailable = single && FormatResolver.videoUnavailable(this, video),
    )
}

private fun TaskEntity.choice() = FormatChoice(kind, maxHeight?.toLong(), audioFormat)

internal fun TaskEntity.snapshot(event: TaskEvent) = TaskSnapshot(
    id, sourceUrl, normalisedUrl, customName ?: title ?: sourceUrl, thumbnailUrl, choice(), status, stage,
    event.percent, event.downloadedBytes, event.totalBytes, event.speedBps, event.etaSec,
    errorCode, rawError, createdAtMs, updatedAtMs,
)

internal fun TaskEntity.completed() = CompletedTask(
    id, requireNotNull(outputUri), requireNotNull(outputName), requireNotNull(outputMime), kind,
    requireNotNull(outputBytes), durationSec, title ?: sourceUrl, sourceUrl, normalisedUrl,
    choice(), formatLabel.orEmpty(), thumbnailPath, updatedAtMs,
)
