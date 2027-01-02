# Straw — Software Design Document

Jan 2, 2027 · Version 0.31 (draft)

## 1. Introduction

### 1.1 Purpose

This SDD describes **how** Straw is built: the modules, classes, functions, their inputs, outputs and data types, the data each part owns, and the algorithms behind the rules in the [SRS](SRS.md). It is the blueprint for writing the code. The BRD says why, the PRD says what the user sees, the SRS says what must be true, and this document says how.

### 1.2 Rules for this document

- **Keep it true.** A code change that changes a signature, a type, a table or an algorithm described here updates this document in the same change.
- **Trace.** Each class lists the SRS IDs it implements. Tests name the SRS ID they verify.
- **Spikes.** Parts marked **⚠ S-nn** depend on behaviour that has not been tried on a real device yet. The spikes ran on 2026-12-24; results and the resulting changes are in section 14.
- **Precedence.** If this SDD disagrees with the SRS, the SRS wins and this document is fixed.

### 1.3 Conventions

| Item | Convention |
| --- | --- |
| Types | Dart types in Dart sections, Kotlin types in Kotlin sections. `T?` means nullable. |
| Integers | Dart `int` (64-bit). Kotlin `Long` for ids, bytes and times; `Int` for small counts. |
| Times | UTC milliseconds since epoch, named `…AtMs`. Durations in seconds are named `…Sec`. |
| Sizes | Bytes, named `…Bytes`. |
| Speeds | Bytes per second, `speedBps`. |
| Percent | `double` 0.0–100.0. |
| Errors | One of the codes E01–E12, E99 (PRD Error messages). |
| Package | Kotlin package `<pkg>` = `io.github.shajed99.straw`. The application id is the same and can never change after the first release. `<pkg path>` = `io/github/shajed99/straw`. |
| Repo constant | `STRAW_REPO` = `SHAJED99/straw`, passed at build time with `--dart-define` and as a Gradle property. |

## 2. Architecture

### 2.1 Overview

```mermaid
flowchart TB
    subgraph Flutter["Flutter (Dart)"]
        ME["Main engine<br/>main() → StrawApp<br/>Home, Library, Player, Settings, About"]
        SE["Share engine<br/>shareMain() → ShareApp<br/>bottom sheet"]
        DR[("Drift DB straw.db<br/>library, settings, app update state")]
        GHC["GithubClient<br/>(app update check)"]
        ME --> DR
        SE -. read only .-> DR
        ME --> GHC
    end
    subgraph Native["Android native (Kotlin), one process"]
        API["StrawApiImpl<br/>(Pigeon host API + task event stream)"]
        REPO["TaskRepository"]
        RM[("Room DB straw_native.db<br/>tasks")]
        WK["DownloadWorker<br/>(WorkManager, foreground dataSync)"]
        SCH["TaskScheduler"]
        RUN["TaskRunner<br/>InfoFetcher → FormatResolver →<br/>PartDownloader → Processor → OutputTarget"]
        ENG["youtubedl-android<br/>yt-dlp · Python · aria2c<br/>+ media step: MediaMuxer, libopus, LAME"]
        UPD["EngineUpdater · ApkDownloader · ApkInstaller"]
        API --> REPO --> RM
        API --> SCH
        WK --> SCH --> RUN --> ENG
        RUN --> REPO
        API --> UPD
    end
    ME <-->|Pigeon channels| API
    SE <-->|Pigeon channels| API
    RUN --> MS["MediaStore / SAF"]
    GHC --> GH["GitHub"]
    UPD --> GH
    ENG --> Sites["Video sites"]
```

### 2.2 Who owns which data

Each piece of data has exactly one owner. Others read it only through the owner's API.

| Data | Owner | Store | Why |
| --- | --- | --- | --- |
| Download tasks (queue, progress, errors) | Native `TaskRepository` | Room `straw_native.db` | Downloads must run and survive reboots while no Flutter engine is alive (SRS-DL-01, DL-09). |
| Settings the queue needs (parallel count, Wi-Fi only, folders) | Native `ConfigStore` (copy) | SharedPreferences `straw_native` | Same reason. Flutter pushes them with `configure()` whenever they change. |
| Engine version and engine update state | Native `EngineManager` | SharedPreferences `straw_native` | The engine lives in the native layer. |
| Library (saved files) | Flutter `LibraryRepository` | Drift `straw.db` | Fast search, sort and reactive lists in Dart. |
| All settings (source of truth) | Flutter `SettingsRepository` | Drift `straw.db` | One settings screen, typed in Dart. |
| App update state | Flutter `AppUpdateService` | Drift `straw.db` | The check runs in Dart (SRS-SW-07). |
| Usage-notice acceptance | Flutter `SettingsRepository` | Drift `straw.db` | — |

**Hand-over of finished downloads.** A Completed task stays in Room with `importedToLibrary = false`. Flutter calls `takeCompletedTasks()`, writes them to the library, then calls `ackImported(ids)`. Native then deletes those task rows. This runs at main-engine start and on every `completed` event, so nothing is lost if Flutter was not running when a download finished.

### 2.3 Key design decisions

| ID | Decision | Reason |
| --- | --- | --- |
| D-01 | Flutter–native contract generated with **Pigeon** from one file (`pigeons/straw_api.dart`). | Type-safe on both sides; no hand-written map parsing. |
| D-02 | The **queue lives in native code** (Room), not in Drift. | See 2.2. The BRD's earlier "Drift for the queue" is replaced. |
| D-03 | Share sheet is a **separate translucent `ShareActivity`** running a second Flutter engine (`shareMain`) from a `FlutterEngineGroup`. | The user stays in the app they shared from (SRS-INP-03); a group engine starts fast and shares memory. S-05: warm open 0.5–0.7 s; cold open 3–4 s on a budget phone, so the share engine registers only the plugins it needs and the window shows a native placeholder at once (7.9). |
| D-04 | **Straw runs the download pipeline itself**: separate yt-dlp processes for the video part and the audio part (in parallel), then Straw's own media step (D-11). | Parallel parts (SRS-DL-16) and one place that builds the final file. Confirmed by S-01 and S-09. |
| D-05 | Video output is **MP4, except VP9 video, which is saved as WebM**. Codec order H.264 → HEVC → VP9 → AV1; AV1 only where the phone's MediaMuxer accepts it in MP4 (`MuxerSupport`). Opus audio is never put in MP4 or M4A; it is converted to AAC 128 kbps. No MKV. | MP4 plays everywhere. Android's MediaMuxer cannot put VP9 or Opus in MP4 (S-09), and VP9 is the only codec some sites offer above 1080p. With the default 1080p cap YouTube always has H.264, so WebM appears only for higher qualities or sites without H.264. |
| D-06 | The worker **exits when it has nothing to run**. If all remaining tasks wait for a network, it schedules a new worker with a network constraint. | No foreground service while idle (SRS-NFR-11); keeps the Android 15 six-hour budget. |
| D-07 | yt-dlp reads the **saved info JSON** (`--load-info-json`) instead of extracting the page again, if the info is under 30 minutes old. | One extraction per task even with parallel parts; fewer requests means fewer rate limits. |
| D-08 | Format choice is sent as an **abstract choice** (kind, max height, audio format), resolved by `FormatResolver` in Kotlin at download time. | The same code makes the rows in the sheet and the real download; works for multi-video items whose formats are not known when queued. |
| D-09 | **GetX** for state, dependency injection and navigation in Dart, used under the rules in 6.7. Manual wiring (`ServiceLocator`) in Kotlin. | The maintainer's choice; GetX is fast to write. The rules keep it type-safe and testable. |
| D-11 | **No FFmpeg.** Merging uses Android's MediaExtractor and MediaMuxer (stream copy). MP3 is encoded by LAME 3.100 and Opus is decoded by libopus 1.4, both built from source into `libstrawmedia.so`; Opus WebM parts are read by Straw's own `WebmAudioReader`. AAC is encoded (and decoded, when the source is AAC) by MediaCodec. Every output is built in the work dir and then copied into its final place. Thumbnails become JPEG with `Bitmap`; subtitles become SRT with `SubtitleConverter`. | S-07: FFmpeg was 33.8 MB of a 66.6 MB APK. Without it the APK is 32.8 MB (arm64) and processing is as fast as FFmpeg (S-09). Lost: subtitles and cover art inside files (subtitles are saved beside the video instead) and live recording, which v1.0 does not offer. Android's own decoders run in another process (about 1 ms per packet) and its WebM reader is slow (0.33 ms per packet), hence libopus and the own reader. MediaMuxer writes many small blocks, which is ten times slower through MediaProvider than to a private file, hence build-then-copy. |
| D-10 | YouTube's JavaScript challenges are solved in **V8 through `androidx.javascriptengine`** (WebView's sandboxed JS engine) by a yt-dlp plugin (`strawv8`) that sends the solver script to `JsChallengeBridge` on 127.0.0.1. The parsed player is cached (`--cache-dir`). QuickJS stays as yt-dlp's fallback. | S-08: QuickJS takes ~34 s per info call on a budget phone, which breaks SRS-IF-09 (30 s timeout). V8 takes 3 s, 0.4 s with the cache; the whole info call drops from 45 s to 11–13 s. |

### Browser mode design (FR-20)

In the local preview, the four-action toolbar supports swiping between tabs in the same group. The home screen uses local shortcuts and a bounded page-title index cleared with history. Normal tab previews stay in memory. Private tabs show a shield. Fullscreen tools time out unless touch exploration is active.

Touch-down and long press use the same media probe. It converts the press to the owning frame's coordinates before checking video rectangles. Presses outside video targets retain the normal web interaction.

An activity-owned Android dialog keeps up to twelve tabs. Downloads hides the window and pauses playback. Back reopens it. Normal page addresses are stored locally for lazy restoration after process death. Private tabs and page snapshots remain in memory only.

- **Parts** `StrawBrowser` is the window. `BrowserSession` holds the tabs, the selected one, the limit of 12, the saved addresses and the private profile. `BrowserTab` owns one WebView with its clients, found media and document `generation`, and reports to the window through `TabHost`. `BrowserStore` keeps history, bookmarks, favourites and the session as `[address, title, time]` and still reads the older plain addresses. `DownloadFlow` decides what the save sheet shows (`Looking`, `Files`, `Videos`, `Formats`, `Failed`); `BrowserSheet` only draws it. The window and the sheet are replaced in the redesign, the other parts stay.
- **New window** `BridgeActivity` knows the browser only through the interface `Browser`. `BrowserWindow` is the new one: a `ComponentDialog` that owns the tabs and turns their reports into Compose state (`Bar`, `Layer`, `DownloadPanel`, `held`, `question`). `BrowserScreen`, `BrowserBar`, `BrowserHome`, `BrowserPanels` and `DownloadSheet` draw that state and never touch a WebView; the current WebView sits in `BrowserWindow.stage`, which outlives every redraw. `BrowserTheme` makes the Compose colours from `BrowserColors`. Debug builds use the new window, or the old one after `adb shell setprop debug.straw.browser old` and an app restart. Release builds always use the new one. `onStart` registers the Back callback again, because each showing of the window has its own back dispatcher. Text fields carry `noAutofill`, so autofill services see none of them. Until the first screen is known (`DownloadController.starting`) Flutter draws an empty screen, so Downloads does not show before the browser.
- **Download sheet** `DownloadPanel` holds the user's choices around one `DownloadFlow` and works without Android, so `DownloadPanelTest` covers it. `confirm` sends `url`, `choice` (position in the combined list), `name`, `folder`, `selected` subtitles and `again`. Flutter answers `status`: `added`, `exists` (with `name`), `queued`, `folder`, `storage` or `failed`, with `error` where there is a reason. The sheet closes only after `added`. `openSaved`, `updateEngine` and `copyLog` are the other calls. `cancelLookup` also stops the engine process through `cancelBrowserLookup()`. The lookup reply also has `rows` (`name`, `detail`, `size`, `audio`), the preselected `video` and `audio` positions, `sound`, `thumbnail` and `engineUpdate` (`browserRows` and `preferredRows` in `format_labels.dart`).
- **Fixed folder** A task from the new sheet always names its folder. `outputTreeUri = "standard"` (`FileNamer.STANDARD_FOLDER`, `standardFolder` in Dart) means Movies/Straw and Music/Straw, whatever Settings says later. `enqueue` answers `FOLDER` when a chosen folder can no longer be written.
- **Back and Forward** `BrowserTab.returnFromHome` means the start page was opened over a page (Back returns), `pageAhead` that the user went back to it (Forward returns). `BrowserSession.leaveFirstPage` handles Back on the first page of a tab. `load(url, startOver)` drops the older pages once the new one is shown. `BrowserWindow.backArrow` is the arrow; `back` is Android's Back and may leave the app. The rules are in [BROWSER-DESIGN.md](BROWSER-DESIGN.md).
- **Uploads** `onNavigationStarted` ends an open file picker (`endUpload`). When a newer WebView gets that answer only after the page has gone, the tab never opens a picker again.
- **Pages in memory** `BrowserTab.keepPages` turns on WebView's back/forward cache (`KEPT_PAGES`, `KEPT_SECONDS`) in normal tabs, unless the phone has little memory. It needs `BACK_FORWARD_CACHE`, `BACK_FORWARD_CACHE_SETTINGS` and `NAVIGATION_LISTENER` (`keepsPages`), so androidx.webkit is 1.18.0. A page from memory requests nothing, and Android calls `onPageStarted` but never `onPageFinished`. So `onNavigationCompleted`, which comes first, puts what is known about the page being left into `kept` under its `Page`, and takes out that of the page coming back (`returning`); `onPageStarted` gives it back (`putBack`) and calls `finished`. `BrowserSession.forgetPages` empties it in every open browser window: the cache goes off, and on again once the page on screen has gone too. `ownPages` holds media that was asked for as a page of its own, so it does not count for the page on screen. Android empties it by itself when the user agent, the viewport settings or a start script change.
- **Bottom bar** Unless the user types an address or finds in the page, `BottomBar` draws `Hint`, `AddressPill` and `Buttons`, 4 + 40 + 44 dp, and one row on wide screens. `BarSize.bar` is its measured height, and the page ends above it. `ClearStrip` keeps Android from shading the strip behind the phone's buttons while a sheet is open, because each sheet has its own window.
- **Scan and tip** `BrowserWindow.scan` is the only place that starts a search from the bar; `BrowserTab` notes the media addresses the page requests and reports none. `homeTaps` tells the start page to scroll up. `giveTip` shows the tip once (`scan_tip` in the browser's preferences), and only while the window is `visible`. `BrowserTab.scan` keeps what it finds to itself; `sources` holds only what the page really requested.
- **Private clipboard** Text copied from Straw's own fields and links of a private tab is marked as sensitive (`markSecret`). `BrowserWindow` also notes the time of every clip made while a private tab is on screen, so a copy from the page's own text menu counts too. `clipText` reads the clipboard once and gives Flutter nothing when it is private, so Downloads does not offer such a link.
- **Error answers** WebView reports an HTTP error before it starts the page. `BrowserTab.refusal` carries the address and the reason into `onPageStarted`. A page that works although the site answered 404 loses the reason when it moves on by itself. The site's own error page stays; when there is none, Android shows its own (`chrome-error:`) and Straw's error screen covers it.
- **Closing and crashing** `BrowserSession.closeWithUndo` keeps a closed normal tab paused and outside the list until `undo` or `finishClosing`. All tabs share one page process. When it dies, `lost` replaces each normal tab by one that loads its address when the user asks for it, and closes private tabs. A background tab that closes itself changes nothing for the page on screen. The private side of Tabs blocks capture like a private page does (`BrowserWindow.listsPrivate`).
- **What a page asks** `TabHost.asks` shows `alert`, `confirm`, `prompt` and "leave this page?" under the site's name, and from the third one without a touch offers to stop them, also when the page reloads itself between them. A silenced page can still be left: its "leave this page?" is answered with yes. `chooseFiles` opens the system file picker through `BridgeActivity.pickFiles`. Camera, microphone and location are refused with one message for each page. A page with a wrong certificate is not opened.
- **Site icons** `SiteIcons` keeps at most 200 icons that normal tabs got from `onReceivedIcon`, under hashed names in `files/site_icons`. Clear site data removes them. Clear history removes all but those of favourites and bookmarks.
- **Running downloads** the `count` call carries `count`, and `title`, `detail` and `percent` of the download that is furthest on (`runningSummary`).
- **Browser tests** `BrowserBehaviourTest` drives the real window in the debug-only `BrowserTestActivity`. Pages come from `BrowserFixture.answer`, which is always null in the app, and Flutter's side of the channel is a stand-in, so no network is needed.
- **Routing** uses MainActivity launch actions for browser home, public HTTPS navigation, Downloads, Add link and completed files. BridgeActivity routes warm intents through the visible dialog or the existing Flutter callback. Cold launches consume the pending route after onboarding. Android shares use a separate sheet. The previous appMode preference is ignored.
- **Android** owns WebView navigation and full-screen lifecycle. Track a tab ID and document generation with each candidate. Invalidate candidates on navigation and ignore callbacks from stale pages. Pause inactive players and release closed views.
- **Selection** maps a long press to the player and captures its duration when available. Group likely HLS renditions under their master playlist. If a press cannot identify a single stream from network requests, show a warning. Never expose a general JavaScript interface, export cookies or pass authorization headers.
- **Verification** uses `getBrowserInfo(url, durationSec, isPrivate)` to compare the source, extractor, manifest or file URL and available duration before caching or displaying formats. Reject mismatches with E12. Repeat verification on cached and refreshed metadata for browser saves.
- **Public HLS** can use the observed browser user agent and the page origin from Origin and Referer on the selected playlist request. Discard paths, query strings and unrelated headers. Skip this handoff in private tabs and on requests carrying cookies or authorization. The engine includes these public headers in its normal format cache. An expired lookup may require reopening the page. For generic MP4 variants without codec names, pair a height-bearing video with a separate audio rendition from the same manifest. Android reads the actual track formats during the merge.
- **Save** use the existing bridge to support review and return to the originating tab. Route the selected source through format lookup. Carry the edited filename and chosen destination as per-task values through retries, without changing global defaults. Validate names and storage access before enqueue.
- **In-tab review** uses a native bottom sheet over the paused page. The browser requests labels from Flutter over the browser channel. A cancelled lookup invalidates its request number. Confirmation returns the selected index and source for validation against the retained metadata. Duplicate and permission prompts use the shared queue flow before reopening the same tab. Share-sheet launches retain the Flutter picker.
- **Page lookup** sends the open page's address to the engine when no single file is certain. A pressed video's own file, or the one HLS or DASH stream of the only player, is looked up directly and the page is the fallback. When the page's address fails and the site had redirected to it, the address before the redirect is looked up too (`DownloadFlow.asked`), unless the page changed its address after loading. `BrowserSource.lookupPage` refuses addresses with a key or token and drops a plain `#section`. `PageSearch` reads embedded players, `VideoObject` data, share tags and media addresses in the page's code; `DownloadFlow` offers these while the page lookup runs and after it fails, also when only one is left. A list with a single entry is opened at most twice in a row. Advert servers are left out. No file is offered after E03.
- **Verification of pages** `BrowserIdentity.verify` accepts any extractor for a page. The address decides the mode: `selected(url) == null` means a page. A page address may still end like a file (a wiki page about `clip.webm`): it counts as a page when a site's own reader (not `Generic` or `HTML5MediaEmbed`) answers for exactly that address and none of the formats is the address itself. A list is allowed only in the first lookup (`listAllowed`); each entry is then looked up on its own. YouTube and Vimeo compare the extractor and video ID and skip the length, which may be an advert's. A direct file may redirect when yt-dlp's `original_url` is the chosen address and every format is the redirect's target.
- **Delayed page downloads** may find another video at the same address. `BrowserIdentity` keeps the reader, ID and file name in `source.id` in the task's work folder. Newly fetched info must match it (E12). The identity is noted when a download is confirmed. When a failed task is queued again and the new lookup showed another video, `BrowserIdentity.sameParts` is false and the old parts are deleted, so two videos are never joined. A task without a note takes it from its expired info, or loses its parts (`BrowserIdentity.adopt`). Streams with a common file name such as `master.m3u8` also compare the title.
- **Private lookups** `getBrowserInfo` and `getEntries` carry `isPrivate`, so a lookup stays private when its tab closes meanwhile. `BridgeActivity.inPrivateTab` tells `Diagnostics` and covers other calls. The engine gets no disk cache, a failed lookup is not recorded, and the info stays in memory until the user confirms (SRS-BRW-05). The lookup call carries `private`, so the app's own picker loads no picture. It is not shown while the browser is open. If the download could not be added, it appears with capture blocked until the browser opens again. The share sheet does the same and reviews several videos one at a time.
- **Lookup replies** `lookup` returns formats, or `entries` ([title, address, seconds]) with `more`, or `error` with `code` (`E03` copy-protected, `E11` live, `QUEUED` already queued, `SITE` blocked by the site). `DownloadFlow` ignores replies to an earlier lookup; `StrawApiImpl.getBrowserInfo` cancels that lookup's engine process. The download engine never receives login cookies.
- **Other files** `BrowserTab.offered` answers Android's `DownloadListener`. A media address opens the save sheet as before. Any other file becomes a `LinkedFile` (name from Content-Disposition, else the address; invisible characters and folders removed; the ending from the type when it is missing) and opens `FileSheet` through `TabHost.file`. `FilePanel` sends `saveFile`; `DownloadController.saveFileFromBrowser` queues it without a lookup, and `_add` is the path both sheets share. `openFile` opens a saved one. A window that brought only a file closes itself (`TabHost.onlyFile`) and the file belongs to its opener. The sheet stays when the page moves on. `posted` remembers the addresses that forms were sent to, also in hidden frames, because asking for them again would give something else. `askedFor` keeps the Referer that WebView sent, for the page on screen and its frames only. Where a file cannot be matched to its request, only the site is named, and nothing when a frame of the page did not want to be named. A private tab names only the site, and only to the same site. `fileKey` tells files apart by their whole address.
- **Browsing data** enables first-party cookies and default caching in normal tabs. The menu can clear site data separately from history. Private tabs use an isolated profile with cookies disabled and no cache. Block automatic popups. A user-requested new window opens a tab in the same browsing mode.
- **Appearance** `strawTheme` (`lib/main.dart`) sets the logo's colours directly, and `res/values/browser_theme.xml` holds the same light and dark values plus `straw_private_*` for the navy private pages. `test/browser_theme_test.dart` compares the two and checks contrast. `BrowserColors` reads them. `DownloadController.sendBrowserSettings` sends the theme and `showPrivateTabs` with a `settings` call before each `open` or `home` and when either setting changes. On Android 12 and later BridgeActivity also stores it with `setApplicationNightMode`, so the next start-up window has the right colours. `StrawBrowser.restyle()` recolours the live window without reloading tabs, also when the phone switches between light and dark, and keeps text being typed. WebView reads the window theme, so sites see the matching `prefers-color-scheme`. An open sheet keeps its colours until it closes. Touch feedback uses Material ripples. `ErrorNote` shows a wrong value under its field. `SystemBars` colours Android's bottom bar on the Flutter screens before Android 15.
- **Desktop site** `BrowserTab.dress` sets the user agent and adds `WIDE_VIEW`, a script that runs before the page (`addDocumentStartJavaScript`) and keeps the page's `viewport` at 1024 wide; an older WebView runs it when the page appears. `ownDesktop` is the tab's own choice from the menu, null follows `TabHost.desktopSites`, which `sendBrowserSettings` sends. `BrowserSession.resume` calls `followDesktopSetting`. The setting never opens a page again and does not change the one on screen, because typed text would be lost: the next page of the tab follows it. `widen` sets the width only when that page starts, and `showsDesktop` tells the menu how the present page was opened. While a page loads, a new user agent would make Android start it again, so `followDesktopSetting` waits until the progress is 100 and the page says it is complete. A page opened before that still has the old look. It looks again every half second while the browser is open, also behind the start page. An embedded frame that starts loading at that very moment can still make Android load the page again. `chosen` holds a choice from the menu until a page starts with it.
- **Adverts and trackers** `assets/blocklist.txt` holds about 102,500 hosts, 2,700 hosts that must not open as pages, and 900 exceptions. `tool/make_blocklist.py` makes it from EasyList and EasyPrivacy (GPL-3.0-or-later): only rules for whole hosts, exceptions with their path and sites, and never `imasdk.googleapis.com`, without which many players and live streams do not start. Make it again before each release. `BlockList` keeps sorted 64-bit hashes and tries a host and each host above it. `AdBlocker` adds the setting (`AdBlocker.on`, sent as `blockAds` by `sendBrowserSettings`), the sites on which the user allows ads (`BrowserStore.adsAllowed`, or `secretChoices` for private tabs) and who asks: the tab's `site` and the host in `Referer`, which names a frame or a page that has only just come. While the next page already asks for its parts (`coming`), late words from Android about the page being left (`isLate`), or a file that a hidden frame of it brings, change nothing, so ads allowed on one site are not allowed for a moment on the next. An unknown asker is let through.
- **Where requests are refused** `shouldInterceptRequest` answers 403 after the check for public addresses and before `BrowserSource.detect`, so an advert's clip is no video of the page. Both checks run for service workers of the normal profile and of each private one, without a tab; workers have no access to files or content addresses. WebView shows the app neither WebSockets nor where a redirect ends, so those pass.
- **Pop-up ads** A tapped window starts in `BrowserSession.behind`, at most three, which is in no list of tabs. Its address reaches `shouldOverrideUrlLoading` before anything loads, also after a redirect; a form's reaches only `shouldInterceptRequest`. An advert host ends the window (`TabHost.refused`). It becomes a tab (`arrived`, `bringIn`) when its page starts, 1.5 seconds after a harmless address unless the answer was no page (`due`), or when `watch` sees that the page behind has written into it. An empty one stays behind until its opener closes, because its address may still come. It takes the screen only from its opener's page, not from Home, and word of a refusal waits while Undo for a closed tab is offered (`afterUndo`). The same check guards a page against turning into an advert (`leadsToAdvert`), but not an address the user opened (`wanted`).
- **Requests at the start of a page** can be seen before Android reports `onPageStarted`. `BrowserTab.documents` counts the pages asked for; requests after the newest one wait in `early` and are added when that page starts, except what the page before had already asked for. They are `uncertain` unless their `Referer` names the new page, or only its site when the page before was of another one.
- **Desktop site in the menu** loads the page again with `reload()`: `loadUrl` does nothing for an address with a `#` part and loses the answer to a form. The page of a sent form stays when the user refuses to send it again, and the next page has the new look. A page that starts with another look than the one before keeps its zoom, so `showWhole` zooms out for a second after it, once the page is on screen and only until the user touches it.
- **Settings rows** `ChoiceRow` opens the values in a bottom sheet, `VersionRow` shows a version with its check and update buttons, `FolderSettings` holds the two folders.
- **Isolation** enable DOM storage for compatible sites. Separate normal and private WebView storage and prevent private tab previews or URLs entering durable browser history and diagnostics. Check isolation on supported Android versions before enabling private tabs. A saved download retains the task data required for retry and normal Library records. `Window.blockCapture` sets `FLAG_SECURE` on every window of a private tab unless `showPrivateTabs` is on. On Android 13 and later `StrawBrowser.protect` also keeps private pages out of the recent apps picture.
- **Release** as in section 11. Verify the update from the earlier releases in [B09](BROWSER-QA.md).

## 3. Repository layout

```
straw/
├─ CLAUDE.md
├─ LICENSE                         GPL-3.0 text
├─ README.md
├─ docs/                           BRD.md, PRD.md, SRS.md, SDD.md
├─ pigeons/
│  └─ straw_api.dart               Flutter–native contract (section 5)
├─ lib/
│  ├─ main.dart                    main(): main engine entry
│  ├─ share_main.dart              @pragma('vm:entry-point') shareMain()
│  ├─ app/
│  │  ├─ bootstrap.dart            shared start-up for both engines → CoreDeps
│  │  ├─ straw_app.dart            GetMaterialApp (main): AppBinding, AppPages
│  │  ├─ share_app.dart            GetMaterialApp (share sheet only): ShareBinding
│  │  ├─ bindings.dart             AppBinding, ShareBinding
│  │  ├─ app_service.dart          AppService (GetxService)
│  │  ├─ routes.dart               Routes, AppPages
│  │  ├─ notice_middleware.dart
│  │  └─ theme.dart                Material 3 light/dark themes
│  ├─ core/                        pure Dart, no Flutter imports
│  │  ├─ error_code.dart
│  │  ├─ straw_exception.dart
│  │  ├─ url_extractor.dart
│  │  ├─ url_normaliser.dart
│  │  ├─ semver.dart
│  │  ├─ choice_key.dart
│  │  ├─ error_log.dart
│  │  ├─ report.dart
│  │  └─ clock.dart
│  ├─ data/
│  │  ├─ native/straw_api.g.dart   generated by Pigeon
│  │  ├─ native/straw_native.dart  thin wrapper, maps errors
│  │  ├─ native/flutter_api_handler.dart  StrawFlutterHandler
│  │  ├─ db/tables.dart
│  │  ├─ db/app_database.dart      (+ .g.dart generated by Drift)
│  │  ├─ models/                   app_settings.dart, settings_codec.dart, library_models.dart, update_models.dart (6.5)
│  │  ├─ github/github_client.dart
│  │  ├─ github/sha256_sums.dart
│  │  └─ repositories/
│  │     ├─ settings_repository.dart
│  │     ├─ library_repository.dart
│  │     ├─ task_repository.dart
│  │     ├─ app_update_service.dart
│  │     └─ engine_service.dart
│  ├─ features/
│  │  ├─ onboarding/  notice_view.dart, notice_controller.dart, notice_binding.dart
│  │  ├─ share/       share_sheet_view.dart, share_controller.dart, get_link_binding.dart,
│  │  │               format_picker.dart, multi_video_list.dart
│  │  ├─ shell/       shell_view.dart, shell_controller.dart, shell_binding.dart
│  │  ├─ home/        home_view.dart, home_controller.dart, link_field.dart, task_tile.dart, banners.dart
│  │  ├─ library/     library_view.dart, library_controller.dart, file_info_sheet.dart
│  │  ├─ player/      player_view.dart, player_controller.dart, player_binding.dart, audio_handler.dart
│  │  ├─ settings/    settings_view.dart, settings_controller.dart
│  │  ├─ about/       about_view.dart, about_controller.dart, about_binding.dart
│  │  └─ errors/      error_view.dart, error_texts.dart
│  └─ l10n/app_en.arb              all user-visible strings, English only (SRS-UI-05)
├─ test/                           mirrors lib/
├─ android/app/src/main/
│  ├─ AndroidManifest.xml
│  ├─ assets/straw_jsc.py          yt-dlp plugin `strawv8` (D-10), copied to filesDir at start-up
│  ├─ assets/blocklist.txt         advert and tracker hosts, made by tool/make_blocklist.py
│  ├─ cpp/                         libstrawmedia.so (D-11): CMakeLists.txt, straw_lame_jni.c, straw_opus_jni.c,
│  │                               lame/ (LAME 3.100 encoder sources, LGPL), opus/ (Opus 1.4, BSD-3), each with its COPYING
│  ├─ res/xml/network_security_config.xml, data_extraction_rules.xml, backup_rules.xml
│  └─ kotlin/<pkg path>/           see 7.1
├─ android/app/src/test/           Kotlin unit tests (JUnit)
└─ .github/workflows/
   ├─ ci.yml                       analyze + tests on every push and pull request
   └─ release.yml                  build, sign, publish on tag v*.*.*
```

## 4. Dependencies

Use the latest stable version of each when the project is scaffolded, and record the exact versions in `pubspec.lock` and Gradle. Every licence must be GPL-3.0 compatible (SRS-NFR-16).

| Layer | Package | Use | Licence |
| --- | --- | --- | --- |
| Dart | get | State, dependency injection, navigation (rules in 6.7) | MIT |
| Dart | drift, drift_flutter, sqlite3_flutter_libs | Database | MIT |
| Dart | freezed_annotation, json_annotation (+ freezed, json_serializable, build_runner, drift_dev as dev) | Immutable models | MIT / BSD-3 |
| Dart | pigeon (dev) | Channel code generation | BSD-3 |
| Dart | http | GitHub API | BSD-3 |
| Dart | media_kit, media_kit_video, media_kit_libs_android_video | Player | MIT |
| Dart | audio_service | Background audio and media notification | MIT |
| Dart | url_launcher | Open GitHub pages in the browser | BSD-3 |
| Dart | flutter_localizations, intl | Localisation | BSD-3 |
| Kotlin | youtubedl-android (library, aria2c; not the ffmpeg module) | Engine | GPL-3.0 |
| C (NDK) | LAME 3.100, encoder sources only, vendored in `cpp/lame` | MP3 encoding (D-11) | LGPL-2.0-or-later |
| C (NDK) | Opus 1.4, vendored in `cpp/opus` (built with its own CMake, static) | Opus decoding (D-11) | BSD-3-Clause |
| Kotlin | androidx.work:work-runtime-ktx (2.12 or later: handles the Android 15 `dataSync` timeout) | Background queue | Apache-2.0 |
| Kotlin | Compose compiler plugin 2.4.10, compose-bom 2026.06.01 (UI, Material 3; newer ones need compileSdk 37), activity-compose 1.13.1 | Browser screens | Apache-2.0 |
| Kotlin | androidx.javascriptengine | V8 sandbox for YouTube JS challenges (D-10) | Apache-2.0 |
| Kotlin | androidx.room (runtime, ktx, compiler via KSP) | Task database | Apache-2.0 |
| Kotlin | kotlinx-serialization-json | Parse yt-dlp JSON | Apache-2.0 |
| Kotlin | kotlinx-coroutines-android | Concurrency | Apache-2.0 |

No other networking, analytics or Google Play libraries (C-03, C-04).

## 5. Flutter–native contract (Pigeon)

**Browser fallback (SRS-INP-10).** DownloadController.openBrowser uses the separate `straw/browser` method channel. BridgeActivity owns StrawBrowser. The home call opens the selected tab, open validates and opens a supplied HTTPS page, and dispose tears down all tabs. The WebView observes media requests and reads video elements from the page and accessible frames. Each navigation clears the source list. The dialog returns a navigation action, a validated source URL or null. Flutter checks the URL before inspect(browserSource: ...) requests formats. Cookies and request headers stay out of the download queue.

`pigeons/straw_api.dart` is the source of truth. Run `dart run pigeon --input pigeons/straw_api.dart` after any change. It implements SRS-IF-01 to IF-09.

```dart
import 'package:pigeon/pigeon.dart';

@ConfigurePigeon(PigeonOptions(
  dartPackageName: 'straw',
  dartOut: 'lib/data/native/straw_api.g.dart',
  kotlinOut: 'android/app/src/main/kotlin/io/github/shajed99/straw/bridge/StrawApi.g.kt',
  kotlinOptions: KotlinOptions(package: 'io.github.shajed99.straw.bridge'),
))

// ---------- Enums ----------

/// Saved by position in the library, so new kinds go at the end.
enum MediaKind { video, audio, file }

enum AudioFormat { m4a, mp3 }

enum InfoKind { single, multi }

enum TaskStatus {
  queued, downloading, processing, paused,
  waitingForNetwork, failed, cancelled, completed,
}

/// Detail shown under the status.
enum TaskStage {
  preparing,        // fetching info, resolving format, checking space
  downloading,      // media parts are downloading
  waitingToRetry,   // network error, waiting 5 s / 30 s / 2 min
  merging,          // stream copy into one file (MediaMuxer), or HLS rewrap
  converting,       // audio conversion (MP3, or Opus → AAC)
  saving,           // copying into MediaStore / SAF / public folder
}

enum InstallStart { started, scheduledWhenIdle, needsPermission }

// ---------- Info ----------

class VideoOption {
  late int height;               // shorter side: 2160, 1440, 1080, 720, …; 0 = the site does not say
  int? estimatedBytes;           // video + audio; null = unknown
  late String codecLabel;        // 'H.264' | 'HEVC' | 'VP9' | 'AV1' | 'Original'
  late String container;         // 'MP4' | 'WebM' (VP9 is saved as WebM, D-05)
  late bool needsProcessing;     // true when streams must be merged
  late bool mayNotPlayOnOldPhones; // true for AV1
  bool? silent;                  // the site has no sound for this video
}

class AudioOption {
  late AudioFormat format;
  int? estimatedBytes;
  late bool needsConversion;     // MP3: always; M4A: only if the site offers Opus only
}

class SubtitleTrack {
  late String lang;              // BCP-47 code from the site, e.g. 'en', 'bn'
  late String name;              // display name, e.g. 'English'
  late bool isAuto;              // auto-generated
}

class MultiEntry {
  late int index;                // 1-based position in the list
  late String url;
  String? title;
  String? thumbnailUrl;
  int? durationSec;
  String? unavailableCode;       // 'E02' | 'E03' | 'E07' | null when downloadable
}

class MediaInfo {
  late InfoKind kind;
  late String sourceUrl;         // the URL that was fetched
  late String id;                // site's id for the item or list
  late String extractorKey;      // yt-dlp extractor, e.g. 'Generic'
  late String title;
  String? uploader;
  int? durationSec;
  String? thumbnailUrl;
  late bool isLive;
  late bool hasDrm;
  // single only (empty lists for multi)
  late List<VideoOption> videoOptions;   // highest first
  late List<AudioOption> audioOptions;   // [m4a, mp3]
  late List<SubtitleTrack> subtitles;    // uploaded first, then auto
  bool? videoUnavailable;        // the site has video, but none Straw can save
  String? infoToken;             // id of the cached info JSON, passed back in enqueue
  // multi only
  int? entryCount;               // null when unknown (channels)
  late List<MultiEntry> entries; // first page (up to 50)
  late bool hasMoreEntries;
  late bool isChannel;           // channel or profile: nothing pre-selected
}

class EntryPage {
  late List<MultiEntry> entries;
  late bool hasMore;
}

// ---------- Tasks ----------

class FormatChoice {
  late MediaKind kind;
  int? maxHeight;                // video only; null = best available
  AudioFormat? audioFormat;      // audio only; required when kind == audio
}

class EnqueueRequest {
  late String url;
  late String normalisedUrl;     // from Dart UrlNormaliser
  String? title;
  String? thumbnailUrl;
  int? durationSec;
  late FormatChoice choice;
  late List<String> subtitleLangs;  // empty = none
  String? infoToken;             // from MediaInfo, single videos only
  String? outputName;            // per-task base name, sanitized by FileNamer
  String? outputTreeUri;         // persisted writable SAF tree, 'standard' for Movies/Music, or the setting when null
  FileRequest? file;             // required when choice.kind == file
  bool? isPrivate;               // from a private tab: notifications do not name it
}

/// What the browser knew about a linked file that is no video.
class FileRequest {
  late String name;              // with its extension
  String? mimeType;
  int? sizeBytes;
  String? userAgent;
  String? referer;               // the page with the link
  late bool isPrivate;           // from a private tab: sent without cookies
}

class TaskSnapshot {
  late int id;
  late String sourceUrl;
  late String normalisedUrl;
  late String title;             // falls back to the URL until info is known
  String? thumbnailUrl;
  late FormatChoice choice;
  late TaskStatus status;
  TaskStage? stage;
  double? percent;
  late int downloadedBytes;
  int? totalBytes;
  int? speedBps;
  int? etaSec;
  String? errorCode;
  String? rawError;              // max 20 KB
  late int createdAtMs;
  int? updatedAtMs;              // last change; the newest failure is listed first
}

class TaskEvent {
  late int taskId;
  late TaskStatus status;
  TaskStage? stage;
  double? percent;
  late int downloadedBytes;
  int? totalBytes;
  int? speedBps;
  int? etaSec;
  String? errorCode;
}

class CompletedTask {
  late int taskId;
  late String contentUri;        // content:// (MediaStore or SAF) or file:// on API 26–28
  late String displayName;       // file name with extension
  late String mimeType;
  late MediaKind kind;
  late int sizeBytes;
  int? durationSec;
  late String title;
  late String sourceUrl;
  late String normalisedUrl;
  late FormatChoice choice;
  late String formatLabel;       // e.g. '1080p · H.264 · MP4', 'MP3 · 192 kbps'
  String? thumbnailPath;         // app-private JPEG for the library grid
  late int completedAtMs;
}

// ---------- Config, engine, device ----------

class DownloadConfig {
  late int parallelDownloads;    // 1–5
  late bool wifiOnly;
  String? videoTreeUri;          // SAF tree URI or null = Movies/Straw
  String? audioTreeUri;          // SAF tree URI or null = Music/Straw
}

class EngineState {
  late String version;           // yt-dlp version, e.g. '2026.12.20'
  String? latestKnown;           // newer version found by the last check
  int? lastCheckedAtMs;
  late bool updating;
}

class DeviceInfo {
  late int sdkInt;
  late List<String> abis;        // Build.SUPPORTED_ABIS order
  late String manufacturer;
  late String model;
  late String appVersion;        // '1.2.3'
  late int versionCode;
  late bool isLowRam;            // ActivityManager.isLowRamDevice or RAM < 3 GB
}

class FolderPick {
  late String treeUri;
  late String displayName;
}

// ---------- Host API (Dart → Kotlin) ----------

@HostApi()
abstract class StrawHostApi {
  // Info (SRS-INF)
  @async MediaInfo getInfo(String url);                       // 30 s timeout → E99 'timeout'
  @async EntryPage getEntries(String url, int offset, int limit, bool isPrivate);

  // Queue (SRS-DL)
  @async List<int> enqueue(List<EnqueueRequest> requests);    // returns task ids, same order
  @async void pause(int taskId);
  @async void resume(int taskId);
  @async void cancel(int taskId);
  @async void retry(int taskId);
  @async void remove(int taskId);                             // Failed → Cancelled and delete row; a task that is no longer Failed stays
  @async List<TaskSnapshot> listTasks();                      // every task not yet imported or removed
  @async int? findActiveTask(String normalisedUrl);           // queued, running, paused or waiting task id, or null
  @async List<CompletedTask> takeCompletedTasks();
  @async void ackImported(List<int> taskIds);
  void configure(DownloadConfig config);

  // Engine (SRS-ENG)
  EngineState engineState();
  @async EngineState checkEngineUpdate(bool force);           // force = ignore 7-day and unmetered rules
  @async EngineState updateEngine();                          // waits until the queue is idle
  void setEngineAutoCheck(bool enabled);

  // App update (SRS-UPD)
  bool canInstallPackages();
  void openInstallPermissionSettings();
  @async String downloadUpdateApk(String url, String expectedSha256, String version); // returns file path
  @async InstallStart installApk(String path, bool waitForIdle);

  // Device and permissions
  DeviceInfo deviceInfo();
  bool notificationsAllowed();
  @async bool requestNotificationPermission();                // Android 13+; true on older
  @async bool requestLegacyStoragePermission();               // Android 8–9; true on 10+
  @async FolderPick? pickFolder();                            // ACTION_OPEN_DOCUMENT_TREE

  // Files (SRS-LIB)
  void openFile(String contentUri, String mimeType);          // ACTION_VIEW chooser ("Open with…")
  void shareFiles(List<String> contentUris, String mimeType);
  @async List<bool> filesExist(List<String> contentUris);
  @async bool deleteFile(String contentUri);

  // Share activity (SRS-INP)
  String? takeSharedText();                                   // text of the intent that opened ShareActivity
  String? takeLaunchUri();                                    // file to open, from a "Download complete" tap
  void closeShareSheet();                                     // finish ShareActivity
  void showToast(String message);                             // Android Toast; survives the sheet closing
}

// ---------- Flutter API (Kotlin → Dart) ----------

@FlutterApi()
abstract class StrawFlutterApi {
  void onSharedText(String text);      // new share while the sheet is open
  void onLaunchUri(String contentUri); // notification tapped while the app is open
}

// ---------- Event stream (Kotlin → Dart) ----------

@EventChannelApi()
abstract class StrawEventApi {
  TaskEvent taskEvents();
}
```

**Errors.** Every host method either returns or throws `FlutterError(code, message, details)` where `code` is `'E01'`–`'E12'` or `'E99'`, `message` is a short English reason for logs and `details` is the raw engine text (max 20 KB). Dart's `StrawNative` turns it into `StrawException` (6.2). No other exception reaches Dart (SRS-IF-07).

**Event rules.** At most one progress event per task every 500 ms; every status change is sent at once (SRS-IF-08). Each engine that listens gets every event.

## 6. Flutter layer

### 6.1 Entry points and start-up

| File | Function | Does |
| --- | --- | --- |
| `main.dart` | `Future<void> main()` | `WidgetsFlutterBinding.ensureInitialized()`, `MediaKit.ensureInitialized()`, `final deps = await bootstrap(isShare: false)`, `runApp(StrawApp(binding: AppBinding(deps)))`. `StrawApp` is a `GetMaterialApp` with `initialBinding`, `getPages: AppPages.pages`, `initialRoute: Routes.shell`, light/dark themes and `themeMode` from `AppService`. |
| `share_main.dart` | `@pragma('vm:entry-point') Future<void> shareMain()` | `final deps = await bootstrap(isShare: true)`, `runApp(ShareApp(binding: ShareBinding(deps)))`. No media_kit, no audio_service. |
| `app/bootstrap.dart` | `Future<CoreDeps> bootstrap({required bool isShare})` | Opens `AppDatabase` (WAL), loads `AppSettings`, creates `StrawNative`, reads `DeviceInfo`, sets up `StrawFlutterHandler`. Returns `CoreDeps` (6.8). The main engine's start-up work (steps 3–6 below) runs in `AppService.startUp()`. |

Main-engine start order:

1. Open the database and load settings.
2. If `acceptedNoticeVersion < kNoticeVersion`, show the notice; nothing else runs until it is accepted (SRS-ONB-01).
   Then, once per installation, `tellOfficial()` names the official page (SRS-ABT-05, setting `notice.official`). `core/OfficialCopy.kt` compares the signer with the release certificate; the `origin` call of `straw/diagnostics` gives Flutter the answer, and `CopyWarning` is the banner on the start page (SRS-ABT-06).
3. `native.configure(settings.toDownloadConfig())`.
4. `library.importCompleted()`, then `library.removeMissing()`.
5. `appUpdates.checkIfDue()` and `engine.checkIfDue()` in the background.
6. If `native.takeLaunchUri()` returns a value, open the player for it.

### 6.2 Core (pure Dart)

```dart
// core/error_code.dart
enum ErrorCode {
  e01, e02, e03, e04, e05, e06, e07, e08, e09, e10, e11, e99;
  String get code;                         // 'E01'
  static ErrorCode fromCode(String? code); // unknown or null → e99
  bool get suggestsEngineUpdate;           // e01, e07, e99 (SRS-ENG-06)
}

// core/straw_exception.dart
class StrawException implements Exception {
  final ErrorCode code;
  final String message;   // short reason for logs
  final String? raw;      // engine text, max 20 KB
  final int? requiredBytes; // E06 only: bytes to free
}

// core/url_extractor.dart (SRS-INP-02, NFR-10)
abstract final class UrlExtractor {
  /// First http/https URL in [text], or null.
  static Uri? firstHttpUrl(String text);
}

// core/url_normaliser.dart (SRS-INP-06)
abstract final class UrlNormaliser {
  static String normalise(Uri url);
}

// core/semver.dart (SRS-UPD-03)
final class SemVer implements Comparable<SemVer> {
  final int major, minor, patch;
  static SemVer? tryParse(String tagOrVersion); // 'v1.2.3' or '1.2.3'; else null
  int compareTo(SemVer other);
  String toString();                             // '1.2.3'
}

// core/choice_key.dart
extension FormatChoiceKey on FormatChoice {
  /// 'video:best', 'video:1080', 'audio:m4a', 'audio:mp3'. Used for duplicate checks.
  String get key;
}

// core/error_log.dart (SRS-ERR-03)
abstract final class ErrorLog {
  static const maxBytes = 20 * 1024;
  static String build({
    required String appVersion,
    required String engineVersion,
    required DeviceInfo device,
    required ErrorCode code,
    required Uri? failingUrl,   // only its host is written
    required String? raw,
  });
}

// core/report.dart (SRS-ERR-04, SRS-ABT-03)
abstract final class Report {
  static String site(String typed);                    // only the website's name, never a full link
  static String title(String code, String site);       // 'Straw E01 on example.com'
  static String answers(String site, String steps);    // the top of the report
  static String ideaTitle(String idea);                // 'Idea: …', about 60 characters
  static String idea(String idea, String why, String version);
  static Uri draft(String repo, String title, String body);  // at most maxDraft (7000) characters
}

// core/clock.dart
abstract interface class Clock { DateTime nowUtc(); }
```

**URL extraction rules** (`UrlExtractor.firstHttpUrl`):

1. Find the first match of `(?i)https?://[^\s<>"'\u0000-\u001F]+`.
2. Trim trailing `.` `,` `;` `:` `!` `?` and closing `)` `]` `}` that have no matching opening bracket inside the URL.
3. Parse with `Uri.tryParse`; reject if the host is empty. Return null if nothing is left.

**Normalisation rules** (`UrlNormaliser.normalise`): lower-case scheme and host; drop the default port (80 for http, 443 for https); remove the fragment unless it starts with `/` or `!` (a route); remove query parameters `utm_*`, `si`, `feature`; keep other parameters in their order; drop an empty `?`. No site-specific rewriting.

### 6.3 Native wrapper

```dart
// data/native/straw_native.dart
class StrawNative {
  StrawNative(this._api, this._events);
  final StrawHostApi _api;
  final StrawEventApi _events;

  /// Every call goes through [_guard], which turns PlatformException into StrawException.
  Future<MediaInfo> getInfo(String url);
  Future<EntryPage> getEntries(String url, {required int offset, int limit = 50});
  Future<List<int>> enqueue(List<EnqueueRequest> requests);
  Future<void> pause(int id);
  Future<void> resume(int id);
  Future<void> cancel(int id);
  Future<void> retry(int id);
  Future<void> remove(int id);
  Future<List<TaskSnapshot>> listTasks();
  Future<int?> findActiveTask(String normalisedUrl);
  Future<List<CompletedTask>> takeCompletedTasks();
  Future<void> ackImported(List<int> ids);
  void configure(DownloadConfig config);
  Stream<TaskEvent> get taskEvents;   // broadcast
  // … one wrapper per host method in section 5, same names and types
  Future<T> _guard<T>(Future<T> Function() call);
}
```

### 6.4 Drift database

`data/db/app_database.dart` — `AppDatabase extends _$AppDatabase`, `schemaVersion = 1`, opened with `PRAGMA journal_mode=WAL` and `PRAGMA busy_timeout=5000` because two engines open it (S-05: 0 errors with two engines writing at once). Every schema change adds a migration step and a migration test (SRS-DATA-01). Before the first change, save the version 1 schema with `drift_dev make-migrations`; it does not run with the current drift/drift_dev pin, so lift the pin first.

**Table `saved_files`** (SRS-LIB, DATA)

| Column | Drift type | Null | Notes |
| --- | --- | --- | --- |
| id | IntColumn autoIncrement | no | Primary key |
| nativeTaskId | IntColumn | no | Unique; the Room task id it came from |
| contentUri | TextColumn | no | Unique |
| displayName | TextColumn | no | File name with extension |
| title | TextColumn | no | Video title, used for search and sort by name |
| mimeType | TextColumn | no | |
| kind | IntColumn (enum MediaKind) | no | |
| sizeBytes | IntColumn | no | |
| durationSec | IntColumn | yes | |
| sourceUrl | TextColumn | no | |
| normalisedUrl | TextColumn | no | Index `idx_saved_norm` |
| choiceKey | TextColumn | no | `FormatChoiceKey.key` |
| formatLabel | TextColumn | no | |
| thumbnailPath | TextColumn | yes | App-private JPEG |
| createdAtMs | IntColumn | no | Index for sorting |
| lastPlayPositionMs | IntColumn | no | Default 0 (SRS-PLY-02) |

**Table `settings_entries`**: `key TEXT PRIMARY KEY`, `value TEXT NOT NULL`. Keys and value formats are in 6.5.

**Table `app_update_state`** (single row, `id = 1`)

| Column | Type | Null | Notes |
| --- | --- | --- | --- |
| id | Int | no | Always 1 |
| latestVersion | Text | yes | '1.3.0' |
| releaseNotes | Text | yes | Markdown from the release body |
| releaseUrl | Text | yes | html_url of the release |
| apkUrl | Text | yes | Asset URL for this phone's ABI |
| apkSha256 | Text | yes | Lower-case hex |
| lastCheckedAtMs | Int | yes | |
| rateLimitedUntilMs | Int | yes | SRS-UPD-04 |
| dismissedVersion | Text | yes | SRS-UPD-11 |
| dismissedAtMs | Int | yes | |
| downloadedApkPath | Text | yes | Deleted at next start (SRS-UPD-12) |

### 6.5 Models and settings

Models are `@freezed` classes (immutable, `copyWith`, equality), declared `abstract class` as freezed 3 requires, in `lib/data/models/`. `SettingsCodec` (pure) maps `AppSettings` to and from `settings_entries` rows; a missing or invalid value falls back to the default.

```dart
enum ThemeChoice { system, light, dark }

@freezed
class FolderSetting with _$FolderSetting {
  const factory FolderSetting({required String treeUri, required String displayName}) = _FolderSetting;
}

@freezed
class AppSettings with _$AppSettings {
  const factory AppSettings({
    @Default(MediaKind.video) MediaKind defaultKind,
    @Default(1080) int? defaultMaxHeight,          // null = Best
    @Default(AudioFormat.m4a) AudioFormat defaultAudioFormat,
    @Default(false) bool quickDownload,
    FolderSetting? videoFolder,                   // null = Movies/Straw
    FolderSetting? audioFolder,                   // null = Music/Straw
    @Default(false) bool wifiOnly,
    @Default(2) int parallelDownloads,            // 1–5
    String? subtitleLang,
    @Default(false) bool clipboardDetection,
    @Default(ThemeChoice.system) ThemeChoice theme,
    @Default(false) bool showPrivateTabs, // in screenshots, recording and mirroring
    @Default(false) bool desktopSites, // ask websites for their desktop version
    @Default(true) bool blockAds, // adverts, trackers and pop-up ads in the browser
    @Default(true) bool engineAutoCheck,
    @Default(true) bool appUpdateAutoCheck,
    @Default(0) int acceptedNoticeVersion,
    String? lastDismissedClipboardUrl,
  }) = _AppSettings;
}

extension AppSettingsX on AppSettings {
  DownloadConfig toDownloadConfig();
  FormatChoice get defaultChoice;
}

@freezed
class SavedFile with _$SavedFile { /* same fields as table saved_files */ }

enum LibrarySort { newest, oldest, name, size }
enum LibraryFilter { all, video, audio }

@freezed
class LibraryQuery with _$LibraryQuery {
  const factory LibraryQuery({
    @Default('') String search,
    @Default(LibrarySort.newest) LibrarySort sort,
    @Default(LibraryFilter.all) LibraryFilter filter,
  }) = _LibraryQuery;
}

@freezed
class AppUpdateOffer with _$AppUpdateOffer {
  const factory AppUpdateOffer({
    required SemVer version,
    required String releaseNotes,
    required String releaseUrl,
    String? apkUrl,          // null → show "Open release page" (SRS-UPD-05)
    String? apkSha256,       // null → install refused (SRS-UPD-07)
  }) = _AppUpdateOffer;
}

@freezed
class GithubRelease with _$GithubRelease {
  const factory GithubRelease({
    required String tagName,
    required String body,
    required String htmlUrl,
    required bool draft,
    required bool prerelease,
    required List<GithubAsset> assets,
  }) = _GithubRelease;
}

@freezed
class GithubAsset with _$GithubAsset {
  const factory GithubAsset({required String name, required String downloadUrl, required int size}) = _GithubAsset;
}
```

**Settings keys** (`settings_entries`)

| Key | Value format | Default |
| --- | --- | --- |
| `format.kind` | `video` / `audio` | `video` |
| `format.maxHeight` | integer or `best` | `1080` |
| `format.audio` | `m4a` / `mp3` | `m4a` |
| `quickDownload` | `true` / `false` | `false` |
| `folder.video` / `folder.audio` | JSON `{"treeUri","displayName"}` or absent | absent |
| `wifiOnly` | bool | `false` |
| `parallel` | 1–5 | `2` |
| `subtitle.lang` | code or absent | absent |
| `clipboard.detect` | bool | `false` |
| `theme` | `system` / `light` / `dark` | `system` |
| `private.capture` | `true` / `false` | `false` |
| `browser.desktop` | bool | `false` |
| `engine.autoCheck` | bool | `true` |
| `appUpdate.autoCheck` | bool | `true` |
| `notice.accepted` | integer | `0` |
| `notice.official` | `1` once the official page was named; not in `AppSettings` | absent |
| `clipboard.dismissed` | URL | absent |

### 6.6 Repositories and services

```dart
// data/repositories/settings_repository.dart (SRS-SET-01, 02)
class SettingsRepository {
  SettingsRepository(this._db, this._native);
  Future<AppSettings> load();
  Stream<AppSettings> watch();
  /// Saves the new settings and, if a queue field changed, calls native.configure().
  /// Engine auto-check changes also call native.setEngineAutoCheck().
  Future<void> update(AppSettings Function(AppSettings current) change);
}

// data/repositories/library_repository.dart (SRS-LIB-01…06, INP-07)
class LibraryRepository {
  LibraryRepository(this._db, this._native, this._clock);
  Stream<List<SavedFile>> watch(LibraryQuery query);
  Future<SavedFile?> byId(int id);
  /// Completed file with the same URL and choice whose file still exists.
  Future<SavedFile?> findDownloaded(String normalisedUrl, FormatChoice choice);
  /// takeCompletedTasks → insert (ignore duplicates by nativeTaskId) → ackImported. Returns count.
  Future<int> importCompleted();
  /// filesExist in batches of 100; deletes rows whose file is gone. Returns count removed.
  Future<int> removeMissing();
  /// native.deleteFile for each (DocumentsContract for files in a custom folder; a missing file counts
  /// as deleted), then deletes the rows that succeeded. Returns ids that failed.
  Future<List<int>> delete(List<int> ids);
  Future<void> savePosition(int id, int positionMs);
}

// data/repositories/task_repository.dart (SRS-DL, INP-08)
class TaskRepository {
  TaskRepository(this._native);
  /// Live list for Home: listTasks() once, then applies taskEvents. Completed tasks drop out
  /// after LibraryRepository.importCompleted() runs (triggered here on each `completed` event).
  Stream<List<TaskView>> watchActive();
  Future<List<int>> enqueue(List<EnqueueRequest> requests);
  Future<int?> findActive(String normalisedUrl);
  Future<void> pause(int id);
  Future<void> resume(int id);
  Future<void> cancel(int id);
  Future<void> retry(int id);
  Future<void> remove(int id);
  bool get isBusy;  // any task Downloading or Processing
}

@freezed
class TaskView with _$TaskView { /* TaskSnapshot fields, updated from TaskEvent */ }

// data/github/github_client.dart (SRS-SW-07, COM-01, COM-04)
class GithubClient {
  GithubClient(this._http, {required String repo, required String appVersion});
  /// GET https://api.github.com/repos/<repo>/releases/latest
  /// Headers: Accept: application/vnd.github+json, User-Agent: Straw/<appVersion>.
  /// 404 → null. 403/429 → use the public latest-release redirect. Other errors → throws.
  Future<GithubRelease?> latestRelease();
  /// Downloads a small text asset (SHA256SUMS.txt), max 64 KB.
  Future<String> fetchText(String url);
}

// data/github/sha256_sums.dart
abstract final class Sha256Sums {
  /// Parses '<64 hex>  <file name>' lines (also accepts one space or '*' before the name).
  static Map<String, String> parse(String text); // file name → lower-case hex
}

// data/repositories/app_update_service.dart (SRS-UPD-01…12)
class AppUpdateService {
  AppUpdateService(this._db, this._github, this._native, this._settings, this._clock);
  /// Runs only if auto-check is on, 24 h have passed and the daily check is due. Manual checks skip the daily throttle.
  /// Returns an offer if the latest release is newer than the installed version.
  Future<AppUpdateOffer?> check({required bool force});
  /// Offer to show in the Home banner, honouring dismissal (3 days).
  Stream<AppUpdateOffer?> watchBanner();
  Future<void> dismiss(SemVer version);
  /// Respects Wi-Fi only; returns the verified APK path (native checks SHA-256).
  Future<String> download(AppUpdateOffer offer);
  /// If the queue is busy, asks native to install when idle.
  Future<InstallStart> install(String path, {required bool waitForIdle});
  /// Deletes leftover APKs from earlier runs (SRS-UPD-12).
  Future<void> cleanUp();
}

// data/repositories/engine_service.dart (SRS-ENG-01…06)
class EngineService {
  EngineService(this._native, this._settings);
  EngineState get state;
  Future<EngineState> checkIfDue();       // native applies the 7-day and unmetered rules
  Future<EngineState> checkNow();         // force = true
  Future<EngineState> update();
}
```

**Asset choice** (`AppUpdateService.check`): take `deviceInfo().abis` in order; for each ABI look for an asset named exactly `straw-<version>-<abi>.apk`; take the first match. Read `SHA256SUMS.txt`, parse it with `Sha256Sums.parse`, and take the line for that file name.

### 6.7 GetX usage rules

Straw uses GetX (package `get`, latest stable 4.x; no release candidates) for state, dependency injection and navigation. GetX is flexible, so these rules keep the code type-safe and testable. Code review checks them.

| # | Rule | Why |
| --- | --- | --- |
| G-01 | **Controllers take their dependencies in the constructor.** Only bindings (and `GetView` widgets) call `Get.find`. A controller never calls `Get.find` or `Get.put` itself. | A missing dependency fails in one place (the binding), and tests can build a controller with fakes without GetX. |
| G-02 | **Every route has a `Binding`.** Long-lived services are registered once in `AppBinding` (main engine) or `ShareBinding` (share engine) with `permanent: true`. Nothing is registered inside `build()`. | One place lists what each screen needs. |
| G-03 | **Reactive state only: `Rx` fields + `Obx`.** No `GetBuilder` or `update()`. Expose `Rx` fields as `final`; change them only through controller methods. | One state style across the app. |
| G-04 | **Streams enter controllers with `bindStream` or a `StreamSubscription` cancelled in `onClose()`.** | No leaks when a screen closes. |
| G-05 | **Use GetX only for state, DI and navigation.** Not `GetConnect` (use `package:http`), not `GetStorage` (use Drift), not GetX translations (use ARB, SRS-UI-05). Snackbars and dialogs through `Get.snackbar` / `Get.dialog` are allowed. | Keeps the data layer plain Dart and the network rules in one client (SRS-COM). |
| G-06 | **Repositories and services are plain Dart classes**, not controllers. Long-lived ones may be wrapped in a `GetxService` only when they hold reactive app-wide state (`AppService`). | The data layer is testable without Flutter. |
| G-07 | **Tests**: `setUp(() => Get.testMode = true)` and `tearDown(Get.reset)`. Controller tests construct the controller directly with fakes (G-01); widget tests register fakes with `Get.put` before pumping. | Each test starts clean (SRS-NFR-15). |
| G-08 | **Each Flutter engine has its own GetX container.** The share engine never assumes anything registered in the main engine. | The two engines are separate Dart isolates. |

### 6.8 Dependency registration (bindings)

`CoreDeps` is what `bootstrap()` returns:

```dart
class CoreDeps {
  final AppDatabase db;
  final StrawNative native;
  final DeviceInfo device;
  final AppSettings initialSettings;
  final Clock clock;
}
```

**`AppBinding` (main engine, `initialBinding` of `StrawApp`), all `permanent: true`**

| Registered type | Created from | Notes |
| --- | --- | --- |
| `AppDatabase`, `StrawNative`, `DeviceInfo`, `Clock` | `CoreDeps` | |
| `SettingsRepository` | db, native | |
| `LibraryRepository` | db, native, clock | |
| `TaskRepository` | native | |
| `GithubClient` | `http.Client()`, `kStrawRepo`, device.appVersion | |
| `AppUpdateService` | db, github, native, settings repo, clock | |
| `EngineService` | native, settings repo | |
| `AppService` (`GetxService`) | all of the above | App-wide reactive state and start-up (below) |

**`ShareBinding` (share engine, `initialBinding` of `ShareApp`), all `permanent: true`**

| Registered type | Notes |
| --- | --- |
| `AppDatabase`, `StrawNative`, `DeviceInfo`, `Clock` | From `CoreDeps` |
| `SettingsRepository`, `LibraryRepository` | Library used read-only (duplicate check) |
| `ShareController` | `closeOnDone: true` |

**Route bindings (main engine)**

| Binding | Registers | Method |
| --- | --- | --- |
| `ShellBinding` | `ShellController`, `HomeController`, `LibraryController`, `SettingsController` | `Get.lazyPut` (created when a tab first shows) |
| `NoticeBinding` | `NoticeController` | `Get.lazyPut` |
| `PlayerBinding` | `PlayerController` with `savedFileId = int.parse(Get.parameters['id']!)` | `Get.put` (one per route; disposed when the route closes) |
| `AboutBinding` | `AboutController` | `Get.lazyPut` |
| `GetLinkBinding` | `ShareController` with `closeOnDone: false` | `Get.put` (sheet opened from Home) |

### 6.9 App-wide service

```dart
// app/app_service.dart
class AppService extends GetxService with WidgetsBindingObserver {
  AppService(this._settingsRepo, this._library, this._tasks, this._appUpdates, this._engine, this._native);

  final settings = Rx<AppSettings>(const AppSettings());   // bound to SettingsRepository.watch()
  final engine = Rx<EngineState?>(null);
  final appUpdateOffer = Rxn<AppUpdateOffer>();             // bound to AppUpdateService.watchBanner()
  final resumed = 0.obs;                                     // increments on every app resume

  ThemeMode get themeMode;                                    // from settings.theme
  bool get noticeAccepted;                                    // acceptedNoticeVersion >= kNoticeVersion

  /// Start-up order of 6.1 steps 3–6. Called from onReady().
  Future<void> startUp();
  /// From native.takeLaunchUri() or StrawFlutterApi.onLaunchUri: finds the SavedFile
  /// (importing completed tasks first) and opens Routes.player.
  Future<void> openLaunchUri(String contentUri);

  @override void onInit();     // bindStream(settings), addObserver
  @override void onReady();    // startUp()
  @override void onClose();    // removeObserver
  @override void didChangeAppLifecycleState(AppLifecycleState state); // resumed → resumed++
}

// app/notice_middleware.dart (SRS-ONB-01)
class NoticeMiddleware extends GetMiddleware {
  @override
  RouteSettings? redirect(String? route);   // not accepted → RouteSettings(name: Routes.notice)
}

// data/native/flutter_api_handler.dart
class StrawFlutterHandler implements StrawFlutterApi {
  StrawFlutterHandler({this.onShared, this.onLaunch});
  final void Function(String text)? onShared;      // share engine → ShareController.start
  final void Function(String uri)? onLaunch;       // main engine → AppService.openLaunchUri
  @override void onSharedText(String text);
  @override void onLaunchUri(String contentUri);
}
```

### 6.10 Features

Each feature has a controller (`GetxController`), a view (`GetView<Controller>` using `Obx`) and, for routes, a binding.

#### Share sheet (SRS-INP-01…08, INF-01…09, FMT, PL-01)

```dart
sealed class ShareState { const ShareState(); }
class ShareIdle extends ShareState {}
class ShareLoading extends ShareState { final Uri url; }
class ShareError extends ShareState { final StrawException error; final bool engineUpdateAvailable; }
class ShareAlreadyDownloaded extends ShareState { final SavedFile file; final MediaInfo? info; }
class ShareAlreadyQueued extends ShareState { final int taskId; }
class ShareSingle extends ShareState {
  final MediaInfo info;
  final MediaKind kind;              // tab
  final int? selectedHeight;         // video
  final AudioFormat selectedAudio;   // audio
  final Set<String> subtitleLangs;
  ShareSingle copyWith({...});
}
class ShareMulti extends ShareState {
  final MediaInfo info;
  final List<MultiEntry> entries;    // loaded so far
  final Set<int> selected;           // entry indexes
  final bool loadingMore;
  final FormatChoice choice;         // one choice for all (SRS-PL-01)
  ShareMulti copyWith({...});
}
class ShareQueued extends ShareState { final int count; }

class ShareController extends GetxController {
  ShareController(this._native, this._library, this._settings, {required this.closeOnDone});
  final bool closeOnDone;            // true in the share engine: close the activity after queuing
  final state = Rx<ShareState>(ShareIdle());

  /// Called with the shared text (takeSharedText in onReady, or StrawFlutterApi.onSharedText).
  Future<void> start(String sharedText);
  void selectKind(MediaKind kind);
  void selectHeight(int? height);
  void selectAudio(AudioFormat format);
  void toggleSubtitle(String lang);
  void toggleEntry(int index);
  void selectAll(bool selected);
  Future<void> loadMore();                 // getEntries(offset = entries.length, limit = 50)
  Future<void> download();                 // builds EnqueueRequest(s), enqueue, ShareQueued, then finish()
  Future<void> downloadAgain();            // from ShareAlreadyDownloaded
  void openExisting();                     // opens the file, then finish()
  void dismiss();                          // finish()
  /// closeOnDone: native.showToast('Added to downloads') + closeShareSheet(); else Get.back() + Get.snackbar.
  void finish({String? toast});
}
```

`start(sharedText)` steps:

1. `UrlExtractor.firstHttpUrl` → none: `ShareError(E01)` with no network call.
2. `normalised = UrlNormaliser.normalise(url)`.
3. `native.findActiveTask(normalised)` → id: `ShareAlreadyQueued`.
4. Quick download has no effect here: a shared link always shows its formats.
5. `getInfo(url)`; on error `ShareError` (with `engineUpdateAvailable` from `EngineState.latestKnown`).
6. `info.isLive` → `ShareError(E11)`. `info.hasDrm` → `ShareError(E03)` (SRS-INF-03, 04).
7. Kind multi: if exactly one downloadable entry, call `getInfo(entry.url)` and continue as single (SRS-INF-08). Otherwise `ShareMulti` with all downloadable entries selected, or none when `isChannel` (SRS-INF-05, 07).
8. Kind single: `library.findDownloaded(normalised, defaultChoice)` → `ShareAlreadyDownloaded`; else `ShareSingle` with the default choice pre-selected. If the default height is missing, the next lower one; if none is lower, the lowest offered. Preferred subtitle pre-selected if offered (SRS-SUB-02).

Views: `ShareSheetView` (`DraggableScrollableSheet` over a transparent `Scaffold`, `Obx` switching on `state`), `FormatPicker` (Video/Audio `SegmentedButton`, a `RadioListTile` per option showing size or "size unknown", plus the codec label and "Converting" or "May not play on older phones" notes), `MultiVideoList` (thumbnail, title, duration, checkbox; unavailable rows greyed with their reason; **Select all**; **Download (n)**; loads more at the end of the list).

#### Shell and Home (SRS-INP-04, 05, DL, UPD banner, ENG banner)

```dart
class ShellController extends GetxController {
  // As built: DownloadController.inSettings (bool); Downloads is one list. showTop() scrolls it up,
  // allFailures shows every failure, clearFailed(tasks) removes them after a confirmation.
  final inSettings = false.obs;
}

class HomeController extends GetxController {
  HomeController(this._app, this._tasks, this._library, this._appUpdates, this._engine, this._native);
  final tasks = <TaskView>[].obs;            // bindStream(TaskRepository.watchActive())
  final clipboardUrl = Rxn<Uri>();           // banner "Download copied link?"
  final linkText = ''.obs;
  final appUpdateProgress = RxnDouble();     // null when not downloading

  Future<void> submitLink();                 // Get.toNamed(Routes.getLink, arguments: linkText.value)
  Future<void> pasteFromClipboard();
  /// ever(_app.resumed, …): if detection is on, read the clipboard once; show the URL if it is
  /// not downloaded, not queued and not equal to clipboard.dismissed (SRS-INP-05).
  Future<void> checkClipboard();
  Future<void> dismissClipboard();
  Future<void> pause(int id);
  Future<void> resume(int id);
  Future<void> cancel(int id);
  Future<void> retry(int id);
  Future<void> remove(int id);
  Future<void> startAppUpdate();             // download → permission check → install (asks first if queue busy)
  Future<void> dismissAppUpdate();           // Later (3 days)
  Future<void> updateEngine();
}
```

`TaskTile` shows title, status text from `TaskStatus` and `TaskStage`, a progress bar (indeterminate during merging, converting and saving), speed, time left, and Pause/Resume/Cancel/Retry/Remove buttons according to the state. Banners read `AppService.appUpdateOffer` and `AppService.engine`.

#### Library (SRS-LIB)

```dart
class LibraryController extends GetxController {
  LibraryController(this._library, this._native);
  final query = const LibraryQuery().obs;
  final searchText = ''.obs;                 // debounce(searchText, 300 ms) → query.search
  final files = <SavedFile>[].obs;           // re-subscribed to LibraryRepository.watch(query) on ever(query)
  final grid = false.obs;
  final selected = <int>{}.obs;              // multi-select mode when not empty

  void setSort(LibrarySort sort);
  void setFilter(LibraryFilter filter);
  void toggleGrid();
  void toggleSelected(int id);
  void clearSelection();
  Future<void> refreshMissing();             // removeMissing (onReady and pull-to-refresh)
  Future<void> deleteSelected();             // Get.dialog confirm, then delete; snackbar for failures
  void shareSelected();
  void open(int id);                         // Get.toNamed(Routes.player(id))
  void openWith(int id);
  Future<void> copySourceLink(int id);
}
```

#### Player (SRS-PLY)

```dart
class PlayerController extends GetxController {
  PlayerController(this._library, {required this.savedFileId});
  final int savedFileId;
  final file = Rxn<SavedFile>();
  final playing = false.obs;
  final position = Duration.zero.obs;
  final duration = Duration.zero.obs;
  final speed = 1.0.obs;             // 0.5–2.0 in 0.25 steps
  final subtitlesOn = true.obs;

  void playPause();
  void seek(Duration to);
  void skip(int seconds);            // ±10
  void setSpeed(double speed);
  void toggleSubtitles();
  @override void onInit();           // load file, open media_kit Player, resume unless within 5 s of the end
  @override void onClose();          // save position, dispose Player
  // a periodic timer saves the position every 5 s
}
```

Audio files use `StrawAudioHandler extends BaseAudioHandler` (audio_service) for background playback and the media notification (SRS-PLY-03).

#### Settings, About, Notice, Errors

```dart
class SettingsController extends GetxController {
  SettingsController(this._app, this._settingsRepo, this._engine, this._appUpdates, this._native);
  Rx<AppSettings> get settings => _app.settings;
  Future<void> change(AppSettings Function(AppSettings s) edit);   // SettingsRepository.update
  Future<void> pickFolder(MediaKind kind);                         // native.pickFolder → change
  Future<void> resetFolder(MediaKind kind);
  Future<void> checkEngineNow();
  Future<void> checkAppUpdateNow();                                // shows the result as a snackbar
}

class AboutController extends GetxController {
  AboutController(this._device, this._app);
  String get appVersion;
  String get engineVersion;
  void showLicences();               // showLicensePage; native licences added to LicenseRegistry at start (SRS-ABT-02)
  Future<void> reportProblem();      // url_launcher: https://github.com/SHAJED99/straw/issues/new?title=…&body=…
}

class NoticeController extends GetxController {
  NoticeController(this._settingsRepo);
  static const kNoticeVersion = 1;
  Future<void> accept();             // saves notice.accepted, then Get.offAllNamed(Routes.shell)
}
```

`ErrorView(StrawException e, {VoidCallback? onRetry})` is a plain widget: it shows the PRD message for `e.code` (from ARB), the actions for that code, and **Copy error log** (`ErrorLog.build`).

#### Routes (GetX, main engine)

```dart
abstract final class Routes {
  static const notice = '/notice';
  static const shell = '/';
  static const about = '/about';
  static const getLink = '/get';               // arguments: String link text
  static String player(int id) => '/player/$id';
}

abstract final class AppPages {
  static final pages = <GetPage>[
    GetPage(name: Routes.notice, page: () => const NoticeView(), binding: NoticeBinding()),
    GetPage(name: Routes.shell, page: () => const ShellView(), binding: ShellBinding(),
            middlewares: [NoticeMiddleware()]),
    GetPage(name: '/player/:id', page: () => const PlayerView(), binding: PlayerBinding(),
            middlewares: [NoticeMiddleware()]),
    GetPage(name: Routes.about, page: () => const AboutView(), binding: AboutBinding()),
    GetPage(name: Routes.getLink, page: () => const ShareSheetView(), binding: GetLinkBinding(),
            opaque: false, fullscreenDialog: true),
  ];
}
```

`ShellView` holds the bottom navigation and an `IndexedStack` of `HomeView`, `LibraryView` and `SettingsView`, switched by `ShellController.tab`. `ShareApp` (share engine) is a `GetMaterialApp` with a single home, `ShareSheetView`, and no routes.

## 7. Native layer (Kotlin)

### 7.1 Packages

```
<pkg>/
├─ StrawApplication.kt
├─ MainActivity.kt           FlutterActivity; main engine
├─ ShareActivity.kt          FlutterActivity; translucent; engine from FlutterEngineGroup, entry shareMain
├─ core/        ServiceLocator.kt, Clock.kt, AppDispatchers.kt
├─ bridge/      StrawApi.g.kt (generated), StrawApiImpl.kt, TaskEventsHandler.kt, Mappers.kt
├─ data/        NativeDb.kt, TaskEntity.kt, TaskDao.kt, TaskRepository.kt, ConfigStore.kt, InfoCache.kt
├─ queue/       QueueStarter.kt, DownloadWorker.kt, TaskScheduler.kt, TaskStateMachine.kt,
│               RetryPolicy.kt, NetworkMonitor.kt, TaskEventBus.kt, ProgressThrottle.kt
├─ pipeline/    TaskRunner.kt, YtDlpRunner.kt, InfoFetcher.kt, YtInfo.kt, FormatResolver.kt, DownloadPlan.kt,
│               YtDlpArgs.kt, ProgressParser.kt, PartDownloader.kt, Processor.kt, SpaceChecker.kt
├─ media/       Remuxer.kt, AudioTranscoder.kt, OpusDecoder.kt, LameEncoder.kt, WebmAudioReader.kt,
│               MuxerSupport.kt, SubtitleConverter.kt, ThumbnailSaver.kt  (D-11, 7.5)
├─ storage/     OutputTarget.kt, OutputTargetFactory.kt, FileNamer.kt, MediaStoreGateway.kt,
│               SafGateway.kt, PendingCleanup.kt
├─ errors/      ErrorCode.kt, StrawError.kt, ErrorMapper.kt
├─ engine/      EngineManager.kt, EngineUpdater.kt, EngineGate.kt, JsChallengeBridge.kt
├─ update/      ApkDownloader.kt, ApkInstaller.kt, InstallResultReceiver.kt, PendingInstall.kt, Sha256.kt,
│               HttpsClient.kt
├─ notify/      Notifications.kt
└─ system/      DeviceInfoProvider.kt, Permissions.kt, FileActions.kt
```

### 7.2 Start-up

```kotlin
class StrawApplication : Application() {
    override fun onCreate()   // ServiceLocator.init(this)
}

object ServiceLocator {
    lateinit var app: Application
    val db: NativeDb
    val config: ConfigStore
    val bus: TaskEventBus
    val tasks: TaskRepository
    val network: NetworkMonitor
    val scheduler: TaskScheduler
    val engine: EngineManager
    val notifications: Notifications
    /** Completes when YoutubeDL and Aria2c are initialised (first run unpacks Python). */
    val engineReady: Deferred<Unit>
    /** Completes when recoverAfterProcessStart has run; the worker and ensureRunning wait for it. */
    val recovered: Deferred<Unit>
    fun init(app: Application)
}
```

`init` order: create the singletons, create notification channels, then on `Dispatchers.IO`: `YoutubeDL.getInstance().init(app)`, `Aria2c.getInstance().init(app)` (first run unpacks Python: under 7 s on a budget phone, ~0.1 s afterwards), `engine.syncBundled()`, `jsBridge.installPlugin()` (copies `assets/straw_jsc.py` to `filesDir/ytdlp-plugins/straw/yt_dlp_plugins/extractor/`) → complete `engineReady`; `tasks.recoverAfterProcessStart()` (SRS-DL-09); `PendingCleanup.run()`; `PendingInstall.cleanStale()`; if `tasks.hasWork()` → `QueueStarter.ensureRunning()`.

Every pipeline call awaits `engineReady` first. A failed initialisation fails tasks with E99 and the raw cause.

`MainActivity.onResume` also calls `QueueStarter.ensureRunning()` when `tasks.hasWork()`: after the Android 15 time limit the system does not let the worker restart until Straw is in the foreground (8.3 step 7).

### 7.3 Room database

`NativeDb : RoomDatabase`, file `straw_native.db`, version 4, migrations required (SRS-DATA-01): Room exports each schema version to `android/app/schemas/` (KSP argument `room.schemaLocation`), and migration tests use those files. Excluded from backup (SRS-DATA-02). Enum columns use the Pigeon-generated Kotlin enums, stored by name through Room's built-in enum support, so no type converters are needed.

**Entity `tasks`**

| Field | Kotlin type | Null | Notes |
| --- | --- | --- | --- |
| id | Long (auto) | no | Primary key |
| sourceUrl | String | no | |
| normalisedUrl | String | no | Index |
| title | String? | yes | From the request or info |
| thumbnailUrl | String? | yes | |
| durationSec | Long? | yes | |
| kind | MediaKind | no | VIDEO / AUDIO / FILE |
| maxHeight | Int? | yes | |
| audioFormat | AudioFormat? | yes | |
| subtitleLangs | String | no | Comma-separated, may be empty |
| infoToken | String? | yes | InfoCache key |
| status | TaskStatus | no | Index |
| stage | TaskStage? | yes | |
| downloadedBytes | Long | no | Default 0 |
| totalBytes | Long? | yes | |
| estimatedBytes | Long? | yes | From the plan |
| errorCode | String? | yes | |
| rawError | String? | yes | Max 20 KB |
| attempt | Int | no | Network retries used, 0–3 |
| formatLabel | String? | yes | Set when the plan is made |
| outputUri | String? | yes | Set when the target is created (for cleanup and completion) |
| customName | String? | yes | Requested base name, retained on retry. The output format determines the extension. |
| customTreeUri | String? | yes | Per-task SAF destination. Fail if access is lost. Version 1 rows migrate with both overrides null. |
| fileRequest | String? | yes | `FileTask` as JSON when kind is FILE (version 3) |
| secret | Boolean | no | Chosen in a private tab. Default 0 (version 4). `publicName`, what notifications call the task, is then "Private download"; otherwise the custom name, the title or the site's name, never the address. |
| outputName | String? | yes | Actual saved name |
| outputMime | String? | yes | |
| outputBytes | Long? | yes | |
| thumbnailPath | String? | yes | `files/thumbs/<id>.jpg` |
| importedToLibrary | Boolean | no | Default false |
| createdAtMs | Long | no | FIFO order |
| updatedAtMs | Long | no | |

```kotlin
@Dao
interface TaskDao {
    @Insert suspend fun insertAll(tasks: List<TaskEntity>): List<Long>
    @Update suspend fun update(task: TaskEntity)
    @Query("SELECT * FROM tasks WHERE id = :id") suspend fun get(id: Long): TaskEntity?
    @Query("SELECT id FROM tasks WHERE normalisedUrl = :url AND status IN (:active) LIMIT 1")
    suspend fun findByUrl(url: String, active: List<TaskStatus>): Long?
    @Query("SELECT * FROM tasks WHERE status = 'QUEUED' ORDER BY createdAtMs, id LIMIT :limit")
    suspend fun nextQueued(limit: Int): List<TaskEntity>
    @Query("SELECT * FROM tasks WHERE status = :status") suspend fun byStatus(status: TaskStatus): List<TaskEntity>
    @Query("SELECT * FROM tasks WHERE NOT (status = 'COMPLETED' AND importedToLibrary) AND status != 'CANCELLED' ORDER BY createdAtMs")
    suspend fun visible(): List<TaskEntity>
    @Query("SELECT * FROM tasks WHERE status = 'COMPLETED' AND NOT importedToLibrary")
    suspend fun completedNotImported(): List<TaskEntity>
    @Query("DELETE FROM tasks WHERE id IN (:ids)") suspend fun delete(ids: List<Long>)
    @Query("SELECT COUNT(*) FROM tasks WHERE status IN ('QUEUED','DOWNLOADING','PROCESSING','WAITING_FOR_NETWORK')")
    suspend fun workCount(): Int
    @Query("SELECT * FROM tasks") fun observeAll(): Flow<List<TaskEntity>>
}
```

### 7.4 Data and queue classes

```kotlin
// data/TaskRepository.kt (SRS-DL-03, DL-09, INP-08)
// One Mutex guards every read-check-write, so two callers cannot both move the same task.
// Speed and ETA live only in memory; bytes are persisted at most every 5 s and on every status change.
class TaskRepository(private val dao: TaskDao, private val bus: TaskEventBus, private val clock: Clock,
                     private val throttle: ProgressThrottle = ProgressThrottle(clock)) {
    suspend fun insert(requests: List<EnqueueRequest>): List<Long>       // status QUEUED
    suspend fun get(id: Long): TaskEntity?
    suspend fun findActive(normalisedUrl: String): Long?                 // not Completed, Cancelled or Failed
    suspend fun findFailed(normalisedUrl: String): Long?
    suspend fun requeueFailed(id: Long, r: EnqueueRequest): Boolean      // Failed → Queued with the new choice (SRS-INP-09)
    suspend fun nextQueued(limit: Int): List<TaskEntity>
    /** Validates with TaskStateMachine, persists, emits a status event. Returns false (and logs) if not
     *  allowed or the task is gone. FAILED stores error.code (E99 if null) and raw cut to 20 KB;
     *  FAILED → QUEUED clears the error and attempt. Leaving DOWNLOADING/PROCESSING drops live progress. */
    suspend fun transition(id: Long, to: TaskStatus, stage: TaskStage? = null, error: StrawError? = null,
                           from: Set<TaskStatus>? = null): Boolean     // also refused when the task is not in `from`
    suspend fun removeCancelled(id: Long)                               // forgets the row after cancel cleanup
    suspend fun setStage(id: Long, stage: TaskStage)                    // running tasks only
    suspend fun setAttempt(id: Long, attempt: Int)                      // network retries used (SRS-DL-07)
    /** Emits through ProgressThrottle (≤ 1 per 500 ms); persists at most every 5 s. Ignored unless running. */
    suspend fun progress(id: Long, p: Progress)
    fun liveProgress(id: Long): Progress?                               // speed and ETA for snapshots
    /** 0–100 of the current media step; memory only, cleared by setStage and status changes. While PROCESSING,
     *  events and snapshots carry this as `percent`, and the byte counts stay as downloaded. */
    suspend fun stepProgress(id: Long, percent: Double)
    fun isProcessing(id: Long): Boolean                                 // memory only; read by TaskScheduler
    /** Title, thumbnail and duration are kept when null; stores estimatedBytes (and totalBytes if unknown) and the label. */
    suspend fun setPlan(id: Long, plan: DownloadPlan, title: String?, thumbnailUrl: String?, durationSec: Long?)
    /** Stores target.location, displayName and mime, so a later run can discard a leftover. */
    suspend fun setOutput(id: Long, target: OutputTarget)
    suspend fun clearOutput(id: Long)                                   // after abort or discard
    suspend fun complete(id: Long, result: FinalFile, thumbnailPath: String?)
    suspend fun visible(): List<TaskEntity>
    suspend fun takeCompleted(): List<TaskEntity>
    suspend fun markImported(ids: List<Long>)                            // deletes the rows
    suspend fun remove(id: Long)
    /** DOWNLOADING, PROCESSING, WAITING_FOR_NETWORK → QUEUED. Others unchanged. Returns count. */
    suspend fun recoverAfterProcessStart(): Int
    suspend fun hasWork(): Boolean
    val changes: Flow<Unit>                                              // fires on every insert or status change
}

data class Progress(
    val downloadedBytes: Long,
    val totalBytes: Long?,
    val speedBps: Long?,
    val etaSec: Long?,
) { val percent: Double? }   // 0.0–100.0; null when totalBytes unknown or 0

// data/ConfigStore.kt
class ConfigStore(prefs: SharedPreferences) {
    var config: DownloadConfig               // default: 2, false, null, null
    val changes: StateFlow<DownloadConfig>
}

// data/InfoCache.kt (D-07)
class InfoCache(private val dir: File, private val clock: Clock) {   // dir = cacheDir/info
    fun put(json: String): String            // returns token (random UUID); in memory, the latest 4 only; not for lists, live or protected videos
    fun keep(token: String)                  // confirmed: writes <token>.json with the age of the lookup
    fun store(json: String): String          // info fetched by a task: straight to a file
    fun get(token: String, maxAgeMs: Long = 30 * 60_000): File?        // null if missing or older
    fun clear()                              // after an engine install: old links may be refused
    fun deleteOlderThan(ageMs: Long = 24 * 3_600_000)
}

// queue/TaskStateMachine.kt (SRS-DL-03)
object TaskStateMachine {
    fun canMove(from: TaskStatus, to: TaskStatus): Boolean
    val allowed: Map<TaskStatus, Set<TaskStatus>>     // table in 8.4
    val terminal: Set<TaskStatus>                     // COMPLETED, CANCELLED
    val running: Set<TaskStatus>                      // DOWNLOADING, PROCESSING
}

// queue/ProgressThrottle.kt — per task; the first update of a run does both; thread-safe
class ProgressThrottle(clock: Clock, emitMs: Long = 500, persistMs: Long = 5_000) {
    data class Decision(val emit: Boolean, val persist: Boolean)
    fun check(taskId: Long): Decision
    fun forget(taskId: Long)                          // when the task stops running
}

// queue/RetryPolicy.kt (SRS-DL-07)
object RetryPolicy {
    val delaysSec = listOf(5L, 30L, 120L)
    fun isRetryable(code: ErrorCode): Boolean          // E05 and network timeouts mapped to E05
    fun delayFor(attempt: Int): Long?                   // attempt 0..2 → seconds; 3 → null (give up)
}

// queue/NetworkMonitor.kt (SRS-DL-06, DL-08)
// connected = NET_CAPABILITY_INTERNET (not VALIDATED, which fails on some working networks);
// unmetered = NET_CAPABILITY_NOT_METERED. Needs ACCESS_NETWORK_STATE.
class NetworkMonitor(context: Context) {
    data class State(val connected: Boolean, val unmetered: Boolean)
    val state: StateFlow<State>                         // ConnectivityManager.registerDefaultNetworkCallback
    fun allows(wifiOnly: Boolean): Boolean = state.value.connected && (!wifiOnly || state.value.unmetered)
}

// queue/TaskEventBus.kt
class TaskEventBus {
    val events: SharedFlow<TaskEvent>                   // extraBufferCapacity = 64, DROP_OLDEST
    fun emit(event: TaskEvent)                          // tryEmit; never suspends. A dropped status event
                                                        // is repaired by the next snapshot (Room has it).
}

// queue/QueueStarter.kt
object QueueStarter {
    const val WORK_NAME = "straw-downloads"
    const val WAIT_NAME = "straw-network"
    /** Cancels "straw-queue", the single name used up to 0.3.0. Called at process start. */
    fun dropOldQueue(context: Context)
    /** enqueueUniqueWork(WORK_NAME, policy, DownloadWorker): APPEND_OR_REPLACE while a worker is
     *  alive in this process (DownloadWorker.alive), else REPLACE. WorkManager runs a worker that
     *  died with the app only after a delay that doubles each time; appending would wait for it.
     *  Called after enqueue,
     *  resume, retry, configure and at process start when there is work. Skipped when
     *  scheduler.offer() is true (a running loop will see the change), so enqueues do not pile
     *  extra workers onto the chain. */
    fun ensureRunning(context: Context)
    /** Enqueues NetworkWaiter under WAIT_NAME (REPLACE) with constraint NetworkType.CONNECTED or
     *  UNMETERED (Wi-Fi only). It calls ensureRunning when there is work. The separate name keeps a
     *  worker that may run now from queueing behind one that waits for Wi-Fi. */
    fun runWhenNetwork(context: Context, unmetered: Boolean)
}

// queue/DownloadWorker.kt (SRS-DL-01, DL-13, DL-14)
// doWork: await ServiceLocator.recovered; setForeground(); run scheduler.runUntilIdle();
// WaitingForNetwork → QueueStarter.runWhenNetwork. If setForeground throws (IllegalStateException,
// i.e. ForegroundServiceStartNotAllowedException: started from the background, or the Android 15
// limit is used up), it runs on as a plain job; when the system stops it, tasks go back to QUEUED
// and WorkManager reruns it. Measured on Android 15: a worker enqueued while Straw is on screen
// gets the foreground service; one enqueued from the background is refused and runs as a job.
// On cancel with stopReason == STOP_REASON_FOREGROUND_SERVICE_TIMEOUT → timeLimitReached().
class DownloadWorker(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {
    override suspend fun doWork(): Result
    override suspend fun getForegroundInfo(): ForegroundInfo   // summary notification, FOREGROUND_SERVICE_TYPE_DATA_SYNC
}

// queue/TaskRun.kt — what the scheduler runs; pipeline/TaskRunner implements it
fun interface TaskRun { suspend fun run(): TaskOutcome }     // throws CancellationException when stopped
sealed interface TaskOutcome {
    data class Completed(val file: FinalFile, val thumbnailPath: String?) : TaskOutcome
    data class Failed(val error: StrawError) : TaskOutcome
}

// queue/TaskNotifier.kt — Notifications implements it; tests use a fake
interface TaskNotifier {
    fun summary(active: Int, total: Int)             // "Downloading x of y"
    fun taskCompleted(taskId: Long, title: String, file: FinalFile)
    fun taskFailed(taskId: Long, title: String, code: ErrorCode)
    fun cancelTask(taskId: Long)
}

// queue/TaskScheduler.kt (SRS-DL-02, 05, 06, 08)
// Running tasks are child coroutines of runUntilIdle. A stop cancels the child; the recorded reason
// picks the next status: pause → PAUSED, cancel → CANCELLED, network → WAITING_FOR_NETWORK,
// none (system stop) → QUEUED. A throw from run() other than cancellation fails the task with E99.
class TaskScheduler(
    private val repo: TaskRepository,
    private val config: StateFlow<DownloadConfig>,            // ConfigStore.changes
    private val network: StateFlow<NetworkMonitor.State>,     // NetworkMonitor.state
    private val runnerFactory: (TaskEntity) -> TaskRun,
    private val notifier: TaskNotifier,
    private val onCancelled: suspend (Long) -> Unit = {},
    private val beforeStart: suspend () -> Unit = {},         // before a task starts while none runs (SRS-ENG-07)
) {
    sealed interface IdleReason {
        data object Empty : IdleReason
        data class WaitingForNetwork(val unmetered: Boolean) : IdleReason
    }
    /** Runs until nothing can run. Never returns while a task is DOWNLOADING or PROCESSING.
     *  A system stop is not a return value: the cancellation is rethrown after tasks go to QUEUED. */
    suspend fun runUntilIdle(): IdleReason
    /** True while the loop will pick up new work itself. Cleared before the loop's final check for
     *  work, so work inserted before a false answer is seen by the loop or by the next worker. */
    fun offer(): Boolean
    fun pause(id: Long): Boolean                    // false if not running here or PROCESSING (PRD: no Processing → Paused)
    fun cancel(id: Long): Boolean
    val isBusy: StateFlow<Boolean>                  // any task DOWNLOADING or PROCESSING
}
```

### 7.5 Pipeline classes

```kotlin
// pipeline/YtInfo.kt — the subset of yt-dlp's JSON Straw reads (kotlinx.serialization, ignoreUnknownKeys)
@Serializable data class YtInfo(
    @SerialName("_type") val type: String? = null,           // 'playlist' for lists, null for videos
    val id: String,
    val title: String? = null,
    val uploader: String? = null,
    val duration: Double? = null,
    val thumbnail: String? = null,
    @SerialName("extractor_key") val extractorKey: String,
    @SerialName("webpage_url") val webpageUrl: String? = null,
    @SerialName("is_live") val isLive: Boolean? = null,
    @SerialName("live_status") val liveStatus: String? = null, // 'is_live', 'is_upcoming', …
    val formats: List<YtFormat> = emptyList(),
    val subtitles: Map<String, List<YtSub>> = emptyMap(),
    @SerialName("automatic_captions") val autoCaptions: Map<String, List<YtSub>> = emptyMap(),
    val entries: List<YtEntry>? = null,
    @SerialName("playlist_count") val playlistCount: Int? = null,
    @SerialName("_has_drm") val hasDrm: Boolean? = null,
) {
    // companion parse(text): an answer with one address and no `formats` (podcasts) becomes one format, if it is a known media file
    fun withDuration(seconds: Long?): YtInfo                  // fills a missing length from the web player, for size estimates
}
@Serializable data class YtFormat(
    @SerialName("format_id") val formatId: String,
    val ext: String,
    val vcodec: String? = null,          // 'none' = audio only
    val acodec: String? = null,          // 'none' = video only
    val height: Int? = null,
    val width: Int? = null,
    @SerialName("format_note") val formatNote: String? = null,
    val filesize: Long? = null,
    @SerialName("filesize_approx") val filesizeApprox: Long? = null,
    val tbr: Double? = null,             // kbit/s
    val abr: Double? = null,
    val protocol: String? = null,
    @SerialName("has_drm") val hasDrm: Boolean? = null,
    @SerialName("audio_channels") val audioChannels: Int? = null,
    @SerialName("language_preference") val languagePreference: Int? = null,   // higher = original track
)
@Serializable data class YtSub(val ext: String, val name: String? = null)
@Serializable data class YtEntry(
    val url: String? = null, val id: String? = null, val title: String? = null,
    val thumbnail: String? = null, val duration: Double? = null,
    @SerialName("ie_key") val ieKey: String? = null,
    val availability: String? = null,    // 'private', 'needs_auth', …
)

// pipeline/YtDlpRunner.kt — one yt-dlp process. Awaits engineReady (failure → E99), adds
// YtDlpArgs.common + prepare() + args and --cache-dir as an option. ServiceLocator's prepare starts
// JsChallengeBridge on first use and returns its ytDlpArgs() (empty if V8 is unavailable). Each
// process runs inside EngineGate.use, so none starts during an engine swap (SRS-ENG-05).
// The blocking execute() runs in its own scope, so a timeout (→ E99) or cancel kills the
// process (destroyProcessById) at once instead of waiting for it. Non-zero exit → ErrorMapper.
class YtDlpRunner(engineReady: Deferred<Unit>, cacheDir: File, gate: EngineGate = EngineGate(),
                  prepare: suspend () -> List<String> = { emptyList() }) {
    // diskCache = false leaves out --cache-dir; the wrapper then adds --no-cache-dir (private tabs)
    suspend fun run(args: List<String>, timeoutMs: Long? = null, diskCache: Boolean = true,
                    onLine: ((String) -> Unit)? = null): String  // stdout
}

// pipeline/InfoFetcher.kt (SRS-INF-01, IF-09, DL-22)
class InfoFetcher(private val ytdlp: YtDlpRunner, private val cache: InfoCache) {
    /** yt-dlp -J; returns parsed info and the cache token of the raw JSON. Timeout 30 s → E99.
     *  secret (a private tab) uses no engine disk cache; task writes the JSON straight to a file. */
    suspend fun fetch(url: String, timeoutMs: Long = 30_000, browser: Boolean = false, durationSec: Long? = null,
                      playlist: PlaylistRequest? = null, listAllowed: Boolean = false,
                      secret: Boolean = false, task: Boolean = false): Pair<YtInfo, String>
    /** The user confirmed: keeps the lookup on disk and returns the identity of the video it showed. */
    fun confirm(token: String): String?
    /** Flat list page: --flat-playlist -J --playlist-items <offset+1>-<offset+limit>. */
    suspend fun fetchEntries(url: String, offset: Int, limit: Int, secret: Boolean = false): Pair<List<YtEntry>, Boolean>
    /** Cached JSON if fresh, otherwise fetch again (90 s timeout: nobody waits on screen). */
    suspend fun forTask(task: TaskEntity, workDir: File): Pair<YtInfo, File>
}

// pipeline/FormatResolver.kt (SRS-FMT-01…09, DL-20) — pure, no Android imports
// av1InMp4 = MuxerSupport.mp4Accepts("av01"), passed in so the resolver stays pure.
object FormatResolver {
    fun videoOptions(info: YtInfo, av1InMp4: Boolean): List<VideoOption>
    fun audioOptions(info: YtInfo): List<AudioOption>
    fun subtitles(info: YtInfo): List<SubtitleTrack>
    /** Throws StrawError E03 (DRM), E11 (live or upcoming), E01 (no usable format). */
    fun plan(info: YtInfo, choice: FormatChoice, subtitleLangs: List<String>, av1InMp4: Boolean): DownloadPlan
}

// pipeline/DownloadPlan.kt
enum class PartRole(val stem: String) { SINGLE("s"), VIDEO("v"), AUDIO("a") }   // work-dir file stem
data class PartSpec(val role: PartRole, val formatId: String, val ext: String, val estimatedBytes: Long?)
sealed interface Processing {
    data object None : Processing                                     // the single part is the file
    data object Rewrap : Processing                                   // HLS part (MPEG-TS) → MP4 or M4A, stream copy
    data class Merge(val container: Container, val convertAudioToAac: Boolean) : Processing
    data class ConvertAudio(val to: AudioTarget) : Processing
}
enum class Container(val ext: String, val mime: String, val label: String) {
    MP4("mp4", "video/mp4", "MP4"), WEBM("webm", "video/webm", "WebM")
}
enum class AudioTarget(val ext: String, val mime: String) {
    AAC_128("m4a", "audio/mp4"), MP3_192("mp3", "audio/mpeg")
}
data class DownloadPlan(
    val parts: List<PartSpec>,          // 1 (SINGLE or AUDIO) or 2 (VIDEO + AUDIO)
    val processing: Processing,
    val outputExt: String,              // 'mp4' | 'webm' | 'm4a' | 'mp3'
    val outputMime: String,
    val kind: MediaKind,
    val subtitleLangs: List<String>,
    val estimatedBytes: Long?,
    val useAria2c: Boolean,
    val label: String,                  // '1080p · H.264 · MP4'
    val failOnMissingPieces: Boolean = false, // a second copy after a refusal (8.2)
) {
    val needsProcessing: Boolean get() = processing != Processing.None
    val downloadBytes: Long?            // sum of the parts; more than estimatedBytes when only the sound is kept
    /** SRS-DL-10. Every output is copied from the work dir, so even an unprocessed file needs room twice. */
    val spaceMultiplier: Double get() = 2.1
}

// pipeline/YtDlpArgs.kt — pure builders, unit tested
object YtDlpArgs {
    fun info(url: String): List<String>
    fun entries(url: String, offset: Int, limit: Int): List<String>
    fun part(infoJson: File, part: PartSpec, outDir: File, useAria2c: Boolean, fragments: Int = 4): List<String>
    fun extras(infoJson: File, outDir: File, subtitleLangs: List<String>): List<String>
    const val PROGRESS_PREFIX = "[straw]"
}

// pipeline/ProgressParser.kt
object ProgressParser {
    /** Parses '[straw] <downloaded>/<total>/<estimate>/<speed>/<eta>' ('NA' allowed). Null for other lines. */
    fun parse(line: String): PartProgress?
}
data class PartProgress(val downloaded: Long, val total: Long?, val speedBps: Long?, val etaSec: Long?)  // total = exact, else estimate
internal fun sumProgress(parts: List<PartSpec>, latest: Map<PartRole, PartProgress>): Progress     // 8.2 rule

// pipeline/PartDownloader.kt (SRS-DL-05, 16, 17, 21)
// Runs through YtDlpRunner, so cancelling the caller (pause, cancel, network, system) kills the
// processes; no stop() is needed.
class PartDownloader(private val ytdlp: YtDlpRunner) {
    /** One yt-dlp process per part (in parallel unless lowRam) plus one extras process, which never
     *  fails the task ('extra.done' marks it finished). A part whose finished '<stem>.<ext>' is in the
     *  work dir is skipped; yt-dlp's --continue resumes '.part' files. 'format.<stem>' records the
     *  format id; TaskRunner first calls dropOtherFormats, so two formats never mix. Reports summed progress from
     *  yt-dlp's thread, never before a part has spoken. Returns role → downloaded file. */
    suspend fun download(
        plan: DownloadPlan, infoJson: File, workDir: File, lowRam: Boolean,
        onProgress: (Progress) -> Unit,
    ): DownloadedParts
    companion object {
        /** Deletes files of roles or format ids that are not in [parts], and conv.m4a with them. */
        internal fun dropOtherFormats(workDir: File, parts: List<PartSpec>)
    }
}
data class DownloadedParts(val media: Map<PartRole, File>, val thumbnail: File?, val subtitles: Map<String, File>)

// ---- media/ (D-11). Code from S-09 on branch spike/engine; timings are for a 10.5-minute
// track on the budget test phone (Snapdragon 680), profile build.

// media/Remuxer.kt — MediaExtractor → MediaMuxer, no re-encoding, samples interleaved by time.
// 1080p H.264 + AAC (279 MB) 13–15 s; VP9 + Opus → WebM (88 MB) 23 s; AV1 + AAC → MP4 (76 MB) 9.5 s.
object Remuxer {
    /** "video/" or "audio/"; an optional input without that track is skipped (HLS without audio). */
    data class Input(val file: File, val mimePrefix: String, val optional: Boolean = false)
    fun trackMime(file: File, prefix: String): String?               // real type of the first matching track
    class Cancelled : Exception                                      // thrown when [cancelled] turned true
    /** Writes the first matching track of every input to [out] (a seekable private file).
     *  [format] is a MediaMuxer.OutputFormat. Checks [cancelled] between samples. */
    fun mux(inputs: List<Input>, out: FileDescriptor, format: Int,
            onProgress: (Double) -> Unit = {}, cancelled: () -> Boolean = { false })
}

// media/TsJoins.kt — see "Pieces of a stream" in 8.7.
object TsJoins {
    /** Renumbers the packets of an MPEG-TS file; other files stay as they are. Returns how many jumps
     *  it closed. Writes a copy that replaces the file when it is complete, so a stop does no harm. */
    fun close(file: File, cancelled: () -> Boolean = { false }): Int
}
// media/AdtsFrame.kt — one AAC frame inside a streamed block, without its header.
internal data class AdtsFrame(val offset: Int, val size: Int, val durationUs: Long) {
    companion object { fun split(b: ByteBuffer, size: Int): List<AdtsFrame> }  // empty when not ADTS
}

// media/AudioTranscoder.kt
object AudioTranscoder {
    /** First audio track → 16-bit interleaved PCM. Opus WebM: WebmAudioReader + OpusDecoder in
     *  process (3.9 s); other Opus: MediaExtractor + OpusDecoder; anything else: MediaCodec
     *  (27 s for AAC). toMp3 and toAac mix surround sound down to stereo (`downmix`). */
    fun decode(file: File, onFormat: (sampleRate: Int, channels: Int) -> Unit,
               onPcm: (pcm: ShortArray, frames: Int, ptsUs: Long) -> Unit, onProgress: (Double) -> Unit = {},
               cancelled: () -> Boolean = { false })
    /** MP3 CBR through LAME, quality 3 (LAME's default). From Opus 26.7 s, from AAC 43.9 s. */
    fun toMp3(input: File, out: OutputStream, kbps: Int, quality: Int = 3,
              onProgress: (Double) -> Unit = {}, cancelled: () -> Boolean = { false })
    /** AAC-LC in M4A through MediaCodec + MediaMuxer. From Opus 43.7 s. The end-of-stream buffer may be
     *  taken by any drain; with no encoder output for 10 s after end of input it fails (a codec must not hang a task). */
    fun toAac(input: File, out: FileDescriptor, kbps: Int,
              onProgress: (Double) -> Unit = {}, cancelled: () -> Boolean = { false })
}
// Every loop of Remuxer and AudioTranscoder checks `cancelled` and throws Remuxer.Cancelled.

// media/OpusDecoder.kt, media/LameEncoder.kt — JNI to libstrawmedia.so (mono or stereo only)
class OpusDecoder(channels: Int, head: ByteBuffer? = null) : Closeable { // 1–8 channels; surround needs the OpusHead block and comes out in Android's order; always 48 kHz; pre-skip from OpusHead bytes 10–11
    val pcm: ShortArray
    fun decode(packet: ByteBuffer, len: Int): Int   // frames per channel
}
class LameEncoder(sampleRate: Int, channels: Int, kbps: Int, quality: Int = 3) : Closeable {
    fun encode(pcm: ShortArray, frames: Int): Pair<ByteArray, Int>
    fun flush(): Pair<ByteArray, Int>
}

// media/WebmAudioReader.kt — single-track audio WebM, read front to back (EBML).
// 31,730 packets in 0.35 s where Android's Matroska extractor takes 10.4 s.
class WebmAudioReader(file: File) : Closeable {
    class Unsupported(msg: String) : Exception(msg)  // more than one track, laced blocks → use MediaExtractor
    val codecId: String; val codecPrivate: ByteArray?; val channels: Int; val sampleRate: Double
    val durationUs: Long; val timeUs: Long
    fun readPacket(buf: ByteBuffer): Int             // −1 at the end
}

// media/MuxerSupport.kt — prefs: the 'straw_native' SharedPreferences; scratchDir: cacheDir/muxer
class MuxerSupport(prefs: SharedPreferences, scratchDir: File) {
    /** Whether this phone's MediaMuxer takes [videoCodec] ('av01', 'hvc1', …) in MP4. Probed once by adding
     *  a track with that MIME type to a muxer on a scratch file; cached per Build.FINGERPRINT. */
    fun mp4Accepts(videoCodec: String): Boolean
    companion object { fun mimeOf(videoCodec: String): String? }    // 'av01.0.08M.08' → 'video/av01'
}

// media/SubtitleConverter.kt — pure, unit tested
object SubtitleConverter {
    /** WebVTT → SRT: drops the header, NOTE/STYLE/REGION blocks, cue settings, word timestamps and cues
     *  left empty, renumbers cues, writes times as HH:MM:SS,mmm, strips tags except <i> <b> <u>, decodes entities. */
    fun vttToSrt(vtt: String): String
}

// media/ThumbnailSaver.kt
object ThumbnailSaver {
    /** Any image yt-dlp wrote (WebP, JPEG, PNG) → JPEG quality 90, longest side at most 1280 px. */
    fun toJpeg(input: File, out: File)
}

// pipeline/Processor.kt (8.7)
class Processor {
    /** Applies plan.processing and returns the finished file in workDir ('out.<ext>', or the
     *  single part itself for Processing.None). Returns an existing 'out.<ext>' at once (Retry).
     *  Deletes the parts it consumed once the output is complete, so the copy into the target
     *  needs no more room than the parts did. [onStage] gets CONVERTING / MERGING before each step,
     *  [onPercent] 0–100 of the current step. Media exceptions → StrawError(E10); ENOSPC stays E06;
     *  a stop of the coroutine sets the media classes' cancelled flag and is rethrown. */
    suspend fun process(plan: DownloadPlan, parts: DownloadedParts, workDir: File,
                        onStage: suspend (TaskStage) -> Unit = {}, onPercent: (Double) -> Unit = {}): File
    companion object {
        const val AAC_KBPS = 128; const val MP3_KBPS = 192
        fun finishedOutput(plan: DownloadPlan, workDir: File): File?   // 'out.<ext>' if processing finished before
    }
}

// pipeline/SpaceChecker.kt (SRS-DL-10)
object SpaceChecker {
    /** Free bytes at the work dir and at the target volume. Throws StrawError(E06, requiredBytes = shortfall). */
    fun check(plan: DownloadPlan, workDir: File, targetVolume: File?, finished: File? = null)
    internal fun copyShortfall(bytes: Long, free: Long): Long?       // [finished] only has to be copied
    internal fun shortfall(plan: DownloadPlan, alreadyInWorkDir: Long, workFree: Long, targetFree: Long?): Long?  // pure
}

// pipeline/TaskRunner.kt — one run of one task, steps in 8.2
class TaskRunner(
    private val task: TaskEntity,
    private val repo: TaskRepository,
    private val info: InfoFetcher,
    private val downloader: PartDownloader,
    private val processor: Processor,
    private val targets: OutputTargetFactory,
    private val workDirs: WorkDirs,
    private val thumbsDir: File,                    // filesDir/thumbs
    private val lowRam: Boolean,                    // ActivityManager.isLowRamDevice, read once at start-up
    private val av1InMp4: () -> Boolean = { false },  // ServiceLocator: muxerSupport.mp4Accepts("av01")
): TaskRun {
    /** Throws CancellationException on pause, cancel or system stop. */
    override suspend fun run(): TaskOutcome
}
```

### 7.6 Storage classes

```kotlin
// storage/OutputTarget.kt (SRS-STO-01…04, DL-11, DL-18)
// Every target receives a finished file from the work dir and copies it in 1 MB blocks
// (279 MB in 0.4 s into a MediaStore item, S-09). Nothing else writes into shared storage.
sealed interface OutputTarget {
    val displayName: String
    val mime: String
    val location: String                // URI or path; what setOutput stores
    /** Copies [file] in, then makes it visible (IS_PENDING = 0, rename, or nothing for SAF). */
    suspend fun commit(file: File, onPercent: (Double) -> Unit): FinalFile
    /** Deletes whatever was created (pending item, hidden file, SAF document). */
    suspend fun abort()

    /** API 29+, default folder: MediaStore item inserted with IS_PENDING = 1, written through
     *  contentResolver.openFileDescriptor(uri, "w"). */
    class MediaStoreItem(val uri: Uri, ...) : OutputTarget
    /** API 26–28, default folder: hidden '.straw<number>.part' in the target folder, renamed without replacing another file, then scanned. */
    class LegacyFile(val partFile: File, val finalFile: File, ...) : OutputTarget   // URI from the scan, else file://
    /** Custom folder: a SAF document created in the chosen tree. The provider renames on a clash. */
    class SafDocument(val uri: Uri, ...) : OutputTarget
}
data class FinalFile(val uri: String, val displayName: String, val mime: String, val sizeBytes: Long)

class OutputTargetFactory(private val ctx: Context, private val config: ConfigStore) {
    /** Picks the target type for this phone, kind and folder setting (8.8). If a SAF permission is lost,
     *  falls back to the default folder (SRS-STO-03; telling the user comes with the bridge). */
    suspend fun create(kind: MediaKind, title: String?, id: String, ext: String, mime: String): OutputTarget
    /** '<video base name>.<lang>.srt' beside the video (SRS-STO-05): SAF tree, else MediaStore Files in
     *  Movies/Straw (Android 15 accepts application/x-subrip there) with Download/Straw as the fallback,
     *  else the legacy folder. */
    suspend fun createSubtitle(kind: MediaKind, videoDisplayName: String, lang: String): OutputTarget
    /** Deletes what an interrupted run left at a stored location (pending item, SAF document, '.part' file). */
    suspend fun discard(location: String)
}

// storage/WorkDirs.kt — filesDir/tasks/<taskId>/
class WorkDirs(root: File) { fun of(taskId: Long): File; fun delete(taskId: Long): Boolean }

// storage/FileNamer.kt (SRS-STO-04) — pure
object FileNamer {
    const val MAX_TITLE = 120
    fun sanitize(title: String?, fallbackId: String): String
    /** 'name.ext', or 'name (2).ext', 'name (3).ext', … while exists(candidate) is true. */
    fun unique(base: String, ext: String, exists: (String) -> Boolean): String
}

// storage/MediaStoreGateway.kt
class MediaStoreGateway(private val resolver: ContentResolver) {
    fun insertPending(kind: MediaKind, displayName: String, mime: String): Uri   // RELATIVE_PATH Movies/Straw | Music/Straw | Download
    fun insertPendingFile(relativePath: String, displayName: String, mime: String): Uri  // Files collection (.srt)
    fun relativePath(kind: MediaKind): String                                     // 'Movies/Straw/' | 'Music/Straw/' | 'Download/'
    fun displayName(uri: Uri): String?                                            // MediaStore renames on a clash
    fun publish(uri: Uri)                                                         // IS_PENDING = 0
    fun delete(uri: Uri): Boolean
    fun nameExists(kind: MediaKind, displayName: String): Boolean
    fun ownPendingItems(): List<Uri>                                              // API 30+, QUERY_ARG_MATCH_PENDING
}

// storage/SafGateway.kt
class SafGateway(private val ctx: Context) {
    fun hasPermission(treeUri: String): Boolean
    fun createFile(treeUri: String, displayName: String, mime: String): Uri
    fun createSibling(treeUri: String, displayName: String, mime: String): Uri   // subtitles next to the video
    fun nameExists(treeUri: String, displayName: String): Boolean
}

// storage/PendingCleanup.kt (SRS-NFR-06)
object PendingCleanup {
    /** Deletes Straw's pending MediaStore items and '.*.part' legacy files not owned by an active task,
     *  and work dirs of tasks that no longer exist. Runs at process start. */
    suspend fun run()
}
```

### 7.7 Errors

```kotlin
enum class ErrorCode { E01, E02, E03, E04, E05, E06, E07, E08, E09, E10, E11, E12, E99 }
data class StrawError(val code: ErrorCode, val message: String, val raw: String? = null,
                      val requiredBytes: Long? = null) : Exception(message)

object ErrorMapper {
    /** First matching rule in the table in 8.6 wins. */
    fun fromEngine(stderr: String, exitCode: Int?): StrawError
    fun fromThrowable(t: Throwable): StrawError          // IOException, UnknownHostException, ENOSPC, …
    fun toFlutterError(e: StrawError): FlutterError       // code = e.code.name, details = raw cut to 20 KB
}
```

### 7.8 Engine and app update

```kotlin
// engine/EngineManager.kt (SRS-ENG-01…06). State in SharedPreferences straw_native:
// engine.version, engine.latestKnown, engine.lastCheckedAtMs, engine.autoCheck (default true).
class EngineManager(prefs: SharedPreferences, updater: EngineUpdater, gate: EngineGate,
                    queueBusy: StateFlow<Boolean>,          // TaskScheduler.isBusy
                    unmetered: () -> Boolean, clock: Clock,
                    bundledVersion: String,                 // BuildConfig.BUNDLED_YTDLP
                    libraryVersion: () -> String?,          // YoutubeDL.version(ctx): set only by its own updater
                    reinstallBundled: () -> Unit,           // delete the engine file, YoutubeDL.init_ytdlp
                    scope: CoroutineScope,                  // outlives callers of updateBundled
                    downloadsAllowed: () -> Boolean,        // network and the Wi-Fi only setting
                    onInstalled: () -> Unit = {}) {         // InfoCache.clear
    val states: StateFlow<EngineState>                    // for the Flutter event stream
    fun state(): EngineState
    var autoCheck: Boolean                                // JVM setter is setAutoCheck
    /** force = false: only if auto-check on, 7 days since the last check (or never), network unmetered;
     *  else returns the stored state. Stores latestKnown only if newer than the installed version.
     *  GitHub failure → E99. */
    suspend fun check(force: Boolean): EngineState
    /** updating = true; fetches the latest release; if newer, waits for queueBusy == false, then
     *  gate.exclusive { updater.install(release) }. Failure → E99, the old engine stays and latestKnown is
     *  kept. The returned state always has updating = false. */
    suspend fun update(): EngineState
    /** SRS-ENG-07. Replaces the bundled engine before first use; callers share one attempt and wait at most
     *  waitMs. Skipped with auto-check off, downloads not allowed, a busy queue or a newer engine. Never
     *  fails; tries again after 1 min. Called through ServiceLocator.prepareEngine() by getInfo and by
     *  TaskScheduler.beforeStart (not by the worker: the network may still read as down at cold start). */
    suspend fun updateBundled(waitMs: Long = 60_000)
    /** Start-up, after YoutubeDL.init: youtubedl-android copies its bundled yt-dlp only when no engine file
     *  exists, so a newer bundled engine would never replace an older downloaded one. If bundledVersion is
     *  newer than installedVersion(), calls reinstallBundled(). Also records the version and drops a
     *  latestKnown that is no longer newer. */
    fun syncBundled()
    /** engine.version, else libraryVersion(), else bundledVersion (no process is started). */
    fun installedVersion(): String
    companion object { fun isDue(nowMs: Long, lastCheckedAtMs: Long?, autoCheck: Boolean, unmetered: Boolean): Boolean }
}

// engine/EngineGate.kt (SRS-ENG-05)
class EngineGate {
    suspend fun <T> use(block: suspend () -> T): T         // every yt-dlp process; waits while a swap runs
    /** Stops new processes, waits for running ones to end, runs block. EngineManager calls it only after the
     *  queue is idle, so a task started meanwhile waits in use() instead of deadlocking the swap. */
    suspend fun <T> exclusive(block: suspend () -> T): T
}

// engine/EngineUpdater.kt (confirmed by S-03)
// The engine file is <noBackupFilesDir>/youtubedl-android/yt-dlp/yt-dlp (a Python zipapp, ~3 MB).
// youtubedl-android's own updater verifies no checksum and deletes the old file first, so Straw does not use it.
open class EngineUpdater(http: HttpsClient, engineFile: File,
                         runVersion: suspend () -> String) {  // 'yt-dlp --version' through YoutubeDL directly
    data class Release(val tag: String, val binaryUrl: String, val sumsUrl: String)
    /** GET https://api.github.com/repos/yt-dlp/yt-dlp/releases/latest → tag (version) and asset URLs. */
    suspend fun latestVersion(): String
    open suspend fun latestRelease(): Release
    /** Downloads the 'yt-dlp' asset to yt-dlp.new and checks it against the 'SHA2-256SUMS' line for yt-dlp,
     *  keeps the current file as yt-dlp.bak, moves yt-dlp.new into place and runs '--version'. If that
     *  fails or reports another version, restores yt-dlp.bak and throws. Throws on hash mismatch; the old
     *  engine stays. The caller holds EngineGate.exclusive. */
    open suspend fun install(release: Release)
    companion object {
        fun parseRelease(body: String): Release
        fun checksumFor(sums: String, name: String): String?   // 'hash  name' or 'hash *name'
        fun compareVersions(a: String, b: String): Int          // '2026.12.12.1' > '2026.12.12'
    }
}

// engine/JsChallengeBridge.kt (D-10, S-08)
class JsChallengeBridge(private val ctx: Context) {
    /** Start-up: copies assets/straw_jsc.py to <filesDir>/ytdlp-plugins/straw/yt_dlp_plugins/extractor/.
     *  The plugin registers nothing on a yt-dlp without the JS challenge API (the bundled 2025.11.12). */
    fun installPlugin()
    /** Lazily connects JavaScriptSandbox (0.3–0.7 s) and opens a ServerSocket on 127.0.0.1:0 with a random
     *  32-digit token. Returns false if JavaScriptSandbox.isSupported() is false (old WebView) or
     *  JS_FEATURE_EVALUATE_WITHOUT_TRANSACTION_LIMIT is missing (scripts are 3.5–5 MB): yt-dlp then falls back
     *  to QuickJS. */
    suspend fun ensureStarted(): Boolean
    /** Extra yt-dlp arguments: '--plugin-dirs <filesDir>/ytdlp-plugins' and
     *  '--extractor-args youtube-strawv8:port=<port>;token=<token>'. Empty when not started. */
    fun ytDlpArgs(): List<String>
    // Only POST with header X-Straw-Token (compared in constant time) and a body up to 32 MB; else 403/405/413.
    // At most 16 connections wait without having shown the token. A new one closes the oldest, so idle
    // connections of another app cannot keep the engine out. At most 32 header lines.
    // Each body is evaluated in a new isolate (max heap 512 MB) with a console.log shim and a global
    // structuredClone polyfill; the response is what the script printed. If the sandbox process died, it
    // reconnects once. The app's own cleartext ban does not apply: yt-dlp's Python uses native sockets.
    fun stop()
}

// update/ApkDownloader.kt (SRS-UPD-06, 07)
class ApkDownloader(private val http: HttpsClient, private val notifications: Notifications,
                    private val network: NetworkMonitor, private val config: ConfigStore) {
    /** Downloads to cacheDir/updates/straw-<version>.apk with a progress notification, waits for an
     *  allowed network, computes SHA-256 and deletes the file on mismatch (throws E99 'checksum'). */
    suspend fun download(url: String, expectedSha256: String, version: String): File
}

// update/ApkInstaller.kt (SRS-UPD-08…10)
class ApkInstaller(private val ctx: Context, private val scheduler: TaskScheduler) {
    fun canInstall(): Boolean                             // packageManager.canRequestPackageInstalls()
    fun openPermissionSettings()                          // ACTION_MANAGE_UNKNOWN_APP_SOURCES for Straw
    /** waitForIdle && scheduler busy → saves PendingInstall, returns SCHEDULED_WHEN_IDLE.
     *  Else opens a PackageInstaller session, writes the APK, commits with InstallResultReceiver. */
    suspend fun install(apk: File, waitForIdle: Boolean): InstallStart
}

// update/PendingInstall.kt
object PendingInstall {
    fun save(path: String)
    fun take(): String?
    /** Called when the queue becomes idle: if the app is in the foreground, start the install;
     *  otherwise post "Update ready to install" whose tap starts it. */
    fun onQueueIdle(ctx: Context)
    fun cleanStale()                                       // deletes leftover APKs (SRS-UPD-12)
}

// update/InstallResultReceiver.kt
class InstallResultReceiver : BroadcastReceiver()          // STATUS_PENDING_USER_ACTION → start EXTRA_INTENT

// update/Sha256.kt
object Sha256 { fun ofFile(file: File): String }            // lower-case hex, streamed in 64 KB blocks

// update/HttpsClient.kt: HttpURLConnection wrapper; https only; User-Agent 'Straw/<version>'; follows
// redirects by hand (at most 5), each hop only to github.com, api.github.com or *.githubusercontent.com
// (SRS-COM-03, 04). Open, so tests can fake it.
open class HttpsClient(private val userAgent: String) {
    open suspend fun getText(url: String): String         // JSON or a checksum file
    open suspend fun download(url: String, to: File, onProgress: (Long, Long?) -> Unit = { _, _ -> })
    companion object { fun allowed(url: String): Boolean }
}
```

### 7.9 Bridge and activities

`BridgeActivity` creates an engine in a shared FlutterEngineGroup. MainActivity runs `main` with plugins and ShareActivity runs `shareMain` from main.dart with automatic plugin registration disabled. The share engine uses Pigeon only. The main engine imports completed tasks into Drift in a transaction and acknowledges the task IDs afterwards. A repeated import checks the native ID and content URI before acknowledging.

Each activity registers StrawApiImpl and its TaskEventsStreamHandler on the engine messenger. AndroidApi manages permission and folder results, file actions and update installation. Activity cleanup cancels the UI scope. The queue runs independently. Every host IO call waits for startup recovery. A process-wide mutex serializes duplicate checks and enqueue across both engines.

PendingCleanup runs before the queue starts. It keeps failed and paused work directories for retry and deletes cancelled, completed and orphaned task directories. It limits MediaStore deletion to pending rows owned by this package in Straw folders and preserves active output IDs. On older Android versions it only removes legacy partials recorded in Room. Untracked public files are left alone.

### 7.10 Notifications

| Channel id | Importance | Used for |
| --- | --- | --- |
| `downloads` | Low | Summary "Downloading x of y" (id 1) and per-task progress (id 1000 + taskId) |
| `completed` | Default | "Download complete" (id 100000 + taskId), tap opens MainActivity with the file URI; failures "Download failed" |
| `updates` | Low | App update download progress (id 2); "Update ready to install" (id 3) |
| `system` | Default | "Downloads paused by Android's time limit. Open Straw to continue." (id 4) |

```kotlin
// Every post checks POST_NOTIFICATIONS first (Android 13+ may refuse it; downloads still run).
class Notifications(private val ctx: Context) : TaskNotifier {
    fun createChannels()
    fun foregroundInfo(active: Int, total: Int): ForegroundInfo
    fun clearSummary()                                       // worker end
    fun clearTimeLimit()                                     // worker got the foreground again
    fun taskProgress(task: TaskEntity, p: Progress?)        // updates at most once per second (SRS-DL-04)
    fun taskCompleted(taskId: Long, title: String, uri: String, mime: String)
    fun taskFailed(taskId: Long, title: String, code: ErrorCode)
    fun cancelTask(taskId: Long)
    fun updateProgress(percent: Int?)
    fun updateReady()
    fun timeLimitReached()
}
```

## 8. Key algorithms

### 8.1 Format resolution (`FormatResolver`)

**Usable formats.** Drop formats with `has_drm == true`, an image extension (`mhtml`, `jpg`, `gif`, …), `protocol` other than `https`, `http`, `m3u8`, `m3u8_native` or `http_dash_segments` (yt-dlp needs FFmpeg for the rest, D-11), or `vcodec == "none" && acodec == "none"`. If every format had DRM, or `_has_drm` is true for the item, throw E03. If nothing is left, throw E01.

**Classes.** Progressive: picture and sound. Video-only: `acodec == none`. Audio-only: `vcodec == none`, or a sound file's extension (`mp3`, `m4a`, `ogg`, …). A missing `vcodec` or `acodec` otherwise counts as present. When all plain files are sound, an HLS playlist without codecs or height is their copy, not a video.

**Quality** of a format is its shorter side (`min(width, height)`; the height when there is no width), so a 1080 × 1920 phone video is 1080p. `VideoOption.height` and `maxHeight` hold this value. Null when the site gives no size.

**Codec rank and container** (lower rank is better): `avc1`/`h264` = 0 → MP4, `hev1`/`hvc1`/`h265` = 1 → MP4, `vp09`/`vp9` = 2 → WebM, `av01` = 3 → MP4, used only if `MuxerSupport.mp4Accepts("av01")`. A video-only stream without a codec name ranks last. Any other codec is used only as a progressive file needing no processing (D-05).

**Size of a format:** `filesize ?: filesize_approx ?: (tbr * 1000 / 8 * duration)` when `tbr` and `duration` are known, else null.

**Audio candidates:** audio-only formats, without `drc` in the id, with at most 2 channels and no audio description (unless nothing else is left). Order: `language_preference` (the original track first: some sites offer dubbed tracks), a plain file before HLS, `abr` or `tbr`, then the word at the end of `format_note` (high, medium, low). A later format wins a tie, because yt-dlp lists the worst first.

**Best audio for MP4/M4A:** AAC (`mp4a…` or `aac`), else Opus, else a track without a codec name (from the video's own playlist if possible), else any. Whatever is not AAC is converted to AAC 128 kbps. The site's codec names only decide the label: `Processor` reads the real track.

**Best audio for WebM:** best Opus, else best Vorbis. MediaMuxer cannot put AAC in WebM, so a VP9 format with no Opus or Vorbis audio on the site is skipped.

**Best audio for MP3:** best Opus (fastest to decode, S-09), else best AAC, else any audio-only format.

**Video options.** One option for each distinct quality (≤ 4320), highest first. If no format has a quality, one option with height 0 for the best file, labelled `Original` without a size (`'Original · MP4'`). Files most phones cannot play (`flv`, `avi`, `ogv`) count only if nothing else can be saved. For one quality:

1. Candidates are progressive MP4 with H.264 + AAC, plain MP4 without codec names (H.264 in practice; a `.mov` is not included, since it is often a huge editing copy) and video-only formats with their best audio. Order: codec rank, plain file before HLS (HLS sizes are peaks), named codec before unnamed, one file before two streams (SRS-FMT-08), then highest `tbr`. The first one that has audio for its container wins. AV1 is used only if nothing else exists at that quality (SRS-FMT-09).
2. One file → plan `SINGLE`, `Processing.None`, or `Rewrap` for HLS, because yt-dlp writes MPEG-TS without FFmpeg. Two streams → plan `VIDEO + AUDIO`, `Merge(container, convertAudioToAac = container is MP4 and audio is not AAC)`.
3. Else an HLS video without codec names is paired with the audio of the same master playlist.
4. Else another progressive file is saved as it is, with its own extension (HLS only for H.264, HEVC or no codec name, with Rewrap).
5. Else, only if the site lists no sound at all, the video alone: `silent = true`, label ends in `No sound`. Sound that exists but cannot be used (DRM, protocol) never leads here.

`estimatedBytes` = video size + audio size (null if both unknown). `mayNotPlayOnOldPhones` = AV1. `MediaInfo.videoUnavailable` is true when the site has video but no option is left; the sheet then says that only the sound can be saved.

**Choosing a height for a FormatChoice:** `maxHeight == null` → the highest option. Otherwise the highest option ≤ `maxHeight`; if none, the lowest option (SRS-FMT-06, PL-01). Quick download never picks a silent video by itself. A vertical video queued before 0.15 stored the longer side, so it may resume in another quality.

**Audio options.** M4A: best AAC → `Processing.None` (`Rewrap` if it is HLS); best Opus → `ConvertAudio(AAC_128)`, `estimatedBytes = duration × 16 000`; a track without a codec name → `Rewrap`, which copies AAC and converts anything else; any other → `ConvertAudio(AAC_128)`. MP3: best audio for MP3 → `ConvertAudio(MP3_192)`; `estimatedBytes = duration × 24 000`. An audio-only MP3 file is saved as it is, but MP3 inside HLS is converted.

**Sound from a combined file.** If the site has no audio-only stream, both choices use one progressive file (part `SINGLE`). For M4A, files whose sound can be copied come first (SRS-FMT-07). Take the lowest quality from 360p up, because smaller files often have poor sound, unless it costs over 100 MB more than the best one below 360p (without sizes: unless it is above 540p). Files of unknown quality are taken in listed order. Plain files come before HLS, except that an AAC stream up to 540p beats a plain file with no size that may be huge.

**Direct links.** `extractorKey == "Generic"` with one format that is a plain file (not HLS or DASH) → `useAria2c = true` (SRS-DL-20). A video is planned as `SINGLE`, saved with its own extension; codec label `Original` and height 0 when unknown, label e.g. `'MP4'`. Every other site uses yt-dlp's own downloader. Measured: a direct MP4 link resolves in 6 s.

**Subtitle list.** Uploaded subtitles first, then automatic captions for languages with none; never `live_chat`. YouTube lists about 150 machine translations of its automatic captions and marks the original track with an `-orig` key (`en-orig`, "English (Original)"); when any `-orig` key exists, only those automatic tracks are offered.

**Thumbnail and subtitles.** The thumbnail is always fetched for the library (`ThumbnailSaver`), never embedded. Chosen subtitles are saved beside the video as `<name>.<lang>.srt` (SRS-STO-05); nothing is embedded (D-11).

**Label.** `'<height>p · <codecLabel> · MP4'` or `'<height>p · VP9 · WebM'`, `'Original · MP4'` (size unknown), `'… · No sound'`, `'M4A'`, `'M4A · AAC 128 kbps'`, `'MP3 · 192 kbps'`.

### 8.2 Task run (`TaskRunner.run`)

**Second copy.** When the server answers 403, 404 or 410 for a part (`ErrorMapper.isRefusal`) and no media bytes are on disk (`PartDownloader.hasBytes`), the runner tries `FormatResolver.alternative`: the same quality and file type from another kind of link or server, never a dub or audio description in place of the original sound. Its plan has `failOnMissingPieces`, which adds `--abort-on-unavailable-fragments`. The refused format IDs are kept in `refused` in the work folder so that a resumed task stays on the second copy. A final failure deletes the file, unless bytes of the second copy are there and the failure was E05, E06 or a refusal. With bytes on disk a refusal fails the task as before, because Retry continues them with a fresh link. If the second copy fails with E99, the first refusal is reported.

```mermaid
flowchart TD
    S([Task picked from queue]) --> A["status DOWNLOADING, stage PREPARING<br/>await engineReady"]
    A --> B["InfoFetcher.forTask<br/>(cached JSON if under 30 min old)"]
    B --> C{isLive / DRM?}
    C -- yes --> F1["Failed E11 / E03"]
    C -- no --> D["FormatResolver.plan → setPlan"]
    D --> E{"SpaceChecker:<br/>free ≥ estimate × 2.1"}
    E -- no --> F2["Failed E06 (+ bytes to free)"]
    E -- yes --> G["stage DOWNLOADING<br/>PartDownloader: video and audio in parallel,<br/>4 fragments each; extras (thumb, subs)"]
    G -- network error --> R{"attempt < 3?"}
    R -- yes --> RW["stage WAITING_TO_RETRY<br/>wait 5 s / 30 s / 2 min"] --> G
    B -- network error --> R
    R -- no --> F3["Failed E05"]
    G -- network lost --> W["WAITING_FOR_NETWORK<br/>(partial files kept)"]
    G --> I{plan.processing}
    I -- None --> H
    I -- Merge / Rewrap --> K["status PROCESSING, stage MERGING<br/>Remuxer into workDir/out.ext"]
    I -- ConvertAudio --> L["status PROCESSING, stage CONVERTING<br/>AudioTranscoder AAC 128 / MP3 192<br/>into workDir/out.ext"]
    K --> H
    L --> H
    H["OutputTargetFactory.create → setOutput<br/>stage SAVING: target.commit(file)"]
    H --> N["Save subtitles beside the file (SRT)<br/>keep thumb as files/thumbs/&lt;id&gt;.jpg<br/>delete work dir"]
    N --> O(["COMPLETED → notification"])
    K -- media error --> F4["Failed E10; parts kept for Retry"]
    L -- media error --> F4
```

Rules:

- Work dir: `filesDir/tasks/<taskId>/` (private, SRS-DL-11). Files: `v.<ext>`, `a.<ext>`, `s.<ext>` (single), `extra.<ext>` (thumbnail and subtitles as yt-dlp wrote them), `thumb.jpg`, `sub.<lang>.srt`, `out.<ext>` (processed output).
- Progress: `downloaded = Σ part downloaded`, `total = Σ part total` (null if any is unknown and no estimate exists), `speed = Σ speed`, `eta = (total − downloaded) / speed`.
- On any failure after `setOutput`, call `target.abort()`. Parts stay until processing has finished (or until Cancel or Remove), so Retry does not download again when the parts are complete; a finished `out.<ext>` is reused by Retry.
- Pause: stop processes, keep the work dir. Cancel: stop processes, `target.abort()`, delete the work dir within 5 s (SRS-DL-12).
- Low-RAM phones (`ActivityManager.isLowRamDevice`): parts run one after the other (SRS-DL-21).
- A run starts by discarding `task.outputUri` if set: a run that died while saving left a pending item, and its name would push the new file to `(2)`.
- Retry (`withRetries(stage)`, around `InfoFetcher.forTask` and the download, which share the attempts): an E05 waits `RetryPolicy.delayFor(attempt)` with stage WAITING_TO_RETRY, stores the attempt and tries again; other errors, or E05 with no retries left, fail the task.
- Progress reaches the repository through a conflated flow (yt-dlp reports on its own thread); the last value is written after the download returns, so status changes copy the final bytes into the row.
- Cancel cleanup runs in `TaskScheduler`'s `onCancelled` hook (`ServiceLocator.finishCancelled`): discard `outputUri`, delete the work dir, then remove the row (`repo.removeCancelled`) so the link is not kept. `PendingCleanup` removes rows left by a process death.
- Subtitles (SRS-STO-05): VTT files become `sub.<lang>.srt` in the work dir before saving; after the video is committed each goes through `OutputTargetFactory.createSubtitle`. A subtitle that fails is logged and the task still completes (a Should).
- A finished `out.<ext>` in the work dir (`Processor.finishedOutput`) skips the download: Retry after a failure at the saving step goes straight to saving.
- Processing reports through a conflated flow into `repo.stepProgress`; `onStage` calls `repo.setStage`.

### 8.3 Scheduler loop (`TaskScheduler.runUntilIdle`)

1. Collect `repo.changes`, `config.changes` and `network.state`.
2. On each change: `free = config.parallelDownloads − running.size`. If `network.allows(config.wifiOnly)`, start `free` tasks from `repo.nextQueued(free)`, each in its own coroutine with `TaskRunner.run()`.
3. If the network stops being allowed: stop the running tasks (as a pause), move them to WAITING_FOR_NETWORK. PROCESSING tasks (`repo.isProcessing`) are left to finish: the media step needs no network. `pause` is refused for them too. If a pause or network stop races the move to PROCESSING and the move to PAUSED or WAITING_FOR_NETWORK is refused, the task goes back to QUEUED, so it is never left PROCESSING with no run.
4. If the network becomes allowed: move WAITING_FOR_NETWORK tasks to QUEUED (SRS-DL-06, 08).
5. When a runner returns: Completed → `repo.complete`, notification, `PendingInstall.onQueueIdle` if the queue is now idle. Failed → `repo.transition(FAILED, error)`, notification.
6. Return `Empty` when nothing is running or Queued and nothing waits. Return `WaitingForNetwork(unmetered = wifiOnly)` when only waiting tasks remain; the worker then calls `QueueStarter.runWhenNetwork`.
7. If the coroutine is cancelled (worker stopped by the system, including the Android 15 `dataSync` time limit): stop the processes, move DOWNLOADING and PROCESSING tasks to QUEUED, show the time-limit notification if the stop reason is the timeout, and rethrow (SRS-DL-13). S-06 measured this on Android 15: the timeout arrives as `stopReason == WorkInfo.STOP_REASON_FOREGROUND_SERVICE_TIMEOUT` (−128); WorkManager does **not** reschedule the work, and any later `setForeground` throws `ForegroundServiceStartNotAllowedException` (catch it and treat it as the same stop). The queue restarts from `MainActivity.onResume` (7.2). The timer only runs while Straw is in the background.

### 8.4 Task state transitions (`TaskStateMachine.allowed`)

| From | Allowed to |
| --- | --- |
| QUEUED | DOWNLOADING, PAUSED, CANCELLED |
| DOWNLOADING | PROCESSING, COMPLETED, PAUSED, WAITING_FOR_NETWORK, FAILED, CANCELLED, QUEUED (system stop or restart) |
| PROCESSING | COMPLETED, FAILED, CANCELLED, QUEUED (system stop or restart) |
| PAUSED | QUEUED, CANCELLED |
| WAITING_FOR_NETWORK | QUEUED, CANCELLED |
| FAILED | QUEUED (retry), CANCELLED (remove) |
| COMPLETED | — |
| CANCELLED | — |

Any other move is refused and logged (SRS-DL-03).

### 8.5 yt-dlp arguments (`YtDlpArgs`)

Every call also gets `--no-warnings --newline --no-mtime --socket-timeout 20`, the `JsChallengeBridge.ytDlpArgs()` and the URL or JSON as a separate list element, never through a shell (SRS-NFR-10). The cache folder `<cacheDir>/ytdlp` is set with `request.addOption("--cache-dir", …)`: youtubedl-android adds `--no-cache-dir` to every call unless `--cache-dir` is an option (not a raw command), and the cache holds the parsed YouTube player (D-10).

| Builder | Arguments |
| --- | --- |
| `info(url)` | `-J --no-playlist --flat-playlist --playlist-end 50 <url>` |
| `entries(url, o, l)` | `-J --flat-playlist --playlist-items <o+1>-<o+l> <url>` |
| `part(json, p, dir, aria2c)` | `--load-info-json <json> -f <p.formatId> -o <dir>/<v|a|s>.%(ext)s --continue --part -N 4 --fixup never --progress-template "download:[straw] %(progress.downloaded_bytes)s/%(progress.total_bytes)s/%(progress.total_bytes_estimate)s/%(progress.speed)s/%(progress.eta)s"` plus, when `aria2c`, `--downloader aria2c --downloader-args "aria2c:-x 4 -s 4 -k 1M"` |
| `extras(json, dir, langs)` | `--load-info-json <json> --skip-download -o <dir>/extra.%(ext)s --write-thumbnail` plus, with subtitles, `--write-subs --write-auto-subs --sub-langs <langs> --sub-format srt/vtt/best`. No `--convert-*` options: they need FFmpeg; `ThumbnailSaver` and `SubtitleConverter` do the conversion. |

`--fixup never`: without it yt-dlp tries its own FFmpeg pass on parts (`a.temp.m4a`, seen in S-01); Straw's media step handles the container. youtubedl-android still passes `--ffmpeg-location` to the missing `libffmpeg.so`, so yt-dlp prints "ffmpeg-location … does not exist" and "ffmpeg not found" warnings; they are harmless because Straw always passes explicit format ids, and `ErrorMapper` ignores them. Format selection skips audio formats whose id contains `drc` and audio with more than 2 channels.

A single video URL's info call returns the full formats. For a list, `--flat-playlist` returns the entries without formats; each entry is resolved again when its task starts.

### 8.6 Error mapping (`ErrorMapper.fromEngine`)

Checked top to bottom on the engine's stderr (case-insensitive); the first match wins.

| Order | Pattern (contains) | Code |
| --- | --- | --- |
| 1 | `drm` | E03 |
| 2 | `this live event will begin`, `is live`, `premieres in` | E11 |
| 3 | `sign in to confirm your age`, `age-restricted`, `inappropriate for some users` | E08 |
| 4 | `private video`, `login required`, `sign in to view`, `members-only`, `requires authentication`, `this content isn't available` with `login` | E02 |
| 5 | `not available in your country`, `made this video available in your country`, `geo restricted`, `geo-restricted`, `blocked it in your country` | E04 |
| 6 | `http error 429`, `too many requests`, `confirm you're not a bot` | E09 |
| 7 | `no space left on device`, `errno 28` | E06 |
| 8 | `unable to download webpage` with `getaddrinfo` / `name or service not known` / `network is unreachable`, `no address associated with hostname`, `[errno 7]`, `connection reset`, `timed out`; a dropped connection: `<n> bytes read`, `downloaded <n> bytes, expected <m> bytes`, `connection aborted`, `remote end closed connection`, `content too short`, `record layer failure`, `eof occurred in violation of protocol`, `unexpected_eof_while_reading` | E05 |
| 9 | `video unavailable`, `has been removed`, `does not exist`, `http error 404`, `http error 410` | E07 |
| 10 | `unsupported url`, `no video formats found`, `no media found` | E01 |
| 11 | anything else | E99 |

An exception from the media step (MediaMuxer, MediaCodec, libopus, LAME, `WebmAudioReader`) is E10. `fromThrowable`: `UnknownHostException`, `SocketTimeoutException`, `ConnectException` → E05; `ErrnoException(ENOSPC)` or an IOException containing "ENOSPC" → E06; anything else → E99. The patterns are a starting set; tests hold real stderr samples for each code and grow as new messages are seen.

### 8.7 Media step (`Processor.process`)

All outputs go to `workDir/out.<ext>.part` through a `RandomAccessFile` descriptor and are renamed to `out.<ext>` when complete (`conv.m4a` for the AAC audio of `Merge(MP4, true)`, kept until the merge succeeds), because MediaMuxer seeks back to finish the file and writes many small blocks: straight into a MediaStore item an audio-only remux took 33 s, into a private file 3.6 s (S-09). No title, artist or source URL is written into the file.

| Processing | Steps |
| --- | --- |
| `None` | Return the single part. |
| `Rewrap` | The one part is SINGLE or AUDIO. MediaExtractor reads MPEG-TS, the muxer writes MP4. For kind VIDEO `Remuxer.mux([s video, s audio?], out.mp4, MPEG_4)`: a missing picture is E10. For kind AUDIO only the sound is copied. |
| `Merge(MP4, false)` | `Remuxer.mux([v video, a audio], out.mp4, MPEG_4)`. |
| `Rewrap` or `Merge(MP4, _)` when `Remuxer.trackMime` says the sound is not AAC | `AudioTranscoder.toAac(a, conv.m4a, 128)`, then as above with `conv.m4a`. Stage CONVERTING, then MERGING. |
| `Merge(WEBM, _)` | `Remuxer.mux([v video, a audio], out.webm, WEBM)`; audio is Opus or Vorbis (8.1). |
| `ConvertAudio(MP3_192)` | `AudioTranscoder.toMp3(a, out.mp3, 192)`; quality 3. |
| `ConvertAudio(AAC_128)` | `AudioTranscoder.toAac(a, out.m4a, 128)`. |

**Pieces of a stream.** yt-dlp puts the MPEG-TS pieces of an HLS stream one after the other, and many sites number the packets of each piece from the start again. MediaExtractor takes the jump for lost data and drops the block it holds: the last picture and up to 0.7 s of sound of every piece (a 187 s video lost 17 s of sound). `Processor` therefore first runs `TsJoins.close` on every part. When the phone has no room for the copy, the step fails with E06. It changes only the packet numbers, only where a new block begins, so real data loss is still noticed. It also ends every stream with an empty padding block, because MediaExtractor hands over a block only when the next one begins. The very last picture of a file is still lost. The new numbers go into a copy, `joins-<part>.tmp`, which takes the place of the part when it is complete; a stopped or killed run changes nothing and starts again. A packet sent twice is not a new piece. A lost last packet of a block looks like a new piece: the block is kept with a small fault instead of being dropped.

**Streamed AAC.** MediaExtractor returns a whole MPEG-TS block (16 to 24 AAC frames with ADTS headers) as one sample. `Remuxer` writes each frame as its own sample without the header, as MP4 requires. Sound that would play more than 30 ms before the end of what is written is left out, at a join between two clips and at the start, where Android gives all sound from before the first picture the time 0; moved to a later time it would stay behind the picture. `earlySound` finds out when such sound really begins, so only what is from before the picture is lost.

**Joined clips.** Some streams put an intro or advert in front, and the clock starts again at the join. MediaMuxer refuses times that go back, so `Remuxer` treats a jump back as a join: more than 1 s always (reordered frames differ by less), and in MPEG-TS more than 100 ms for sound and key frames, but not always, as below. It continues from where the output is.

- *Picture and sound from one file* (`SharedClock`): a small step back counts only when both make it within 1 s of each other. A short advert is therefore noticed too, and sound from before the first picture is not mistaken for one. Both use the same shift for the same join, which keeps them together. The first track at a join waits, for at most 10 s of output, until the other has reached it too, so the next clip begins after both the picture and the sound of the one before.
- *A file for each track, or one track* (`OwnClocks`): each track runs on from its own end. A small step back counts only when it goes to the beginning of the clip (within 0.5 s); elsewhere it is an overlap of two pieces, and what is there twice is left out, unless both tracks step back together. When both tracks start again within 1 s of each other it is one join with one shift. Known limit: several clips of less than a second whose picture and sound are cut at different places can be matched wrongly.

Progress comes from the presentation time of the samples written against the duration. Cancel and system stops set the `cancelled` flag; the step stops between samples and deletes `out.<ext>.part`, keeping the parts. Pause is not offered while processing (PRD task states). Measured on the test phone (Android 15) with real downloads: 720p H.264 + AAC → MP4 (171 MB), 1440p VP9 + Opus → WebM (532 MB), Opus → MP3 192 kbps; all read back with both tracks and full duration. Container support measured in S-09 (Android 15): MP4 takes H.264, AV1 and AAC, but not VP9 or Opus; WebM takes VP9 and Opus, but not AV1.

### 8.8 Output target choice (`OutputTargetFactory.create`)

| Condition | Target |
| --- | --- |
| Custom folder set and permission valid | `SafDocument` |
| Custom folder set, permission lost | Default folder (rows below) and the user is told (SRS-STO-03) |
| API 29+ | `MediaStoreItem` (pending until the copy is done) |
| API 26–28 | `LegacyFile` in the public folder, then media scanner |

Name: `FileNamer.unique(FileNamer.sanitize(title, id), ext) { nameExists(it) }`.

### 8.9 File name rules (`FileNamer.sanitize`)

1. `title` null or blank → `fallbackId`, which comes from the site too and goes through steps 2–5.
2. Remove control characters (U+0000–U+001F, U+007F) and `\ / : * ? " < > |`.
3. Collapse runs of whitespace into one space.
4. Trim spaces and dots at both ends.
5. Cut to 120 characters and 200 bytes without splitting a surrogate pair, because storage takes 255 bytes for the whole name.
6. Empty after this → `fallbackId`, cleaned the same way. `baseName` uses `download` when nothing is left.

Before Android 10 `FileNamer.inside(dir, name)` makes the path and refuses a name that is not a single part of it.

### 8.10 Space check (`SpaceChecker.check`)

`required = estimatedBytes × plan.spaceMultiplier + (plan.downloadBytes − estimatedBytes, if more) − bytes already in the work dir` (the middle part counts a whole video downloaded for its sound; a resumed download has written them; 2.1: the parts, then the processed file or the copy, never three at once, because `Processor` deletes the parts before the copy). Checked against `StatFs(workDir).availableBytes` and, if the target is on another volume (SAF on an SD card), against that volume for `estimatedBytes × 1.1`. `PartDownloader.dropOtherFormats` runs first, so files the plan cannot use do not count as written. If `out.<ext>` is finished, only its copy needs room (its size × 1.1). With an unknown estimate the check passes and an ENOSPC during the download is mapped to E06.

### 8.11 Update checks

- App (Dart, `AppUpdateService.check`): skip unless forced or (auto-check on, `now − lastCheckedAt ≥ 24 h`). `latestRelease()`; null or draft or prerelease → none. `SemVer.tryParse(tagName)` null → none. Not greater than installed → none. Pick the asset (6.6). On 403/429, pause REST calls until the GitHub reset time (one hour by default). During backoff, use the official latest-release HEAD redirect, require a canonical project version tag and select a matching ABI or universal APK listed in SHA256SUMS.txt. Manual checks can use this fallback immediately.
- Banner: show if an offer exists and not (`dismissedVersion == version` and `now − dismissedAt < 3 days`).
- Engine (Kotlin, `EngineManager.check`): skip unless forced or (auto-check on, 7 days passed, network unmetered). Compare yt-dlp versions (`YYYY.MM.DD[.N]`) by numeric parts.

### 8.12 Other files (`FileDownloader.download`)

1. `TaskRunner.saveFile` skips the engine: one part, no processing, MIME type from the ending, then the usual copy into the target.
2. Redirects are followed by hand, at most 10. Each address must be public https (`BrowserSource.page`), and its cookies are read for that address only, so no site gets another's. A private tab's file goes without cookies. The Referer is the whole page address for the same origin and only the origin for others.
3. `file.part` continues with `Range` and `If-Range`. `file.version` (`Mark`) holds the strong ETag or Last-Modified, the size and the final address. The rest is used only when it is the whole rest of a file with that size and version from that address; otherwise the download starts again. With an ETag the query may differ, because many sites sign each link anew; then the answer must repeat that ETag. Another address gets neither header.
4. 401 is E02, 404 and 410 are E07, 429 is E09, 408 and 5xx and lost connections are E05 (retried), other refusals are E99. An HTML answer where no page was expected is E12. Too few bytes are E05. An answer that is packed with gzip only for the way is unpacked and cannot be resumed.
5. Room for the rest and for the copy is checked as soon as the size is known (E06). Pausing closes the connection, so a waiting read ends at once.
6. A finished file is renamed to `file.done` and is never asked for again, because a link may work only once. When saving it failed, it stays with that task for Retry, and the same address added again becomes a task of its own; only a part is continued by a new request (`FileTask.continues`). Before Android 10 `LegacyFile` notes the final name beside it (`file.done.saved`), so a run after a crash finds the file it had already saved, if its content is still the same. The work dir goes after the queue has stored the task (`TaskScheduler.onCompleted`).

Android's own DownloadManager is not used: it sends the cookies it was given to every address of a redirect.

## 9. Sequences

### 9.1 Share to queued

```mermaid
sequenceDiagram
    actor U as User
    participant SA as ShareActivity
    participant SC as ShareController (Dart)
    participant API as StrawApiImpl
    participant IF as InfoFetcher
    participant TR as TaskRepository
    participant QS as QueueStarter
    U->>SA: Share → Straw (EXTRA_TEXT)
    SA->>SC: shareMain() → takeSharedText()
    SC->>SC: firstHttpUrl, normalise
    SC->>API: findActiveTask(normalised)
    API-->>SC: null
    SC->>API: getInfo(url)
    API->>IF: fetch(url) (yt-dlp -J)
    IF-->>API: YtInfo + token
    API-->>SC: MediaInfo (options from FormatResolver)
    U->>SC: picks 720p, taps Download
    SC->>API: enqueue([EnqueueRequest])
    API->>TR: insert → QUEUED
    API->>QS: ensureRunning
    API-->>SC: [taskId]
    SC->>API: closeShareSheet()
```

### 9.2 Download to library

```mermaid
sequenceDiagram
    participant W as DownloadWorker
    participant S as TaskScheduler
    participant R as TaskRunner
    participant P as PartDownloader
    participant X as Processor (media/)
    participant T as OutputTarget
    participant B as TaskEventBus
    participant D as Dart TaskRepository/LibraryRepository
    W->>S: runUntilIdle()
    S->>R: run()
    R->>P: download(plan) (video ∥ audio)
    P-->>B: progress (≤ 2/s)
    B-->>D: taskEvents
    R->>X: process(plan, parts, workDir) → out file
    R->>T: create (pending)
    R->>T: commit(out file)
    R-->>S: Completed
    S-->>B: status COMPLETED
    B-->>D: completed event
    D->>D: takeCompletedTasks → insert saved_files → ackImported
```

### 9.3 App update

```mermaid
sequenceDiagram
    participant H as Home (Dart)
    participant AU as AppUpdateService
    participant GH as GitHub API
    participant API as StrawApiImpl
    participant AI as ApkInstaller
    H->>AU: check(force: false)
    AU->>GH: GET releases/latest
    GH-->>AU: tag v1.3.0, assets
    AU->>GH: GET SHA256SUMS.txt
    AU-->>H: AppUpdateOffer → banner
    H->>AU: Update
    AU->>API: downloadUpdateApk(url, sha256, '1.3.0')
    API-->>AU: path (verified)
    AU->>API: canInstallPackages()
    AU->>API: installApk(path, waitForIdle: true)
    API->>AI: install
    AI-->>API: STARTED or SCHEDULED_WHEN_IDLE
```

## 10. Android configuration

**AndroidManifest.xml (essentials)**

- Permissions exactly as SRS 3.5.
- `<application android:name=".StrawApplication" android:networkSecurityConfig="@xml/network_security_config" android:dataExtractionRules="@xml/data_extraction_rules" android:fullBackupContent="@xml/backup_rules" android:extractNativeLibs="true">`. `extractNativeLibs` is required by youtubedl-android to run its binaries.
- `MainActivity`: `launchMode="singleTask"`, launcher intent filter, and `ACTION_VIEW` for `https` links, which open in the browser.
- `ShareActivity`: `theme="@style/Theme.Straw.Translucent"`, `taskAffinity=""`, `excludeFromRecents="true"`, `launchMode="singleTask"`, intent filter `ACTION_SEND` + `text/plain` (SRS-SW-01). It spawns its engine with `DartEntrypoint(bundlePath, "package:straw/share_main.dart", "shareMain")` (a name alone is only looked up in `main.dart`) and `setAutomaticallyRegisterPlugins(false)`, registering only Drift/sqlite, path_provider and Pigeon, so `libmpv` and audio_service are not loaded (S-05). Its window background draws a native sheet placeholder so a cold open (3–4 s on a budget phone) shows something at once.
- `<service android:name="androidx.work.impl.foreground.SystemForegroundService" android:foregroundServiceType="dataSync" tools:node="merge" />`.
- `InstallResultReceiver` (not exported).
- Debug builds only (`src/debug`): exported `DebugEnqueueReceiver`, which queues a task from adb (`am broadcast -n io.github.shajed99.straw/.debug.DebugEnqueueReceiver --es url <url> [--ei height 720] [--es audio mp3|m4a] [--es subs en,fr]`) to test the native engine without Flutter; `--es token <t>` passes an info cache token as the share sheet would. With `--es info <url> [--el timeout <ms>]` it logs the fetched info, options and plans (tag `Straw`); `--el pause|cancel|resume <id>` acts on a task; `--es ytdlp 'arg|arg'` runs yt-dlp with those arguments and logs its output (tag `StrawYtDlp`); `--ez check true` runs `EngineManager.check(force = true)` and `--ez update true` runs `EngineManager.update()`, logging the engine state. Android blocks it while the app is force-stopped; open the app once first.
- `FileProvider` is not needed: shared files are MediaStore or SAF URIs; on API 26–28 the file is shared through its MediaStore URI after scanning.

**network_security_config.xml:** `cleartextTrafficPermitted="false"` for the base config (SRS-COM-01). Video sites served over plain HTTP are fetched by yt-dlp's Python stack, which this setting does not govern (SRS-COM-02).

**Backup:** database files, `files/tasks/`, `cacheDir` and SharedPreferences `straw_native` are excluded (SRS-DATA-02).

**Gradle:** `minSdk 26`, `targetSdk` latest stable, ABI splits `arm64-v8a`, `armeabi-v7a`, `x86_64`, R8 with keep rules for youtubedl-android and Pigeon classes. `packaging.jniLibs.useLegacyPackaging = true` (the Gradle form of `extractNativeLibs`) and `keepDebugSymbols += "**/*.zip.so"`: youtubedl-android ships zip archives named `lib*.zip.so`, which `llvm-strip` cannot read. `externalNativeBuild.cmake` builds `src/main/cpp/CMakeLists.txt` (CMake 3.22.1, the NDK Flutter pins) with `-O2`, `--gc-sections` and 16 KB page alignment. Only the `library` and `aria2c` youtubedl-android modules are included.

## 11. Build and release

- Version name from `pubspec.yaml` (`1.2.3`). Base code `MAJOR×10000 + MINOR×100 + PATCH`. Per-ABI `versionCode = base × 10 + abiDigit` with armeabi-v7a = 1, arm64-v8a = 2, x86_64 = 3 (SRS-REL-04). Flutter's own split numbering is overridden in `build.gradle.kts`.
- `ci.yml`: `flutter pub get`, `dart run build_runner build`, `flutter analyze`, `flutter test`, `./gradlew testDebugUnitTest`.
- `tool/build_release.ps1` builds a release on the maintainer's PC: it asks for the passwords, builds the APK of each ABI and the universal one, refuses a certificate other than that of the earlier releases, and writes `SHA256SUMS.txt`. It publishes nothing. The notes are in `docs/release-notes/<version>.md`; the app shows them as plain text.
- `release.yml` runs by manual dispatch against a version tag: check the tag equals the pubspec version, run CI steps, `flutter build apk --release --split-per-abi --dart-define=STRAW_REPO=SHAJED99/straw`, rename to `straw-<version>-<abi>.apk`, write `SHA256SUMS.txt`, create a GitHub draft that the maintainer publishes (SRS-REL-01…05). The keystore comes from GitHub Actions secrets (SRS-NFR-09).

## 12. Security notes

- Shared text is untrusted: only the URL from `UrlExtractor` is used, passed as one argument (SRS-NFR-10).
- Update APKs: HTTPS, SHA-256 against `SHA256SUMS.txt`, then Android's signature check (SRS-UPD-07, 09).
- Engine updates: HTTPS and `SHA2-256SUMS` (SRS-ENG-04).
- `HttpsClient` refuses http and redirects to hosts outside GitHub (SRS-COM-03).
- `JsChallengeBridge` listens only on 127.0.0.1, needs a fresh random token per process, accepts only POST bodies to evaluate in an isolated V8 sandbox with no network or file access, and is not a network destination in the sense of SRS-COM.
- Logs hold no full URLs of other tasks (SRS-ERR-03).

## 13. Testing

| Test | Kind | Verifies |
| --- | --- | --- |
| `url_extractor_test.dart` | Dart unit | SRS-INP-02, NFR-10: mixed text, trailing punctuation, brackets, no URL, non-http schemes |
| `url_normaliser_test.dart` | Dart unit | SRS-INP-06 |
| `semver_test.dart` | Dart unit | SRS-UPD-03 |
| `sha256_sums_test.dart` | Dart unit | SRS-UPD-07 |
| `error_log_test.dart` | Dart unit | SRS-ERR-03: fields, host only, 20 KB cap |
| `report_test.dart` | Dart unit | SRS-ERR-04, SRS-ABT-03: host only, empty answers, idea title and text |
| `app_update_service_test.dart` | Dart unit (fake GithubClient, clock) | SRS-UPD-01…05, 11 |
| `share_controller_test.dart` | Dart unit (controller built with fakes, rule G-07) | SRS-INP-07, 08, INF-03…09, FMT-05, 06 |
| `home_controller_test.dart`, `library_controller_test.dart` | Dart unit (rule G-07) | SRS-INP-05, LIB-03, 04 |
| `notice_middleware_test.dart` | Dart unit | SRS-ONB-01 |
| `library_repository_test.dart` | Dart unit (in-memory Drift) | SRS-LIB-01…04, import hand-over |
| `migration_test.dart` | Dart unit | SRS-DATA-01 |
| `FormatResolverTest.kt` | Kotlin unit, JSON fixtures | SRS-FMT-01…09, DL-20 |
| `YtDlpArgsTest.kt` | Kotlin unit | 8.5 |
| `WebmAudioReaderTest.kt`, `SubtitleConverterTest.kt` | Kotlin unit; the WebM is built in the test | D-11 |
| `TsJoinsTest.kt` | Kotlin unit; the packets are built in the test | 8.7 pieces of a stream, streamed AAC |
| `ProcessorTest.kt` | Android instrumented; the source is a WAV written by the test, so no fixtures | 8.7 audio rows: ConvertAudio to MP3 and AAC, audio-only Rewrap, streamed AAC to M4A, unnamed Opus, joined clips, exact picture and sound counts across joined pieces, a video without a picture (E10), reuse of `out.<ext>`, cancel within 2 s with the part kept, a broken part is E10. Video merges are checked with real downloads (PROGRESS.md). |
| `EngineUpdaterTest.kt` | Kotlin unit, temp folder, fake `HttpsClient` | SRS-ENG-04: install, checksum mismatch, engine that does not run, wrong version; release and checksum parsing; version order; SRS-COM-03 host rules |
| `EngineManagerTest.kt` | Kotlin unit, in-memory SharedPreferences | SRS-ENG-02, 03, 05: due rule, forced check, update waits for an idle queue, failure keeps the version, `syncBundled` |
| `EngineGateTest.kt` | Kotlin unit | SRS-ENG-05: swap waits for running processes, new ones wait for the swap |
| `JsChallengeBridgeTest.kt` | Android instrumented | D-10: evaluates with the token only, fresh isolate per script, 4 MB script, 200 idle connections, plugin copied |
| `ProgressParserTest.kt` | Kotlin unit | progress lines, NA values, summed progress (8.2) |
| `SpaceCheckerTest.kt` | Kotlin unit | 8.10 |
| `PartDownloaderFilesTest.kt` | Kotlin unit, temp folder | finished, partial and extra files in the work dir |
| `ErrorMapperTest.kt` | Kotlin unit, stderr samples | SRS-ERR-01 |
| `FileNamerTest.kt` | Kotlin unit | SRS-STO-04 |
| `TaskStateMachineTest.kt` | Kotlin unit | SRS-DL-03 |
| `RetryPolicyTest.kt` | Kotlin unit | SRS-DL-07 |
| `TaskRepositoryTest.kt` | Android instrumented (Room in memory) | SRS-DL-09 recovery |
| Launch test set run | Manual, release checklist | SRS-NFR-07 |
| Device matrix | Manual | SRS-NFR-12 |

JSON fixtures (`android/app/src/test/resources/info/*.json`) are real yt-dlp outputs saved during spikes, with personal data removed.

## 14. Spikes

Run on 2026-12-24 on the spike branch with a Xiaomi 23073RPBFG (Android 15, Snapdragon 680, arm64), Wi-Fi, profile builds, youtubedl-android 0.18.1, yt-dlp 2026.12.12. Test video: "Big Buck Bunny" (Blender Foundation, CC BY 3.0). The harness is `tool/spike.sh` and the debug-only `spike/` package on branch `spike/engine`.

| ID | Question | Result | What changed |
| --- | --- | --- | --- |
| S-01 | Two yt-dlp processes at once with `--load-info-json`, own process ids, resume after destroy? | **Pass.** Video and audio parts started within 2 ms of each other; the video process destroyed at 9.9 MB left `v.mp4.part`; the next run logged "Resuming download at byte 10424411" and finished. | Use a unique process id per call (ids are global to youtubedl-android); `--fixup never`; skip `drc` audio (8.5). |
| S-02 | (Superseded by D-11.) Run the bundled FFmpeg directly with `libmp3lame`, `aac`, `mov_text`, MP4 cover art? | **Pass.** All five commands in 8.7 exit 0 and play; MP4 cover art works with `-map 2 -c:v copy -disposition:v:1 attached_pic`. Encoders present: libmp3lame, aac, mov_text, mjpeg, libopus. | Paths and timings in 7.5. |
| S-03 | Replace yt-dlp with a checksum-verified download? | **Pass.** 2025.11.12 → 2026.12.12 after SHA-256 check; a broken engine file is detected by `--version` and the backup restored. | 7.8: own updater with backup; `syncBundled()` because the library never replaces an existing engine file. |
| S-04 | (Superseded by D-11.) Can FFmpeg write to the path of Straw's own pending MediaStore item (API 30+)? | **Pass after a fix.** Writing straight to the `.pending-…` path fails (file not created yet, EEXIST, then access lost). After `openFileDescriptor(uri, "rw")` FFmpeg wrote 100.5 MB in 1.9 s and the file played after `IS_PENDING = 0`. | 7.6. |
| S-05 | Share engine from `FlutterEngineGroup` in under 1 s; two engines on Drift WAL? | **Partial.** Warm (process alive): spawn 12 ms, first frame ~160 ms, 0.5–0.7 s in total, **pass**. Cold: first frame ~1.1 s after `onCreate` plus ~1.2 s process start, 3.1–4.4 s in total, **fail** on this budget phone. Drift: 2 × 300 concurrent transactions, 0 errors, with separate connections and with `shareAcrossIsolates`. | D-03 notes, section 10 (library-qualified entry point, manual plugin registration, native placeholder). Keep separate connections with WAL and `busy_timeout`. Measure cold open again on the reference phone with a release build. |
| S-06 | Worker survives swipe-away on Xiaomi; Android 15 time limit? | **Pass** (Xiaomi, while charging). A 6-minute foreground worker finished after Straw's cards were swiped away from recents. With the limit set to 60 s (`device_config … data_sync_fgs_timeout_duration`), the worker stopped 60 s after Straw went to the background with stop reason −128, no crash, no reschedule. | 8.3 step 7, 7.2. Still to do: Samsung phone, and Xiaomi on battery with battery saver. |
| S-07 | Per-ABI release APK under 60 MB? | **Fail.** arm64-v8a 66.6 MB, armeabi-v7a 59.0 MB, x86_64 70.4 MB. arm64 contents: FFmpeg bundle 33.8 MB, Python 13.4, libmpv (media_kit) 5.3, Flutter 5.1, aria2c 4.9, app code 1.3, SQLite 0.8. | Solved by D-11 (no FFmpeg): **pass** at 32.8 MB arm64-v8a, 30.1 MB armeabi-v7a, 33.8 MB x86_64 (release, aria2c and media_kit kept). `libstrawmedia.so` is 0.36 MB. |
| S-08 | (Added) Why do YouTube info calls take 45 s, and can it be fixed? | **Fixed.** yt-dlp spends ~34 s solving YouTube's JS challenge in QuickJS. Other player clients need the challenge too or give 360p only, and `--cache-dir` alone does not help (yt-dlp turns off its player cache). V8 through `androidx.javascriptengine`: 3.0 s, 0.44 s with the parsed-player cache; info call 10.9–12.6 s with 61 formats up to 2160p. | D-10, `JsChallengeBridge` (7.8), 8.5. |
| S-09 | (Added) Can Android's own media APIs plus LAME replace FFmpeg? | **Pass.** yt-dlp downloads all parts with no FFmpeg or aria2c in the APK (warnings only). MediaMuxer, writing to a private file and then copying: 1080p H.264 + AAC 279 MB in 13–15 s, VP9 + Opus → WebM 88 MB in 23 s, AV1 + AAC → MP4 76 MB in 9.5 s; VP9 or Opus in MP4 and AV1 in WebM are refused. Writing straight into the MediaStore item is ten times slower (audio remux 33 s against 3.6 s). Audio, 10.5-minute track: Android's decoders take 41 s (Opus) and 27 s (AAC) because they run in another process, and its WebM reader alone takes 10.4 s; with `WebmAudioReader` (0.35 s) and libopus, Opus decoding takes 3.9 s. Opus → MP3 192 kbps 26.7 s (FFmpeg 24 s), AAC → MP3 43.9 s, Opus → AAC 128 kbps 43.7 s. All outputs read back with full duration. | D-11, D-05, 7.5, 7.6, 8.1, 8.2, 8.7, 8.8. Phase 3 follow-up: Android 15 accepts an `.srt` beside the video in `Movies/Straw` (the `Download/Straw` fallback stays for other versions), and its muxer takes AV1 in MP4 (`MuxerSupport` probe). Still to verify: HLS rewrap, the probe and `.srt` on Android 8–13. |

Other findings: the Wi-Fi used had flaky DNS (`[Errno 7] No address associated with hostname`, now in the E05 patterns), and YouTube sometimes answers "Sign in to confirm you're not a bot" (E09) even to a fresh engine.

## 15. Change log

| Version | Date | Change |
| --- | --- | --- |
| 0.1 | 2026-12-24 | First version. |
| 0.2 | 2026-12-24 | Flutter layer moved from Riverpod and go_router to GetX (D-09, 6.7–6.10); `showToast` added to the contract; clipboard detection off by default; English only; repository SHAJED99/straw. |
| 0.3 | 2026-12-24 | Spike results (section 14). D-10: YouTube JS challenges in V8 (`JsChallengeBridge`, `strawv8` plugin, `androidx.javascriptengine`). yt-dlp gets `--cache-dir` (as an option) and `--fixup never` for parts. MediaStore item opened before FFmpeg writes. Own engine updater with backup and `syncBundled()`. Android 15 time-limit details and restart from `MainActivity.onResume`. Share engine entry point and plugin registration. Packaging flags. S-07 (APK size) open. |
| 0.4 | 2026-12-24 | D-11: no FFmpeg. Media step with MediaMuxer, MediaCodec, libopus, LAME and `WebmAudioReader` (`media/` package, `libstrawmedia.so`); outputs built in the work dir and copied in (`OutputTarget.commit`); D-05: VP9 saved as WebM; no embedded subtitles or cover art; thumbnails and subtitles converted in Kotlin; space multiplier 2.1 for every task; `FfmpegRunner`, `FfmpegCommands` and `MediaStoreDirect` removed. S-07 passes, S-09 added. |
| 0.5 | 2026-12-24 | 7.4 as built: `TaskRepository` lock, `setAttempt`, `liveProgress`, error and retry rules in `transition`; `ProgressThrottle` spec; `TaskStateMachine.terminal` and `running`; `NetworkMonitor` capability rules; `TaskEventBus` never suspends. |
| 0.6 | 2026-12-24 | 7.4 worker as built: `TaskRun`/`TaskOutcome` and `TaskNotifier` interfaces; `TaskScheduler` takes config and network flows, has `offer()`, no `StoppedBySystem`; `DownloadWorker` runs as a plain job when the foreground service is refused (measured on Android 15); `QueueStarter` skips while a loop is accepting; `ServiceLocator.recovered`. `TaskRunner` implements `TaskRun`. Debug enqueue receiver (section 10). |
| 0.7 | 2026-12-24 | Pipeline first part as built: `YtDlpRunner` (process killed on timeout or cancel); `InfoFetcher` takes the runner, task info timeout 90 s; `FormatResolver` takes `av1InMp4`; 8.1: audio language preference, no surround or DRC audio, progressive fallback, M4A HLS rewrap, MP3 from a progressive file, direct-link labels, YouTube `-orig` caption rule; 8.6: YouTube's "uploader has not made this video available in your country" is E04. YouTube info measured at 11–23 s without the V8 solver on the reference phone. |
| 0.8 | 2026-12-24 | Pipeline download half as built: `ProgressParser` + `sumProgress`, `SpaceChecker` (bytes already in the work dir count), `PartDownloader` on `YtDlpRunner` (no `stop`), `Processor` (None only so far), `TaskRunner` constructor, `setPlan` with duration, `clearOutput`. Storage: `OutputTarget.location`, `OutputTargetFactory.create` without taskId and with `discard`, `WorkDirs`, `MediaStoreGateway.displayName`. `TaskScheduler` gets an `onCancelled` hook. 8.2 rules for leftovers, retries, progress and cancel. Measured: the bundled yt-dlp (2025.11.12) gets HTTP 403 on YouTube media; 2026.12.12 works but its info call takes 48 s in the foreground and over 90 s in the background with QuickJS, so YouTube needs `EngineUpdater` and `JsChallengeBridge` (D-10) before release. |
| 0.9 | 2026-12-24 | Media step as built: `libstrawmedia.so` and the `media/` classes from S-09, with a `cancelled` flag in `Remuxer` and `AudioTranscoder`, optional `Remuxer.Input`, and a fix for `toAac` hanging when an earlier drain took the end-of-stream buffer; `MuxerSupport` is a class cached per Android build; `SubtitleConverter`; `Processor` with `onStage`, `.part` outputs and `finishedOutput`; `TaskRepository.stepProgress` and `isProcessing`; `TaskScheduler` refuses pause and network stops during PROCESSING (PRD has no Processing → Paused); `OutputTargetFactory.createSubtitle`. Android 15 accepts `.srt` files in Movies/Straw. |
| 0.10 | 2026-12-25 | Engine update and V8 solver as built: `EngineManager` (prefs keys, `installedVersion`, `states`, `autoCheck` property), `EngineGate` (new), `EngineUpdater` installs a `Release` and gets `runVersion`, `JsChallengeBridge.installPlugin`, `HttpsClient.getText` (was `getJson`) and `allowed`. `YtDlpRunner` takes `gate` and a suspend `prepare` instead of `extraArgs`. `BuildConfig.BUNDLED_YTDLP` = 2025.11.12. Manifest sets `usesCleartextTraffic="false"` (SRS-COM-01). |
| 0.11 | 2026-12-25 | S-08 on Xiaomi 21121119SG (Android 13), yt-dlp 2026.12.12. YouTube info took 18.607 s foreground and 28.074 s background, of which V8 used 4.046 s and 1.032 s respectively. These are two individual samples with different scripts. The background run is close to the 30 s timeout. Rejected loopback POST requests now half-close the response and drain the incoming body for up to 250 ms to prevent a TCP reset. |
| 0.12 | 2026-12-25 | Added recovery cleanup, bridge and share engine, task progress notifications and a first Flutter interface. The main engine uses MaterialApp with GetX bindings and a DownloadController. |
| 0.13 | 2026-12-26 | `EngineManager.updateBundled` with `ServiceLocator.prepareEngine` and `TaskScheduler.beforeStart` (SRS-ENG-07). `enqueue` restarts Failed tasks (`requeueFailed`, SRS-INP-09) and reports duplicates with the code `ALREADY_QUEUED`, shown as a notice. `InfoCache.clear` runs after an engine install. |
| 0.14 | 2026-12-29 | Audit fixes. `QueueStarter` uses separate names for downloads and network waits (`NetworkWaiter`). `transition` takes `from`. Cancelled rows are removed. `PartDownloader` drops partial files of another format. `BrowserSource.page` returns `WebAddress`, a lenient address parser that accepts what browsers accept and still refuses user info, local hosts and non-HTTPS; `BrowserSource.secure` turns http links into https. `importFiles` replaces a record whose file address was reused. MP3 conversion accepts a combined file. |
| 0.15 | 2026-12-29 | Format picker checked against 71 real sites (8.1): quality is the shorter side, videos without a size get one `Original` option, sound without a codec name is used, plain files come before HLS, silent clips are labelled, M4A and MP3 can come from combined files. New: `VideoOption.silent`, `MediaInfo.videoUnavailable`, `YtFormat.width` and `formatNote`, `DownloadPlan.downloadBytes`, `Remuxer.trackMime`, `SpaceChecker.copyShortfall`. `dropOtherFormat` became `dropOtherFormats` and runs before the space check. `Remuxer` joins clips whose clock starts again. |
| 0.16 | 2026-12-29 | The browser follows the Theme setting with the app's Material 3 colours. New: `BrowserColors`, `StrawBrowser.restyle`, `ErrorNote`, the `settings` browser call, `sendBrowserSettings`, `showPrivateTabs`, `Window.blockCapture`, `strawTheme`, `SystemBars`. |
| 0.17 | 2026-12-30 | Page lookup in the browser: `PageSearch`, `BrowserSource.lookupPage`, `player`, `labels`, `BrowserIdentity.verify(listAllowed)`, `YtInfo.originalUrl`, one-address answers in `YtInfo.parse`, surround sound mixed down to stereo, a second copy after a refused file (8.2), the `BrowserSheet` states and the `entries` and `code` lookup replies. `QueueStarter` replaces a worker left by a killed app. |
| 0.18 | 2026-12-30 | Unconfirmed lookups stay in memory: `InfoCache.keep` and `store`, `InfoFetcher.confirm`, `YtDlpRunner.run(diskCache)`, no lookup records from private tabs. A failed download continues only with the same video: `BrowserIdentity.sameParts` and `adopt`. `YtInfo.live`, `protected` and `single`. The browser redesign is planned in [BROWSER-DESIGN.md](BROWSER-DESIGN.md). |
| 0.19 | 2026-12-30 | Browser redesign steps 1 and 2: `BrowserTab`, `TabHost`, `BrowserSession`, `BrowserStore` and `DownloadFlow` moved out of `StrawBrowser` and `BrowserSheet` with no change on screen. History keeps the title and time with each address. New: `BrowserFixture`, `BrowserTestActivity`. |
| 0.20 | 2026-12-30 | Browser redesign steps 3 to 6, in debug builds: `Browser`, `BrowserWindow`, the Compose screens, `DownloadPanel`, `SiteIcons`, `SavedDays`, `closeWithUndo`, `lost`, `PageQuestion`, the `confirm`, `openSaved`, `updateEngine` and `copyLog` calls, `rows` in the lookup reply, `runningSummary` and the `standard` folder. The app uses the logo's colours. |
| 0.21 | 2026-12-30 | Saving streamed videos without gaps: `TsJoins`, `AdtsFrame`. The Download button counts videos: `BrowserSource.count`. |
| 0.22 | 2026-12-30 | Release builds use the new browser. `TsJoins.close` goes on after a stop, `Remuxer` leaves out overlapping sound after a clip join, `BrowserSource.count` compares names without their quality, `BrowserWindow.onStart` registers Back again, `noAutofill`, `DownloadController.starting`. |
| 0.23 | 2026-12-30 | Back and Forward follow one set of rules: `pageAhead`, `leaveFirstPage`, `load`, `backArrow`. |
| 0.24 | 2026-12-30 | Home in the middle of the bar, `BrowserWindow.scan` in the menu, no search by itself, the mask, `giveTip`, `clipText`, `refusal`, `TaskSnapshot.updatedAtMs`. Downloads is one list: `inSettings`, `allFailures`, `showTop`, `clearFailed`, `showFailure`; `TaskCard` is gone. `TsJoins.close` works on a copy, `Remuxer` notices short adverts, `remove` leaves restarted tasks alone. |
| 0.25 | 2026-12-30 | Home is a solid house on the start page (`Glyph(solid)`). Add link left the browser menu. New setting `desktopSites`, `BrowserTab.dress`, `followDesktopSetting`, `WIDE_VIEW`; `ChoiceRow`, `VersionRow`, `FolderSettings`. `Remuxer`: `earlySound`, `writeEarly` and `peek` keep sound from before the first picture at its own time; `Clock` became `SharedClock` and `OwnClocks`. `BrowserTab`: `early`, `likeDesktop`, `showWhole`. `BrowserSource.sameAddress`. The address field passes on what is typed, so suggestions follow it. |
| 0.26 | 2026-12-31 | The bottom bar keeps its two lines while scrolling and is 88 dp high: `BarSize.bar`; `pillShown`, `pillAtRest`, `settle` and `TabHost.released` are gone. `ClearStrip`. `BrowserTab.widen` and `chosen`: an open page keeps its look when the Desktop site setting changes. `sameVideoPage` knows `season`. The choices of `ChoiceRow` stand above the phone's buttons. |
| 0.27 | 2026-12-31 | Adverts, trackers and pop-up ads: `BlockList`, `AdBlocker`, `tool/make_blocklist.py`, `assets/blocklist.txt`, setting `blockAds`, `BrowserStore.adsAllowed`, `TabHost.arrived` and `refused`, `BrowserSession.addBehind`. |
| 0.28 | 2026-12-31 | Files that are no video: `MediaKind.file`, `FileRequest`, `tasks.fileRequest` (Room v3), `FileDownloader`, `LinkedFile`, `FilePanel`, `FileSheet`, `TabHost.file` and `onlyFile`, `saveFileFromBrowser`, `fileFailureReason`, the Files filter. |
| 0.29 | 2026-12-31 | Back and Forward show pages from memory: `BrowserTab.keepPages`, `forgetPages`, `Kept`, `finished`; androidx.webkit 1.18.0. |
| 0.30 | 2027-01-01 | v0.4.0 is a stable release with the browser: `tool/build_release.ps1`, release notes in `docs/release-notes/`, the workflow makes a draft. |
| 0.31 | 2027-01-02 | `tasks.secret` (Room v4), `EnqueueRequest.isPrivate`, `TaskEntity.publicName`; `FileNamer.inside`; the address check for service workers; `JsChallengeBridge` limits waiting connections. |
