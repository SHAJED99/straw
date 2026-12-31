package io.github.shajed99.straw.browser

import org.junit.Assert.*
import org.junit.Test

class FilePanelTest {
    private class Call(val method: String, val args: Any?, val answer: (Any?) -> Unit)
    private val calls = mutableListOf<Call>()
    private var added = 0
    private val url = "https://files.example.org/report.pdf"
    private fun panel() = FilePanel(LinkedFile(url, "report", "pdf", "application/pdf", 12, "UA", "https://example.org/"), "files.example.org", true,
        { m, a, r -> calls += Call(m, a, r) }, { added++ })

    @Test fun oneTapSendsOneTask() {
        val p = panel()
        p.name = " Mine "
        p.download(); p.download()
        p.name = "Other"
        assertEquals(mapOf("url" to url, "name" to "Mine.pdf", "mime" to "application/pdf", "size" to 12L, "userAgent" to "UA",
            "referer" to "https://example.org/", "private" to true, "again" to false), calls.single().args)
        assertEquals(" Mine ", p.name)
        assertEquals(0, added)
        calls.single().answer(mapOf("status" to "added"))
        assertEquals(1, added)
    }

    @Test fun everyAnswerIsShown() {
        val p = panel()
        fun reply(answer: Any?) = p.run { download(); calls.last().answer(answer); result }
        assertEquals(DownloadPanel.Exists("report.pdf"), reply(mapOf("status" to "exists", "name" to "report.pdf")))
        assertEquals(DownloadPanel.Queued, reply(mapOf("status" to "queued")))
        assertEquals(DownloadPanel.Refused("No.", false), reply(mapOf("status" to "failed", "error" to "No.")))
        assertEquals(DownloadPanel.Refused("Could not add this download.", false), reply(null))
        p.download(again = true)
        assertEquals(true, (calls.last().args as Map<*, *>)["again"])
        assertEquals(0, added)
    }

    @Test fun aNewNameCanMakeItAnApp() {
        val p = FilePanel(LinkedFile(url, "tool", "", null, null, null, null), "files.example.org", false, { m, a, r -> calls += Call(m, a, r) }, {})
        assertFalse(p.isApp)
        p.name = "tool.apk. "
        assertTrue(p.isApp)
        p.download()
        assertEquals("tool.apk", (calls.single().args as Map<*, *>)["name"])
    }

    @Test fun aBadNameIsNotSent() {
        val p = panel()
        for (bad in listOf("", " ", "..", "a/b")) { p.name = bad; p.download() }
        assertTrue(calls.isEmpty())
        p.openSaved()
        assertEquals("openFile", calls.single().method)
    }
}
