package io.github.shajed99.straw.browser

import org.junit.Assert.*
import org.junit.Test

class LinkedFileTest {
    private val endings = mapOf("application/pdf" to "pdf", "application/zip" to "zip", "text/html" to "html",
        "application/vnd.android.package-archive" to "apk")
    private fun file(url: String, disposition: String? = null, type: String? = null, length: Long = -1) =
        LinkedFile.of(url, disposition, type, length, null, null, endings::get) { it in endings.values || it == "7z" }
    private fun name(url: String, disposition: String? = null, type: String? = null) = file(url, disposition, type).let { it.base + it.end }
    private val at = "https://files.example.org"

    @Test fun theNameComesFromTheSiteOrTheAddress() {
        assertEquals("Annual report.pdf", name("$at/get?id=4", "attachment; filename=\"Annual report.pdf\""))
        assertEquals("plain.zip", name("$at/x", "attachment; filename=plain.zip; size=4"))
        assertEquals("Größe 1+1.pdf", name("$at/x", "attachment; filename=\"fallback.pdf\"; filename*=UTF-8''Gr%C3%B6%C3%9Fe%201+1.pdf"))
        assertEquals("a b+c.pdf", name("$at/docs/a%20b+c.pdf?token=1#page=2"))
        assertEquals("archive.tar.gz", name("$at/archive.tar.gz"))
        assertEquals("files.example.org", name("$at/"))
        assertEquals("say hi.pdf", name("$at/x", "attachment; filename=\"say \\\"hi\\\".pdf\""))
    }

    @Test fun aMissingEndingComesFromTheType() {
        assertEquals("report.pdf", name("$at/report", null, "application/pdf; charset=binary"))
        assertEquals("download.zip", name("$at/download.php?id=1", null, "application/zip"))
        assertEquals("the site's own name stays", "page.php", name("$at/x", "attachment; filename=page.php", "application/zip"))
        assertEquals("report", name("$at/report", null, "application/octet-stream"))
        assertEquals("a page can be a file", "notes.html", name("$at/notes.html", "attachment", "text/html"))
    }

    @Test fun aNameIsNeverAFolderAndHidesNothing() {
        assertEquals("passwd", name("$at/x", "attachment; filename=\"../../etc/passwd\""))
        assertEquals("evil.exe", name("$at/x", "attachment; filename=\"C:\\\\dir\\\\evil.exe\""))
        assertEquals("passwd", name("$at/x", "attachment; filename=\"..%2F..%2Fpasswd\""))
        val turned = file("$at/x", "attachment; filename*=UTF-8''photo%E2%80%AEgpj.apk")
        assertEquals("photogpj.apk", turned.base + turned.end)
        assertTrue(turned.isApp)
        assertEquals("nomedia.txt", name("$at/x", "attachment; filename=\".nomedia.txt\""))
    }

    @Test fun anAppIsKnownByItsNameOrItsType() {
        assertTrue(file("$at/Game.APK").isApp)
        assertTrue(file("$at/game.xapk").isApp)
        assertFalse(file("$at/game.zip").isApp)
        val hidden = file("$at/x", "attachment; filename=invoice.pdf", "application/vnd.android.package-archive")
        assertTrue(hidden.isApp)
        assertEquals("invoice.pdf.apk", hidden.base + hidden.end)
        assertEquals("app.apk", name("$at/app", null, "application/vnd.android.package-archive"))
        assertEquals("App", hidden.kind)
        assertEquals("PDF", file("$at/a.pdf").kind)
    }

    @Test fun anAppCannotHideBehindSignsThatAreRemoved() {
        for (bad in listOf("Game.apk.", "Game.ap?k", "Game.apk ", "Game.apk. .", "Game.apk\u0007", "Game.a*pk", "Game.apk\u200B")) {
            val f = file("$at/x", "attachment; filename=\"$bad\"", "application/octet-stream")
            assertEquals(bad, "Game.apk", f.base + f.end)
            assertTrue(bad, f.isApp)
        }
        val long = file("$at/x", "attachment; filename=\"${"a".repeat(116)}.apk${"b".repeat(9)}\"")
        assertEquals("what is shown is what is saved", long.base + long.end, io.github.shajed99.straw.storage.FileNamer.sanitize(long.base, "") + long.end)
        assertTrue("the user names it so", file("$at/x").isApp("x.apk"))
    }

    @Test fun aNumberAfterADotIsNoEnding() {
        assertEquals("2301.12345.pdf", name("$at/pdf/2301.12345", null, "application/pdf"))
        assertEquals("Report v1.2.pdf", name("$at/x", "attachment; filename=\"Report v1.2\"", "application/pdf"))
        assertEquals("known", "all.7z", name("$at/all.7z", null, "application/zip"))
        assertEquals("the type says nothing", "2301.12345", name("$at/2301.12345", null, "application/octet-stream"))
    }

    @Test fun sizes() {
        assertNull(file("$at/a.pdf").size)
        assertEquals(5L, file("$at/a.pdf", length = 5).size)
        assertEquals("1 KB", LinkedFile.sizeText(5))
        assertEquals("3.4 MB", LinkedFile.sizeText(3_565_158))
        assertEquals("1.20 GB", LinkedFile.sizeText(1_288_490_189))
    }
}
