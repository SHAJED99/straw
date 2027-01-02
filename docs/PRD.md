# Straw — Product Requirements Document

Dec 24, 2026 · Version 0.4 (draft)

This PRD defines how Straw v1.0 behaves: user flows, screens, rules, errors and release criteria. The why and the scope are in [BRD.md](BRD.md); requirement IDs (FR-xx) match the BRD. Testable requirements are in [SRS.md](SRS.md) and the technical design in [SDD.md](SDD.md).

## Product summary

The user taps **Share → Straw** on a video in any app, picks a quality, and the file downloads in the background into the phone's gallery. Everything else (queue, library, player, settings) supports that one flow.

**Product principles**

1. **Share first.** The share flow must work in 3 taps or fewer: Share → Straw → Download.
2. **Privacy.** Straw has no analytics or automatic crash reporting. Browser mode contacts sites and their resources. Submitting a search sends the query to the search provider.
3. **Fail clearly.** Every failure shows a plain-language reason and a next step, never a raw stack trace.
4. **Respect the line.** DRM, private, paywalled and login-only videos are refused, not worked around.

## Users and key user stories

| ID | As a… | I want to… | So that… | FR |
| --- | --- | --- | --- | --- |
| US-01 | User watching a video in another app | share it to Straw and download it | I can watch it offline later | FR-01, FR-03 |
| US-02 | User with a copied link | paste it into Straw | I can download without the share menu | FR-02, FR-15 |
| US-03 | Commuter with limited data | choose a lower quality and see the file size first | I don't waste data or storage | FR-03 |
| US-04 | Music listener | save only the audio as MP3 or M4A | I can listen without video | FR-03 |
| US-05 | Regular user | set a default quality and skip the picker | a pasted link downloads in one tap | FR-03, FR-14 |
| US-06 | User on a weak connection | have downloads continue after the app closes or the network drops | I don't have to start again | FR-05, FR-06 |
| US-07 | Student or social media user | pick several videos from a playlist or a post with several videos | I get them all in one go | FR-12 |
| US-08 | Viewer | find, play, share and delete what I downloaded | I manage my files in one place | FR-07, FR-08, FR-11 |
| US-09 | Viewer in another language | download subtitles with the video | I can follow along | FR-13 |
| US-10 | User whose download failed | understand why and report it easily | I know whether to retry or update | FR-09, FR-10, FR-16 |
| US-11 | User who installed the APK from GitHub | be told when a new Straw version is out and install it from the app | I get fixes without checking GitHub myself | FR-19 |

## Browser and Downloads (FR-20)

The launcher opens browser home after onboarding. Back, Forward, Home, Tabs and Menu form the bottom toolbar. Open Downloads from Menu or the home shortcut. Downloads shows the queue and the completed files in one list, with a floating **Add link** action. Back restores the current page. Straw searches a page only when the user asks: with **Scan for videos** in Menu or a long press on a video. It never announces a find by itself.

Progress and failure notifications open the queue. A completion opens the saved file. The download summary and launcher shortcut offer Add link. Android Share opens the format picker. Opening a supported public HTTPS link with Straw creates a normal tab. HTTP links in the browser open over HTTPS.

**Browser navigation.** Show tab previews with new and close actions. Separate normal and private tabs. The menu gives access to bookmarks, history, find on page, desktop view, sharing, Downloads and Settings. Back exits full screen or a sheet before navigating away. A user can check a transfer and return to the same tab.

**Other files.** Tapping a link to a file that is no video, such as a PDF, a ZIP or an app, shows its name, size and site. **Download** adds it to Downloads, where it can be paused, resumed and retried like a video. Apps come with a warning. In Downloads the **Files** filter shows them, and a tap opens one in another app. Files that a page makes itself, or sends as the answer to a form, cannot be saved yet.

**Appearance.** The browser, its dialogs and the save sheet use the same Material 3 colours as the rest of Straw and follow the Theme setting. Changing the theme keeps open pages. Sites that offer a dark version follow it too. Private pages have their own background colour.

**Save a video**

1. Play a video and long-press it. Choose **Download video**. The full-screen download icon and **Menu > Scan for videos** open the same save flow. Scan remains useful when a site covers its video with custom controls.
2. Prefer the pressed video. When the match is uncertain, list detected sources by host, type and name. Let the user decide. With no certain match, Straw looks up the page itself and shows files and players found on it as alternatives. A page with several videos shows a list. If nothing is available, suggest starting playback or explain the restriction.
3. Show title, thumbnail, duration and file size when available. Offer only supported video qualities and audio formats. A single direct file can show **Original**. Unknown sizes stay unspecified.
4. Let the user edit the filename and choose a permitted folder. **Download** adds one task, even if tapped twice. Quick download never skips this review. Cancel returns to the page without a task.

**Private tabs.** Explain that saved files remain in Downloads and the destination folder. Closing the last private tab clears private browsing data. Screenshots, screen recording and mirroring show a black screen for private tabs unless the user turns on **Show private tabs in screenshots**. Notifications call a video or file from a private tab "Private download". A locked file vault (FR-17) is separate. VPN, remote tab sync and locked file storage are left for separate decisions.

**Reference check.** On Aloha 5.8.1 the sample opened a filename and folder form from both long press and full screen. The media toolbar is also described in [Aloha's Android guide](https://community.alohabrowser.com/knowledge-base/article/how-to-download-videos-5). Quality selection uses Straw's existing picker. See [browser checks](BROWSER-QA.md) for test status.

## User flows

### Main flow: share to download

```mermaid
flowchart TD
    A["User taps Share in another app"] --> B["Picks Straw in the share sheet"]
    B --> C["Straw opens a bottom sheet over the other app<br/>and extracts the first URL from the shared text"]
    C --> E["Fetch video info<br/>(spinner, max 10 s target)"]
    E --> F{"Info fetched?"}
    F -- no --> G["Error message with reason<br/>+ Retry / Copy error log"]
    F -- yes --> I{"More than one video?"}
    I -- yes --> J["Multi-video sheet: select items"] --> K
    I -- no --> K["Format sheet: quality list with sizes,<br/>Video / Audio toggle, subtitles"]
    K --> L["User taps Download"]
    L --> H["Task added to queue"]
    H --> M["Toast: Added to downloads.<br/>Sheet closes, user stays in the other app"]
    M --> N["Foreground service downloads,<br/>progress notification"]
    N --> O["Done notification: tap to play"]
```

Rules for this flow:

- Shared text often contains more than a link ("Watch this! https://…"). Straw uses the **first http/https URL** in the text. No URL found → error E01 at once, without going online. A link where no video can be found also gives E01, after the info fetch.
- The share sheet is a translucent activity: the user does not leave the app they shared from. After **Download**, the sheet closes.
- If the same URL with the same format is already downloaded, show "Already downloaded" with **Open** and **Download again**.
- If the same URL is already in the queue, show "Already in downloads" and do not add it twice. This is a plain notice, not an error. If that download failed, start it again with the format picked now.

### Paste flow

**Downloads > Add link** takes a link. It runs the same steps as the share flow from "Fetch video info" onwards; with Quick download on it skips the format sheet. If clipboard detection is on (FR-15) and the clipboard holds a URL not yet downloaded, Home shows a one-line banner "Download copied link?" with **Get**.

### Engine update flow

- The app checks GitHub for a newer yt-dlp once every 7 days, on app open, only on an unmetered network.
- A newer version shows a banner on Home: "Download engine update available" with **Update**.
- Settings → Download engine shows the current version and **Check for updates**.
- When a download fails with E01, E07 or E99, the error sheet suggests **Update engine** if an update is available, and always after HTTP 403. A successful update retries the download.
- A new install replaces its bundled engine before the first lookup (about 3 MB from GitHub), because sites block old engines. Turning off engine auto-check turns this off; Wi-Fi only is respected.
- Updates download over HTTPS from GitHub Releases and are checksum-verified before use. A failed or corrupt update keeps the current engine.

### App update flow (FR-19)

Straw is only distributed on GitHub Releases, so the app tells users about new versions itself.

- On app open, at most once every 24 hours, Straw asks the GitHub Releases API for the latest release of the Straw repository. Pre-releases and drafts are ignored.
- If its version is higher than the installed one, Home shows a banner: "Straw {version} is available" with **What's new** (release notes) and **Update**. **Later** hides the banner for that version until the next app open after 3 days.
- **Update** downloads the APK that matches the phone's CPU type (arm64-v8a, armeabi-v7a or x86_64) with a progress notification. The Wi-Fi-only setting applies.
- The download is checked against the SHA-256 checksum published in the release. A mismatch deletes the file and shows "The update file is damaged. Try again later."
- After the check passes, Straw opens the Android installer. The first time, Android asks the user to allow Straw to install apps; the sheet explains why before sending them to that setting.
- Android only installs the update if it is signed with the same release key, so a tampered APK cannot replace Straw.
- Settings → Updates shows the installed version, **Check for updates**, and an auto-check switch (on by default).
- Active downloads are not interrupted: if the queue is busy, **Update** asks "Install after downloads finish?" and installs when the queue is empty.

## Screens

Downloads is one list with **In progress** and **Completed**; the Home and Library rows below describe its two parts. Open **Settings** from the browser menu. The share sheet and player open on top.

| Screen | Purpose | Main elements | Empty / special states |
| --- | --- | --- | --- |
| First-launch notice | Get consent to the usage rules | Short text: download only content you own or have permission to save; no DRM or private content. **I agree** button, then once a popup that names the official page | Shown once; app unusable until accepted |
| Share sheet (bottom sheet) | Turn a shared link into a download | Thumbnail, title, channel, duration; Video / Audio toggle; quality list with file size; subtitles row; **Download** | Loading skeleton; error state with reason and actions |
| Multi-video sheet | Pick videos from a playlist, a post with several videos, or a channel | Title ("This post has 3 videos" for posts), count, item list with thumbnail, title, duration and checkbox, **Select all**, one quality choice for all, **Download (n)** | Items load 50 at a time while scrolling; unavailable items greyed out with the reason; channels start with nothing ticked |
| Home | Paste links and watch active downloads | Link field + Paste + Get; clipboard banner; app update and engine update banners; active and queued tasks with progress, pause/resume/cancel | "Share a video from any app to Straw, or paste a link here." |
| Library | Find and manage saved files | Grid/list toggle; thumbnail, file name, size, duration, date; search; sort (newest, oldest, name, size); filter (All, Video, Audio); long-press for multi-select delete/share | "Nothing downloaded yet." Missing files are removed from the list on refresh |
| Player | Play saved files | media_kit player: play/pause, seek, ±10 s, speed 0.5–2×, subtitle on/off, fullscreen, rotate | Audio files show artwork and play in the background with media notification |
| Settings | Defaults and behaviour | See Settings table below | — |
| About | Open-source info | App version, engine version, licence (GPL-3.0), open-source licences list, GitHub link, **Report a problem** (asks which website it was and what the user tapped, shows the whole report, then shares it, copies it or opens GitHub Issues with it prefilled), **Suggest an idea** (asks what Straw should do and how it would help, shows the text, then offers the same three ways), whether this copy is the **official version** | — |

## Feature requirements

### Format selection (FR-03, FR-04)

- **Video tab** lists available heights from highest to lowest (2160p, 1440p, 1080p, 720p, 480p, 360p, 240p, 144p), only those the site offers, each with the estimated file size. Unknown size shows "size unknown". A vertical video is named by its shorter side. If the site does not say the height, the list has one "Original" entry. Clips without sound say "No sound". If only the sound can be saved, the sheet says so.
- Video is saved as **MP4**. For each height Straw picks the video codec in the order H.264, HEVC, VP9, AV1. The row shows the codec when it is not H.264; AV1 is used only when nothing else exists at that height, and its row says "May not play on older phones". **VP9 video is saved as WebM**, because Android can't store VP9 in MP4; its row says "WebM". With the default (up to 1080p) this is rare, because sites like YouTube offer H.264 up to 1080p.
- If the site offers a ready-made file with sound (H.264 + AAC) at the chosen height, Straw downloads that one file and no processing is needed.
- Otherwise the separate video and audio streams are downloaded at the same time and merged into one file without re-encoding (FR-04). The task shows the stage "Merging…", which takes about 15 seconds for a 10-minute 1080p video on a budget phone.
- **Audio tab** offers **M4A** (original AAC audio, no re-encoding, fastest) and **MP3** (converted at 192 kbps; about 30 seconds for a 10-minute track on a budget phone). If the site has only Opus audio, M4A is converted to AAC 128 kbps and the row says "Converting". The same applies to the audio of a merged video.
- Default selection: the user's default from Settings; first-time default is **best up to 1080p, MP4**.
- **Quick download** (Settings, off by default): skips the format sheet for a link pasted with **Add link** and uses the default format. Sharing and the browser always ask. If the default height is not available, use the next lower one.

### Download queue (FR-05, FR-06)

Task states:

```mermaid
stateDiagram-v2
    [*] --> Queued
    Queued --> Downloading : slot free and network OK
    Downloading --> Processing : merge or convert needed
    Downloading --> Completed : no processing needed
    Processing --> Completed
    Downloading --> Paused : user pauses
    Paused --> Queued : user resumes
    Downloading --> WaitingForNetwork : network lost or Wi-Fi-only
    WaitingForNetwork --> Queued : network back
    Downloading --> Failed : error
    Processing --> Failed : error
    Failed --> Queued : user taps Retry
    Failed --> Cancelled : user removes
    Downloading --> Queued : Android time limit or app restart
    Processing --> Queued : Android time limit or app restart
    WaitingForNetwork --> Cancelled : user cancels
    Queued --> Cancelled : user cancels
    Downloading --> Cancelled : user cancels
    Paused --> Cancelled : user cancels
    Completed --> [*]
    Cancelled --> [*]
```

- Parallel downloads: default **2**, setting 1–5. Others wait as Queued, first in first out.
- Downloads run in a foreground service with one summary notification ("Downloading 2 of 5") plus per-task progress: %, speed, time left. The service stops when the queue is empty.
- Pause keeps partial files; resume continues from the last byte where the site allows, otherwise restarts that file.
- Network loss: tasks move to Waiting for network and resume automatically when the network returns. Failed network retries: 3 attempts with back-off (5 s, 30 s, 2 min) before Failed.
- After a phone reboot or the app being killed, unfinished tasks are restored to Queued and resume automatically.
- Cancel deletes partial files and removes the task. Completed tasks move from In progress to Completed.
- Before starting, check free space against the estimated size × 2.1: every file is finished in Straw's private folder and then copied into place, so it briefly needs room twice. Not enough → error E06 with the amount to free.

### Download pipeline (FR-04, FR-05)

How one task runs, from the queue to the saved file. Five rules keep it fast without breaking resume:

1. **Parallel parts.** Video and audio streams download at the same time, and up to 4 fragments of each stream download at once.
2. **Skip processing when possible.** A ready-made file with sound is used when it matches the chosen quality; M4A audio is saved as it is. Only MP3 (and Opus-only sites) need real conversion.
3. **Finish privately, then copy.** The merged or converted file is built in Straw's private folder and then copied into Movies/Straw or Music/Straw (about half a second for 300 MB), hidden from other apps until the copy is complete. Android's muxer writes in many small pieces, which is ten times slower straight into a gallery file.
4. **Delete parts at once.** Downloaded parts are deleted as soon as the merged or converted file is built, before the copy, so the extra space is needed only for seconds.
5. **Multi-connection downloads for direct file links only.** Plain links to a video file use several connections (aria2c). Sites with their own extractor use yt-dlp's downloader, because they tend to slow down or block multi-connection downloads.

Straw does not convert while downloading: if the connection dropped, the download would start again from 0%. Downloading first and processing afterwards keeps pause, resume and network recovery working.

```mermaid
flowchart TD
    A([Task starts]) --> B[Read video info<br/>reuse the info from the share sheet if under 30 min old]
    B --> C{Live or DRM?}
    C -- yes --> X1[Failed: E11 or E03]
    C -- no --> D{Free space ≥ estimate × 2.1?}
    D -- no --> X2[Failed: E06]
    D -- yes --> E{What was chosen?}

    E -- Video --> V1{Ready-made file with sound<br/>at this quality?}
    V1 -- yes --> V2[Download one file<br/>4 fragments at a time]
    V1 -- no --> V3[Download video and audio<br/>at the same time, 4 fragments each]
    V3 --> V4[Merging…: both streams copied<br/>into one MP4 or WebM, no re-encoding<br/>Opus audio converted to AAC for MP4]

    E -- Audio --> A1[Download the audio stream only]
    A1 --> A2{Format?}
    A2 -- M4A, site has AAC --> A3[Save as it is]
    A2 -- M4A, site has only Opus --> A4[Converting…: AAC 128 kbps]
    A2 -- MP3 --> A5[Converting…: MP3 192 kbps]

    E -- Direct file link --> D1[aria2c downloads it<br/>over several connections]

    V2 --> S
    V4 --> S
    A3 --> S
    A4 --> S
    A5 --> S
    D1 --> S
    S[Saving: file copied into the gallery folder<br/>and made visible; work files deleted] --> Z([Completed: notification])

    V2 & V3 & A1 & D1 -. network lost .-> W[Waiting for network]
    W -. network back .-> R[Resume from where it stopped]
```

### Storage and file naming (FR-07)

- Video saved to **Movies/Straw**, audio to **Music/Straw**, through MediaStore so files appear in the gallery and music apps.
- Other files from the browser go to the phone's **Download** folder, with the name the site gives them. That folder cannot be changed.
- Settings lets the user choose a different folder through the system folder picker (Storage Access Framework).
- File name: `{title}.{ext}` with characters not allowed in file names removed and the title cut to 120 characters. A name clash adds ` (2)`, ` (3)`, …
- Subtitles are saved beside the video as `.srt` files with the same name plus the language (`My video.en.srt`); most players load them automatically. Nothing is embedded inside files, and audio files get no cover art in v1.0; the library and player show the saved thumbnail.
- Android 8–9: ask for storage permission on the first download. Android 10+: no storage permission needed.
- Android 13+: ask for notification permission on the first download; if refused, downloads still run and the user is told progress shows only in the app.

### Multi-video links (FR-12)

A link can hold more than one video. Straw handles all of these with the same Multi-video sheet:

| Link | Example | Behaviour |
| --- | --- | --- |
| Playlist | A course or music playlist | All downloadable items ticked |
| Post with several videos | Instagram carousel, a post on X with 2–4 videos, Reddit gallery, Facebook album | Title "This post has 3 videos"; all ticked; thumbnails so the user can tell them apart |
| Channel or profile | A whole channel or profile | Nothing ticked, so nobody starts thousands of downloads by accident |
| List with one video | A playlist with a single item, a carousel with one video | Sheet skipped; the format sheet opens for that video |
| Video link inside a playlist | A video opened from a playlist | Only that video |

- Only videos are listed; photos in a post are left out.
- Private, removed or DRM-protected items are greyed out with the reason and can't be ticked.
- One quality choice applies to all selected items; items without that quality use the next lower one, or the lowest offered if none is lower.
- Each item becomes its own task. The library groups nothing; items are normal files.

### Subtitles (FR-13)

- The format sheet shows a **Subtitles** row only when the site offers subtitles: languages listed by name, uploaded subtitles first, auto-generated marked "(auto)".
- Default: none selected; Settings can set a preferred language that is pre-selected when available.

### Library (FR-08)

- Lists only files downloaded by Straw, from the local database.
- Actions per file: Play, Share (Android share sheet with the file), Open with…, Delete (asks to confirm; deletes the file from storage), Info (source URL, format, size, date).
- **Copy source link** in Info, so the user can open the original page.

### Settings (FR-14)

| Setting | Options | Default |
| --- | --- | --- |
| Default format | Video / Audio | Video |
| Default video quality | Best, 2160p … 144p ("up to") | Up to 1080p |
| Default audio format | M4A / MP3 | M4A |
| Quick download | On / Off | Off |
| Download folder (video, audio) | Folder picker | Movies/Straw, Music/Straw |
| Wi-Fi only | On / Off | Off |
| Parallel downloads | 1–5 | 2 |
| Preferred subtitle language | None or a language | None |
| Clipboard link detection | On / Off | Off (on Android 12+ every clipboard read shows a system message) |
| Theme | System / Light / Dark | System |
| Show private tabs in screenshots | On / Off | Off |
| Desktop site | On / Off; the browser menu changes it for one tab | Off |
| Block ads and trackers | On / Off; also pop-up ads. The browser menu allows ads on one site | On |
| Download engine | Version, Check for updates, auto-check on/off | Auto-check on |
| App updates | Installed version, Check for updates, auto-check on/off | Auto-check on |
| About | Opens About screen | — |

## Error messages (FR-09)

Every error shows the message below, the action buttons, and **Copy error log** (copies app version, engine version, Android version, URL domain and the raw error; never full URLs of other downloads).

| Code | When | Message shown | Actions |
| --- | --- | --- | --- |
| E01 | No http/https link in the shared text, or no video found at the link (site not supported, page has no video, or the site changed and the engine needs an update) | "Straw can't download from this link." | Update engine (if available), Copy log |
| E02 | Private video or login required | "This video is private or needs a login. Straw only downloads public videos." | — |
| E03 | DRM-protected | "This video is copy-protected (DRM) and can't be downloaded." | — |
| E04 | Geo-blocked | "This video isn't available in your country." | — |
| E05 | No network | "No internet connection. The download will start when you're back online." | Task waits |
| E06 | Not enough storage | "Not enough space. Free up {size} and try again." | Retry |
| E07 | Video removed or unavailable | "This video is no longer available." | Update engine (if available) |
| E08 | Age-restricted, needs login | "This video is age-restricted and needs a login, which Straw doesn't support." | — |
| E09 | Rate-limited by the site (HTTP 429) | "The site is limiting downloads. Try again in a few minutes." | Retry |
| E10 | Merge or conversion failed | "The download finished but the file couldn't be processed." | Retry, Copy log |
| E11 | Live stream in progress | "Live streams can't be downloaded until they end." | — |
| E12 | Browser source mismatch | "The site returned a different video or an unverified source. Nothing was downloaded." | Back to video |
| E99 | Anything else | "Something went wrong." | Retry, Update engine (if available), Copy log, Report a problem |

## Data model and Flutter–native interface

Stored on the device only. Download tasks are kept by the native layer so downloads continue while the app is closed; the library, settings and app update state are kept by the Flutter layer. Every entity, field, type, channel method and class is defined in [SDD.md](SDD.md) (sections 2.2, 5, 6.4 and 7.3). Shared text arrives through an `ACTION_SEND` text/plain intent.

## Release criteria for v1.0

- [ ] All Must requirements (FR-01 to FR-10, FR-12 and FR-19) pass the acceptance criteria in the BRD and the rules in this PRD.
- [ ] 90% or more of downloads succeed on the launch test set (YouTube, Facebook, Instagram, TikTok, X, Reddit, Vimeo, Dailymotion, Twitch, SoundCloud).
- [ ] Tested on real devices running Android 8, 10, 13 and 15 or later, including at least one Xiaomi and one Samsung phone.
- [ ] Downloads survive app close, network loss and phone reboot.
- [ ] Each per-ABI APK is under 60 MB; cold start under 2 s on a mid-range phone.
- [ ] No open crash or data-loss bug.
- [ ] TalkBack can complete the share-to-download flow.
- [ ] About screen lists all open-source licences; README, privacy policy and contribution guide published.
- [ ] Signed APKs (one per CPU type) and SHA-256 checksums on GitHub Releases, built by GitHub Actions from the version tag.
- [ ] Updating from a test release to the next one through the in-app flow works on Android 8 and on 15 or later.

## Out of scope for v1.0

The scope excludes accounts or cookies for login-only videos, live stream recording, picture-in-picture, video editing, iOS/desktop, and any app store (Google Play, F-Droid, IzzyOnDroid). Should items (FR-11 and FR-13 to FR-16) may slip to v1.1; the Could item (FR-17) is planned for v1.1 or later. Straw is English only.

## Open questions

- [x] MKV fallback or always MP4: always MP4, with the codec order above. Decided 2026-12-24. Changed the same day: VP9 video is saved as WebM (no FFmpeg, SDD D-11).
- [x] Share sheet after **Download**: closes right away; progress shows in the notification and on Home. Decided 2026-12-24.
- [x] Multi-video posts in v1.0: yes, FR-12 is a Must. Decided 2026-12-24.
