package io.github.shajed99.straw.spike

import android.content.Context
import android.util.Log
import androidx.javascriptengine.IsolateStartupParameters
import androidx.javascriptengine.JavaScriptIsolate
import androidx.javascriptengine.JavaScriptSandbox
import java.io.BufferedInputStream
import java.io.File
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.security.SecureRandom
import kotlin.concurrent.thread

/**
 * Spike S-08: solve yt-dlp's YouTube JS challenges in V8 (WebView's
 * JavaScriptSandbox) instead of QuickJS. yt-dlp loads the `strawv8` plugin
 * below, which POSTs the solver script to this loopback server.
 */
object JscBridge {
    private const val TAG = "STRAW_SPIKE"
    private var server: ServerSocket? = null
    private var sandbox: JavaScriptSandbox? = null
    var port = 0; private set
    var token = ""; private set

    @Synchronized
    fun start(ctx: Context): Boolean {
        if (server != null) return true
        if (!JavaScriptSandbox.isSupported()) {
            Log.i(TAG, "S08 JavaScriptSandbox not supported on this WebView")
            return false
        }
        val t = System.currentTimeMillis()
        val sb = JavaScriptSandbox.createConnectedInstanceAsync(ctx.applicationContext).get()
        sandbox = sb
        Log.i(TAG, "S08 sandbox connected in ${System.currentTimeMillis() - t} ms; " +
            "noTxLimit=${sb.isFeatureSupported(JavaScriptSandbox.JS_FEATURE_EVALUATE_WITHOUT_TRANSACTION_LIMIT)} " +
            "maxHeap=${sb.isFeatureSupported(JavaScriptSandbox.JS_FEATURE_ISOLATE_MAX_HEAP_SIZE)}")
        token = (1..4).joinToString("") { "%08d".format(SecureRandom().nextInt(100_000_000)) }
        val ss = ServerSocket(0, 8, InetAddress.getByName("127.0.0.1"))
        server = ss
        port = ss.localPort
        thread(name = "jsc-bridge", isDaemon = true) {
            while (!ss.isClosed) {
                val s = runCatching { ss.accept() }.getOrNull() ?: break
                thread(isDaemon = true) { handle(s) }
            }
        }
        return true
    }

    private fun handle(s: Socket) = s.use {
        val input = BufferedInputStream(s.getInputStream())
        val headers = mutableMapOf<String, String>()
        readLine(input)  // request line
        while (true) {
            val line = readLine(input)
            if (line.isEmpty()) break
            val i = line.indexOf(':')
            if (i > 0) headers[line.substring(0, i).trim().lowercase()] = line.substring(i + 1).trim()
        }
        val len = headers["content-length"]?.toIntOrNull() ?: 0
        val body = ByteArray(len)
        var read = 0
        while (read < len) {
            val n = input.read(body, read, len - read)
            if (n < 0) break
            read += n
        }
        val (code, out) = if (headers["x-straw-token"] != token) {
            403 to "forbidden"
        } else try {
            200 to evaluate(String(body, Charsets.UTF_8))
        } catch (e: Exception) {
            Log.e(TAG, "S08 evaluate failed", e)
            500 to "${e.javaClass.simpleName}: ${e.message}"
        }
        val bytes = out.toByteArray(Charsets.UTF_8)
        s.getOutputStream().apply {
            write(("HTTP/1.1 $code X\r\nContent-Type: text/plain; charset=utf-8\r\n" +
                "Content-Length: ${bytes.size}\r\nConnection: close\r\n\r\n").toByteArray())
            write(bytes)
            flush()
        }
    }

    private fun readLine(input: BufferedInputStream): String {
        val sb = StringBuilder()
        while (true) {
            val c = input.read()
            if (c < 0 || c == '\n'.code) break
            if (c != '\r'.code) sb.append(c.toChar())
        }
        return sb.toString()
    }

    /** Runs the yt-dlp solver script and returns what it printed with console.log. */
    private fun evaluate(script: String): String {
        val t = System.currentTimeMillis()
        val sb = sandbox!!
        val params = IsolateStartupParameters()
        if (sb.isFeatureSupported(JavaScriptSandbox.JS_FEATURE_ISOLATE_MAX_HEAP_SIZE)) {
            params.maxHeapSizeBytes = 512L shl 20
        }
        val isolate: JavaScriptIsolate = sb.createIsolate(params)
        try {
            val code = "var __out = []; var console = { log: function () { " +
                "__out.push(Array.prototype.join.call(arguments, ' ')); }, " +
                "warn: function () {}, error: function () {}, info: function () {}, debug: function () {} };\n" +
                "if (typeof globalThis.structuredClone !== 'function') { globalThis.structuredClone = " +
                "function (x) { return JSON.parse(JSON.stringify(x)); }; }\n" +
                script + "\n;__out.join('\\n')"
            val result = isolate.evaluateJavaScriptAsync(code).get()
            Log.i(TAG, "S08 V8 solved ${script.length / 1024} KB script in ${System.currentTimeMillis() - t} ms")
            return result
        } finally {
            isolate.close()
        }
    }

    /** Writes the yt-dlp plugin and returns the extra yt-dlp arguments that enable it. */
    fun ytDlpArgs(ctx: Context): List<String> {
        val root = File(ctx.filesDir, "ytdlp-plugins")
        File(root, "straw/yt_dlp_plugins/extractor").apply { mkdirs() }
            .resolve("straw_jsc.py").writeText(PLUGIN)
        return listOf(
            "--plugin-dirs", root.absolutePath,
            "--extractor-args", "youtube-strawv8:port=$port;token=$token",
        )
    }

    private val PLUGIN = """
        |# Straw: solve YouTube JS challenges in Android's V8 (JavaScriptSandbox).
        |import urllib.request
        |
        |from yt_dlp.extractor.youtube.jsc._builtin.ejs import EJSBaseJCP
        |from yt_dlp.extractor.youtube.jsc.provider import (
        |    JsChallengeProviderError,
        |    register_preference,
        |    register_provider,
        |)
        |from yt_dlp.extractor.youtube.pot._provider import configuration_arg
        |
        |
        |@register_provider
        |class StrawV8JCP(EJSBaseJCP):
        |    PROVIDER_NAME = 'strawv8'
        |    JS_RUNTIME_NAME = 'strawv8'
        |    PROVIDER_VERSION = '0.1.0'
        |    BUG_REPORT_LOCATION = 'https://github.com/SHAJED99/straw/issues'
        |    # Cache the parsed player per player URL (needs --cache-dir); yt-dlp
        |    # turns this off for its own runtimes because the files are large.
        |    _ENABLE_PREPROCESSED_PLAYER_CACHE = True
        |
        |    def _cfg(self, key):
        |        args = self.ie.get_param('extractor_args', {}).get('youtube-strawv8', {})
        |        return configuration_arg(args, key, [None])[0]
        |
        |    def is_available(self):
        |        return bool(self._cfg('port')) and self._available
        |
        |    def _run_js_runtime(self, stdin):
        |        req = urllib.request.Request(
        |            f'http://127.0.0.1:{self._cfg("port")}/',
        |            data=stdin.encode('utf-8'),
        |            headers={'X-Straw-Token': self._cfg('token'), 'Content-Type': 'text/plain'},
        |            method='POST')
        |        try:
        |            with urllib.request.urlopen(req, timeout=60) as resp:
        |                return resp.read().decode('utf-8')
        |        except Exception as e:
        |            raise JsChallengeProviderError(f'Straw V8 bridge failed: {e}') from e
        |
        |
        |@register_preference(StrawV8JCP)
        |def preference(provider, requests):
        |    return 1000
        |""".trimMargin()
}
