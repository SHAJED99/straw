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

internal fun isWebUrl(value: String?): Boolean = runCatching {
    val uri = java.net.URI(value!!)
    uri.scheme?.lowercase() in setOf("https", "http") && uri.host != null && uri.userInfo == null
}.getOrDefault(false)

internal fun YtInfo.media(url: String, token: String, av1: Boolean): MediaInfo {
    val list = entries.orEmpty()
    val live = isLive == true || liveStatus in setOf("is_live", "is_upcoming")
    val drm = hasDrm == true || (formats.isNotEmpty() && formats.all { it.hasDrm == true })
    val single = !isPlaylist && !live && !drm
    return MediaInfo(
        if (isPlaylist) InfoKind.MULTI else InfoKind.SINGLE, url, id, extractorKey,
        title ?: url, uploader, duration?.toLong(), thumbnail, live, drm,
        if (single) FormatResolver.videoOptions(this, av1) else emptyList(),
        if (single) FormatResolver.audioOptions(this) else emptyList(),
        if (single) FormatResolver.subtitles(this) else emptyList(),
        token.takeIf { single }, playlistCount?.toLong(), list.page(0),
        isPlaylist && (playlistCount?.let { it > list.size } ?: (list.size >= 50)),
        isPlaylist && (playlistCount == null || extractorKey.contains("channel", true)),
    )
}

private fun TaskEntity.choice() = FormatChoice(kind, maxHeight?.toLong(), audioFormat)

internal fun TaskEntity.snapshot(event: TaskEvent) = TaskSnapshot(
    id, sourceUrl, normalisedUrl, customName ?: title ?: sourceUrl, thumbnailUrl, choice(), status, stage,
    event.percent, event.downloadedBytes, event.totalBytes, event.speedBps, event.etaSec,
    errorCode, rawError, createdAtMs,
)

internal fun TaskEntity.completed() = CompletedTask(
    id, requireNotNull(outputUri), requireNotNull(outputName), requireNotNull(outputMime), kind,
    requireNotNull(outputBytes), durationSec, title ?: sourceUrl, sourceUrl, normalisedUrl,
    choice(), formatLabel.orEmpty(), thumbnailPath, updatedAtMs,
)
