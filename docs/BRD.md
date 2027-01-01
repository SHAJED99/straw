# Straw — Business Requirements Document

Dec 24, 2026 · Version 0.4 (draft)

## Executive summary

Straw is a free, open-source Android app (APK, built with Flutter) that saves videos for offline viewing. The user taps **Share** on a video in another app (YouTube, Facebook, Instagram, Chrome…), picks Straw, chooses a quality, and the file is saved to the phone.

The stable app focuses on video downloads. Since v0.4.0 it also has a browser for finding and saving public videos. It has no ads, no accounts, no tracking and no paid features. It never breaks DRM, logins it does not own, or paywalls. It ships only as an APK on GitHub Releases, and the app tells users when a new version is out.

| Item | Value |
| --- | --- |
| Document | Business Requirements Document (BRD) |
| Version | 0.4 (draft) |
| Product | Straw — video downloader for Android |
| Platform | Android 8.0 (API 26) and later, Flutter |
| Licence | GPL-3.0-or-later (free and open source) |
| Price | Free, no ads, no in-app purchases |
| Distribution | GitHub Releases (APK) only |

## Decisions

| # | Topic | Decision |
| --- | --- | --- |
| 1 | App name and logo | **Straw**, with a bendy-straw logo (see Branding below). |
| 2 | Business model | Fully free and open source. No ads, no Pro version, no donations required. |
| 3 | How users add videos | Share from another app is the main way in. Paste link is a fallback. The browser adds search, tabs and video selection on the page. |
| 4 | Minimum Android version | Android 8.0 (API 26). Covers almost all phones in use, including older budget phones, while keeping background downloads and notifications simple to build. |
| 5 | Distribution | GitHub Releases only. Not on Google Play. F-Droid and IzzyOnDroid are not planned for v1.0; they can be reconsidered after launch if users ask. The app checks GitHub for new versions itself (FR-19). |
| 6 | Crash reporting and analytics | None. Users report problems through GitHub Issues. |
| 7 | Multi-video links | Playlists and posts with several videos (carousels, galleries) are in v1.0: FR-12 is a Must. |
| 8 | Video container | MP4 (no MKV); VP9 video is saved as WebM because Android can't store VP9 in MP4. Codec order H.264, HEVC, VP9, AV1. |
| 9 | Language | English only. No other UI languages are planned. |
| 10 | Repository | `github.com/SHAJED99/straw` (personal account); Android app ID `io.github.shajed99.straw`, which never changes. |
| 11 | Media processing | No FFmpeg. Android's own media tools join video and audio; LAME encodes MP3 (SDD D-11). Keeps the APK near 33 MB. |

## Branding

**Name: Straw** — like a drinking straw, the app pulls a video out of another app and into your phone. It is one short word, easy to say, and does not use any site's trademark.

**Logo concept**

- Rounded-square adaptive icon showing a **bendy drinking straw** whose short top end tips toward the corner, with a small **downward arrow** at the bottom end (the video flowing into the phone).
- Colours: a mint-green straw (`#2DD4A7`) on a deep teal background (`#0F3D3E`); white arrow.
- A one-colour straw-and-arrow outline for Android 13+ themed icons and the notification icon.
- No play-button triangle or logos of video sites, to avoid looking like any existing brand.

**Name check:** a web search found no downloader named Straw. The closest name is [BendyStraw](https://f-droid.org/en/packages/rocks.mm_dev.BendyStraw/) on F-Droid, a NewPipe database tool (not a downloader); the GitHub description and README should make clear Straw is a video downloader. Fallback name if Straw is unavailable: **Stow**.

## Business objectives and success metrics

Success means a user goes from tapping Share to a saved, playable file in under 30 seconds on the most-used sites.

| Objective | Metric | Target (6 months after launch) |
| --- | --- | --- |
| Works on the sites people use | Successful downloads on the launch test set (below) | 90% or higher in each release's test run |
| Fast and simple | Time from Share to download start | Under 10 seconds (median, measured in QA) |
| Reliable | Crashes found in beta and GitHub Issues | No open crash bug older than 14 days |
| Stays working as sites change | Time to ship an engine update after a site breaks | Under 72 hours |
| Open and trusted | Source public under GPL-3.0; every release has signed APKs and SHA-256 checksums | 100% of releases |
| Users stay up to date | Time for an installed app to offer a new release | Within 24 hours of the release (FR-19) |
| Adoption | GitHub Release download counts (no in-app analytics) | Tracked, no fixed target |

## Scope

"Any video" means any publicly reachable video on a site the extraction engine supports (yt-dlp supports 1,000+ sites), plus direct media links (.mp4, .m3u8, .mpd without DRM).

**Launch test set** — the sites QA tests before each release: YouTube, Facebook, Instagram, TikTok, X (Twitter), Reddit, Vimeo, Dailymotion, Twitch (clips and VODs), SoundCloud (audio). Other yt-dlp sites are expected to work but are not tested for every release.

**In scope (v1.0)**

- Receive a link from the Android Share menu of another app (main way in)
- Paste a link manually (fallback)
- Pick quality (144p to 4K, where offered) and format (MP4 video, M4A or MP3 audio)
- Download manager: queue, pause, resume, retry, cancel, background downloads with notifications
- Multi-video links: playlists and posts with several videos (choose items)
- Subtitles download (where offered)
- Built-in player and a library of saved files
- Saving to a user-chosen folder, visible in the phone's gallery
- In-app update of the extraction engine without reinstalling the app
- In-app check for new Straw versions on GitHub Releases, with download and install
- English UI; structure ready for more languages

**Out of scope**

- Browser features that do not help to find and save videos and files, such as sync, accounts or a VPN. The browser itself is FR-20.
- DRM-protected services (Netflix, Prime Video, Disney+, Spotify and similar) — never supported
- Bypassing paywalls, private videos, or other users' logins
- Google Play, F-Droid and other app stores (v1.0 ships on GitHub only)
- Ads, paid features, accounts, analytics or crash reporting
- iOS, desktop, and web versions
- Cloud storage or syncing between devices
- Video editing, conversion beyond audio extraction, or re-uploading

## Stakeholders and target users

The main user is someone on a slow or costly mobile connection who wants to watch later without buffering or data charges.

| Stakeholder | Role | Interest |
| --- | --- | --- |
| Maintainer (product owner) | Sets scope, approves the BRD, reviews contributions | Working, trusted open-source app |
| Flutter developer(s) and contributors | Build and maintain the app | Clear requirements, clean codebase |
| QA / beta testers | Test across devices and the launch test set | Testable acceptance criteria |
| End users | Download and watch videos | Speed, simplicity, no ads |

| Persona | Need | Key features |
| --- | --- | --- |
| Commuter with limited data | Save on Wi-Fi, watch offline on the train | Share to download, queue, quality choice |
| Student | Keep lectures and tutorials for study | Playlists, subtitles, library |
| Music listener | Keep audio of talks, podcasts, music they may save | Audio-only (MP3/M4A) |
| Content creator | Archive their own uploads | High quality, original format |

## Functional requirements

Twelve Must-have requirements (FR-01 to FR-10, FR-12 and FR-19) make up v1.0; Should items aim for v1.0 and may move to v1.1; Could items come later.

| ID | Requirement | Acceptance criteria | Priority |
| --- | --- | --- | --- |
| FR-01 | Receive links from the Android Share menu | Straw appears in the share sheet for text/URL shares; choosing it opens a format sheet with the video info within 10 s | Must |
| FR-02 | Paste a link (fallback) | Pasting a supported URL on the home screen fetches the same video info | Must |
| FR-03 | Choose quality and format | User sees each resolution with file size; can pick video (MP4) or audio only (M4A/MP3); can set a default to skip this step | Must |
| FR-04 | Merge separate video and audio streams | High-resolution downloads that come as two streams are merged into one playable MP4 | Must |
| FR-05 | Background downloads with progress notification | Download continues with the app closed; notification shows %, speed, time left | Must |
| FR-06 | Download queue: pause, resume, retry, cancel | Interrupted downloads resume after network loss or reboot | Must |
| FR-07 | Save to device storage | Files land in a user-chosen folder (default Movies/Straw, Music/Straw for audio) and show in the gallery | Must |
| FR-08 | Library of downloaded files | List with thumbnail, title, size, date; search, sort, delete, share | Must |
| FR-09 | Clear error messages | Unsupported site, private video, DRM, no network and geo-block each show a plain-language message and a "Copy error log" button | Must |
| FR-10 | Update the extraction engine in the app | User taps "Update engine" (and the app checks weekly) to get the latest yt-dlp from GitHub without reinstalling the APK | Must |
| FR-19 | Check for new app versions | The app checks GitHub Releases at most once a day; when a newer version exists it shows what's new and a Download button, downloads the APK for the phone's CPU type, verifies its SHA-256 checksum and opens the Android installer | Must |
| FR-11 | Built-in video and audio player | Plays saved files with seek, speed control, subtitles, background audio | Should |
| FR-12 | Multi-video links | Sharing a playlist, or a post with several videos, lists the videos; the user selects some or all and they join the queue | Must |
| FR-13 | Subtitles download | User can pick subtitle languages offered by the site; saved as .srt beside the video | Should |
| FR-14 | Settings | Default quality and format, folder, Wi-Fi-only, max parallel downloads (1–5), dark mode | Should |
| FR-15 | Clipboard link detection | When turned on in Settings (off by default), a copied link is offered for download on opening the app | Should |
| FR-16 | Open-source info screen | About screen shows version, engine version, licences, GitHub link and "Report a problem" (opens GitHub Issues) | Should |
| FR-17 | Private folder with PIN lock | Chosen files hidden from the gallery and opened only with a PIN | Could |
| FR-18 | *Removed (2026-12-24).* Straw is English only. | — | — |
| FR-20 | Browser | Open in a browser, keep one queue and one list of downloads, and let users select a video on a web page or in full screen | v0.4.0 |

## Non-functional requirements

The app must stay small, fast and private: no account, no analytics, and no network traffic except to GitHub, the video site, and in the browser the sites the user opens and Google for searches.

| Area | Requirement |
| --- | --- |
| Compatibility | Android 8.0 (API 26) to Android 16; arm64-v8a, armeabi-v7a, x86_64 |
| Performance | Cold start under 2 s on a mid-range phone; downloads use the full available bandwidth |
| APK size | Under 60 MB per ABI split (yt-dlp and Python included) |
| Reliability | No corrupt files after interrupted downloads; no known crash left open more than 14 days |
| Battery and data | Foreground service only while downloading; Wi-Fi-only option respected |
| Storage | Uses scoped storage / MediaStore on Android 10+; checks free space before starting |
| Privacy | No login, no analytics, no crash reporting, no ads SDKs; download history stays on the device |
| Security | APK signed with the project's release key; app and engine updates fetched over HTTPS from GitHub and checksum-verified |
| Usability | Download in 3 taps or fewer from Share; follows Material 3; dark mode |
| Accessibility | Screen-reader labels on all controls; text scales to 200% without breaking layout |
| Open source | Public repository from day one; only open-source dependencies (keeps F-Droid possible later); README, contribution guide, issue templates |
| Maintainability | Extraction engine kept separate from the UI so it can be updated alone |

## Legal, compliance and distribution

Straw is a neutral open-source tool; users are responsible for respecting copyright and each site's terms.

- **No DRM circumvention.** The app detects DRM-protected streams and refuses them. This is a hard rule, not a setting.
- **No access bypass.** No cracking of paywalls, private videos or region locks.
- **User notice.** First launch shows a short notice: download only content you own, that is licensed for download, or that you have permission to save. User must accept it.
- **Distribution.** GitHub Releases only (signed APKs with SHA-256 checksums). Not on Google Play or F-Droid. The README names GitHub Releases as the only official source.
- **Licence.** App source under GPL-3.0-or-later. This fits the dependencies: yt-dlp is public domain (Unlicense), youtubedl-android is GPL-3.0, LAME (MP3 encoder) is LGPL-2.0-or-later and Opus is BSD. An in-app licences screen lists every dependency.
- **Trademarks.** No site logos or names (YouTube, TikTok, Instagram) in the app name, icon or description.
- **Takedown process.** Copyright or legal complaints go through GitHub Issues for now; no personal email or other contact is published. A dedicated contact may be added later.
- **Privacy policy.** A short policy in the repository stating that the app collects no data.

## Technical approach

Build the UI in Flutter and do the downloading in native Android code, where yt-dlp already runs reliably and Android's media tools join and convert files. The detailed design is in [SDD.md](SDD.md).

```mermaid
flowchart TB
    Apps["Other apps<br/>YouTube, Facebook, Chrome…<br/>(Share button)"]
    subgraph Flutter["Flutter app (Dart)"]
        UI["UI screens<br/>Share sheet, formats, queue,<br/>library, player, settings"]
        State["State and logic<br/>GetX controllers"]
        DB["Local database<br/>Drift (SQLite): library,<br/>settings"]
    end
    subgraph Native["Android native layer (Kotlin)"]
        Engine["Extraction engine<br/>yt-dlp on embedded Python<br/>finds formats, downloads"]
        Media["Media step<br/>Android media tools + LAME:<br/>joins video and audio,<br/>converts to MP3 or M4A"]
        Service["Download service<br/>Foreground worker, queue (Room),<br/>progress notifications"]
    end
    Sites["Video sites<br/>Public pages and media streams"]
    Updates["GitHub Releases<br/>New yt-dlp and Straw versions over HTTPS"]
    Storage["Phone storage<br/>MediaStore: Movies and Music"]

    Apps -->|"Share intent (link)"| UI
    Flutter <-->|"Platform channels: commands down, progress up"| Native
    Engine -->|fetches pages| Sites
    Updates -->|engine updates| Engine
    Updates -->|app update check| UI
    Service -->|saves files| Storage
```

The Flutter layer never contacts video sites itself: it sends commands over platform channels and receives progress events back.

| Part | Choice | Reason |
| --- | --- | --- |
| UI framework | Flutter (stable), Dart, Material 3 | One codebase; clean, modern UI |
| Share input | Android intent filter for `ACTION_SEND` text/plain, handled in Flutter | Straw shows up in every app's share sheet |
| State management | GetX (state, dependency injection, navigation) | Fast to write; used under the rules in SDD section 6.7 to stay testable |
| Local storage | Drift (SQLite) for the library and settings; Room (SQLite) in the native layer for the download queue | The queue survives restarts and runs while no Flutter screen is open |
| Extraction | yt-dlp via the youtubedl-android library (GPL-3.0) | Supports 1,000+ sites; Python and aria2c bundled |
| Background work | Android foreground service + WorkManager | Downloads survive app close and Doze |
| Player | media_kit | Open source; plays MP4, WebM, MKV and audio files with subtitles |
| File saving | MediaStore API | Files appear in the gallery on Android 10+ |
| Build output | Split APKs per ABI, signed release key, built by GitHub Actions on each version tag | Keeps each APK under 60 MB; every release built the same way |
| App updates | GitHub Releases API + Android package installer (`REQUEST_INSTALL_PACKAGES`) | Users get new versions without an app store |

## Assumptions, dependencies and risks

The biggest risk is sites changing their pages and breaking downloads; in-app engine updates (FR-10) are the main defence.

**Assumptions**

- Users can install APKs from outside Google Play (they allow "install unknown apps") from GitHub.
- yt-dlp remains actively maintained and keeps pace with site changes.
- One Flutter developer can deliver v1.0; open-source contributors may help after launch.

**Dependencies**

- yt-dlp (extraction) and its embedded Python runtime on Android; Android's MediaMuxer and MediaCodec, LAME and libopus (merging and audio conversion)
- Flutter SDK (stable channel), Android SDK, release signing key
- Public GitHub repository for source, releases, issues, app updates and engine updates

| Risk | Likelihood | Impact | Mitigation |
| --- | --- | --- | --- |
| A site changes and downloads break | High | High | In-app yt-dlp update; weekly auto-check; users report via GitHub Issues with a copied error log |
| Site rate-limits or blocks the app's requests | Medium | Medium | Respect limits, retry with back-off, limit parallel downloads |
| Legal complaint or takedown | Medium | High | No DRM bypass, user notice, no trademarks, complaints via GitHub Issues |
| Large APK size from Python + FFmpeg | High | Medium | Per-ABI split APKs; FFmpeg replaced by Android's media tools and LAME (SDD D-11): 32.8 MB arm64 measured |
| Android background limits kill downloads | Medium | Medium | Foreground service + WorkManager; test on Xiaomi, Samsung, Oppo |
| Fake copies of the APK carrying malware | Medium | High | GitHub Releases is the only official source; publish SHA-256 checksums; in-app updates verify the checksum and Android rejects APKs signed with a different key |
| Users stay on old, broken versions without an app store | Medium | Medium | In-app update check (FR-19); release notes explain why to update |
| No crash reporting hides bugs | Medium | Medium | Wide beta on many devices; "Copy error log" button; clear issue template |

## Release plan

**Decision of 2026-12-28.** Keep v0.1.4 stable. v0.2.0 is the browser experiment. v0.3.0 will be a prerelease with two modes. Use Aloha Android as an interaction reference and keep Straw branding. Stable promotion is a separate decision. Browser features do not change the stable launch criteria.

**Decision of 2027-01-01.** The browser-first app becomes the stable release v0.4.0, without a prerelease before it. It replaces the two modes and is offered to everyone on v0.1.4.

With one developer, v1.0 takes about 10 weeks from BRD sign-off; dates are set once the BRD is approved.

1. **Sign-off (week 0)** — BRD approved; name and logo confirmed; public GitHub repository created.
2. **Proof of concept (weeks 1–2)** — yt-dlp and the media step running inside the Flutter app; one shared YouTube link downloads and plays; the spikes in SDD section 14 answered.
3. **MVP (weeks 3–6)** — FR-01 to FR-10, FR-12 and FR-19: share input, paste fallback, formats, multi-video links, queue, background downloads, library, engine update, app update check.
4. **Beta (weeks 7–8)** — Should-have items; testing on 10+ devices and the launch test set; public beta APK on GitHub.
5. **Launch v1.0 (weeks 9–10)** — bug fixes, README and privacy policy, signed APKs and checksums on GitHub Releases.
6. **v1.1 and later** — Could-have items (private folder), community contributions; reconsider F-Droid or IzzyOnDroid if users ask.

## Open questions

- [x] "Straw" is free as a repository name on the project GitHub account (checked 2026-12-23; no video or downloader repo uses the name).
