package io.github.shajed99.straw.browser

import android.app.Activity
import android.app.AlertDialog
import android.app.Dialog
import android.content.Intent
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.text.InputType
import android.text.TextUtils
import android.view.*
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.webkit.*
import android.widget.*
import androidx.webkit.WebStorageCompat
import androidx.webkit.WebViewFeature

/** Blocks or allows screenshots, screen recording and mirroring of this window. */
internal fun Window.blockCapture(block: Boolean) =
    if (block) addFlags(WindowManager.LayoutParams.FLAG_SECURE) else clearFlags(WindowManager.LayoutParams.FLAG_SECURE)

/** Activity-owned window. Hiding it for the Flutter picker keeps the current page alive. */
internal class StrawBrowser(private val owner: Activity,
    private val dark: () -> Boolean,
    /** The user lets screenshots, recording and mirroring show private tabs. */
    private val showPrivate: () -> Boolean = { false },
    private val channel: io.flutter.plugin.common.MethodChannel? = null,
    private val folderPicker: ((Result<io.github.shajed99.straw.bridge.FolderPick?>) -> Unit) -> Unit = { it(Result.success(null)) },
) :
    Dialog(owner, BrowserColors.window(dark())), TabHost, Browser {
    private var palette = BrowserColors(owner, dark())
    private val ink get() = palette.page
    private val surface get() = palette.surface
    private val mint get() = palette.accent
    private val muted get() = palette.muted
    private val store = BrowserStore(owner.getSharedPreferences("browser", 0))
    private val session: BrowserSession by lazy {
        BrowserSession(context, store, this, channel != null, ::message, ::display) { exitFull(); if (!it.home) activeDialog?.dismiss() }
    }
    private val tabs get() = session.tabs
    override val current get() = session.current
    private var complete: ((Any?) -> Unit)? = null
    private var activeDialog: Dialog? = null
    private var fullscreen: WebChromeClient.CustomViewCallback? = null
    private fun dp(n: Int) = (n * context.resources.displayMetrics.density).toInt()
    private fun panel(color: Int, radius: Int = 18) = GradientDrawable().apply {
        setColor(color)
        cornerRadius = dp(radius).toFloat()
    }
    private fun row() = LinearLayout(context).apply { gravity = Gravity.CENTER_VERTICAL }
    private fun column() = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
    private fun flex() = LinearLayout.LayoutParams(0, -2, 1f)
    private fun label(title: String, size: Int = 15, tint: Int = palette.text) = TextView(context).apply {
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
            foreground = palette.ripple(24)
            setOnClickListener { click() }
        }
    /** The main button of a view: accent colour, fully rounded. */
    private fun TextView.filled(radius: Int = 24) = apply {
        background = panel(mint, radius)
        foreground = palette.ripple(radius, palette.onAccent)
        setTextColor(palette.onAccent)
    }
    override fun message(value: String) = Toast.makeText(context, value, Toast.LENGTH_SHORT).show()
    private fun dialog(builder: AlertDialog.Builder): AlertDialog {
        activeDialog?.dismiss()
        return builder.create().also {
            activeDialog = it
            it.window?.blockCapture(current?.privateTab == true && !showPrivate())
            it.show()
        }
    }
    /** Keeps a dialog's field away from the dialog's edges. */
    private fun inset(field: View, note: View? = null) = column().apply {
        setPadding(dp(20), dp(16), dp(20), dp(4))
        addView(field, -1, -2)
        if (note != null) addView(note, -1, -2)
    }
    private val root = FrameLayout(context)
    private val layout = column()
    private val top = row()
    private var address = addressField()
    private fun addressField() = toolbarInput().apply {
        setOnFocusChangeListener { _, focused ->
            if (focused) {
                setText(current?.web?.url.orEmpty())
                selectAll()
            } else refresh()
        }
    }
    private val reload = icon("reload","Reload") {
        current?.web?.let { if (it.progress < 100) it.stopLoading() else it.reload() }
    }
    private val bar = row()
    private val progress = ProgressBar(context, null, android.R.attr.progressBarStyleHorizontal)
    private val stage = FrameLayout(context)
    private val media = row()
    private val hint = label("", 13)
    private val unreachable = column().apply {
        gravity = Gravity.CENTER
        setPadding(dp(28), dp(28), dp(28), dp(28))
        visibility = View.GONE
    }
    private val sourcesButton = action("Find video", "Find video on this page", 14) { current?.pick() }
    private val badge = label("", 11).apply {
        gravity = Gravity.CENTER
        visibility = View.GONE
    }
    private val menuButton = icon("menu", "Menu") { menu() }
    override fun showCount(count: Int, first: Running?) {
        badge.visibility = if (count > 0) View.VISIBLE else View.GONE
        badge.text = if (count > 99) "99+" else count.toString()
        menuButton.contentDescription = if (count > 0) "Menu, $count active downloads" else "Menu"
    }
    private val tabCount = action("1","Tabs",13) { tabsMenu() }
    private val back = icon("back","Back") { onBackPressed() }
    private val forward = icon("forward","Forward") {
        current?.let {
            if (it.home && it.returnFromHome) session.select(it, false)
            else if (!it.home && it.web.canGoForward()) it.web.goForward()
        }
    }
    private val tabFrame = ImageView(context).apply { scaleType = ImageView.ScaleType.CENTER }

    /** Colours the views that live as long as the window. The others are built when they open. */
    private fun paint() {
        window?.apply {
            statusBarColor = ink
            navigationBarColor = ink
            androidx.core.view.WindowCompat.getInsetsController(this, decorView).apply {
                isAppearanceLightStatusBars = !palette.dark
                isAppearanceLightNavigationBars = !palette.dark
            }
        }
        root.setBackgroundColor(ink)
        progress.progressTintList = android.content.res.ColorStateList.valueOf(mint)
        hint.setTextColor(palette.text)
        sourcesButton.filled()
        badge.background = panel(mint, 12)
        badge.setTextColor(palette.onAccent)
        bar.setBackgroundColor(palette.bar)
        for (button in listOf(back, forward, menuButton, reload)) button.background = palette.ripple(null)
        back.setImageDrawable(glyph("back"))
        forward.setImageDrawable(glyph("forward"))
        menuButton.setImageDrawable(glyph("menu"))
        tabFrame.setImageDrawable(glyph("tabs", muted, 30))
        tabCount.setTextColor(muted)
        tabCount.foreground = palette.ripple(null)
        unreachable.apply {
            setBackgroundColor(ink)
            removeAllViews()
            addView(label("Could not load this page", 20))
            addView(label("Check your connection and the address, then try again.", 15, muted).apply {
                setPadding(0, dp(8), 0, dp(20))
            })
            addView(action("Try again", "Try again", 16) { current?.web?.reload() }.apply {
                filled()
                setPadding(dp(24), 0, dp(24), 0)
            }, LinearLayout.LayoutParams(-2, dp(48)))
        }
    }

    /** Follows a new theme without reloading a page. An open sheet keeps its colours until it closes. */
    override fun restyle() {
        val night = dark()
        if (night == palette.dark) return
        palette = BrowserColors(owner, night)
        context.setTheme(BrowserColors.window(night))
        paint()
        // A text field keeps the cursor and handles of the theme it was made with.
        val old = address
        old.onFocusChangeListener = null
        address = addressField()
        top.addView(address, 0, flex())
        carry(old, address)
        top.removeView(old)
        // Sites that offer both looks read the theme from their view.
        tabs.forEach { it.web.dispatchConfigurationChanged(context.resources.configuration) }
        val tab = current ?: return
        if (tab.home) {
            val before = stage.getChildAt(0)
            val page = startPage(tab)
            stage.addView(page, -1, -1)
            before?.findViewWithTag<EditText>("search")?.let { carry(it, page.findViewWithTag("search")) }
            page.post { page.scrollTo(0, before?.scrollY ?: 0) }
            stage.removeView(before)
        }
        refresh()
    }
    /** Applies the capture rule to the shown tab, also after the setting changes. */
    override fun protect() {
        val secret = current?.privateTab == true
        window?.blockCapture(secret && !showPrivate())
        // Android saves a picture for the recent apps list. Private pages never belong there.
        if (android.os.Build.VERSION.SDK_INT >= 33) owner.setRecentsScreenshotEnabled(!secret)
    }
    /** Moves what the user is typing to the field that replaces this one. */
    private fun carry(from: EditText, to: EditText) {
        val start = from.selectionStart
        val end = from.selectionEnd
        val focused = from.hasFocus()
        if (focused) to.requestFocus()
        to.setText(from.text.toString())
        if (!focused) return
        if (start >= 0 && end >= 0) to.setSelection(start, end)
        to.post { context.getSystemService(InputMethodManager::class.java).showSoftInput(to, 0) }
    }

    init {
        window?.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
        paint()
        root.setOnApplyWindowInsetsListener { v, insets ->
            if (fullscreen != null) v.setPadding(0,0,0,0)
            else v.setPadding(insets.systemWindowInsetLeft, insets.systemWindowInsetTop,
                insets.systemWindowInsetRight, insets.systemWindowInsetBottom)
            insets
        }
        root.isFocusableInTouchMode = true
        root.requestFocus()
        root.addView(layout, -1, -1)
        root.addOnLayoutChangeListener { _, left, _, right, _, oldLeft, _, oldRight, _ ->
            if (oldRight > oldLeft && right-left != oldRight-oldLeft) {
                val tab = current
                if (tab != null && tab.home) stage.post {
                    if (tab === current && tab.home && isShowing) session.select(tab,true)
                }
            }
        }
        top.setPadding(dp(10), dp(6), 0, dp(6))
        top.addView(address, flex())
        top.addView(reload, dp(50), dp(48))
        layout.addView(top)
        layout.addView(progress, -1, dp(2))
        val viewport = FrameLayout(context)
        viewport.addView(stage, -1, -1)
        viewport.addView(unreachable, -1, -1)
        layout.addView(viewport, LinearLayout.LayoutParams(-1, 0, 1f))
        media.setPadding(dp(8), dp(6), dp(10), dp(6))
        media.addView(hint, flex())
        sourcesButton.setPadding(dp(16), 0, dp(16), 0)
        media.addView(sourcesButton)
        sourcesButton.elevation = dp(5).toFloat()
        viewport.addView(media, FrameLayout.LayoutParams(-2, -2, Gravity.END or Gravity.BOTTOM).apply {
            setMargins(dp(4), dp(4), dp(4), dp(10))
        })
        val menuWithBadge = FrameLayout(context).apply {
            addView(menuButton, -1, -1)
            addView(badge, FrameLayout.LayoutParams(dp(24), dp(20), Gravity.TOP or Gravity.CENTER_HORIZONTAL).apply {
                leftMargin = dp(14)
                topMargin = dp(3)
            })
        }
        val counter = FrameLayout(context).apply {
            addView(tabFrame,-1,-1)
            addView(tabCount,-1,-1)
        }
        listOf(back, forward, menuWithBadge, counter)
            .forEach { bar.addView(it, LinearLayout.LayoutParams(0,-1,1f)) }
        tabCount.setOnLongClickListener { session.add(current?.privateTab == true); true }
        layout.addView(bar, -1, dp(56))
        setContentView(root)
        setCanceledOnTouchOutside(false)
        session
    }

    override var selectedRequest: PlaylistRequest? = null
        private set

    override fun open(page: String?, result: (Any?) -> Unit) {
        selectedRequest = null
        show()
        window?.setLayout(-1, -1)
        session.start(page)
        complete = result
        resumePage()
    }

    override fun route(destination: String) {
        when {
            destination == "browser" -> {
                activeDialog?.dismiss()
                session.startPage()
            }
            BrowserSource.page(destination) != null -> {
                activeDialog?.dismiss()
                session.add(false, destination)
            }
            else -> leave(mapOf("route" to destination))
        }
    }

    private fun leave(value: Any?) {
        if (isShowing) leftPrivate = current?.privateTab == true
        exitFull()
        activeDialog?.dismiss()
        pausePage()
        dismiss()
        val callback = complete
        complete = null
        callback?.invoke(value)
    }

    /** Once the browser is left, the tab it was left from counts: that tab may close meanwhile. */
    override val inPrivateTab get() = if (isShowing) current?.privateTab == true else leftPrivate
    private var leftPrivate = false

    override fun pausePage() {
        current?.pause()
    }
    override fun resumePage() {
        session.resume()
    }
    override fun dispose() {
        leave(null)
        stage.removeAllViews()
        session.dispose()
    }

    private fun display(tab: BrowserTab) {
        root.requestFocus()
        bar.visibility = View.VISIBLE
        stage.removeAllViews()
        protect()
        if (tab.home) stage.addView(startPage(tab), -1, -1)
        else stage.addView(tab.web, -1, -1)
        refresh()
    }

    private fun refresh() {
        val tab = current ?: return
        val web = tab.web
        val host = BrowserSource.page(web.url)?.host ?: "Loading…"
        if (!address.hasFocus()) {
            val title = (if (tab.privateTab) "Private  ·  " else "") + host
            if (address.text.toString() != title) address.setText(title)
            address.contentDescription = "$title. Search or enter address"
        }
        val stop = web.progress < 100
        reload.contentDescription = if (stop) "Stop loading" else "Reload"
        reload.setImageDrawable(glyph(if (stop) "close" else "reload"))
        address.background = panel(if (tab.privateTab) palette.secret else surface)
        top.visibility = if (tab.home) View.GONE else View.VISIBLE
        progress.visibility = if (tab.home || web.progress == 100) View.GONE else View.VISIBLE
        progress.progress = web.progress
        tabCount.text = tabs.size.toString()
        tabCount.contentDescription = "${tabs.size} tabs"
        val count = tab.mediaCount
        val failed = !tab.home && tab.loadFailed
        unreachable.visibility = if (failed) View.VISIBLE else View.GONE
        // Hides Android's own error page, also from screen readers.
        stage.visibility = if (failed) View.INVISIBLE else View.VISIBLE
        media.background = if (tab.error != null) panel(palette.dialog, 28) else null
        media.visibility = if (failed || tab.home || (count == 0 && tab.error == null && bar.visibility != View.VISIBLE)) View.GONE else View.VISIBLE
        hint.visibility = if (tab.error != null) View.VISIBLE else View.GONE
        hint.text = tab.error.orEmpty()
        forward.alpha = if (tab.home && tab.returnFromHome || !tab.home && web.canGoForward()) 1f else .4f
        sourcesButton.text = when {
            tab.error != null -> "Reload"
            count == 0 -> "Find video"
            count == 1 -> "↓  Download"
            else -> "↓  Media ($count)"
        }
        // Quiet until something was detected: most pages have no video.
        val quiet = count == 0 && tab.error == null
        sourcesButton.background = panel(if (quiet) palette.chosen else mint, 24)
        sourcesButton.setTextColor(if (quiet) palette.onChosen else palette.onAccent)
        sourcesButton.contentDescription = sourcesButton.text.toString().removePrefix("↓  ")
        back.alpha = if (!tab.home || web.url != null) 1f else .5f
    }

    @Deprecated("Dialog back")
    override fun onBackPressed() {
        val tab = current ?: return leave(null)
        when {
            address.hasFocus() -> root.requestFocus()
            fullscreen != null -> exitFull()
            activeDialog?.isShowing == true -> activeDialog?.dismiss()
            tab.home && tab.returnFromHome -> session.select(tab, false)
            !tab.home && tab.web.canGoBack() -> tab.web.goBack()
            !tab.home -> session.select(tab, true)
            channel == null -> leave(null)
            else -> owner.moveTaskToBack(true)
        }
    }

    private fun glyph(key: String, tint: Int = muted, size: Int = 23) = BrowserGlyph(key, tint, dp(size))

    private fun icon(key: String, description: String, click: () -> Unit) = ImageButton(context).apply {
        contentDescription = description
        setImageDrawable(glyph(key))
        background = palette.ripple(null)
        minimumHeight = dp(48)
        minimumWidth = dp(48)
        setOnClickListener { click() }
    }

    private fun toolbarInput(): EditText = EditText(context).apply {
        hint = "Search or enter address"
        contentDescription = hint
        textSize = 16f
        setTextColor(palette.text)
        setHintTextColor(muted)
        background = panel(surface, 30)
        setPadding(dp(16), 0, dp(16), 0)
        setCompoundDrawablesWithIntrinsicBounds(glyph("search"), null, null, null)
        compoundDrawablePadding = dp(10)
        inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
        imeOptions = EditorInfo.IME_ACTION_GO or EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING
        importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_NO
        setSingleLine()
        minHeight = dp(52)
        setOnEditorActionListener { _, _, event ->
            if (event == null || event.action == KeyEvent.ACTION_DOWN) {
                val url = BrowserSource.address(text.toString())
                if (url == null) message("Enter a public HTTPS address.")
                else {
                    context.getSystemService(InputMethodManager::class.java).hideSoftInputFromWindow(windowToken,0)
                    clearFocus()
                    session.navigate(url)
                }
            }
            true
        }
    }

    private fun tiles(cells: List<View>, count: Int): View = column().apply {
        for (group in cells.chunked(count)) {
            addView(row().apply {
                for (cell in group) addView(cell, flex())
                repeat(count - group.size) { addView(Space(context), flex()) }
            })
        }
    }

    private fun tile(title: String, symbol: String, site: Boolean = false, click: () -> Unit): View =
        column().apply {
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(dp(2), dp(10), dp(2), dp(10))
            background = palette.ripple(16)
            contentDescription = title
            isFocusable = true
            setOnClickListener { click() }
            val face = if (symbol.startsWith("#")) {
                label(symbol.drop(1), 21, palette.onChosen).apply {
                    setTypeface(typeface, Typeface.BOLD)
                }
            } else ImageView(context).apply { scaleType = ImageView.ScaleType.CENTER; setImageDrawable(glyph(symbol, if (site) palette.onChosen else mint)) }
            face.background = panel(if (site) palette.chosen else surface, 16)
            addView(face, dp(50), dp(50))
            addView(label(title, 13).apply {
                setPadding(0, dp(7), 0, 0)
                maxLines = 2
                ellipsize = TextUtils.TruncateAt.END
            })
        }

    private fun editShortcut(url: String? = null) {
        val field = toolbarInput().apply {
            setText(url.orEmpty())
            hint = "Website address"
            setOnEditorActionListener(null)
        }
        val note = errorNote(context, palette, field)
        val box = dialog(AlertDialog.Builder(context).setTitle(if (url == null) "Add shortcut" else "Edit shortcut")
            .setView(inset(field, note)).setPositiveButton("Save", null).setNegativeButton("Cancel", null)
            .apply { if (url != null) setNeutralButton("Remove", null) })
        fun update(value: String?) {
            store.changeFavourite(url, value)
            box.dismiss()
            current?.let { session.select(it, true) }
        }
        box.getButton(-1).setOnClickListener {
            val raw = field.text.toString().trim()
            val value = BrowserSource.page(BrowserSource.secure(raw) ?: if (raw.contains("://")) raw else "https://$raw")
            if (value == null) note.show("Enter a public HTTPS website.") else update(value.toString())
        }
        if (url != null) box.getButton(-3).setOnClickListener { update(null) }
    }

    private fun startPage(tab: BrowserTab): View {
        val body = column().apply {
            setPadding(dp(16), dp(12), dp(16), dp(18))
            isFocusableInTouchMode = true
            setBackgroundColor(if (tab.privateTab) palette.secret else ink)
        }
        body.addView(row().apply {
            addView(ImageView(context).apply { setImageResource(owner.applicationInfo.icon) }, dp(44), dp(44))
            addView(label(if (tab.privateTab) "Private" else "Straw", 24).apply {
                gravity = Gravity.START
                setPadding(dp(9), 0, 0, 0)
                setTypeface(typeface, Typeface.BOLD)
            }, flex())
            addView(action(if (tab.privateTab) "Tabs" else "Private", if (tab.privateTab) "Private tabs" else "New private tab", 15) {
                if (tab.privateTab) tabsMenu() else session.add(true)
            }.apply {
                setCompoundDrawablesWithIntrinsicBounds(glyph("shield", mint, 20), null, null, null)
                compoundDrawablePadding = dp(6)
            })
        })
        body.addView(toolbarInput().apply { tag = "search" }, LinearLayout.LayoutParams(-1,-2).apply { setMargins(0,dp(18),0,dp(18)) })
        if (tab.privateTab) {
            body.addView(label("History is off. Close all private tabs to clear site data. Downloads stay in your Library.", 15, muted))
        } else {
            val sites = store.favourites
            body.addView(row().apply {
                addView(label("Shortcuts",17).apply { gravity = Gravity.START }, flex())
                if (sites.isNotEmpty()) addView(action("Edit","Edit shortcuts",15) {
                    dialog(AlertDialog.Builder(context).setTitle("Edit shortcut").setItems(sites.toTypedArray()) { _, i -> editShortcut(sites[i]) })
                })
            })
            val cells = sites.map { url ->
                val name = BrowserStore.siteName(url)
                val symbol = when (url) {
                    BrowserStore.DEFAULTS[1] -> "play"
                    BrowserStore.DEFAULTS[3] -> "#GH"
                    else -> "#${name.take(1)}"
                }
                tile(name,symbol,site = true) { session.navigate(url) }.apply {
                    setOnLongClickListener { editShortcut(url); true }
                }
            }.toMutableList()
            cells += tile("Bookmarks","book") { savedMenu("bookmarks") }
            cells += tile("History","clock") { savedMenu("history") }
            cells += tile("Downloads","down") { leave("downloads") }
            if (sites.size < 12) cells += tile("Add","plus") { editShortcut() }
            body.addView(tiles(cells, if (context.resources.configuration.screenWidthDp >= 650) 8 else 4))
            val recent = store.history.take(4)
            if (recent.isNotEmpty()) body.addView(label("Recent pages",17).apply {
                gravity = Gravity.START
                setPadding(0,dp(20),0,dp(8))
            })
            recent.forEach { page ->
                val text = store.nameOf(page)
                body.addView(action(text, text,15) { session.navigate(page.url) }.apply {
                    gravity = Gravity.START or Gravity.CENTER_VERTICAL
                    setTextColor(palette.text)
                    setCompoundDrawablesWithIntrinsicBounds(glyph("clock",mint,19),null,glyph("right",muted,17),null)
                    compoundDrawablePadding = dp(12)
                    maxLines = 1
                    ellipsize = TextUtils.TruncateAt.END
                })
            }
        }
        return ScrollView(context).apply { isFillViewport = true; addView(body) }
    }

    private fun sheet(body: View, full: Boolean = false, secure: Boolean = false): Dialog {
        activeDialog?.dismiss()
        return Dialog(owner,BrowserColors.sheet(palette.dark)).also { box ->
            activeDialog = box
            box.window?.apply {
                setBackgroundDrawableResource(android.R.color.transparent)
                setGravity(Gravity.BOTTOM)
                if (full) clearFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
                blockCapture((secure || current?.privateTab == true) && !showPrivate())
            }
            box.setContentView(body)
            box.show()
            box.window?.setLayout(-1, if (full) -1 else -2)
        }
    }

    private fun tabsMenu(secret: Boolean = current?.privateTab == true) {
        val active = current ?: return
        if (!active.home) active.snapshot()
        val body = column().apply {
            setPadding(dp(14), dp(12), dp(14), dp(12))
            setBackgroundColor(if (secret) palette.secret else ink)
        }
        val group = tabs.filter { it.privateTab == secret }
        body.addView(row().apply {
            addView(label("Tabs",23).apply { gravity = Gravity.START; setTypeface(typeface,Typeface.BOLD) }, flex())
            if (group.isNotEmpty()) addView(action("Close all","Close all tabs in this group",15) {
                dialog(AlertDialog.Builder(context).setTitle(if (secret) "Close all private tabs?" else "Close all normal tabs?")
                    .setNegativeButton("Cancel", null).setPositiveButton("Close all") { _,_ -> session.closeAll(group) })
            })
            addView(icon("close","Return to page") { activeDialog?.dismiss() })
        })
        body.addView(row().apply {
            background = panel(surface,26)
            for (privateGroup in listOf(false,true)) {
                val name = if (privateGroup) "Private" else "Normal"
                val count = tabs.count { it.privateTab == privateGroup }
                addView(action("$name   $count","$name tabs, $count",16) { tabsMenu(privateGroup) }.apply {
                    setTextColor(palette.text)
                    if (secret == privateGroup) background = panel(if (secret) ink else palette.chosen,26)
                    isSelected = secret == privateGroup
                }, flex())
            }
        })
        val cards = group.mapIndexed { index, tab ->
            val title = if (secret) "Private ${index + 1}" else if (tab.home) "Start page"
                else tab.title ?: tab.deferredPage?.let { store.titleOf(it) } ?: BrowserSource.page(tab.url)?.host ?: "Page"
            column().apply {
                setPadding(dp(5),dp(7),dp(5),dp(7))
                addView(column().apply {
                    background = panel(surface).apply { if (active === tab) setStroke(dp(2),mint) }
                    clipToOutline = true
                    isFocusable = true
                    foreground = palette.ripple(18)
                    setOnClickListener { activeDialog?.dismiss(); session.select(tab) }
                    addView(row().apply {
                        addView(label(title,14).apply { maxLines=1; ellipsize=TextUtils.TruncateAt.END }, flex())
                        addView(icon("close", "Close $title") {
                            activeDialog?.dismiss()
                            session.close(tab)
                            tabsMenu(secret)
                        })
                    })
                    addView(ImageView(context).apply {
                        if (secret) setImageDrawable(glyph("shield",mint,44))
                        else if (tab.home || tab.preview == null) setImageResource(owner.applicationInfo.icon)
                        else { scaleType = ImageView.ScaleType.CENTER_CROP; setImageBitmap(tab.preview) }
                        if (secret || tab.home || tab.preview == null) setPadding(dp(36),dp(36),dp(36),dp(36))
                    },-1,dp(146))
                })
            }
        }
        body.addView(ScrollView(context).apply {
            addView(if (group.isEmpty()) label("No tabs in this group",16,muted).apply { minHeight=dp(140) }
                else tiles(cards, if (context.resources.configuration.screenWidthDp >= 650) 4 else 2))
        }, LinearLayout.LayoutParams(-1,0,1f))
        body.addView(action(if (secret) "＋  New private tab" else "＋  New tab","New tab",16) {
            activeDialog?.dismiss()
            session.add(secret)
        }.apply { filled(28) })
        sheet(body, full = true, secure = secret)
    }

    private fun showTools(items: Map<String, () -> Unit>) {
        val body = column().apply {
            setPadding(dp(12),dp(8),dp(12),dp(20))
            background = panel(palette.sheet,28)
        }
        body.addView(row().apply {
            addView(label("Browser tools",19).apply { gravity = Gravity.START; setPadding(dp(10),0,0,0) },flex())
            addView(icon("close","Close menu") { activeDialog?.dismiss() })
        })
        val cells = items.map { (name, run) ->
            val symbol = when (name) {
                "History" -> "clock"
                "Bookmarks","Bookmark page","Remove bookmark" -> "book"
                "Desktop site","Mobile site" -> "desktop"
                "Clear site data" -> "clear"
                "Share page" -> "share"
                "Find on page","Find video" -> "search"
                "Playback speed" -> "speed"
                "Home" -> "home"
                "Downloads" -> "down"
                "Add link" -> "plus"
                else -> "settings"
            }
            tile(name,symbol) { activeDialog?.dismiss(); run() }
        }
        body.addView(tiles(cells, if (context.resources.configuration.screenWidthDp >= 650) 6 else 4))
        sheet(ScrollView(context).apply { addView(body) })
    }

    private fun savedMenu(key: String) {
        val items = if (key == "history") store.history else store.bookmarks
        val title = if (key == "history") "History" else "Bookmarks"
        if (items.isEmpty()) return message("No saved pages yet.")
        dialog(AlertDialog.Builder(context).setTitle(title)
            .setItems(items.map { it.url.substringBefore('?').take(110) }.toTypedArray()) { _, i -> session.navigate(items[i].url) }
            .setNegativeButton("Close", null).setNeutralButton("Clear") { _, _ ->
                dialog(AlertDialog.Builder(context).setMessage("Clear all ${title.lowercase()}?")
                    .setPositiveButton("Clear") { _, _ ->
                        if (key == "history") session.clearHistory() else store.clearBookmarks()
                        current?.takeIf { it.home }?.let { session.select(it) }
                    }.setNegativeButton("Cancel", null))
            })
    }

    private fun menu() {
        val tab = current ?: return
        val web = tab.web
        val items = linkedMapOf<String, () -> Unit>()
        items["Downloads"] = { leave("downloads") }
        if (!tab.home) {
            items["Home"] = { session.goHome(tab) }
            items["Find video"] = { tab.pick() }
            items["Playback speed"] = { speed(tab) }
            val url = web.url.orEmpty()
            if (!tab.privateTab) {
                val exists = store.isBookmarked(url)
                items[if (exists) "Remove bookmark" else "Bookmark page"] = {
                    if (exists) store.removeBookmark(url) else store.bookmark(url, tab.title)
                    message(if (exists) "Bookmark removed" else "Bookmark saved")
                }
            }
            items["Find on page"] = {
                val field = EditText(context).apply { hint = "Find text"; setSingleLine() }
                val box = dialog(AlertDialog.Builder(context).setView(inset(field))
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
            items[if (tab.desktop) "Mobile site" else "Desktop site"] = { tab.setDesktop(!tab.desktop) }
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
            items["Clear site data"] = {
                dialog(AlertDialog.Builder(context).setTitle("Clear site data?")
                    .setMessage("Remove cookies, cached pages and website storage in normal tabs. This signs you out. History, bookmarks and downloads stay.")
                    .setNegativeButton("Cancel",null)
                    .setPositiveButton("Clear") { _, _ ->
                        BrowserSession.forgetPages()
                        if (WebViewFeature.isFeatureSupported(WebViewFeature.DELETE_BROWSING_DATA)) {
                            WebStorageCompat.deleteBrowsingData(WebStorage.getInstance()) { message("Site data cleared") }
                        } else {
                            web.clearCache(true)
                            WebStorage.getInstance().deleteAllData()
                            CookieManager.getInstance().removeAllCookies { message("Site data cleared") }
                        }
                    })
            }
        }
        items["Settings"] = { leave("settings") }
        if (channel != null) items["Add link"] = { leave("add") }
        showTools(items)
    }

    private fun speed(tab: BrowserTab) {
        val rates = listOf("0.5","0.75","1","1.25","1.5","1.75","2")
        dialog(AlertDialog.Builder(context).setTitle("Playback speed").setItems(rates.map { "$it×" }.toTypedArray()) { _,i ->
            tab.setSpeed(rates[i]) { message(if (it) "${rates[i]}×" else "This player does not expose speed controls.") }
        })
    }

    private var fullTools: View? = null
    private val hideTools = Runnable { fullTools?.visibility = View.INVISIBLE }
    private fun revealTools() {
        val toolbar = fullTools ?: return
        toolbar.visibility = View.VISIBLE
        toolbar.removeCallbacks(hideTools)
        if (!context.getSystemService(android.view.accessibility.AccessibilityManager::class.java).isTouchExplorationEnabled)
            toolbar.postDelayed(hideTools, 3200)
    }

    private var swipeStart: Float? = null
    override fun dispatchTouchEvent(event: MotionEvent): Boolean {
        if (event.actionMasked == MotionEvent.ACTION_DOWN) {
            revealTools()
            val bounds = android.graphics.Rect()
            swipeStart = if (bar.getGlobalVisibleRect(bounds) && bounds.contains(event.rawX.toInt(),event.rawY.toInt()))
                event.rawX else null
        }
        if (event.actionMasked == MotionEvent.ACTION_UP) {
            val start = swipeStart
            swipeStart = null
            if (start != null && kotlin.math.abs(event.rawX-start) > dp(76)) {
                val target = session.beside(if (event.rawX < start) 1 else -1)
                if (target != null) {
                    val cancel = MotionEvent.obtain(event)
                    cancel.action = MotionEvent.ACTION_CANCEL
                    super.dispatchTouchEvent(cancel)
                    cancel.recycle()
                    session.select(target)
                    return true
                }
            }
        }
        return super.dispatchTouchEvent(event)
    }

    private fun exitFull() {
        val callback = fullscreen ?: return
        fullTools?.removeCallbacks(hideTools)
        fullTools = null
        fullscreen = null
        window?.let {
            if (android.os.Build.VERSION.SDK_INT >= 28) {
                it.attributes = it.attributes.apply {
                    layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_DEFAULT
                }
            }
            androidx.core.view.WindowCompat.setDecorFitsSystemWindows(it,true)
            androidx.core.view.WindowCompat.getInsetsController(it,root).show(androidx.core.view.WindowInsetsCompat.Type.systemBars())
            root.requestApplyInsets()
        }
        root.removeViews(1, root.childCount - 1)
        layout.visibility = View.VISIBLE
        callback.onCustomViewHidden()
    }

    private fun full(view: View, callback: WebChromeClient.CustomViewCallback) {
        if (fullscreen != null) return callback.onCustomViewHidden()
        fullscreen = callback
        window?.let {
            if (android.os.Build.VERSION.SDK_INT >= 28) {
                it.attributes = it.attributes.apply {
                    layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
                }
            }
            androidx.core.view.WindowCompat.setDecorFitsSystemWindows(it,false)
            root.setPadding(0,0,0,0)
            val bars = androidx.core.view.WindowCompat.getInsetsController(it,root)
            bars.systemBarsBehavior = androidx.core.view.WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            bars.hide(androidx.core.view.WindowInsetsCompat.Type.systemBars())
        }
        layout.visibility = View.GONE
        root.addView(view, -1, -1)
        val night = BrowserColors(owner, true) // These buttons float over a video.
        val tools = row().apply {
            background = panel(night.bar and 0xffffff or (0xdd shl 24))
            addView(action("×", "Exit full screen") { exitFull() }
                .apply { setTextColor(night.accent); foreground = night.ripple(24) }, dp(48), dp(48))
            addView(action("↓  Download", "Download video", 14) { current?.pick() }
                .apply { setTextColor(night.accent); foreground = night.ripple(24) }, dp(112), dp(48))
        }
        fullTools = tools
        revealTools()
        root.addView(tools, FrameLayout.LayoutParams(-2, -2, Gravity.TOP or Gravity.END).apply {
            setMargins(0, dp(16), dp(36), 0)
        })
    }

    // What the tabs ask for

    override val visible get() = isShowing
    override fun isShown(tab: BrowserTab) = current === tab && !tab.home && isShowing
    override fun isCurrent(tab: BrowserTab) = current === tab
    override fun isOpen(tab: BrowserTab) = tab in tabs
    override fun changed(tab: BrowserTab) { if (current === tab) refresh() }
    override fun replaced(tab: BrowserTab) {
        if (current !== tab) return
        activeDialog?.dismiss()
        refresh()
    }
    override fun visited(tab: BrowserTab, url: String) = session.visited(tab, url)
    override fun close(tab: BrowserTab) = session.close(tab)
    override fun lost(tab: BrowserTab) {
        if (current === tab) message("Page closed. Try opening it again.")
        session.lost(tab)
    }
    override fun popup(from: BrowserTab): BrowserTab? {
        if (current !== from || !isShowing || activeDialog?.isShowing == true || tabs.size >= BrowserSession.MAX_TABS) return null
        return session.add(from.privateTab)?.also { session.select(it, false) }
    }
    override fun canOffer(tab: BrowserTab) = activeDialog?.isShowing != true
    override fun enterFullScreen(tab: BrowserTab, view: View, callback: WebChromeClient.CustomViewCallback) = full(view, callback)
    override fun exitFullScreen(tab: BrowserTab) { if (current === tab) exitFull() }
    override fun touched(tab: BrowserTab) { root.requestFocus() }
    override fun scrolled(tab: BrowserTab, y: Int, before: Int) {
        val shown = bar.visibility
        if (y < dp(60) || before - y > dp(4)) bar.visibility = View.VISIBLE
        else if (y - before > dp(5)) bar.visibility = View.GONE
        if (bar.visibility != shown) refresh()
    }

    /** Opens the save sheet. */
    override fun offer(tab: BrowserTab, offer: Offer) {
        // The sheet covers the page, so this is the result of a second tap.
        if ((activeDialog as? BrowserSheet)?.isShowing == true) return
        if (channel == null) return openForShare(tab, offer)
        activeDialog?.dismiss()
        tab.pause()
        selectedRequest = null
        val id = tab.generation
        val sheet = BrowserSheet(owner, palette, channel, tab.privateTab, tab.privateTab && !showPrivate(), tab.web.title.orEmpty(), folderPicker,
            onSource = { selectedRequest = tab.playlist(it) }) { result ->
            if (tab.generation == id && isShown(tab)) {
                // Straw's own screen names the video when it could not be added.
                owner.window.blockCapture(tab.privateTab && !showPrivate())
                leave(result)
            }
        }
        activeDialog = sheet
        tab.web.onResume()
        sheet.start(offer, tab.askedAddress)
    }

    /** The share sheet has its own picker, so the browser only returns the chosen address. */
    private fun openForShare(tab: BrowserTab, offer: Offer) {
        val id = tab.generation
        val page = offer.page
        val files = offer.files
        fun choose(url: String, seconds: Long?) {
            if (!isShown(tab) || tab.generation != id) return
            selectedRequest = tab.playlist(url)
            // The share sheet now shows the video's name, like the page did.
            owner.window.blockCapture(tab.privateTab && !showPrivate())
            leave(mapOf("url" to url, "duration" to seconds, "private" to tab.privateTab))
        }
        if (page != null && files.isEmpty()) return choose(page, null)
        val names = listOfNotNull(page?.let { "Video on this page" }) + BrowserSource.labels(files)
        val urls = listOfNotNull(page) + files.map { it.url }
        val box = AlertDialog.Builder(context).setTitle("Download video").setNegativeButton("Cancel", null)
        if (tab.privateTab) box.setCustomTitle(label("Downloads remain in the queue, Library and saved folder.", 15, mint)
            .apply { setPadding(dp(20), dp(20), dp(20), dp(8)) })
        dialog(box.setItems(names.toTypedArray()) { _, i ->
            choose(urls[i], offer.seconds.takeIf { files.size == 1 && urls[i] == files.single().url })
        })
    }
}
