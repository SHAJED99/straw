package io.github.shajed99.straw.pipeline

import android.media.MediaExtractor
import android.media.MediaFormat
import io.github.shajed99.straw.media.AudioTranscoder
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.shajed99.straw.bridge.AudioFormat
import io.github.shajed99.straw.bridge.FormatChoice
import io.github.shajed99.straw.bridge.MediaKind
import io.github.shajed99.straw.bridge.TaskStage
import io.github.shajed99.straw.errors.ErrorCode
import io.github.shajed99.straw.errors.StrawError
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.sin

/**
 * SDD 8.7 audio rows on the phone's own codecs: ConvertAudio to MP3 and AAC, Rewrap of an
 * audio-only file, reuse of a finished output, cancel, and a broken part (E10). The source is
 * a WAV written here, so no fixture files are needed. Video merges are checked with real
 * downloads (PROGRESS.md).
 */
@RunWith(AndroidJUnit4::class)
class ProcessorTest {
    private lateinit var dir: File
    private val processor = Processor()

    @Before fun setUp() {
        dir = File(ApplicationProvider.getApplicationContext<android.content.Context>().cacheDir, "processor-test")
        dir.deleteRecursively()
        dir.mkdirs()
    }

    @After fun tearDown() {
        dir.deleteRecursively()
    }

    @Test fun convertsToMp3AndDeletesThePart() = runBlocking {
        val wav = wav(File(dir, "a.wav"), seconds = 3)
        val stages = mutableListOf<TaskStage>()
        var last = 0.0
        val out = processor.process(
            plan(Processing.ConvertAudio(AudioTarget.MP3_192), "mp3"), parts(PartRole.AUDIO to wav), dir,
            onStage = { stages += it }, onPercent = { last = it },
        )
        assertEquals("out.mp3", out.name)
        assertEquals(listOf(TaskStage.CONVERTING), stages)
        assertEquals(100.0, last, 0.0)
        assertFalse(wav.exists())
        assertDuration(out, "audio/mpeg", 3.0)
        // 192 kbps CBR: about 72 KB for 3 s.
        assertTrue(out.length() in 60_000L..90_000L)
    }

    /** Sites with only combined files: the MP3 comes from the video file's audio track. */
    @Test fun convertsACombinedFileToMp3() = runBlocking {
        val src = fixture("test-hls.ts", "s.mp4")
        val out = processor.process(plan(Processing.ConvertAudio(AudioTarget.MP3_192), "mp3"), parts(PartRole.SINGLE to src), dir)
        assertDuration(out, "audio/mpeg", 2.0)
        assertFalse(src.exists())
    }

    @Test fun convertsToAacInM4a() = runBlocking {
        val wav = wav(File(dir, "a.wav"), seconds = 3)
        val out = processor.process(plan(Processing.ConvertAudio(AudioTarget.AAC_128), "m4a"), parts(PartRole.AUDIO to wav), dir)
        assertEquals("out.m4a", out.name)
        assertDuration(out, MediaFormat.MIMETYPE_AUDIO_AAC, 3.0)
    }

    @Test fun rewrapsAudioOnlyAndReusesTheOutput() = runBlocking {
        val wav = wav(File(dir, "a.wav"), seconds = 2)
        val m4a = processor.process(plan(Processing.ConvertAudio(AudioTarget.AAC_128), "m4a"), parts(PartRole.AUDIO to wav), dir)
        val single = File(dir, "s.m4a").also { m4a.renameTo(it) }

        val out = processor.process(plan(Processing.Rewrap, "m4a"), parts(PartRole.SINGLE to single), dir)
        assertDuration(out, MediaFormat.MIMETYPE_AUDIO_AAC, 2.0)
        assertFalse(single.exists())

        // A second run (Retry) finds out.m4a and does nothing.
        val stamp = out.lastModified()
        val again = processor.process(plan(Processing.Rewrap, "m4a"), parts(), dir, onStage = { fail("no stage expected") })
        assertEquals(out, again)
        assertEquals(stamp, again.lastModified())
    }

    @Test fun cancelStopsAndDeletesTheOutput() = runBlocking {
        val wav = wav(File(dir, "a.wav"), seconds = 120)
        val job = launch(Dispatchers.Default, start = CoroutineStart.UNDISPATCHED) {
            processor.process(plan(Processing.ConvertAudio(AudioTarget.MP3_192), "mp3"), parts(PartRole.AUDIO to wav), dir)
        }
        delay(500)
        val started = System.nanoTime()
        job.cancel()
        job.join()
        assertTrue("stopped within 2 s", System.nanoTime() - started < 2_000_000_000L)
        assertFalse(File(dir, "out.mp3").exists())
        assertFalse(File(dir, "out.mp3.part").exists())
        assertTrue("the part stays for the next run", wav.exists())
    }

    @Test fun brokenPartIsE10AndKeepsThePart() = runBlocking {
        val junk = File(dir, "a.webm").apply { writeBytes(ByteArray(4096) { it.toByte() }) }
        try {
            processor.process(plan(Processing.ConvertAudio(AudioTarget.MP3_192), "mp3"), parts(PartRole.AUDIO to junk), dir)
            fail("expected E10")
        } catch (e: StrawError) {
            assertEquals(ErrorCode.E10, e.code)
        }
        assertTrue(junk.exists())
        assertFalse(File(dir, "out.mp3.part").exists())
    }

    private fun fixture(asset: String, name: String): File = File(dir, name).also { file ->
        androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().context.assets.open(asset).use { src ->
            file.outputStream().use { src.copyTo(it) }
        }
    }

    private fun assertVideoAndAudio(out: File) {
        val ex = MediaExtractor()
        try {
            ex.setDataSource(out.absolutePath)
            val formats = (0 until ex.trackCount).map { ex.getTrackFormat(it) }
            assertEquals(setOf("video/avc", "audio/mp4a-latm"), formats.map { it.getString(MediaFormat.KEY_MIME) }.toSet())
            for (format in formats) assertEquals(2.0, format.getLong(MediaFormat.KEY_DURATION) / 1e6, 0.2)
        } finally { ex.release() }
    }

    @Test fun rewrapsMpegTransportStream() = runBlocking {
        val src = fixture("test-hls.ts", "s.ts")
        assertVideoAndAudio(processor.process(plan(Processing.Rewrap, "mp4").copy(kind = MediaKind.VIDEO),
            parts(PartRole.SINGLE to src), dir))
    }

    /** TED: an intro clip in front, after which picture and sound start again at zero. */
    @Test fun joinedClipsBecomeOneTimeline() = runBlocking {
        val clip = fixture("test-hls.ts", "one.ts").readBytes()
        val src = File(dir, "s.ts").apply { writeBytes(clip + clip) }
        val out = processor.process(plan(Processing.Rewrap, "mp4").copy(kind = MediaKind.VIDEO), parts(PartRole.SINGLE to src), dir)
        val ex = MediaExtractor()
        try {
            ex.setDataSource(out.absolutePath)
            assertEquals(2, ex.trackCount)
            for (i in 0 until 2) assertEquals(4.0, ex.getTrackFormat(i).getLong(MediaFormat.KEY_DURATION) / 1e6, 0.3)
        } finally { ex.release() }
    }

    /** Each piece numbers its packets from the start; nothing may get lost where two pieces meet. */
    @Test fun joinedPiecesLoseNoPictureOrSound() = runBlocking<Unit> {
        val clip = fixture("test-hls-packed.ts", "one.ts")
        fun samples(file: File) = MediaExtractor().run {
            try {
                setDataSource(file.absolutePath)
                (0 until trackCount).associate { track ->
                    val mime = getTrackFormat(track).getString(MediaFormat.KEY_MIME)!!
                    selectTrack(track)
                    seekTo(0, MediaExtractor.SEEK_TO_PREVIOUS_SYNC)
                    val times = mutableListOf<Long>()
                    while (sampleTime >= 0) { times += sampleTime; advance() }
                    unselectTrack(track)
                    mime to times.toList()
                }
            } finally { release() }
        }
        suspend fun saved(bytes: ByteArray): Map<String, List<Long>> {
            val src = File(dir, "s.ts").apply { writeBytes(bytes) }
            File(dir, "out.mp4").delete()
            return samples(processor.process(plan(Processing.Rewrap, "mp4").copy(kind = MediaKind.VIDEO), parts(PartRole.SINGLE to src), dir))
        }
        val one = saved(clip.readBytes())
        val three = saved(clip.readBytes() + clip.readBytes() + clip.readBytes())
        val video = MediaFormat.MIMETYPE_VIDEO_AVC
        val audio = MediaFormat.MIMETYPE_AUDIO_AAC
        // Android keeps the very last picture of a file to itself; at a join nothing may be missing.
        assertEquals(
            listOf(30 - 1, 95, 3 * 30 - 1, 3 * 95),
            listOf(one.getValue(video).size, one.getValue(audio).size, three.getValue(video).size, three.getValue(audio).size),
        )
        // One frame per sample: the sound never pauses longer than a frame, also at a join.
        one.getValue(audio).zipWithNext { a, b -> assertTrue("$a to $b", b - a in 1..30_000) }
    }

    /** Streamed AAC comes in blocks of many frames; the conversion must decode all of them. */
    @Test fun convertsJoinedPiecesWithoutLosingSound() = runBlocking<Unit> {
        val clip = fixture("test-hls-packed.ts", "one.ts").readBytes()
        for ((target, name, mime) in listOf(
            Triple(AudioTarget.MP3_192, "mp3", "audio/mpeg"),
            Triple(AudioTarget.AAC_128, "m4a", MediaFormat.MIMETYPE_AUDIO_AAC),
        )) {
            val src = File(dir, "s.mp4").apply { writeBytes(clip + clip + clip) }
            val out = processor.process(plan(Processing.ConvertAudio(target), name), parts(PartRole.SINGLE to src), dir)
            assertDuration(out, mime, 3 * 95 * 1024 / 48000.0)
        }
    }

    /** An advert whose sound runs a second longer than its picture must not delay the sound of the video. */
    @Test fun soundStaysWithThePictureAfterALongAdvert() = adverts(pictures = 20, sounds = 99, ends = 3.8..4.4)

    /** An advert of 1.2 seconds: its last block of sound begins less than a second after the first. */
    @Test fun soundStaysWithThePictureAfterAShortAdvert() = adverts(pictures = 18, sounds = 3, ends = 3.0..3.4)

    /** An advert shorter than one block of sound. */
    @Test fun soundStaysWithThePictureAfterAVeryShortAdvert() = adverts(pictures = 6, sounds = 1, ends = 2.2..2.9)

    /** The picture of the advert goes on after its sound; the video begins after both. */
    @Test fun theVideoBeginsAfterThePictureOfTheAdvert() = adverts(pictures = 99, sounds = 4, ends = 3.8..4.4)

    private fun adverts(pictures: Int, sounds: Int, ends: ClosedFloatingPointRange<Double>) = runBlocking<Unit> {
        val expected = ends
        val limits = mapOf(0 to pictures, 1 to sounds)
        val clip = fixture("test-hls-packed.ts", "one.ts").readBytes()
        val packets = clip.toList().chunked(188).map { it.toByteArray() }
        val blocks = mutableMapOf<Int, Int>()
        val advert = packets.filter {
            val stream = it[2].toInt().takeIf { _ -> it[1].toInt() and 0x1f == 1 }
            if (stream != null && it[1].toInt() and 0x40 != 0) blocks.merge(stream, 1, Int::plus)
            stream == null || (blocks[stream] ?: 0) <= limits.getValue(stream)
        }.fold(java.io.ByteArrayOutputStream()) { out, p -> out.apply { write(p) } }.toByteArray()
        val src = File(dir, "s.ts").apply { writeBytes(advert + clip) }
        val found = lengths(src)
        assertTrue("$found", found.getValue("video") in expected)
        assertEquals("$found", found.getValue("video"), found.getValue("audio"), 0.15)
    }

    /** The first [sounds] blocks of sound of the clip, without its picture. */
    private fun intro(clip: ByteArray, sounds: Int) = only(clip, 1, 1..sounds)

    /** One track of the clip (0 picture, 1 sound), or only [which] of its pictures or blocks. */
    private fun only(clip: ByteArray, track: Int, which: IntRange = 1..Int.MAX_VALUE): ByteArray {
        var blocks = 0
        return clip.toList().chunked(188).map { it.toByteArray() }.filter {
            val stream = it[2].toInt().takeIf { _ -> it[1].toInt() and 0x1f == 1 }
            if (stream == track && it[1].toInt() and 0x40 != 0) blocks++
            stream == null || stream == track && blocks in which
        }.fold(java.io.ByteArrayOutputStream()) { out, p -> out.apply { write(p) } }.toByteArray()
    }

    /** Only the sound is saved: there is no picture to stay with, so nothing may be missing. */
    @Test fun soundAloneKeepsAShortIntro() = runBlocking<Unit> {
        val whole = fixture("test-hls-packed.ts", "one.ts")
        val clip = whole.readBytes()
        val sound = blocks(whole)
        for (blocks in 1..3) {
            val src = File(dir, "s.ts").apply { writeBytes(intro(clip, blocks) + clip) }
            File(dir, "out.m4a").delete()
            val out = processor.process(plan(Processing.Rewrap, "m4a"), parts(PartRole.SINGLE to src), dir)
            val expected = (sound.take(blocks) + sound).flatten()
            val kept = frames(out)
            assertTrue("$blocks blocks: ${kept.size} of ${expected.size}", kept == expected)
        }
    }

    /** Sound from another file does not start again where the picture does, so the picture may not wait for it. */
    @Test fun joinedPictureFollowsSoundThatRunsOn() = runBlocking<Unit> {
        val clip = fixture("test-hls-packed.ts", "one.ts").readBytes()
        for (clips in 2..3) {
            val video = File(dir, "v.ts").apply { writeBytes((1..clips).fold(ByteArray(0)) { all, _ -> all + clip }) }
            val wav = wav(File(dir, "a.wav"), seconds = clips * 2)
            File(dir, "out.m4a").delete()
            File(dir, "out.mp4").delete()
            val sound = File(dir, "a.m4a")
            processor.process(plan(Processing.ConvertAudio(AudioTarget.AAC_128), "m4a"), parts(PartRole.AUDIO to wav), dir).renameTo(sound)
            val out = processor.process(plan(Processing.Merge(Container.MP4, false), "mp4").copy(kind = MediaKind.VIDEO),
                parts(PartRole.VIDEO to video, PartRole.AUDIO to sound), dir)
            val times = times(out, "video/")
            // 15 pictures a second, all at their place; Android keeps the last one of the file to itself.
            assertEquals("$clips clips", clips * 2 - 2 / 15.0, times.last() / 1e6, 0.01)
            assertTrue("no pause: $times", times.zipWithNext { a, b -> b - a }.all { it in 60_000..75_000 })
        }
    }

    /** The other way round: sound that starts again beside a picture that runs on. */
    @Test fun joinedSoundFollowsPictureThatRunsOn() = runBlocking<Unit> {
        val whole = fixture("test-hls-packed.ts", "one.ts")
        val clip = whole.readBytes()
        val sound = blocks(whole)
        val joined = File(dir, "s.ts").apply { writeBytes(clip + clip) }
        val picture = processor.process(plan(Processing.Rewrap, "mp4").copy(kind = MediaKind.VIDEO), parts(PartRole.SINGLE to joined), dir).readBytes()
        for (count in listOf(1, 2, 3, sound.size)) {
            // The parts are deleted when the output is complete.
            val film = File(dir, "film.mp4").apply { writeBytes(picture) }
            val audio = File(dir, "a.ts").apply { writeBytes(only(clip, 1, 1..count) + only(clip, 1)) }
            File(dir, "out.mp4").delete()
            val out = processor.process(plan(Processing.Merge(Container.MP4, false), "mp4").copy(kind = MediaKind.VIDEO),
                parts(PartRole.VIDEO to film, PartRole.AUDIO to audio), dir)
            val expected = (sound.take(count) + sound).flatten()
            val kept = frames(out)
            assertTrue("$count blocks: ${kept.size} of ${expected.size}", kept == expected)
            val steps = times(out, "audio/").zipWithNext { a, b -> b - a }
            assertTrue("$count blocks, no pause: $steps", steps.all { it in 21_000..22_000 })
        }
    }

    private suspend fun merged(picture: ByteArray, sound: ByteArray): File {
        val video = File(dir, "v.ts").apply { writeBytes(picture) }
        val audio = File(dir, "a.ts").apply { writeBytes(sound) }
        File(dir, "out.mp4").delete()
        return processor.process(plan(Processing.Merge(Container.MP4, false), "mp4").copy(kind = MediaKind.VIDEO),
            parts(PartRole.VIDEO to video, PartRole.AUDIO to audio), dir)
    }

    /** The clock of the second clip begins a second before that of the first; Android gives its start the time 0. */
    @Test fun separateSoundStaysWithThePictureWhenTheClockBeginsEarlier() = runBlocking<Unit> {
        val clip = fixture("test-hls-packed.ts", "one.ts").readBytes()
        val out = merged(only(clip, 0) + earlier(only(clip, 0), 0, 1000), only(clip, 1) + earlier(only(clip, 1), 1, 1000))
        val picture = times(out, "video/").last() / 1e6
        assertEquals(3.0, picture, 0.2)
        assertEquals(picture, times(out, "audio/").last() / 1e6, 0.15)
    }

    /** Three clips of sound beside two of picture: only the joins at the same place belong together. */
    @Test fun joinsOfSeparateFilesAreMatchedByTheirPlace() = runBlocking<Unit> {
        val whole = fixture("test-hls-packed.ts", "one.ts")
        val clip = whole.readBytes()
        val sound = blocks(whole)
        val out = merged(only(clip, 0, 1..27) + only(clip, 0), only(clip, 1, 1..1) + only(clip, 1, 1..4) + only(clip, 1))
        assertTrue(frames(out) == (sound.take(1) + sound.take(4) + sound).flatten())
        val steps = times(out, "audio/").zipWithNext { a, b -> b - a }
        assertTrue("$steps", steps.all { it in 21_000..22_000 })
        val pictures = times(out, "video/").zipWithNext { a, b -> b - a }
        assertTrue("$pictures", pictures.all { it in 60_000..90_000 })
    }

    /** A short intro whose clock begins earlier than that of the video: it does not go back to its beginning. */
    @Test fun aShortIntroWithAnotherClockIsNoticed() = runBlocking<Unit> {
        val intro = fixture("test-hls.ts", "intro.ts")
        val whole = fixture("test-hls-packed.ts", "one.ts")
        val expected = frames(intro) + frames(whole)
        val (a, b) = intro.readBytes() to whole.readBytes()
        val out = merged(only(a, 0) + only(b, 0), only(a, 1) + only(b, 1))
        val kept = frames(out)
        assertTrue("${kept.size} of ${expected.size}", kept == expected)
        val steps = times(out, "video/").zipWithNext { x, y -> y - x }
        assertTrue("$steps", steps.all { it in 30_000..150_000 })
        assertEquals(times(out, "video/").last() / 1e6, times(out, "audio/").last() / 1e6, 0.15)
    }

    /** Pieces that overlap are no new clip: what is there twice is left out and the rest keeps its time. */
    @Test fun overlappingPiecesOfSoundAreNotPlayedTwice() = runBlocking<Unit> {
        val whole = fixture("test-hls-packed.ts", "one.ts")
        val clip = whole.readBytes()
        val sound = blocks(whole)
        val out = merged(only(clip, 0), only(clip, 1, 1..5) + only(clip, 1, 3..5) + only(clip, 1, 6..99))
        // A frame or two may be there twice where the pieces meet; nobody hears that.
        fun check(what: String, kept: List<List<Byte>>) =
            assertTrue("$what: ${kept.size}", kept.size in 95..97 && kept.distinct() == sound.flatten().distinct())
        check("beside a picture", frames(out))
        assertEquals(94 * 1024 / 48000.0, times(out, "audio/").last() / 1e6, 0.05)
        val alone = File(dir, "s.ts").apply { writeBytes(only(clip, 1, 1..5) + only(clip, 1, 5..99)) }
        check("alone", frames(processor.process(plan(Processing.Rewrap, "m4a"), parts(PartRole.SINGLE to alone), dir)))
    }

    /** A picture without sound in its own file has nothing that could confirm a new clip. */
    @Test fun pictureAloneRunsOnAfterAShortIntro() = runBlocking<Unit> {
        val clip = fixture("test-hls-packed.ts", "one.ts").readBytes()
        val sound = File(dir, "a.m4a")
        processor.process(plan(Processing.ConvertAudio(AudioTarget.AAC_128), "m4a"),
            parts(PartRole.AUDIO to wav(File(dir, "a.wav"), seconds = 3)), dir).renameTo(sound)
        for (separate in listOf(false, true)) {
            val video = File(dir, "v.ts").apply { writeBytes(only(clip, 0, 1..6) + only(clip, 0)) }
            File(dir, "out.mp4").delete()
            val out = if (separate) processor.process(plan(Processing.Merge(Container.MP4, false), "mp4").copy(kind = MediaKind.VIDEO),
                parts(PartRole.VIDEO to video, PartRole.AUDIO to sound), dir)
            else processor.process(plan(Processing.Rewrap, "mp4").copy(kind = MediaKind.VIDEO), parts(PartRole.SINGLE to video), dir)
            val steps = times(out, "video/").zipWithNext { a, b -> b - a }
            assertTrue("sound $separate: $steps", steps.size >= 33 && steps.all { it in 60_000..75_000 })
        }
    }

    private fun frames(file: File) = blocks(file).flatten()
    /** The bytes of every frame of sound in every sample, without the header it has in a stream. */
    private fun blocks(file: File): List<List<List<Byte>>> = MediaExtractor().run {
        try {
            setDataSource(file.absolutePath)
            selectTrack((0 until trackCount).first { getTrackFormat(it).getString(MediaFormat.KEY_MIME)!!.startsWith("audio/") })
            val buffer = ByteBuffer.allocateDirect(1 shl 20)
            val found = mutableListOf<List<List<Byte>>>()
            while (true) {
                val n = readSampleData(buffer, 0)
                if (n < 0) break
                val split = io.github.shajed99.straw.media.AdtsFrame.split(buffer, n)
                fun bytes(at: Int, size: Int) = ByteArray(size).also { buffer.position(at); buffer.get(it); buffer.clear() }.toList()
                found += listOf(if (split.isEmpty()) listOf(bytes(0, n)) else split.map { bytes(it.offset, it.size) })
                advance()
            }
            found
        } finally { release() }
    }
    private fun times(file: File, kind: String): List<Long> = MediaExtractor().run {
        try {
            setDataSource(file.absolutePath)
            selectTrack((0 until trackCount).first { getTrackFormat(it).getString(MediaFormat.KEY_MIME)!!.startsWith(kind) })
            val found = mutableListOf<Long>()
            while (sampleTime >= 0) { found += sampleTime; advance() }
            found.sorted()
        } finally { release() }
    }

    /** Saves [src] as MP4. The length of its picture and its sound in seconds. */
    private suspend fun lengths(src: File): Map<String, Double> {
        val out = processor.process(plan(Processing.Rewrap, "mp4").copy(kind = MediaKind.VIDEO), parts(PartRole.SINGLE to src), dir)
        return MediaExtractor().run {
            try {
                setDataSource(out.absolutePath)
                (0 until trackCount).associate { getTrackFormat(it).getString(MediaFormat.KEY_MIME)!!.substringBefore('/') to getTrackFormat(it).getLong(MediaFormat.KEY_DURATION) / 1e6 }
            } finally { release() }
        }
    }

    /** The clip with the times of one track moved back. */
    private fun earlier(clip: ByteArray, track: Int, ms: Int): ByteArray {
        val out = clip.copyOf()
        for (p in out.indices step 188) {
            if (out[p + 1].toInt() and 0x1f != 1 || out[p + 2].toInt() != track || out[p + 1].toInt() and 0x40 == 0) continue
            // The 33 bits of the time in the block's header.
            val at = p + 4 + (if (out[p + 3].toInt() and 0x20 != 0) 1 + (out[p + 4].toInt() and 0xff) else 0) + 9
            fun b(i: Int) = out[at + i].toLong() and 0xff
            val time = ((b(0) shr 1 and 7) shl 30 or (b(1) shl 22) or ((b(2) shr 1) shl 15) or (b(3) shl 7) or (b(4) shr 1)) - ms * 90L
            out[at] = (b(0) and 0xf1 or (time shr 30 shl 1)).toByte()
            out[at + 1] = (time shr 22).toByte()
            out[at + 2] = (time shr 15 shl 1 or 1).toByte()
            out[at + 3] = (time shr 7).toByte()
            out[at + 4] = (time shl 1 or 1).toByte()
        }
        return out
    }

    /**
     * Often the sound begins before the first picture, and Android gives all of it the time 0. Those
     * steps back are no new clip, and a real one after them still counts.
     */
    @Test fun soundFromBeforeTheFirstPictureIsNoNewClip() = runBlocking<Unit> {
        val clip = fixture("test-hls-packed.ts", "one.ts").readBytes()
        fun stream(p: ByteArray) = p[2].toInt().takeIf { p[1].toInt() and 0x1f == 1 }
        val early = earlier(clip, 1, 500).toList().chunked(188).map { it.toByteArray() }
        // The picture comes first in the file, so its time becomes 0.
        val (sound, rest) = early.withIndex().partition { (i, p) -> stream(p) == 1 && i < early.size / 4 }
        val cut = early.size / 4 - sound.size
        val lead = (rest.take(cut) + sound + rest.drop(cut)).fold(java.io.ByteArrayOutputStream()) { out, p -> out.apply { write(p.value) } }.toByteArray()
        val one = lengths(File(dir, "s.ts").apply { writeBytes(lead) })
        assertTrue("$one", one.getValue("video") in 1.8..2.2 && one.getValue("audio") in 1.2..1.8)
        // Half a second, 23.4 frames, is from before the picture. All the rest is there and at its own time.
        val kept = frames(File(dir, "out.mp4"))
        val all = frames(File(dir, "one.ts").apply { writeBytes(clip) })
        assertTrue("${kept.size} of ${all.size}", kept.size in 71..72 && kept == all.takeLast(kept.size))
        val times = times(File(dir, "out.mp4"), "audio/")
        assertTrue("begins at ${times.first()}", times.first() < 30_000)
        // The first one begins a little before the picture and is shorter.
        assertTrue("$times", times.zipWithNext { a, b -> b - a }.drop(1).all { it in 15_000..30_000 })
        dir.listFiles()!!.forEach { it.delete() }
        val two = lengths(File(dir, "s.ts").apply { writeBytes(lead + clip) })
        assertTrue("$two", two.getValue("video") in 3.8..4.4)
        assertEquals("$two", two.getValue("video"), two.getValue("audio"), 0.15)
    }

    /** SoundCloud, Mixcloud, Twitch: AAC over HLS, planned by the resolver as an AUDIO part. */
    @Test fun savesStreamedAacAsM4a() = runBlocking {
        val info = YtInfo(formats = listOf(YtFormat("hls", "mp4", vcodec = "none", acodec = "mp4a.40.2", protocol = "m3u8_native")))
        val resolved = FormatResolver.plan(info, FormatChoice(MediaKind.AUDIO, audioFormat = AudioFormat.M4A), emptyList(), false)
        val out = processor.process(resolved, parts(resolved.parts.single().role to fixture("test-hls.ts", "a.mp4")), dir)
        assertDuration(out, MediaFormat.MIMETYPE_AUDIO_AAC, 2.0) // only the sound, without the picture
    }

    @Test fun mergeConvertsSoundTheSiteDidNotName() = runBlocking {
        assertVideoAndAudio(processor.process(plan(Processing.Merge(Container.MP4, false), "mp4"),
            parts(PartRole.VIDEO to fixture("test-avc.mp4", "v.mp4"), PartRole.AUDIO to fixture("test-opus.webm", "a.webm")), dir))
    }

    @Test fun aVideoWithoutItsPictureIsAFailure() = runBlocking {
        val sound = wav(File(dir, "s.mp4"), seconds = 1)
        try {
            processor.process(plan(Processing.Rewrap, "mp4").copy(kind = MediaKind.VIDEO), parts(PartRole.SINGLE to sound), dir)
            fail("expected E10")
        } catch (e: StrawError) {
            assertEquals(ErrorCode.E10, e.code)
        }
        assertFalse(File(dir, "out.mp4").exists())
    }

    @Test fun mergesSeparateHlsInputsWithoutCodecHints() = runBlocking {
        val manifest = "https://example.org/master.m3u8"
        val video = YtFormat("video", "mp4", height = 1080, protocol = "m3u8_native",
            manifestUrl = manifest, url = "https://example.org/video.m3u8")
        val audio = YtFormat("audio", "mp4", vcodec = "none", protocol = "m3u8_native",
            manifestUrl = manifest, url = "https://example.org/audio.m3u8")
        val info = YtInfo(extractorKey = "Generic", formats = listOf(video, audio))
        val resolved = FormatResolver.plan(info, io.github.shajed99.straw.bridge.FormatChoice(MediaKind.VIDEO),
            emptyList(), false)
        val v = fixture("test-avc.mp4", "v.mp4")
        val a = fixture("test-hls.ts", "a.mp4")
        assertVideoAndAudio(processor.process(resolved, parts(PartRole.VIDEO to v, PartRole.AUDIO to a), dir))
    }

    @Test fun mergesAvcWithConvertedOpus() = runBlocking {
        val video = fixture("test-avc.mp4", "v.mp4")
        val audio = fixture("test-opus.webm", "a.webm")
        assertVideoAndAudio(processor.process(plan(Processing.Merge(Container.MP4, true), "mp4"),
            parts(PartRole.VIDEO to video, PartRole.AUDIO to audio), dir))
    }

    /** The left front speaker is Opus's stream 0; a swapped order would put it elsewhere. */
    @Test fun surroundChannelsKeepTheirPlace() {
        val loud = LongArray(6)
        AudioTranscoder.decode(fixture("test-opus-6ch-left.webm", "a.webm"), onFormat = { _, ch -> assertEquals(6, ch) },
            onPcm = { pcm, frames, _ -> for (i in 0 until frames * 6) loud[i % 6] += kotlin.math.abs(pcm[i].toInt()).toLong() })
        // Sound is only in the front left (loud) and the back right (quieter).
        assertEquals(loud.toList().toString(), listOf(0, 5), (0 until 6).sortedByDescending { loud[it] }.take(2))
        assertTrue(loud.toList().toString(), (1..4).all { loud[it] * 20 < loud[5] })
    }

    /** Wikimedia, films: 5.1 sound becomes stereo. */
    @Test fun convertsSurroundSound() = runBlocking {
        for ((ext, target, mime) in listOf(
            Triple("mp3", AudioTarget.MP3_192, MediaFormat.MIMETYPE_AUDIO_MPEG),
            Triple("m4a", AudioTarget.AAC_128, MediaFormat.MIMETYPE_AUDIO_AAC),
        )) {
            val audio = fixture("test-opus-6ch.webm", "a.webm")
            val out = processor.process(plan(Processing.ConvertAudio(target), ext), parts(PartRole.AUDIO to audio), dir)
            assertDuration(out, mime, 2.0)
            val ex = MediaExtractor().apply { setDataSource(out.absolutePath) }
            try { assertEquals(2, ex.getTrackFormat(0).getInteger(MediaFormat.KEY_CHANNEL_COUNT)) } finally { ex.release() }
        }
    }

    // ------------------------------------------------------------------ helpers

    private fun plan(processing: Processing, ext: String) = DownloadPlan(
        parts = emptyList(), processing = processing, outputExt = ext, outputMime = "audio/x",
        kind = MediaKind.AUDIO, subtitleLangs = emptyList(), estimatedBytes = null, useAria2c = false, label = "test",
    )

    private fun parts(vararg p: Pair<PartRole, File>) = DownloadedParts(mapOf(*p), null, emptyMap())

    private fun assertDuration(file: File, mime: String, seconds: Double) {
        val ex = MediaExtractor().apply { setDataSource(file.absolutePath) }
        try {
            assertEquals(1, ex.trackCount)
            val f = ex.getTrackFormat(0)
            assertEquals(mime, f.getString(MediaFormat.KEY_MIME))
            val d = f.getLong(MediaFormat.KEY_DURATION) / 1e6
            assertEquals("duration of ${file.name}", seconds, d, 0.15)
        } finally {
            ex.release()
        }
    }

    /** 44.1 kHz stereo 16-bit sine (440 Hz left, 660 Hz right). */
    private fun wav(file: File, seconds: Int): File {
        val rate = 44_100
        val frames = rate * seconds
        val data = frames * 4
        val b = ByteBuffer.allocate(44 + data).order(ByteOrder.LITTLE_ENDIAN)
        b.put("RIFF".toByteArray()).putInt(36 + data).put("WAVE".toByteArray())
        b.put("fmt ".toByteArray()).putInt(16).putShort(1).putShort(2).putInt(rate).putInt(rate * 4).putShort(4).putShort(16)
        b.put("data".toByteArray()).putInt(data)
        for (i in 0 until frames) {
            b.putShort((sin(2 * PI * 440 * i / rate) * 12000).toInt().toShort())
            b.putShort((sin(2 * PI * 660 * i / rate) * 12000).toInt().toShort())
        }
        file.writeBytes(b.array())
        return file
    }
}
