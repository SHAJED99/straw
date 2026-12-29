package io.github.shajed99.straw.pipeline

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** The subset of yt-dlp's JSON Straw reads (SDD 7.5). Unknown keys are ignored. */
@Serializable
data class YtInfo(
    /** 'playlist' for lists, null for videos. */
    @SerialName("_type") val type: String? = null,
    val id: String = "",
    val title: String? = null,
    val uploader: String? = null,
    val duration: Double? = null,
    val thumbnail: String? = null,
    @SerialName("extractor_key") val extractorKey: String = "",
    @SerialName("webpage_url") val webpageUrl: String? = null,
    @SerialName("is_live") val isLive: Boolean? = null,
    /** 'is_live', 'is_upcoming', 'was_live', 'not_live', … */
    @SerialName("live_status") val liveStatus: String? = null,
    val formats: List<YtFormat> = emptyList(),
    val subtitles: Map<String, List<YtSub>> = emptyMap(),
    @SerialName("automatic_captions") val autoCaptions: Map<String, List<YtSub>> = emptyMap(),
    val entries: List<YtEntry>? = null,
    @SerialName("playlist_count") val playlistCount: Int? = null,
    @SerialName("_has_drm") val hasDrm: Boolean? = null,
) {
    val isPlaylist: Boolean get() = type == "playlist" || entries != null

    /** DASH manifests often omit the length; the player's own length allows size estimates. */
    fun withDuration(seconds: Long?): YtInfo =
        if (duration == null && seconds != null && seconds > 0) copy(duration = seconds.toDouble()) else this

    companion object {
        val json = Json {
            ignoreUnknownKeys = true
            coerceInputValues = true
            isLenient = true
            allowSpecialFloatingPointValues = true
        }

        fun parse(text: String): YtInfo = json.decodeFromString(serializer(), text)
    }
}

@Serializable
data class YtFormat(
    @SerialName("format_id") val formatId: String,
    val ext: String = "",
    /** 'none' = audio only; null = unknown (counts as present). */
    val vcodec: String? = null,
    /** 'none' = video only; null = unknown (counts as present). */
    val acodec: String? = null,
    val height: Int? = null,
    val filesize: Long? = null,
    @SerialName("filesize_approx") val filesizeApprox: Long? = null,
    /** kbit/s */
    val tbr: Double? = null,
    val abr: Double? = null,
    val protocol: String? = null,
    @SerialName("manifest_url") val manifestUrl: String? = null,
    val url: String? = null,
    @SerialName("has_drm") val hasDrm: Boolean? = null,
    @SerialName("audio_channels") val audioChannels: Int? = null,
    /** yt-dlp gives the original audio track a higher value (YouTube: 10 for original, -1 for dubs). */
    @SerialName("language_preference") val languagePreference: Int? = null,
)

@Serializable
data class YtSub(val ext: String = "", val name: String? = null)

@Serializable
data class YtEntry(
    val url: String? = null,
    val id: String? = null,
    val title: String? = null,
    val thumbnail: String? = null,
    val duration: Double? = null,
    @SerialName("ie_key") val ieKey: String? = null,
    /** 'private', 'needs_auth', 'premium_only', 'subscriber_only', 'unlisted', 'public', … */
    val availability: String? = null,
)
