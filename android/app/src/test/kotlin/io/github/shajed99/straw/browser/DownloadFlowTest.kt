package io.github.shajed99.straw.browser

import org.junit.Assert.*
import org.junit.Test

class DownloadFlowTest {
    private class Ask(val url: String, val seconds: Long?, val answer: (Map<*, *>?) -> Unit)
    private val asks = mutableListOf<Ask>()
    private val sources = mutableListOf<String>()
    private val flow = DownloadFlow({ url, seconds, answer -> asks += Ask(url, seconds, answer) }, { sources += it }, {})
    private val page = "https://site.example.org/watch"
    private val a = BrowserSource.detect("https://cdn.example.org/a.mp4")!!
    private val b = BrowserSource.detect("https://cdn.example.org/b.mp4")!!

    private fun formats(title: String = "Clip", videos: Int = 1) = mapOf("title" to title, "duration" to 65, "videoCount" to videos,
        "labels" to listOf("720p", "M4A"), "videoFolder" to "Movies/Straw", "audioFolder" to "Music/Straw",
        "subtitles" to listOf(listOf("en", "English")), "selected" to listOf("en"))
    private fun failed(code: String, reason: String? = null) = mapOf("code" to code, "error" to reason)
    private fun several() = mapOf("title" to "List", "more" to true,
        "entries" to listOf(listOf("One", "https://site.example.org/1", 5), listOf("Two", "https://site.example.org/2", null)))
    private inline fun <reified T> state() = flow.state.let { assertTrue("$it", it is T); it as T }

    @Test fun aPageLeadsToItsFormatsAndOneConfirmedChoice() {
        flow.checkPage(page, emptyList())
        assertTrue(state<DownloadFlow.Looking>().page)
        asks.single().answer(formats())
        val shown = state<DownloadFlow.Formats>()
        assertEquals(65L, shown.seconds)
        assertFalse(shown.canGoBack)
        assertNull(flow.confirm(0, "a/b", null, emptyList()))
        assertNull(flow.confirm(2, "ok", null, emptyList()))
        assertEquals(mapOf("url" to page, "choice" to 0, "name" to "ok", "folder" to null, "selected" to listOf("en")),
            flow.confirm(0, " ok ", null, setOf("en")))
        assertNull("only one download per sheet", flow.confirm(0, "ok", null, emptyList()))
    }

    @Test fun soundIsSavedWithoutSubtitles() {
        flow.checkPage(page, emptyList())
        asks.single().answer(formats())
        assertEquals(emptyList<String>(), flow.confirm(1, "ok", "content://folder", setOf("en"))!!["selected"])
    }

    @Test fun aLateAnswerIsIgnored() {
        flow.checkPage(page, listOf(a, b))
        flow.pick(a)
        asks[0].answer(formats("Page"))
        assertTrue(flow.state is DownloadFlow.Looking)
        asks[1].answer(formats("File"))
        assertEquals("File", state<DownloadFlow.Formats>().title)
        assertEquals(listOf(page, a.url), sources)
    }

    @Test fun nothingHappensAfterClosing() {
        flow.checkPage(page, emptyList())
        flow.close()
        asks.single().answer(formats())
        assertTrue(flow.state is DownloadFlow.Looking)
    }

    @Test fun theAddressBeforeARedirectIsTriedNext() {
        flow.asked = "https://site.example.org/old"
        flow.checkPage(page, emptyList())
        asks[0].answer(failed("E99", "x"))
        assertEquals("https://site.example.org/old", asks[1].url)
        asks[1].answer(failed("E99", "x"))
        assertEquals(2, asks.size)
        assertNull(state<DownloadFlow.Failed>().reason)
    }

    @Test fun theOnlyFileIsOfferedAndNeverTriedByItself() {
        flow.checkPage(page, listOf(a))
        asks[0].answer(failed("E99"))
        assertEquals("it may be an advert", 1, asks.size)
        assertEquals(listOf(a), state<DownloadFlow.Failed>().found)
        flow.pick(a)
        asks[1].answer(failed("E99"))
        assertTrue(state<DownloadFlow.Failed>().found.isEmpty())
    }

    /** A page whose address carries a key is not looked up; its files are still only offered. */
    @Test fun theOnlyFileOfAPageThatCannotBeAskedIsOfferedToo() {
        flow.start(Offer(null, listOf(a), null, pageFirst = true), null)
        assertTrue("it may be an advert", asks.isEmpty())
        assertEquals(listOf(a), state<DownloadFlow.Files>().files)
    }

    @Test fun listsThatNameThemselvesEnd() {
        fun one(url: String) = mapOf("title" to "List", "entries" to listOf(listOf("One", url, 5)))
        flow.checkPage(page, emptyList())
        for (i in 0..5) asks.getOrNull(i)?.answer?.invoke(one(if (i % 2 == 0) "https://site.example.org/b" else page))
        assertEquals(3, asks.size)
        assertNull(state<DownloadFlow.Failed>().code)
    }

    @Test fun aProtectedVideoOffersNoOtherSource() {
        flow.asked = "https://site.example.org/old"
        flow.checkPage(page, listOf(a, b))
        asks.single().answer(failed("E03", "Protected"))
        val shown = state<DownloadFlow.Failed>()
        assertEquals("Protected", shown.reason)
        assertTrue(shown.found.isEmpty())
        assertFalse(shown.canGoBack)
        assertEquals(1, asks.size)
    }

    @Test fun aProtectedFileDoesNotLeadToThePage() {
        flow.checkSource(a, 10, page, emptyList())
        asks.single().answer(failed("E03", "Protected"))
        assertEquals("Protected", state<DownloadFlow.Failed>().reason)
        assertEquals(1, asks.size)
    }

    @Test fun aFailedFileLeadsToThePageOnce() {
        flow.checkSource(a, 10, page, emptyList())
        assertEquals(10L, asks[0].seconds)
        asks[0].answer(null)
        assertEquals(page, asks[1].url)
        asks[1].answer(null)
        assertNull(state<DownloadFlow.Failed>().reason)
        assertEquals(2, asks.size)
    }

    @Test fun theClearReasonOfThePageSurvivesAVagueFailure() {
        flow.checkPage(page, listOf(a))
        asks[0].answer(failed("E04", "This is live."))
        flow.pick(a)
        asks[1].answer(failed("E99", "x"))
        assertEquals("This is live.", state<DownloadFlow.Failed>().reason)
    }

    @Test fun aFailedFileLeavesTheOthers() {
        flow.choose(listOf(a, b), null)
        flow.pick(a)
        asks[0].answer(failed("E99"))
        val shown = state<DownloadFlow.Failed>()
        assertEquals(listOf(b), shown.found)
        assertTrue(shown.canGoBack)
        flow.goBack()
        assertEquals(listOf(b), state<DownloadFlow.Files>().files)
    }

    @Test fun aListLeadsToAVideoAndBack() {
        flow.checkPage(page, emptyList())
        asks[0].answer(several())
        val list = state<DownloadFlow.Videos>()
        assertTrue(list.more)
        flow.pick(list.videos[1])
        asks[1].answer(formats("Two"))
        assertTrue(state<DownloadFlow.Formats>().canGoBack)
        flow.goBack()
        assertEquals(list, flow.state)
        flow.pick(list.videos[0])
        asks[2].answer(failed("E07", "Private video"))
        assertTrue("a protected or private entry leaves the rest of the list", state<DownloadFlow.Failed>().canGoBack)
    }

    @Test fun aListWithOneVideoIsOpenedAtOnce() {
        flow.checkPage(page, emptyList())
        asks[0].answer(several().toMutableMap().also { it["entries"] = listOf(listOf("One", "https://site.example.org/1", 5)) })
        assertEquals("https://site.example.org/1", asks[1].url)
    }

    @Test fun theWrongPageVideoLeadsToTheOtherFiles() {
        flow.checkPage(page, listOf(a, b))
        asks[0].answer(formats())
        assertTrue(state<DownloadFlow.Formats>().canGoBack)
        flow.goBack()
        assertEquals(listOf(a, b), state<DownloadFlow.Files>().files)
    }

    @Test fun aDamagedAnswerDoesNotCrash() {
        flow.checkPage(page, emptyList())
        asks[0].answer(mapOf("entries" to listOf(listOf("No address"), listOf(null, 5, 5), emptyList<Any>())))
        assertTrue(flow.state is DownloadFlow.Failed)
        flow.checkPage(page, emptyList())
        asks[1].answer(formats() + ("subtitles" to listOf(listOf("en"), listOf("bn", "Bangla"))))
        assertEquals(listOf("bn" to "Bangla"), state<DownloadFlow.Formats>().subtitles)
        flow.checkPage(page, emptyList())
        asks[2].answer(formats() + ("videoCount" to "2") + ("rows" to listOf("broken", mapOf("name" to "M4A", "audio" to true))))
        assertEquals("the place Flutter knows", 1, state<DownloadFlow.Formats>().rows.single().position)
    }

    @Test fun tryAgainRepeatsTheWholePage() {
        flow.choose(listOf(a, b), page)
        flow.checkPageInstead()
        asks[0].answer(mapOf("error" to "No connection.", "code" to "E05"))
        flow.retry()
        assertEquals(2, asks.size)
        assertEquals(page, asks[1].url)
    }

    /** A page that lists one video leads to it every time, however often the user tries. */
    @Test fun tryAgainReachesTheOnlyVideoOfAPageEveryTime() {
        flow.choose(listOf(a, b), page)
        flow.checkPageInstead()
        repeat(4) {
            assertEquals("try $it", page, asks.last().url)
            asks.last().answer(mapOf("entries" to listOf(listOf("Clip", "https://example.org/clip", 5))))
            assertEquals("try $it", "https://example.org/clip", asks.last().url)
            asks.last().answer(mapOf("error" to "No connection.", "code" to "E05"))
            flow.retry()
        }
    }

    @Test fun nothingStartsOnAClosedSheet() {
        flow.choose(listOf(a, b), page)
        flow.close()
        flow.pick(a)
        flow.checkPageInstead()
        assertTrue(asks.isEmpty())
        assertTrue("the next sheet's source stays", sources.isEmpty())
        assertTrue(flow.state is DownloadFlow.Files)
    }

    @Test fun namesAndTimes() {
        for (bad in listOf("", "  ", ".", "..", "a/b", "a:b", "a\nb")) assertFalse(bad, DownloadFlow.validName(bad))
        assertTrue(DownloadFlow.validName("Clip 1.5"))
        assertEquals("0:05", DownloadFlow.clock(5))
        assertEquals("11:19", DownloadFlow.clock(679))
        assertEquals("1:01:50", DownloadFlow.clock(3710))
    }
}
