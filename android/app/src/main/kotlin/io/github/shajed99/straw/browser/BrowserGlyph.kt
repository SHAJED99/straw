package io.github.shajed99.straw.browser

import android.graphics.*
import android.graphics.drawable.Drawable
import androidx.core.graphics.PathParser

/** Stroke icons shared by the toolbar and shortcut grid. */
internal class BrowserGlyph(name: String, tint: Int, private val px: Int) : Drawable() {
    private val path = PathParser.createPathFromPathData(data(name))!!
    private val pen = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = tint
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
        strokeWidth = 1.8f
    }
    override fun draw(canvas: Canvas) {
        val checkpoint = canvas.save()
        canvas.translate(bounds.left.toFloat(), bounds.top.toFloat())
        canvas.scale(bounds.width()/24f, bounds.height()/24f)
        canvas.drawPath(path, pen)
        canvas.restoreToCount(checkpoint)
    }
    override fun getIntrinsicWidth() = px
    override fun getIntrinsicHeight() = px
    override fun getOpacity() = PixelFormat.TRANSLUCENT
    override fun setAlpha(alpha: Int) { pen.alpha = alpha; invalidateSelf() }
    override fun setColorFilter(filter: ColorFilter?) { pen.colorFilter = filter; invalidateSelf() }

    companion object {
        /** The sign of private pages: a filled carnival mask with open eyes, 60 wide and 32 high. */
        const val MASK = "M30 7C40 0 52 -1 59 4C60 18 52 32 42 31C36 30 34 23 30 23C26 23 24 30 18 31C8 32 0 18 1 4C8 -1 20 0 30 7Z" +
            "M10 14A6 4.5 0 1 0 22 14A6 4.5 0 1 0 10 14ZM38 14A6 4.5 0 1 0 50 14A6 4.5 0 1 0 38 14Z"

        /** The outline of an icon on a 24 by 24 field. */
        fun data(name: String) = when (name) {
            "home" -> "M3 10L12 3 21 10V21H15V14H9V21H3Z"
            "search" -> "M17 17L22 22 M18 10A8 8 0 1 1 2 10A8 8 0 1 1 18 10"
            "menu" -> "M3 6H21M3 12H21M3 18H21"
            "down" -> "M12 3V16M6 10L12 16 18 10M4 20H20"
            "back" -> "M20 12H4M11 5L4 12 11 19"
            "tabs" -> "M6 3H18Q21 3 21 6V18Q21 21 18 21H6Q3 21 3 18V6Q3 3 6 3Z"
            "plus" -> "M4 12H20M12 4V20"
            "close" -> "M5 5L19 19M5 19L19 5"
            "play" -> "M7 4L20 12 7 20Z"
            "lock" -> "M5 10H19V21H5ZM8 10V7A4 4 0 0 1 16 7V10"
            "book" -> "M6 3H18V21L12 16 6 21Z"
            "clock" -> "M12 7V12L16 14M21 12A9 9 0 1 1 3 12A9 9 0 1 1 21 12"
            "scan" -> "M4 8V4H8M16 4H20V8M20 16V20H16M8 20H4V16M10 8.5L15.5 12 10 15.5Z"
            "shield" -> "M12 2L21 6Q21 18 12 22Q3 18 3 6Z"
            "folder" -> "M2 6H10L12 8H22V20H2Z"
            "right" -> "M9 6L15 12 9 18"
            "check" -> "M5 12L10 17 20 7"
            "edit" -> "M4 16L16 4 20 8 8 20 3 21Z"
            "reload" -> "M20 10A8 8 0 1 0 19 16M20 4V10H14"
            "forward" -> "M4 12H20M13 5L20 12 13 19"
            "desktop" -> "M3 4H21V17H3ZM8 21H16M12 17V21"
            "share" -> "M9 9L15 6M9 15L15 18M9 12A3 3 0 1 1 3 12A3 3 0 1 1 9 12M21 5A3 3 0 1 1 15 5A3 3 0 1 1 21 5M21 19A3 3 0 1 1 15 19A3 3 0 1 1 21 19"
            "clear" -> "M4 6H20M9 3H15M6 6L7 21H17L18 6M10 10V17M14 10V17"
            "settings" -> "M3 7H8M12 7H21M3 17H13M17 17H21M12 7A2 2 0 1 1 8 7A2 2 0 1 1 12 7M17 17A2 2 0 1 1 13 17A2 2 0 1 1 17 17"
            "speed" -> "M4 19A10 10 0 1 1 20 19ZM12 15L17 9"
            "more" -> "M12.6 5A.6 .6 0 1 1 11.4 5A.6 .6 0 1 1 12.6 5M12.6 12A.6 .6 0 1 1 11.4 12A.6 .6 0 1 1 12.6 12M12.6 19A.6 .6 0 1 1 11.4 19A.6 .6 0 1 1 12.6 19"
            "globe" -> "M21 12A9 9 0 1 1 3 12A9 9 0 1 1 21 12M3 12H21M12 3Q16.5 7 16.5 12Q16.5 17 12 21Q7.5 17 7.5 12Q7.5 7 12 3"
            "paste" -> "M8 5H5V21H19V5H16M9 3H15V7H9Z"
            "find" -> "M12 21H5V3H14L19 8V11M14 3V8H19M19 17A3 3 0 1 1 13 17A3 3 0 1 1 19 17M18.2 19.2L21 22"
            "fill" -> "M18 18L7 7M7 15V7H15"
            "file" -> "M6 3H14L19 8V21H6ZM14 3V8H19"
            "captions" -> "M3 5H21V19H3ZM7 11H11M13 11H17M7 15H9M11 15H17"
            "up" -> "M5 15L12 8 19 15"
            "below" -> "M5 9L12 16 19 9"
            "offline" -> "M3 3L21 21M8 8.5A5 5 0 0 0 7 18H17M11 6.2A6 6 0 0 1 17.5 11A3.6 3.6 0 0 1 20.6 16"
            else -> error("Unknown browser icon $name")
        }
    }
}
