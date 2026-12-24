package io.github.shajed99.straw.pipeline

import io.github.shajed99.straw.bridge.MediaKind

enum class PartRole(val stem: String) { SINGLE("s"), VIDEO("v"), AUDIO("a") }

data class PartSpec(val role: PartRole, val formatId: String, val ext: String, val estimatedBytes: Long?)

sealed interface Processing {
    /** The single part is the file. */
    data object None : Processing
    /** HLS part (MPEG-TS) → MP4 or M4A, stream copy. */
    data object Rewrap : Processing
    data class Merge(val container: Container, val convertAudioToAac: Boolean) : Processing
    data class ConvertAudio(val to: AudioTarget) : Processing
}

enum class Container(val ext: String, val mime: String, val label: String) {
    MP4("mp4", "video/mp4", "MP4"),
    WEBM("webm", "video/webm", "WebM"),
}

enum class AudioTarget(val ext: String, val mime: String) {
    AAC_128("m4a", "audio/mp4"),
    MP3_192("mp3", "audio/mpeg"),
}

/** What to download and how to finish it (SDD 7.5). */
data class DownloadPlan(
    /** 1 (SINGLE or AUDIO) or 2 (VIDEO + AUDIO). */
    val parts: List<PartSpec>,
    val processing: Processing,
    val outputExt: String,
    val outputMime: String,
    val kind: MediaKind,
    val subtitleLangs: List<String>,
    val estimatedBytes: Long?,
    val useAria2c: Boolean,
    /** '1080p · H.264 · MP4', 'MP3 · 192 kbps', … */
    val label: String,
) {
    val needsProcessing: Boolean get() = processing != Processing.None

    /** SRS-DL-10. Every output is copied from the work dir, so even an unprocessed file needs room twice. */
    val spaceMultiplier: Double get() = 2.1
}
