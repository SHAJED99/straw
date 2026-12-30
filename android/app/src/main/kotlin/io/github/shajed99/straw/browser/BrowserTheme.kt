package io.github.shajed99.straw.browser

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Straw's colours for Compose, from the same resources as the window (docs/BROWSER-DESIGN.md, "Colours"). */
private fun scheme(c: BrowserColors, secret: Boolean): ColorScheme {
    fun of(value: Int) = Color(value)
    if (secret) return darkColorScheme(
        primary = of(c.privateAccent), onPrimary = of(c.privateOnAccent), secondary = of(c.privateAccent), tertiary = of(c.privateAccent),
        background = of(c.privatePage), onBackground = of(c.privateText), surface = of(c.privatePage), onSurface = of(c.privateText),
        surfaceVariant = of(c.privateRaised), onSurfaceVariant = of(c.privateMuted),
        surfaceContainerLowest = of(c.privatePage), surfaceContainerLow = of(c.privateBar), surfaceContainer = of(c.privateBar),
        surfaceContainerHigh = of(c.privateRaised), surfaceContainerHighest = of(c.privateRaised),
        primaryContainer = of(c.privateRaised), onPrimaryContainer = of(c.privateText),
        secondaryContainer = of(c.privateRaised), onSecondaryContainer = of(c.privateText),
        outline = of(c.privateMuted), outlineVariant = of(c.privateRaised), error = of(c.privateError), surfaceTint = Color.Transparent,
        inverseSurface = of(c.privateText), inverseOnSurface = of(c.privatePage), inversePrimary = of(c.privateBar),
    )
    return (if (c.dark) darkColorScheme() else lightColorScheme()).copy(
        primary = of(c.accent), onPrimary = of(c.onAccent), secondary = of(c.link), tertiary = of(c.progress),
        background = of(c.page), onBackground = of(c.text), surface = of(c.page), onSurface = of(c.text),
        surfaceVariant = of(c.surface), onSurfaceVariant = of(c.muted),
        surfaceContainerLowest = of(c.sheet), surfaceContainerLow = of(c.sheet), surfaceContainer = of(c.bar),
        surfaceContainerHigh = of(c.dialog), surfaceContainerHighest = of(c.surface),
        primaryContainer = of(c.chosen), onPrimaryContainer = of(c.onChosen),
        secondaryContainer = of(c.chosen), onSecondaryContainer = of(c.onChosen),
        outline = of(c.outline), outlineVariant = of(c.surface), error = of(c.error), surfaceTint = Color.Transparent,
        inverseSurface = of(c.text), inverseOnSurface = of(c.page), inversePrimary = of(if (c.dark) c.onAccent else c.chosen),
    )
}

private val type = Typography().let {
    fun TextStyle.sized(size: Int, line: Int, weight: FontWeight = FontWeight.Normal) =
        copy(fontSize = size.sp, lineHeight = line.sp, fontWeight = weight, letterSpacing = 0.sp)
    it.copy(
        titleLarge = it.titleLarge.sized(22, 28, FontWeight.SemiBold),
        titleMedium = it.titleMedium.sized(16, 24, FontWeight.SemiBold),
        titleSmall = it.titleSmall.sized(14, 20, FontWeight.SemiBold),
        bodyLarge = it.bodyLarge.sized(16, 24), bodyMedium = it.bodyMedium.sized(14, 20), bodySmall = it.bodySmall.sized(12, 16),
        labelLarge = it.labelLarge.sized(14, 20, FontWeight.SemiBold), labelMedium = it.labelMedium.sized(12, 16, FontWeight.Medium),
    )
}

@Composable
internal fun StrawBrowserTheme(palette: BrowserColors, secret: Boolean, content: @Composable () -> Unit) {
    val colours = remember(palette, secret) { scheme(palette, secret) }
    MaterialTheme(colorScheme = colours, typography = type, content = content)
}

/** The sign of private pages, everywhere. */
@Composable
internal fun Mask(modifier: Modifier = Modifier, width: Dp = 24.dp, tint: Color = LocalContentColor.current) {
    val path = remember { PathParser().parsePathString(BrowserGlyph.MASK).toPath().apply { fillType = androidx.compose.ui.graphics.PathFillType.EvenOdd } }
    Canvas(modifier.size(width, width * 32 / 60)) {
        scale(this.size.width / 60f, androidx.compose.ui.geometry.Offset.Zero) { drawPath(path, tint) }
    }
}

/** One of the icons in [BrowserGlyph], filled when [solid]. Without [description] a screen reader skips it. */
@Composable
internal fun Glyph(name: String, description: String? = null, modifier: Modifier = Modifier, size: Dp = 24.dp, tint: Color = LocalContentColor.current, solid: Boolean = false) {
    if (name == "mask") return Mask(if (description == null) modifier else modifier.semantics { contentDescription = description }, size, tint)
    val path = remember(name) { PathParser().parsePathString(BrowserGlyph.data(name)).toPath() }
    val flip = name in directional && LocalLayoutDirection.current == LayoutDirection.Rtl
    val described = if (description == null) modifier else modifier.semantics { contentDescription = description }
    Canvas(described.size(size)) {
        scale(if (flip) -1f else 1f, 1f) {
            scale(this.size.width / 24f, androidx.compose.ui.geometry.Offset.Zero) {
                if (solid) drawPath(path, tint)
                drawPath(path, tint, style = Stroke(1.8f, cap = StrokeCap.Round, join = StrokeJoin.Round))
            }
        }
    }
}
private val directional = setOf("back", "forward", "right")
