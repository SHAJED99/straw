package io.github.shajed99.straw.pipeline

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject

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
    /** The address given to yt-dlp, before redirects. */
    @SerialName("original_url") val originalUrl: String? = null,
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
    val live get() = isLive == true || liveStatus in setOf("is_live", "is_upcoming")
    val protected get() = hasDrm == true || (formats.isNotEmpty() && formats.all { it.hasDrm == true })
    /** One video that a download can be confirmed for. */
    val single get() = !isPlaylist && !live && !protected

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

        /**
         * Podcast and other simple sites give one address in the video itself, with no list of
         * formats. yt-dlp's -f accepts that format's ID like any other. Only a known media file
         * counts: the generic reader also answers with player pages (.php) and unknown data.
         */
        fun parse(text: String): YtInfo {
            val info = json.decodeFromString(serializer(), text)
            if (info.formats.isNotEmpty() || info.isPlaylist) return info
            val all = json.parseToJsonElement(text).jsonObject
            if (all["url"] == null || all["format_id"] == null) return info
            val one = json.decodeFromJsonElement(YtFormat.serializer(), all)
            return if (FormatResolver.isMediaFile(one.ext)) info.copy(formats = listOf(one)) else info
        }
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
    val width: Int? = null,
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
    /** 'DASH audio', 'en (Main), high', 'audio description', … */
    @SerialName("format_note") val formatNote: String? = null,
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
