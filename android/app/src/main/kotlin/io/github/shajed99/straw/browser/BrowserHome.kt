package io.github.shajed99.straw.browser

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.graphics.drawable.toBitmap
import io.github.shajed99.straw.R
import io.github.shajed99.straw.core.OfficialCopy

@Composable
internal fun HomePage(w: BrowserWindow) {
    val secret = w.bar.secret
    var editing by remember { mutableStateOf(false) }
    /** The favourite being changed; empty for a new one. */
    var form by remember { mutableStateOf<String?>(null) }
    val shown = remember(w.changes) { w.store.favourites }
    val scroll = rememberScrollState()
    LaunchedEffect(w.homeTaps) { if (scroll.value > 0) scroll.animateScrollTo(0) }
    Column(Modifier.fillMaxSize().verticalScroll(scroll).padding(horizontal = 16.dp, vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally) {
        Column(Modifier.widthIn(max = 720.dp)) {
            // The button moves to its own line when both do not fit.
            FlowRow(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, itemVerticalAlignment = Alignment.CenterVertically) {
                val context = LocalContext.current
                val logo = remember { requireNotNull(context.getDrawable(R.mipmap.ic_launcher)).toBitmap(144, 144).asImageBitmap() }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Image(logo, null, Modifier.size(40.dp).clip(CircleShape))
                    Text(if (secret) "Private" else "Straw", Modifier.padding(horizontal = 12.dp).semantics { heading() },
                        maxLines = 1, style = MaterialTheme.typography.titleLarge)
                }
                FilledTonalButton(onClick = { if (secret) w.layer = BrowserWindow.Layer.Tabs else w.newTab(true) },
                    Modifier.heightIn(min = 48.dp).semantics { contentDescription = if (secret) "Private tabs" else "New private tab" }) {
                    Mask(width = 22.dp); Spacer(Modifier.width(8.dp)); Text(if (secret) "Private tabs" else "Private")
                }
            }
            Spacer(Modifier.height(24.dp))
            if (secret) return@Column PrivateNotes()
            CopyWarning(w)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Favourites", Modifier.weight(1f).semantics { heading() }, style = MaterialTheme.typography.titleSmall)
                if (shown.isNotEmpty()) TextButton(onClick = { editing = !editing }, Modifier.heightIn(min = 48.dp)) {
                    Text(if (editing) "Done" else "Edit", color = MaterialTheme.colorScheme.secondary)
                }
            }
            val width = androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp
            // "Bookmarks" is the longest fixed name. It needs 66 dp and must not break in the middle.
            val fit = ((width.coerceAtMost(752) - 32) / (66 * textScale().coerceAtLeast(1f))).toInt()
            val columns = fit.coerceIn(2, if (width >= 600) 8 else 4)
            val sites: List<@Composable (Modifier) -> Unit> = shown.map { url -> { m ->
                SiteTile(w, url, editing, m, open = { if (editing) form = url else w.go(url) }, change = { form = url })
            } }
            // The share sheet's browser has no Downloads to go to.
            val actions = (if (w.hasDownloads) listOf<@Composable (Modifier) -> Unit>({ m -> ActionTile("Downloads", "down", m) { w.leave("downloads") } })
                else emptyList()) + listOf<@Composable (Modifier) -> Unit>(
                { m -> ActionTile("Bookmarks", "book", m) { w.layer = BrowserWindow.Layer.Bookmarks } },
                { m -> ActionTile("History", "clock", m) { w.layer = BrowserWindow.Layer.History } },
            ) + if (shown.size < BrowserStore.MAX_FAVOURITES) listOf<@Composable (Modifier) -> Unit>({ m -> ActionTile("Add site", "plus", m) { form = "" } }) else emptyList()
            Tiles(sites.take(4) + actions + sites.drop(4), columns)
            if (w.downloads > 0) {
                Spacer(Modifier.height(20.dp))
                RunningCard(w)
            }
            val others = remember(w.changes) { w.tabs.filter { !it.privateTab && !it.home && it !== w.current } }
            if (others.isNotEmpty()) {
                Row(Modifier.padding(top = 20.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("Continue browsing", Modifier.weight(1f).semantics { heading() }, style = MaterialTheme.typography.titleSmall)
                    TextButton(onClick = { w.layer = BrowserWindow.Layer.Tabs }, Modifier.heightIn(min = 48.dp)) {
                        Text("All tabs", color = MaterialTheme.colorScheme.secondary)
                    }
                }
                Group { others.takeLast(3).reversed().forEach { tab -> PageRow(w.titleOf(tab), BrowserSource.page(tab.url)?.host, "globe", w) { w.select(tab) } } }
            } else if (remember(w.changes) { w.store.history }.isEmpty()) {
                Text("Open a site and play a video. Hold it to download it, or use Scan in the menu.", Modifier.fillMaxWidth().padding(top = 28.dp),
                    color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center, style = MaterialTheme.typography.bodyLarge)
            }
            Spacer(Modifier.height(16.dp))
        }
    }
    form?.let { url -> FavouriteForm(w, url) { form = null } }
}

/** Always stands on the start page of a copy the Straw project did not sign (SRS-ABT-06). */
@Composable
private fun CopyWarning(w: BrowserWindow) {
    val context = LocalContext.current
    if (remember { OfficialCopy.origin(context) } != OfficialCopy.Origin.OTHER) return
    val ink = MaterialTheme.colorScheme.onErrorContainer
    Surface(Modifier.fillMaxWidth().padding(bottom = 20.dp), RoundedCornerShape(16.dp), MaterialTheme.colorScheme.errorContainer, ink) {
        Column(Modifier.padding(start = 16.dp, top = 12.dp, end = 16.dp, bottom = 4.dp)) {
            Text("This isn't the official Straw", fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.bodyLarge)
            TextButton({ w.go(OfficialCopy.PAGE) }, Modifier.heightIn(min = 48.dp), contentPadding = PaddingValues(0.dp)) {
                Text("Get the official app", color = ink, textDecoration = TextDecoration.Underline)
            }
        }
    }
}

@Composable
private fun PrivateNotes() {
    Group {
        for ((icon, text) in listOf(
            "clock" to "Pages, searches and what you type are not remembered.",
            "clear" to "Cookies and site data are erased when the last private tab closes.",
            "down" to "Saved files remain in Downloads and the destination folder.",
            "globe" to "Websites, your network and your internet provider can still see your visits.",
        )) Row(Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(16.dp, 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Glyph(icon, size = 22.dp, tint = MaterialTheme.colorScheme.secondary)
            Text(text, Modifier.padding(start = 16.dp), style = MaterialTheme.typography.bodyLarge)
        }
    }
}

/** One flat surface for rows that belong together. */
@Composable
internal fun Group(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) =
    Surface(modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.surfaceContainer) { Column(content = content) }

@Composable
private fun Tiles(cells: List<@Composable (Modifier) -> Unit>, columns: Int) = Column {
    for (row in cells.chunked(columns)) Row(Modifier.fillMaxWidth()) {
        for (cell in row) cell(Modifier.weight(1f))
        repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun SiteTile(w: BrowserWindow, url: String, editing: Boolean, modifier: Modifier, open: () -> Unit, change: () -> Unit) {
    val name = remember(url) { BrowserStore.siteName(url) }
    TileFrame(name, modifier.combinedClickable(role = Role.Button, onClickLabel = if (editing) "Edit" else "Open",
        onLongClickLabel = "Edit", onLongClick = change, onClick = open), MaterialTheme.colorScheme.secondaryContainer) {
        if (editing) Glyph("edit", size = 22.dp, tint = MaterialTheme.colorScheme.onSecondaryContainer)
        else SiteIcon(w, BrowserSource.page(url)?.host, 28.dp) { Text(name.take(1), Modifier.clearAndSetSemantics {}, color = MaterialTheme.colorScheme.onSecondaryContainer, style = MaterialTheme.typography.titleLarge) }
    }
}

@Composable
private fun ActionTile(name: String, icon: String, modifier: Modifier, click: () -> Unit) =
    TileFrame(name, modifier.clickable(role = Role.Button, onClick = click), MaterialTheme.colorScheme.surfaceContainer) { Glyph(icon) }

@Composable
private fun TileFrame(name: String, modifier: Modifier, colour: androidx.compose.ui.graphics.Color, face: @Composable BoxScope.() -> Unit) {
    Column(Modifier.clip(RoundedCornerShape(16.dp)).then(modifier).padding(vertical = 10.dp, horizontal = 2.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.size(52.dp).background(colour, CircleShape), contentAlignment = Alignment.Center, content = face)
        Text(name, Modifier.padding(top = 6.dp), maxLines = 2, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center,
            style = MaterialTheme.typography.labelMedium)
    }
}

/** An entry of a list: icon, title and site, with room for something at the end. */
@Composable
internal fun PageRow(title: String, detail: String?, icon: String, w: BrowserWindow? = null, end: (@Composable () -> Unit)? = null, click: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = click).heightIn(min = 60.dp).padding(start = 16.dp, end = if (end == null) 16.dp else 4.dp),
        verticalAlignment = Alignment.CenterVertically) {
        val plain = @Composable { Glyph(icon, size = 22.dp, tint = MaterialTheme.colorScheme.onSurfaceVariant) }
        // The site stands at the end of the detail line, after the time of a visit.
        if (w != null) SiteIcon(w, detail?.substringAfterLast("  ·  "), 22.dp, plain) else plain()
        Column(Modifier.weight(1f).padding(start = 16.dp, end = 8.dp, top = 8.dp, bottom = 8.dp)) {
            Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyLarge)
            if (!detail.isNullOrBlank()) Text(detail, maxLines = 1, overflow = TextOverflow.Ellipsis,
                color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
        }
        end?.invoke()
    }
}

@Composable
private fun FavouriteForm(w: BrowserWindow, url: String, close: () -> Unit) {
    var text by remember { mutableStateOf(url) }
    var wrong by remember { mutableStateOf(false) }
    val save = {
        val raw = text.trim()
        val page = BrowserSource.page(BrowserSource.secure(raw) ?: if ("://" in raw) raw else "https://$raw")
        if (page == null) wrong = true
        else { w.changeFavourite(url.ifEmpty { null }, page.toString()); close() }
    }
    AlertDialog(onDismissRequest = close, title = { Text(if (url.isEmpty()) "Add site" else "Edit favourite") },
        text = {
            NoLearning {
                OutlinedTextField(text, { text = it; wrong = false }, Modifier.fillMaxWidth().noAutofill(), singleLine = true, isError = wrong,
                    label = { Text("Website address") }, supportingText = { if (wrong) Text("Enter a public HTTPS website.") },
                    keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(autoCorrectEnabled = false,
                        keyboardType = androidx.compose.ui.text.input.KeyboardType.Uri, imeAction = androidx.compose.ui.text.input.ImeAction.Done),
                    keyboardActions = androidx.compose.foundation.text.KeyboardActions(onDone = { save() }))
            }
        },
        confirmButton = { TextButton(onClick = save) { Text("Save") } },
        dismissButton = {
            if (url.isNotEmpty()) TextButton(onClick = { w.changeFavourite(url, null); close() }) { Text("Remove", color = MaterialTheme.colorScheme.error) }
            TextButton(onClick = close) { Text("Cancel") }
        })
}

/** What the typed text could mean. Everything comes from this phone, and a private tab adds nothing from normal browsing. */
@Composable
internal fun Suggestions(w: BrowserWindow, modifier: Modifier) {
    val text = w.typed.trim()
    val changed = text.isNotEmpty() && text != w.address
    val secret = w.bar.secret
    fun fits(vararg parts: String?) = parts.any { it?.contains(text, ignoreCase = true) == true }
    val open = remember(text, w.changes) { if (!changed) emptyList() else w.tabs.filter { it !== w.current && !it.home && it.privateTab == secret && fits(it.url, w.titleOf(it)) }.take(3) }
    val marks = remember(text, w.changes) { if (!changed || secret) emptyList() else w.store.bookmarks.filter { fits(it.url, it.title) }.take(4) }
    val past = remember(text, w.changes) { if (secret) emptyList() else w.store.history.filter { p -> (!changed || fits(p.url, p.title)) && marks.none { it.url == p.url } }.take(6) }
    Surface(modifier, color = MaterialTheme.colorScheme.surface) {
        LazyColumn(Modifier.fillMaxSize(), reverseLayout = false, contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            item {
                Group {
                    if (changed) {
                        val site = BrowserSource.address(text)?.takeIf { !it.startsWith(SEARCH_URL) }
                        PageRow(if (site != null) text else "Search for “$text”", if (site != null) "Open this address" else "google.com", if (site != null) "globe" else "search") { w.go(text) }
                    }
                    PageRow("Paste", "Put the copied text in the address field", "paste") { w.paste() }
                }
            }
            if (open.isNotEmpty()) item { Section("Open tabs") { open.forEach { t -> PageRow(w.titleOf(t), BrowserSource.page(t.url)?.host, "globe", w) { w.select(t) } } } }
            if (marks.isNotEmpty()) item { Section("Bookmarks") { marks.forEach { p -> Saved(w, p, "book") } } }
            if (past.isNotEmpty()) item { Section("History") { past.forEach { p -> Saved(w, p, "clock") } } }
        }
    }
}
private const val SEARCH_URL = "https://www.google.com/search?q="

@Composable
private fun Section(title: String, rows: @Composable ColumnScope.() -> Unit) = Column {
    Text(title, Modifier.padding(start = 4.dp, bottom = 8.dp).semantics { heading() }, style = MaterialTheme.typography.titleSmall)
    Group(content = rows)
}

@Composable
private fun Saved(w: BrowserWindow, page: SavedPage, icon: String) = PageRow(w.store.nameOf(page), BrowserSource.page(page.url)?.host, icon, w,
    end = { IconButton(onClick = { w.fill = page.url }, Modifier.size(48.dp)) { Glyph("fill", "Put ${page.title ?: "this address"} in the address field", size = 20.dp) } }) { w.go(page.url) }

@Composable
private fun RunningCard(w: BrowserWindow) {
    val first = w.running
    val count = if (w.downloads == 1) "1 download running" else "${w.downloads} downloads running"
    Surface(onClick = { w.leave("downloads") }, shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.surfaceContainer) {
        Row(Modifier.fillMaxWidth().heightIn(min = 64.dp).padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Glyph("down", tint = MaterialTheme.colorScheme.secondary)
            Column(Modifier.weight(1f).padding(horizontal = 16.dp), Arrangement.spacedBy(6.dp)) {
                Text(first?.title ?: count, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyLarge)
                if (first != null) {
                    first.percent?.let { LinearProgressIndicator({ it / 100f }, Modifier.fillMaxWidth(), color = MaterialTheme.colorScheme.tertiary,
                        trackColor = MaterialTheme.colorScheme.surfaceContainerHighest, drawStopIndicator = {}) }
                    Text(first.detail + if (w.downloads > 1) "  ·  ${w.downloads - 1} more" else "", color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium)
                }
            }
            Glyph("right", size = 20.dp, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
