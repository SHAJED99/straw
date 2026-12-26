package io.github.shajed99.straw.browser

import android.annotation.SuppressLint
import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.webkit.*
import android.widget.*
import org.json.JSONArray
import java.io.ByteArrayInputStream

/** A user-opened page viewer. No native JavaScript interface, cookie export or automatic downloads. */
class StrawBrowserActivity : Activity() {
    private lateinit var web: WebView
    private lateinit var host: TextView
    private lateinit var hint: TextView
    private lateinit var show: Button
    private lateinit var progress: ProgressBar
    private val sources = linkedMapOf<String, BrowserSource>()
    private var picker: AlertDialog? = null
    @Volatile private var generation = 0
    private var failed = false
    private val mint = Color.rgb(128, 220, 189)
    private val ink = Color.rgb(14, 25, 22)
    private fun dp(n: Int) = (n * resources.displayMetrics.density).toInt()

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        val page = BrowserSource.page(intent.getStringExtra("page")) ?: return finish()
        web = try { WebView(this) } catch (_: Exception) {
            Toast.makeText(this, "Android System WebView is unavailable.", Toast.LENGTH_LONG).show()
            return finish()
        }
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(ink)
            setOnApplyWindowInsetsListener { v, insets ->
                v.setPadding(insets.systemWindowInsetLeft, insets.systemWindowInsetTop,
                    insets.systemWindowInsetRight, insets.systemWindowInsetBottom)
                insets
            }
        }
        fun bar() = LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(8), dp(6), dp(8), dp(6))
        }
        fun tool(icon: Int, description: String, action: () -> Unit) = ImageButton(this).apply {
            setImageResource(icon)
            setColorFilter(mint)
            setBackgroundColor(Color.TRANSPARENT)
            contentDescription = description
            setOnClickListener { action() }
        }
        val top = bar()
        top.addView(tool(android.R.drawable.ic_menu_close_clear_cancel, "Close browser") { finish() }, dp(48), dp(48))
        val address = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        address.addView(TextView(this).apply { text = "STRAW BROWSER"; textSize = 11f; setTextColor(mint) })
        host = TextView(this).apply {
            text = page.host
            textSize = 16f
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.START
            setTextColor(Color.WHITE)
        }
        address.addView(host)
        top.addView(address, LinearLayout.LayoutParams(0, -2, 1f))
        top.addView(tool(android.R.drawable.ic_popup_sync, "Reload page") { web.reload() }, dp(48), dp(48))
        root.addView(top, -1, -2)
        progress = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
            progressTintList = android.content.res.ColorStateList.valueOf(mint)
        }
        root.addView(progress, -1, dp(3))
        root.addView(web, LinearLayout.LayoutParams(-1, 0, 1f))
        val bottom = bar()
        hint = TextView(this).apply {
            setPadding(dp(8), 0, dp(10), 0)
            textSize = 14f
            setTextColor(Color.WHITE)
        }
        bottom.addView(hint, LinearLayout.LayoutParams(0, -2, 1f))
        show = Button(this).apply {
            isAllCaps = false
            setTextColor(ink)
            background = GradientDrawable().apply { setColor(mint); cornerRadius = dp(26).toFloat() }
            setPadding(dp(16), 0, dp(16), 0)
            elevation = dp(4).toFloat()
            setOnClickListener { if (failed) web.reload() else scan(openPicker = true) }
        }
        bottom.addView(show, -2, dp(48))
        root.addView(bottom, -1, -2)
        setContentView(root)
        web.settings.apply {
            allowFileAccess = false
            allowContentAccess = false
            mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
            safeBrowsingEnabled = true
            javaScriptCanOpenWindowsAutomatically = false
            setSupportMultipleWindows(true) // No onCreateWindow handler: discard popups.
            mediaPlaybackRequiresUserGesture = true
            cacheMode = WebSettings.LOAD_NO_CACHE
            javaScriptEnabled = true
        }
        CookieManager.getInstance().setAcceptCookie(false)
        web.importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS
        web.webChromeClient = object : WebChromeClient() {
            override fun onProgressChanged(view: WebView, value: Int) {
                progress.progress = value
                progress.visibility = if (value == 100) View.INVISIBLE else View.VISIBLE
            }
        }
        web.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean =
                BrowserSource.page(request.url.toString()) == null

            override fun onPageStarted(view: WebView, url: String, favicon: Bitmap?) {
                generation++
                picker?.dismiss()
                sources.clear()
                failed = false
                host.text = BrowserSource.page(url)?.host.orEmpty()
                refresh()
            }

            override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse? {
                val id = generation
                val raw = request.url.toString()
                if (BrowserSource.page(raw) == null) {
                    return WebResourceResponse("text/plain", "utf-8", ByteArrayInputStream(byteArrayOf()))
                }
                if (request.method == "GET" && !request.requestHeaders.keys.any { it.equals("Authorization", true) }) {
                    BrowserSource.detect(raw)?.let { source -> runOnUiThread { add(id, source) } }
                }
                return null
            }

            override fun onPageFinished(view: WebView, url: String) {
                if (!failed) scan()
            }

            override fun onReceivedError(view: WebView, request: WebResourceRequest, error: WebResourceError) {
                if (request.isForMainFrame) pageError("Could not load this page. Try reloading.")
            }

            override fun onReceivedHttpError(view: WebView, request: WebResourceRequest, response: WebResourceResponse) {
                if (request.isForMainFrame) pageError("Page unavailable (HTTP ${response.statusCode}).")
            }

            override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean {
                Toast.makeText(this@StrawBrowserActivity, "Web page closed. Try opening it again.", Toast.LENGTH_SHORT).show()
                finish()
                return true
            }
        }
        web.setDownloadListener { url, _, _, _, _ ->
            BrowserSource.detect(url)?.let { add(generation, it) }
        }
        refresh()
        web.loadUrl(page.toString())
    }

    private fun pageError(text: String) {
        failed = true
        generation++
        sources.clear()
        picker?.dismiss()
        refresh()
        hint.text = text
    }

    private fun add(id: Int, source: BrowserSource) {
        if (isFinishing || isDestroyed || failed || generation != id || sources.size >= 32) return
        if (sources.putIfAbsent(source.url, source) == null) refresh()
    }

    // Read only standard media element URLs, including alternatives not loaded by the player.
    private fun scan(openPicker: Boolean = false) {
        val id = generation
        web.evaluateJavascript(
            """[document, ...Array.from(document.querySelectorAll('iframe')).slice(0,8)
                .map(frame => frame.contentDocument).filter(Boolean)]
              .flatMap(doc => Array.from(doc.querySelectorAll('video,video source')).slice(0,32))
              .slice(0,32)
              .filter(e => !e.closest('video').mediaKeys)
              .map(e => (e.src || e.currentSrc || '').slice(0,8193))"""
        ) { json ->
            if (isFinishing || isDestroyed || failed || id != generation) return@evaluateJavascript
            val urls = runCatching { JSONArray(json) }.getOrNull() ?: JSONArray()
            for (i in 0 until minOf(32, urls.length())) {
                BrowserSource.detect(urls.optString(i))?.let { add(id, it) }
            }
            if (openPicker && picker?.isShowing != true) showSources()
        }
    }

    private fun refresh() {
        hint.text = if (sources.isEmpty()) "Play a video to find public sources." else "Choose a source to see formats."
        show.text = if (failed) "Reload" else if (sources.isEmpty()) "Scan page" else "↓  Sources (${sources.size})"
    }

    private fun showSources() {
        if (sources.isEmpty()) {
            hint.text = "No source yet. Some players and protected media are unsupported."
            return
        }
        val items = sources.values.sortedByDescending { it.format in setOf("HLS", "DASH") }
        val labels = items.map { it.label }.toTypedArray()
        picker = AlertDialog.Builder(this)
            .setTitle("Choose a video source")
            .setItems(labels) { _, index ->
                val source = items[index]
                if (sources.containsKey(source.url)) {
                    setResult(RESULT_OK, Intent().putExtra("media", source.url))
                    finish()
                }
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    @Deprecated("Android back navigation")
    override fun onBackPressed() {
        if (web.canGoBack()) web.goBack() else finish()
    }

    override fun onPause() {
        if (::web.isInitialized) web.onPause()
        super.onPause()
    }

    override fun onResume() {
        super.onResume()
        if (::web.isInitialized) web.onResume()
    }

    override fun onDestroy() {
        generation++
        picker?.dismiss()
        if (::web.isInitialized) {
            (web.parent as? ViewGroup)?.removeView(web)
            web.destroy()
        }
        super.onDestroy()
    }
}
