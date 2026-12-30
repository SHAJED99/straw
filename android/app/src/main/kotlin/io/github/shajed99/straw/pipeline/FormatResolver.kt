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
    private val IMAGES = setOf("jpg", "jpeg", "png", "webp", "gif", "avif", "bmp", "mhtml")
    private val AUDIO_FILES = setOf("mp3", "m4a", "aac", "ogg", "oga", "opus", "wav", "flac", "weba", "wma", "mka")
    /** Video files Android plays and can read. */
    private val PLAYABLE = setOf("mp4", "m4v", "mov", "webm", "mkv", "3gp")
    /** A .mov without codec names is often a huge editing copy, so it is not one of these. */
    private val MP4_FILES = setOf("mp4", "m4v")
    /** Files that cannot or never do hold AAC, for when the site does not name the codec. */
    private val NOT_AAC = setOf("webm", "weba", "opus", "ogg", "oga", "mp3", "flac", "wav", "wma")
    private const val NO_SOUND = "No sound"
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
        val (base, _) = pick(info, usable(info), choice, av1InMp4)
        return withSubtitles(base, info, subtitleLangs)
    }

    /**
     * The same quality, file type and sound from other places than the [refused] formats, or null.
     * Some sites block their plain files but not the stream of the same video.
     */
    fun alternative(
        info: YtInfo, choice: FormatChoice, subtitleLangs: List<String>, av1InMp4: Boolean, refused: Set<String>,
    ): DownloadPlan? {
        val all = usable(info)
        val places = info.formats.filter { it.formatId in refused }.map(::source).toSet()
        if (places.isEmpty()) return null
        val (wanted, option) = pick(info, all, choice, av1InMp4)
        // Not a dub or an audio description in place of the sound the best plan has.
        val sound = wanted.parts.last().let { part -> all.first { it.formatId == part.formatId } }
        val left = all.filterNot { source(it) in places }.filterNot { f ->
            hasAudio(f) && ((f.languagePreference ?: Int.MAX_VALUE) < (sound.languagePreference ?: Int.MIN_VALUE) ||
                isDescribed(f) && !isDescribed(sound))
        }
        if (left.isEmpty()) return null
        val (other, otherOption) = try { pick(info, left, choice, av1InMp4) } catch (e: StrawError) { return null }
        if (other.outputExt != wanted.outputExt || otherOption?.height != option?.height ||
            (otherOption?.silent == true) != (option?.silent == true)) return null
        return withSubtitles(other, info, subtitleLangs).copy(failOnMissingPieces = true)
    }

    private fun isDescribed(f: YtFormat) = f.formatNote.orEmpty().contains("descri", ignoreCase = true)

    /** Where a format comes from: the kind of link and its server. */
    private fun source(f: YtFormat): String {
        val host = f.url?.substringAfter("://", "")?.substringBefore('/')?.substringAfter('@')?.lowercase()
        return (if (isHls(f)) "hls" else if (f.protocol == "http_dash_segments") "dash" else "file") + " " + host.orEmpty()
    }

    private fun pick(info: YtInfo, formats: List<YtFormat>, choice: FormatChoice, av1InMp4: Boolean): Pair<DownloadPlan, VideoOption?> {
        if (choice.kind == MediaKind.VIDEO) {
            val candidates = videoCandidates(info, formats, av1InMp4)
            if (candidates.isEmpty()) throw StrawError(ErrorCode.E01, "No video format Straw can save")
            return pickHeight(candidates, choice.maxHeight?.toInt()).let { it.plan to it.option }
        }
        return (audioPlan(info, formats, choice.audioFormat ?: AudioFormat.M4A)
            ?: throw StrawError(ErrorCode.E01, "No audio format Straw can save")) to null
    }

    private fun withSubtitles(plan: DownloadPlan, info: YtInfo, langs: List<String>): DownloadPlan {
        if (plan.kind != MediaKind.VIDEO) return plan
        val available = subtitles(info).map { it.lang }.toSet()
        return plan.copy(subtitleLangs = langs.filter { it in available })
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
                f.ext.lowercase() !in IMAGES &&
                (f.protocol == null || f.protocol in PROTOCOLS) &&
                !(f.vcodec == "none" && f.acodec == "none")
        }
        if (ok.isEmpty()) throw StrawError(ErrorCode.E01, "No downloadable format")
        return ok
    }

    /** The site has video, but none Straw can save: the audio options are not the whole offer. */
    fun videoUnavailable(info: YtInfo, options: List<VideoOption>): Boolean =
        options.isEmpty() && withVideo(info.formats.filter { it.ext.lowercase() !in IMAGES }).isNotEmpty()

    /** Formats with a picture. A playlist without codecs next to plain sound files is their HLS copy. */
    private fun withVideo(formats: List<YtFormat>): List<YtFormat> {
        val soundSite = formats.any { !isHls(it) } && formats.none { !isHls(it) && hasVideo(it) }
        return formats.filter { f ->
            hasVideo(f) && !(soundSite && isHls(f) && f.height == null && f.vcodec == null && f.acodec == null)
        }
    }

    /** Sites often leave out the codecs, so a sound file's extension counts too. */
    private fun hasVideo(f: YtFormat) = f.vcodec != "none" && f.ext.lowercase() !in AUDIO_FILES
    private fun hasAudio(f: YtFormat) = f.acodec != "none"
    private fun isProgressive(f: YtFormat) = hasVideo(f) && hasAudio(f)
    private fun isVideoOnly(f: YtFormat) = hasVideo(f) && !hasAudio(f)
    private fun isHls(f: YtFormat) = f.protocol in HLS

    private fun isPlayable(f: YtFormat) = isHls(f) || f.ext.lowercase() in PLAYABLE

    /**
     * What people call a video's quality: its shorter side, so a 1080 × 1920 phone video is 1080p.
     * Null when the site does not say.
     */
    internal fun quality(f: YtFormat): Int? {
        val h = f.height?.takeIf { it > 0 } ?: return null
        val w = f.width?.takeIf { it > 0 } ?: return h
        return minOf(w, h)
    }

    /** Audio-only formats Straw may use: no DRC variants, at most 2 channels, no audio description. */
    private fun audioOnly(formats: List<YtFormat>): List<YtFormat> {
        val all = formats.filter { f ->
            !hasVideo(f) && hasAudio(f) && !f.formatId.contains("drc") && (f.audioChannels ?: 2) <= 2
        }
        return all.filterNot(::isDescribed).ifEmpty { all }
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

    private fun isAac(acodec: String?) = acodec?.lowercase()?.let { it.startsWith("mp4a") || it.startsWith("aac") } == true
    private fun isOpus(acodec: String?) = acodec?.lowercase() == "opus"
    private fun isVorbis(acodec: String?) = acodec?.lowercase() == "vorbis"
    private fun isMp3(acodec: String?) = acodec?.lowercase() == "mp3"

    /** filesize, else filesize_approx, else tbr × duration. */
    internal fun sizeOf(f: YtFormat, duration: Double?): Long? =
        f.filesize ?: f.filesizeApprox ?: if (f.tbr != null && duration != null) {
            (f.tbr * 1000 / 8 * duration).toLong()
        } else null

    private fun sumOrNull(a: Long?, b: Long?): Long? = if (a == null && b == null) null else (a ?: 0) + (b ?: 0)

    /** HLS tracks often have no bitrate, only 'high', 'medium' or 'low' at the end of the note. */
    private fun noteRank(f: YtFormat) = when (f.formatNote.orEmpty().lowercase().substringAfterLast(',').trim()) {
        "high" -> 3
        "medium" -> 1
        "low" -> 0
        else -> 2
    }

    /** Original language first, then a plain file before HLS, then highest bitrate. */
    private val bestAudioOrder = compareByDescending<YtFormat> { it.languagePreference ?: -1 }
        .thenBy { isHls(it) }
        .thenByDescending { it.abr ?: it.tbr ?: 0.0 }
        .thenByDescending { noteRank(it) }

    /** yt-dlp lists formats worst first, so the later one wins a tie. */
    private fun best(formats: List<YtFormat>, pred: (YtFormat) -> Boolean) =
        formats.filter(pred).reversed().sortedWith(bestAudioOrder).firstOrNull()

    /**
     * Best audio for MP4/M4A: AAC, else Opus (to be converted), else a track whose codec the site
     * does not name (from the video's own playlist if possible), else any other (converted).
     */
    private fun audioForMp4(audio: List<YtFormat>, video: YtFormat? = null) =
        best(audio) { isAac(it.acodec) }
            ?: best(audio) { isOpus(it.acodec) }
            ?: best(audio) { it.acodec == null && video?.manifestUrl != null && it.manifestUrl == video.manifestUrl }
            ?: best(audio) { it.acodec == null }
            ?: best(audio) { true }

    /** Best audio for WebM: Opus, else Vorbis. */
    private fun audioForWebm(audio: List<YtFormat>) =
        best(audio) { isOpus(it.acodec) } ?: best(audio) { isVorbis(it.acodec) }

    /** Known not to be AAC. An unnamed codec is settled by Processor, which reads the real track. */
    private fun mustConvert(a: YtFormat) =
        if (a.acodec == null) a.ext.lowercase() in NOT_AAC else !isAac(a.acodec)

    /** One file on a plain link, not a playlist or a set of fragments: aria2c may fetch it (SRS-DL-20). */
    private fun isDirectFile(info: YtInfo, formats: List<YtFormat>) =
        info.extractorKey == "Generic" && formats.size == 1 && !isHls(formats[0]) && formats[0].protocol != "http_dash_segments"

    /** Best audio for MP3: Opus (fastest to decode, S-09), else AAC, else any. */
    private fun audioForMp3(audio: List<YtFormat>) =
        best(audio) { isOpus(it.acodec) } ?: best(audio) { isAac(it.acodec) } ?: best(audio) { true }

    // ------------------------------------------------------------------ video

    private fun videoCandidates(info: YtInfo, formats: List<YtFormat>, av1InMp4: Boolean): List<VideoCandidate> {
        val duration = info.duration
        val audio = audioOnly(formats)

        // Direct file link (no site extractor): the one file as it is, with aria2c (SRS-DL-20).
        if (isDirectFile(info, formats) && isProgressive(formats[0])) {
            val f = formats[0]
            val rank = codecRank(f.vcodec)
            val size = sizeOf(f, duration)
            val height = quality(f) ?: 0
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

        val context = Context(audio, duration, av1InMp4,
            // Asks the full list: sound Straw cannot use (DRM, protocol) is still sound.
            silentSite = info.formats.none { hasAudio(it) && it.ext.lowercase() !in IMAGES },
            hlsAudio = info.formats.any { isHls(it) && !hasVideo(it) })

        val video = withVideo(formats)
        // Files most phones cannot play (.ogv, .avi, .flv) only when nothing else can be saved.
        return candidates(video.filter(::isPlayable), context).ifEmpty { candidates(video, context) }
    }

    private fun candidates(video: List<YtFormat>, context: Context): List<VideoCandidate> {
        val known = video.filter { (quality(it) ?: 0) in 1..MAX_HEIGHT }.groupBy { quality(it)!! }
            .toSortedMap(compareByDescending { it })
            .mapNotNull { (q, formatsAtQ) -> candidate(formatsAtQ, q, context) }
        if (known.isNotEmpty()) return known

        // The site names no size at all (Facebook, LinkedIn, Kick): one option, the best file.
        return listOfNotNull(candidate(video.filter { quality(it) == null }, 0, context))
    }

    /** What the choice at one quality depends on besides the formats of that quality. */
    private class Context(
        val audio: List<YtFormat>, val duration: Double?, val av1InMp4: Boolean,
        /** No format of the video has sound. */
        val silentSite: Boolean,
        /** The site has HLS sound tracks, usable or not, so an HLS video may be silent by itself. */
        val hlsAudio: Boolean,
    )

    /**
     * The best way to save one quality ([q] 0 = unknown). Codec rank decides first (SRS-FMT-02), then
     * plain files before HLS (HLS bitrates are peaks, so its sizes are too high), then named codecs,
     * then one file before two streams (SRS-FMT-08), then bitrate; the later format wins a tie.
     */
    private fun candidate(formats: List<YtFormat>, q: Int, c: Context): VideoCandidate? {
        val ways = formats.reversed().mapNotNull { f ->
            val rank = codecRank(f.vcodec)
            when {
                isProgressive(f) && rank == 0 && f.ext == "mp4" && (f.acodec == null || isAac(f.acodec)) ->
                    Way(f, rank) { single(f, q, rank, Container.MP4, c.duration) }
                // X, Vimeo: complete MP4s without codec names. Such files are H.264 in practice.
                isProgressive(f) && f.vcodec == null && !isHls(f) && f.ext.lowercase() in MP4_FILES &&
                    (f.acodec == null || isAac(f.acodec)) ->
                    Way(f, 0) { single(f, q, null, containerOf(f), c.duration) }
                !isVideoOnly(f) || rank == 3 && !c.av1InMp4 -> null
                rank != null -> Way(f, rank) { pair(f, q, rank, c) }
                // A codec the site does not name may still be fine; Processor finds out.
                f.vcodec == null && isPlayable(f) && !(isHls(f) && c.hlsAudio) -> Way(f, UNKNOWN_RANK) { pair(f, q, null, c) }
                else -> null
            }
        }.sortedWith(compareBy<Way> { it.rank }.thenBy { isHls(it.format) }
            .thenBy { it.format.vcodec == null }.thenBy { isVideoOnly(it.format) }
            .thenByDescending { it.format.tbr ?: 0.0 })
        ways.firstNotNullOfOrNull { it.plan() }?.let { return it }

        val byBitrate = formats.reversed().sortedByDescending { it.tbr ?: 0.0 }
        // HLS masters may declare a separate audio group without naming codecs. The video is then
        // paired with the audio of the same master, never treated as complete or paired by guess.
        for (v in byBitrate) {
            if (!isHls(v) || v.ext != "mp4" || v.manifestUrl.isNullOrBlank() ||
                v.vcodec != null || (v.acodec != null && v.acodec != "none")) continue
            val a = best(c.audio) {
                isHls(it) && it.manifestUrl == v.manifestUrl && it.url != v.url &&
                    it.ext in setOf("mp4", "m4a") && (it.acodec == null || isAac(it.acodec))
            } ?: continue
            return merged(v, a, q, "HLS", Container.MP4, null, c.duration)
        }

        // Any other complete file, saved as it is (D-05). HLS must be H.264, HEVC or unnamed.
        byBitrate.sortedBy { isHls(it) }.firstOrNull { f ->
            isProgressive(f) && (!isHls(f) ||
                if (f.vcodec == null) f.acodec != null || !c.hlsAudio else (codecRank(f.vcodec) ?: 9) <= 1)
        }?.let { f -> return single(f, q, codecRank(f.vcodec), containerOf(f), c.duration) }

        // Really silent clips. Never offered when sound exists somewhere but could not be used.
        if (!c.silentSite) return null
        return ways.firstOrNull { !isHls(it.format) || it.rank <= 1 || it.rank == UNKNOWN_RANK }
            ?.let { w -> single(w.format, q, w.rank.takeIf { it != UNKNOWN_RANK },
                containerOf(w.format), c.duration, silent = true) }
    }

    /** What a file that is not merged is saved as; null keeps its own extension. */
    private fun containerOf(f: YtFormat) = when {
        isHls(f) || f.ext == "mp4" -> Container.MP4
        f.ext == "webm" -> Container.WEBM
        else -> null
    }

    private const val UNKNOWN_RANK = 4
    private const val UNKNOWN_MIME = "application/octet-stream"
    private class Way(val format: YtFormat, val rank: Int, val plan: () -> VideoCandidate?)

    /** [v] with the best audio for its container, or null when there is none. */
    private fun pair(v: YtFormat, q: Int, rank: Int?, c: Context): VideoCandidate? {
        val container = if (rank == 2 || rank == null && v.ext == "webm") Container.WEBM else Container.MP4
        val a = (if (container == Container.WEBM) audioForWebm(c.audio) else audioForMp4(c.audio, v)) ?: return null
        return merged(v, a, q, rank?.let(::codecLabel) ?: "Original", container, rank, c.duration)
    }

    private fun merged(
        v: YtFormat, a: YtFormat, q: Int, codec: String, container: Container, rank: Int?, duration: Double?,
    ): VideoCandidate {
        val vSize = sizeOf(v, duration)
        val aSize = sizeOf(a, duration)
        val total = sumOrNull(vSize, aSize)
        return VideoCandidate(
            VideoOption(q.toLong(), total, codec, container.label, true, rank == 3),
            DownloadPlan(
                parts = listOf(
                    PartSpec(PartRole.VIDEO, v.formatId, v.ext, vSize),
                    PartSpec(PartRole.AUDIO, a.formatId, a.ext, aSize),
                ),
                processing = Processing.Merge(container, convertAudioToAac = container == Container.MP4 && mustConvert(a)),
                outputExt = container.ext, outputMime = container.mime, kind = MediaKind.VIDEO,
                subtitleLangs = emptyList(), estimatedBytes = total, useAria2c = false,
                label = videoLabel(q, codec, container.label),
            ),
        )
    }

    private fun videoLabel(q: Int, vararg rest: String) =
        (listOfNotNull(if (q > 0) "${q}p" else null) + rest).joinToString(" · ")

    /** A plan that downloads one complete file, or one without sound ([silent]). */
    private fun single(
        f: YtFormat, q: Int, rank: Int?, container: Container?, duration: Double?, silent: Boolean = false,
    ): VideoCandidate {
        val size = sizeOf(f, duration)
        val rewrap = isHls(f)
        val ext = container?.ext ?: f.ext
        val containerLabel = container?.label ?: f.ext.uppercase()
        val codec = rank?.let(::codecLabel) ?: "Original"
        val label = if (silent) videoLabel(q, codec, containerLabel, NO_SOUND) else videoLabel(q, codec, containerLabel)
        return VideoCandidate(
            VideoOption(q.toLong(), size, codec, containerLabel, rewrap, rank == 3, silent),
            DownloadPlan(
                parts = listOf(PartSpec(PartRole.SINGLE, f.formatId, f.ext, size)),
                processing = if (rewrap) Processing.Rewrap else Processing.None,
                outputExt = ext, outputMime = container?.mime ?: mimeForExt(ext), kind = MediaKind.VIDEO,
                subtitleLangs = emptyList(), estimatedBytes = size, useAria2c = false,
                label = label,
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
        val direct = isDirectFile(info, formats)
        val aacEstimate = duration?.let { (it * AAC_BYTES_PER_SEC).toLong() }
        val m4a = AudioTarget.AAC_128
        val converted = "M4A · AAC 128 kbps"
        return when (format) {
            AudioFormat.M4A -> {
                best(audio) { isAac(it.acodec) }?.let { aac ->
                    return info.audioPlanOf(aac, PartRole.AUDIO, if (isHls(aac)) Processing.Rewrap else Processing.None,
                        m4a.ext, m4a.mime, sizeOf(aac, duration), direct, "M4A")
                }
                best(audio) { isOpus(it.acodec) }?.let { opus ->
                    return info.audioPlanOf(opus, PartRole.AUDIO, Processing.ConvertAudio(m4a),
                        m4a.ext, m4a.mime, aacEstimate, direct, converted)
                }
                // Rewrap copies AAC and converts anything else, so an unnamed codec is safe with it.
                best(audio) { !mustConvert(it) }?.let { track ->
                    return info.audioPlanOf(track, PartRole.AUDIO, Processing.Rewrap,
                        m4a.ext, m4a.mime, sizeOf(track, duration) ?: aacEstimate, direct, "M4A")
                }
                best(audio) { true }?.let { other ->
                    return info.audioPlanOf(other, PartRole.AUDIO, Processing.ConvertAudio(m4a),
                        m4a.ext, m4a.mime, aacEstimate, direct, converted)
                }
                val file = combinedForAudio(info, formats, preferAac = true) ?: return null
                val copy = !mustConvert(file)
                info.audioPlanOf(file, PartRole.SINGLE, if (copy) Processing.Rewrap else Processing.ConvertAudio(m4a),
                    m4a.ext, m4a.mime, aacEstimate, direct, if (copy) "M4A" else converted)
            }
            AudioFormat.MP3 -> {
                // MP3 over HLS arrives inside MPEG-TS, so it is not an MP3 file yet.
                best(audio) { isMp3(it.acodec) && !isHls(it) }?.let { mp3 ->
                    return info.audioPlanOf(mp3, PartRole.AUDIO, Processing.None, "mp3", "audio/mpeg",
                        sizeOf(mp3, duration), direct, "MP3")
                }
                val estimate = duration?.let { (it * MP3_BYTES_PER_SEC).toLong() }
                val track = audioForMp3(audio)
                // No audio-only stream: decode the audio track of a small complete file.
                val src = track ?: combinedForAudio(info, formats, preferAac = false) ?: return null
                info.audioPlanOf(src, if (track != null) PartRole.AUDIO else PartRole.SINGLE,
                    Processing.ConvertAudio(AudioTarget.MP3_192),
                    AudioTarget.MP3_192.ext, AudioTarget.MP3_192.mime, estimate, direct, "MP3 · 192 kbps")
            }
        }
    }

    /**
     * The file to take the sound from when the site has no audio-only stream. [preferAac]: files
     * whose sound can be copied come first (SRS-FMT-07). Plain files before HLS, except that a small
     * stream with AAC beats a plain file that may be huge.
     */
    private fun combinedForAudio(info: YtInfo, formats: List<YtFormat>, preferAac: Boolean): YtFormat? {
        val hlsAudio = info.formats.any { isHls(it) && !hasVideo(it) }
        val files = formats.filter {
            isProgressive(it) && isPlayable(it) && !(isHls(it) && it.acodec == null && hlsAudio)
        }.let { all -> if (preferAac) all.filterNot(::mustConvert).ifEmpty { all } else all }
        val (hls, plain) = files.partition(::isHls)
        val stream = smallForAudio(hls, info.duration)
        val file = smallForAudio(plain, info.duration) ?: return stream
        val maybeHuge = sizeOf(file, info.duration) == null && (quality(file) ?: Int.MAX_VALUE) > SMALL_QUALITY
        return if (maybeHuge && stream != null && isAac(stream.acodec) && (quality(stream) ?: Int.MAX_VALUE) <= SMALL_QUALITY) {
            stream
        } else file
    }

    /**
     * The lowest quality from 360p up, because smaller ones often have poor sound, unless that costs
     * much more data than the best one below it. Files of unknown quality are listed smallest first.
     */
    private fun smallForAudio(files: List<YtFormat>, duration: Double?): YtFormat? {
        val (good, low) = files.filter { quality(it) != null }.partition { quality(it)!! >= 360 }
        val up = good.minWithOrNull(compareBy<YtFormat> { quality(it) }.thenBy { it.tbr ?: Double.MAX_VALUE })
        val down = low.reversed().maxByOrNull { quality(it)!! } ?: files.firstOrNull { quality(it) == null }
        if (up == null || down == null) return up ?: down
        val upSize = sizeOf(up, duration)
        val downSize = sizeOf(down, duration)
        val worthIt = if (upSize != null && downSize != null) upSize - downSize <= EXTRA_FOR_SOUND
            else quality(up)!! <= SMALL_QUALITY
        return if (worthIt) up else down
    }

    private const val SMALL_QUALITY = 540
    private const val EXTRA_FOR_SOUND = 100_000_000L

    private fun YtInfo.audioPlanOf(
        f: YtFormat, role: PartRole, processing: Processing, ext: String, mime: String,
        estimate: Long?, aria2c: Boolean, label: String,
    ) = DownloadPlan(
        parts = listOf(PartSpec(role, f.formatId, f.ext, sizeOf(f, duration) ?: estimate.takeIf { role == PartRole.AUDIO })),
        processing = processing,
        outputExt = ext, outputMime = mime, kind = MediaKind.AUDIO,
        subtitleLangs = emptyList(), estimatedBytes = estimate, useAria2c = aria2c, label = label,
    )

    internal fun isMediaFile(ext: String) = ext.lowercase() in AUDIO_FILES || mimeForExt(ext) != UNKNOWN_MIME

    internal fun mimeForExt(ext: String): String = when (ext.lowercase()) {
        "mp4", "m4v" -> "video/mp4"
        "webm" -> "video/webm"
        "mkv" -> "video/x-matroska"
        "mov" -> "video/quicktime"
        "3gp" -> "video/3gpp"
        "flv" -> "video/x-flv"
        "ogv" -> "video/ogg"
        "avi" -> "video/x-msvideo"
        "wmv" -> "video/x-ms-wmv"
        "mpg", "mpeg" -> "video/mpeg"
        "ts" -> "video/mp2t"
        "m4a" -> "audio/mp4"
        "mp3" -> "audio/mpeg"
        "ogg", "oga" -> "audio/ogg"
        "opus" -> "audio/opus"
        else -> UNKNOWN_MIME
    }
}
