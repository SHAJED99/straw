package io.github.shajed99.straw.pipeline

import io.github.shajed99.straw.bridge.AudioFormat
import io.github.shajed99.straw.bridge.AudioOption
import io.github.shajed99.straw.bridge.FormatChoice
import io.github.shajed99.straw.bridge.MediaKind
import io.github.shajed99.straw.bridge.SubtitleTrack
import io.github.shajed99.straw.bridge.VideoOption
import io.github.shajed99.straw.errors.ErrorCode
import io.github.shajed99.straw.errors.StrawError

/**
 * Turns yt-dlp's format list into the options Straw offers and the plan for one choice
 * (SDD 8.1; SRS-FMT-01…09, DL-20, INF-03, INF-04). Pure: [av1InMp4] comes from MuxerSupport.
 */
object FormatResolver {

    /** One offered video height with the plan that produces it. */
    private class VideoCandidate(val option: VideoOption, val plan: DownloadPlan)

    private val PROTOCOLS = setOf("https", "http", "m3u8", "m3u8_native", "http_dash_segments")
    private val HLS = setOf("m3u8", "m3u8_native")
    private const val MAX_HEIGHT = 4320
    private const val MP3_BYTES_PER_SEC = 24_000L    // 192 kbit/s
    private const val AAC_BYTES_PER_SEC = 16_000L    // 128 kbit/s

    fun videoOptions(info: YtInfo, av1InMp4: Boolean): List<VideoOption> =
        videoCandidates(info, usable(info), av1InMp4).map { it.option }

    fun audioOptions(info: YtInfo): List<AudioOption> {
        val formats = usable(info)
        return listOfNotNull(
            audioPlan(info, formats, AudioFormat.M4A)?.let {
                AudioOption(AudioFormat.M4A, it.estimatedBytes, needsConversion = it.processing is Processing.ConvertAudio)
            },
            audioPlan(info, formats, AudioFormat.MP3)?.let {
                AudioOption(AudioFormat.MP3, it.estimatedBytes, needsConversion = it.processing is Processing.ConvertAudio)
            },
        )
    }

    /**
     * Uploaded subtitles first, then automatic ones for languages with none; never live chat.
     * YouTube lists ~150 machine translations of its automatic captions and marks the original
     * track with an `-orig` suffix ('en-orig'); when such tracks exist, only they are offered.
     */
    fun subtitles(info: YtInfo): List<SubtitleTrack> {
        val manual = info.subtitles.filterKeys { it != "live_chat" }.map { (lang, subs) ->
            SubtitleTrack(lang, subs.firstNotNullOfOrNull { it.name } ?: lang, isAuto = false)
        }
        val have = manual.map { it.lang }.toSet()
        val autoAll = info.autoCaptions.filterKeys { it != "live_chat" }
        val autoKept = autoAll.filterKeys { it.endsWith("-orig") }.ifEmpty { autoAll }
        val auto = autoKept.filterKeys { it !in have && it.removeSuffix("-orig") !in have }.map { (lang, subs) ->
            SubtitleTrack(lang, subs.firstNotNullOfOrNull { it.name } ?: lang, isAuto = true)
        }
        return manual + auto
    }

    /**
     * The plan for [choice]. Throws StrawError E03 (DRM), E11 (live or upcoming) or E01 (nothing
     * Straw can download).
     */
    fun plan(info: YtInfo, choice: FormatChoice, subtitleLangs: List<String>, av1InMp4: Boolean): DownloadPlan {
        val formats = usable(info)
        val available = subtitles(info).map { it.lang }.toSet()
        val subs = subtitleLangs.filter { it in available }
        val base = when (choice.kind) {
            MediaKind.VIDEO -> {
                val candidates = videoCandidates(info, formats, av1InMp4)
                if (candidates.isEmpty()) throw StrawError(ErrorCode.E01, "No video format Straw can save")
                pickHeight(candidates, choice.maxHeight?.toInt()).plan
            }
            MediaKind.AUDIO -> {
                val format = choice.audioFormat ?: AudioFormat.M4A
                audioPlan(info, formats, format)
                    ?: throw StrawError(ErrorCode.E01, "No audio format Straw can save")
            }
        }
        return if (choice.kind == MediaKind.VIDEO) base.copy(subtitleLangs = subs) else base
    }

    // ------------------------------------------------------------------ usable formats

    /** Formats Straw can download without FFmpeg. Throws E03 / E11 / E01 per 8.1. */
    internal fun usable(info: YtInfo): List<YtFormat> {
        if (info.hasDrm == true) throw StrawError(ErrorCode.E03, "This video is DRM-protected")
        if (info.isLive == true || info.liveStatus == "is_live" || info.liveStatus == "is_upcoming") {
            throw StrawError(ErrorCode.E11, "Live streams can't be downloaded")
        }
        val all = info.formats
        if (all.isNotEmpty() && all.all { it.hasDrm == true }) {
            throw StrawError(ErrorCode.E03, "This video is DRM-protected")
        }
        val ok = all.filter { f ->
            f.hasDrm != true &&
                f.ext != "mhtml" &&
                (f.protocol == null || f.protocol in PROTOCOLS) &&
                !(f.vcodec == "none" && f.acodec == "none")
        }
        if (ok.isEmpty()) throw StrawError(ErrorCode.E01, "No downloadable format")
        return ok
    }

    private fun hasVideo(f: YtFormat) = f.vcodec != "none"
    private fun hasAudio(f: YtFormat) = f.acodec != "none"
    private fun isProgressive(f: YtFormat) = hasVideo(f) && hasAudio(f)
    private fun isVideoOnly(f: YtFormat) = hasVideo(f) && !hasAudio(f)
    private fun isHls(f: YtFormat) = f.protocol in HLS

    /** Audio-only formats Straw may use: no DRC variants, at most 2 channels. */
    private fun audioOnly(formats: List<YtFormat>) = formats.filter { f ->
        !hasVideo(f) && hasAudio(f) && !f.formatId.contains("drc") && (f.audioChannels ?: 2) <= 2
    }

    /** 0 H.264, 1 HEVC, 2 VP9, 3 AV1, null other (SDD 8.1). */
    internal fun codecRank(vcodec: String?): Int? {
        val v = vcodec?.lowercase() ?: return null
        return when {
            v.startsWith("avc1") || v.startsWith("h264") -> 0
            v.startsWith("hev1") || v.startsWith("hvc1") || v.startsWith("h265") || v.startsWith("hevc") -> 1
            v.startsWith("vp09") || v.startsWith("vp9") -> 2
            v.startsWith("av01") -> 3
            else -> null
        }
    }

    private fun codecLabel(rank: Int) = when (rank) {
        0 -> "H.264"
        1 -> "HEVC"
        2 -> "VP9"
        else -> "AV1"
    }

    private fun isAac(acodec: String?) = acodec?.lowercase()?.startsWith("mp4a") == true
    private fun isOpus(acodec: String?) = acodec?.lowercase() == "opus"
    private fun isVorbis(acodec: String?) = acodec?.lowercase() == "vorbis"
    private fun isMp3(acodec: String?) = acodec?.lowercase() == "mp3"

    /** filesize, else filesize_approx, else tbr × duration. */
    internal fun sizeOf(f: YtFormat, duration: Double?): Long? =
        f.filesize ?: f.filesizeApprox ?: if (f.tbr != null && duration != null) {
            (f.tbr * 1000 / 8 * duration).toLong()
        } else null

    private fun sumOrNull(a: Long?, b: Long?): Long? = if (a == null && b == null) null else (a ?: 0) + (b ?: 0)

    /** Original language first, then highest bitrate. */
    private val bestAudioOrder = compareByDescending<YtFormat> { it.languagePreference ?: -1 }
        .thenByDescending { it.abr ?: it.tbr ?: 0.0 }

    private fun best(formats: List<YtFormat>, pred: (YtFormat) -> Boolean) =
        formats.filter(pred).sortedWith(bestAudioOrder).firstOrNull()

    /** Best audio for MP4/M4A: AAC, else Opus (to be converted to AAC). */
    private fun audioForMp4(audio: List<YtFormat>) =
        best(audio) { isAac(it.acodec) } ?: best(audio) { isOpus(it.acodec) }

    /** Best audio for WebM: Opus, else Vorbis. */
    private fun audioForWebm(audio: List<YtFormat>) =
        best(audio) { isOpus(it.acodec) } ?: best(audio) { isVorbis(it.acodec) }

    /** Best audio for MP3: Opus (fastest to decode, S-09), else AAC, else any. */
    private fun audioForMp3(audio: List<YtFormat>) =
        best(audio) { isOpus(it.acodec) } ?: best(audio) { isAac(it.acodec) } ?: best(audio) { true }

    // ------------------------------------------------------------------ video

    private fun videoCandidates(info: YtInfo, formats: List<YtFormat>, av1InMp4: Boolean): List<VideoCandidate> {
        val duration = info.duration
        val audio = audioOnly(formats)

        // Direct file link (no site extractor): the one file as it is, with aria2c (SRS-DL-20).
        if (info.extractorKey == "Generic" && formats.size == 1 && isProgressive(formats[0]) && !isHls(formats[0])) {
            val f = formats[0]
            val rank = codecRank(f.vcodec)
            val size = sizeOf(f, duration)
            val height = f.height ?: 0
            val container = f.ext.uppercase()
            val label = listOfNotNull(
                if (height > 0) "${height}p" else null,
                rank?.let(::codecLabel),
                container,
            ).joinToString(" · ")
            return listOf(VideoCandidate(
                VideoOption(height.toLong(), size, rank?.let(::codecLabel) ?: "Original", container, false, rank == 3),
                DownloadPlan(
                    parts = listOf(PartSpec(PartRole.SINGLE, f.formatId, f.ext, size)),
                    processing = Processing.None,
                    outputExt = f.ext, outputMime = mimeForExt(f.ext), kind = MediaKind.VIDEO,
                    subtitleLangs = emptyList(), estimatedBytes = size, useAria2c = true, label = label,
                ),
            ))
        }

        val heights = formats.filter { hasVideo(it) && it.height != null && it.height in 1..MAX_HEIGHT }
            .mapNotNull { it.height }.distinct().sortedDescending()

        return heights.mapNotNull { h ->
            val atH = formats.filter { it.height == h }

            // 1. Progressive H.264 + AAC MP4: no processing (SRS-FMT-08); HLS gets a rewrap.
            atH.filter { isProgressive(it) && it.ext == "mp4" && codecRank(it.vcodec) == 0 && (it.acodec == null || isAac(it.acodec)) }
                .maxByOrNull { it.tbr ?: 0.0 }
                ?.let { f -> return@mapNotNull single(f, h, 0, Container.MP4, duration) }

            // 2–3. Best video-only by codec rank, then bitrate, paired with audio for its container.
            val videos = atH.filter { isVideoOnly(it) }
                .mapNotNull { f -> codecRank(f.vcodec)?.let { r -> f to r } }
                .filter { (_, r) -> r != 3 || av1InMp4 }
                .sortedWith(compareBy<Pair<YtFormat, Int>> { it.second }.thenByDescending { it.first.tbr ?: 0.0 })
            for ((v, rank) in videos) {
                val container = if (rank == 2) Container.WEBM else Container.MP4
                val a = (if (container == Container.WEBM) audioForWebm(audio) else audioForMp4(audio)) ?: continue
                val vSize = sizeOf(v, duration)
                val aSize = sizeOf(a, duration)
                val total = sumOrNull(vSize, aSize)
                return@mapNotNull VideoCandidate(
                    VideoOption(h.toLong(), total, codecLabel(rank), container.label, true, rank == 3),
                    DownloadPlan(
                        parts = listOf(
                            PartSpec(PartRole.VIDEO, v.formatId, v.ext, vSize),
                            PartSpec(PartRole.AUDIO, a.formatId, a.ext, aSize),
                        ),
                        processing = Processing.Merge(container, convertAudioToAac = container == Container.MP4 && !isAac(a.acodec)),
                        outputExt = container.ext, outputMime = container.mime, kind = MediaKind.VIDEO,
                        subtitleLangs = emptyList(), estimatedBytes = total, useAria2c = false,
                        label = "${h}p · ${codecLabel(rank)} · ${container.label}",
                    ),
                )
            }

            // HLS masters may declare RESOLUTION and an external audio group
            // without CODECS. Avoid treating the video rendition as muxed.
            if (info.extractorKey == "Generic") {
                for (v in atH.sortedByDescending { it.tbr ?: 0.0 }) {
                    if (!isHls(v) || v.ext != "mp4" || v.manifestUrl.isNullOrBlank() ||
                        v.vcodec != null || (v.acodec != null && v.acodec != "none")) continue
                    val a = best(audio) {
                        isHls(it) && it.manifestUrl == v.manifestUrl && it.url != v.url &&
                            it.ext in setOf("mp4", "m4a") && (it.acodec == null || isAac(it.acodec))
                    } ?: continue
                    val videoSize = sizeOf(v, duration)
                    val audioSize = sizeOf(a, duration)
                    val total = sumOrNull(videoSize, audioSize)
                    return@mapNotNull VideoCandidate(
                        VideoOption(h.toLong(), total, "HLS", "MP4", true, false),
                        DownloadPlan(
                            parts = listOf(
                                PartSpec(PartRole.VIDEO, v.formatId, v.ext, videoSize),
                                PartSpec(PartRole.AUDIO, a.formatId, a.ext, audioSize),
                            ),
                            processing = Processing.Merge(Container.MP4, convertAudioToAac = false),
                            outputExt = "mp4", outputMime = "video/mp4", kind = MediaKind.VIDEO,
                            subtitleLangs = emptyList(), estimatedBytes = total, useAria2c = false,
                            label = "${h}p · HLS · MP4",
                        ),
                    )
                }
            }

            // Fallback: any other progressive file at this height, saved as it is (D-05).
            atH.filter { isProgressive(it) && (!isHls(it) || (codecRank(it.vcodec) ?: 9) <= 1) }
                .maxByOrNull { it.tbr ?: 0.0 }
                ?.let { f ->
                    val rank = codecRank(f.vcodec)
                    val container = when {
                        isHls(f) -> Container.MP4
                        f.ext == "webm" -> Container.WEBM
                        f.ext == "mp4" -> Container.MP4
                        else -> null
                    }
                    single(f, h, rank, container, duration)
                }
        }
    }

    /** A plan that downloads one progressive file. */
    private fun single(f: YtFormat, h: Int, rank: Int?, container: Container?, duration: Double?): VideoCandidate {
        val size = sizeOf(f, duration)
        val rewrap = isHls(f)
        val ext = container?.ext ?: f.ext
        val containerLabel = container?.label ?: f.ext.uppercase()
        val codec = rank?.let(::codecLabel) ?: "Original"
        return VideoCandidate(
            VideoOption(h.toLong(), size, codec, containerLabel, rewrap, rank == 3),
            DownloadPlan(
                parts = listOf(PartSpec(PartRole.SINGLE, f.formatId, f.ext, size)),
                processing = if (rewrap) Processing.Rewrap else Processing.None,
                outputExt = ext, outputMime = container?.mime ?: mimeForExt(ext), kind = MediaKind.VIDEO,
                subtitleLangs = emptyList(), estimatedBytes = size, useAria2c = false,
                label = "${h}p · $codec · $containerLabel",
            ),
        )
    }

    /** maxHeight null → highest; else highest ≤ maxHeight; else lowest (SRS-FMT-06, PL-01). */
    private fun pickHeight(candidates: List<VideoCandidate>, maxHeight: Int?): VideoCandidate {
        if (maxHeight == null) return candidates.first()
        return candidates.firstOrNull { it.option.height <= maxHeight } ?: candidates.last()
    }

    // ------------------------------------------------------------------ audio

    private fun audioPlan(info: YtInfo, formats: List<YtFormat>, format: AudioFormat): DownloadPlan? {
        val duration = info.duration
        val audio = audioOnly(formats)
        val direct = info.extractorKey == "Generic"
        return when (format) {
            AudioFormat.M4A -> {
                val aac = best(audio) { isAac(it.acodec) }
                if (aac != null) {
                    val size = sizeOf(aac, duration)
                    val rewrap = isHls(aac)
                    return info.audioPlanOf(aac, PartRole.AUDIO, if (rewrap) Processing.Rewrap else Processing.None,
                        "m4a", "audio/mp4", size, direct, "M4A")
                }
                val opus = best(audio) { isOpus(it.acodec) } ?: return null
                info.audioPlanOf(opus, PartRole.AUDIO, Processing.ConvertAudio(AudioTarget.AAC_128),
                    AudioTarget.AAC_128.ext, AudioTarget.AAC_128.mime,
                    duration?.let { (it * AAC_BYTES_PER_SEC).toLong() }, direct, "M4A · AAC 128 kbps")
            }
            AudioFormat.MP3 -> {
                best(audio) { isMp3(it.acodec) }?.let { mp3 ->
                    return info.audioPlanOf(mp3, PartRole.AUDIO, Processing.None, "mp3", "audio/mpeg",
                        sizeOf(mp3, duration), direct, "MP3")
                }
                val estimate = duration?.let { (it * MP3_BYTES_PER_SEC).toLong() }
                val src = audioForMp3(audio)
                if (src != null) {
                    return info.audioPlanOf(src, PartRole.AUDIO, Processing.ConvertAudio(AudioTarget.MP3_192),
                        AudioTarget.MP3_192.ext, AudioTarget.MP3_192.mime, estimate, direct, "MP3 · 192 kbps")
                }
                // No audio-only stream: decode the audio track of the smallest progressive file.
                val prog = formats.filter { isProgressive(it) && !isHls(it) }.minByOrNull { it.tbr ?: Double.MAX_VALUE }
                    ?: return null
                info.audioPlanOf(prog, PartRole.SINGLE, Processing.ConvertAudio(AudioTarget.MP3_192),
                    AudioTarget.MP3_192.ext, AudioTarget.MP3_192.mime, estimate, direct, "MP3 · 192 kbps")
            }
        }
    }

    private fun YtInfo.audioPlanOf(
        f: YtFormat, role: PartRole, processing: Processing, ext: String, mime: String,
        estimate: Long?, aria2c: Boolean, label: String,
    ) = DownloadPlan(
        parts = listOf(PartSpec(role, f.formatId, f.ext, sizeOf(f, duration) ?: estimate)),
        processing = processing,
        outputExt = ext, outputMime = mime, kind = MediaKind.AUDIO,
        subtitleLangs = emptyList(), estimatedBytes = estimate, useAria2c = aria2c, label = label,
    )

    internal fun mimeForExt(ext: String): String = when (ext.lowercase()) {
        "mp4", "m4v" -> "video/mp4"
        "webm" -> "video/webm"
        "mkv" -> "video/x-matroska"
        "mov" -> "video/quicktime"
        "3gp" -> "video/3gpp"
        "flv" -> "video/x-flv"
        "m4a" -> "audio/mp4"
        "mp3" -> "audio/mpeg"
        "ogg", "oga" -> "audio/ogg"
        "opus" -> "audio/opus"
        else -> "application/octet-stream"
    }
}
