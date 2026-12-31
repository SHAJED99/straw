package io.github.shajed99.straw.browser

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.shajed99.straw.browser.BrowserWindow.Layer

@Composable
internal fun Panels(w: BrowserWindow, layer: Layer) = when (layer) {
    Layer.Tabs -> TabsPanel(w)
    Layer.Menu -> MenuSheet(w)
    Layer.History -> SavedPanel(w, true)
    Layer.Bookmarks -> SavedPanel(w, false)
    Layer.Speed -> SpeedSheet(w)
    Layer.ClearData -> Confirm("Clear site data?",
        "Remove cookies, cached pages and website storage in normal tabs. This signs you out. Sites where you allowed ads are forgotten too. History, bookmarks and downloads stay.",
        "Clear", { w.layer = null }) { w.clearSiteData() }
}

@Composable
internal fun Confirm(title: String, text: String, action: String, close: () -> Unit, run: () -> Unit) =
    AlertDialog(onDismissRequest = close, title = { Text(title) }, text = { Text(text, style = MaterialTheme.typography.bodyLarge) },
        confirmButton = { TextButton(onClick = { close(); run() }) { Text(action) } }, dismissButton = { TextButton(onClick = close) { Text("Cancel") } })

/** A full screen over the page. */
@Composable
private fun Panel(content: @Composable ColumnScope.() -> Unit) =
    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface) {
        Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing), content = content)
    }

@Composable
private fun SearchLine(value: String, hint: String, modifier: Modifier = Modifier, change: (String) -> Unit) {
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    val keyboard = androidx.compose.ui.platform.LocalSoftwareKeyboardController.current
    Surface(modifier.fillMaxWidth(), shape = CircleShape, color = MaterialTheme.colorScheme.surfaceContainer) {
        Row(Modifier.heightIn(min = 48.dp).padding(start = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            Glyph("search", size = 20.dp, tint = muted)
            NoLearning {
                BasicTextField(value, change, Modifier.weight(1f).padding(12.dp).noAutofill().semantics { contentDescription = hint }, singleLine = true,
                    textStyle = MaterialTheme.typography.bodyLarge.copy(color = MaterialTheme.colorScheme.onSurface),
                    cursorBrush = SolidColor(MaterialTheme.colorScheme.secondary), keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, imeAction = ImeAction.Search),
                    // The list is already filtered; this makes room to see it.
                    keyboardActions = androidx.compose.foundation.text.KeyboardActions(onSearch = { keyboard?.hide() }),
                    decorationBox = { field -> Box { if (value.isEmpty()) Text(hint, color = muted, maxLines = 1); field() } })
            }
            if (value.isNotEmpty()) IconButton({ change("") }, Modifier.size(48.dp)) { Glyph("close", "Clear search", size = 20.dp) }
        }
    }
}

@Composable
private fun Empty(title: String, text: String, action: String? = null, run: () -> Unit = {}) =
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(32.dp), Arrangement.Center, Alignment.CenterHorizontally) {
        Text(title, style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
        Text(text, Modifier.padding(top = 8.dp, bottom = 20.dp), color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center, style = MaterialTheme.typography.bodyLarge)
        if (action != null) Button(run, Modifier.heightIn(min = 48.dp)) { Text(action) }
    }

// Tabs

@Composable
private fun TabsPanel(w: BrowserWindow) {
    var secret by remember { mutableStateOf(w.bar.secret) }
    var search by remember { mutableStateOf("") }
    var closing by remember { mutableStateOf(false) }
    // The private group keeps its own colours, also while a normal tab is open.
    StrawBrowserTheme(w.palette, secret) {
        val all = remember(w.changes) { w.tabs.toList() }
        val group = all.filter { it.privateTab == secret }
        val found = group.filter { search.isBlank() || w.titleOf(it).contains(search.trim(), true) || it.url.orEmpty().contains(search.trim(), true) }
        DisposableEffect(secret) { w.listsPrivate(secret); onDispose { w.listsPrivate(false) } }
        val add = if (secret) "New private tab" else "New tab"
        val switch = @Composable { modifier: Modifier ->
            SingleChoiceSegmentedButtonRow(modifier.fillMaxWidth()) {
                for ((i, name) in listOf("Normal", "Private").withIndex()) {
                    val count = all.count { it.privateTab == (i == 1) }
                    SegmentedButton(secret == (i == 1), { secret = i == 1; search = "" }, SegmentedButtonDefaults.itemShape(i, 2),
                        Modifier.heightIn(min = 48.dp).semantics { contentDescription = "$name tabs, $count" },
                        colors = SegmentedButtonDefaults.colors(activeContainerColor = MaterialTheme.colorScheme.secondaryContainer,
                            activeContentColor = MaterialTheme.colorScheme.onSecondaryContainer)) { Text(if (largeText()) name else "$name ($count)", maxLines = 1) }
                }
            }
        }
        val none: (Pair<String, String>)? = when {
            group.isEmpty() -> if (secret) "No private tabs" to "Pages in private tabs are not remembered." else "No open tabs" to "Open a tab to start browsing."
            found.isEmpty() -> "No matching tabs" to "No open tab has “${search.trim()}” in its name or address."
            else -> null
        }
        // On a low screen everything but the title scrolls, else no room is left for the tabs.
        val low = androidx.compose.ui.platform.LocalConfiguration.current.screenHeightDp < 480
        val typing = WindowInsets.ime.getBottom(androidx.compose.ui.platform.LocalDensity.current) > 0
        // It stays while it hides tabs, else the filter could not be removed.
        val searching = group.size > 1 || group.isNotEmpty() && search.isNotEmpty()
        val above = if (!low) 0 else if (searching) 2 else 1
        Panel {
            Row(Modifier.padding(start = 16.dp, end = 4.dp, top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Tabs", Modifier.weight(1f).semantics { heading() }, style = MaterialTheme.typography.titleLarge)
                if (group.isNotEmpty()) TextButton({ closing = true }, Modifier.heightIn(min = 48.dp)) { Text("Close all", color = MaterialTheme.colorScheme.secondary) }
                if (low) IconButton({ w.newTab(secret) }, Modifier.size(48.dp)) { Glyph("plus", add) }
                IconButton({ w.layer = null }, Modifier.size(48.dp)) { Glyph("close", "Return to page") }
            }
            if (!low) switch(Modifier.padding(16.dp, 8.dp))
            if (!low && searching) SearchLine(search, "Search tabs", Modifier.padding(16.dp, 4.dp)) { search = it }
            Box(Modifier.weight(1f).fillMaxWidth()) {
                if (!low && none != null) Empty(none.first, none.second)
                else LazyVerticalGrid(GridCells.Adaptive(136.dp), Modifier.fillMaxSize(),
                    state = rememberLazyGridState(found.indexOfFirst { it === w.current }.let { if (it < 0) 0 else it + above }), contentPadding = PaddingValues(16.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    if (low) {
                        item("switch", { GridItemSpan(maxLineSpan) }) { switch(Modifier) }
                        if (searching) item("search", { GridItemSpan(maxLineSpan) }) { SearchLine(search, "Search tabs") { search = it } }
                        if (none != null) item("none", { GridItemSpan(maxLineSpan) }) {
                            Column(Modifier.padding(16.dp), Arrangement.spacedBy(8.dp), Alignment.CenterHorizontally) {
                                Text(none.first, style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
                                Text(none.second, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
                            }
                        }
                    }
                    items(found, key = { it.id }) { tab -> TabCard(w, tab, group.indexOf(tab) + 1) }
                }
            }
            if (!low && !typing) Button({ w.newTab(secret) }, Modifier.fillMaxWidth().padding(16.dp).heightIn(min = 52.dp)) {
                Glyph("plus", size = 20.dp); Spacer(Modifier.width(8.dp)); Text(add)
            }
            if (closing) Confirm(if (secret) "Close all private tabs?" else "Close all normal tabs?",
                if (group.size == 1) "1 tab will close." else "${group.size} tabs will close.", "Close all", { closing = false }) { w.closeAll(secret) }
        }
    }
}

@Composable
private fun TabCard(w: BrowserWindow, tab: BrowserTab, number: Int) {
    val active = tab === w.current
    val title = if (tab.privateTab && tab.home) "Private $number" else w.titleOf(tab)
    val shape = RoundedCornerShape(16.dp)
    Surface(Modifier.fillMaxWidth().then(if (active) Modifier.border(3.dp, MaterialTheme.colorScheme.secondary, shape) else Modifier),
        shape = shape, color = MaterialTheme.colorScheme.surfaceContainer) {
        Column {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (!tab.privateTab && !tab.home) Box(Modifier.padding(start = 12.dp)) { SiteIcon(w, BrowserSource.page(tab.url)?.host, 18.dp) { Glyph("globe", size = 18.dp) } }
                Text(title, Modifier.weight(1f).clickable(role = Role.Button) { w.select(tab) }.padding(start = 10.dp, top = 14.dp, bottom = 14.dp)
                    .semantics { selected = active }, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleSmall)
                IconButton({ w.closeTab(tab) }, Modifier.size(48.dp)) { Glyph("close", "Close $title", size = 18.dp) }
            }
            val picture = tab.preview
            Box(Modifier.fillMaxWidth().aspectRatio(160f / 180f).clearAndSetSemantics {}.clickable { w.select(tab) }
                .background(MaterialTheme.colorScheme.surfaceContainerHigh), contentAlignment = Alignment.Center) {
                if (picture != null && !tab.home) Image(picture.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop, alignment = Alignment.TopCenter)
                else Glyph(if (tab.privateTab) "mask" else if (tab.home) "home" else "globe", size = 44.dp, tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

/** A sheet is a window of its own, where Android would shade the strip behind the phone's buttons. */
@Composable
internal fun ClearStrip() {
    val view = androidx.compose.ui.platform.LocalView.current
    LaunchedEffect(view) {
        val window = generateSequence(view as android.view.ViewParent) { it.parent }.firstNotNullOfOrNull { (it as? androidx.compose.ui.window.DialogWindowProvider)?.window }
        if (android.os.Build.VERSION.SDK_INT >= 29) window?.isNavigationBarContrastEnforced = false
    }
}

// Menu

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun MenuSheet(w: BrowserWindow) {
    val tab = w.current ?: return
    val bar = w.bar
    fun run(action: () -> Unit): () -> Unit = { w.layer = null; action() }
    ModalBottomSheet({ w.layer = null }, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow) {
        ClearStrip()
        Column(Modifier.verticalScroll(rememberScrollState()).padding(start = 16.dp, end = 16.dp, bottom = 16.dp), Arrangement.spacedBy(12.dp)) {
            if (!bar.home) {
                val saved = w.store.isBookmarked(tab.url.orEmpty())
                val quick = (if (bar.secret) emptyList() else listOf<@Composable RowScope.() -> Unit>(
                    { Quick(if (saved) "Remove bookmark" else "Bookmark", "book", saved, run { w.toggleBookmark() }) },
                    { Quick("Share", "share", null, run { w.sharePage() }) })) + listOf<@Composable RowScope.() -> Unit>(
                    { Quick("Find in page", "find", null, run { w.startFinding() }) },
                    { Quick("Desktop site", "desktop", tab.showsDesktop, run { tab.setDesktop(!tab.showsDesktop) }) })
                // Two in a row when the words are large, so none breaks in the middle.
                for (line in quick.chunked(if (largeText()) 2 else 4)) Row(Modifier.fillMaxWidth()) { line.forEach { it() } }
            }
            // A page with an error has nothing to scan. It offers Try again itself.
            val ads = w.adsBlocked
            if (!bar.home && (bar.problem == null || ads != null)) Sheet {
                if (bar.problem == null) MenuRow("Scan for videos", "scan", run { w.scan() }, below = "Look for videos on this page")
                if (ads != null) Row(Modifier.fillMaxWidth().toggleable(ads, role = Role.Switch) { on -> w.layer = null; w.blockAds(on) }
                    .heightIn(min = 52.dp).padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Glyph("shield", size = 22.dp, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text("Block ads on this site", Modifier.weight(1f).padding(horizontal = 16.dp, vertical = 12.dp), style = MaterialTheme.typography.bodyLarge)
                    Switch(ads, null)
                }
            }
            // The share sheet's browser has no Downloads, so its private start page would have an empty menu.
            Sheet {
                if (w.hasDownloads) MenuRow("Downloads", "down", run { w.leave("downloads") }, if (w.downloads > 0) "${w.downloads} active" else null)
                else MenuRow(if (bar.secret) "New private tab" else "New tab", "plus", run { w.newTab() })
                if (!bar.secret) {
                    MenuRow("Bookmarks", "book", { w.layer = Layer.Bookmarks })
                    MenuRow("History", "clock", { w.layer = Layer.History })
                }
            }
            if (!bar.home || !bar.secret || w.hasDownloads) Sheet {
                if (!bar.home) MenuRow("Playback speed", "speed", { w.layer = Layer.Speed }, tab.speed?.let { "$it×" })
                if (!bar.secret) MenuRow("Clear site data", "clear", { w.layer = Layer.ClearData })
                if (w.hasDownloads) MenuRow("Settings", "settings", run { w.leave("settings") })
            }
        }
    }
}

@Composable
private fun Sheet(content: @Composable ColumnScope.() -> Unit) = Group(content = content)

/** [on] is null for an action and tells the state of a toggle. */
@Composable
private fun RowScope.Quick(name: String, icon: String, on: Boolean?, click: () -> Unit) {
    val colours = MaterialTheme.colorScheme
    Column(Modifier.weight(1f).clip(RoundedCornerShape(16.dp)).clickable(role = Role.Button, onClick = click)
        .semantics { if (on != null && name == "Desktop site") stateDescription = if (on) "On" else "Off" }.padding(vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.size(48.dp).background(if (on == true) colours.primary else colours.surfaceContainer, CircleShape), contentAlignment = Alignment.Center) {
            Glyph(if (on == true && name == "Desktop site") "check" else icon, tint = if (on == true) colours.onPrimary else colours.onSurface)
        }
        Text(name, Modifier.padding(top = 6.dp), textAlign = TextAlign.Center, style = MaterialTheme.typography.labelMedium)
    }
}

@Composable
private fun MenuRow(name: String, icon: String, click: () -> Unit, detail: String? = null, below: String? = null) =
    Row(Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = click).heightIn(min = 52.dp).padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
        Glyph(icon, size = 22.dp, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Column(Modifier.weight(1f).padding(horizontal = 16.dp, vertical = 12.dp)) {
            Text(name, style = MaterialTheme.typography.bodyLarge)
            if (below != null) Text(below, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
        }
        if (detail != null) Text(detail, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
    }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SpeedSheet(w: BrowserWindow) = ModalBottomSheet({ w.layer = null }, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    containerColor = MaterialTheme.colorScheme.surfaceContainerLow) {
    ClearStrip()
    Column(Modifier.verticalScroll(rememberScrollState()).padding(start = 16.dp, end = 16.dp, bottom = 16.dp)) {
        Text("Playback speed", Modifier.padding(4.dp, 0.dp, 4.dp, 12.dp).semantics { heading() }, style = MaterialTheme.typography.titleMedium)
        Group {
            for (rate in listOf("0.5", "0.75", "1", "1.25", "1.5", "1.75", "2")) {
                val on = (w.current?.speed ?: "1") == rate
                Row(Modifier.fillMaxWidth().clickable(role = Role.RadioButton) { w.layer = null; w.setSpeed(rate) }.semantics { selected = on }
                    .heightIn(min = 48.dp).padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("$rate×", Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
                    if (on) Glyph("check", size = 20.dp, tint = MaterialTheme.colorScheme.secondary)
                }
            }
        }
    }
}

// History and bookmarks

@Composable
private fun SavedPanel(w: BrowserWindow, history: Boolean) {
    var search by remember { mutableStateOf("") }
    var clearing by remember { mutableStateOf(false) }
    var renaming by remember { mutableStateOf<SavedPage?>(null) }
    val all = remember(w.changes, history) { if (history) w.store.history else w.store.bookmarks }
    val found = all.filter { search.isBlank() || w.store.nameOf(it).contains(search.trim(), true) || it.url.contains(search.trim(), true) }
    val name = if (history) "History" else "Bookmarks"
    Panel {
        Row(Modifier.padding(4.dp, 4.dp, 8.dp, 4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton({ w.layer = null }, Modifier.size(48.dp)) { Glyph("back", "Back") }
            Text(name, Modifier.weight(1f).padding(start = 8.dp).semantics { heading() }, style = MaterialTheme.typography.titleLarge)
            if (all.isNotEmpty()) TextButton({ clearing = true }, Modifier.heightIn(min = 48.dp)) { Text("Clear", color = MaterialTheme.colorScheme.secondary) }
        }
        // On a low screen the search scrolls away with the list, else the keyboard hides all results.
        val low = androidx.compose.ui.platform.LocalConfiguration.current.screenHeightDp < 480
        val line = @Composable { modifier: Modifier -> SearchLine(search, if (history) "Search history" else "Search bookmarks", modifier) { search = it } }
        if (all.isNotEmpty() && !low) line(Modifier.padding(16.dp, 4.dp))
        if (all.isEmpty()) Empty(if (history) "No history yet" else "No bookmarks yet",
            if (history) "Pages you open in normal tabs appear here." else "Open the menu on a page and tap Bookmark.")
        else if (found.isEmpty() && !low) Empty("Nothing found", "No page has “${search.trim()}” in its name or address.")
        else {
            val groups = if (history) SavedDays.group(found) else listOf(null to found)
            LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp, 8.dp)) {
                if (low) item(key = "search") { line(Modifier.padding(bottom = 4.dp)) }
                if (found.isEmpty()) item(key = "nothing") {
                    Text("No page has “${search.trim()}” in its name or address.", Modifier.padding(16.dp), style = MaterialTheme.typography.bodyLarge)
                }
                for ((day, pages) in groups) {
                    if (day != null) item(key = day) { Text(day, Modifier.padding(4.dp, 16.dp, 4.dp, 8.dp).semantics { heading() }, style = MaterialTheme.typography.titleSmall) }
                    items(pages.size, key = { pages[it].url }) { i ->
                        val page = pages[i]
                        // One surface per group: only its ends are round.
                        val top = if (i == 0) 16.dp else 0.dp
                        val end = if (i == pages.lastIndex) 16.dp else 0.dp
                        Surface(Modifier.fillMaxWidth(), RoundedCornerShape(top, top, end, end), MaterialTheme.colorScheme.surfaceContainer) {
                            PageRow(w.store.nameOf(page), listOfNotNull(SavedDays.time(page), BrowserSource.page(page.url)?.host).joinToString("  ·  "),
                                if (history) "clock" else "book", w, end = { Entry(w, page, history) { renaming = page } }) { w.go(page.url) }
                        }
                    }
                }
            }
        }
        if (clearing) Confirm("Clear all ${name.lowercase()}?", if (history) "This also forgets the tabs that would reopen." else "The pages themselves are not affected.",
            "Clear", { clearing = false }) { w.clearSaved(history) }
        renaming?.let { RenameForm(w, it) { renaming = null } }
    }
}

@Composable
private fun Entry(w: BrowserWindow, page: SavedPage, history: Boolean, rename: () -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        IconButton({ open = true }, Modifier.size(48.dp)) { Glyph("more", "More for ${w.store.nameOf(page)}", size = 20.dp) }
        DropdownMenu(open, { open = false }) {
            DropdownMenuItem({ Text("Open in new tab") }, { open = false; w.openNew(page.url, false) })
            if (!history) DropdownMenuItem({ Text("Rename") }, { open = false; rename() })
            DropdownMenuItem({ Text("Remove") }, { open = false; w.remove(page, history) })
        }
    }
}

@Composable
private fun RenameForm(w: BrowserWindow, page: SavedPage, close: () -> Unit) {
    var text by remember { mutableStateOf(w.store.nameOf(page)) }
    AlertDialog(close, title = { Text("Rename bookmark") }, text = {
        NoLearning { OutlinedTextField(text, { text = it }, Modifier.fillMaxWidth().noAutofill(), label = { Text("Name") }, singleLine = true) }
    }, confirmButton = { TextButton({ w.rename(page, text); close() }, enabled = text.isNotBlank()) { Text("Save") } },
        dismissButton = { TextButton(close) { Text("Cancel") } })
}

/** Only in the share sheet's browser: which address goes back to the share sheet. */
@Composable
internal fun ChoiceDialog(choices: BrowserWindow.Choices, close: () -> Unit) =
    AlertDialog(close, title = { Text("Download video") }, text = {
        Column(Modifier.verticalScroll(rememberScrollState())) {
            if (choices.secret) Text("Saved files remain in Downloads and the destination folder.", Modifier.padding(bottom = 8.dp))
            choices.names.forEachIndexed { i, name ->
                Text(name, Modifier.fillMaxWidth().clickable(role = Role.Button) { choices.pick(i) }.heightIn(min = 48.dp).padding(vertical = 12.dp),
                    style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurface)
            }
        }
    }, confirmButton = { TextButton(close) { Text("Cancel") } })

// What a page asks or offers

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun LinkSheet(w: BrowserWindow, url: String) {
    fun run(action: () -> Unit): () -> Unit = { w.held = null; action() }
    ModalBottomSheet({ w.held = null }, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow) {
        ClearStrip()
        Column(Modifier.verticalScroll(rememberScrollState()).padding(start = 16.dp, end = 16.dp, bottom = 16.dp), Arrangement.spacedBy(12.dp)) {
            Text(url, Modifier.padding(horizontal = 4.dp), color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 3, overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.bodyMedium)
            Group {
                if (!w.bar.secret) MenuRow("Open in new tab", "plus", run { w.openLink(url, false) })
                MenuRow(if (w.bar.secret) "Open in new tab" else "Open in private tab", "mask", run { w.openLink(url, true) })
                MenuRow("Copy link", "paste", run { w.copyLink(url) })
                if (!w.bar.secret) MenuRow("Share link", "share", run { w.shareLink(url) })
            }
        }
    }
}

/** alert(), confirm() and prompt() of a page, named after its site so it cannot pass for Straw. */
@Composable
internal fun QuestionDialog(w: BrowserWindow, q: PageQuestion) {
    var text by remember { mutableStateOf(q.initial) }
    val leave = q.kind == PageQuestion.Kind.Leave
    fun close(yes: Boolean) { if (yes) q.yes(text) else q.no(); w.answered() }
    AlertDialog({ close(q.kind == PageQuestion.Kind.Alert) }, title = {
        // One line: a long name must not push the answers off a low screen. Its end tells who owns the site.
        Text(if (leave) "Leave this page?" else "${q.site ?: "An embedded page"} says", maxLines = 1, overflow = TextOverflow.StartEllipsis)
    }, text = {
        Column(Modifier.verticalScroll(rememberScrollState())) {
            Text(q.text, color = MaterialTheme.colorScheme.onSurface, style = MaterialTheme.typography.bodyLarge)
            q.silence?.let { TextButton({ it(); close(false) }, Modifier.heightIn(min = 48.dp)) { Text("Stop messages from this page") } }
            if (q.kind == PageQuestion.Kind.Prompt) NoLearning { OutlinedTextField(text, { text = it }, Modifier.fillMaxWidth().padding(top = 12.dp).noAutofill()) }
        }
    }, confirmButton = { TextButton({ close(true) }) { Text(if (leave) "Leave" else "OK") } },
        dismissButton = if (q.kind == PageQuestion.Kind.Alert) null else ({ TextButton({ close(false) }) { Text(if (leave) "Stay" else "Cancel") } }))
}

/** The icon a site supplied itself, else [fallback]. */
@Composable
internal fun SiteIcon(w: BrowserWindow, host: String?, size: androidx.compose.ui.unit.Dp, fallback: @Composable () -> Unit) {
    val icon = remember(w.changes, host) { w.icons.of(host) }
    if (icon != null) Image(icon, null, Modifier.size(size).clip(RoundedCornerShape(size / 5))) else fallback()
}
