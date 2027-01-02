package io.github.shajed99.straw.engine

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.net.Socket

/** D-10: the loopback V8 bridge evaluates scripts and refuses requests without the token. */
@RunWith(AndroidJUnit4::class)
class JsChallengeBridgeTest {
    private val ctx = InstrumentationRegistry.getInstrumentation().targetContext
    private val bridge = JsChallengeBridge(ctx)

    @After fun tearDown() = bridge.stop()

    /** Raw HTTP over a socket, as yt-dlp's Python does: the app itself allows no cleartext. */
    private fun post(port: Int, token: String?, body: String): Pair<Int, String> =
        Socket("127.0.0.1", port).use { s ->
            val bytes = body.toByteArray()
            val head = "POST / HTTP/1.1\r\nHost: 127.0.0.1\r\nContent-Length: ${bytes.size}\r\n" +
                (token?.let { "X-Straw-Token: $it\r\n" } ?: "") + "\r\n"
            s.getOutputStream().apply {
                write(head.toByteArray())
                flush()
                // Exercise a rejected POST whose body arrives after the headers.
                if (token == null) Thread.sleep(30)
                write(bytes)
                flush()
            }
            val reply = s.getInputStream().readBytes().toString(Charsets.UTF_8)
            val code = reply.substringAfter(' ').substringBefore(' ').toInt()
            code to reply.substringAfter("\r\n\r\n")
        }

    @Test fun evaluatesScriptsWithTheTokenOnly() = runBlocking {
        assumeTrue("JavaScriptSandbox not supported here", bridge.ensureStarted())
        val args = bridge.ytDlpArgs()
        assertEquals("--plugin-dirs", args[0])
        val m = Regex("port=(\\d+);token=(\\d{32})").find(args[3])!!
        val port = m.groupValues[1].toInt()
        val token = m.groupValues[2]

        val (ok, out) = post(port, token, "console.log(JSON.stringify(structuredClone({a: [1, 2]}))); console.log(6 * 7);")
        assertEquals(200, ok)
        assertEquals("{\"a\":[1,2]}\n42", out)

        assertEquals(403, post(port, null, "console.log(1)").first)
        assertEquals(403, post(port, "0".repeat(32), "console.log(1)").first)

        // Each script gets a fresh isolate: nothing leaks between requests.
        post(port, token, "globalThis.leak = 1;")
        assertEquals("undefined", post(port, token, "console.log(typeof leak)").second)

        // A large script (the real solver is 3.5–5 MB) goes through.
        val big = "var s = '" + "x".repeat(4 shl 20) + "'; console.log(s.length);"
        assertEquals("${4 shl 20}", post(port, token, big).second)
    }

    /** Another app may hold connections open. */
    @Test fun idleConnectionsDoNotKeepTheEngineOut() = runBlocking {
        assumeTrue("JavaScriptSandbox not supported here", bridge.ensureStarted())
        val m = Regex("port=(\\d+);token=(\\d{32})").find(bridge.ytDlpArgs()[3])!!
        val port = m.groupValues[1].toInt()
        val idle = List(200) { Socket("127.0.0.1", port) }
        try {
            val start = System.currentTimeMillis()
            assertEquals(200 to "42", post(port, m.groupValues[2], "console.log(6 * 7)"))
            assertTrue("answered at once", System.currentTimeMillis() - start < 5_000)
            val threads = Thread.getAllStackTraces().keys.count { it.name == "straw-jsc-req" }
            assertTrue("$threads threads", threads <= 20)
            Socket("127.0.0.1", port).use { s ->
                s.soTimeout = 5_000
                runCatching { s.getOutputStream().write(("POST / HTTP/1.1\r\n" + "a: b\r\n".repeat(500)).toByteArray()) }
                assertEquals("endless headers get no answer", -1, runCatching { s.getInputStream().read() }.getOrDefault(-1))
            }
        } finally {
            idle.forEach { it.close() }
        }
    }

    @Test fun installsThePlugin() {
        bridge.installPlugin()
        val f = File(ctx.filesDir, "ytdlp-plugins/straw/yt_dlp_plugins/extractor/straw_jsc.py")
        assertTrue(f.readText().contains("PROVIDER_NAME = 'strawv8'"))
    }
}
