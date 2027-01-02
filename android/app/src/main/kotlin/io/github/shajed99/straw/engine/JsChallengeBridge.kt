package io.github.shajed99.straw.engine

import android.content.Context
import android.util.Log
import androidx.javascriptengine.IsolateStartupParameters
import androidx.javascriptengine.JavaScriptSandbox
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.BufferedInputStream
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.security.MessageDigest
import java.security.SecureRandom
import kotlin.concurrent.thread

/**
 * Solves YouTube's JS challenges in V8 instead of QuickJS (D-10, S-08: 34 s → 3 s, 0.4 s cached).
 * yt-dlp loads the `strawv8` plugin (assets/straw_jsc.py), which POSTs the solver script here.
 * Listens on 127.0.0.1 only; every request needs this process's random token; each script runs
 * in a fresh isolate of WebView's sandboxed JavaScriptSandbox, which has no network or file access.
 */
class JsChallengeBridge(private val ctx: Context) {
    private val startLock = Mutex()
    @Volatile private var server: ServerSocket? = null
    @Volatile private var sandbox: JavaScriptSandbox? = null
    @Volatile private var unsupported = false
    /** Connections that have not shown the token, oldest first. */
    private val strangers = ArrayDeque<Socket>()
    private val recovery = Any()
    private var port = 0
    private var token = ""

    private val pluginRoot get() = File(ctx.filesDir, PLUGIN_ROOT)

    /** Copies the plugin into filesDir (start-up; replaced each time so app updates refresh it). */
    fun installPlugin() {
        val dir = File(pluginRoot, "straw/yt_dlp_plugins/extractor").apply { mkdirs() }
        ctx.assets.open(PLUGIN_ASSET).use { input ->
            File(dir, PLUGIN_ASSET).outputStream().use { input.copyTo(it) }
        }
    }

    /**
     * Connects the sandbox (0.3–0.7 s, once per process) and opens the loopback server. False when
     * this WebView has no JavaScriptSandbox or cannot take large scripts (3.5–5 MB): yt-dlp then uses
     * QuickJS.
     */
    suspend fun ensureStarted(): Boolean {
        if (server != null) return true
        if (unsupported) return false
        return startLock.withLock {
            if (server != null) return@withLock true
            withContext(Dispatchers.IO) {
                try {
                    val sb = connect() ?: run { unsupported = true; return@withContext false }
                    sandbox = sb
                    token = (1..4).joinToString("") { "%08d".format(random.nextInt(100_000_000)) }
                    val ss = ServerSocket(0, BACKLOG, InetAddress.getByName("127.0.0.1"))
                    port = ss.localPort
                    server = ss
                    thread(name = "straw-jsc", isDaemon = true) { acceptLoop(ss) }
                    true
                } catch (t: Throwable) {
                    Log.w(TAG, "V8 bridge unavailable, yt-dlp falls back to QuickJS", t)
                    false
                }
            }
        }
    }

    /** '--plugin-dirs' and the port and token for the plugin; empty when not started. */
    fun ytDlpArgs(): List<String> {
        if (server == null) return emptyList()
        return listOf(
            "--plugin-dirs", pluginRoot.absolutePath,
            "--extractor-args", "youtube-strawv8:port=$port;token=$token",
        )
    }

    fun stop() {
        runCatching { server?.close() }
        server = null
        runCatching { sandbox?.close() }
        sandbox = null
    }

    private fun connect(): JavaScriptSandbox? {
        if (!JavaScriptSandbox.isSupported()) return null
        val t0 = System.currentTimeMillis()
        val sb = JavaScriptSandbox.createConnectedInstanceAsync(ctx.applicationContext).get()
        if (!sb.isFeatureSupported(JavaScriptSandbox.JS_FEATURE_EVALUATE_WITHOUT_TRANSACTION_LIMIT)) {
            sb.close()
            return null
        }
        Log.i(TAG, "V8 sandbox connected in ${System.currentTimeMillis() - t0} ms")
        return sb
    }

    private fun acceptLoop(ss: ServerSocket) {
        while (!ss.isClosed) {
            val s = runCatching { ss.accept() }.getOrNull() ?: break
            // Every app on the phone can connect. The engine shows its token at once, so whoever waited
            // longest without one makes room, and idle connections cannot keep the engine out.
            synchronized(strangers) {
                if (strangers.size >= MAX_STRANGERS) runCatching { strangers.removeFirst().close() }
                strangers.addLast(s)
            }
            thread(name = "straw-jsc-req", isDaemon = true) {
                try { runCatching { handle(s) } } finally { known(s) }
            }
        }
    }

    private fun known(s: Socket) { synchronized(strangers) { strangers.remove(s) } }

    private fun handle(s: Socket) = s.use {
        s.soTimeout = 30_000
        val input = BufferedInputStream(s.getInputStream())
        val requestLine = readLine(input)
        val headers = HashMap<String, String>()
        for (n in 0..MAX_HEADERS) {
            val line = readLine(input)
            if (line.isEmpty()) break
            if (n == MAX_HEADERS) return@use
            val i = line.indexOf(':')
            if (i > 0) headers[line.substring(0, i).trim().lowercase()] = line.substring(i + 1).trim()
        }
        val len = headers["content-length"]?.toIntOrNull() ?: -1
        val trusted = tokenMatches(headers["x-straw-token"])
        if (trusted) known(s)
        val (code, out) = when {
            !requestLine.startsWith("POST ") -> 405 to "method not allowed"
            !trusted -> 403 to "forbidden"
            len !in 0..MAX_BODY -> 413 to "bad length"
            else -> try {
                200 to evaluate(String(readBody(input, len), Charsets.UTF_8))
            } catch (t: Throwable) {
                Log.w(TAG, "V8 evaluation failed", t)
                500 to "${t.javaClass.simpleName}: ${t.message}"
            }
        }
        val bytes = out.toByteArray(Charsets.UTF_8)
        s.getOutputStream().apply {
            write(("HTTP/1.1 $code X\r\nContent-Type: text/plain; charset=utf-8\r\n" +
                "Content-Length: ${bytes.size}\r\nConnection: close\r\n\r\n").toByteArray())
            write(bytes)
            flush()
        }
        if (code == 403 || code == 405) {
            // A rejected POST can still have bytes in flight. Send EOF before
            // closing, then drain a bounded body so TCP doesn't reset the reply.
            s.shutdownOutput()
            s.soTimeout = 250
            var remaining = len.coerceIn(0, MAX_BODY)
            val buffer = ByteArray(8192)
            val deadline = System.nanoTime() + 250_000_000L
            while (remaining > 0 && System.nanoTime() < deadline) {
                val count = input.read(buffer, 0, minOf(buffer.size, remaining))
                if (count < 0) break
                remaining -= count
            }
        }
    }

    private fun tokenMatches(given: String?): Boolean =
        given != null && MessageDigest.isEqual(given.toByteArray(), token.toByteArray())

    /** Runs the script with a console.log shim and returns what it printed. */
    private fun evaluate(script: String): String {
        val t0 = System.currentTimeMillis()
        val code = PRELUDE + script + "\n;__out.join('\\n')"
        val used = sandbox ?: throw IOException("JavaScriptSandbox not connected")
        val result = try {
            runIsolate(used, code)
        } catch (t: Throwable) {
            // The sandbox process can die (WebView update, memory): reconnect once, for all who used it.
            Log.w(TAG, "V8 sandbox lost, reconnecting", t)
            val fresh = synchronized(recovery) {
                if (sandbox === used) {
                    runCatching { used.close() }
                    sandbox = connect() ?: throw IOException("JavaScriptSandbox is gone")
                }
                sandbox ?: throw IOException("JavaScriptSandbox is gone")
            }
            runIsolate(fresh, code)
        }
        Log.i(TAG, "V8 solved ${script.length / 1024} KB script in ${System.currentTimeMillis() - t0} ms")
        return result
    }

    private fun runIsolate(sb: JavaScriptSandbox, code: String): String {
        val params = IsolateStartupParameters()
        if (sb.isFeatureSupported(JavaScriptSandbox.JS_FEATURE_ISOLATE_MAX_HEAP_SIZE)) {
            params.maxHeapSizeBytes = MAX_HEAP
        }
        val isolate = sb.createIsolate(params)
        try {
            return isolate.evaluateJavaScriptAsync(code).get()
        } finally {
            isolate.close()
        }
    }

    private fun readBody(input: InputStream, len: Int): ByteArray {
        val body = ByteArray(len)
        var read = 0
        while (read < len) {
            val n = input.read(body, read, len - read)
            if (n < 0) throw IOException("body cut short")
            read += n
        }
        return body
    }

    private fun readLine(input: InputStream): String {
        val sb = StringBuilder()
        while (sb.length < 8192) {
            val c = input.read()
            if (c < 0 || c == '\n'.code) break
            if (c != '\r'.code) sb.append(c.toChar())
        }
        return sb.toString()
    }

    companion object {
        private const val TAG = "Straw"
        const val PLUGIN_ROOT = "ytdlp-plugins"
        const val PLUGIN_ASSET = "straw_jsc.py"
        private const val MAX_BODY = 32 shl 20
        private const val BACKLOG = 64
        private const val MAX_STRANGERS = 16
        private const val MAX_HEADERS = 32
        private const val MAX_HEAP = 512L shl 20
        private val random = SecureRandom()
        private const val PRELUDE =
            "var __out = []; var console = { log: function () { " +
                "__out.push(Array.prototype.join.call(arguments, ' ')); }, " +
                "warn: function () {}, error: function () {}, info: function () {}, debug: function () {} };\n" +
                "if (typeof globalThis.structuredClone !== 'function') { globalThis.structuredClone = " +
                "function (x) { return JSON.parse(JSON.stringify(x)); }; }\n"
    }
}
