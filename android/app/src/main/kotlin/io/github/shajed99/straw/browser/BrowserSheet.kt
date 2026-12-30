package io.github.shajed99.straw.browser

import android.app.Activity
import android.app.AlertDialog
import android.app.Dialog
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.text.InputType
import android.text.TextUtils
import android.view.Gravity
import android.view.WindowManager
import android.widget.*
import io.flutter.plugin.common.MethodChannel
import io.github.shajed99.straw.bridge.FolderPick

/** Modal above the live tab. A format alone never authorizes a download. */
internal class BrowserSheet(
    owner: Activity,
    private val palette: BrowserColors,
    private val channel: MethodChannel,
    private val privateTab: Boolean,
    private val blockCapture: Boolean,
    private val pageTitle: String,
    private val folderPicker: ((Result<FolderPick?>) -> Unit) -> Unit,
    private val onSource: (String) -> Unit,
    private val submit: (Map<String, Any?>) -> Unit,
) : Dialog(owner, BrowserColors.sheet(palette.dark)) {
    private val mint = palette.accent
    private val muted = palette.muted
    private fun dp(n: Int) = (context.resources.displayMetrics.density * n).toInt()
    private fun panel(color: Int) = GradientDrawable().apply {
        setColor(color)
        cornerRadius = dp(28).toFloat()
    }
    private fun column() = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
    private val body = column()
    private val scroll = ScrollView(context).apply { addView(body) }
    private val shell = column()
    private var trackDialog: AlertDialog? = null

    override fun dismiss() {
        trackDialog?.dismiss()
        trackDialog = null
        super.dismiss()
    }
    private fun text(value: String, size: Int = 15, tint: Int = palette.text) = TextView(context).apply {
        text = value
        textSize = size.toFloat()
        setTextColor(tint)
        setPadding(dp(6),dp(8),dp(6),dp(8))
    }
    private fun button(value: String, click: () -> Unit) = text(value, 16, mint).apply {
        minHeight = dp(50)
        gravity = Gravity.CENTER_VERTICAL
        isFocusable = true
        foreground = palette.ripple(28)
        setOnClickListener { click() }
    }

    init {
        window?.apply {
            setGravity(Gravity.BOTTOM)
            setBackgroundDrawableResource(android.R.color.transparent)
            setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
            blockCapture(blockCapture)
        }
        shell.background = panel(palette.sheet)
        shell.setPadding(dp(16),dp(8),dp(16),dp(18))
        val header = LinearLayout(context).apply {
            gravity = Gravity.CENTER_VERTICAL
            addView(text("Save media",20).apply { setTypeface(typeface, Typeface.BOLD) },LinearLayout.LayoutParams(0,-2,1f))
            addView(button("Close") { dismiss() })
        }
        shell.addView(android.view.View(context).apply { background = panel(palette.muted); alpha = .4f },
            LinearLayout.LayoutParams(dp(40),dp(4)).apply { gravity = Gravity.CENTER_HORIZONTAL })
        shell.addView(header)
        if (privateTab) shell.addView(text("Saved files remain in Downloads, Library and the destination folder.",14,mint))
        shell.addView(scroll,LinearLayout.LayoutParams(-1,0,1f))
        setContentView(shell)
    }

    private fun resize() {
        val display = context.resources.displayMetrics
        val width = minOf(display.widthPixels,dp(560))
        shell.measure(android.view.View.MeasureSpec.makeMeasureSpec(width, android.view.View.MeasureSpec.EXACTLY),
            android.view.View.MeasureSpec.makeMeasureSpec(0, android.view.View.MeasureSpec.UNSPECIFIED))
        window?.setLayout(width, minOf(shell.measuredHeight + dp(6), (display.heightPixels * .80).toInt()))
        scroll.scrollTo(0,0)
    }

    /** One lookup counts at a time; the answer to an earlier one is ignored. */
    private var turn = 0
    private var footer: android.view.View? = null
    private var others = emptyList<BrowserSource>()
    private val failedUrls = mutableSetOf<String>()
    /** Why the page's own video cannot be saved ("live"), for when the files found on it fail vaguely. */
    private var clearReason: String? = null
    private var again: (() -> Unit)? = null
    /** [again] leads to a list of separate videos, not to other files of the same page. */
    private var listed = false

    private fun clear() {
        turn++
        body.removeAllViews()
        footer?.let { shell.removeView(it) }
        footer = null
    }

    private fun open() {
        if (isShowing) return
        show()
        setOnDismissListener { channel.invokeMethod("cancelLookup",null) }
    }

    /** The page's address before the site redirected it. The engine may know only that one. */
    var asked: String? = null

    /** Asks the engine about the page. Files already found can be picked while it looks. */
    fun checkPage(page: String, found: List<BrowserSource>) {
        others = found.filter { it.url != page }
        onSource(page)
        ask(page, null, "Looking for the video on this page…", true) { code, reason ->
            failedUrls += page
            if (code != null && code !in VAGUE && code != "E05") clearReason = reason?.takeIf { it.isNotBlank() }
            asked?.takeIf { it !in failedUrls && code !in FINAL }?.let { return@ask checkPage(it, others) }
            val only = others.filter { it.url !in failedUrls }.singleOrNull()
            if (only != null && code !in FINAL) checkSource(only, null, null, others)
            else nothing(code, reason, null)
        }
    }

    /** Looks up one file. When it fails, the page is the next thing to try. */
    fun checkSource(source: BrowserSource, seconds: Long?, page: String?, found: List<BrowserSource>) {
        others = found
        onSource(source.url)
        ask(source.url, seconds, "Checking available formats…", false) { code, reason ->
            failedUrls += source.url
            if (code !in FINAL && page != null && page !in failedUrls) checkPage(page, others)
            else nothing(code, reason, page)
        }
    }

    /** Several files belong to the video that was pressed or is playing. */
    fun choose(found: List<BrowserSource>, page: String?) {
        others = found
        clear()
        body.addView(text("Choose what to save",17))
        addFound(page)
        if (page != null && page !in failedUrls) body.addView(button("Check the whole page instead") { checkPage(page, found) })
        open()
        resize()
    }

    private fun addFound(page: String?) {
        val left = others.filter { it.url !in failedUrls }
        BrowserSource.labels(left).forEachIndexed { i, label ->
            body.addView(button(label) {
                again = { choose(others, page) }
                listed = false
                checkSource(left[i], null, page, others)
            }.apply { textSize = 15f })
        }
    }

    private fun ask(url: String, seconds: Long?, waiting: String, showFound: Boolean, failed: (String?, String?) -> Unit) {
        clear()
        val id = turn
        val status = text(waiting,15,muted)
        body.addView(status)
        body.addView(ProgressBar(context,null,android.R.attr.progressBarStyleHorizontal).apply { isIndeterminate = true })
        if (showFound && others.any { it.url !in failedUrls }) {
            body.addView(text("Or choose a file found on this page",14,muted))
            addFound(url)
        }
        open()
        resize()
        status.postDelayed({
            if (id == turn && isShowing) status.text = "Still looking. Some sites take up to a minute."
        }, 9000)
        channel.invokeMethod("lookup",mapOf("url" to url, "duration" to seconds, "private" to privateTab), object: MethodChannel.Result {
            override fun success(result: Any?) {
                if (!isShowing || id != turn) return
                val data = result as? Map<*,*>
                val entries = (data?.get("entries") as? List<*>)?.filterIsInstance<List<*>>().orEmpty()
                val labels = (data?.get("labels") as? List<*>)?.filterIsInstance<String>().orEmpty()
                when {
                    data != null && entries.isNotEmpty() -> list(data, entries)
                    data != null && labels.isNotEmpty() -> formats(url, data, labels)
                    else -> failed(data?.get("code") as? String, data?.get("error") as? String)
                }
            }
            override fun error(code: String, message: String?, details: Any?) {
                if (isShowing && id == turn) failed(null, null)
            }
            override fun notImplemented() = error("", null, null)
        })
    }

    private fun formats(url: String, data: Map<*,*>, labels: List<String>) {
        clear()
        val name = data["title"] as? String ?: "Video"
        val duration = (data["duration"] as? Number)?.toLong()
        val videos = (data["videoCount"] as Number).toInt()
        val selected = (data["selected"] as? List<*>)?.filterIsInstance<String>().orEmpty().toMutableSet()
        body.addView(text(name,17).apply { maxLines=2; ellipsize=TextUtils.TruncateAt.END })
        if (duration != null) body.addView(text(clock(duration),14,muted))
        confirm(url, name, labels, videos, data, selected)
    }

    private fun clock(seconds: Long): String {
        val rest = "${(seconds / 60 % 60).toString().padStart(if (seconds >= 3600) 2 else 1,'0')}:${(seconds % 60).toString().padStart(2,'0')}"
        return if (seconds >= 3600) "${seconds / 3600}:$rest" else rest
    }

    /** The page has several videos. Each entry is [title, address, seconds]. */
    private fun list(data: Map<*,*>, entries: List<List<*>>) {
        fun open(entry: List<*>) {
            val url = entry[1] as String
            onSource(url)
            ask(url, null, "Checking available formats…", false) { code, reason -> nothing(code, reason, null) }
        }
        if (entries.size == 1) return open(entries.single())
        again = { list(data, entries) }
        listed = true
        clear()
        body.addView(text(data["title"] as? String ?: "Videos on this page",17).apply { maxLines=2; ellipsize=TextUtils.TruncateAt.END })
        body.addView(text(if (data["more"] == true) "Choose a video. Only the first ${entries.size} are shown." else "Choose a video.",14,muted))
        for (entry in entries) {
            val seconds = (entry[2] as? Number)?.toLong()
            body.addView(button(entry[0].toString() + (seconds?.let { "  ·  " + clock(it) } ?: "")) { open(entry) }
                .apply { textSize = 15f; maxLines = 2; ellipsize = TextUtils.TruncateAt.END })
        }
        resize()
    }

    private fun nothing(code: String?, reason: String?, page: String?) {
        if (!isShowing) return
        clear()
        val left = others.any { it.url !in failedUrls }
        // "Unsupported" is about the engine; the user cares about the page.
        // The page itself loaded, so "check your internet connection" alone would look wrong.
        val known = if (code == "E05") "Straw's downloader could not reach this site. Check your internet connection, then try again."
            else reason?.takeIf { it.isNotBlank() && code != null && code !in VAGUE } ?: clearReason
        body.addView(text(known ?: if (left) "Straw could not read this page's video by itself." else "No video found that Straw can save.",17))
        if (code !in FINAL && left) {
            body.addView(text("Try a file found on this page",14,muted))
            addFound(page)
        } else if (known == null) {
            body.addView(text("Play the video for a moment, then try again. Live, copy-protected and login-only videos can't be saved.",14,muted))
        }
        val more = code != PROTECTED && (left || page != null && page !in failedUrls)
        if (listed || more) again?.let { body.addView(button("Choose another video") { it() }) }
        body.addView(button("Back to page") { dismiss() })
        resize()
    }

    private fun confirm(url: String, title: String, labels: List<String>, videos: Int,
                        data: Map<*,*>, selected: MutableSet<String>) {
        (data["notice"] as? String)?.let { body.addView(text(it,14,muted)) }
        val formats = RadioGroup(context)
        labels.forEachIndexed { i, label ->
            if (i == 0 || i == videos) formats.addView(text(if(i < videos) "Video quality" else "Audio only",14,muted))
            formats.addView(RadioButton(context).apply {
                id = android.view.View.generateViewId()
                tag = i
                text = label
                textSize = 16f
                minHeight = dp(48)
                buttonTintList = android.content.res.ColorStateList.valueOf(mint)
                setTextColor(palette.text)
                if (i == 0) isChecked = true
            })
        }
        body.addView(formats)
        var index = 0
        val invalid = Regex("""[\x00-\x1f\\/:*?"<>|]""")
        val name = EditText(context).apply {
            hint = "File name"
            setText(BrowserSource.fileName(title, pageTitle).replace(invalid,"").trim())
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
            imeOptions = android.view.inputmethod.EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING
            importantForAutofill = android.view.View.IMPORTANT_FOR_AUTOFILL_NO
            setSingleLine()
        }
        body.addView(text("File name",14,muted))
        body.addView(name)
        val note = errorNote(context, palette, name)
        body.addView(note)
        var folder: String? = null
        fun destination() = data[if(index < videos) "videoFolder" else "audioFolder"].toString()
        lateinit var pick: TextView
        pick = button("Save to   ${destination()}") {
            pick.isEnabled = false
            folderPicker { result ->
                pick.isEnabled = true
                if (isShowing) {
                    result.getOrNull()?.let { folder = it.treeUri; pick.text = "Save to   ${it.displayName}" }
                    if(result.isFailure) Toast.makeText(context,"Cannot access folder",Toast.LENGTH_SHORT).show()
                }
            }
        }
        body.addView(pick)
        val tracks = (data["subtitles"] as? List<*>)?.filterIsInstance<List<*>>().orEmpty()
        var subtitleButton: TextView? = null
        if (videos > 0 && tracks.isNotEmpty()) {
            lateinit var subs: TextView
            subs = button("Subtitles (${selected.size})") {
                val ids = tracks.map { it[0].toString() }
                val choices = BooleanArray(ids.size) { ids[it] in selected }
                val dialog = AlertDialog.Builder(context).setTitle("Subtitles")
                    .setMultiChoiceItems(tracks.map { it[1].toString() }.toTypedArray(), choices) { _,i,checked -> choices[i]=checked }
                    .setPositiveButton("Done") { _,_ ->
                        selected.clear()
                        ids.filterIndexedTo(selected) { i,_ -> choices[i] }
                        subs.text = "Subtitles (${selected.size})"
                    }.setNegativeButton("Cancel",null).create()
                dialog.window?.blockCapture(blockCapture)
                trackDialog = dialog
                dialog.show()
            }
            subtitleButton = subs
            body.addView(subs)
        }
        formats.setOnCheckedChangeListener { group, checked ->
            val option = group.findViewById<RadioButton>(checked) ?: return@setOnCheckedChangeListener
            index = option.tag as Int
            if (folder == null) pick.text = "Save to   ${destination()}"
            subtitleButton?.visibility = if (index < videos) android.view.View.VISIBLE else android.view.View.GONE
        }
        val back = again ?: if (others.any { it.url != url && it.url !in failedUrls }) ({ choose(others.filter { it.url != url }, url) }) else null
        if (back != null) body.addView(button("Not this one? Choose another") { back() })
        // Outside the scrolling list, so it stays visible with many qualities or the keyboard open.
        val save = button("Download") {
            val value = name.text.toString().trim()
            if (value.all { it == '.' } || invalid.containsMatchIn(value)) {
                name.requestFocus()
                note.show("Enter a valid file name.")
            }
            else if (isShowing && pick.isEnabled) {
                setOnDismissListener(null)
                dismiss()
                submit(mapOf("url" to url,"choice" to index,"name" to value,"folder" to folder,
                    "selected" to if(index < videos) selected.toList() else emptyList<String>()))
            }
        }.apply { gravity=Gravity.CENTER; background=panel(mint); setTextColor(palette.onAccent); foreground=palette.ripple(28,palette.onAccent) }
        footer = save
        shell.addView(save, LinearLayout.LayoutParams(-1,-2).apply { topMargin = dp(8) })
        resize()
    }

    private companion object {
        /** Copy-protected. No other source of the page is offered then. */
        const val PROTECTED = "E03"
        /** Another address of the same video must not be tried after these. */
        val FINAL = setOf(PROTECTED, "QUEUED")
        /** These say little about the video itself. */
        private val VAGUE = setOf("E01", "E12", "E99")
    }
}
