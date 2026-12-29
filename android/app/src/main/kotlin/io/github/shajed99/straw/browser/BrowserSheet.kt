package io.github.shajed99.straw.browser

import android.app.Activity
import android.app.AlertDialog
import android.app.Dialog
import android.graphics.Color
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
    private val channel: MethodChannel,
    private val privateTab: Boolean,
    private val folderPicker: ((Result<FolderPick?>) -> Unit) -> Unit,
    private val submit: (Map<String, Any?>) -> Unit,
) : Dialog(owner, android.R.style.Theme_Material_Dialog_NoActionBar) {
    private val mint = Color.rgb(135,234,201)
    private val muted = Color.rgb(182,201,195)
    private val ink = Color.rgb(13,25,23)
    private fun dp(n: Int) = (context.resources.displayMetrics.density * n).toInt()
    private fun panel(color: Int) = GradientDrawable().apply {
        setColor(color)
        cornerRadius = dp(22).toFloat()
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
    private fun text(value: String, size: Int = 15, tint: Int = Color.WHITE) = TextView(context).apply {
        text = value
        textSize = size.toFloat()
        setTextColor(tint)
        setPadding(dp(6),dp(8),dp(6),dp(8))
    }
    private fun button(value: String, click: () -> Unit) = text(value, 16, mint).apply {
        minHeight = dp(50)
        gravity = Gravity.CENTER_VERTICAL
        isFocusable = true
        setBackgroundResource(android.R.drawable.list_selector_background)
        setOnClickListener { click() }
    }

    init {
        window?.apply {
            setGravity(Gravity.BOTTOM)
            setBackgroundDrawableResource(android.R.color.transparent)
            setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
            if (privateTab) addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        }
        shell.background = panel(ink)
        shell.setPadding(dp(16),dp(8),dp(16),dp(18))
        val header = LinearLayout(context).apply {
            gravity = Gravity.CENTER_VERTICAL
            addView(text("Save media",20).apply { setTypeface(typeface, Typeface.BOLD) },LinearLayout.LayoutParams(0,-2,1f))
            addView(button("Close") { dismiss() })
        }
        shell.addView(android.view.View(context).apply { background = panel(0xff57706c.toInt()) },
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

    fun lookup(url: String, seconds: Long?) {
        body.addView(text("Checking available formats…",15,muted))
        body.addView(ProgressBar(context,null,android.R.attr.progressBarStyleHorizontal).apply { isIndeterminate = true })
        show()
        resize()
        setOnDismissListener { channel.invokeMethod("cancelLookup",null) }
        channel.invokeMethod("lookup",mapOf("url" to url, "duration" to seconds), object: MethodChannel.Result {
            override fun success(result: Any?) {
                if (!isShowing) return
                val data = result as? Map<*,*>
                val labels = (data?.get("labels") as? List<*>)?.filterIsInstance<String>().orEmpty()
                if (data == null || labels.isEmpty()) return failure(data?.get("error") as? String)
                val name = data["title"] as? String ?: "Video"
                val duration = (data["duration"] as? Number)?.toLong()
                val videos = (data["videoCount"] as Number).toInt()
                val selected = (data["selected"] as? List<*>)?.filterIsInstance<String>().orEmpty().toMutableSet()
                body.removeAllViews()
                body.addView(text(name,17).apply { maxLines=2; ellipsize=TextUtils.TruncateAt.END })
                if (duration != null) body.addView(text("${duration / 60}:${(duration % 60).toString().padStart(2,'0')}",14,muted))
                confirm(url, name, labels, videos, data, selected)
            }
            override fun error(code: String, message: String?, details: Any?) = failure(null)
            override fun notImplemented() = failure(null)
        })
    }

    private fun failure(reason: String?) {
        if (!isShowing) return
        body.removeAllViews()
        body.addView(text(reason?.takeIf { it.isNotBlank() } ?: "Could not check this video. Try again."))
        body.addView(button("Back to video") { dismiss() })
        resize()
    }

    private fun confirm(url: String, title: String, labels: List<String>, videos: Int,
                        data: Map<*,*>, selected: MutableSet<String>) {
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
                setTextColor(Color.WHITE)
                if (i == 0) isChecked = true
            })
        }
        body.addView(formats)
        var index = 0
        val invalid = Regex("""[\x00-\x1f\\/:*?"<>|]""")
        val name = EditText(context).apply {
            hint = "File name"
            setText(title.replace(invalid,"").trim())
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
            imeOptions = android.view.inputmethod.EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING
            importantForAutofill = android.view.View.IMPORTANT_FOR_AUTOFILL_NO
            setSingleLine()
        }
        body.addView(text("File name",14,muted))
        body.addView(name)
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
                if (privateTab) dialog.window?.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
                dialog.window?.setBackgroundDrawable(android.graphics.drawable.InsetDrawable(panel(ink),dp(16)))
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
        // Outside the scrolling list, so it stays visible with many qualities or the keyboard open.
        shell.addView(button("Download") {
            val value = name.text.toString().trim()
            if (value.all { it == '.' } || invalid.containsMatchIn(value)) {
                name.error = "Enter a valid file name."
                name.requestFocus()
            }
            else if (isShowing && pick.isEnabled) {
                setOnDismissListener(null)
                dismiss()
                submit(mapOf("url" to url,"choice" to index,"name" to value,"folder" to folder,
                    "selected" to if(index < videos) selected.toList() else emptyList<String>()))
            }
        }.apply { gravity=Gravity.CENTER; background=panel(mint); setTextColor(ink) },
            LinearLayout.LayoutParams(-1,-2).apply { topMargin = dp(8) })
        resize()
    }
}
