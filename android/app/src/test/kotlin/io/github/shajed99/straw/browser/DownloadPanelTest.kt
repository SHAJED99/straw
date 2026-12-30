package io.github.shajed99.straw.browser

import org.junit.Assert.*
import org.junit.Test

class DownloadPanelTest {
    private class Call(val method: String, val args: Map<*, *>?, val answer: (Any?) -> Unit)
    private val calls = mutableListOf<Call>()
    private var added = 0
    private val page = "https://site.example.org/watch"
    private fun panel(secret: Boolean = false) = DownloadPanel("site.example.org", "Page", secret,
        { m, a, r -> calls += Call(m, a as? Map<*, *>, r) }, {}, { added++ })
    private fun rows(videos: Int = 2) = List(videos + 1) { mapOf("name" to "$it", "audio" to (it == videos), "detail" to "MP4", "size" to "1 MB") }
    private fun formats(sound: Boolean = false, videos: Int = 2) = mapOf("title" to "Clip: one", "videoCount" to videos,
        "labels" to List(videos + 1) { "$it" }, "rows" to rows(videos), "video" to if (videos == 0) null else 1, "audio" to videos, "sound" to sound,
        "videoFolder" to "Movies/Straw", "audioFolder" to "Music/Straw", "subtitles" to listOf(listOf("en", "English")), "selected" to listOf("en"))
    private fun open(p: DownloadPanel, reply: Map<*, *> = formats()) = p.also { it.start(Offer(page, emptyList(), null), null); calls.last().answer(reply) }

    @Test fun theChoiceFromSettingsIsReadyAndSoundKeepsItsPosition() {
        val p = open(panel())
        assertEquals(1, p.choice)
        assertEquals("Clip one", p.name)
        p.sound = true
        assertEquals("the place in the combined list", 2, p.choice)
        assertTrue(open(panel(), formats(sound = true)).sound)
        assertTrue("only sound can be saved", open(panel(), formats(videos = 0)).sound)
    }

    @Test fun oneTapSendsOneTask() {
        val p = open(panel())
        p.download(); p.download()
        val sent = calls.filter { it.method == "confirm" }.single()
        assertEquals(mapOf("url" to page, "choice" to 1, "name" to "Clip one", "folder" to null, "selected" to listOf("en"), "again" to false), sent.args)
        sent.answer(mapOf("status" to "added"))
        assertEquals(1, added)
        p.download()
        p.close()
        assertEquals("nothing is cancelled after adding", 0, calls.count { it.method == "cancelLookup" })
        assertEquals(1, calls.count { it.method == "confirm" })
    }

    @Test fun nothingChangesWhileTheQueueAnswers() {
        val p = open(panel())
        val before = p.state
        p.download()
        p.sound = true
        p.name = "Other"
        p.subtitles = emptySet()
        p.pick((p.state as DownloadFlow.Formats).rows[0])
        p.back()
        assertEquals(before, p.state)
        assertEquals(listOf(1, "Clip one", setOf("en"), false), listOf(p.choice, p.name, p.subtitles, p.sound))
        calls.last().answer(mapOf("status" to "queued"))
        p.name = "Other"
        assertEquals("Other", p.name)
    }

    @Test fun everyRefusalKeepsTheChoices() {
        val p = open(panel())
        p.name = "Mine"
        p.pick((p.state as DownloadFlow.Formats).rows[0])
        for ((reply, result) in listOf(
            mapOf("status" to "exists", "name" to "Mine.mp4") to DownloadPanel.Exists("Mine.mp4"),
            mapOf("status" to "queued") to DownloadPanel.Queued,
            mapOf("status" to "folder", "error" to "Gone") to DownloadPanel.Refused("Gone", true),
            null to DownloadPanel.Refused("Could not add this download.", false))) {
            p.download()
            calls.last().answer(reply)
            assertEquals(result, p.result)
            assertEquals("Mine", p.name)
            assertEquals(0, p.choice)
        }
        p.download(again = true)
        assertEquals(true, calls.last().args!!["again"])
        assertEquals(0, added)
    }

    @Test fun soundIsSentWithoutSubtitlesAndABadNameIsNotSent() {
        val p = open(panel())
        p.sound = true
        p.name = "a/b"
        p.download()
        assertEquals(0, calls.count { it.method == "confirm" })
        p.name = "ok"
        p.download()
        assertEquals(emptyList<String>(), calls.last().args!!["selected"])
    }

    @Test fun closingWhileTheQueueAnswersStillTells() {
        val p = open(panel())
        p.download()
        val sent = calls.last()
        p.close()
        assertEquals("the lookup is still needed", 0, calls.count { it.method == "cancelLookup" })
        sent.answer(mapOf("status" to "added"))
        assertEquals(1, added)
    }

    @Test fun tryingAgainStartsOver() {
        val p = panel()
        p.start(Offer(page, emptyList(), null), null)
        calls.last().answer(mapOf("code" to "E05", "error" to "Check your internet connection."))
        assertTrue(DownloadPanel.advice(p.state as DownloadFlow.Failed, false).retry)
        p.retry()
        assertEquals(2, calls.count { it.method == "lookup" })
        assertTrue(p.state is DownloadFlow.Looking)
    }

    @Test fun aNewEngineLeadsToAnotherTry() {
        val p = panel()
        p.start(Offer(page, emptyList(), null), null)
        calls.last().answer(mapOf("code" to "E99", "error" to "Failed", "engineUpdate" to true))
        assertTrue(DownloadPanel.advice(p.state as DownloadFlow.Failed, false).update)
        var said: String? = "nothing"
        p.updateEngine { said = it }
        calls.last().answer(mapOf("changed" to true))
        assertNull(said)
        assertEquals("lookup", calls.last().method)
    }

    @Test fun aLateEngineUpdateLeavesOpenFormatsAlone() {
        val file = BrowserSource.detect("https://cdn.example.org/a.mp4")!!
        val p = panel()
        p.start(Offer(page, listOf(file), null, pageFirst = true), null)
        calls.last().answer(mapOf("code" to "E99", "error" to "Failed", "engineUpdate" to true))
        while (p.state is DownloadFlow.Looking) calls.last().answer(mapOf("code" to "E99", "error" to "Failed", "engineUpdate" to true))
        p.updateEngine {}
        val update = calls.last()
        p.retry()
        calls.last().answer(formats())
        p.name = "Mine"
        val lookups = calls.count { it.method == "lookup" }
        update.answer(mapOf("changed" to true))
        assertEquals(lookups, calls.count { it.method == "lookup" })
        assertEquals("Mine", p.name)
    }

    @Test fun adviceFollowsTheErrorTable() {
        fun advice(code: String?, reason: String? = null, secret: Boolean = false, found: List<BrowserSource> = emptyList()) =
            DownloadPanel.advice(DownloadFlow.Failed(code, reason, found, false, reason, canUpdate = true), secret)
        assertEquals("No video found on this page.", advice(null).text)
        assertTrue(advice(null).detail!!.startsWith("Start playing it, then scan again."))
        for (code in listOf(null, "E01")) assertTrue("$code: the page as it is now", advice(code).run { scan && !retry })
        assertFalse(advice("E05", "x").scan)
        for (code in listOf("E02", "E03", "E04", "E08", "E11", "E12", "SITE")) assertFalse(code, advice(code, "x").retry)
        for (code in listOf("E05", "E06", "E09", "E99")) assertTrue(code, advice(code, "x").retry)
        assertTrue(advice("E07", "x").update)
        assertFalse("an old error cannot be fixed by an update", advice("E03", "x").update)
        val other = DownloadPanel.advice(DownloadFlow.Failed("E12", null, emptyList(), false, "It shows another video now."), false)
        assertEquals("It shows another video now.", other.text)
        assertFalse(other.retry)
        assertNull(other.detail)
        assertTrue(advice("QUEUED").view && !advice("QUEUED").log)
        assertFalse("the log could name a private video", advice("E99", "x", secret = true).log)
        assertFalse(advice(null, found = listOf(BrowserSource.detect("https://cdn.example.org/a.mp4")!!)).text.startsWith("No video"))
    }
}
