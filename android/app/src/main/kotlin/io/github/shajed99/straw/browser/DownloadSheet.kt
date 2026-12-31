package io.github.shajed99.straw.browser

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import java.net.HttpURLConnection
import java.net.URL
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/** Everything between a tap on Download and the task in the queue (docs/BROWSER-DESIGN.md, "Download sheet"). */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun DownloadSheet(w: BrowserWindow, p: DownloadPanel) {
    ModalBottomSheet({ w.closeDownload() }, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        contentWindowInsets = { WindowInsets.navigationBars.union(WindowInsets.ime) }) {
        ClearStrip()
        val state = p.state
        Column(Modifier.padding(horizontal = 16.dp)) {
            when (state) {
                is DownloadFlow.Looking -> Looking(w, p, state)
                is DownloadFlow.Files -> Body {
                    Title("Choose what to download")
                    FoundFiles(p, state.files)
                    if (state.canCheckPage) ActionRow("Check the whole page instead", "search") { p.checkPage() }
                    ScanAgain(w)
                }
                is DownloadFlow.Videos -> Body {
                    Title(state.title ?: "Videos on this page")
                    Note(if (state.more) "Choose a video. Only the first ${state.videos.size} are shown." else "Choose a video.")
                    Group { state.videos.forEach { v -> ActionRow(v.title, "play", listOfNotNull(v.seconds?.let(DownloadFlow::clock), BrowserSource.page(v.url)?.host).joinToString("  ·  ")) { p.pick(v) } } }
                    ScanAgain(w)
                }
                is DownloadFlow.Failed -> Failed(w, p, state)
                is DownloadFlow.Formats -> Formats(w, p, state)
            }
            Spacer(Modifier.height(16.dp))
        }
    }
}

/** A file that is no video: what it is, its name and one button. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun FileSheet(w: BrowserWindow, p: FilePanel) {
    ModalBottomSheet({ w.file = null }, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        contentWindowInsets = { WindowInsets.navigationBars.union(WindowInsets.ime) }) {
        ClearStrip()
        var naming by remember { mutableStateOf(false) }
        val free = !p.sending
        Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 16.dp), Arrangement.spacedBy(12.dp)) {
            Column {
                Title(if (p.isApp) "Download this app?" else "Download this file?")
                Note(listOf(p.file.kind, p.file.size?.let(LinkedFile::sizeText) ?: "Size unknown", p.site).filter { it.isNotEmpty() }.joinToString("  ·  "))
            }
            Group {
                if (naming) NameField(p.name, { p.name = it }, p.valid, free, p.file.end) { naming = false }
                else ActionRow(p.name + p.file.end, "file", "File name", "edit", free) { naming = true }
            }
            if (p.isApp) Surface(Modifier.fillMaxWidth(), RoundedCornerShape(16.dp), MaterialTheme.colorScheme.errorContainer) {
                Text("Apps from websites can harm your phone or read your data. Download it only if you trust ${p.site.ifEmpty { "this site" }}.",
                    Modifier.padding(16.dp, 12.dp), style = MaterialTheme.typography.bodyMedium)
            }
            Note("Saved in your phone's Downloads folder." + if (p.secret) " It stays there after you close the private tab." else "")
            Outcome(w, p.result, { p.openSaved() }, { p.download(again = true) }, { p.download() }, null)
            if (!p.valid) InvalidName(p.tooLong)
            DownloadButton(p.sending, free && p.valid, if (p.isApp) "Download anyway" else "Download", null) { p.download() }
            Spacer(Modifier.height(4.dp))
        }
    }
}

@Composable
private fun InvalidName(tooLong: Boolean = false) = Text(if (tooLong) "This name is too long." else "Enter a valid file name.", Modifier.padding(top = 12.dp).semantics { liveRegion = LiveRegionMode.Polite },
    color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)

@Composable
private fun DownloadButton(sending: Boolean, enabled: Boolean, text: String, description: String?, click: () -> Unit) =
    Button(click, Modifier.fillMaxWidth().padding(top = 12.dp).heightIn(min = 52.dp).semantics {
        if (description != null) contentDescription = description
    }, enabled = enabled) {
        if (sending) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp, color = LocalContentColor.current)
        else Glyph("down", size = 20.dp)
        Spacer(Modifier.width(8.dp))
        Text(if (sending) "Adding…" else text)
    }

@Composable
private fun Body(content: @Composable ColumnScope.() -> Unit) =
    Column(Modifier.verticalScroll(rememberScrollState()), Arrangement.spacedBy(12.dp), content = content)

@Composable
private fun Title(text: String) = Text(text, Modifier.semantics { heading() }, maxLines = 2, overflow = TextOverflow.Ellipsis,
    style = MaterialTheme.typography.titleMedium)

@Composable
private fun Note(text: String, modifier: Modifier = Modifier) = Text(text, modifier, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)

/** The wanted video may have started only now. */
@Composable
private fun ScanAgain(w: BrowserWindow) =
    TextButton(w::scan, Modifier.heightIn(min = 48.dp)) { Text("Scan again", color = MaterialTheme.colorScheme.secondary) }

/** A row that leads somewhere; the sign at its end says so. */
@Composable
private fun ActionRow(text: String, icon: String?, detail: String? = null, end: String = "right", enabled: Boolean = true, click: () -> Unit) =
    Row(Modifier.fillMaxWidth().clickable(enabled, role = Role.Button, onClick = click).heightIn(min = 52.dp).padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically) {
        if (icon != null) { Glyph(icon, size = 22.dp, tint = MaterialTheme.colorScheme.onSurfaceVariant); Spacer(Modifier.width(16.dp)) }
        Column(Modifier.weight(1f)) {
            Text(text, maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyLarge)
            if (!detail.isNullOrBlank()) Note(detail)
        }
        Glyph(end, Modifier.padding(start = 12.dp), 18.dp)
    }
@Composable
private fun Glyph(name: String, modifier: Modifier, size: androidx.compose.ui.unit.Dp) =
    Glyph(name, null, modifier, size, MaterialTheme.colorScheme.onSurfaceVariant)

@Composable
private fun FoundFiles(p: DownloadPanel, files: List<BrowserSource>) {
    // "MP4  ·  host", then the file's name and, when needed, its folder: the name leads here.
    val names = remember(files) { BrowserSource.labels(files).map { it.lines() } }
    Group { files.forEachIndexed { i, file ->
        val (kind, name) = names[i].first() to names[i].getOrNull(1)
        ActionRow(name ?: kind, "play", (listOf(kind).filter { name != null } + names[i].drop(2)).joinToString("  ·  ")) { p.pick(file) }
    } }
}

@Composable
private fun Looking(w: BrowserWindow, p: DownloadPanel, state: DownloadFlow.Looking) {
    var long by remember(state) { mutableStateOf(false) }
    LaunchedEffect(state) { delay(9000); long = true }
    Body {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f).semantics { liveRegion = LiveRegionMode.Polite }) {
                Title(if (state.page) "Looking for the video on this page…" else "Checking available formats…")
                if (long) Note("Still looking. Some sites take up to a minute.")
            }
            TextButton({ w.closeDownload() }, Modifier.heightIn(min = 48.dp)) { Text("Cancel", color = MaterialTheme.colorScheme.secondary) }
        }
        LinearProgressIndicator(Modifier.fillMaxWidth(), color = MaterialTheme.colorScheme.tertiary, trackColor = MaterialTheme.colorScheme.surfaceContainerHighest)
        if (state.found.isNotEmpty()) {
            Note("Or choose a file found on this page")
            FoundFiles(p, state.found)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Failed(w: BrowserWindow, p: DownloadPanel, state: DownloadFlow.Failed) {
    val advice = remember(state) { DownloadPanel.advice(state, p.secret) }
    Body {
        Column(Modifier.semantics { liveRegion = LiveRegionMode.Polite }, Arrangement.spacedBy(8.dp)) {
            Text(advice.text, Modifier.semantics { heading() }, style = MaterialTheme.typography.titleMedium)
            if (advice.detail != null) Note(advice.detail)
        }
        if (state.found.isNotEmpty()) {
            Note("Try a file found on this page")
            FoundFiles(p, state.found)
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            val tall = Modifier.heightIn(min = 48.dp)
            if (advice.view) Button({ w.leave("downloads") }, tall) { Text("View") }
            if (advice.scan) Button(w::scan, tall) { Text("Scan again") }
            if (advice.retry) Button({ p.retry() }, tall) { Text("Try again") }
            if (advice.update) OutlinedButton({ p.updateEngine { it?.let(w::message) } }, tall, enabled = !p.updating) {
                Text(if (p.updating) "Updating engine…" else "Update engine")
            }
            if (state.canGoBack) OutlinedButton({ p.back() }, tall) { Text("Choose another video") }
            OutlinedButton({ w.closeDownload() }, tall) { Text("Back to page") }
            if (advice.log) TextButton({ w.copyLog() }, tall) { Text("Copy log", color = MaterialTheme.colorScheme.secondary) }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ColumnScope.Formats(w: BrowserWindow, p: DownloadPanel, state: DownloadFlow.Formats) {
    var naming by remember(state) { mutableStateOf(false) }
    var tracks by remember(state) { mutableStateOf(false) }
    val valid = DownloadFlow.validName(p.name)
    val videos = state.rows.filter { !it.audio }
    val sounds = state.rows.filter { it.audio }
    // While the queue answers, what was chosen is locked and looks it.
    val free = !p.sending
    val end = @Composable {
        Outcome(w, p.result, { p.openSaved() }, { p.download(again = true) }, { p.download() }) { w.pickFolder(p) }
        if (!valid) InvalidName()
        val row = state.rows.firstOrNull { it.position == p.choice }
        DownloadButton(p.sending, free && valid && p.choice != null, "Download",
            row?.let { r -> "Download ${r.name}" + (r.size?.let { ", $it" } ?: "") }) { p.download() }
    }
    // On a low screen, with the keyboard open or with large words there is no room for a fixed button.
    val density = androidx.compose.ui.platform.LocalDensity.current
    val tight = androidx.compose.ui.platform.LocalConfiguration.current.screenHeightDp.dp - with(density) { WindowInsets.ime.getBottom(density).toDp() } <
        (if (p.result == null) 300.dp else 440.dp) * textScale().coerceAtLeast(1f)
    // Only this part scrolls: Download stays in reach with many qualities or the keyboard open.
    Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()).alpha(if (free) 1f else 0.6f), Arrangement.spacedBy(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (!p.secret) Thumbnail(state.thumbnail)
            Column(Modifier.weight(1f)) {
                Title(state.title)
                Note(listOfNotNull(p.site, state.seconds?.let(DownloadFlow::clock)).joinToString("  ·  "))
            }
        }
        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
            for ((i, name) in listOf("Video", "Audio").withIndex()) SegmentedButton(p.sound == (i == 1), { p.sound = i == 1 },
                SegmentedButtonDefaults.itemShape(i, 2), Modifier.heightIn(min = 48.dp), enabled = free && (if (i == 0) videos else sounds).isNotEmpty(),
                colors = SegmentedButtonDefaults.colors(activeContainerColor = MaterialTheme.colorScheme.secondaryContainer,
                    activeContentColor = MaterialTheme.colorScheme.onSecondaryContainer)) { Text(name) }
        }
        state.notice?.let { Note(it) }
        Group {
            for (row in if (p.sound) sounds else videos) Quality(row, p.choice == row.position, row.position == if (row.audio) state.audio else state.video, free) { p.pick(row) }
        }
        Group {
            if (naming) NameField(p.name, { p.name = it }, valid, free) { naming = false }
            else ActionRow(p.name.ifBlank { "No name" }, "file", "File name", "edit", free) { naming = true }
            ActionRow(p.folder?.displayName ?: if (p.sound) state.audioFolder else state.videoFolder, "folder", "Folder", "edit", free) { w.pickFolder(p) }
            if (!p.sound && state.subtitles.isNotEmpty()) ActionRow(
                if (p.subtitles.isEmpty()) "No subtitles" else state.subtitles.filter { it.first in p.subtitles }.joinToString { it.second }, "captions", "Subtitles", "edit", free) { tracks = true }
        }
        if (state.canGoBack) TextButton({ p.back() }, Modifier.heightIn(min = 48.dp), enabled = free) { Text("Not this one? Choose another", color = MaterialTheme.colorScheme.secondary) }
        if (p.secret) Note("Saved files remain in Downloads and the destination folder.")
        if (tight) end()
    }
    if (!tight) end()
    if (tracks) Subtitles(p, state) { tracks = false }
}

/** Why the last tap on Download added nothing, with the way out. The choices above are kept. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Outcome(w: BrowserWindow, result: DownloadPanel.Result?, open: () -> Unit, again: () -> Unit, retry: () -> Unit, choose: (() -> Unit)?) {
    if (result == null) return
    val (text, detail) = when (result) {
        is DownloadPanel.Exists -> "Already downloaded" to result.name
        DownloadPanel.Queued -> "Already in downloads" to null
        is DownloadPanel.Refused -> result.text to null
    }
    Surface(Modifier.fillMaxWidth().padding(top = 12.dp), RoundedCornerShape(16.dp), MaterialTheme.colorScheme.surfaceContainer) {
        Column(Modifier.padding(16.dp, 12.dp, 16.dp, 4.dp).semantics { liveRegion = LiveRegionMode.Polite }) {
            Text(text, style = MaterialTheme.typography.titleSmall,
                color = if (result is DownloadPanel.Refused) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface)
            if (detail != null) Note(detail)
            FlowRow {
                @Composable fun action(name: String, run: () -> Unit) =
                    TextButton(run, Modifier.heightIn(min = 48.dp)) { Text(name, color = MaterialTheme.colorScheme.secondary) }
                when (result) {
                    is DownloadPanel.Exists -> { action("Open", open); action("Download again", again) }
                    DownloadPanel.Queued -> action("View") { w.leave("downloads") }
                    is DownloadPanel.Refused -> if (result.folder && choose != null) action("Choose folder", choose) else action("Try again", retry)
                }
            }
        }
    }
}

@Composable
private fun Quality(row: DownloadFlow.Row, chosen: Boolean, usual: Boolean, enabled: Boolean, click: () -> Unit) =
    Row(Modifier.fillMaxWidth().background(if (chosen) MaterialTheme.colorScheme.secondaryContainer else androidx.compose.ui.graphics.Color.Transparent)
        .selectable(chosen, enabled, role = Role.RadioButton, onClick = click).heightIn(min = 52.dp).padding(end = 16.dp), verticalAlignment = Alignment.CenterVertically) {
        RadioButton(chosen, null, Modifier.padding(horizontal = 16.dp), colors = RadioButtonDefaults.colors(selectedColor = MaterialTheme.colorScheme.secondary))
        Column(Modifier.weight(1f).padding(vertical = 6.dp)) {
            Text(row.name, style = MaterialTheme.typography.bodyLarge)
            val detail = listOfNotNull(row.detail.ifBlank { null }, "No sound".takeIf { row.silent }, "Your default".takeIf { usual }).joinToString("  ·  ")
            if (detail.isNotEmpty()) Note(detail)
            if (largeText()) Note(row.size ?: "Size unknown")
        }
        if (!largeText()) Note(row.size ?: "Size unknown")
    }

@Composable
private fun NameField(name: String, change: (String) -> Unit, valid: Boolean, enabled: Boolean, end: String = "", done: () -> Unit) {
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    var field by remember { mutableStateOf(TextFieldValue(name, TextRange(name.length))) }
    NoLearning {
        OutlinedTextField(field, { field = it; change(it.text) }, Modifier.fillMaxWidth().padding(16.dp, 8.dp).focusRequester(focus).noAutofill(), enabled = enabled, singleLine = true,
            isError = !valid, label = { Text("File name") }, suffix = if (end.isEmpty()) null else ({ Text(end) }), keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { if (valid) done() }))
    }
}

@Composable
private fun Subtitles(p: DownloadPanel, state: DownloadFlow.Formats, close: () -> Unit) {
    var chosen by remember { mutableStateOf(p.subtitles) }
    AlertDialog(close, title = { Text("Subtitles") }, text = {
        Column(Modifier.verticalScroll(rememberScrollState())) {
            for ((code, name) in state.subtitles) Row(Modifier.fillMaxWidth().selectable(code in chosen, role = Role.Checkbox) {
                chosen = if (code in chosen) chosen - code else chosen + code
            }.heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
                Checkbox(code in chosen, null, Modifier.padding(end = 16.dp), colors = CheckboxDefaults.colors(checkedColor = MaterialTheme.colorScheme.secondary))
                Text(name, style = MaterialTheme.typography.bodyLarge)
            }
        }
    }, confirmButton = { TextButton({ p.subtitles = chosen; close() }) { Text("Done") } }, dismissButton = { TextButton(close) { Text("Cancel") } })
}

@Composable
private fun Thumbnail(address: String?) {
    val picture by produceState<Bitmap?>(null, address) { value = address?.let { loadPicture(it) } }
    picture?.let {
        Image(it.asImageBitmap(), null, Modifier.padding(end = 12.dp).size(96.dp, 54.dp).clip(RoundedCornerShape(8.dp)), contentScale = ContentScale.Crop)
    }
}

/** Only the address the video's own site returned, without cookies, at most 4 MB, and never a local host. */
private suspend fun loadPicture(address: String): Bitmap? = withContext(Dispatchers.IO) {
    runCatching {
        var url = address
        repeat(4) {
            if (BrowserSource.page(url) == null) return@runCatching null
            val connection = URL(url).openConnection() as HttpURLConnection
            try {
                connection.instanceFollowRedirects = false
                connection.connectTimeout = 8000
                connection.readTimeout = 8000
                val next = connection.getHeaderField("Location")
                if (connection.responseCode in 300..399 && next != null) { url = URL(URL(url), next).toString(); return@repeat }
                if (connection.responseCode != 200) return@runCatching null
                val bytes = java.io.ByteArrayOutputStream()
                connection.inputStream.use { input ->
                    val block = ByteArray(16384)
                    while (true) {
                        val n = input.read(block)
                        if (n < 0) break
                        if (bytes.size() + n > 4 shl 20) return@runCatching null
                        bytes.write(block, 0, n)
                    }
                }
                val data = bytes.toByteArray()
                val size = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeByteArray(data, 0, data.size, size)
                if (size.outWidth <= 0 || size.outHeight <= 0) return@runCatching null
                // By pixels, not by width: a tall picture can be tiny as a file and huge in memory.
                var part = 1
                while ((size.outWidth / part).toLong() * (size.outHeight / part) > 600_000) part *= 2
                return@runCatching BitmapFactory.decodeByteArray(data, 0, data.size, BitmapFactory.Options().apply {
                    inSampleSize = part
                })
            } finally {
                connection.disconnect()
            }
        }
        null
    }.getOrNull()
}
