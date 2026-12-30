package io.github.shajed99.straw.browser

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.InterceptPlatformTextInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.PlatformTextInputMethodRequest
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDataType
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.abs
import kotlin.math.roundToInt

private const val SEARCH = "Search or enter address"

/** The address pill above the row of buttons, on one surface at the bottom edge. */
@Composable
internal fun BottomBar(w: BrowserWindow, size: BarSize) {
    val bar = w.bar
    // Large words leave no room for the address beside them.
    val wide = LocalConfiguration.current.screenWidthDp.dp >= 600.dp * (textScale() / 1.15f).coerceAtLeast(1f)
    val sides = WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal)
    Surface(color = MaterialTheme.colorScheme.surfaceContainer, modifier = Modifier.fillMaxWidth()) {
        Box {
            Column(Modifier.windowInsetsPadding(sides)) {
                val aboveKeyboard = Modifier.onSizeChanged { size.typing = it.height }
                    .windowInsetsPadding(WindowInsets.ime.union(WindowInsets.navigationBars).only(WindowInsetsSides.Bottom))
                if (w.typing) AddressField(w, aboveKeyboard)
                else if (w.finding) FindBar(w, aboveKeyboard)
                else {
                    // Keeps its room until the page is resized, so a scroll leaves no empty strip.
                    val open by animateFloatAsState(if (!wide && (w.pillShown || w.pillAtRest)) 1f else 0f, label = "bar")
                    val seen by animateFloatAsState(if (w.pillShown) 1f else 0f, label = "pill")
                    SideEffect { if (wide) size.pill = 0 }
                    if (open > 0f) Box(Modifier.clipToBounds().layout { measurable, constraints ->
                        val placed = measurable.measure(constraints)
                        size.pill = placed.height
                        layout(placed.width, (placed.height * open).roundToInt()) { placed.place(0, 0) }
                    }.graphicsLayer { alpha = seen; translationY = (1 - seen) * this.size.height }) {
                        AddressPill(w, Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, top = 8.dp))
                    }
                    Column(Modifier.onSizeChanged { size.row = it.height }) {
                        Hint(w)
                        Buttons(w, wide)
                        Spacer(Modifier.windowInsetsBottomHeight(WindowInsets.navigationBars))
                    }
                }
            }
            if (bar.loading) LinearProgressIndicator(progress = { bar.progress / 100f }, Modifier.fillMaxWidth().height(2.dp),
                color = MaterialTheme.colorScheme.tertiary, trackColor = androidx.compose.ui.graphics.Color.Transparent,
                gapSize = 0.dp, drawStopIndicator = {})
        }
    }
}

/** Says what went wrong with a page that did load, or once what the button is for. */
@Composable
private fun Hint(w: BrowserWindow) {
    val problem = w.bar.problem?.takeIf { !w.bar.unreachable }
    val text = problem ?: if (w.showVideoHint) "Straw found a video. Tap to download it." else return
    Text(text, Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 10.dp)
        .semantics { liveRegion = androidx.compose.ui.semantics.LiveRegionMode.Polite },
        style = MaterialTheme.typography.bodyMedium, textAlign = androidx.compose.ui.text.style.TextAlign.Center,
        color = if (problem != null) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
internal fun AddressPill(w: BrowserWindow, modifier: Modifier = Modifier) {
    val bar = w.bar
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    Surface(shape = CircleShape, color = MaterialTheme.colorScheme.surfaceContainerHigh, modifier = modifier) {
        Row(Modifier.heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
            val said = if (bar.home) SEARCH else (if (bar.secret) "Private, " else "") + "${bar.host}. $SEARCH"
            Row(Modifier.weight(1f).heightIn(min = 48.dp).clip(CircleShape).clickable(role = Role.Button) { w.typing = true }
                .then(if (bar.home) Modifier else Modifier.clearAndSetSemantics {
                    contentDescription = said
                    role = Role.Button
                    onClick { w.typing = true; true }
                }).padding(start = 16.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (bar.secret) {
                    Glyph("shield", size = 18.dp)
                    if (!bar.home) Text("Private", style = MaterialTheme.typography.bodyMedium)
                }
                if (bar.home) {
                    if (!bar.secret) Glyph("search", size = 20.dp, tint = muted)
                    Text(SEARCH, color = muted, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyLarge)
                } else {
                    Glyph("lock", size = 16.dp, tint = muted)
                    // The end of a long name is the part that tells who owns the site.
                    Text(bar.host, Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.StartEllipsis,
                        fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.bodyLarge)
                }
            }
            if (!bar.home) IconButton(onClick = w::reload, Modifier.size(48.dp)) {
                Glyph(if (bar.loading) "close" else "reload", if (bar.loading) "Stop loading" else "Reload", size = 20.dp, tint = muted)
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun Buttons(w: BrowserWindow, wide: Boolean) {
    val bar = w.bar
    val density = LocalDensity.current
    val measurer = rememberTextMeasurer()
    val style = MaterialTheme.typography.labelLarge
    val words = centreWords(bar, w.hasDownloads)
    val gestures = WindowInsets.systemGestures
    val direction = LocalLayoutDirection.current
    BoxWithConstraints(Modifier.pointerInput(Unit) {
        var moved = 0f
        var ours = false
        detectHorizontalDragGestures(
            // Android's own back gesture starts at the edges.
            onDragStart = { moved = 0f; ours = it.x > gestures.getLeft(density, direction) && it.x < this.size.width - gestures.getRight(density, direction) },
            onDragEnd = { if (ours && abs(moved) > 76.dp.toPx()) w.swipe(if (moved < 0) 1 else -1) },
        ) { _, step -> moved += step }
    }) {
        // What does not fit goes in this order: Forward moves into the menu, the count onto the icon.
        val room = maxWidth
        fun width(text: String) = with(density) { measurer.measure(text, style).size.width.toDp() }
        val icons = 48.dp * 4 + 24.dp
        val count = if (bar.media > 1) " (${bar.media})" else ""
        val padding = 36.dp
        val forward = wide || room - icons >= width(words + count) + padding
        val counted = wide || room - icons + (if (forward) 0.dp else 48.dp) >= width(words + count) + padding
        val pictured = wide || room - icons + (if (forward) 0.dp else 48.dp) >= width(words + if (counted) count else "") + padding + 28.dp
        SideEffect { w.forwardInMenu = !forward }
        Row(Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween) {
            IconButton(onClick = w::backArrow, Modifier.size(48.dp), enabled = bar.canBack) { Glyph("back", "Back") }
            if (forward) IconButton(onClick = w::forward, Modifier.size(48.dp), enabled = bar.canForward) { Glyph("forward", "Forward") }
            if (wide) AddressPill(w, Modifier.weight(1f).padding(horizontal = 8.dp))
            if (words.isNotEmpty()) CentreButton(w, words, if (counted) count else "", pictured, badge = !counted && bar.media > 1,
                Modifier.then(if (wide) Modifier else Modifier.weight(1f)).padding(horizontal = 4.dp).wrapContentWidth())
            else if (!wide) Spacer(Modifier.weight(1f))
            val tabs = (if (bar.tabs == 1) "1 tab" else "${bar.tabs} tabs") + if (bar.secret) ", private" else ""
            Box(Modifier.size(48.dp).clip(CircleShape).combinedClickable(role = Role.Button, onClickLabel = "Show tabs",
                onLongClickLabel = "New tab", onLongClick = { w.newTab() }) { w.layer = BrowserWindow.Layer.Tabs }
                .clearAndSetSemantics { contentDescription = tabs }, contentAlignment = Alignment.Center) {
                Box(Modifier.size(24.dp).border(1.8.dp, LocalContentColor.current, RoundedCornerShape(6.dp)), contentAlignment = Alignment.Center) {
                    // The square does not grow with the text size, so neither does its number.
                    // The mark of a private page while the address is out of sight.
                    if (bar.secret && !w.pillShown) Glyph("shield", size = 16.dp)
                    else Text("${bar.tabs}", fontSize = with(density) { 12.dp.toSp() }, fontWeight = FontWeight.Bold, lineHeight = with(density) { 14.dp.toSp() })
                }
            }
            val active = w.downloads
            Box {
                IconButton(onClick = { w.layer = BrowserWindow.Layer.Menu }, Modifier.size(48.dp)) {
                    Glyph("more", if (active > 0) "Menu, $active active downloads" else "Menu")
                }
                if (active > 0) Badge(Modifier.align(Alignment.TopEnd).padding(4.dp).clearAndSetSemantics {},
                    containerColor = MaterialTheme.colorScheme.primary, contentColor = MaterialTheme.colorScheme.onPrimary) {
                    Text(if (active > 99) "99+" else "$active")
                }
            }
        }
    }
}

private fun centreWords(bar: BrowserWindow.Bar, canAdd: Boolean) = when {
    bar.home -> if (canAdd) "Add link" else ""
    bar.problem != null -> "Retry"
    bar.media == 0 -> "Find video"
    else -> "Download"
}

/** Always in the same place and always with words: the one button that finds or downloads the video. */
@Composable
private fun CentreButton(w: BrowserWindow, words: String, count: String, icon: Boolean, badge: Boolean, modifier: Modifier) {
    val bar = w.bar
    val found = words == "Download"
    val said = when {
        !found -> words
        bar.media > 1 -> "Download, ${bar.media} media found on this page"
        else -> "Download"
    }
    val click = { if (bar.home) w.leave("add") else w.pick() }
    val inside: @Composable RowScope.() -> Unit = {
        if (icon) {
            Glyph(when (words) { "Add link" -> "plus"; "Retry" -> "reload"; "Find video" -> "search"; else -> "down" }, size = 18.dp)
            Spacer(Modifier.width(8.dp))
        }
        // With very large text on a small screen the word gets smaller before it loses its end.
        Text(words + count, maxLines = 1, softWrap = false, autoSize = if (icon) null else TextAutoSize.StepBased(12.sp, LocalTextStyle.current.fontSize, 1.sp))
    }
    val base = Modifier.heightIn(min = 48.dp).semantics { contentDescription = said }
    val pad = PaddingValues(horizontal = if (icon) 16.dp else 10.dp, vertical = 8.dp)
    if (found) Box(modifier) {
        Button(click, base, contentPadding = pad, content = inside)
        if (badge) Badge(Modifier.align(Alignment.TopEnd).offset(6.dp, (-2).dp).clearAndSetSemantics {}, containerColor = MaterialTheme.colorScheme.tertiary,
            contentColor = if (w.palette.dark || bar.secret) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface) { Text("${bar.media}") }
    } else OutlinedButton(click, modifier.then(base), contentPadding = pad, border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.onSurface), content = inside)
}

/** The address as an editable line on top of the keyboard. [Suggestions] reads what is typed. */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
private fun AddressField(w: BrowserWindow, modifier: Modifier) {
    val focus = remember { FocusRequester() }
    var value by remember { mutableStateOf(w.address.let { TextFieldValue(it, TextRange(0, it.length)) }) }
    SideEffect { w.typed = value.text }
    // A suggestion's arrow puts its text here.
    LaunchedEffect(w.fill) { w.fill?.let { value = TextFieldValue(it, TextRange(it.length)); w.fill = null } }
    LaunchedEffect(Unit) { focus.requestFocus() }
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    Surface(shape = CircleShape, color = MaterialTheme.colorScheme.surfaceContainerHigh, modifier = modifier.fillMaxWidth().padding(12.dp, 8.dp),
        border = BorderStroke(2.dp, MaterialTheme.colorScheme.secondary)) {
        Row(Modifier.heightIn(min = 48.dp).padding(start = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            Glyph(if (w.bar.secret) "shield" else "search", size = 20.dp, tint = muted)
            NoLearning {
                BasicTextField(value, { value = it }, Modifier.weight(1f).padding(horizontal = 12.dp, vertical = 12.dp).focusRequester(focus)
                    .noAutofill().semantics { contentDescription = SEARCH }, singleLine = true,
                    textStyle = MaterialTheme.typography.bodyLarge.copy(color = MaterialTheme.colorScheme.onSurface),
                    cursorBrush = SolidColor(MaterialTheme.colorScheme.secondary),
                    keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, keyboardType = KeyboardType.Uri, imeAction = ImeAction.Go),
                    keyboardActions = KeyboardActions(onGo = { w.go(value.text) }),
                    decorationBox = { field ->
                        Box { if (value.text.isEmpty()) Text(SEARCH, color = muted, maxLines = 1, overflow = TextOverflow.Ellipsis); field() }
                    })
            }
            if (value.text.isNotEmpty()) IconButton(onClick = { value = TextFieldValue() }, Modifier.size(48.dp)) { Glyph("close", "Clear", size = 20.dp) }
        }
    }
}

/** Keyboards must not learn from what is typed in the browser. */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
internal fun NoLearning(content: @Composable () -> Unit) = InterceptPlatformTextInput(interceptor = { request, next ->
    next.startInputMethod(PlatformTextInputMethodRequest { info ->
        request.createInputConnection(info).also { info.imeOptions = info.imeOptions or android.view.inputmethod.EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING }
    })
}, content = content)

/** Password managers and other autofill services must not see it either. */
internal fun Modifier.noAutofill() = semantics { contentDataType = androidx.compose.ui.autofill.ContentDataType.None }

/** How much larger than usual the text is. Android 14 enlarges small text more than large text. */
@Composable
internal fun textScale() = with(LocalDensity.current) { 14.sp.toDp() / 14.dp }
@Composable
internal fun largeText() = textScale() >= 1.4f

/** Find in page, in place of the bar. */
@Composable
private fun FindBar(w: BrowserWindow, modifier: Modifier) {
    val focus = remember { FocusRequester() }
    var text by remember { mutableStateOf("") }
    LaunchedEffect(Unit) { focus.requestFocus() }
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    val some = (w.matches?.second ?: 0) > 0
    val number = @Composable {
        if (text.isNotEmpty()) w.matches?.let { (at, count) ->
            Text(if (count == 0) "None" else "$at/$count", Modifier.semantics {
                contentDescription = if (count == 0) "No matches" else "Match $at of $count"
                liveRegion = androidx.compose.ui.semantics.LiveRegionMode.Polite
            }, color = if (count == 0) MaterialTheme.colorScheme.error else muted, style = MaterialTheme.typography.bodyMedium)
        }
    }
    // Beside large words the number would leave no room for what is typed.
    val below = largeText()
    Row(modifier.fillMaxWidth().padding(12.dp, 8.dp, 4.dp, 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Surface(Modifier.weight(1f), shape = RoundedCornerShape(24.dp), color = MaterialTheme.colorScheme.surfaceContainerHigh) { Column {
            Row(Modifier.heightIn(min = 48.dp).padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                if (w.bar.secret) Glyph("shield", "Private", Modifier.padding(end = 8.dp), size = 18.dp)
                NoLearning {
                    BasicTextField(text, { text = it; w.find(it) }, Modifier.weight(1f).padding(vertical = 12.dp).focusRequester(focus)
                        .noAutofill().semantics { contentDescription = "Find in page" }, singleLine = true,
                        textStyle = MaterialTheme.typography.bodyLarge.copy(color = MaterialTheme.colorScheme.onSurface),
                        cursorBrush = SolidColor(MaterialTheme.colorScheme.secondary),
                        keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, imeAction = ImeAction.Search),
                        keyboardActions = KeyboardActions(onSearch = { w.findNext(true) }),
                        decorationBox = { field -> Box { if (text.isEmpty()) Text("Find in page", color = muted, maxLines = 1); field() } })
                }
                if (!below) number()
            }
            if (below) Box(Modifier.padding(start = 16.dp, end = 16.dp, bottom = 8.dp)) { number() }
        } }
        IconButton({ w.findNext(false) }, Modifier.size(48.dp), enabled = some) { Glyph("up", "Previous match") }
        IconButton({ w.findNext(true) }, Modifier.size(48.dp), enabled = some) { Glyph("below", "Next match") }
        IconButton(w::endFinding, Modifier.size(48.dp)) { Glyph("close", "Close find in page") }
    }
}
