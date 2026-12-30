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
        // Android tells its dismiss listener later; an answer may arrive before that.
        flow.close()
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

    private var footer: android.view.View? = null
    /** Counts what was shown, for the note that a lookup takes long. */
    private var turn = 0
    private val flow = DownloadFlow(lookup = { url, seconds, answer ->
        channel.invokeMethod("lookup", mapOf("url" to url, "duration" to seconds, "private" to privateTab), object: MethodChannel.Result {
            override fun success(result: Any?) = answer(result as? Map<*,*>)
            override fun error(code: String, message: String?, details: Any?) = answer(null)
            override fun notImplemented() = answer(null)
        })
    }, onSource, ::render)

    fun start(offer: Offer, asked: String?) {
        flow.asked = asked
        setOnDismissListener { flow.close(); channel.invokeMethod("cancelLookup",null) }
        val page = offer.page
        when {
            page != null && (offer.pageFirst || offer.files.isEmpty()) -> flow.checkPage(page, offer.files)
            offer.files.size == 1 -> flow.checkSource(offer.files.single(), offer.seconds, page, emptyList())
            else -> flow.choose(offer.files, page)
        }
    }

    private fun addFound(files: List<BrowserSource>) {
        BrowserSource.labels(files).forEachIndexed { i, label ->
            body.addView(button(label) { flow.pick(files[i]) }.apply { textSize = 15f })
        }
    }

    private fun render(state: DownloadFlow.State) {
        val id = ++turn
        body.removeAllViews()
        footer?.let { shell.removeView(it) }
        footer = null
        when (state) {
            is DownloadFlow.Looking -> {
                val status = text(if (state.page) "Looking for the video on this page…" else "Checking available formats…",15,muted)
                body.addView(status)
                body.addView(ProgressBar(context,null,android.R.attr.progressBarStyleHorizontal).apply { isIndeterminate = true })
                if (state.found.isNotEmpty()) {
                    body.addView(text("Or choose a file found on this page",14,muted))
                    addFound(state.found)
                }
                status.postDelayed({
                    if (id == turn && isShowing) status.text = "Still looking. Some sites take up to a minute."
                }, 9000)
            }
            is DownloadFlow.Files -> {
                body.addView(text("Choose what to save",17))
                addFound(state.files)
                if (state.canCheckPage) body.addView(button("Check the whole page instead") { flow.checkPageInstead() })
            }
            is DownloadFlow.Videos -> {
                body.addView(text(state.title ?: "Videos on this page",17).apply { maxLines=2; ellipsize=TextUtils.TruncateAt.END })
                body.addView(text(if (state.more) "Choose a video. Only the first ${state.videos.size} are shown." else "Choose a video.",14,muted))
                for (video in state.videos) {
                    body.addView(button(video.title + (video.seconds?.let { "  ·  " + DownloadFlow.clock(it) } ?: "")) { flow.pick(video) }
                        .apply { textSize = 15f; maxLines = 2; ellipsize = TextUtils.TruncateAt.END })
                }
            }
            is DownloadFlow.Failed -> {
                val left = state.found.isNotEmpty()
                body.addView(text(state.reason ?: if (left) "Straw could not read this page's video by itself." else "No video found that Straw can save.",17))
                if (left) {
                    body.addView(text("Try a file found on this page",14,muted))
                    addFound(state.found)
                } else if (state.reason == null) {
                    body.addView(text("Play the video for a moment, then try again. Live, copy-protected and login-only videos can't be saved.",14,muted))
                }
                if (state.canGoBack) body.addView(button("Choose another video") { flow.goBack() })
                body.addView(button("Back to page") { dismiss() })
            }
            is DownloadFlow.Formats -> {
                body.addView(text(state.title,17).apply { maxLines=2; ellipsize=TextUtils.TruncateAt.END })
                state.seconds?.let { body.addView(text(DownloadFlow.clock(it),14,muted)) }
                confirm(state)
            }
        }
        if (!isShowing) show()
        resize()
    }

    private fun confirm(state: DownloadFlow.Formats) {
        val videos = state.videoCount
        val labels = state.labels
        val selected = state.selected.toMutableSet()
        state.notice?.let { body.addView(text(it,14,muted)) }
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
        val name = EditText(context).apply {
            hint = "File name"
            setText(DownloadFlow.suggestName(state.title, pageTitle))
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
        fun destination() = if(index < videos) state.videoFolder else state.audioFolder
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
        val tracks = state.subtitles
        var subtitleButton: TextView? = null
        if (videos > 0 && tracks.isNotEmpty()) {
            lateinit var subs: TextView
            subs = button("Subtitles (${selected.size})") {
                val ids = tracks.map { it.first }
                val choices = BooleanArray(ids.size) { ids[it] in selected }
                val dialog = AlertDialog.Builder(context).setTitle("Subtitles")
                    .setMultiChoiceItems(tracks.map { it.second }.toTypedArray(), choices) { _,i,checked -> choices[i]=checked }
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
        if (state.canGoBack) body.addView(button("Not this one? Choose another") { flow.goBack() })
        // Outside the scrolling list, so it stays visible with many qualities or the keyboard open.
        val save = button("Download") {
            if (!DownloadFlow.validName(name.text.toString())) {
                name.requestFocus()
                note.show("Enter a valid file name.")
            }
            else if (isShowing && pick.isEnabled) flow.confirm(index, name.text.toString(), folder, selected)?.let { result ->
                setOnDismissListener(null)
                dismiss()
                submit(result)
            }
        }.apply { gravity=Gravity.CENTER; background=panel(mint); setTextColor(palette.onAccent); foreground=palette.ripple(28,palette.onAccent) }
        footer = save
        shell.addView(save, LinearLayout.LayoutParams(-1,-2).apply { topMargin = dp(8) })
    }
}
