# Straw — Software Requirements Specification

Dec 24, 2026 · Version 0.3 (draft)

## 1. Introduction

### 1.1 Purpose

This SRS states the testable software requirements for Straw v1.0, an Android video downloader. It is written for the developers who build Straw and the testers who verify it. Every requirement has an ID, a verification method and a link back to the business requirements.

### 1.2 Scope

Straw receives a video link shared from another Android app (or pasted), lets the user pick a format, downloads the media in the background with yt-dlp, joins or converts it with Android's media tools, and saves it to device storage. It includes a download queue, a library, a player, in-app updates of the download engine and of the app itself. It is free, open source (GPL-3.0-or-later) and distributed only through GitHub Releases.

### 1.3 Related documents

| Document | Role |
| --- | --- |
| [BRD.md](BRD.md) | Business goals, scope, decisions; source of FR-xx IDs |
| [PRD.md](PRD.md) | Product behaviour: flows, screens, settings defaults, error messages, release criteria |
| SRS.md (this document) | Testable software requirements, interfaces, constraints |
| [SDD.md](SDD.md) | Software design: classes, functions, data types, algorithms and the full Flutter–native contract |

When this SRS and the PRD disagree on user-facing wording or layout, the PRD wins. When they disagree on technical behaviour, this SRS wins.

### 1.4 Definitions

| Term | Meaning |
| --- | --- |
| Engine | yt-dlp running on the embedded Python runtime, packaged by the youtubedl-android library, together with aria2c |
| Media step | Straw's own code that joins video and audio (Android MediaMuxer) and converts audio (LAME for MP3, MediaCodec for AAC); no FFmpeg |
| Task | One download job: one media item in one chosen format |
| Terminal state | Task state Completed or Cancelled |
| ABI | CPU type of the phone: arm64-v8a, armeabi-v7a or x86_64 |
| Unmetered network | A network Android reports as `NOT_METERED` (usually Wi-Fi) |
| Release asset | A file attached to a GitHub Release |

### 1.5 Requirement format

Each requirement is written as "The system shall …" and has:

- **ID** `SRS-<AREA>-<nn>`. IDs are never reused; a removed requirement is marked *Deleted*.
- **Priority** inherited from the BRD requirement it traces to: Must, Should or Could. **Won't** marks a behaviour v1.0 deliberately leaves out.
- **Verification**: **T** test (automated or manual), **D** demonstration on a device, **I** inspection of code, config or release, **A** analysis or measurement.

## 2. Overall description

### 2.1 Product context

```mermaid
flowchart LR
    User(["User"])
    Other["Other Android apps<br/>(share a link)"]
    subgraph Straw["Straw app"]
        FL["Flutter UI and logic"]
        NA["Native layer<br/>engine, media step, download service"]
    end
    Sites["Video sites"]
    GH["GitHub<br/>Straw releases, yt-dlp releases, Issues"]
    OS["Android system<br/>MediaStore, notifications,<br/>package installer"]

    User --> FL
    Other -->|"ACTION_SEND text/plain"| FL
    FL <-->|"platform channels"| NA
    NA -->|"HTTPS / HTTP media"| Sites
    FL -->|"HTTPS: app update check,<br/>issue links"| GH
    NA -->|"HTTPS: engine update"| GH
    NA --> OS
    FL --> OS
```

Straw has no server of its own. Downloader traffic goes to the requested media site and GitHub. Browser traffic is defined in SRS-COM-03.

### 2.2 Product functions

1. Receive or paste a link and fetch video information.
2. Choose quality, format and subtitles; select items from playlists and multi-video posts.
3. Download, merge and convert in the background with a persistent queue.
4. Save files to shared storage and list them in a library.
5. Play saved files.
6. Update the engine and the app from GitHub.
7. Show clear errors, licences and a way to report problems.

### 2.3 User classes

| Class | Description | Notes |
| --- | --- | --- |
| End user | Anyone who installs the APK | No account; may use TalkBack or large text |
| Tester | Runs release checks on the launch test set | Uses the "Copy error log" output |
| Maintainer | Publishes releases on GitHub | Holds the release signing key |

### 2.4 Operating environment

| Item | Requirement |
| --- | --- |
| Android | 8.0 (API 26) to 16 (API 36) |
| ABIs | arm64-v8a, armeabi-v7a, x86_64 (one APK per ABI) |
| Minimum free RAM | Not specified; tested on 2 GB RAM phones |
| Reference mid-range phone | 4 GB RAM, Snapdragon 680-class or MediaTek Helio G88-class chip, Android 13 or later; used for SRS-NFR-01, 02 and 04 |
| Google Play services | Not required and not used |
| Network | Any; Wi-Fi-only setting available |

### 2.5 Design and implementation constraints

| ID | Constraint |
| --- | --- |
| C-01 | UI and app logic in Flutter (stable channel) and Dart; Android-specific code in Kotlin. |
| C-02 | Extraction and download through the youtubedl-android library (yt-dlp, Python, aria2c). No FFmpeg: joining and converting use Android's media APIs, LAME and libopus (SDD D-11). |
| C-09 | The download queue is stored and run by the native layer so it works while no Flutter engine is running; the design is in the SDD. |
| C-03 | All dependencies must be open source with GPL-3.0-compatible licences. No proprietary SDKs, no Google Play services, no Firebase. |
| C-04 | No analytics, crash reporting, advertising or tracking code of any kind. |
| C-05 | Distribution only through GitHub Releases. |
| C-06 | The app must never implement DRM circumvention, paywall or login bypass, or region-lock bypass. |
| C-07 | minSdk 26; targetSdk the latest stable API level at release time. |
| C-08 | Android 14+ requires a declared foreground service type; Android 15+ limits `dataSync` foreground services to 6 hours per 24 hours. |

### 2.6 Assumptions and dependencies

- yt-dlp keeps supporting the launch test set sites; breakages are fixed upstream and delivered through engine updates.
- The GitHub REST API stays available without authentication at 60 requests per hour per IP.
- Users can enable "Install unknown apps" for their browser (first install) and for Straw (updates).

## 3. External interface requirements

### 3.1 User interface

| ID | Requirement | Verification | Trace |
| --- | --- | --- | --- |
| SRS-UI-01 | The system shall follow Material 3 and support light, dark and system themes. This includes the native browser and its sheets. | D | FR-14 |
| SRS-UI-02 | Downloads shall show In progress and Completed in one list and provide Add link. The browser menu shall provide Settings. The share sheet and player open above it. Browser navigation follows SRS-BRW-02. | D | PRD Screens |
| SRS-UI-03 | All interactive elements shall have a touch target of at least 48 × 48 dp and a TalkBack label. In the two lines of the browser's bottom bar, targets are at least 48 dp wide and 40 dp high, because the owner chose a lower bar. | I, T | BRD NFR Accessibility |
| SRS-UI-04 | All screens shall stay usable, with no clipped or overlapping text, at system font scale 200%. | D | BRD NFR Accessibility |
| SRS-UI-05 | All user-visible strings shall come from one English localisation file (ARB), not be written in code, so wording is kept in one place. | I | — |
| SRS-UI-06 | The system shall support portrait on all screens and landscape in the player. | D | FR-11 |

Screen content and wording are defined in the PRD.

### 3.2 Software interfaces

| ID | Interface | Use | Requirement |
| --- | --- | --- | --- |
| SRS-SW-01 | Android `ACTION_SEND` intent | Receive shared links | The system shall declare an intent filter for `ACTION_SEND` with MIME type `text/plain` on the share activity. |
| SRS-SW-02 | youtubedl-android | Info, download, merge, convert, engine update | The system shall call the engine only from the native layer, off the main thread. |
| SRS-SW-03 | MediaStore (API 29+) | Save to Movies/Straw, Music/Straw | See SRS-STO. |
| SRS-SW-04 | Storage Access Framework | Custom download folder | The system shall use `ACTION_OPEN_DOCUMENT_TREE` and persist the URI permission. |
| SRS-SW-05 | WorkManager + foreground service | Background downloads | Foreground service type `dataSync`; see SRS-DL. |
| SRS-SW-06 | PackageInstaller | App updates | See SRS-UPD. |
| SRS-SW-07 | GitHub REST API | App update check | `GET https://api.github.com/repos/SHAJED99/straw/releases/latest` |
| SRS-SW-08 | GitHub Releases of yt-dlp | Engine update | Stable channel releases, verified with the published `SHA2-256SUMS`. |
| SRS-SW-09 | GitHub new-issue URL | Report a problem, Suggest an idea | `https://github.com/SHAJED99/straw/issues/new?title=…&body=…` opened in the user's browser. |

The repository is `SHAJED99/straw`, passed at build time as `STRAW_REPO` so a fork can point at its own repository.

### 3.3 Flutter–native interface

The full contract (every method, class, field and type) is defined in [SDD.md section 5](SDD.md#5-flutternative-contract-pigeon) and generated with Pigeon. The minimum it must provide:

| ID | Channel | Name | Input | Output / behaviour |
| --- | --- | --- | --- | --- |
| SRS-IF-01 | Method | `getInfo`, `getEntries` | url; offset and limit for entries | Single video or multi-video info: id, title, uploader, duration, thumbnail URL, isLive, hasDrm, video and audio options with estimated sizes, subtitles (lang, name, isAuto); for lists, entries in pages with an unavailable reason per entry |
| SRS-IF-02 | Method | `enqueue` | list of requests: url, normalised url, format choice (kind, max height, audio format), subtitle langs | Task ids |
| SRS-IF-03 | Method | `pause`, `resume`, `cancel`, `retry`, `remove`, `listTasks`, `findActiveTask`, `takeCompletedTasks`, `ackImported` | task id(s) or url | Result or error |
| SRS-IF-04 | Method | `engineState`, `checkEngineUpdate`, `updateEngine` | force flag | Engine version and update state |
| SRS-IF-05 | Method | `downloadUpdateApk`, `installApk` | asset url, expected SHA-256; path | Verified APK path; starts a PackageInstaller session or schedules it for when the queue is idle |
| SRS-IF-06 | Event | `taskEvents` | — | Stream of {taskId, status, stage, percent, downloadedBytes, totalBytes, speedBps, etaSec, errorCode} |

| ID | Requirement | Verification |
| --- | --- | --- |
| SRS-IF-07 | Every method shall return either a result or a structured error with one of the error codes in section 4.13; no raw exception shall reach the UI. | T |
| SRS-IF-08 | `taskEvents` shall emit at most one progress event per task every 500 ms, and always emit every status change. | T |
| SRS-IF-09 | `getInfo` shall fail with a timeout error after 30 s. | T |

### 3.4 Communications interfaces

| ID | Requirement | Verification |
| --- | --- | --- |
| SRS-COM-01 | All network requests made by Straw's own code (GitHub API, app and engine updates) shall use HTTPS; cleartext shall be disabled in the network security config. | I |
| SRS-COM-02 | Media downloads shall use whatever protocol the video site serves, through the engine. | I |
| SRS-COM-03 | The downloader shall contact only the requested media service and GitHub update hosts. User-directed browsing also permits HTTPS page resources and submitted search queries. Opening the downloader shall not preload browser pages. | A (traffic capture) |
| SRS-COM-04 | Requests to GitHub shall send a generic `User-Agent` (`Straw/<version>`) and no device or user identifiers. | I |

### 3.5 Android permissions

| Permission | When | Why |
| --- | --- | --- |
| `INTERNET`, `ACCESS_NETWORK_STATE` | Always | Downloads, update checks, network-aware queue |
| `FOREGROUND_SERVICE`, `FOREGROUND_SERVICE_DATA_SYNC` | Always | Background downloads (Android 14+ type) |
| `POST_NOTIFICATIONS` | Android 13+, requested at first download | Progress and completion notifications |
| `WRITE_EXTERNAL_STORAGE`, `READ_EXTERNAL_STORAGE` (`maxSdkVersion=28`) | Android 8–9, requested at first download | Save to public folders before scoped storage |
| `FOREGROUND_SERVICE_MEDIA_PLAYBACK` | Always | Sound goes on in the background while the player is used |
| `REQUEST_INSTALL_PACKAGES` | Always declared; user grants per app in Settings | In-app updates |
| `RECEIVE_BOOT_COMPLETED`, `WAKE_LOCK` | Declared by WorkManager | Resume queue after reboot |

| ID | Requirement | Verification |
| --- | --- | --- |
| SRS-PERM-01 | The system shall declare no permissions beyond the table above. | I |
| SRS-PERM-02 | The system shall request runtime permissions only at the moment they are first needed, with a short explanation first. | D |
| SRS-PERM-03 | If notification permission is refused, downloads shall still run and Home shall show progress. | T |

## 4. Functional requirements

### 4.1 First launch (BRD Legal)

| ID | Requirement | Pri. | Ver. |
| --- | --- | --- | --- |
| SRS-ONB-01 | On first launch the system shall show the usage notice and block every other feature, including the share sheet, until the user accepts. | Must | T |
| SRS-ONB-02 | The system shall store the accepted notice version; if a release changes the notice version, the notice shall be shown again. | Must | T |

### 4.2 Link input (FR-01, FR-02, FR-15)

| ID | Requirement | Pri. | Ver. |
| --- | --- | --- | --- |
| SRS-INP-01 | The system shall appear in the Android share sheet for `text/plain` shares (SRS-SW-01). | Must | D |
| SRS-INP-02 | The system shall take the first `http://` or `https://` URL found in `EXTRA_TEXT`; if none is found it shall show error E01. | Must | T |
| SRS-INP-03 | The share activity shall open as a bottom sheet over the sending app, shall not open the main navigation, and shall close after a task is queued or the sheet is dismissed. | Must | D |
| SRS-INP-04 | The Home screen shall accept a pasted URL and run the same steps as SRS-INP-02 onwards. | Must | T |
| SRS-INP-05 | When clipboard detection is on (off by default) and Home comes to the foreground, the system shall read the clipboard once and, if it holds a URL that is not in history and not dismissed, show the "Download copied link?" banner. | Should | T |
| SRS-INP-06 | URLs shall be compared after normalisation: lower-case scheme and host, fragment removed unless it is a route starting with `/` or `!`, and the query parameters `utm_*`, `si` and `feature` removed. | Must | T |
| SRS-INP-07 | If a normalised URL with the same format already has a Completed task whose file still exists, the system shall offer **Open** and **Download again** instead of queuing. | Must | T |
| SRS-INP-08 | If a normalised URL is already in a queued, running, paused or waiting task, the system shall not queue it again and shall say so in a neutral notice, not an error. | Must | T |
| SRS-INP-09 | If a normalised URL belongs to a Failed task, adding it again shall restart that task with the newly chosen format; parts of another format shall not be reused. | Must | T |
| SRS-INP-10 | On user request, Straw Browser shall look up the video of the open HTTPS page and list other media sources found on it. Selecting a source shall show available formats before queuing, even with Quick download enabled. | Should | D |

### 4.3 Video information and multi-video links (FR-01, FR-03, FR-12)

| ID | Requirement | Pri. | Ver. |
| --- | --- | --- | --- |
| SRS-INF-01 | The system shall fetch info through `getInfo` without downloading media and show a loading state until it returns or times out (SRS-IF-09). | Must | T |
| SRS-INF-02 | For a single video the system shall show thumbnail, title, uploader, duration and the format choices. | Must | D |
| SRS-INF-03 | If `hasDrm` is true for the item, or for every format, the system shall show E03 and offer no download. | Must | T |
| SRS-INF-04 | If `isLive` is true the system shall show E11 and offer no download. | Must | T |
| SRS-INF-05 | When a link holds more than one video (a playlist, or a post with several videos), the system shall show the multi-video sheet with every downloadable item selected, loading items in pages of 50 as the user scrolls. | Must | T |
| SRS-INF-06 | A video URL that also names a playlist shall be treated as a single video. | Must | T |
| SRS-INF-07 | For a channel or profile link, the multi-video sheet shall start with no item selected. | Must | T |
| SRS-INF-08 | If a multi-video link holds exactly one downloadable video, the system shall skip the multi-video sheet and show the format sheet for that video. | Must | T |
| SRS-INF-09 | Items that are private, removed or DRM-protected shall be shown greyed out with their reason and shall not be selectable. Only videos are listed; photos in a post are not. | Must | T |

### 4.4 Format selection (FR-03, FR-04)

| ID | Requirement | Pri. | Ver. |
| --- | --- | --- | --- |
| SRS-FMT-01 | The video list shall show each distinct height the site offers, highest first (for vertical video, the shorter side; one "Original" entry if the site gives no size), with an estimated size equal to the video stream size plus the best matching audio size; if neither size is known it shall show "size unknown". A video the site offers without sound shall be marked "No sound". | Must | T |
| SRS-FMT-02 | Video output shall be MP4, except that VP9 video shall be saved as WebM. For each height the video codec shall be chosen in the order H.264, HEVC, VP9, AV1, using AV1 only where the phone can store it in MP4; the row shall show the codec when it is not H.264, and the container when it is WebM. | Must | T |
| SRS-FMT-03 | When video and audio are separate streams, the system shall merge them into one file without re-encoding. | Must | T |
| SRS-FMT-04 | Audio M4A shall be saved without re-encoding; audio MP3 shall be encoded at 192 kbps CBR. Surround sound that has to be converted becomes stereo. | Must | T |
| SRS-FMT-05 | The default format from Settings shall be pre-selected; the first-run default is best video up to 1080p, MP4. | Must | T |
| SRS-FMT-06 | With Quick download on, the system shall skip the format sheet for a pasted link and queue the default format (shared links and the browser always ask); if the default height is missing it shall use the next lower available height, or the lowest offered if none is lower. | Must | T |
| SRS-FMT-07 | Opus or Vorbis audio shall never be stored in MP4 or M4A. When M4A is chosen, or a video is merged, and the site offers no AAC audio, the system shall convert the audio to AAC at 128 kbps and show the stage "Converting". | Must | T |
| SRS-FMT-08 | When the site offers a single file that already holds H.264 video and AAC audio at the chosen height, the system shall download that file instead of separate streams, so no processing is needed. | Must | T |
| SRS-FMT-09 | AV1 shall be chosen only when no H.264, HEVC or VP9 format exists at that height, and the row shall say "May not play on older phones". | Must | T |

### 4.5 Download execution and queue (FR-05, FR-06)

Task states and allowed transitions are those in the PRD state diagram.

| ID | Requirement | Pri. | Ver. |
| --- | --- | --- | --- |
| SRS-DL-01 | The system shall run downloads in a foreground service of type `dataSync`, scheduled through WorkManager, so they continue with the app closed. | Must | D |
| SRS-DL-02 | The system shall run at most N tasks at once (N = Parallel downloads setting, 1–5, default 2) and start Queued tasks first in, first out. | Must | T |
| SRS-DL-03 | The system shall reject any state change not in the PRD state diagram. | Must | T |
| SRS-DL-04 | The system shall show one summary notification ("Downloading x of y") and one progress notification per active task with percent, speed and time left, updated at most once per second. | Must | D |
| SRS-DL-05 | Pause shall keep partial files; resume shall continue from the partial file when the server supports range requests and restart the file otherwise. | Must | T |
| SRS-DL-06 | On network loss the system shall move active tasks to WaitingForNetwork and move them back to Queued when a suitable network returns. | Must | T |
| SRS-DL-07 | Network errors, including a connection dropped during the transfer, shall be retried 3 times with waits of 5 s, 30 s and 2 min before the task becomes Failed. | Must | T |
| SRS-DL-08 | With Wi-Fi only on, tasks shall start only on an unmetered network, and active tasks shall move to WaitingForNetwork when the network becomes metered. | Should | T |
| SRS-DL-09 | Task state shall be persisted on every status change; after process death or reboot, Downloading, Processing and WaitingForNetwork tasks shall be restored to Queued, Queued, Paused and Failed tasks shall keep their state, and the queue shall resume. A download started after the app was killed shall not wait for the interrupted worker's retry delay. | Must | T |
| SRS-DL-10 | Before starting a task the system shall check that free space is at least the estimated size × 2.1 (the parts plus the finished file or its copy), and fail with E06 otherwise, saying how much space to free. | Must | T |
| SRS-DL-11 | Partial downloads shall be kept in app-private storage. A file in the final location shall be hidden from other apps until it is complete (MediaStore `IS_PENDING`, or a hidden temporary name on Android 8–9), and hidden leftovers shall be deleted at the next app start. | Must | I, T |
| SRS-DL-12 | Cancel shall stop the task and delete its partial and temporary files within 5 s. | Must | T |
| SRS-DL-13 | When Android stops background downloads for its time limit (Android 15+), the system shall save progress, move active tasks to Queued without losing downloaded data, and post a notification "Downloads paused by Android's time limit. Open Straw to continue."; the queue shall resume when the user opens Straw. | Must | T |
| SRS-DL-14 | The foreground service shall stop within 10 s of the queue having no active or Queued tasks. | Must | T |
| SRS-DL-15 | On completion the system shall post a notification that opens the file in the player. A notification shall never show a download's full address. | Must | D |
| SRS-DL-16 | When video and audio are separate streams, the system shall download them at the same time. | Must | T |
| SRS-DL-17 | For sites that serve media in fragments, the system shall download up to 4 fragments of each stream at once. | Must | T |
| SRS-DL-18 | Merged and converted output shall be built in Straw's private folder and then copied into its final location, which stays hidden from other apps until the copy is complete. | Must | I, T |
| SRS-DL-19 | Downloaded parts shall be deleted as soon as the final file is saved. Parts of a Failed task shall be kept so Retry does not download them again, and deleted on Cancel or Remove. | Must | T |
| SRS-DL-20 | A multi-connection downloader (aria2c) shall be used only for direct file links (no site-specific extractor); all other sites shall use yt-dlp's own downloader. | Should | T |
| SRS-DL-21 | On low-RAM phones (Android low-RAM flag or under 3 GB RAM) the parts of a task shall be downloaded one after the other. | Must | T |
| SRS-DL-22 | Video information fetched for the format sheet shall be reused when the download starts if it is under 30 minutes old, so the page is read only once. | Should | T |
| SRS-DL-23 | When a site refuses the chosen file before any of it arrives, the system shall try another copy of the same quality, file type and sound before the task becomes Failed. | Should | T |

### 4.6 Storage (FR-07)

| ID | Requirement | Pri. | Ver. |
| --- | --- | --- | --- |
| SRS-STO-01 | On API 29+, the system shall save through MediaStore with `RELATIVE_PATH` `Movies/Straw` (video) or `Music/Straw` (audio), marking the item `IS_PENDING` until the write finishes. | Must | T |
| SRS-STO-02 | On API 26–28, the system shall save to the public Movies/Straw or Music/Straw folder and register the file with the media scanner. | Must | T |
| SRS-STO-03 | If a custom folder is set, the system shall save there through the persisted SAF permission; if the permission is lost, it shall save to the default folder and tell the user. | Should | T |
| SRS-STO-04 | File names shall be `{title}.{ext}`, with control characters and `\ / : * ? " < > |` removed, leading and trailing spaces and dots trimmed, and the title cut to 120 characters and 200 bytes; on a clash ` (2)`, ` (3)`, … shall be added before the extension. An empty title shall become the video id, cleaned by the same rules, or `download`. A name shall never lead out of its folder. | Must | T |
| SRS-STO-05 | Chosen subtitles shall be saved beside the video as `.srt` files with the same base name plus the language code (`name.en.srt`), converted from WebVTT when the site offers no SRT. | Should | T |
| SRS-STO-06 | Cover art shall not be embedded in saved files in v1.0 (Straw has no FFmpeg, SDD D-11); the library and player show the saved thumbnail instead. | Won't | I |

| SRS-STO-07 | A file that is no video shall be saved unchanged in the public `Download` folder, under the name shown to the user. Custom folders do not apply. | Must | T |

### 4.7 Library (FR-08)

| ID | Requirement | Pri. | Ver. |
| --- | --- | --- | --- |
| SRS-LIB-01 | The library shall list only files recorded in the local database as downloaded by Straw. | Must | T |
| SRS-LIB-02 | When the library opens or is refreshed, the system shall remove records whose file no longer exists. | Must | T |
| SRS-LIB-03 | The library shall show each file by its saved name without the extension, and support case-insensitive search of file names and original titles, sorting (newest, oldest, name, size) and filtering (All, Video, Audio). | Must | T |
| SRS-LIB-04 | Delete shall ask for confirmation, then delete the file from storage and its record; multi-select delete shall do the same for each selected file. | Must | T |
| SRS-LIB-05 | Share shall send the file's content URI to the Android share sheet with read permission granted. | Must | D |
| SRS-LIB-06 | Info shall show source URL, format, size and date, with **Copy source link**. | Must | D |

### 4.8 Player (FR-11)

| ID | Requirement | Pri. | Ver. |
| --- | --- | --- | --- |
| SRS-PLY-01 | The player shall play MP4, MKV, WebM, M4A and MP3 files with play/pause, seek, ±10 s and speed 0.5–2.0× in 0.25 steps. | Should | T |
| SRS-PLY-02 | The player shall save the position every 5 s and on exit, and resume from it unless it is within 5 s of the end. | Should | T |
| SRS-PLY-03 | Audio files shall keep playing in the background with a media-session notification. | Should | D |
| SRS-PLY-04 | The player shall show `.srt` files saved beside the video (`name.srt` or `name.<lang>.srt`), and subtitles inside files from elsewhere, with an on/off control. | Should | T |

### 4.9 Multi-video links and subtitles (FR-12, FR-13)

| ID | Requirement | Pri. | Ver. |
| --- | --- | --- | --- |
| SRS-PL-01 | Each selected item shall become its own task with the one format chosen in the multi-video sheet; items without that height shall use the next lower one, or the lowest offered if none is lower. | Must | T |
| SRS-SUB-01 | The subtitles row shall appear only when subtitles are offered, listing uploaded languages first and auto-generated ones marked "(auto)". | Should | T |
| SRS-SUB-02 | The preferred subtitle language from Settings shall be pre-selected when offered. | Should | T |

### 4.10 Engine update (FR-10)

| ID | Requirement | Pri. | Ver. |
| --- | --- | --- | --- |
| SRS-ENG-01 | The system shall show the installed engine (yt-dlp) version in Settings and About. | Must | D |
| SRS-ENG-02 | With auto-check on, the system shall check for a newer stable yt-dlp release at app open, at most once every 7 days, only on an unmetered network. | Must | T |
| SRS-ENG-03 | **Check for updates** in Settings shall check immediately on any network. | Must | T |
| SRS-ENG-04 | A downloaded engine shall be used only after its SHA-256 matches the release's published checksum; on mismatch or failure the current engine shall stay in use. | Must | T |
| SRS-ENG-05 | The engine shall not be replaced while a task is Downloading or Processing; the update shall wait until the queue is idle. | Must | T |
| SRS-ENG-06 | When a task fails with E01, E07 or E99 and a newer engine is known, the error sheet shall offer **Update engine**. After HTTP 403 it shall offer it whether or not a newer engine is known. If the version changes, the task is retried. | Must | T |
| SRS-ENG-07 | While the installed engine is the bundled one, the system shall install the latest engine before the first lookup or download (SRS-ENG-04 and 05 apply). It shall do this only with auto-check on and on a network that the Wi-Fi only setting allows. If it fails, the bundled engine is used. | Must | T |

### 4.11 App update (FR-19)

| ID | Requirement | Pri. | Ver. |
| --- | --- | --- | --- |
| SRS-UPD-01 | With auto-check on, the system shall call the latest-release endpoint (SRS-SW-07) at app open, at most once every 24 hours; **Check now** shall call it immediately. | Must | T |
| SRS-UPD-02 | Draft and pre-release releases shall be ignored. | Must | T |
| SRS-UPD-03 | The release tag shall be parsed as `vMAJOR.MINOR.PATCH` and compared with the installed version by semantic-version order; an unparsable tag shall be ignored. | Must | T |
| SRS-UPD-04 | On HTTP 403 or 429 from GitHub, the system shall stop checking until the next 24-hour window and show nothing to the user, except after **Check now**, which shall show "Couldn't check for updates. Try again later." | Must | T |
| SRS-UPD-05 | The system shall choose the asset named `straw-<version>-<abi>.apk` for the first entry of `Build.SUPPORTED_ABIS` that has a matching asset; if none matches it shall offer **Open release page** instead of **Update**. | Must | T |
| SRS-UPD-06 | The APK shall be downloaded to app-private storage, respecting the Wi-Fi-only setting, with a progress notification. | Must | T |
| SRS-UPD-07 | The APK's SHA-256 shall be compared with its line in the release asset `SHA256SUMS.txt`; on mismatch or missing checksum the file shall be deleted and the install refused. | Must | T |
| SRS-UPD-08 | If `canRequestPackageInstalls()` is false, the system shall explain why and open `ACTION_MANAGE_UNKNOWN_APP_SOURCES` for Straw. | Must | D |
| SRS-UPD-09 | The system shall install through a PackageInstaller session; Android's signature check shall be relied on to reject APKs not signed with Straw's release key. | Must | T |
| SRS-UPD-10 | If any task is Downloading or Processing, the system shall ask to install after the queue is idle. When the queue becomes idle it shall open the installer if Straw is on screen, and otherwise post an "Update ready to install" notification that opens it. | Must | T |
| SRS-UPD-11 | **Later** shall hide the banner for that version for 3 days. | Must | T |
| SRS-UPD-12 | Downloaded update APKs shall be deleted after a successful install or at the next app start. | Must | T |

### 4.12 Settings (FR-14)

| ID | Requirement | Pri. | Ver. |
| --- | --- | --- | --- |
| SRS-SET-01 | The system shall provide every setting in the PRD Settings table with the defaults listed there, persisted locally. | Should | T |
| SRS-SET-02 | Setting changes shall take effect without restarting the app; a change to Parallel downloads shall apply when the next task starts and shall not stop running tasks. | Should | T |

### 4.13 Errors (FR-09)

| ID | Requirement | Pri. | Ver. |
| --- | --- | --- | --- |
| SRS-ERR-01 | The native layer shall map every engine and system failure to exactly one code: E01–E12 as defined in the PRD, or E99. | Must | T |
| SRS-ERR-02 | Each error shall show the PRD message and actions for its code, and **Copy error log**. | Must | D |
| SRS-ERR-03 | The error log shall contain app version, engine version, Android version, device model, ABI, error code, the failing URL's domain and the raw error text, cut to 20 KB. It shall not contain full URLs of other tasks. | Must | T |
| SRS-ERR-04 | **Report a problem** shall open the GitHub new-issue URL with the title and body pre-filled with the error log fields. It shall first ask which website it was and what the user tapped; both answers may stay empty. The website comes only from the user's answer, and only its host is written. Nothing shall leave the app until the user taps **GitHub draft**, **Share** or **Copy**; the address of a draft already holds the text, and the app shall say so. The address shall be at most 7,000 characters. | Should | D |

### 4.14 About (FR-16)

| ID | Requirement | Pri. | Ver. |
| --- | --- | --- | --- |
| SRS-ABT-01 | About shall show app version, engine version, licence (GPL-3.0-or-later), a link to the repository, **Report a problem** and **Suggest an idea**. | Should | D |
| SRS-ABT-02 | About shall list the licences of all Dart packages and of the native components (youtubedl-android, yt-dlp, Python, aria2c, LAME, Opus). | Should | I |
| SRS-ABT-03 | **Suggest an idea** shall ask what Straw should do and how it would help; only the first is required. It shall show the whole text, then offer to copy it, share it or open the GitHub new-issue URL with a title starting with "Idea:". The text shall hold the app version, no error history and no phone details. Nothing shall be sent without the user's action. | Should | T |
| SRS-ABT-04 | About shall tell whether this copy is signed with the release certificate: **Official version**, **Test build** (debug builds) or **Not an official version** with a way to the official page. When Android gives no answer it shall show nothing. The check works offline and is reported to nobody. | Should | T |
| SRS-ABT-05 | Once per installation, after the usage notice is accepted and before anything else, a popup shall name the official page. Users of an earlier version see it once too. The share sheet does not show it. | Should | T |
| SRS-ABT-06 | In a copy that is not signed with the release certificate and is no debug build, the browser's start page shall show a banner with a way to the official page. It cannot be closed. Nothing is blocked. | Should | D |

### 4.15 Deferred (FR-17)

Private folder with PIN (FR-17) is a Could item; its requirements will be added in a later SRS version. FR-18 (more languages) was removed: Straw is English only.

### 4.16 Browser (FR-20)

These requirements apply from v0.4.0.

| ID | Observable requirement | Check |
| --- | --- | --- |
| SRS-BRW-01 | The launcher shall open browser home. Download notifications shall open the queue or the completed file. Share shall open the picker. Back from Downloads shall restore the browser. Only normal tab addresses may persist. | B01 |
| SRS-BRW-02 | Browser shall support search, HTTPS addresses (HTTP links open as HTTPS), favorites, navigation, tab previews, bookmarks, history controls, desktop view and find on page. Desktop view shall give the page the width of a computer screen, for one tab from the menu or for all tabs from Settings. Where WebView supports it, Back and Forward in a normal tab shall show the last pages without requesting them again, with the media found on them; clearing history or site data shall remove them. | B02 |
| SRS-BRW-03 | Long press, the player download control and Scan for videos in the menu shall open a common save flow. The browser shall not search a page or announce a find without one of these actions. A file that is not certain shall be offered, never looked up by itself. Detection shall be scoped to the active tab and document. Without one certain file, the engine shall look up the page address while files and players found on the page stay selectable; a failed file lookup shall continue with the page, and a failed page with the address it was redirected from. The open page's address shall not be looked up when it carries a key or token. Files and list entries from the site's public answer may carry one. Copy-protected videos shall be refused without offering other sources. | B03, B04 |
| SRS-BRW-04 | The user shall confirm a format, valid filename and destination before enqueue. Cancellation creates no task. Repeated confirmation creates at most one. | B05 |
| SRS-BRW-05 | Private browsing shall isolate storage and history from normal tabs, avoid persisted previews and clear session data on exit. The address, title and details of a looked-up video shall not be written to the phone unless its download is confirmed. A lookup from a private tab shall also use no engine cache and record no diagnostics. Notifications shall not name a download from a private tab. Block screen capture of private tabs unless the user allows it in Settings. Disclose persistent downloads before confirmation. | B06 |
| SRS-BRW-06 | Browser downloads shall use the shared queue, retry and Downloads list. Do not forward site credentials, bypass restrictions or log private browsing data. | B07, B08 |
| SRS-BRW-07 | Updating from v0.1.4 or v0.3.0 shall keep the downloads list, the queue and the settings. | B09 |
| SRS-BRW-08 | While "Block ads and trackers" is on, the browser shall not request parts of a page from the hosts in its packed list, nor offer media from them. It shall never refuse the page the user opened, what a site loads from its own listed host, or a request whose page is unknown. The user can allow ads on one site; a private tab's choice shall not be stored. The list shall come with the app, so the blocker makes no requests of its own. | T |
| SRS-BRW-09 | A window opened without a tap shall be refused. While the blocker is on, a window or a change of page that leads to a listed advert host shall not open unless the user chooses Open anyway, and a refused window shall not interrupt the page behind it. | T |
| SRS-BRW-10 | A file that is no video shall be downloaded only after the user confirms its name, with a warning for apps. It shall be requested only from public https addresses. Each address, also of a redirect, may get only its own cookies, and a file from a private tab shall be requested without any. | T |

Check identifiers refer to [Browser QA](BROWSER-QA.md).

## 5. Non-functional requirements

| ID | Area | Requirement | Ver. | Trace |
| --- | --- | --- | --- | --- |
| SRS-NFR-01 | Performance | Cold start to interactive Home in under 2 s on the reference mid-range phone. | A | BRD NFR |
| SRS-NFR-02 | Performance | Share-sheet info for a launch-test-set video shown in under 10 s at the median over 20 tries on a 20 Mbps connection. | A | BRD objectives |
| SRS-NFR-03 | Performance | A single download shall reach at least 80% of the throughput of a plain browser download of the same file. | A | BRD NFR |
| SRS-NFR-04 | Performance | UI shall keep 60 fps scrolling in a library of 1,000 items on the reference phone. | A | — |
| SRS-NFR-05 | Size | Each per-ABI release APK shall be under 60 MB. | I | BRD NFR |
| SRS-NFR-06 | Reliability | An interrupted download (kill, reboot, network loss) shall never leave a corrupt or partial file in the final location. | T | BRD NFR |
| SRS-NFR-07 | Reliability | Launch-test-set download success rate at least 90% per release test run. | A | BRD objectives |
| SRS-NFR-08 | Privacy | No data about the user, device or downloads shall leave the device except the requests in SRS-COM-03. | A, I | BRD NFR |
| SRS-NFR-09 | Security | Release APKs shall be signed with the project release key (APK signature scheme v2 or later); the key shall be stored only in GitHub Actions secrets and the maintainer's offline backup. | I | BRD NFR |
| SRS-NFR-10 | Security | The share activity shall treat shared text as untrusted: only the extracted URL is used, and it is passed to the engine as one argument, never through a shell. | I, T | — |
| SRS-NFR-11 | Battery | No background work shall run while the queue is empty, except the WorkManager jobs needed to restore the queue after reboot. | A | BRD NFR |
| SRS-NFR-12 | Compatibility | All Must requirements shall pass on Android 8, 10, 13 and 15 or later, including one Xiaomi and one Samsung phone. | T | PRD release criteria |
| SRS-NFR-13 | Accessibility | TalkBack users shall be able to complete the share-to-download flow. | D | PRD release criteria |
| SRS-NFR-14 | Maintainability | The engine shall be reachable only through the interface in 3.3, so it can be updated or replaced without UI changes. | I | BRD NFR |
| SRS-NFR-15 | Maintainability | `flutter analyze` shall report no errors or warnings, and unit tests shall cover URL extraction, URL normalisation, file naming, version comparison, error mapping and queue state transitions. | I | — |
| SRS-NFR-16 | Licensing | The repository shall contain the GPL-3.0 licence text; every dependency's licence shall be GPL-3.0 compatible. | I | C-03 |

## 6. Data requirements

All data is stored on the device. Nothing is synced. Each kind of data has one owner (details and column types in [SDD.md](SDD.md) sections 2.2, 6.4 and 7.3).

| Entity | Store | Fields | Retention |
| --- | --- | --- | --- |
| Task | Native Room database | id, sourceUrl, normalisedUrl, title, thumbnailUrl, durationSec, kind, maxHeight, audioFormat, subtitleLangs, status, stage, downloadedBytes, totalBytes, estimatedBytes, errorCode, rawError, attempt, customName, customTreeUri, output details, importedToLibrary, createdAt, updatedAt | Until Completed and handed to the library, cancelled, or removed |
| Download settings copy | Native SharedPreferences | parallel downloads, Wi-Fi only, custom folders | Updated whenever settings change |
| Engine state | Native SharedPreferences | version, latest known, last checked, auto-check | Overwritten on each check |
| SavedFile | Flutter Drift database | id, nativeTaskId, contentUri, displayName, title, mimeType, kind, sizeBytes, durationSec, sourceUrl, normalisedUrl, choiceKey, formatLabel, thumbnailPath, createdAt, lastPlayPositionMs | Until the user deletes the file or it is found missing |
| Settings | Flutter Drift database | key, value | Until changed or app data cleared |
| AppUpdateState | Flutter Drift database | latestVersion, releaseNotes, releaseUrl, apkUrl, apkSha256, lastCheckedAt, rateLimitedUntil, dismissedVersion, dismissedAt, downloadedApkPath | Overwritten on each check |
| Notice acceptance | Flutter Drift database (settings key) | accepted notice version | Until app data cleared |

| ID | Requirement | Ver. |
| --- | --- | --- |
| SRS-DATA-01 | Database schema changes shall ship with migrations; an app update shall never lose tasks, library records or settings. | T |
| SRS-DATA-02 | The app shall exclude its databases and partial downloads from Android cloud backup. | I |
| SRS-DATA-03 | A finished download shall reach the library even if the app was closed when it finished: the native layer keeps the Completed task until the Flutter layer confirms it has saved it. | T |

## 7. Build and release requirements

| ID | Requirement | Ver. | Trace |
| --- | --- | --- | --- |
| SRS-REL-01 | Each release shall reference a version tag `vMAJOR.MINOR.PATCH`. It is built with `tool/build_release.ps1` or the release workflow on that tag, and published by the maintainer. | I | BRD technical approach |
| SRS-REL-02 | Each release shall contain `straw-<version>-arm64-v8a.apk`, `straw-<version>-armeabi-v7a.apk`, `straw-<version>-x86_64.apk` and `SHA256SUMS.txt` (one `<sha256>  <file name>` line per APK). | I | FR-19 |
| SRS-REL-03 | Release notes shall be written in the GitHub Release body; the app shows them under **What's new**. | I | FR-19 |
| SRS-REL-04 | Each ABI APK shall have a distinct, increasing `versionCode` so Android accepts updates from any earlier release. | T | FR-19 |
| SRS-REL-05 | Pre-releases (beta builds) shall be marked as pre-release on GitHub so installed apps ignore them (SRS-UPD-02). | I | FR-19 |

## 8. Traceability

| BRD requirement | SRS requirements |
| --- | --- |
| FR-01 Share menu | SRS-SW-01, SRS-INP-01–03, SRS-INF-01–04 |
| FR-02 Paste link | SRS-INP-04, SRS-INP-06–08 |
| FR-03 Quality and format | SRS-FMT-01, 02, 04–09 |
| FR-04 Merge streams | SRS-FMT-03 |
| FR-05 Background downloads | SRS-DL-01, 04, 13–22, SRS-PERM-03, SRS-DATA-03 |
| FR-06 Queue control | SRS-DL-02, 03, 05–12 |
| FR-07 Save to storage | SRS-STO-01–07 |
| FR-08 Library | SRS-LIB-01–06 |
| FR-09 Error messages | SRS-ERR-01–03, SRS-IF-07 |
| FR-10 Engine update | SRS-ENG-01–07 |
| FR-11 Player | SRS-PLY-01–04, SRS-UI-06 |
| FR-12 Multi-video links | SRS-INF-05–09, SRS-PL-01 |
| FR-13 Subtitles | SRS-SUB-01, 02, SRS-STO-05 |
| FR-14 Settings | SRS-SET-01, 02, SRS-UI-01 |
| FR-15 Clipboard detection | SRS-INP-05 |
| FR-16 About | SRS-ABT-01–06, SRS-ERR-04 |
| FR-17 Private folder | Deferred (4.15) |
| FR-18 Languages | Removed; Straw is English only |
| FR-19 App update | SRS-UPD-01–12, SRS-REL-01–05 |
| FR-20 Browser and Downloads | SRS-BRW-01 through SRS-BRW-10, SRS-REL-05 |
| BRD legal and compliance | SRS-ONB-01, 02, C-03–C-06, SRS-NFR-16 |
| BRD privacy and security | SRS-COM-01–04, SRS-PERM-01, SRS-NFR-08–10 |

## 9. Open questions

- [x] MKV fallback or always MP4: always MP4 (SRS-FMT-02, 07, 09). Decided 2026-12-24. Changed the same day with SDD D-11: VP9 video is saved as WebM, because Android's muxer cannot store VP9 in MP4.
- [x] Reference mid-range phone: defined in 2.4. Decided 2026-12-24.
- [ ] Spike results (SDD section 14) may change SRS-DL-16, 18 and 20; update this SRS if a spike fails.
