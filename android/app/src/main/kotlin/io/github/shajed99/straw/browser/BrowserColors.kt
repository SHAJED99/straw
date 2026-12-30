package io.github.shajed99.straw.browser

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import io.github.shajed99.straw.R

/** Straw's colours for the browser window and its sheets, from res/values/browser_theme.xml. */
internal class BrowserColors(private val context: Context, val dark: Boolean) {
    private fun pick(light: Int, night: Int) = context.getColor(if (dark) night else light)

    val page = pick(R.color.straw_light_surface, R.color.straw_dark_surface)
    val sheet = pick(R.color.straw_light_surface_container_low, R.color.straw_dark_surface_container_low)
    val bar = pick(R.color.straw_light_surface_container, R.color.straw_dark_surface_container)
    val dialog = pick(R.color.straw_light_surface_container_high, R.color.straw_dark_surface_container_high)
    val surface = pick(R.color.straw_light_surface_container_highest, R.color.straw_dark_surface_container_highest)
    val text = pick(R.color.straw_light_on_surface, R.color.straw_dark_on_surface)
    val muted = pick(R.color.straw_light_on_surface_variant, R.color.straw_dark_on_surface_variant)
    val accent = pick(R.color.straw_light_primary, R.color.straw_dark_primary)
    val onAccent = pick(R.color.straw_light_on_primary, R.color.straw_dark_on_primary)
    val link = pick(R.color.straw_light_secondary, R.color.straw_dark_secondary)
    val progress = pick(R.color.straw_light_tertiary, R.color.straw_dark_tertiary)
    val outline = pick(R.color.straw_light_outline, R.color.straw_dark_outline)
    val chosen = pick(R.color.straw_light_secondary_container, R.color.straw_dark_secondary_container)
    val onChosen = pick(R.color.straw_light_on_secondary_container, R.color.straw_dark_on_secondary_container)
    val error = pick(R.color.straw_light_error, R.color.straw_dark_error)
    val secret = pick(R.color.straw_light_tertiary_container, R.color.straw_dark_tertiary_container)

    val privatePage = context.getColor(R.color.straw_private_page)
    val privateBar = context.getColor(R.color.straw_private_bar)
    val privateRaised = context.getColor(R.color.straw_private_raised)
    val privateText = context.getColor(R.color.straw_private_text)
    val privateMuted = context.getColor(R.color.straw_private_muted)
    val privateAccent = context.getColor(R.color.straw_private_accent)
    val privateOnAccent = context.getColor(R.color.straw_private_on_accent)
    val privateError = context.getColor(R.color.straw_private_error)

    /** Touch feedback inside a rounded shape; null for a circle around an icon. */
    fun ripple(corner: Int?, tint: Int = text): RippleDrawable {
        val density = context.resources.displayMetrics.density
        val color = ColorStateList.valueOf(tint and 0xffffff or (0x24 shl 24))
        if (corner == null) return RippleDrawable(color, null, null).apply { radius = (24 * density).toInt() }
        return RippleDrawable(color, null, GradientDrawable().apply {
            setColor(Color.WHITE)
            cornerRadius = corner * density
        })
    }

    companion object {
        fun window(dark: Boolean) = if (dark) R.style.StrawBrowserDark else R.style.StrawBrowserLight
        fun sheet(dark: Boolean) = if (dark) R.style.StrawSheetDark else R.style.StrawSheetLight
    }
}
