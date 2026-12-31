# Straw browser redesign

Status: approved on 2026-12-30, being built. The [progress list](PROGRESS.md) shows which steps are done. Every build uses the new browser. The old one stays in the code until the new one passes the checks in [BROWSER-QA.md](BROWSER-QA.md).

The pictures are in the Stitch project "Straw Private Browser Design". They show layout and style. **This document decides behaviour**, and it wins where the two differ. Stitch cannot draw a frame lower than 884 px, so the landscape pictures are taller than a real phone; only their bar and buttons count. Requirements stay in the [SRS](SRS.md) (SRS-BRW-01 to 07) and wording in the [PRD](PRD.md).

## Decisions

| Topic | Decision | Why |
|---|---|---|
| Web engine | Android System WebView, as today | Detection, private profiles and the saved-page flow depend on it |
| Browser screens | Jetpack Compose with Material 3, in Kotlin | Direct access to WebView, standard components, less hand-drawn code |
| Window | Keep one browser window owned by `BridgeActivity`, as a `ComponentDialog` that hosts Compose | A second activity would mean redoing notification routes, folder results and the return from Downloads |
| Downloads, Settings, player, share sheet | Stay in Flutter, restyled to match | They already work. Two versions of one screen would drift apart |
| Ad blocker | Added after the redesign: one switch in Settings, one per site in the menu. No counter, no lists of the user's own, no blocking of all scripts | Most players need scripts. One switch for a broken page is enough |
| Logo | `assets/branding/straw.svg`, unchanged | It is the launcher icon |
| Colours | The logo's teal and mint, see below, in the browser and in the Flutter screens | The green that Flutter makes from the seed today does not match the logo |
| Site icons, search | Icons supplied by visited sites, the current search engine | The pictures use invented ones |

## Rules for every screen

- The word is **Download**, never Save, for the main action.
- Text: screen title 22 sp, list title 16 sp, address in the bar 14 sp, supporting text 14 sp, labels at least 12 sp. Text grows with the system setting up to 200%: rows get taller and sheets scroll.
- Every control has its own touch area of at least 48 × 48 dp. Only the two lines of the bottom bar are lower: 40 and 44 dp.
- One flat tonal surface per group. No card inside a card.
- Selection always has a check mark, radio mark or 3 dp outline as well as colour. The pale selection colour alone has only 1.23:1 contrast against the page.
- Text contrast is at least 4.5:1. Icons and outlines that carry meaning have at least 3:1.
- Colours come from one palette, below, and follow the Theme setting. Changing the theme never reloads a page.
- No request goes to an icon, suggestion or thumbnail service.

## Colours

Taken from the logo: teal `#0F3D3E` and mint `#2DD4A7`.

| Use | Light | Dark |
|---|---|---|
| Page | `#F4FBF9` | `#0A1F20` |
| Bars and groups | `#E6F2EF` | `#123233` |
| Raised surface | `#FFFFFF` | `#173B3C` |
| Text | `#0E2526` | `#DDEBE8` |
| Supporting text | `#3F4F4E` | `#A9C2BE` |
| Main button and its text | `#0F3D3E`, `#FFFFFF` | `#2DD4A7`, `#062B2C` |
| Links and text buttons | `#0B7A64` | `#2DD4A7` |
| Selected item and its text | `#BFF3E3`, `#0F3D3E` | `#173B3C` with a mint outline, `#DDEBE8` |
| Progress, switch that is on | `#14AE90` | `#2DD4A7` |
| Error | `#BA1A1A` | `#FFB4AB` |

- Mint is never text on a light background: its contrast there is only 1.8:1.
- Private pages keep a navy bar, so they differ from the dark theme.
- `strawTheme` in `lib/main.dart` sets these colours directly instead of a seed. `browser_theme.xml` holds the same values and `test/browser_theme_test.dart` keeps comparing the two.

## Bottom bar

One flat surface attached to the bottom edge, at least 88 dp high plus the system navigation area. It has two lines and is always there, as the owner chose on December 31. Heights are minimums and grow with the text size:

1. The address pill, 40 dp with 4 dp above it: lock icon, site host in bold at 14 sp, Reload or Stop. A private tab shows the mask in place of the lock.
2. The action row, 44 dp, in five equal places: Back, Forward, Home, Tabs with a count, Menu. It is the same on the start page, on pages and on private pages.

A thin line on the top edge shows loading progress.

| Situation | Behaviour |
|---|---|
| Scrolling | Both lines stay, and the page keeps its height |
| A tip or an error | It stands above the address, so neither line moves |
| Typing an address | The field sits on the keyboard, the action row is hidden and suggestions fill the space above |
| Typing on a website | The whole bar is hidden until the keyboard closes |
| Full-screen video | The bar is hidden. Download and Exit fade in on touch. They stay visible while TalkBack is on |
| Wide enough for one row (600 dp and more, also in landscape; more with large text) | One row of 48 dp: Back, Forward, Home, address pill, Tabs, Menu |
| Narrow, for example 320 dp or 200% text | Nothing moves: the five places have only icons and stay at least 48 dp wide. They are 44 dp high, the lowest that is still easy to tap |
| Gesture navigation | The bar respects the system insets. Swiping the action row changes tab, but a swipe that starts in the system's edge area is left to Android |

**Back and Forward.** The start page is the first page of every tab. An arrow is grey when it leads nowhere.

| Where | Back arrow | Forward arrow |
|---|---|---|
| Start page of a new tab | Grey | Grey |
| A page with an earlier page | The earlier page | The later page, grey when there is none |
| The first page of a tab | The start page | The later page, grey when there is none |
| The first page of a tab opened from a link | Closes the tab and returns to the page with the link. A normal tab offers Undo | The later page, grey when there is none |
| Start page reached with Back | Grey | The page the user came from, without loading it again |
| Start page reached with Home | The page the user came from | Grey |
| Start page after a page crashed | Grey | Loads the page again |

- A new address opened on a start page that was reached with Back replaces the pages that were ahead.
- In a normal tab, Back and Forward show a page as the user left it, without loading it again: scroll position, typed text and its videos included. This holds for the last 3 pages of a tab, for 10 minutes. A page loads again when it forbids being kept, when the phone is short of memory or has an older WebView, and after history, site data, the look or the ad choice for a site changed. Private tabs keep no pages.
- The Back arrow never leaves the app. Android's own Back does the same as the arrow, and leaves the app where the arrow is grey.

The address pill can move to the top in Settings later. It is not part of the first version.

### Home, Scan and Tabs

**Home** is always in the exact centre. On the start page it is a solid house in the colour of links, with nothing around it, and "selected" for TalkBack; elsewhere it is an outline. A tap there scrolls the start page to the top. On a page it opens the start page over the page.

**Scan.** Straw never searches a page by itself and never says that it found something. It only remembers, in memory, the media addresses the page requested. A search starts in one of three ways, and all of them open the same sheet:

- **Menu > Scan for videos**, with "Look for videos on this page" below it. The row is absent on the start page and on a page that did not load.
- A long press on a video. The page is asked what is under the finger only after it rested for 120 ms.
- The small Download button on a full-screen video.

Rules for a search:

- **Nothing uncertain is tried by itself.** One file can be an advert. Only a pressed video, the one playing video with its own file, or a known video page goes straight to its formats. Everything else looks up the page first and offers the files found, also when only one is left (SRS-BRW-03, `Tab.scan`).
- A lookup belongs to its sheet. Closing the sheet cancels it.
- Running downloads are shown only on Home, on the Menu entry and in the notification.

**Tip.** Once ever, on the first loaded page the user really sees: "Hold a video to download it, or use Scan in the menu." It has a close button and leaves after 8 seconds. The browser opened from the share sheet does not show it.

**Tabs.** Normal: the number in a thin frame. Private: a mint mask with the number below it. The number counts only the kind on screen, and TalkBack reads "3 tabs" or "2 private tabs". It grows with the text size up to 1.3 times. The mask is the sign for private everywhere in the browser.

## Download sheet

Keeps everything `BrowserSheet` does today, in this order:

1. **Looking.** Says what is being checked, has Cancel, and lists files already found so the user need not wait. An arrow on each file shows that another step follows. After 9 seconds it adds that some sites take up to a minute.
2. **Choose a video.** Only when there are several. Each row has a title, length and source. A thumbnail shows only if the lookup returned one.
3. **Choose a quality.** Thumbnail, title, length. Video and Audio switch. Only qualities the site offers, highest first, with **Original** and **Size unknown** where they apply. The one that matches Settings is preselected and marked "Your default". A clip without sound says so. If only sound can be saved, the Video side says why.
4. **Options.** File name with edit, folder, subtitles. Compact rows under the qualities, each with a pencil or an arrow so it looks tappable.
5. **Download**, fixed at the bottom and above the keyboard. A second tap does nothing. The page returns with "Added to downloads" and **View**.

"Not this one? Choose another" returns to step 2. A private tab shows "Saved files remain in Downloads and the destination folder." before the button. With a name that cannot be used, the reason stands above the button and the button is off. While the download is being added, every choice is locked.

After **Download**:

| Outcome | What the user sees |
|---|---|
| Task accepted | "Added to downloads" with **View**. Shown only after the queue returned a task |
| Same video already saved | "Already downloaded" with Open and Download again. Closing it returns to the sheet with every choice kept |
| Already in the queue | "Already in downloads" with View |
| Folder no longer available, or storage permission refused | The reason and Choose folder or Try again. The sheet and its choices stay |
| Any other failure | The reason and Try again. No task exists |

Failures replace the content of the sheet and keep any other files selectable:

| Case | Text | Actions |
|---|---|---|
| Nothing found | "No video found on this page. Start playing it, then scan again." | Scan again, Back to page |
| E02 login, E03 copy protection, E04 region, E08 age, E11 live | The app's current text for the code (`failureReason`) | Back to page. Copy-protected videos offer no other source |
| E05 no connection | "Check your internet connection." It promises no later start, because no task exists | Try again |
| E09 too many requests | The app's current text | Try again |
| E07 no longer available | The app's current text | Back to page, Update engine when a newer one exists |
| E12 another video | The app's current text | Back to page. It is not reloaded, because a feed could lose the video |
| E01 engine finds nothing it knows | "No video found on this page. Start playing it, then scan again." | Scan again, Update engine when a newer one exists, Copy log |
| E99 engine cannot read the site | The app's current text | Try again, Update engine when a newer one exists, Copy log. Report a problem stays in Settings, because it opens a Flutter dialog behind the browser |
| E06 storage full | The app's current text | Try again |
| The site blocked the request | "The site blocked this request. Try a different public link." | Back to page |
| Already in the queue | "Already in downloads" | View |

**Scan again** searches the page as it is now; the lists of files and videos have it too. **Try again** repeats the same lookup.

Every failure with a code also offers Copy log. A private tab does not offer Copy log, because the raw error can name the video.

### Other files

A tap on a link to a file that the page cannot show (PDF, ZIP, app and so on) opens a smaller sheet. A site gets one sheet for each touch.

- **What it is:** "Download this file?", then the kind, the size or "Size unknown", and the site that sends it.
- **File name** with a pencil. The ending is shown but cannot be changed, so an app cannot pass for a document.
- **An app** (APK and similar) asks "Download this app?", warns in red that apps from websites can harm the phone, and its button says **Download anyway**.
- The file goes to the phone's Downloads folder. After **Download** the outcomes are the same as for a video.
- A link that opens a new window only for the file leaves no empty tab. An address typed on Home stays at Home.
- Files that the page makes itself (`blob:`, `data:`) and answers to a form cannot be saved yet. A line above the bar says so.

Technical rules:

- The file name is always sent, also when the user did not change it. `InfoFetcher.forTask` uses it to know that the video must be verified again.
- The Audio list sends the original position in the combined list, not its position on screen.
- The lookup reply gains structured rows (label, size, kind, position), the position to preselect and a thumbnail address. Flutter picks the preselected row, because it knows the settings: the highest quality not above the preferred one, else the lowest offered; audio in the preferred format, else the first. The sheet never reads meaning out of a label.
- The folder is fixed at confirmation, also when it is the standard one. Changing Settings later does not move a waiting download. This needs a value for "standard folder" in the task, which does not exist today.
- The rule against addresses with a key or token applies to the page the user has open, because that key may be theirs. Files and list entries come from the site's public answer and may carry one.
- When a page changes its video without loading again, an open sheet stays with the address and title it asked for. The next tap uses the new one. A stream seen just before the change is kept, because it usually belongs to the new video. But it is never chosen by itself: the page is looked up first and the stream is one of the choices, also when it is the only one left after the page failed.
- A thumbnail is loaded only from the address the video's own site returned, and never in a private tab.
- An unconfirmed lookup leaves nothing on the phone (`InfoCache.put` and `keep`).

## Other screens

**Home.** Four favourites with Edit, then Downloads, Bookmarks, History and Add site. More favourites continue below, up to 12. **Continue browsing** appears only when other normal tabs exist and opens the existing tab. The download card appears only while something is running; it shows title, progress and speed, and opens Downloads. A new installation shows the favourites, the shortcuts and one line: "Open a site and play a video. Hold it to download it, or use Scan in the menu."

**Address typing.** Tapping the pill selects the whole address. Suggestions come only from this phone: search for the typed text, open tabs, bookmarks, history. Nothing is sent before the user submits. Paste is a button; the clipboard is read only when it is tapped. A private tab suggests nothing from normal browsing and stores nothing.

**Tabs.** Two columns, more on wide screens. Normal and Private groups, search in the shown group, Close all, New tab. Close all asks first and names the group and the number of tabs; a search does not change what it closes. The title gets the full width beside the site icon, and close has its own area. Closing a normal tab offers Undo for 5 seconds. Its WebView is paused, silent and cut off from the bar, history and downloads, and is destroyed when the time ends, another tab opens or the app leaves the screen. Undo shows the same WebView again. If its page process died meanwhile, the address loads again. A page may have changed in those seconds; Undo does not promise the exact state. Private tabs close at once without Undo. The limit stays 12 tabs, with the current message. Restored tabs load only when selected, and never to make a preview.

**Menu.** Quick actions: Bookmark, Share, Find in page, Desktop site (a toggle for this tab). On a page, **Scan for videos** stands on top. List: Downloads with the active count, Bookmarks, History, Playback speed, Clear site data, Settings. **Add link** is on Downloads only. Playback speed shows a value only after the player accepted one. Private tabs leave out Bookmark, Share, Bookmarks, History and Clear site data, as now. **Clear site data** keeps its current name and explanation, because history and bookmarks stay.

**Adverts and trackers.** Known advert and tracker hosts are left out of every page. The page the user opened, and what a site loads from itself, always stay. **Block ads on this site** in the menu stands under Scan for videos and has a switch; changing it loads the page again and says so in one line. In a private tab the choice lasts until the private tabs close. The row is absent when the switch in Settings is off.

**Pop-up ads.** A window without a tap never opens. After a tap Straw looks at the address first. An advert's tab never appears and the page behind goes on, also its video; the line says "Pop-up blocked" with **Open anyway**. A page that wants to turn into an advert stays, with "Ad page blocked" and the same button.

**History.** Search, groups Today, Yesterday, dates and Earlier, Clear. Each entry has a menu with Remove. Entries saved before this version have no date and go under Earlier.

**Bookmarks.** The same layout as History without dates: search, open, rename, remove.

**Find in page.** A field with a match count, previous, next and close, in place of the whole bar.

**Long press.** Video: the download flow. Link: open in new tab, open in private tab, copy, share. Text: normal selection.

**Private pages.** The bar uses the private colour and the mask on every page, not only on private Home; a screen reader says "Private" before the address. Find in page replaces the whole bar and shows the mask itself. If the phone's WebView is too old, the Private button explains that Android System WebView must be updated and never opens a normal tab instead.

**Page process died.** Normal tabs stay in the list and load again when the user goes back to them, because all tabs share one process. Private tabs close.

**Page could not load.** The site's name, the reason in plain words, Try again and Home. Android's own error page is never shown. When the site answered with an error (HTTP 404 and the like), its page stays and a line in the bar gives the reason and Try again.

**Site requests.** Choosing a file to upload opens the system file picker. Camera, microphone and location are refused, with one short message naming the site and the request. Messages and questions of a page (`alert`, `confirm`, `prompt`) show the site's name above them, and from the third one the user can stop them.

**Empty lists.** Tabs, History, Bookmarks, Downloads and a search without results each say what is empty and offer the next step.

**Downloads (Flutter).** One list without a navigation bar at the bottom.

- **In progress**, absent when empty. Compact rows: running and paused first, then failures, newest first. The first three failures show, then "Show all (n)". **Clear failed** asks first, and so does Remove of a single failure. A tap on a failure opens the whole reason with Copy error log, Report a problem, Update engine and Retry.
- **Completed** with Sort, "Search downloads" and All, Video, Audio. Holding a file selects it; the app bar then shows the number, Share and Delete. Changing the search or the filter ends the selection.
- **Add link** floats above the list. It is absent only while the form or a lookup is open, while files are selected, and in Settings. The list ends with 110 dp of space, so it covers nothing.
- With nothing at all there is one message, "No downloads yet".
- Notifications and the launcher open it at the top. From the browser's menu it keeps its place. Back ends the selection, then closes the form, then returns to the browser.

The rows keep today's states, stages and wording (`lib/core/format_labels.dart`): queued, preparing, downloading, merging, converting, saving, paused, waiting for a network or for Wi-Fi, waiting to try again, failed. They also keep today's actions: Pause, Resume, Cancel, Retry, Update engine, Copy log and Remove, each only where it is allowed now. Resume is a button with the word, so it is not mistaken for Play. The picture shows a few examples. Completed rows have Play, Share, Delete and details. Back returns to the same tab and scroll position.

**Settings (Flutter).** Groups: Appearance, Browser, Downloads, Folders, Privacy, Updates, About. No setting is added for a feature that does not exist. Each row has its name, and its value or meaning below it, so large text has the whole width. The whole row can be tapped. A choice opens a list at the bottom with a check at the current value, like Playback speed. Straw and the download engine have the same kind of row: version, then **Check for updates**, and a button only when a newer version was found. Rows have no icons.

**Desktop site.** The page gets the width of a computer screen and a computer's browser name, and opens with its whole width on the screen. The switch in Settings is for all tabs, from the next page each of them opens; a page that is open stays as it is, so nothing typed is lost. While a page is still loading, the switch waits for it, so a page opened in that moment still has the old look. The menu changes one tab, and that choice stays with the tab.

## Stored data

| Data | Where | Private tabs |
|---|---|---|
| History | One versioned list: address, title, last visit. 100 entries | Never stored |
| Bookmarks | Address and title | Not available |
| Site icons | From `onReceivedIcon` only, at most 200 small files, removed with site data. Clear history removes those of sites that are neither a favourite nor a bookmark. A letter until a site was visited | Never stored |
| Tab previews | Memory only | None |
| Pages for Back and Forward | Memory only, 3 for each tab, for 10 minutes. Removed with history and with site data | None |
| Normal tabs | Addresses only | Never stored |
| Sites on which ads are allowed | Their names, removed with site data | Memory only, until the last private tab closes |

## Structure

| Part | Job |
|---|---|
| `BrowserSession` | Tabs, selection, limit, session restore, private profile lifetime |
| `BrowserTab` | One WebView with its clients, found media and document generation. Has a stable id |
| `BrowserStore` | History, bookmarks, favourites, icons |
| `DownloadFlow` | Source choice, lookup, cancel, confirm, messages to Flutter |
| Compose screens | Show state and send actions. They never call WebView directly |

- A WebView belongs to its tab, not to the screen. Compose only attaches it. Redrawing, a theme change, the keyboard or progress must never load a page.
- Every lookup carries the tab id, document generation and request number. A late answer for another page, a closed sheet or a tab waiting for Undo is dropped.
- Private mode travels with every lookup and result that leaves the browser: `StrawApiImpl` skips the engine's disk cache, also for more entries of a list, `Diagnostics` records no failure, and every Flutter screen that shows the result loads no picture and blocks capture. Flutter shows no picker while the browser is open. The share sheet shows the notice about saved files.
- Private addresses, titles and typed text are kept out of saved screen state. Every private window and dialog blocks capture unless the user allows it.

## Behaviour that must survive

Each line needs a test before the old screen is replaced.

- Launcher, notification, share and external link routes, and returning to the same page from Downloads.
- Back closes typing, full screen and sheets before it leaves a page.
- Tab limit, lazy restore, tab swipe, long press on Tabs for a new tab, pop-ups opening in the same mode.
- Pausing playback in background tabs and freeing closed ones.
- Dropping old media when a page changes its video without loading again.
- Refusing copy-protected video without offering other sources.
- HTTPS only, no file or content access, no mixed content, Safe Browsing, recovery when a page process dies.
- Private profile isolation and cleanup.
- Android Share using its own Flutter picker.
- Quick download never skipping the browser's confirmation.

## Build order

Each step ends with a build the user can try and its own checks. The checks B01 to B08 in [BROWSER-QA.md](BROWSER-QA.md) run in full at step 8. B09 follows: its workflow check before the release is tagged, the rest after it is published. In debug builds a switch brings the old browser back, one per app start.

| Step | Work | Done when |
|---|---|---|
| 1 | Record start-up time and APK size. Write the missing tests for the list above. Keep a fixed site list in the repository: address, chosen format and expected result for each | All pass on the current browser |
| 2 | Move tabs, storage and the download logic out of `StrawBrowser` | The old browser looks and works the same |
| 3 | The new colours in both themes. Compose window with one real WebView and the bottom bar | Navigate, scroll, type, rotate, change theme, visit Downloads and return without a reload. Each release APK stays under 60 MB and the browser is usable within 2 seconds |
| 4 | Home, private Home, address typing, page error | Launch routes (B01); search, addresses, favourites, back, forward, reload |
| 5 | Download sheet with all its states, full-screen controls, long press | B03, B05, B08 and B04 without changing tabs pass. The fixed site list gives the same or better result as in step 1 on the same day |
| 6 | Tabs, menu, find, history, bookmarks | The rest of B02 and B04, and B06 with a look into the app's storage after a cancelled private lookup |
| 7 | Restyle Downloads and Settings in Flutter | Existing Flutter tests pass |
| 8 | Landscape, tablet, large text, TalkBack, light and dark, Android 8 to 17. Remove the old browser | B01 to B08 pass |

New dependencies: the Compose compiler plugin, Compose UI, Material 3 and activity-compose, all Apache-2.0. Icons are single vector files; the large Material icon package is not added.
