# Browser prerelease acceptance checklist

Target v0.3.0 on the Redmi 10 2022 (Android 13). Record build, Android and WebView versions, result and any reproducible failure. Repeat on the Android 15 emulator and the oldest supported Android version where available. Use an isolated test install to preserve stable data.

## Reference observations, 2026-12-28

Aloha Browser 5.8.1 on the Redmi exposed the long-press menu after the [MDN flower demo](https://interactive-examples.mdn.mozilla.net/pages/tabbed/video.html) had played. **Download video** and the full-screen button both reached a form with a filename, Downloads, a private folder option and a confirmation button. The test stopped before saving. A media toolbar was not verified on this device.

The earlier Straw v0.2.0 preview saved the MDN WebM and MP4 with matching checksums. The checklist below tracks full scenarios. Partial results are recorded separately.

## v0.3.0 preview results on Redmi 10 2022, Android 13

- The clean install started in Video Download. Browser reopened on cold start. Switching back preserved the saved Library entry.
- MDN's embedded video offered WebM and MP4 on long press and from full screen. A renamed MP4 saved to Movies/Straw, matched the reference SHA-256 and played in Library. Opening Downloads and returning retained the tab.
- Opened a private tab, closed it and returned to the normal tab. Instrumentation verified isolated local storage, clearing one profile without affecting another, and migration of an existing v1 queue row to v2.
- 54 Flutter tests, 103 JVM tests and 37 Redmi instrumentation tests passed. The old preview was absent, so a v0.1.4 UI upgrade is still unverified. Adaptive transfers, alternate storage providers, other players and the full device matrix remain open.

## Acceptance checks

- [ ] **B01 Modes.** Start fresh and upgrade a test copy from v0.1.4. Confirm Video Download opens by default. Switch to Browser, restart, then switch back during a transfer. Check the queue, Library and preferences. Share a public URL from another app in each mode.
- [ ] **B02 Navigation.** Open a URL and submit a search. Check favorites, bookmarks, history deletion, back, forward, reload, home, find, desktop view and popup handling. Create, switch and close tabs. Visit Downloads and return to the same page.
- [ ] **B03 Video actions.** Test the MDN demo before and after playback. Compare long press, full screen and the toolbar. Rotate and exit full screen. Check that ordinary text selection still works.
- [ ] **B04 Source accuracy.** Use permitted samples with two videos, an embedded player and an overlay. Verify the selected video or an explicit choice. Change pages or tabs during lookup. No stale candidate may appear.
- [ ] **B05 Confirmation.** Test Quick download on and off, single files, multiple qualities, unknown sizes, rename, invalid names, folder cancellation, duplicate filenames and repeated taps. Verify the chosen name and folder survive retry.
- [ ] **B06 Privacy.** Use a test site with disposable session data. Check that normal and private tabs cannot read each other's storage. Close private tabs and restart. Verify no private history, previews or diagnostic URLs remain. Check the save disclosure and that a confirmed download persists.
- [ ] **B07 Transfers.** Test public MP4, WebM, unprotected HLS and DASH separately. Background the app, interrupt a transfer and retry. Check progress, saved location and Library playback. Compare direct files against source checksums and verify duration and tracks for merged media.
- [ ] **B08 Errors.** Exercise no source, offline, expired URL, denied folder access and restricted media using test fixtures. Check the recovery message, lack of credential forwarding and absence of unintended tasks.
- [ ] **B09 Distribution.** Verify the prerelease workflow before tagging. Check signed APKs and SHA-256 sums. Confirm the GitHub prerelease flag, the stable API, the latest-release redirect, the public download button and Settings > Check now on v0.1.4. Stable users must receive no v0.3.0 update offer.

Record results in [Progress](PROGRESS.md). Do not include credentials or private URLs.
