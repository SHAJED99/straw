package io.github.shajed99.straw.browser

import android.view.ViewGroup
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.offset
import androidx.compose.ui.viewinterop.AndroidView

/** The page or Home, the bottom bar and whatever is open above them. */
@Composable
internal fun BrowserScreen(w: BrowserWindow) {
    val bar = w.bar
    StrawBrowserTheme(w.palette, bar.secret) {
        val density = LocalDensity.current
        val keyboard = WindowInsets.ime.getBottom(density)
        // A keyboard that closes ends typing: Back reaches the keyboard before it reaches the browser.
        var opened by remember { mutableStateOf(false) }
        // Another app in front also closes it, and must not lose what was typed.
        val focused = androidx.compose.ui.platform.LocalWindowInfo.current.isWindowFocused
        LaunchedEffect(w.typing, keyboard > 0, focused) {
            if (!w.typing || !focused) opened = false
            else if (keyboard > 0) opened = true
            else if (opened) { kotlinx.coroutines.delay(300); w.typing = false }
        }
        val pageTyping = keyboard > 0 && !w.typing && !w.finding && !bar.home && w.layer == null
        // A screen reader must not reach what a full screen hides.
        val covered = w.typing || w.fullscreen != null || w.layer in setOf(BrowserWindow.Layer.Tabs, BrowserWindow.Layer.History, BrowserWindow.Layer.Bookmarks)
        SideEffect {
            w.pageTyping = pageTyping
            w.stage.importantForAccessibility = if (covered) android.view.View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
                else android.view.View.IMPORTANT_FOR_ACCESSIBILITY_AUTO
        }
        val size = remember { BarSize() }
        val bottom = when {
            pageTyping -> keyboard
            w.finding -> size.typing
            w.pillAtRest -> size.row + size.pill
            else -> size.row
        }
        val sides = WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Top)
        CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.onSurface, LocalSecret provides { w.secretShown }) {
            Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface)) {
                Box(Modifier.fillMaxSize().windowInsetsPadding(sides).spaceBelow(bottom)) {
                    AndroidView(factory = { w.stage.also { (it.parent as? ViewGroup)?.removeView(it) } }, Modifier.fillMaxSize())
                    if (covered) Unit
                    else if (bar.home) HomePage(w)
                    else if (bar.unreachable) PageError(w)
                }
                if (w.typing) Suggestions(w, Modifier.fillMaxSize().windowInsetsPadding(sides).spaceBelow(size.typing))
                Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth()) {
                    if (!pageTyping && (w.typing || !covered)) BottomBar(w, size)
                }
                w.layer?.let { Panels(w, it) }
                w.download?.let { key(it) { DownloadSheet(w, it) } }
                w.held?.let { LinkSheet(w, it) }
                w.question?.let { key(it) { QuestionDialog(w, it) } }
                w.choices?.let { ChoiceDialog(it) { w.choices = null } }
                w.fullscreen?.let { FullScreen(w, it) }
                // Above the bar, or above the button of the tab list.
                val lift = with(density) { if (w.layer != null) 84.dp + WindowInsets.navigationBars.getBottom(density).toDp() else (if (w.typing) size.typing else bottom).toDp() }
                SnackbarHost(w.snackbars, Modifier.align(Alignment.BottomCenter).windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal)).padding(bottom = lift))
            }
        }
    }
}

/** Measured heights in pixels. The page is laid out above them. */
@Stable
internal class BarSize {
    var pill by mutableIntStateOf(0)
    var row by mutableIntStateOf(0)
    var typing by mutableIntStateOf(0)
}

private fun Modifier.spaceBelow(px: Int) = layout { measurable, constraints ->
    val placed = measurable.measure(constraints.offset(vertical = -px))
    layout(placed.width, placed.height + px) { placed.place(0, 0) }
}

@Composable
private fun PageError(w: BrowserWindow) {
    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface).verticalScroll(rememberScrollState()).padding(28.dp),
        verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
        Glyph("offline", size = 48.dp, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(16.dp))
        Text("Could not load this page", Modifier.semantics { heading(); liveRegion = androidx.compose.ui.semantics.LiveRegionMode.Polite }, style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center)
        Spacer(Modifier.height(8.dp))
        Text(w.bar.problem?.takeIf { it != "Could not load page." } ?: "${w.bar.host} did not answer. Check your connection and the address, then try again.",
            color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center, style = MaterialTheme.typography.bodyLarge)
        Spacer(Modifier.height(24.dp))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            OutlinedButton(onClick = w::home, Modifier.heightIn(min = 48.dp)) { Text("Home") }
            Button(onClick = w::tryAgain, Modifier.heightIn(min = 48.dp)) { Text("Try again") }
        }
    }
}

/** The video fills the window. Its buttons show for a moment after each touch, and always with a screen reader. */
@Composable
private fun FullScreen(w: BrowserWindow, video: android.view.View) {
    val reader = remember(w.touches) { w.usesScreenReader }
    var shown by remember { mutableStateOf(true) }
    LaunchedEffect(w.touches, reader) {
        shown = true
        if (!reader) { kotlinx.coroutines.delay(3200); shown = false }
    }
    Box(Modifier.fillMaxSize().background(Color.Black)) {
        key(video) { AndroidView(factory = { video.also { (it.parent as? ViewGroup)?.removeView(it) } }, Modifier.fillMaxSize()) }
        androidx.compose.animation.AnimatedVisibility(shown, Modifier.align(Alignment.TopEnd).windowInsetsPadding(WindowInsets.displayCutout).padding(16.dp),
            enter = androidx.compose.animation.fadeIn(), exit = androidx.compose.animation.fadeOut()) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                val colours = ButtonDefaults.buttonColors(containerColor = Color(0xdd0A1F20), contentColor = Color.White)
                Button(onClick = w::scan, Modifier.heightIn(min = 48.dp), colors = colours) {
                    Glyph("down", size = 20.dp); Spacer(Modifier.width(8.dp)); Text("Download")
                }
                Button(onClick = w::exitFull, Modifier.heightIn(min = 48.dp), colors = colours) { Text("Exit") }
            }
        }
    }
}
