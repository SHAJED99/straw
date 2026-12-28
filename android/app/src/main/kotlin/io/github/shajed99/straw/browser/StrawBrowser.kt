package io.github.shajed99.straw.browser

import android.annotation.SuppressLint
import android.app.Activity
import android.app.AlertDialog
import android.app.Dialog
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.text.InputType
import android.text.TextUtils
import android.view.*
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.webkit.*
import android.widget.*
import androidx.webkit.ProfileStore
import androidx.webkit.WebStorageCompat
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import org.json.JSONArray
import java.io.ByteArrayInputStream
import java.util.UUID

/** Activity-owned window. Hiding it for the Flutter picker keeps the current page alive. */
internal class StrawBrowser(private val owner: Activity) :
    Dialog(owner, android.R.style.Theme_Material_NoActionBar) {
    private val ink = Color.rgb(10, 22, 21)
    private val surface = Color.rgb(29, 46, 43)
    private val mint = Color.rgb(135, 234, 201)
    private val muted = Color.rgb(181, 203, 196)
    private val prefs = owner.getSharedPreferences("browser", 0)
    private val tabs = mutableListOf<Tab>()
    private var current: Tab? = null
    private var complete: ((String?) -> Unit)? = null
    private var overlay: AlertDialog? = null
    private var fullscreen: WebChromeClient.CustomViewCallback? = null
    private var privateProfile: String? = null
    private val profiles by lazy {
        WebViewFeature.isFeatureSupported(WebViewFeature.MULTI_PROFILE) &&
            WebViewFeature.isFeatureSupported(WebViewFeature.DELETE_BROWSING_DATA)
    }
    private fun dp(n: Int) = (n * context.resources.displayMetrics.density).toInt()
    private fun panel(color: Int, radius: Int = 18) = GradientDrawable().apply {
        setColor(color)
        cornerRadius = dp(radius).toFloat()
    }
    private fun row() = LinearLayout(context).apply { gravity = Gravity.CENTER_VERTICAL }
    private fun column() = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
    private fun flex() = LinearLayout.LayoutParams(0, -2, 1f)
    private fun label(title: String, size: Int = 15, tint: Int = Color.WHITE) = TextView(context).apply {
        text = title
        textSize = size.toFloat()
        setTextColor(tint)
        gravity = Gravity.CENTER
    }
    private fun action(title: String, description: String, size: Int = 22, click: () -> Unit) =
        label(title, size, mint).apply {
            contentDescription = description
            minHeight = dp(48)
            isFocusable = true
            setOnClickListener { click() }
        }
    private fun message(value: String) = Toast.makeText(context, value, Toast.LENGTH_SHORT).show()
    private fun dialog(builder: AlertDialog.Builder): AlertDialog {
        overlay?.dismiss()
        return builder.create().also {
            overlay = it
            if (current?.privateTab == true) it.window?.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
            it.show()
        }
    }
    private val root = FrameLayout(context)
    private val layout = column()
    private val top = row()
    private val address = label("", 15).apply {
        maxLines = 1
        ellipsize = TextUtils.TruncateAt.START
        background = panel(surface)
        minHeight = dp(44)
        contentDescription = "Search or enter address"
        setOnClickListener { enterAddress() }
    }
    private val progress = ProgressBar(context, null, android.R.attr.progressBarStyleHorizontal)
    private val stage = FrameLayout(context)
    private val media = row()
    private val hint = label("", 13, muted)
    private val sourcesButton = action("Scan page", "Download video", 14) { current?.pick() }
    private val tabCount = action("1", "Tabs", 16) { tabsMenu() }
    private val back = action("‹", "Back", 34) { onBackPressed() }
    private val forward = action("›", "Forward", 34) { current?.let { if (it.web.canGoForward()) it.web.goForward() } }

    init {
        window?.apply {
            statusBarColor = ink
            navigationBarColor = ink
            setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
        }
        root.setBackgroundColor(ink)
        root.setOnApplyWindowInsetsListener { v, insets ->
            v.setPadding(insets.systemWindowInsetLeft, insets.systemWindowInsetTop,
                insets.systemWindowInsetRight, insets.systemWindowInsetBottom)
            insets
        }
        root.addView(layout, -1, -1)
        top.setPadding(dp(10), dp(6), 0, dp(6))
        top.addView(address, flex())
        top.addView(action("↻", "Reload") { current?.web?.reload() }, dp(50), dp(46))
        layout.addView(top)
        progress.progressTintList = android.content.res.ColorStateList.valueOf(mint)
        layout.addView(progress, -1, dp(2))
        layout.addView(stage, LinearLayout.LayoutParams(-1, 0, 1f))
        media.setPadding(dp(8), dp(6), dp(10), dp(6))
        media.addView(hint, flex())
        sourcesButton.setPadding(dp(16), 0, dp(16), 0)
        sourcesButton.background = panel(mint, 24)
        sourcesButton.setTextColor(ink)
        media.addView(sourcesButton)
        layout.addView(media)
        val bar = row()
        bar.setBackgroundColor(surface)
        listOf(back, forward, action("⌂", "Home", 27) { current?.let { it.returnFromHome = !it.home || it.returnFromHome; display(it, true) } },
            action("☰", "Menu") { menu() }, action("↓", "Downloads", 26) { leave("downloads") },
            tabCount).forEach { bar.addView(it, flex()) }
        tabCount.setOnLongClickListener { newTab(current?.privateTab == true); true }
        layout.addView(bar, -1, dp(56))
        setContentView(root)
        setCanceledOnTouchOutside(false)
        if (profiles) {
            val store = ProfileStore.getInstance()
            store.allProfileNames.filter { it.startsWith("straw-private-") }.forEach {
                runCatching { store.deleteProfile(it) }
            }
        }
    }

    fun open(page: String?, result: (String?) -> Unit) {
        show()
        window?.setLayout(-1, -1)
        if (tabs.isEmpty() || page != null) newTab(false, page)
        complete = result
        resumePage()
    }

    private fun leave(value: String?) {
        exitFull()
        overlay?.dismiss()
        pausePage()
        dismiss()
        val callback = complete
        complete = null
        callback?.invoke(value)
    }

    fun pausePage() {
        current?.pause()
    }
    fun resumePage() {
        if (isShowing && current?.home == false) current?.web?.onResume()
    }
    fun dispose() {
        leave(null)
        stage.removeAllViews()
        tabs.forEach { it.destroy() }
        tabs.clear()
        current = null
        clearPrivate()
    }

    private fun clearPrivate() {
        val name = privateProfile ?: return
        privateProfile = null
        val store = ProfileStore.getInstance()
        val storage = store.getOrCreateProfile(name).webStorage
        WebStorageCompat.deleteBrowsingData(storage) { runCatching { store.deleteProfile(name) } }
    }

    private fun newTab(secret: Boolean, page: String? = null) {
        if (secret && !profiles) {
            message("Private tabs require a newer Android System WebView.")
            return
        }
        if (tabs.size >= 12) {
            message("Close a tab before opening another.")
            return
        }
        val tab = Tab(secret)
        tabs.add(tab)
        display(tab, page == null)
        if (page != null) navigate(page)
    }

    private fun close(tab: Tab) {
        if (!tabs.remove(tab)) return
        if (tab === current) {
            exitFull()
            stage.removeAllViews()
            current = null
        }
        tab.destroy()
        if (tabs.none { it.privateTab }) clearPrivate()
        if (tabs.isEmpty()) newTab(false) else display(current ?: tabs.last())
    }

    private fun display(tab: Tab, home: Boolean = tab.home) {
        exitFull()
        current?.let {
            if (!it.home && it.web.width > 0 && !it.privateTab) it.snapshot()
            it.pause()
        }
        stage.removeAllViews()
        current = tab
        tab.home = home
        if (!home) tab.returnFromHome = false
        if (tab.privateTab) window?.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        else window?.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
        if (home) stage.addView(startPage(tab), -1, -1)
        else {
            stage.addView(tab.web, -1, -1)
            tab.web.onResume()
        }
        refresh()
    }

    private fun refresh() {
        val tab = current ?: return
        val web = tab.web
        val host = BrowserSource.page(web.url)?.host ?: "Loading…"
        address.text = (if (tab.privateTab) "Private  ·  " else "") + host
        top.visibility = if (tab.home) View.GONE else View.VISIBLE
        progress.visibility = if (tab.home || web.progress == 100) View.GONE else View.VISIBLE
        progress.progress = web.progress
        tabCount.text = "▢  ${tabs.size}"
        media.visibility = if (tab.home) View.GONE else View.VISIBLE
        val count = tab.sources.size
        hint.text = tab.error ?: if (count == 0) "Play a video to find sources" else "Hold a video to save it"
        sourcesButton.text = when {
            tab.error != null -> "Reload"
            count == 0 -> "Scan page"
            else -> "↓  Sources ($count)"
        }
        back.alpha = if (!tab.home || web.url != null) 1f else .5f
        forward.isEnabled = !tab.home && web.canGoForward()
        forward.alpha = if (forward.isEnabled) 1f else .35f
    }

    @Deprecated("Dialog back")
    override fun onBackPressed() {
        val tab = current ?: return leave(null)
        when {
            fullscreen != null -> exitFull()
            overlay?.isShowing == true -> overlay?.dismiss()
            tab.home && tab.returnFromHome -> display(tab, false)
            !tab.home && tab.web.canGoBack() -> tab.web.goBack()
            !tab.home -> display(tab, true)
            else -> leave("downloads")
        }
    }

    private fun saved(key: String): List<String> {
        val data = runCatching { JSONArray(prefs.getString(key, "[]")) }.getOrNull() ?: return emptyList()
        return (0 until data.length()).map { data.optString(it) }.filter { BrowserSource.page(it) != null }
    }
    private fun remember(key: String, url: String, remove: Boolean = false) {
        if (current?.privateTab != false || BrowserSource.page(url) == null) return
        val entries = saved(key).toMutableList()
        entries.remove(url)
        if (!remove) entries.add(0, url)
        prefs.edit().putString(key, JSONArray(entries.take(100)).toString()).apply()
    }
    private fun startPage(tab: Tab): View {
        val body = column().apply { setPadding(dp(22), dp(24), dp(22), dp(24)) }
        body.addView(label(if (tab.privateTab) "PRIVATE TAB" else "STRAW BROWSER", 12, mint))
        body.addView(ImageView(context).apply {
            setImageResource(owner.applicationInfo.icon)
            setPadding(0, dp(26), 0, dp(12))
        }, -1, dp(112))
        body.addView(label("Straw", 36).apply { setTypeface(typeface, Typeface.BOLD) })
        body.addView(action("⌕    Search or enter address", "Search or enter address", 16) {
            enterAddress()
        }.apply {
            background = panel(surface, 32)
            minHeight = dp(60)
        }, LinearLayout.LayoutParams(-1, -2).apply { setMargins(0, dp(26), 0, dp(14)) })
        if (tab.privateTab) {
            body.addView(label("History is off. Close all private tabs to clear site data. Downloads stay in your Library.", 14, muted))
        } else {
            body.addView(label("Favorites", 17).apply { gravity = Gravity.START; setPadding(0, dp(20), 0, dp(10)) })
            val entries = saved("bookmarks").take(6)
            if (entries.isEmpty()) body.addView(label("Bookmark a page from the menu to see it here.", 14, muted))
            entries.forEach { url ->
                body.addView(action(BrowserSource.page(url)!!.host, url, 16) { navigate(url) }.apply {
                    gravity = Gravity.START
                    maxLines = 1
                    ellipsize = TextUtils.TruncateAt.END
                })
            }
            body.addView(action("＋  New private tab", "New private tab", 15) { newTab(true) })
        }
        body.addView(action("Switch to Video Download", "Switch to Video Download", 15) { leave("video") })
        return ScrollView(context).apply { addView(body) }
    }

    private fun enterAddress() {
        val initial = current?.takeUnless { it.home }?.web?.url.orEmpty()
        val field = EditText(context).apply {
            hint = "Search Google or type a URL"
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
            imeOptions = EditorInfo.IME_ACTION_GO or EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING
            setSingleLine()
            setText(initial)
            selectAll()
        }
        val box = dialog(AlertDialog.Builder(context).setTitle("Search or enter address")
            .setView(field).setPositiveButton("Go", null).setNegativeButton("Cancel", null))
        fun submit() {
            val url = BrowserSource.address(field.text.toString())
            if (url == null) field.error = "Use a public HTTPS address."
            else {
                box.dismiss()
                navigate(url)
            }
        }
        box.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener { submit() }
        field.setOnEditorActionListener { _, _, _ -> submit(); true }
        field.requestFocus()
        field.postDelayed({ if (box.isShowing) context.getSystemService(InputMethodManager::class.java)
            .showSoftInput(field, InputMethodManager.SHOW_IMPLICIT) }, 180)
    }

    private fun navigate(url: String) {
        if (BrowserSource.page(url) == null) return message("Only public HTTPS pages are supported.")
        val tab = current ?: return
        if (tab.home) display(tab, false)
        tab.web.loadUrl(url)
    }

    private fun tabsMenu() {
        val active = current ?: return
        if (!active.home) active.snapshot()
        val body = column()
        val bar = row()
        bar.addView(action("＋  New tab", "New tab", 15) { overlay?.dismiss(); newTab(false) }, flex())
        bar.addView(action("＋  Private", "New private tab", 15) { overlay?.dismiss(); newTab(true) }, flex())
        body.addView(bar)
        for (tab in tabs.sortedBy { it.privateTab }) {
            val line = row().apply { setPadding(dp(10), dp(6), dp(10), dp(6)) }
            if (tab == active) line.background = panel(surface)
            val title = if (tab.privateTab) "Private tab" else if (tab.home) "Start page"
                else tab.web.title ?: tab.web.url.orEmpty()
            if (tab.preview != null && !tab.privateTab && !tab.home) {
                line.addView(ImageView(context).apply { setImageBitmap(tab.preview) }, dp(72), dp(78))
            }
            line.addView(label(title).apply {
                maxLines = 2
                ellipsize = TextUtils.TruncateAt.END
                minHeight = dp(52)
            }, flex())
            line.addView(action("×", "Close tab") { overlay?.dismiss(); close(tab) }, dp(48), dp(48))
            line.setOnClickListener { overlay?.dismiss(); display(tab) }
            body.addView(line)
        }
        dialog(AlertDialog.Builder(context).setTitle("Tabs").setView(ScrollView(context).apply { addView(body) }))
    }

    private fun savedMenu(key: String) {
        val items = saved(key)
        val title = if (key == "history") "History" else "Bookmarks"
        if (items.isEmpty()) return message("No saved pages yet.")
        dialog(AlertDialog.Builder(context).setTitle(title)
            .setItems(items.map { it.substringBefore('?').take(110) }.toTypedArray()) { _, i -> navigate(items[i]) }
            .setNegativeButton("Close", null).setNeutralButton("Clear") { _, _ ->
                dialog(AlertDialog.Builder(context).setMessage("Clear all ${title.lowercase()}?")
                    .setPositiveButton("Clear") { _, _ ->
                        prefs.edit().remove(key).apply()
                        if (key == "history") tabs.forEach { it.web.clearHistory() }
                        current?.takeIf { it.home }?.let { display(it) }
                    }.setNegativeButton("Cancel", null))
            })
    }

    private fun menu() {
        val tab = current ?: return
        val web = tab.web
        val items = linkedMapOf<String, () -> Unit>()
        if (!tab.home) {
            val url = web.url.orEmpty()
            if (!tab.privateTab) {
                val exists = url in saved("bookmarks")
                items[if (exists) "Remove bookmark" else "Bookmark page"] = {
                    remember("bookmarks", url, exists)
                    message(if (exists) "Bookmark removed" else "Bookmark saved")
                }
            }
            items["Find on page"] = {
                val field = EditText(context).apply { hint = "Find text"; setSingleLine() }
                val box = dialog(AlertDialog.Builder(context).setView(field)
                    .setPositiveButton("Next", null).setNeutralButton("Previous", null).setNegativeButton("Done", null))
                var last = ""
                fun find(next: Boolean) {
                    val query = field.text.toString()
                    if (last == query) web.findNext(next)
                    else { last = query; web.findAllAsync(query) }
                }
                box.getButton(-1).setOnClickListener { find(true) }
                box.getButton(-3).setOnClickListener { find(false) }
                box.setOnDismissListener { web.clearMatches() }
            }
            items[if (tab.desktop) "Mobile site" else "Desktop site"] = {
                tab.desktop = !tab.desktop
                web.settings.apply {
                    userAgentString = if (tab.desktop) tab.mobileUA.replace(Regex("Linux; Android[^)]*"), "X11; Linux x86_64")
                        .replace(" Mobile", "") else tab.mobileUA
                    useWideViewPort = tab.desktop
                    loadWithOverviewMode = tab.desktop
                }
                web.reload()
            }
            if (!tab.privateTab) items["Share page"] = {
                owner.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).apply {
                    type = "text/plain"
                    putExtra(Intent.EXTRA_TEXT, url)
                }, "Share page"))
            }
        }
        if (!tab.privateTab) {
            items["Bookmarks"] = { savedMenu("bookmarks") }
            items["History"] = { savedMenu("history") }
        }
        items["Library"] = { leave("library") }
        items["Settings"] = { leave("settings") }
        items["Video Download mode"] = { leave("video") }
        dialog(AlertDialog.Builder(context).setItems(items.keys.toTypedArray()) { _, i -> items.values.elementAt(i)() })
    }

    private fun exitFull() {
        val callback = fullscreen ?: return
        fullscreen = null
        root.removeViews(1, root.childCount - 1)
        layout.visibility = View.VISIBLE
        callback.onCustomViewHidden()
    }

    private fun full(view: View, callback: WebChromeClient.CustomViewCallback) {
        if (fullscreen != null) return callback.onCustomViewHidden()
        fullscreen = callback
        layout.visibility = View.GONE
        root.addView(view, -1, -1)
        val tools = row().apply {
            background = panel(0xdd102b26.toInt())
            addView(action("×", "Exit full screen") { exitFull() }, dp(48), dp(48))
            addView(action("↓  Download", "Download video", 14) { current?.pick() }, dp(112), dp(48))
        }
        root.addView(tools, FrameLayout.LayoutParams(-2, -2, Gravity.TOP or Gravity.END).apply {
            setMargins(0, dp(12), dp(12), 0)
        })
    }

    @SuppressLint("SetJavaScriptEnabled", "ClickableViewAccessibility")
    private inner class Tab(val privateTab: Boolean) {
        val web = WebView(context)
        val mobileUA: String
        val sources = linkedMapOf<String, BrowserSource>()
        var desktop = false
        var home = true
        var returnFromHome = false
        var error: String? = null
        var preview: Bitmap? = null
        @Volatile private var generation = 0
        private var x = 0f
        private var y = 0f

        init {
            if (privateTab) {
                val profile = privateProfile ?: "straw-private-${UUID.randomUUID()}".also { privateProfile = it }
                WebViewCompat.setProfile(web, profile)
                WebViewCompat.getProfile(web).cookieManager.setAcceptCookie(false)
            } else CookieManager.getInstance().setAcceptCookie(false)
            mobileUA = web.settings.userAgentString
            web.settings.apply {
                allowFileAccess = false
                allowContentAccess = false
                mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
                safeBrowsingEnabled = true
                javaScriptCanOpenWindowsAutomatically = false
                setSupportMultipleWindows(true)
                mediaPlaybackRequiresUserGesture = true
                cacheMode = WebSettings.LOAD_NO_CACHE
                domStorageEnabled = true
                javaScriptEnabled = true
                builtInZoomControls = true
                displayZoomControls = false
            }
            web.importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS
            web.setOnTouchListener { _, event ->
                if (event.actionMasked == MotionEvent.ACTION_DOWN) { x = event.x; y = event.y }
                false
            }
            web.setOnLongClickListener {
                val hit = web.hitTestResult
                val link = hit.extra?.let { BrowserSource.detect(it) }
                if (link != null) {
                    add(generation, link)
                    pick()
                    true
                } else if (hit.type == WebView.HitTestResult.UNKNOWN_TYPE) {
                    scan(true, true)
                    true
                } else false
            }
            web.webChromeClient = object : WebChromeClient() {
                override fun onProgressChanged(view: WebView, value: Int) {
                    if (current === this@Tab) refresh()
                }
                override fun onShowCustomView(view: View, callback: CustomViewCallback) {
                    if (current === this@Tab && !home && isShowing) full(view, callback)
                    else callback.onCustomViewHidden()
                }
                override fun onHideCustomView() { if (current === this@Tab) exitFull() }
            }
            web.webViewClient = object : WebViewClient() {
                override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest) =
                    BrowserSource.page(request.url.toString()) == null

                override fun onPageStarted(view: WebView, url: String, favicon: Bitmap?) {
                    resetPage()
                }

                override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse? {
                    val id = generation
                    val raw = request.url.toString()
                    if (BrowserSource.page(raw) == null) {
                        return WebResourceResponse("text/plain", "utf-8", ByteArrayInputStream(byteArrayOf()))
                    }
                    if (request.method == "GET" && request.requestHeaders.keys.none { it.equals("Authorization", true) }) {
                        BrowserSource.detect(raw)?.let { source -> owner.runOnUiThread { add(id, source) } }
                    }
                    return null
                }
                override fun onPageFinished(view: WebView, url: String) {
                    if (error != null || url != web.url || this@Tab !in tabs) return
                    if (!privateTab && current === this@Tab) remember("history", url)
                    scan()
                    val id = generation
                    web.postDelayed({
                        if (this@Tab in tabs && current === this@Tab && id == generation && !home) scan()
                    }, 1500)
                }
                override fun onReceivedError(view: WebView, request: WebResourceRequest, err: WebResourceError) {
                    if (request.isForMainFrame) resetPage("Could not load page.")
                }
                override fun onReceivedHttpError(view: WebView, request: WebResourceRequest, response: WebResourceResponse) {
                    if (request.isForMainFrame) resetPage("Page unavailable (HTTP ${response.statusCode}).")
                }
                override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean {
                    message("Page closed. Try opening it again.")
                    close(this@Tab)
                    return true
                }
            }
            web.setDownloadListener { url, _, _, _, _ ->
                BrowserSource.detect(url)?.let { add(generation, it) }
            }
        }

        fun resetPage(problem: String? = null) {
            generation++
            sources.clear()
            error = problem
            if (current === this) {
                overlay?.dismiss()
                refresh()
            }
        }
        fun pause() {
            if (!home) web.evaluateJavascript("""
                [document, ...Array.from(document.querySelectorAll('iframe')).slice(0,8)
                  .map(f=>f.contentDocument).filter(Boolean)].forEach(d=>
                    d.querySelectorAll('video,audio').forEach(v=>v.pause()))
            """, null)
            web.onPause()
        }
        fun destroy() {
            generation++
            web.destroy()
            preview = null
        }
        fun snapshot() {
            if (privateTab || web.width <= 0 || web.height <= 0) return
            val bitmap = Bitmap.createBitmap(160, 180, Bitmap.Config.RGB_565)
            val scale = 160f / web.width
            web.draw(Canvas(bitmap).apply { scale(scale, scale); translate(-web.scrollX.toFloat(), -web.scrollY.toFloat()) })
            preview = bitmap
        }
        private fun add(id: Int, source: BrowserSource) {
            if (this !in tabs || error != null || generation != id || sources.size >= 32) return
            if (sources.putIfAbsent(source.url, source) == null && current === this) refresh()
        }
        fun pick() {
            if (error != null) web.reload() else scan(true)
        }
        private fun scan(choose: Boolean = false, pressed: Boolean = false) {
            val id = generation
            val px = x / web.width.coerceAtLeast(1)
            val py = y / web.height.coerceAtLeast(1)
            web.evaluateJavascript("""
                (() => {
                  const docs = [document, ...Array.from(document.querySelectorAll('iframe')).slice(0,8)
                    .map(f=>f.contentDocument).filter(Boolean)];
                  const videos = docs.flatMap(d=>Array.from(d.querySelectorAll('video')).slice(0,32));
                  let target = null;
                  if ($pressed) {
                    let x = $px * visualViewport.width, y = $py * visualViewport.height;
                    let el = document.elementFromPoint(x,y);
                    if (el?.contentDocument) {
                      const rect = el.getBoundingClientRect();
                      el = el.contentDocument.elementFromPoint(x-rect.left,y-rect.top);
                    }
                    target = el?.closest('video');
                    if (!target && el?.ownerDocument) {
                      const matches = videos.filter(v=>{
                        const r=v.getBoundingClientRect();
                        return v.ownerDocument===el.ownerDocument && x>=r.left && x<=r.right && y>=r.top && y<=r.bottom;
                      });
                      if (matches.length===1) target=matches[0];
                    }
                    if (!target && el?.tagName!=='IFRAME') return ['miss'];
                  }
                  const selection = target ? [target] : videos;
                  if (target?.mediaKeys) return ['protected'];
                  const links = selection.filter(v=>!v.mediaKeys).flatMap(v=>[v.currentSrc,v.src,
                     ...Array.from(v.querySelectorAll('source')).slice(0,32).map(s=>s.src)]);
                  return [target?'target':'all', ...links.filter(Boolean).slice(0,32).map(s=>s.slice(0,8193))];
                })()
            """) { json ->
                if (this !in tabs || id != generation || error != null) return@evaluateJavascript
                val data = runCatching { JSONArray(json) }.getOrNull() ?: JSONArray()
                val scope = data.optString(0)
                val found = (1 until minOf(33, data.length())).mapNotNull {
                    BrowserSource.detect(data.optString(it))
                }.distinctBy { it.url }
                found.forEach { add(id, it) }
                if (!choose || current !== this || home || !isShowing || scope == "miss") return@evaluateJavascript
                if (scope == "protected") return@evaluateJavascript message("Protected video is unsupported.")
                val items = if (scope == "target" && found.isNotEmpty()) found
                    else sources.values.sortedByDescending { it.format in setOf("HLS", "DASH") }
                if (items.isEmpty()) return@evaluateJavascript message("Play the video first. Some players and protected videos are unsupported.")
                val labels = items.map { it.label }.toTypedArray()
                val box = AlertDialog.Builder(context).setTitle("Download video")
                    .setNegativeButton("Cancel", null)
                if (privateTab) box.setCustomTitle(label("Downloads remain in the queue, Library and saved folder.", 15, mint)
                    .apply { setPadding(dp(20), dp(20), dp(20), dp(8)) })
                dialog(box.setItems(labels) { _, index ->
                    if (current === this && generation == id && !home) {
                        val source = BrowserSource.detect(items[index].url) ?: return@setItems
                        leave(source.url)
                    }
                })
            }
        }
    }
}
