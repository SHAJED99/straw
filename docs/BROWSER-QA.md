# Browser prerelease acceptance checklist

Target v0.3.0 on the Redmi 10 2022 (Android 13). Record build, Android and WebView versions, result and any reproducible failure. Repeat on the Android 15 emulator and the oldest supported Android version where available. Use an isolated test install to preserve stable data.

## Reference observations, 2026-12-28

Aloha Browser 5.8.1 on the Redmi exposed the long-press menu after the [MDN flower demo](https://interactive-examples.mdn.mozilla.net/pages/tabbed/video.html) had played. **Download video** and the full-screen button both reached a form with a filename, Downloads, a private folder option and a confirmation button. The test stopped before saving. A media toolbar was not verified on this device.

The earlier Straw v0.2.0 preview saved the MDN WebM and MP4 with matching checksums. The checklist below tracks full scenarios. Partial results are recorded separately.

## v0.3.0 preview results on Redmi 10 2022, Android 13

### Full test of the browser-first build, December 29

Preview build on the Redmi over USB. Flutter analysis was clean. 57 Flutter, 113 JVM and 39 instrumentation tests passed. `lintDebug` did not run: Gradle cannot configure `audio_session` lint with the project and pub cache on different drives.

Passed: external HTTPS intent, long press, rename, duplicate prompt, MP4 save (matching SHA-256), live progress and completion notification taps, playback in Straw and an external player, private tab history and screenshot blocking, offline page, landscape, pause and cancel. A 480p HLS save survived a Wi-Fi interruption and a 180p DASH save completed. Both decoded without errors at full length.

Findings, fixed and rechecked on the Redmi the same day:

- Library rows, Library search, the player and notifications now use the saved file name. Earlier renamed files show correctly too. The notification text is covered by a device test only.
- A page that cannot load shows a Straw screen with Try again, which recovered after Wi-Fi returned.
- Download stays visible below the scrolling list. DASH sizes use the player's length. Large sizes show in GB.
- Browser dialogs use Straw's colours. Active says "No active downloads" when completed files exist.

Still unexplained: Resume left a task paused once. Six later attempts worked, four of them quick repeats and one after an 18 second pause. A possible race between a paused run ending and its replacement starting was closed, but the new test also passes without that change, so it is not a confirmed cause.

After the fixes, analysis was clean and 58 Flutter, 114 JVM and 41 device tests passed.

Not tested: alternate storage providers, a folder permission loss, process death during a transfer, and other Android versions. Testing stopped at 1% battery.

### Audit fixes, December 29

An audit of the whole app listed 20 problems. All have a fix. Analysis was clean and 60 Flutter, 117 JVM and 46 device tests passed on the final build.

Confirmed by hand on the Redmi:

- An MP3 saved from the MDN MP4, which has only a combined file. It failed before.
- A video saved to a custom folder, was deleted outside Straw, saved again under the same name and appeared once in Library. Deleting it in Straw removed the file.
- An HTTP address opened over HTTPS and an address containing `|` opened.
- Close all closed two private tabs and kept the normal ones.
- The Downloads notification action, sent over ADB, closed the player and showed the queue.

Covered by automated tests only: downloads running while a network wait is pending, resume after a format change, cancelled tasks being forgotten, stop requests that race a start, bot-check and age messages, status labels and time left.

Checked by reading only: pop-up windows closing themselves, sources dropped when a page changes its address, bookmarks past 100, the actual name reported by storage providers, clearing an old failure notification and the message when no app can open a file.

### Local changes tested on December 29

In the browser-first build, ADB launch intents opened Downloads cold and over a live MDN tab. Back returned to the page. The launcher opened browser home, the shortcut was registered and Add link displayed the form. The normal tab survived process restart and loaded on selection. These checks simulated notification actions. A live notification tap, completed-file handoff and external link chooser still need end-to-end verification.

The redesigned browser was tested in a separate preview install. The Redmi passed all 39 instrumentation tests, including a two-video overlay and a press outside the videos. Manual checks covered shortcut creation and removal, inline navigation, rotation, private screenshot blocking, toolbar swipes and fading fullscreen tools.

Switching from MP4 to MP3 changed the default folder from Movies to Music. Cancelling the folder picker kept the prior destination. A renamed MDN WebM saved in Movies/Straw matched the original SHA-256. Alternate provider writes, interrupted adaptive downloads and a complete DASH save remain open.

- A YouTube watch page reached 240p and 144p by long press. Closing the confirmation returned to the page. The HLS.js demo grouped numbered variant directories and offered five quality levels through 1080p. Neither test started a transfer.
- The MDN MP4 used the in-tab sheet to rename the file. The shared duplicate prompt appeared before queueing. Straw returned to the tab and the resulting file matched the reference SHA-256.
- Vimeo's page extractor reported a login requirement on the phone. The sheet now explains this limitation. A user-initiated new window opened in a second tab. The clear-data confirmation was cancelled.
- Flutter analysis passed, along with 56 Flutter tests, 113 JVM tests and nine selected device tests covering profile isolation and media processing.

### Earlier preview checks

- The clean install started in Video Download. Browser reopened on cold start. Switching back preserved the saved Library entry.
- MDN's embedded video offered WebM and MP4 on long press and from full screen. A renamed MP4 saved to Movies/Straw, matched the reference SHA-256 and played in Library. Opening Downloads and returning retained the tab.
- Opened a private tab, closed it and returned to the normal tab. Instrumentation verified isolated local storage, clearing one profile without affecting another, and migration of an existing v1 queue row to v2.
- 54 Flutter tests, 103 JVM tests and 37 Redmi instrumentation tests passed. The old preview was absent, so a v0.1.4 UI upgrade is still unverified. Adaptive transfers, alternate storage providers, other players and the full device matrix remain open.

## Acceptance checks

- [ ] **B01 Launch routes.** Test first launch and upgrade, launcher during a transfer, progress and completion notifications, Quick download, external HTTPS, Android Share, Back and session restoration. Check that no private tabs return after process death.
- [ ] **B02 Navigation.** Open a URL and submit a search. Check favorites, bookmarks, history deletion, back, forward, reload, home, find, desktop view and popup handling. Create, switch and close tabs. Visit Downloads and return to the same page.
- [ ] **B03 Video actions.** Test the MDN demo before and after playback. Compare long press, full screen and the toolbar. Rotate and exit full screen. Check that ordinary text selection still works.
- [ ] **B04 Source accuracy.** Use permitted samples with two videos, an embedded player and an overlay. Verify the selected video or an explicit choice. Change pages or tabs during lookup. No stale candidate may appear.
- [ ] **B05 Confirmation.** Test Quick download on and off, single files, multiple qualities, unknown sizes, rename, invalid names, folder cancellation, duplicate filenames and repeated taps. Verify the chosen name and folder survive retry.
- [ ] **B06 Privacy.** Use a test site with disposable session data. Check that normal and private tabs cannot read each other's storage. Close private tabs and restart. Verify no private history, previews or diagnostic URLs remain. Check the save disclosure and that a confirmed download persists.
- [ ] **B07 Transfers.** Test public MP4, WebM, unprotected HLS and DASH separately. Background the app, interrupt a transfer and retry. Check progress, saved location and Library playback. Compare direct files against source checksums and verify duration and tracks for merged media.
- [ ] **B08 Errors.** Exercise no source, offline, expired URL, denied folder access and restricted media using test fixtures. Check the recovery message, lack of credential forwarding and absence of unintended tasks.
- [ ] **B09 Distribution.** Verify the prerelease workflow before tagging. Check signed APKs and SHA-256 sums. Confirm the GitHub prerelease flag, the stable API, the latest-release redirect, the public download button and Settings > Check now on v0.1.4. Stable users must receive no v0.3.0 update offer.

Record results in [Progress](PROGRESS.md). Do not include credentials or private URLs.
