# Straw progress

Last updated: 2027-01-03

## Current work: v0.4.2, a fix for the Update button

**Stable** [v0.4.2](https://github.com/SHAJED99/straw/releases/tag/v0.4.2) is the default Android download since 2027-01-03. [v0.4.1](https://github.com/SHAJED99/straw/releases/tag/v0.4.1) came out on 2027-01-02 and [v0.4.0](https://github.com/SHAJED99/straw/releases/tag/v0.4.0), the first stable release with the browser, on 2027-01-01. [v0.1.4](https://github.com/SHAJED99/straw/releases/tag/v0.1.4) on `stable/0.1` was the stable version before it. **Earlier experiment** [v0.2.0](https://github.com/SHAJED99/straw/releases/tag/v0.2.0) has the page viewer. All three are built from `main`. An update of the published v0.1.4 with the published v0.4.0 is still untested.

### Decisions and evidence

- Local Straw Preview on the Redmi now keeps the quality and save sheet over the current page. The MDN MP4 returned to its tab after duplicate confirmation and matched the reference SHA-256. YouTube returned two video qualities and the HLS.js demo returned five. These were metadata checks only. The installed Vimeo extractor required login.
- On the previous local preview, Android indexed the Atlantic.bz file at 1920×1080, 3,577,699 ms and 1,306,109,854 bytes. The earlier E12 mismatch was resolved using public WebView request details. Full playback and delayed retries remain unverified.

- [x] Replace the original two-mode plan with [browser-first navigation](PRD.md#browser-and-downloads-fr-20-prerelease-only). The published v0.3.0 retains its original switch.
- [x] Inspect Aloha 5.8.1 on Redmi 10 2022 (Android 13). After playback started, a long press on the MDN flower video offered **Download video**. The player download icon opened the same name and location form. Cancelled before saving. This verifies the reference interaction only.
- [x] Reproduce the web storage error in Straw Preview and confirm the page loads after enabling DOM storage locally. A detected source does not prove a successful transfer.

### Implementation and verification

- [x] **1. Navigation** Open browser home from the launcher and the queue from download notifications. Keep the share sheet and completed-file actions separate.
- [x] **2. Browsing** Build the start page, search/address field, favorites, back/forward, home, reload, downloads, menu and tab switcher. Keep pages open while reviewing download options.
- [x] **3. Media** Review the local web storage fix. Track video sources per tab and page. Connect long press, full-screen download and the media toolbar to one picker.
- [x] **4. Save** Show available formats, quality and size when known. Support rename and destination selection.
- [x] **5. Privacy and tools** Add isolated private tabs, clearable history, bookmarks, desktop view, find on page and popup controls. Test storage separation before labelling a tab private.
- [x] **6. Test suites** Analysis clean. 57 Flutter, 113 JVM and 39 Redmi device tests passed, including selection through an overlay on a two-video page.
- [x] Full test of the browser-first build: interrupted HLS, DASH and live notification taps passed. See [results](BROWSER-QA.md).
- [x] Fix the findings from the full test: file names, page errors, the save sheet, DASH sizes and dialogs.
- [x] Fix the 20 findings from the full audit. See [results](BROWSER-QA.md).
- [x] Fix the format picker for sites whose video was refused, mislabelled or saved badly. See [results](BROWSER-QA.md).
- [x] Make the browser and its sheets follow the Theme setting with the app's Material 3 colours. See [results](BROWSER-QA.md).
- [ ] Check the light and dark themes on Android 8 to 14, including the bottom bar colour.
- [x] Look up the page when no file is certain, find embedded players, and test downloads on 156 websites. See [results](BROWSER-QA.md).
- [x] Try another copy of the same quality when a site refuses the chosen file.
- [x] Keep unconfirmed lookups off the disk, and never join parts of two different videos after a failed download.
- [ ] **Browser redesign** Follow the 8 steps in [BROWSER-DESIGN.md](BROWSER-DESIGN.md). The design is approved.
  - [x] Step 1: 23 behaviour tests, the fixed site list and the numbers before the redesign in [BROWSER-QA.md](BROWSER-QA.md).
  - [x] Step 2: move tabs, storage and the download logic out of the window.
  - [x] Codex checks the fixes made after its review of step 2, as part of its later reviews.
  - [x] Build steps 3 to 6: new colours, Compose window and bottom bar, Home, address typing, page error, download sheet, full screen, long press, tabs with Undo, menu, find, history, bookmarks. Debug builds use the new browser.
  - [x] Build step 7: Downloads, Completed and Settings have the same flat groups, colours and letters.
  - [x] Fix the 30 findings of our own review of the new browser.
  - [x] Fix the 32 findings of our second review: screens, large text, release build, saving.
  - [x] Codex reviews the new browser, the restyled screens and the saving fix.
  - [x] New bars and one Downloads list, as the owner chose: Home in the middle, **Scan for videos** in the menu instead of an automatic search, a mask on the Tabs button for private tabs, and **+ Add link** on Downloads.
  - [x] Fix what two Codex reviews and two of our own found in the new bars, Downloads and joined streams.
  - [x] Codex checks the last fixes, in seven rounds. The two fixes of its last findings (the Desktop site setting keeps open pages, episodes in the address) were checked by a reviewer of our own, because Codex reached its usage limit.
  - [x] Two small faults while a page still loads: the menu could show Desktop site as off, and changing the setting made Android load the page again.
  - [x] Codex checks those last two fixes. It found more in the Desktop site setting: an open page changed its width, and a second quick tap did not undo the first. Fixed.
  - [x] The bottom bar keeps its two lines while scrolling and is 88 dp high instead of 112, as the owner chose from drawings.
  - [x] No shaded strip behind the phone's buttons under an open sheet, and the last choice of a Settings list no longer lies behind them.
  - [x] Adverts, trackers and pop-up ads are blocked, with a switch in Settings and one per site in the menu.
  - [x] Links to other files (PDF, ZIP, apps and so on) can be downloaded, with a warning for apps.
  - [ ] Files that a page makes itself (`blob:`) and answers to forms cannot be saved yet.
  - [ ] Check saving other files on a phone with Android 8 or 9. Only its storage code was tested, on Android 15.
  - [x] Back shows the last pages from memory.
  - [ ] Make `blocklist.txt` again before each release (`tool/make_blocklist.py`). A refresh from GitHub inside the app can come later.
  - [x] Solid Home icon, no Add link in the menu, a working Desktop site with a setting for all tabs, and a clearer Settings screen.
  - [ ] Private tabs of the new browser on the Redmi. The emulator's WebView is too old for them.
  - [x] The fixed site list with the new browser. See [results](BROWSER-QA.md).
  - [x] The start within 2 seconds on the emulator, and the release size. See [results](BROWSER-QA.md).
  - [ ] The start time on a phone.
  - [ ] Step 8: landscape, tablet, large text, TalkBack, all Android versions; remove the old browser.
- [ ] Next download fixes: update the engine by itself, and tell the user when pieces of a stream are missing.
- [ ] Install this build on the Redmi and repeat a few downloads there.
- [ ] Watch for Resume leaving a task paused. Seen once, not reproduced.
- [ ] Finish the remaining [device checks](BROWSER-QA.md), including alternate storage writes and other Android versions.
- [x] **7. Prerelease** Verified the published v0.3.0 prerelease, all four APK checksums and signatures, and stable API, redirect and website links to v0.1.4. The stable in-app check remains a separate device test.
- [x] **Local browser preview, December 29** Installed editable shortcuts, inline search, tab previews, swipe navigation, bottom tools and a unified save sheet on the Redmi. This redesign is unpublished.

### Follow-up browser candidates

- [x] Implement swipe-to-switch tabs and playback speed for accessible web players.
- [ ] Evaluate QR input, translation and reader mode.
- [ ] Evaluate picture-in-picture, subtitle selection and volume/brightness gestures in the web player. Track locked files separately under FR-17.

### Existing downloader work

The work plan for v1.0 is a tree of phases, done top to bottom; each phase depends on the ones above it. Section numbers (§) point to [SDD.md](SDD.md); FR numbers point to [BRD.md](BRD.md).

**0.2.0** Added an optional Android WebView for public HTTPS pages. Open it from the globe beside Paste or after an unsupported lookup. The source picker sends a selected link to the usual format picker and requires confirmation even with Quick download on. On a Xiaomi running Android 13, the MDN video demo reproduced E01. The browser detected WebM and MP4. Both downloads matched their original SHA-256 hashes. The WebM played from Library. HLS and DASH still need device verification.

**Downloader follow-up** Repeat the partial-transfer restart test on a physical phone, repeat YouTube tests on Android 15 and measure background lookup times. A single successful Pixel download does not establish site-wide reliability.

### Handoff (2026-12-25)

- Pixel 8 Pro on Android 17 passed 32 device tests. The previous Android 15 emulator run passed 31 tests but encountered HTTP 403 on YouTube.
- Use Flutter 3.50.1 and JDK 21. Run `flutter pub get` and `flutter build apk --debug` on a fresh checkout to generate the ignored wrapper. From `android`, run `./gradlew :app:testDebugUnitTest :app:assembleDebug :app:assembleDebugAndroidTest`.
- Install the debug and test APKs with `adb install -r -t` and run `adb shell am instrument -w -r io.github.shajed99.straw.test/androidx.test.runner.AndroidJUnitRunner`. Check for skipped V8 tests as well as failures.
- Launch Straw, then use `adb shell am broadcast -n io.github.shajed99.straw/.debug.DebugEnqueueReceiver --ez check true` and repeat with `--ez update true`. Check `adb logcat -s Straw`. Test a permitted sample with `--es info <url>` in foreground and background and `--es url <url> --ei height 720` for download and restart.
- Engine checks follow the unmetered network setting. A bundled engine is replaced automatically before the first lookup or download (SRS-ENG-07, decided 2026-12-26); later updates need a tap on Update engine.
- To test beside an installed release, build debug with `applicationIdSuffix '.dev'` from a Gradle init script (`./gradlew -I <file>`); it leaves the release app and its data alone.

Legend: `[x]` done · `[ ]` outstanding · *(Should)* may slip to v1.1

## 0. Groundwork ✅

- [x] Docs: BRD, PRD, SRS, SDD
- [x] Flutter scaffold (Android only, minSdk 26, GetX, Drift, Pigeon dependencies)
- [x] Git and GitHub: `SHAJED99/straw` (private), commits use the noreply email

## 1. Spikes (§14, branch `spike/engine`)

- [x] S-01 Two yt-dlp processes at once, and resume of `.part` files — pass
- [x] S-02 Run the bundled FFmpeg directly (MP3, AAC, subtitles, cover art) — pass; superseded by S-09 (no FFmpeg)
- [x] S-03 Replace yt-dlp with a checksum-verified download — pass
- [x] S-04 FFmpeg writes straight into a pending MediaStore file (API 30+) — pass, after opening the item first; superseded by S-09
- [x] S-05 Second Flutter engine and shared Drift — Drift pass; warm open 0.5–0.7 s pass; cold open 3–4 s on a budget phone (mitigations in SDD §10)
- [x] S-06 Worker survives swipe-away (Xiaomi) and Android 15 time limit — pass
  - [ ] Repeat on a Samsung phone, and on Xiaomi on battery with battery saver
- [x] S-07 Release APK under 60 MB per ABI — failed with FFmpeg (arm64 66.6 MB); **pass** without it: arm64 32.8 MB, v7a 30.1 MB, x86_64 33.8 MB
  - [x] Decision: drop FFmpeg, use Android's media tools plus LAME (SDD D-11)
- [x] S-08 (added) YouTube info took 45 s (QuickJS) — fixed with a V8 solver, now 11–13 s (SDD D-10)
- [x] S-09 (added) Replace FFmpeg: MediaMuxer merge, libopus + own WebM reader, LAME MP3, MediaCodec AAC — pass, as fast as FFmpeg (SDD D-11)
- [x] Record the results in SDD §14 and change the design where a spike fails

## 2. Foundations ✅

- [x] Pigeon contract `pigeons/straw_api.dart`, then generate the Dart and Kotlin code (§5); `VideoOption.container` added for WebM
- [x] Dart core: UrlExtractor, UrlNormaliser, SemVer, ErrorCode, ErrorLog (§6.2), with unit tests
- [x] Drift database: `saved_files`, `settings_entries`, `app_update_state` (§6.4), tested in memory
  - [x] Saved `drift_schemas/drift_schema_v1.json` with drift_dev 2.34.0.
- [x] Models (freezed): AppSettings, SettingsCodec, SavedFile, LibraryQuery, AppUpdateOffer, GithubRelease (§6.5)
- [x] Native start-up: StrawApplication, ServiceLocator (engine init), the Room `tasks` table, TaskDao, ConfigStore (§7.2–7.3); Gradle: KSP, Room, youtubedl-android, packaging flags
  - [x] `TaskDaoTest` on the phone: 5 of 5 pass; start-up check: engine ready in 3.8 s on first launch, 0.23 s after

## 3. Native download engine (Kotlin)

- [x] Queue: TaskRepository, TaskStateMachine, RetryPolicy, NetworkMonitor, plus TaskEventBus, ProgressThrottle, ErrorCode and StrawError (§7.4, §7.7)
  - [x] Tests: 13 JVM unit tests; `TaskRepositoryTest` 8 of 8 on the phone; recovery to Queued runs at start-up
  - [x] `complete` (with FinalFile)
  - [x] `setPlan`, `setOutput`, `clearOutput`
- [x] Worker: DownloadWorker (foreground `dataSync`), TaskScheduler, QueueStarter; the queue starts only after `recoverAfterProcessStart` has run
  - [x] `TaskSchedulerTest` 7 of 7 on the phone (parallel limit, FIFO, pause, cancel, network loss, Wi-Fi only, system stop, work added while running)
  - [x] On the phone with a debug enqueue receiver: with Straw on screen the worker gets the foreground service; from the background Android 15 refuses it and the worker runs as a plain job
  - [x] Real tasks run through TaskRunner (the E99 placeholder is gone); cancel deletes the work dir
- [x] Pipeline: InfoFetcher → FormatResolver → PartDownloader → Processor → SpaceChecker → TaskRunner (§7.5, §8)
  - [x] YtInfo, DownloadPlan, FormatResolver, YtDlpArgs, YtDlpRunner, InfoCache, InfoFetcher; 33 new JVM tests (46 in all)
  - [x] On the phone: YouTube info in 11–23 s (V8 solver not yet wired), options and plans as designed; a direct MP4 link in 6 s with aria2c; the 30 s timeout kills yt-dlp
  - [x] PartDownloader, ProgressParser, SpaceChecker, TaskRunner; Processor for files that need no processing (the rest is the media step); 15 new JVM tests (61 in all)
  - [x] On the phone: a direct MP4 lands in Movies/Straw; a YouTube M4A lands in Music/Straw with its thumbnail; pause keeps the parts and resume continues from 33 MB; a 720p merge downloads both parts and stops with E10 (media step not built), and Retry reuses the parts in 2 s; cancel deletes the work dir
  - [x] Phone tests: 21 of 21 pass, three runs in a row (`TaskRepositoryTest` gained `setPlan`/`setOutput`). One earlier run reported failures whose report was lost; they did not come back
- [x] Media step: bring the S-09 `media/` classes and `libstrawmedia.so` (LAME, Opus) to main; add MuxerSupport, SubtitleConverter (§7.5, §8.7)
  - [x] ThumbnailSaver (JPEG, longest side 1280 px)
  - [x] Remuxer, AudioTranscoder, OpusDecoder, LameEncoder, WebmAudioReader from `spike/engine`, with a cancelled flag; `libstrawmedia.so` built by CMake (0.36 MB arm64)
  - [x] Processor: Merge, Rewrap, ConvertAudio; stage and percent while processing; outputs written as `.part` and reused by Retry
  - [x] MuxerSupport (AV1 in MP4: yes on Android 15), SubtitleConverter (VTT → SRT)
  - [x] Save subtitles beside the file (SRS-STO-05): Android 15 accepts `.srt` in Movies/Straw
  - [x] Tests: 6 new JVM tests (67 in all); `ProcessorTest` 5 of 5 and all 27 phone tests pass
  - [x] Phone checks with real downloads: 720p H.264 + AAC → MP4, 1440p VP9 + Opus → WebM (532 MB), Opus → MP3 (two videos), subtitles; all read back with both tracks and full duration
  - [x] Fixed: AAC conversion hung on short inputs (spike bug); pause during processing left the task stuck, so pause and network loss now leave PROCESSING tasks alone
  - [ ] YouTube M4A (format 140) is saved as yt-dlp's DASH M4A: check it plays in common players, rewrap if not
  - [ ] Check HLS rewrap (MPEG-TS → MP4), and the MuxerSupport probe and `.srt` beside videos on Android 8–13
  - [ ] Merge(MP4, true) (Opus audio converted to AAC, then merged) on a real download; a fixture now tests the full merge
- [ ] Storage: OutputTarget (MediaStoreItem, LegacyFile, SafDocument), FileNamer, cleanup (§7.6)
  - [x] OutputTarget (all three), OutputTargetFactory, FileNamer, MediaStoreGateway, WorkDirs; WRITE/READ_EXTERNAL_STORAGE up to API 28
  - [x] PendingCleanup at start-up for owned pending MediaStore rows, tracked legacy partials and orphaned or terminal work dirs. Failed tasks keep reusable parts for Retry.
  - [ ] Check LegacyFile on Android 8–9 and SafDocument with a custom folder
  - [x] Tell the user when a lost custom-folder permission falls back to the default folder (SRS-STO-03)
- [x] Errors: ErrorMapper maps engine errors to E01–E11 and E99 (§7.7), with stderr samples in tests
  - [ ] Grow the samples as real messages are seen
- [x] Engine update: EngineManager, EngineUpdater for yt-dlp, FR-10 (§7.8)
  - [x] EngineManager (check rules, idle-queue install, `syncBundled`), EngineUpdater (SHA-256 check, backup and rollback), EngineGate, HttpsClient (GitHub hosts only); cleartext off in the manifest; 17 JVM tests
  - [x] JsChallengeBridge (V8, D-10) and the `strawv8` plugin wired into every yt-dlp call; falls back to QuickJS on old WebViews
  - [x] Xiaomi Android 13: JsChallengeBridgeTest, live update through the debug receiver, foreground and background YouTube metadata timings
  - [x] Offer an engine update on startup. Discover the official release tag without consuming the GitHub REST quota and verify the download against that release's checksum.
  - [x] Engine state and update controls in Settings, Home and the share sheet, with a link from failed tasks
  - [x] Cache metadata for resume and invalidate rejected links on manual retry.
- [x] Bridge: StrawHostApi implementation, ShareActivity, event stream (§7.9)
- [ ] Notifications: progress, done, failed, time limit (§7.10)
  - [x] Channels, summary "Downloading x of y", done, failed, time limit
  - [x] Per-task progress (percent, speed, time left, at most once a second)
  - [x] App update progress and persistent deferred installation

## 4. Flutter app (GetX)

- [x] Bendy straw logo for launcher, Android themed icons, notifications and the app header. Source in `assets/branding/straw.svg`.

- [x] Bootstrap and AppBinding with a shared DownloadController for the first three tabs
- [ ] Split services and page bindings as additional screens land (§6.1, §6.8–6.9)
- [x] Share sheet (`shareMain`): FR-01, FR-03, FR-12 (multi-video links)
- [x] Home: paste a link and see the live queue (FR-02, FR-05, FR-06)
- [x] Library: list, search, delete, share (FR-07, FR-08)
- [x] Task failure messages and Copy error log
- [ ] Complete info error handling, existing-file prompts and reporting (FR-09)
- [x] App self-update: check, download, verify, install (FR-19)
- [x] Persist Wi-Fi only, concurrency, folders and engine auto-check
- [x] Settings including theme, defaults and quick download (FR-14, Should)
- [x] About screen with licences and **Report a problem**: FR-16 *(Should)*
- [x] Player (media_kit, audio_service): FR-11 *(Should)*
- [x] Subtitle picker: FR-13 *(Should)*
- [x] Clipboard link detection, off by default: FR-15 *(Should)*

## 5. Release pipeline

- [x] Create the production signing key outside the repository
- [x] Back up the signing key outside the repository, locked with its own password
- [ ] Configure GitHub Actions signing secrets (optional: releases are built on the maintainer's PC)
- [ ] Actions workflow: a version tag builds signed per-ABI APKs and `SHA256SUMS.txt`
- [x] versionCode = base × 10 + ABI digit
- [ ] Publish the README, privacy policy and contribution guide

## 6. v1.0 checks (PRD release criteria)

- [x] Unit, widget and native tests pass (§13)
- [ ] 90% or more of downloads succeed on the 10-site launch test set
- [ ] Tested on real phones with Android 8, 10, 13 and 15 or later, including one Xiaomi and one Samsung
- [ ] Downloads survive app close, network loss and reboot
- [ ] APK under 60 MB per ABI; cold start under 2 s
- [ ] TalkBack can complete the share-to-download flow
- [ ] In-app update from one test release to the next works on Android 8 and on 15 or later
- [ ] Make the repository public, tag `v1.0.0` and publish the GitHub Release

## Later (v1.1 and after)

- [ ] FR-17 Private folder with PIN lock *(Could)*

## Log

| Date | What changed |
| --- | --- |
| 2027-01-03 | Published v0.4.2 as the latest stable release. The four APKs carry the certificate of the earlier releases and higher version codes than v0.4.1; the draft's files were downloaded again and matched before publishing. The latest-release API and redirect lead to v0.4.2. Not tried: updating a real phone with it, and the repaired Update button in a release build. |
| 2027-01-03 | Prepared v0.4.2 as the next stable release with the fix below. Notes are in `docs/release-notes/0.4.2.md`; they tell people on v0.4.0 and v0.4.1 how to reach the Update button. Analysis is clean and 98 Flutter tests pass. Still to do: sign with the release key, check the draft, publish. |
| 2027-01-03 | Fixed a grey area in Settings where the **Update** button should be, seen on the Pixel 8 Pro with v0.4.0 when v0.4.1 was offered. The **What's new** row read the saved scroll position of the page as its own state and failed (`PageStorage`); it now has its own key, and so has the **Subtitles** row of a new download. A widget test repeats the fault and fails without the fix. v0.4.0 and v0.4.1 have the fault: there, close Straw completely, open it again and update from the card at the top of Downloads. Not released yet. |
| 2027-01-02 | Published v0.4.1 as the latest stable release. The four APKs carry the certificate of the earlier releases and higher version codes than v0.4.0; the draft's files were downloaded again and matched before publishing. The latest-release API and redirect lead to v0.4.1. It is the first release whose files GitHub locks. Not tried: installing it over v0.4.0, **Official version** in Settings, and a private download's notification on a real phone. |
| 2027-01-02 | Prepared v0.4.1 as the next stable release: the security fixes, the official-copy messages, **Report a problem** with questions and **Suggest an idea**. Notes are in `docs/release-notes/0.4.1.md`. On the owner's decision nothing was tested again for the release; the last results are in the rows below. Not tried: these changes in a signed release build or on a real phone. Still to do: sign with the release key, check the draft, publish. |
| 2027-01-02 | Four fixes after a security check. File names that come from a site's video id are cleaned like titles, and before Android 10 no name can lead out of its folder. Service workers may load only what pages may. Notifications call a download from a private tab "Private download" and never show a full address (`tasks.secret`, Room v4; private files of older versions are recognised); a video without a title is called by its site. The helper for YouTube's scripts limits waiting connections and reconnects once for all. Codex reviewed twice; its findings are fixed. 97 Flutter tests, 261 JVM tests and 78 other device tests pass, and the browser suite on the Android 15 emulator. Not run on Android 8 or 9. |
| 2027-01-02 | Checked everything public on GitHub for keys, passwords and personal details, with a second review by Codex: no key, password or token was ever published. `.gitignore` now keeps signing keys (`*.p12`, `*.jks` and others) out of the whole repository. |
| 2027-01-02 | Straw tells everyone once where the official app is, and checks its own signature: **Official version** or **Not an official version** in Settings, and a banner that always stands on the start page of a copy signed by someone else. Nothing is blocked or reported, and a changed copy can leave the check out, so the download page has a new section "Is my copy official?" with the certificate's fingerprint. A release build with another key was walked through on the Android 15 emulator: popup once, banner at every start, light, dark and 200% text. The fingerprint equals the one of the published v0.4.0. Codex found a start that could hang when saving failed; fixed. **Official version** itself can be seen only on a signed build: check it on the next release. 97 Flutter tests and 258 JVM tests pass. Two new device tests check that the address bar never names a site before its page has come; both pass on the emulator. |
| 2027-01-02 | **Report a problem** asks which website it was and what was tapped before it shows the report. Only the website's name is kept from a pasted link (`core/report.dart`), and the GitHub title names it. **Suggest an idea** in Settings asks for an idea and shares it, copies it or opens a GitHub draft titled "Idea: …", without errors or phone details. For the version after v0.4.0. Codex found thirteen problems in three reviews (encoded links and phone numbers kept, a crash on a broken link, over-long GitHub addresses, cut labels, inexact statements in the docs); all are fixed, and the last two fixes were checked by tests only. Analysis clean, 94 Flutter and 254 JVM tests pass. Not tried on a phone yet. Closed issues #1 and #2, both sent from v0.1.0 without a website: the engine is replaced before first use since v0.1.3, the update check has a fallback since v0.1.1, and unsupported pages can be opened in the browser since v0.2.0. |
| 2027-01-01 | Published v0.4.0 as the latest stable release. The full device suite passed on its commit (234 passed, 7 skipped). The four APKs carry the certificate of the earlier releases; the uploaded files were downloaded again and match `SHA256SUMS.txt`. The latest-release API and redirect lead to v0.4.0, and the website button uses that redirect. On the owner's decision the signed APK was published without trying it over the published v0.1.4, so B09 stays open. The signing key now has a backup outside the repository. |
| 2027-01-01 | Prepared v0.4.0 as the next stable release, on the owner's decision to skip a prerelease. `tool/build_release.ps1` builds and checks the signed APKs; notes are in `docs/release-notes/0.4.0.md`. Release builds of v0.1.4 and v0.3.0 were updated to v0.4.0 on an Android 15 emulator, all signed with a test key: the list, a waiting download and the changed settings stayed. Codex found that a half-finished download of v0.1.4 could continue with bytes of another format; Straw now starts it again. A 249 MB download that was 12% done during the update was saved identical to the original. Quick download no longer applies to shared links, which the notes say. 87 Flutter and 254 JVM tests passed; the full device suite ran on the commit before. Still to do: sign with the release key, update the published v0.1.4 with it, publish. SDD 0.30. |
| 2026-12-31 | Back and Forward in normal tabs show a page as it was left instead of loading it again: scroll position, typed text and found videos stay. The last 3 pages of a tab are kept in memory for 10 minutes; clearing history or site data removes them. It needs a recent WebView; elsewhere the page loads again as before. A separate test app on the Pixel 8 Pro (WebView 159) showed what Android reports on the way back, and that a page from memory requests nothing, so Straw now remembers its videos. Two more faults were found on the way and fixed: on newer WebViews a file picker left open when the page changed stopped every later upload, and leaving a site with allowed ads while it was still starting let an advert of the next site load. Codex checked in several rounds; its findings are fixed or limited on purpose. One case is left: a hidden frame whose file is redirected to another address, while the user leaves a site with allowed ads, can still let one advert load. 87 Flutter, 253 JVM and 234 device tests passed; 7 were skipped, because the emulator's WebView keeps no pages (6) and has no private tabs (1). Those 6 passed on the Pixel 8 Pro with the build before the last three small fixes. The release build is installed there for testing by hand. Not tried: private tabs on a real phone, Android 8 and 9, and TalkBack. SDD 0.29. |
| 2026-12-31 | The browser downloads other files too. A tap on a link to a PDF, a ZIP, an app or any other file shows its name, size and site; **Download** saves it in the phone's Downloads folder. Apps come with a warning, and the ending of a file cannot be changed. Straw fetches these files itself, because Android's own download service would hand one site's cookies to another after a redirect. They can be paused, resumed and retried, and the **Files** filter shows them. Two Codex checks and one of our own found 38 problems, all fixed or limited on purpose; later Codex checks found more, handled the same way (see the row above). 87 Flutter, 250 JVM and 228 device tests passed, 1 skipped (the emulator's WebView is too old for private tabs). One test typed the name into whatever had the focus and failed once; it now names the field. The same test missed the sheet once on a first run after an install; more than 80 further runs did not show it again, so the cause is unknown. A release build on an emulator saved a real PDF that is identical to the original. Installed on the Pixel 8 Pro, where a file has not been downloaded yet. Not tried: Android 8 and 9, and TalkBack. SDD 0.28. |
| 2026-12-31 | The browser leaves out adverts and trackers and stops pop-up ads. The hosts come from EasyList and EasyPrivacy, packed in the app by `tool/make_blocklist.py`; nothing about the pages is sent anywhere. One switch in Settings, on by default, and **Block ads on this site** in the menu. A blocked pop-up never takes the screen, and **Open anyway** opens it after all. It does not remove adverts that a site or YouTube serves from its own address. More than 30 real sites were compared with it on and off: no video that plays without it was lost to it, and heavy pages finish loading much sooner. Imgur's server often gives no answer, also without Straw. Codex reviewed it in seven rounds and we reviewed it once ourselves. 84 Flutter, 215 JVM and 211 device tests pass; one needs a newer WebView. Left as it is: a pop-up that holds only an invisible field shows as an empty tab. Installed on the Pixel 8 Pro. SDD 0.27. |
| 2026-12-31 | The browser's bottom bar keeps both lines while scrolling and is lower: 88 dp instead of 112. Android no longer shades the strip behind the phone's buttons under an open sheet, and the last choice of a Settings list no longer lies behind those buttons. The Desktop site setting leaves an open page exactly as it is, and also reaches a favourite opened from the start page. Codex reviewed it in four rounds; what it found is fixed, except one rare case noted in the SDD. 84 Flutter, 210 JVM and 184 device tests pass, with button and gesture navigation; one needs a newer WebView. Installed on the Pixel 8 Pro. SDD 0.26. |
| 2026-12-30 | On the start page the Home button is a solid green house with nothing around it, as the owner chose from three options. **Add link** left the browser menu; it is on Downloads. Desktop site now really gives the computer layout: before, most sites stayed narrow. It fits the screen, and a new switch in Settings turns it on for all tabs. Settings is easier to read: values under the names, whole rows to tap, Folders and Browser groups, equal update rows, and room for 200% text. Repeated reviews by Codex and by us found more, all fixed with tests: suggestions did not follow what was typed, a stream asked for at the very start of a page was missed or could belong to the page before, a token in an unusual address could reach the downloader, Try again forgot the choice of the whole page, and joined clips lost sound or got a pause when picture and sound are separate files. 83 Flutter, 210 JVM and 178 device tests pass; one needs a newer WebView. SDD 0.25. |
| 2026-12-30 | New bottom bar and Downloads. The bar is Back, Forward, Home, Tabs, Menu on every screen. Straw no longer searches pages by itself: **Scan for videos** in the menu or a long press on a video does. Active and Completed are one Downloads list with **+ Add link**. Codex checked the design first and then the code twice; all important findings are fixed, except Home left of the address on wide screens, which the owner chose. Also fixed: a missing message for pages that answer 404, text copied in a private tab being offered as a link, and videos that failed to save or lost step with their sound after a short advert. 81 Flutter, 206 JVM and 153 device tests pass; one needs a newer WebView. Dark theme, 200% text and a 320 dp screen looked at on the emulator. SDD 0.24. |
| 2026-12-30 | Back and Forward in the browser follow one set of rules: the arrows are grey where they lead nowhere, the Back arrow never closes the app, Forward returns to a page left with Back, and Back in a tab opened from a link returns to that link. 72 Flutter, 201 JVM and 135 device tests pass; one needs a newer WebView. Installed on the Pixel 8 Pro (Android 17). SDD 0.23. |
| 2026-12-30 | Fixed the 32 findings of a second review of our own. Release builds use the new browser. Renumbering a stream goes on after a stop, sound stays with the picture after an advert, text fields are hidden from autofill, and screens fit 200% text on a narrow phone. Downloads no longer shows for a moment at the start. 72 Flutter, 201 JVM and 129 device tests pass; one needs a newer WebView. Not yet reviewed by Codex. SDD 0.22. |
| 2026-12-30 | Ran the fixed site list in the new browser. It showed that videos saved from HLS lost a picture and up to 0.7 s of sound at every piece, and that their sound was packed in a way MP4 does not allow. Both fixed and measured on Dailymotion and the HLS demo. The Download button no longer counts qualities, short codes are no longer file names, and a link uses the empty start page when 12 tabs are open. 71 Flutter, 199 JVM and 124 device tests pass; one needs a newer WebView. SDD 0.21. |
| 2026-12-30 | Fixed the 30 findings of our own review of the new browser. Among them: a page could keep the user in with questions, the list of private tabs could be captured from a normal tab, a late answer could change another sheet, and Find video did nothing on a page that hangs. The Tabs screen fits low screens. 71 Flutter and 190 JVM tests pass, and 37 device tests of the new browser. Not yet reviewed by Codex. |
| 2026-12-30 | Browser redesign steps 3 to 7. The browser's screens are new and use the logo's colours; Downloads, Completed and Settings match them. New: Undo after closing a tab, a menu on links, file uploads, questions of a page under its site's name, site icons, a progress card on Home, and "Already downloaded" inside the sheet. A crash of one page no longer closes the other normal tabs. 69 Flutter and 189 JVM tests pass, and on the Android 15 emulator 30 tests of the new browser and 23 of the old one. Not yet reviewed by Codex. SDD 0.20. |
| 2026-12-30 | Browser redesign steps 1 and 2. The tabs, storage and save-sheet logic are separate parts with their own tests; the browser looks the same. The Codex review found two new faults, a sheet that could reopen while closing and a hidden browser that could load a page, and older ones, all fixed: a sheet that stayed after its tab closed itself, a probe answer for the previous video, and private lookups that relied on the open tab. 66 Flutter and 180 JVM tests pass. On the Android 15 emulator 84 device tests pass and 1 is skipped. SDD 0.19. |
| 2026-12-30 | Planned a new browser in [BROWSER-DESIGN.md](BROWSER-DESIGN.md) with pictures in Stitch. The review also found faults in today's app, now fixed: lookups were written to disk before the user confirmed, also from private tabs, and a failed download could continue with parts of another video. 66 Flutter, 163 JVM and 56 device tests passed; one device test needs a newer WebView than the emulator has. SDD 0.18. |
| 2026-12-30 | Page lookup in the browser and downloads tested on 156 websites: 115 saved, 8 still transferring long programmes, 9 rightly refused, 24 not possible. Fixed a queue that stalled after Straw was closed, podcasts, redirected pages, surround sound, and sites that refuse their plain files. 65 Flutter, 154 JVM and 57 device tests passed. |
| 2026-12-30 | Added a setting, off by default, that lets screenshots and mirroring show private tabs. 64 Flutter, 137 JVM and 52 device tests passed. |
| 2026-12-30 | The browser, its dialogs, the save sheet and the start-up window follow the Theme setting in Material 3 colours, with ripples instead of the old yellow highlight. 64 Flutter, 137 JVM and 52 device tests passed on the Android 15 emulator. SDD 0.16. |
| 2026-12-29 | Reworked the format picker against the format lists of 71 real sites. 17 of 18 links that were wrongly refused now offer video. Joined clips (an intro before the video) merge correctly. 60 Flutter, 137 JVM and 50 device tests passed on the Redmi and the emulator. SDD 0.15. |
| 2026-12-29 | Fixed 20 audit findings, including MP3 from combined videos, deleting from custom folders, downloads stuck behind a Wi-Fi wait and links with unusual characters. 60 Flutter, 117 JVM and 46 device tests passed. |
| 2026-12-29 | Fixed the full-test findings. Renamed files show their own name, failed pages offer Try again, Download stays visible and DASH shows sizes. 58 Flutter, 114 JVM and 41 device tests passed. |
| 2026-12-29 | Fully tested the browser-first build on the Redmi. 57 Flutter, 113 JVM and 39 device tests passed. Interrupted HLS, DASH and notification taps passed. Recorded open UI findings and one unexplained Resume failure. |
| 2026-12-28 | Published v0.1.4 from v0.1.3 with the branded Share Straw link and no browser. 52 Flutter and 92 JVM tests passed. Agreed on v0.3.0 as a two-mode prerelease. |
| 2026-12-27 | Kept v0.2.0 as a prerelease. Tested DOM storage in a local preview on Redmi. |
| 2026-12-26 | Prepared v0.1.3. A connection dropped during a transfer is now a network error (E05), so it is retried; it used to fail with E99. The retries also cover the info lookup at the start of a task (`TaskRunner.withRetries`). Checked on the Android 15 emulator with a local server that cut the first 13 responses: both test tasks waited 5 s, resumed the partial file and saved a byte-identical video. The emulator's NAT loses the last byte of some responses, so use `adb reverse` for local servers; its YouTube failures do not show how phones behave. Analysis clean, 52 Flutter and 92 JVM tests passed. |
| 2026-12-26 | Fixed the HTTP 403 on new installs, reported from an HONOR phone: v0.1.2 still ran the bundled yt-dlp 2025.11.12, which YouTube refuses. The bundled engine is now replaced before first use, a 403 offers Update engine, a failed video can be shared again with a new format, and duplicates show a plain notice. Pixel 8 Pro (Android 17), clean side-by-side debug install: engine updated in 4 s, 360p and 720p YouTube downloads completed. The Update engine button, restart and notice were checked on the Android 15 emulator. 52 Flutter, 92 JVM and 34 Pixel device tests pass. |
| 2026-12-26 | Prepared v0.1.2 with playlist quality selection and app sharing. Analysis clean, 49 Flutter tests and 88 JVM tests passed. |
| 2026-12-26 | Added Share Straw to Settings. The Android chooser shares the official latest-release link without report or device data. |
| 2026-12-26 | Reworked multi-video selection for long playlists. The quality picker and selected count sit above an independently scrolling list. Added a 50-item regression test for quality selection and unavailable items. |
| 2026-12-26 | Prepared v0.1.1 for public distribution. The app updater checks the official release redirect during GitHub REST backoff. Added four fallback tests. Analysis clean and 47 Flutter tests passed. |
| 2026-12-26 | Engine checks and installation controls now appear only in Settings. The share sheet skips the automatic engine update check. |
| 2026-12-26 | Reproduced startup crash on Pixel 8 Pro after activation. R8 removed reflective ZIP extra-field constructors required by Commons Compress. Added a release keep rule. Installed in place and confirmed engine startup in 699 ms. Include first-run engine extraction in release smoke tests. |
| 2026-12-25 | Added the mint straw and download arrow SVG, Android adaptive and monochrome vectors, density icons and Flutter header asset. |
| 2026-12-25 | [Pixel website QA and diagnostic sharing](PIXEL-QA.md). Seven sites returned formats or a selection. Facebook, Reddit and Vimeo need follow-up. Direct WebM passed. Added opt-in sharing of the last 20 local errors and clearer site refusal messages. 43 Flutter tests passed. |
| 2026-12-25 | Installed universal 0.1.0 (1000) on the Pixel over debug with data preserved. Local debug key used for release testing. Downloaded NASA Johnson 1Pm4MbIwRDw at 360p, verified playback and decoded all 23,875,885 bytes with FFmpeg. Exact 720p and the Android share intent remain unverified on this phone. |
| 2026-12-25 | Pixel 8 Pro on Android 17, debug build. Updated yt-dlp from 2025.11.12 to 2026.12.12. Downloads saved NASA video PLc3_vxTNmM as an 11,604,890-byte 1280×676 H.264/AAC MP4. Library playback and full FFmpeg decode passed. Verified the engine check in Settings. The existing failed task was left intact. |
| 2026-12-25 | Fixed the GetX error notice, URL input autocorrection and stale metadata on Retry. Analysis clean, 39 Flutter tests, 88 JVM tests and 32 Pixel instrumentation tests passed. Added media fixtures for HLS rewrap and Opus-to-AAC merge. Release workflow drafted. Signing and live app updates remain unverified. |
| 2026-12-25 | A repeat device run exposed an intermittent socket reset on a rejected V8 POST. Added a bounded drain and delayed-body regression check. The final debug APK and test APK passed all 29 tests three consecutive times on Xiaomi Android 13, no skips. |
| 2026-12-25 | Xiaomi Android 13. Installed yt-dlp 2026.12.12 over 2025.11.12 in 8.986 s. V8 metadata on aqz-KE-bpKQ took 18.607 s foreground and 28.074 s background. Downloaded MDN CC0 flower.mp4 and recovered flower.webm after stopping during preparation. SHA-256 matched both originals, both appeared once in Drift and the Room queue emptied. Android sharing exposed the unknown-height label bug, fixed with a regression test. |
| 2026-12-25 | Migrated the Android toolchain for Flutter 3.50.1. Added startup cleanup, the Pigeon host and stream, sharing, task notifications, format selection, queue controls, Drift import, library and download settings. 35 Flutter tests and 87 JVM tests pass. |
| 2026-12-24 | Docs written; Flutter scaffold created; first commit pushed to `SHAJED99/straw` |
| 2026-12-24 | Spikes S-01–S-08 run on a Xiaomi phone (Android 15). SDD 0.3 records results. S-07 failed: APK size options are (a) drop aria2c (−4.9 MB) and swap media_kit for an ExoPlayer-based player (−5.4 MB): arm64 ≈ 57 MB, x86_64 ≈ 61 MB; (b) build a minimal FFmpeg (BRD's planned mitigation, about −25 MB, more work); (c) raise the limit. |
| 2026-12-24 | Online converter rejected (privacy, cost, breaks the network rule). Chosen instead: no FFmpeg (SDD D-11). S-09 run: MediaMuxer merges, libopus plus an own WebM reader and LAME for MP3 (26.7 s for a 10.5-minute track, FFmpeg 24 s), MediaCodec for AAC. APK now 32.8 MB arm64 with aria2c and media_kit kept. VP9 is saved as WebM; subtitles go beside the video; no cover art. BRD, PRD, SRS and SDD (0.4) updated. |
| 2026-12-24 | Phase 2 built: Pigeon contract and generated code, Dart core and tests, Drift database and models (tested), native start-up with Room and ServiceLocator (builds). 32 Dart tests pass. Room DAO tests written but not run: the phone refused the test APK install until confirmed on screen. |
| 2026-12-24 | Room DAO tests pass on the Xiaomi (5/5); the app starts without errors. Phase 2 done. |
| 2026-12-24 | Phase 3 queue classes built: TaskRepository (one lock for every status change, progress throttled to 2 events a second and a database write every 5 s), state machine, retry policy, network monitor, event bus. INTERNET and ACCESS_NETWORK_STATE added to the manifest. 13 JVM tests and 13 phone tests pass. |
| 2026-12-24 | Phase 3 worker built: TaskScheduler (stop reasons decide the next status; `offer()` stops piling workers onto the chain), DownloadWorker, QueueStarter, Notifications (channels, summary, done, failed, time limit), `MainActivity.onResume` restart, a debug-only enqueue receiver. 20 phone tests pass. Measured: a foreground start from the background is refused on Android 15, so the worker falls back to a plain job. |
| 2026-12-24 | Pipeline first part built: format resolver, yt-dlp argument builder and runner, info cache and fetcher, ErrorMapper. On the phone, YouTube info takes 11–23 s and resolves as designed. Fixed: the timeout waited for yt-dlp to exit (46 s) instead of killing it; YouTube offered ~150 auto-translated subtitle languages, now only the original. |
| 2026-12-24 | Pipeline download half and storage built: tasks now download for real. Direct MP4 and YouTube M4A files land in Movies/Straw and Music/Straw with thumbnails; pause, resume, retry and cancel behave as designed; merges stop with E10 until the media step. Found: YouTube refuses the bundled yt-dlp (HTTP 403); a current yt-dlp works but needs the V8 solver to be fast enough. Fixed on the phone: a 0-byte flash on resume and a lost final progress value. |
| 2026-12-24 | Phone tests for the download half: 21 of 21 pass, three runs in a row. Gradle's install gives up before the Xiaomi's on-screen prompt is answered; installing with adb and running `am instrument` works. |
| 2026-12-24 | Media step built: merging, MP3 and AAC conversion and subtitles work on the phone with real downloads (720p MP4, 1440p WebM, MP3, SRT beside the video). Fixed a hang in the spike's AAC encoder loop and a task stuck in Processing after a pause. 67 JVM tests and 27 phone tests pass. SDD 0.9. |
| 2026-12-25 | Engine update and V8 solver built: checksum-verified yt-dlp updates with rollback that wait for an idle queue, and YouTube's JS challenges sent to WebView's V8 sandbox over a loopback port with a per-process token. 84 JVM tests pass. Phone tests not run yet: work moves to another PC, which has the phone (see Handoff). SDD 0.10. |
