# Straw progress

Last updated: 2026-12-24

The work plan for v1.0 is a tree of phases, done top to bottom; each phase depends on the ones above it. Section numbers (§) point to [SDD.md](SDD.md); FR numbers point to [BRD.md](BRD.md).

**Now:** Phase 1, spike S-01.

Legend: `[x]` done · `[ ]` not started · *(Should)* may slip to v1.1

## 0. Groundwork ✅

- [x] Docs: BRD, PRD, SRS, SDD
- [x] Flutter scaffold (Android only, minSdk 26, GetX, Drift, Pigeon dependencies)
- [x] Git and GitHub: `SHAJED99/straw` (private), commits use the noreply email

## 1. Spikes (§14, on a throw-away branch)

- [ ] S-01 Two yt-dlp processes at once, and resume of `.part` files
- [ ] S-02 Run the bundled FFmpeg directly (MP3, AAC, subtitles, cover art)
- [ ] S-03 Replace yt-dlp with a checksum-verified download
- [ ] S-04 FFmpeg writes straight into a pending MediaStore file (API 30+)
- [ ] S-05 Second Flutter engine: share sheet opens in under 1 s, and both engines share Drift in WAL mode
- [ ] S-06 The worker survives swipe-away on Xiaomi and Samsung; Android 15 time limit
- [ ] S-07 Release APK under 60 MB per ABI
- [ ] Record the results in SDD §14 and change the design where a spike fails

## 2. Foundations

- [ ] Pigeon contract `pigeons/straw_api.dart`, then generate the Dart and Kotlin code (§5)
- [ ] Dart core: UrlExtractor, UrlNormaliser, SemVer, ErrorCode, ErrorLog (§6.2)
- [ ] Drift database: `saved_files`, `settings_entries`, `app_update_state` (§6.4)
- [ ] Models (freezed): AppSettings and the settings keys (§6.5)
- [ ] Native start-up: ServiceLocator, the Room `tasks` table and TaskDao (§7.2–7.3)

## 3. Native download engine (Kotlin)

- [ ] Queue: TaskRepository, TaskStateMachine, RetryPolicy, NetworkMonitor (§7.4)
- [ ] Worker: DownloadWorker (foreground `dataSync`), TaskScheduler, QueueStarter
- [ ] Pipeline: InfoFetcher → FormatResolver → PartDownloader → Processor (FFmpeg) → SpaceChecker → TaskRunner (§7.5, §8)
- [ ] Storage: MediaStore, SAF, CopyOnFinalize, FileNamer, cleanup (§7.6)
- [ ] Errors: ErrorMapper maps engine errors to E01–E11 and E99 (§7.7)
- [ ] Engine update: EngineManager, EngineUpdater for yt-dlp, FR-10 (§7.8)
- [ ] Bridge: StrawHostApi implementation, ShareActivity, event stream (§7.9)
- [ ] Notifications: progress, done, failed, time limit (§7.10)

## 4. Flutter app (GetX)

- [ ] Bootstrap, AppBinding, AppService, routes (§6.1, §6.8–6.9)
- [ ] Share sheet (`shareMain`): FR-01, FR-03, FR-12 (multi-video links)
- [ ] Home: paste a link and see the live queue (FR-02, FR-05, FR-06)
- [ ] Library: list, search, delete, share (FR-07, FR-08)
- [ ] Error messages (FR-09)
- [ ] App self-update: check, download, verify, install (FR-19)
- [ ] Settings: FR-14 *(Should)*
- [ ] About screen with licences and **Report a problem**: FR-16 *(Should)*
- [ ] Player (media_kit, audio_service): FR-11 *(Should)*
- [ ] Subtitle picker: FR-13 *(Should)*
- [ ] Clipboard link detection, off by default: FR-15 *(Should)*

## 5. Release pipeline

- [ ] Create the signing key and an offline backup; add the GitHub Actions secrets
- [ ] Actions workflow: a version tag builds signed per-ABI APKs and `SHA256SUMS.txt`
- [ ] versionCode = base × 10 + ABI digit
- [ ] Publish the README, privacy policy and contribution guide

## 6. v1.0 checks (PRD release criteria)

- [ ] Unit, widget and native tests pass (§13)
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
| 2026-12-24 | Docs written; Flutter scaffold created; first commit pushed to `SHAJED99/straw` |
