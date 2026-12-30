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

### Downloads from 156 websites, December 30

Each page was opened in Straw's browser on two Android 15 emulators. Straw found the video, saved the smallest quality or the only sound, and the PC checked the saved file (size, tracks and the first 30 seconds). Most sites were tested once, in one quality.

| Result | Sites |
|---|---|
| Saved and checked | 115 |
| Downloading correctly, but too long to finish in the test (programmes of 18 minutes to over 3 hours) | 8 |
| Correctly refused or no video on the page: no video (4), live (2), copy-protected (1), members only (1), dead link that opens another page (1) | 9 |
| Site blocks the downloader: Bloomberg, CBS News, InfoQ, Library of Congress, Mojevideo, NPR, New York Times, Rumble, Bandcamp, Vimeo | 10 |
| yt-dlp 2026.12.12 cannot read the page: 9News, C-SPAN, Il Post, IMDb, Likee, Microsoft Learn, NFB, RTP, Sky News Australia, Snapchat, Substack | 11 |
| Other: LEGO (file gone), Reddit list page (no single video), Wikipedia (limited our repeated requests) | 3 |

Except for Reddit, Wikipedia and the "correctly refused" group, the same links also failed on the PC with the same yt-dlp version.

Saved: 23video, 3sat, 9gag, abcnews, acast, AeonCo, AlJazeera, Allstar, Apple Podcasts, archive.org, ARDMediathek, AudioBoom, Audius, bbc, bfmtv, BiliBili, BitChute, blog youtube embed, Bpb, brightcove, Bundesliga, Bundestag, BunnyCdn, cbc.ca, CloudflareStream, Clyp, CNBCVideo, CNN, CondeNast, coverr stock, dailymotion, dash demo player, dlf, Dropbox, drtv, Dumpert, egghead, facebook, facebook reel, Formula1, foxnews, franceinfo, GameJolt, Gettr, GoogleDrive, GoPro, HearThisAt, hls demo player, hrfernsehen, iheartradio, Imgur, Instagram, Jamendo, Kaltura, khanacademy, KickStarter, KTH, LinkedIn, loom, mdn docs, MedalTV, media.ccc.de, megaphone.fm, mixkit stock, MLBVideo, Mux, niconico, NobelPrize, NZZ, Odnoklassniki, Omnyfm, PeerTube, pexels stock, Piksel, Pinterest, pixabay stock, plain mp4, plain webm, plyr, Podchaser, RottenTomatoes, rutube, Screencastify, simplecast, sky, soundcloud, Spreaker, SproutVideo, SteamCommunity, Streamable, Studyflix, ted, TedTalk, telegram, TheSun, TheWeatherChannel, ThisOldHouse, TikTok, TMZ, Tumblr, twitch clips, USAToday, videojs, VideoPress, Vidyard, vk, Vocaroo, w3schools, washingtonpost, Whyp, wikimedia.org, WWE, YleAreena, youtube, zdf.

Still transferring: CGTN, NRKTV, nts.live, parliamentlive.tv, RaiPlay, rtve.es, svt, twitch vod.

Faults found by the test and fixed:

- After Android closed Straw during a download, new downloads could wait for up to about ten minutes.
- Pages of sites without a detected file could not be looked up. The browser now looks up the page, finds embedded players and lists what it found.
- Podcast and other sites that give one address without a list of formats showed "No video found".
- Pages that redirect to another address (CBC, Formula 1, Bundestag) were not recognised.
- Wiki pages whose address ends in `.webm` were taken for a file and refused.
- 5.1 surround sound could not be converted to MP3 or M4A. It now becomes stereo.
- 3sat refuses its plain files. Straw now tries another copy of the same quality and sound. The complete 43:45 video was saved, also after Straw was closed halfway.
- Sites that block the downloader with 405, 406 or a browser check now say so.
- A live page with other files on it now says that it is live.

Three reviews of these changes found about 20 defects, all fixed. The last fixes, to the second copy, were checked by tests and on 3sat but not reviewed again. After them, 14 sites were repeated and passed, one (vk) only on a second try. Only the wording for live pages changed after that. Analysis is clean; 65 Flutter, 154 JVM and 57 device tests pass.

Known and unchanged: when a stream misses a few pieces, yt-dlp skips them and the file is saved with a gap. The Wikimedia player's own stream uses a format Android cannot convert; the page itself offers normal files.

Not tested: the Redmi with this build, private tabs, Android versions other than 15, sites that need a login, and every quality of each site. Both emulators used a small relay on the PC, because the emulator's network cuts off some secure connections. A real phone does not need it.

### Light and dark theme, December 30

The browser ignored the Theme setting and was always dark. It now uses the app's Material 3 colours. Analysis was clean, and 64 Flutter, 137 JVM and 52 device tests passed on the Android 15 emulator. A review of the first version found seven gaps, all fixed.

Checked by hand on the emulator:

- Home, page, tabs, tools, dialogs, save sheet and a website's drop-down list. Not every screen was opened in both themes.
- Changing Light, Dark and System in Settings with a page open. The page stayed loaded and changed its own colours.
- The phone switching to dark while an address was being typed. The text and cursor stayed.
- A cold start with Straw set to Dark on a light phone showed no white flash.
- The Private tab list was black in a screenshot, and visible after turning on **Show private tabs in screenshots**.

Not checked: an open private tab (the emulator's WebView is too old), full-screen video buttons, and any version other than Android 15. The bottom bar fix only matters before Android 15, so it still needs a phone.

### Format picker, December 29

The rules were replayed on the format lists of 71 real sites. Of 18 links whose video was wrongly refused, 17 now offer it. The last sample is a GIF, which stays refused. Analysis was clean, and 60 Flutter, 137 JVM and 50 device tests passed on the Redmi and on the Android emulator. An independent review found ten problems in the first version. Nine are fixed. The tenth stays: a vertical video left unfinished by an older version may resume in another quality.

Saved on the emulator and checked on the PC for tracks and length:

- Picture and sound: Facebook, LinkedIn, Loom, Fox News, Coub, Kick, Dropbox, Niconico, TED, Washington Post and PeerTube. TED failed at first because its intro restarts the clock.
- Clips marked "No sound": Instagram and Cloudflare Stream.
- Sound only: Pinterest, MedalTV and Washington Post as M4A, StreetVoice as MP3.

Not confirmed by a download: SoundCloud (the engine could not read the site), X (the sample's video is gone) and BitChute (the site says the video is unavailable). Their rules are covered by tests only.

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

## Fixed site list

Checked on the old and the new browser on the same day, before a step that changes finding or saving. Same result or better: the same choice is offered, the file is saved and it plays.

| Site | Address | Choice to save |
|---|---|---|
| plain mp4 | <https://interactive-examples.mdn.mozilla.net/media/cc0-videos/flower.mp4> | Original · MP4 · 1.1 MB |
| plain webm | <https://upload.wikimedia.org/wikipedia/commons/transcoded/c/c0/Big_Buck_Bunny_4K.webm/Big_Buck_Bunny_4K.webm.240p.vp9.webm> | MP3 |
| mdn docs | <https://developer.mozilla.org/en-US/docs/Web/HTML/Reference/Elements/video> | Original · MP4 |
| hls demo player | <https://hlsjs.video-dev.org/demo/> | 184p · H.264 · MP4 · 18.6 MB |
| dash demo player | <https://reference.dashif.org/dash.js/latest/samples/getting-started/auto-load-single-video.html> | 180p · H.264 · MP4 · 43.5 MB |
| PeerTube | <https://peertube2.cpy.re/w/122d093a-1ede-43bd-bd34-59d2931ffc5e> | Original · MP4 · 4.2 MB |
| wikimedia.org | <https://commons.wikimedia.org/wiki/File:Die_Temperaturkurve_der_Erde_(ZDF,_Terra_X)_720p_HD_50FPS.webm> | 240p · VP9 · WebM · 1.4 MB |
| dailymotion | <https://www.dailymotion.com/video/x5kesuj> | 288p · H.264 · MP4 · 10.3 MB |
| khanacademy | <https://www.khanacademy.org/computing/computer-science/cryptography/crypt/v/one-time-pad> | 144p · H.264 · MP4 · 4.7 MB |
| archive.org | <https://archive.org/details/Cops1922> | 480p · Original · MP4 · 156.5 MB |
| 3sat | <https://www.3sat.de/film/ab-18/ab-18---mein-fremdes-ich-100.html> | 270p · H.264 · MP4 · 130.5 MB |
| ted | <https://www.ted.com/talks/candace_parker_how_to_break_down_barriers_and_not_accept_limits> | 180p · H.264 · MP4 · 17.6 MB |

Refused on purpose: a copy-protected page shows the reason and no other source, a live page says that it is live. `BrowserBehaviourTest` covers both without the network.

**New browser, December 30, Android 15 emulator.** All twelve pages offered a video or sound and saved it, and the first 40 seconds of every file decode on a PC. Differences from the table: the MDN page offered the WebM it plays, and on Khan Academy the engine's own lookup now fails, also with yt-dlp on a PC (HTTP 400), so Straw saved the page's file (original MP4, 18.8 MB) after the player had loaded.

This check found that videos saved from HLS lost sound and pictures at every piece: 17.3 of 187 s of sound on Dailymotion and 21.5 of 634 s in the HLS demo. After the fix both lose nothing (SDD 8.7).

## Numbers before the redesign, December 30

| Measure | Value |
|---|---|
| Start of the debug build on the Android 15 emulator, five times | 2.5 to 3.1 s, median 2.6 s |
| Test release, arm64-v8a | 40.0 MB |
| Test release, armeabi-v7a | 37.4 MB |

## Numbers with the new browser, December 30

| Measure | Value |
|---|---|
| Cold start of the release build on the Android 15 emulator until the start page is drawn, six times, from the log | 0.60 to 0.76 s, median 0.66 s. Not yet measured on a phone |
| Test release, arm64-v8a | 41.3 MB |
| Test release, armeabi-v7a | 38.7 MB |

The start before the redesign was measured on a debug build, so the two times cannot be compared.

## Acceptance checks

- [ ] **B01 Launch routes.** Test first launch and upgrade, launcher during a transfer, progress and completion notifications, Quick download, external HTTPS, Android Share, Back and session restoration. Check that no private tabs return after process death.
- [ ] **B02 Navigation.** Open a URL and submit a search. Check favorites, bookmarks, history deletion, back, forward, reload, home, find, desktop view from the menu and from Settings, and popup handling. Create, switch and close tabs. Visit Downloads and return to the same page.
- [ ] **B03 Video actions.** Test the MDN demo before and after playback. Compare long press, full screen and **Menu > Scan for videos**. Check that nothing is announced before that. Rotate and exit full screen. Check that ordinary text selection still works.
- [ ] **B04 Source accuracy.** Use permitted samples with two videos, an embedded player and an overlay. Verify the selected video or an explicit choice. Change pages or tabs during lookup. No stale candidate may appear.
- [ ] **B05 Confirmation.** Test Quick download on and off, single files, multiple qualities, unknown sizes, rename, invalid names, folder cancellation, duplicate filenames and repeated taps. Verify the chosen name and folder survive retry.
- [ ] **B06 Privacy.** Use a test site with disposable session data. Check that normal and private tabs cannot read each other's storage. Close private tabs and restart. Verify no private history, previews or diagnostic URLs remain. Look a video up in a private tab, cancel, and check that `cache/info`, `cache/ytdlp` and the diagnostics did not change. Check the save disclosure and that a confirmed download persists.
- [ ] **B07 Transfers.** Test public MP4, WebM, unprotected HLS and DASH separately. Background the app, interrupt a transfer and retry. Check progress, saved location and playback from Downloads. Compare direct files against source checksums and verify duration and tracks for merged media.
- [ ] **B08 Errors.** Exercise no source, offline, expired URL, denied folder access and restricted media using test fixtures. Check the recovery message, lack of credential forwarding and absence of unintended tasks.
- [ ] **B09 Distribution.** Verify the prerelease workflow before tagging. Check signed APKs and SHA-256 sums. Confirm the GitHub prerelease flag, the stable API, the latest-release redirect, the public download button and Settings > Check now on v0.1.4. Stable users must receive no v0.3.0 update offer.

Record results in [Progress](PROGRESS.md). Do not include credentials or private URLs.
