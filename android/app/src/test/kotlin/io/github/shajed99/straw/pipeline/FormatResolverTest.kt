package io.github.shajed99.straw.pipeline

import io.github.shajed99.straw.bridge.AudioFormat
import io.github.shajed99.straw.bridge.FormatChoice
import io.github.shajed99.straw.bridge.MediaKind
import io.github.shajed99.straw.errors.ErrorCode
import io.github.shajed99.straw.errors.StrawError
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/** SDD 8.1 rules (SRS-FMT-01…09, DL-20, INF-03, INF-04). */
class FormatResolverTest {
    private fun v(id: String, h: Int, codec: String, ext: String = "mp4", tbr: Double = h.toDouble(), size: Long? = null, protocol: String = "https") =
        YtFormat(formatId = id, ext = ext, vcodec = codec, acodec = "none", height = h, tbr = tbr, filesize = size, protocol = protocol)

    private fun a(id: String, codec: String, abr: Double, ext: String = if (codec == "opus") "webm" else "m4a", size: Long? = null, lang: Int? = null, channels: Int? = 2) =
        YtFormat(formatId = id, ext = ext, vcodec = "none", acodec = codec, abr = abr, tbr = abr, filesize = size, protocol = "https", languagePreference = lang, audioChannels = channels)

    private fun p(id: String, h: Int, vcodec: String = "avc1.64001F", acodec: String = "mp4a.40.2", ext: String = "mp4", protocol: String = "https", size: Long? = null) =
        YtFormat(formatId = id, ext = ext, vcodec = vcodec, acodec = acodec, height = h, tbr = h.toDouble(), protocol = protocol, filesize = size)

    private fun info(vararg f: YtFormat, duration: Double? = 100.0, extractor: String = "Youtube") =
        YtInfo(id = "x", title = "T", duration = duration, extractorKey = extractor, formats = f.toList())

    private val video = FormatChoice(MediaKind.VIDEO)

    @Test fun hlsWithoutCodecNamesPairsOnlySiblingAudio() {
        val master = "https://example.org/master.m3u8"
        val v = YtFormat("3139", "mp4", height = 1080, protocol = "m3u8_native",
            manifestUrl = master, url = "https://example.org/video.m3u8", tbr = 3139.174)
        val a = YtFormat("audio0-Audio_1", "mp4", vcodec = "none", protocol = "m3u8_native",
            manifestUrl = master, url = "https://example.org/audio.m3u8")
        val stream = info(a, v, duration = 3577.0, extractor = "Generic")
        assertEquals(1080L, FormatResolver.videoOptions(stream, false).single().height)
        val plan = FormatResolver.plan(stream, video, emptyList(), false)
        assertEquals(listOf("3139", "audio0-Audio_1"), plan.parts.map { it.formatId })
        assertEquals(Processing.Merge(Container.MP4, false), plan.processing)
        for (wrong in listOf(a.copy(manifestUrl = "https://other.org/other.m3u8"), a.copy(hasDrm = true))) {
            assertTrue(FormatResolver.videoOptions(stream.copy(formats = listOf(v, wrong)), false).isEmpty())
        }
    }
    private fun video(max: Int) = FormatChoice(MediaKind.VIDEO, maxHeight = max.toLong())
    private val m4a = FormatChoice(MediaKind.AUDIO, audioFormat = AudioFormat.M4A)
    private val mp3 = FormatChoice(MediaKind.AUDIO, audioFormat = AudioFormat.MP3)

    private fun expectError(code: ErrorCode, block: () -> Unit) {
        try { block(); fail("expected $code") } catch (e: StrawError) { assertEquals(code, e.code) }
    }

    private val youtubeLike = info(
        v("137", 1080, "avc1.640028", size = 100), v("248", 1080, "vp9", ext = "webm", size = 80),
        v("399", 1080, "av01.0.08M.08", size = 60),
        v("401", 2160, "av01.0.12M.08"), v("313", 2160, "vp9", ext = "webm"),
        v("136", 720, "avc1.4d401f"), p("22", 720),
        a("140", "mp4a.40.2", 129.0, size = 10), a("251", "opus", 140.0, size = 9), a("251-drc", "opus", 150.0),
    )

    @Test fun heightsHighestFirstWithCodecOrder() {
        val opts = FormatResolver.videoOptions(youtubeLike, av1InMp4 = true)
        assertEquals(listOf(2160L, 1080L, 720L), opts.map { it.height })
        assertEquals("VP9", opts[0].codecLabel)          // VP9 beats AV1 (SRS-FMT-09)
        assertEquals("WebM", opts[0].container)
        assertEquals("H.264", opts[1].codecLabel)
        assertEquals(110L, opts[1].estimatedBytes)       // video + AAC audio (SRS-FMT-01)
        assertFalse(opts[1].mayNotPlayOnOldPhones)
    }

    @Test fun progressiveH264AacNeedsNoProcessing() {
        val plan = FormatResolver.plan(youtubeLike, video(720), emptyList(), true)
        assertEquals(listOf("22"), plan.parts.map { it.formatId })
        assertEquals(PartRole.SINGLE, plan.parts[0].role)
        assertEquals(Processing.None, plan.processing)
        assertEquals("720p · H.264 · MP4", plan.label)
    }

    @Test fun mergeH264WithAac() {
        val plan = FormatResolver.plan(youtubeLike, video(1080), emptyList(), true)
        assertEquals(listOf("137", "140"), plan.parts.map { it.formatId })
        assertEquals(Processing.Merge(Container.MP4, convertAudioToAac = false), plan.processing)
        assertEquals("mp4", plan.outputExt)
        assertEquals(2.1, plan.spaceMultiplier, 0.0)
    }

    @Test fun vp9GoesToWebmWithOpusNotDrc() {
        val plan = FormatResolver.plan(youtubeLike, video, emptyList(), true)
        assertEquals(listOf("313", "251"), plan.parts.map { it.formatId })
        assertEquals(Processing.Merge(Container.WEBM, convertAudioToAac = false), plan.processing)
        assertEquals("video/webm", plan.outputMime)
    }

    @Test fun av1OnlyWhenNothingElseAndMuxerAccepts() {
        val onlyAv1 = info(v("399", 1080, "av01.0.08M.08"), a("140", "mp4a.40.2", 128.0))
        val opt = FormatResolver.videoOptions(onlyAv1, av1InMp4 = true).single()
        assertEquals("AV1", opt.codecLabel)
        assertTrue(opt.mayNotPlayOnOldPhones)
        assertTrue(FormatResolver.videoOptions(onlyAv1, av1InMp4 = false).isEmpty())
        expectError(ErrorCode.E01) { FormatResolver.plan(onlyAv1, video, emptyList(), false) }
    }

    @Test fun opusOnlyIsConvertedToAacInMp4() {
        val i = info(v("137", 1080, "avc1.640028"), a("251", "opus", 140.0))
        assertEquals(Processing.Merge(Container.MP4, convertAudioToAac = true), FormatResolver.plan(i, video, emptyList(), true).processing)
    }

    @Test fun vp9WithoutOpusIsSkipped() {
        val i = info(v("248", 1080, "vp9", ext = "webm"), v("137", 1080, "avc1.640028", tbr = 1.0), a("140", "mp4a.40.2", 128.0))
        // H.264 ranks first anyway; with only VP9 and AAC there is no usable pair.
        assertEquals("H.264", FormatResolver.videoOptions(i, true).single().codecLabel)
        val vp9Only = info(v("248", 1080, "vp9", ext = "webm"), a("140", "mp4a.40.2", 128.0))
        assertTrue(FormatResolver.videoOptions(vp9Only, true).isEmpty())
    }

    @Test fun heightChoiceFallsBackLowerThenLowest() {
        assertEquals(720L, FormatResolver.plan(youtubeLike, video(1000), emptyList(), true).label.substringBefore("p").toLong())
        assertEquals("720p · H.264 · MP4", FormatResolver.plan(youtubeLike, video(360), emptyList(), true).label)
    }

    @Test fun originalAudioLanguageWins() {
        val i = info(v("137", 1080, "avc1.640028"), a("140-dub", "mp4a.40.2", 160.0, lang = -1), a("140-orig", "mp4a.40.2", 128.0, lang = 10))
        assertEquals("140-orig", FormatResolver.plan(i, video, emptyList(), true).parts[1].formatId)
    }

    @Test fun surroundAudioIsSkipped() {
        val i = info(v("137", 1080, "avc1.640028"), a("380", "mp4a.40.5", 384.0, channels = 6), a("140", "mp4a.40.2", 128.0))
        assertEquals("140", FormatResolver.plan(i, video, emptyList(), true).parts[1].formatId)
    }

    @Test fun hlsProgressiveGetsRewrap() {
        val i = info(p("hls-720", 720, protocol = "m3u8_native"))
        val plan = FormatResolver.plan(i, video, emptyList(), true)
        assertEquals(Processing.Rewrap, plan.processing)
        assertTrue(FormatResolver.videoOptions(i, true).single().needsProcessing)
    }

    @Test fun unsupportedProtocolsAreDropped() {
        val i = info(p("dash", 720, protocol = "f4m"), p("ok", 480))
        assertEquals(listOf(480L), FormatResolver.videoOptions(i, true).map { it.height })
    }

    @Test fun directLinkUsesAria2c() {
        val i = info(YtFormat(formatId = "mp4", ext = "mp4", protocol = "https", filesize = 5_000), extractor = "Generic", duration = null)
        val plan = FormatResolver.plan(i, video, emptyList(), true)
        assertTrue(plan.useAria2c)
        assertEquals(Processing.None, plan.processing)
        assertEquals(5_000L, plan.estimatedBytes)
        assertEquals("MP4", plan.label)
        assertFalse(FormatResolver.plan(youtubeLike, video, emptyList(), true).useAria2c)
    }

    @Test fun m4aKeepsAacOrConvertsOpus() {
        val keep = FormatResolver.plan(youtubeLike, m4a, emptyList(), true)
        assertEquals("140", keep.parts.single().formatId)
        assertEquals(Processing.None, keep.processing)
        assertEquals("M4A", keep.label)
        val opusOnly = info(a("251", "opus", 140.0))
        val conv = FormatResolver.plan(opusOnly, m4a, emptyList(), true)
        assertEquals(Processing.ConvertAudio(AudioTarget.AAC_128), conv.processing)
        assertEquals("m4a", conv.outputExt)
        assertEquals("M4A · AAC 128 kbps", conv.label)
        assertEquals(1_600_000L, conv.estimatedBytes)
    }

    @Test fun mp3PrefersOpusSource() {
        val plan = FormatResolver.plan(youtubeLike, mp3, emptyList(), true)
        assertEquals("251", plan.parts.single().formatId)
        assertEquals(Processing.ConvertAudio(AudioTarget.MP3_192), plan.processing)
        assertEquals(2_400_000L, plan.estimatedBytes)
        assertEquals("MP3 · 192 kbps", plan.label)
        val opts = FormatResolver.audioOptions(youtubeLike)
        assertEquals(listOf(AudioFormat.M4A, AudioFormat.MP3), opts.map { it.format })
        assertEquals(listOf(false, true), opts.map { it.needsConversion })
    }

    @Test fun mp3FromProgressiveWhenNoAudioStream() {
        val i = info(p("hd", 720), p("sd", 360))
        val plan = FormatResolver.plan(i, mp3, emptyList(), true)
        assertEquals("sd", plan.parts.single().formatId)
        assertEquals(PartRole.SINGLE, plan.parts.single().role)
        val sound = FormatResolver.plan(i, m4a, emptyList(), true)
        assertEquals("sd", sound.parts.single().formatId)
        assertEquals(Processing.Rewrap, sound.processing)
        assertEquals(MediaKind.AUDIO, sound.kind)
    }

    @Test fun drmAndLiveAreRefused() {
        expectError(ErrorCode.E03) { FormatResolver.plan(info(p("x", 720)).copy(hasDrm = true), video, emptyList(), true) }
        expectError(ErrorCode.E03) { FormatResolver.plan(info(p("x", 720).copy(hasDrm = true)), video, emptyList(), true) }
        expectError(ErrorCode.E11) { FormatResolver.plan(info(p("x", 720)).copy(liveStatus = "is_live"), video, emptyList(), true) }
        expectError(ErrorCode.E11) { FormatResolver.plan(info(p("x", 720)).copy(liveStatus = "is_upcoming"), video, emptyList(), true) }
        expectError(ErrorCode.E01) { FormatResolver.plan(info(), video, emptyList(), true) }
    }

    @Test fun subtitlesManualFirstAutoForTheRestNoLiveChat() {
        val i = youtubeLike.copy(
            subtitles = mapOf("en" to listOf(YtSub("vtt", "English")), "live_chat" to listOf(YtSub("json"))),
            autoCaptions = mapOf("en" to listOf(YtSub("vtt", "English (auto)")), "bn" to listOf(YtSub("vtt", "Bangla"))),
        )
        val subs = FormatResolver.subtitles(i)
        assertEquals(listOf("en" to false, "bn" to true), subs.map { it.lang to it.isAuto })
        assertEquals("English", subs[0].name)
        val plan = FormatResolver.plan(i, video(1080), listOf("bn", "fr"), true)
        assertEquals(listOf("bn"), plan.subtitleLangs)
        assertTrue(FormatResolver.plan(i, mp3, listOf("bn"), true).subtitleLangs.isEmpty())
    }

    @Test fun youtubeAutoTranslationsAreHiddenBehindTheOriginal() {
        val i = youtubeLike.copy(autoCaptions = mapOf(
            "ab" to listOf(YtSub("vtt", "Abkhazian")),
            "en" to listOf(YtSub("vtt", "English")),
            "en-orig" to listOf(YtSub("vtt", "English (Original)")),
        ))
        assertEquals(listOf("en-orig"), FormatResolver.subtitles(i).map { it.lang })
        // A manual English track hides the automatic original.
        val withManual = i.copy(subtitles = mapOf("en" to listOf(YtSub("vtt", "English"))))
        assertEquals(listOf("en"), FormatResolver.subtitles(withManual).map { it.lang })
    }

    // ---------- shapes seen on real sites (format lists of December 2026)

    private fun hlsAudio(id: String, note: String? = null, codec: String? = null, manifest: String = "https://e.org/m.m3u8") =
        YtFormat(id, "mp4", vcodec = "none", acodec = codec, protocol = "m3u8_native", manifestUrl = manifest, formatNote = note)

    @Test fun videosWithoutASizeGetOneOriginalOption() {
        // Facebook, LinkedIn, BitChute: files without height or codecs; the later one is better.
        val i = info(YtFormat("sd", "mp4", protocol = "https"), YtFormat("hd", "mp4", protocol = "https"), extractor = "Facebook")
        val option = FormatResolver.videoOptions(i, true).single()
        assertEquals(0L, option.height)
        assertEquals("Original", option.codecLabel)
        val plan = FormatResolver.plan(i, video(1080), emptyList(), true)
        assertEquals("hd", plan.parts.single().formatId)
        assertEquals(Processing.None, plan.processing)
        assertEquals("Original · MP4", plan.label)
        // Kick: one HLS stream.
        val kick = info(YtFormat("0", "mp4", protocol = "m3u8_native"), extractor = "KickClip")
        assertEquals(Processing.Rewrap, FormatResolver.plan(kick, video, emptyList(), true).processing)
    }

    @Test fun hlsSoundWithoutACodecNameIsUsed() {
        // TED, Fox News, Nebula.
        val i = info(hlsAudio("high", "high"), hlsAudio("low", "low"), hlsAudio("medium", "medium"),
            YtFormat("whole", "mp4", protocol = "https", tbr = 1200.0),
            v("hls-1080", 1080, "avc1.640029", protocol = "m3u8_native"), extractor = "TedTalk")
        assertEquals(listOf(1080L), FormatResolver.videoOptions(i, true).map { it.height })
        val plan = FormatResolver.plan(i, video, emptyList(), true)
        assertEquals(listOf("hls-1080", "high"), plan.parts.map { it.formatId })
        assertTrue(FormatResolver.videoOptions(i, true).single().silent != true)
        assertEquals("high", FormatResolver.plan(i, m4a, emptyList(), true).parts.single().formatId)
    }

    @Test fun audioDescriptionIsNeverTheDefault() {
        val i = info(hlsAudio("fr", "1 Francais"), hlsAudio("ad", "audio description, 2 Audio Description"),
            v("v", 720, "avc1.64001f", protocol = "m3u8_native"))
        assertEquals("fr", FormatResolver.plan(i, video, emptyList(), true).parts[1].formatId)
    }

    @Test fun aacSpellingAndMp3SoundAreAccepted() {
        val niconico = info(hlsAudio("a", codec = "aac"), v("v", 360, "avc1.42c01e", protocol = "m3u8_native"))
        assertEquals(Processing.Merge(Container.MP4, false), FormatResolver.plan(niconico, video, emptyList(), true).processing)
        val coub = info(a("low", "mp3", 0.0, ext = "mp3"), a("high", "mp3", 0.0, ext = "mp3"),
            YtFormat("vid", "mp4", acodec = "none", protocol = "https"))
        val plan = FormatResolver.plan(coub, video, emptyList(), true)
        assertEquals(listOf("vid", "high"), plan.parts.map { it.formatId })
        assertEquals(Processing.Merge(Container.MP4, true), plan.processing)
    }

    @Test fun silentClipsAreOfferedAndLabelled() {
        val instagram = info(YtFormat("0", "mp4", acodec = "none", protocol = "https"), v("dash", 640, "avc1.42c01f"))
        assertTrue(FormatResolver.videoOptions(instagram, true).single().silent!!)
        val plan = FormatResolver.plan(instagram, video, emptyList(), true)
        assertEquals("dash", plan.parts.single().formatId)
        assertEquals("640p · H.264 · MP4 · No sound", plan.label)
        assertTrue(FormatResolver.audioOptions(instagram).isEmpty())
        // Sound exists but cannot be used here: a silent file would look like a mistake.
        val vp9Only = info(v("248", 1080, "vp9", ext = "webm"), a("140", "mp4a.40.2", 128.0))
        val none = FormatResolver.videoOptions(vp9Only, true)
        assertTrue(none.isEmpty())
        assertTrue(FormatResolver.videoUnavailable(vp9Only, none))
        assertFalse(FormatResolver.videoUnavailable(info(a("a", "mp3", 128.0, ext = "mp3")), emptyList()))
    }

    @Test fun hlsWithoutCodecNamesIsRewrapped() {
        // Huya, Loom.
        val i = info(YtFormat("1080", "mp4", height = 1080, protocol = "m3u8_native"))
        assertEquals(Processing.Rewrap, FormatResolver.plan(i, video, emptyList(), true).processing)
    }

    @Test fun plainFilesBeatHlsOfTheSameCodec() {
        val i = info(v("299", 1080, "avc1.64002a", tbr = 2988.0, size = 100), v("312", 1080, "avc1.64002a", tbr = 5515.0, protocol = "m3u8_native"),
            p("96", 1080, protocol = "m3u8_native"), a("140", "mp4a.40.2", 129.0))
        assertEquals(listOf("299", "140"), FormatResolver.plan(i, video, emptyList(), true).parts.map { it.formatId })
        // H.264 still comes first when only HLS has it (SRS-FMT-02).
        val h264Hls = info(v("vp9", 1080, "vp9", ext = "webm"), p("96", 1080, protocol = "m3u8_native"), a("251", "opus", 140.0))
        assertEquals("96", FormatResolver.plan(h264Hls, video, emptyList(), true).parts.single().formatId)
    }

    @Test fun uprightVideosAreNamedByTheirShorterSide() {
        val i = info(p("a", 1920).copy(width = 1080), p("b", 1280).copy(width = 720), p("c", 852).copy(width = 480))
        assertEquals(listOf(1080L, 720L, 480L), FormatResolver.videoOptions(i, true).map { it.height })
        assertEquals("a", FormatResolver.plan(i, video(1080), emptyList(), true).parts.single().formatId)
    }

    @Test fun picturesAndUnplayableFilesAreNotOffered() {
        val i = info(p("ogv", 304, vcodec = "theora", acodec = "vorbis", ext = "ogv"), p("mp4", 240),
            YtFormat("scrubber", "jpg", height = 180, protocol = "https"))
        assertEquals(listOf(240L), FormatResolver.videoOptions(i, true).map { it.height })
        expectError(ErrorCode.E01) { FormatResolver.plan(info(YtFormat("gif", "gif", acodec = "none", height = 300)), video, emptyList(), true) }
    }

    @Test fun audioSitesStayAudio() {
        // Kaltura: sound files plus their HLS copy without codecs. RTVE: an mp3 with an unknown video codec.
        val kaltura = info(a("mp3", "mp3", 128.0, ext = "mp3"), YtFormat("hls", "mp4", protocol = "m3u8_native"))
        assertTrue(FormatResolver.videoOptions(kaltura, true).isEmpty())
        assertFalse(FormatResolver.videoUnavailable(kaltura, emptyList()))
        val rtve = info(YtFormat("x", "mp3", acodec = "mp3", protocol = "https"))
        assertTrue(FormatResolver.videoOptions(rtve, true).isEmpty())
        assertEquals(Processing.None, FormatResolver.plan(rtve, mp3, emptyList(), true).processing)
        // StreetVoice: MP3 inside HLS is not an MP3 file yet.
        val street = info(hlsAudio("s", codec = "mp3"))
        assertEquals(Processing.ConvertAudio(AudioTarget.MP3_192), FormatResolver.plan(street, mp3, emptyList(), true).processing)
    }

    @Test fun soundOfHlsOnlyVideos() {
        val i = info(p("720", 720, protocol = "m3u8_native"), p("360", 360, protocol = "m3u8_native"), p("180", 180, protocol = "m3u8_native"))
        assertEquals(listOf(AudioFormat.M4A, AudioFormat.MP3), FormatResolver.audioOptions(i).map { it.format })
        assertEquals("360", FormatResolver.plan(i, mp3, emptyList(), true).parts.single().formatId)
    }

    @Test fun completeFilesWithoutCodecNamesBeatHlsPairs() {
        // X: plain MP4s without codecs, next to HLS H.264 and HLS sound.
        val x = info(hlsAudio("hls-audio"), v("hls-2300", 720, "avc1.64001F", protocol = "m3u8_native"),
            YtFormat("http-2176", "mp4", height = 720, tbr = 2176.0, protocol = "https"))
        val plan = FormatResolver.plan(x, video, emptyList(), true)
        assertEquals("http-2176", plan.parts.single().formatId)
        assertEquals(Processing.None, plan.processing)
        // NYTimes: a .mov master with three times the bitrate.
        val mp4 = YtFormat("mp4", "mp4", height = 1080, tbr = 3700.0, protocol = "https")
        assertEquals("mp4", FormatResolver.plan(info(mp4, mp4.copy(formatId = "mov", ext = "mov", tbr = 12000.0)), video, emptyList(), true).parts.single().formatId)
        // A named plain H.264 stream is still surer than an unnamed file.
        val named = info(v("137", 720, "avc1.64001F"), a("140", "mp4a.40.2", 128.0), YtFormat("full", "mp4", height = 720, protocol = "https"))
        assertEquals(listOf("137", "140"), FormatResolver.plan(named, video, emptyList(), true).parts.map { it.formatId })
    }

    @Test fun soundComesFromASmallFileWithAac() {
        fun source(vararg f: YtFormat, c: FormatChoice = m4a) = FormatResolver.plan(info(*f), c, emptyList(), true).let { it.parts.single().formatId to it.processing }
        // RaiPlay: 750 MB more for 522p is not worth it.
        assertEquals("288", source(p("288", 288, size = 601_000_000), p("522", 522, size = 1_353_000_000), c = mp3).first)
        assertEquals("360", source(p("180", 180, size = 20_000_000), p("360", 360, size = 60_000_000)).first)
        // NYTimes: an unnamed WebM next to an MP4 of the same size.
        val web = YtFormat("webm", "webm", height = 360, tbr = 900.0, protocol = "https")
        assertEquals("mp4" to Processing.Rewrap, source(web, web.copy(formatId = "mp4", ext = "mp4")))
        assertEquals("webm" to Processing.ConvertAudio(AudioTarget.AAC_128), source(web))
        // MedalTV: the full source without a size, next to a small stream.
        val src = YtFormat("source", "mp4", protocol = "https")
        assertEquals("hls", source(src, p("hls", 360, protocol = "m3u8_native")).first)
        // VideoPress: only the original names its size.
        assertEquals("std", source(src.copy(formatId = "std"), src.copy(formatId = "hd"), src.copy(height = 1080)).first)
    }

    @Test fun unplayableFilesAreTheLastResort() {
        val flv = p("flv", 480, ext = "flv")
        val i = info(flv, v("vp9", 720, "vp9", ext = "webm"), a("140", "mp4a.40.2", 128.0))
        assertEquals("FLV", FormatResolver.videoOptions(i, true).single().container)
    }

    @Test fun soundThatCannotBeUsedDoesNotMakeAClipSilent() {
        val i = info(v("v", 720, "avc1.64001F"), a("a", "mp4a.40.2", 128.0).copy(hasDrm = true))
        assertTrue(FormatResolver.videoOptions(i, true).isEmpty())
        assertTrue(FormatResolver.videoUnavailable(i, emptyList()))
    }

    @Test fun silentFilesKeepTheirOwnType() {
        val plan = FormatResolver.plan(info(v("m", 720, "avc1.64001F", ext = "mov")), video, emptyList(), true)
        assertEquals("mov" to "video/quicktime", plan.outputExt to plan.outputMime)
    }

    @Test fun playlistsNeverUseAria2c() {
        val i = info(p("h", 360, protocol = "m3u8_native"), extractor = "Generic")
        assertFalse(FormatResolver.plan(i, m4a, emptyList(), true).useAria2c)
    }

    @Test fun sizeFallsBackToBitrateTimesDuration() {
        assertEquals(1_250_000L, FormatResolver.sizeOf(YtFormat(formatId = "x", tbr = 100.0), 100.0))
        assertNull(FormatResolver.sizeOf(YtFormat(formatId = "x", tbr = 100.0), null))
        assertEquals(7L, FormatResolver.sizeOf(YtFormat(formatId = "x", filesizeApprox = 7, tbr = 100.0), 100.0))
    }

    /** 3sat: every plain file answers 403, the stream of the same quality works. */
    @Test fun aRefusedFileIsReplacedByTheSameQualityFromElsewhere() {
        val files = listOf(p("f270", 270), p("f360a", 360), p("f360b", 360)).map { it.copy(url = "https://files.example.org/${it.formatId}") }
        val streams = listOf(p("h270", 270, protocol = "m3u8_native"), p("h360", 360, protocol = "m3u8_native"))
            .map { it.copy(url = "https://Stream.example.org/${it.formatId}") }
        val i = info(*(files + streams).toTypedArray(), extractor = "3sat")
        fun other(c: FormatChoice, info: YtInfo = i, refused: Set<String>) = FormatResolver.alternative(info, c, emptyList(), true, refused)
        val first = FormatResolver.plan(i, video(360), emptyList(), true)
        val refused = first.parts.map { it.formatId }.toSet() // stands for every plain file on that server
        val second = other(video(360), refused = refused)!!
        assertEquals("h360", second.parts.single().formatId)
        assertEquals(Processing.Rewrap, second.processing)
        assertTrue(second.failOnMissingPieces)
        assertFalse(first.failOnMissingPieces)
        assertEquals("h360", other(FormatChoice(MediaKind.AUDIO, audioFormat = AudioFormat.MP3), refused = refused)!!.parts.single().formatId)
        // Nothing refused, everything refused, and only another quality left.
        assertNull(other(video(360), refused = emptySet()))
        assertNull(other(video(360), refused = refused + "h360"))
        assertNull(other(video(360), info(*(files + streams.first()).toTypedArray()), refused))
        // Another file type, or a copy without sound, is not the same thing.
        val webm = p("w360", 360, "vp9", "opus", "webm").copy(url = "https://other.example.org/w")
        assertNull(other(video(360), info(*(files + webm).toTypedArray()), refused))
        val silent = v("s360", 360, "avc1.64001F").copy(url = "https://other.example.org/s")
        assertNull(other(video(360), info(*(files + silent).toTypedArray()), refused))
        assertNull(other(video(360), refused = setOf("gone")))
    }

    @Test fun aRefusedFileIsNotReplacedByADubOrADescription() {
        fun at(host: String, f: YtFormat) = f.copy(url = "https://$host.example.org/${f.formatId}")
        val refused = setOf("f", "fa")
        fun other(vararg f: YtFormat) = FormatResolver.alternative(info(*f), video(360), emptyList(), true, refused)?.parts?.map { it.formatId }
        val file = at("a", p("f", 360).copy(languagePreference = 10))
        val dub = at("b", p("dub", 360, protocol = "m3u8_native").copy(languagePreference = -1))
        val described = at("b", p("ad", 360, protocol = "m3u8_native").copy(formatNote = "audio description"))
        val unnamed = at("b", p("same", 360, protocol = "m3u8_native").copy(tbr = 1.0))
        assertNull(other(file, dub, described))
        assertEquals(listOf("same"), other(file, dub, described, unnamed))
        // Separate sound: the picture elsewhere is not enough when only a dub goes with it.
        val picture = at("a", v("f", 360, "avc1.64001F")); val sound = at("a", a("fa", "mp4a.40.2", 128.0, lang = 10))
        val picture2 = at("b", v("v2", 360, "avc1.64001F"))
        assertNull(other(picture, sound, picture2, at("b", a("dub", "mp4a.40.2", 128.0, lang = -1))))
        assertEquals(listOf("v2", "a2"), other(picture, sound, picture2, at("b", a("a2", "mp4a.40.2", 64.0, lang = 10))))
    }
}
