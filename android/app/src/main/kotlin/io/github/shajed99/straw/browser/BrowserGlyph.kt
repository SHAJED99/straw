package io.github.shajed99.straw.browser

import android.graphics.*
import android.graphics.drawable.Drawable
import androidx.core.graphics.PathParser

/** Stroke icons shared by the toolbar and shortcut grid. */
internal class BrowserGlyph(name: String, tint: Int, private val px: Int) : Drawable() {
    private val path = PathParser.createPathFromPathData(when (name) {
        "home" -> "M3 10L12 3 21 10V21H15V14H9V21H3Z"
        "search" -> "M17 17L22 22 M18 10A8 8 0 1 1 2 10A8 8 0 1 1 18 10"
        "menu" -> "M3 6H21M3 12H21M3 18H21"
        "down" -> "M12 3V16M6 10L12 16 18 10M4 20H20"
        "back" -> "M15 5L8 12 15 19"
        "tabs" -> "M6 3H18Q21 3 21 6V18Q21 21 18 21H6Q3 21 3 18V6Q3 3 6 3Z"
        "plus" -> "M4 12H20M12 4V20"
        "close" -> "M5 5L19 19M5 19L19 5"
        "play" -> "M7 4L20 12 7 20Z"
        "lock" -> "M5 10H19V21H5ZM8 10V7A4 4 0 0 1 16 7V10"
        "book" -> "M6 3H18V21L12 16 6 21Z"
        "clock" -> "M12 7V12L16 14M21 12A9 9 0 1 1 3 12A9 9 0 1 1 21 12"
        "shield" -> "M12 2L21 6Q21 18 12 22Q3 18 3 6Z"
        "folder" -> "M2 6H10L12 8H22V20H2Z"
        "right" -> "M9 6L15 12 9 18"
        "check" -> "M5 12L10 17 20 7"
        "edit" -> "M4 16L16 4 20 8 8 20 3 21Z"
        "reload" -> "M20 10A8 8 0 1 0 19 16M20 4V10H14"
        "forward" -> "M9 5L16 12 9 19"
        "desktop" -> "M3 4H21V17H3ZM8 21H16M12 17V21"
        "share" -> "M9 9L15 6M9 15L15 18M9 12A3 3 0 1 1 3 12A3 3 0 1 1 9 12M21 5A3 3 0 1 1 15 5A3 3 0 1 1 21 5M21 19A3 3 0 1 1 15 19A3 3 0 1 1 21 19"
        "clear" -> "M4 6H20M9 3H15M6 6L7 21H17L18 6M10 10V17M14 10V17"
        "settings" -> "M3 7H8M12 7H21M3 17H13M17 17H21M12 7A2 2 0 1 1 8 7A2 2 0 1 1 12 7M17 17A2 2 0 1 1 13 17A2 2 0 1 1 17 17"
        "speed" -> "M4 19A10 10 0 1 1 20 19ZM12 15L17 9"
        else -> error("Unknown browser icon $name")
    })!!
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
}
