package io.github.shajed99.straw.browser

import android.content.Context
import android.text.Editable
import android.text.TextWatcher
import android.view.View
import android.widget.EditText
import android.widget.TextView

/** The message under a field with a wrong value. It goes away when the user edits the field. */
internal class ErrorNote(context: Context) : TextView(context) {
    fun show(message: String) {
        text = message
        visibility = View.VISIBLE
        post { requestRectangleOnScreen(android.graphics.Rect(0, 0, width, height)) }
    }
}

internal fun errorNote(context: Context, palette: BrowserColors, field: EditText) = ErrorNote(context).apply {
    val side = (12 * resources.displayMetrics.density).toInt()
    setPadding(side, side / 3, side, side / 3)
    textSize = 13f
    setTextColor(palette.error)
    accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
    visibility = View.GONE
    field.addTextChangedListener(object : TextWatcher {
        override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
        override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit
        override fun afterTextChanged(s: Editable?) { visibility = View.GONE }
    })
}
