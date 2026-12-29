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
        assertNull(FormatResolver.audioOptions(i).firstOrNull { it.format == AudioFormat.M4A })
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

    @Test fun sizeFallsBackToBitrateTimesDuration() {
        assertEquals(1_250_000L, FormatResolver.sizeOf(YtFormat(formatId = "x", tbr = 100.0), 100.0))
        assertNull(FormatResolver.sizeOf(YtFormat(formatId = "x", tbr = 100.0), null))
        assertEquals(7L, FormatResolver.sizeOf(YtFormat(formatId = "x", filesizeApprox = 7, tbr = 100.0), 100.0))
    }
}
