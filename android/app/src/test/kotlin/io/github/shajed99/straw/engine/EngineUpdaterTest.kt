package io.github.shajed99.straw.engine

import io.github.shajed99.straw.update.HttpsClient
import io.github.shajed99.straw.update.Sha256
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

/** SRS-ENG-04: only a matching checksum replaces the engine; a broken one is rolled back. */
class EngineUpdaterTest {
    @get:Rule val tmp = TemporaryFolder()

    private val release = EngineUpdater.Release(
        "2026.12.20",
        "https://github.com/yt-dlp/yt-dlp/releases/download/2026.12.20/yt-dlp",
        "https://github.com/yt-dlp/yt-dlp/releases/download/2026.12.20/SHA2-256SUMS",
    )

    @Test fun stableRedirectPinsBothFilesAndRejectsUnexpectedTags() {
        val root = "https://github.com/yt-dlp/yt-dlp/releases/tag/"
        assertEquals(release, EngineUpdater.releaseFromLocation(root + release.tag))
        assertNull(EngineUpdater.releaseFromLocation(root + "2026.12.20/other"))
        assertNull(EngineUpdater.releaseFromLocation(root + "nightly"))
        assertNull(EngineUpdater.releaseFromLocation("https://example.org/tag/2026.12.20"))
    }

    private class FakeHttp(val files: Map<String, ByteArray>) : HttpsClient("test") {
        override suspend fun getText(url: String) = String(files.getValue(url))
        override suspend fun download(url: String, to: File, onProgress: (Long, Long?) -> Unit) {
            to.writeBytes(files.getValue(url))
        }
    }

    private fun setup(newBytes: ByteArray, sumsFor: ByteArray = newBytes): Pair<File, FakeHttp> {
        val dir = tmp.newFolder("yt-dlp")
        val engine = File(dir, "yt-dlp").apply { writeText("old engine") }
        val hashFile = tmp.newFile().apply { writeBytes(sumsFor) }
        val sums = "${"0".repeat(64)}  yt-dlp.exe\n${Sha256.ofFile(hashFile)}  yt-dlp\n"
        return engine to FakeHttp(mapOf(release.binaryUrl to newBytes, release.sumsUrl to sums.toByteArray()))
    }

    @Test fun installsWhenChecksumAndVersionMatch() = runBlocking {
        val (engine, http) = setup("new engine".toByteArray())
        EngineUpdater(http, engine) { if (engine.readText() == "new engine") "2026.12.20\n" else "old" }.install(release)
        assertEquals("new engine", engine.readText())
        assertFalse(File(engine.parentFile, "yt-dlp.bak").exists())
        assertFalse(File(engine.parentFile, "yt-dlp.new").exists())
    }

    @Test fun checksumMismatchKeepsTheCurrentEngine() = runBlocking {
        val (engine, http) = setup("tampered".toByteArray(), sumsFor = "new engine".toByteArray())
        var ran = false
        try {
            EngineUpdater(http, engine) { ran = true; "2026.12.20" }.install(release)
            fail("expected a checksum error")
        } catch (e: Exception) {
            assertTrue(e.message!!, e.message!!.contains("checksum mismatch"))
        }
        assertEquals("old engine", engine.readText())
        assertFalse(ran)
        assertFalse(File(engine.parentFile, "yt-dlp.new").exists())
    }

    @Test fun engineThatDoesNotRunIsRolledBack() = runBlocking {
        val (engine, http) = setup("new engine".toByteArray())
        try {
            EngineUpdater(http, engine) { throw IllegalStateException("python error") }.install(release)
            fail("expected a failure")
        } catch (e: Exception) {
            assertTrue(e.message!!.contains("does not run"))
        }
        assertEquals("old engine", engine.readText())
    }

    @Test fun engineReportingAnotherVersionIsRolledBack() = runBlocking {
        val (engine, http) = setup("new engine".toByteArray())
        try {
            EngineUpdater(http, engine) { "2025.01.01" }.install(release)
            fail("expected a failure")
        } catch (e: Exception) {
            assertTrue(e.message!!.contains("reports"))
        }
        assertEquals("old engine", engine.readText())
        assertFalse(File(engine.parentFile, "yt-dlp.bak").exists())
    }

    @Test fun parsesReleaseAssets() {
        val json = """
            {"tag_name":"2026.12.20","name":"yt-dlp 2026.12.20","assets":[
              {"name":"yt-dlp.exe","browser_download_url":"https://github.com/x/yt-dlp.exe"},
              {"name":"yt-dlp","browser_download_url":"https://github.com/x/yt-dlp","size":3000000},
              {"name":"SHA2-256SUMS","browser_download_url":"https://github.com/x/SHA2-256SUMS"}]}
        """.trimIndent()
        assertEquals(
            EngineUpdater.Release("2026.12.20", "https://github.com/x/yt-dlp", "https://github.com/x/SHA2-256SUMS"),
            EngineUpdater.parseRelease(json),
        )
        try {
            EngineUpdater.parseRelease("""{"tag_name":"1","assets":[]}""")
            fail("expected missing assets to fail")
        } catch (_: Exception) {
        }
    }

    @Test fun findsChecksumLine() {
        val a = "a".repeat(64)
        val b = "B".repeat(64)
        val sums = "$a  yt-dlp_linux\n$b *yt-dlp\n"
        assertEquals("b".repeat(64), EngineUpdater.checksumFor(sums, "yt-dlp"))
        assertNull(EngineUpdater.checksumFor(sums, "yt-dlp.exe"))
    }

    @Test fun comparesVersions() {
        assertTrue(EngineUpdater.compareVersions("2026.12.20", "2026.12.12") > 0)
        assertTrue(EngineUpdater.compareVersions("2026.12.12.1", "2026.12.12") > 0)
        assertTrue(EngineUpdater.compareVersions("2025.11.12", "2026.01.02") < 0)
        assertEquals(0, EngineUpdater.compareVersions("2026.01.02", "2026.1.2"))
    }

    @Test fun httpsClientAllowsOnlyGitHubOverHttps() {
        assertTrue(HttpsClient.allowed("https://api.github.com/repos/yt-dlp/yt-dlp/releases/latest"))
        assertTrue(HttpsClient.allowed("https://github.com/yt-dlp/yt-dlp/releases/download/x/yt-dlp"))
        assertTrue(HttpsClient.allowed("https://release-assets.githubusercontent.com/github-production/x"))
        assertFalse(HttpsClient.allowed("http://github.com/x"))
        assertFalse(HttpsClient.allowed("https://github.com.evil.example/x"))
        assertFalse(HttpsClient.allowed("https://githubusercontent.com.evil.example/x"))
        assertFalse(HttpsClient.allowed("https://example.com/x"))
    }
}
