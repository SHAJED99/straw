# CLAUDE.md

This file provides guidance to Claude Code (claude.ai/code) when working with code in this repository.

## Project state

**Straw** is a free, open-source Android video downloader built with Flutter. The repo currently holds only the requirements: [docs/BRD.md](docs/BRD.md) is the source of truth for scope, decisions and priorities (FR-xx IDs); [docs/PRD.md](docs/PRD.md) defines product behaviour — flows, screens, task states, settings defaults, error codes (E01–E99) and v1.0 release criteria; [docs/SRS.md](docs/SRS.md) holds the testable `SRS-<AREA>-<nn>` requirements, Android permissions and release-asset naming; [docs/SDD.md](docs/SDD.md) is the implementation blueprint — every class, function signature, data type, DB table, the Pigeon channel contract (section 5), algorithms, and the spikes (section 14) to run before building the parts that depend on them. Cite SRS IDs in code reviews and tests. PRD wins on user-facing wording; SRS wins on technical behaviour; the SDD follows the SRS. When code changes a signature, type, table or algorithm in the SDD, update the SDD in the same change. The Flutter project is scaffolded (Android only, app id `io.github.shajed99.straw`, minSdk 26, version 0.1.0) with the SDD's Dart dependencies added; Phase 2 (foundations) is built: the Pigeon contract with its generated code, the Dart core, the Drift database and models, and native start-up with Room. Phase 3 has started: the native queue classes (TaskRepository, state machine, retry policy, network monitor) and the worker (TaskScheduler, DownloadWorker, QueueStarter, Notifications) are built, plus the pipeline (YtDlpRunner, InfoFetcher, FormatResolver, PartDownloader, TaskRunner, ErrorMapper) and storage (OutputTarget, FileNamer), the media step (Processor, Remuxer, AudioTranscoder, `libstrawmedia.so`, MuxerSupport, SubtitleConverter), and the engine (EngineManager, EngineUpdater, EngineGate, JsChallengeBridge with the `strawv8` yt-dlp plugin in `assets/straw_jsc.py`); tasks download, merge, convert and save. The engine update and V8 solver are not yet tested on a phone: start from the Handoff section in docs/PROGRESS.md. Debug builds can queue a task from adb with `DebugEnqueueReceiver` (SDD section 10). `lib/main.dart` is still a placeholder screen. Build the app to the layout in SDD section 3.

All project documents live as Markdown in the `docs/` folder. Do not create or update online docs or artifacts for this project.

[docs/PROGRESS.md](docs/PROGRESS.md) is the task tree and current status. Keep it up to date: whenever a task is started, finished, added or dropped, tick or edit its checkbox, move the **Now:** line, bump "Last updated" and add a row to its Log, in the same change as the work.

## Commands

```sh
flutter pub get
flutter analyze
flutter test                                  # all tests
flutter test test/path/to/file_test.dart      # one file
flutter test --plain-name "test name"         # one test by name
flutter run                                   # on a connected Android device/emulator
flutter build apk --release --split-per-abi   # release APKs, one per ABI (BRD target: <60 MB each)
dart run build_runner build --delete-conflicting-outputs   # Drift, freezed, json_serializable code
dart run pigeon --input pigeons/straw_api.dart             # regenerate the Flutter–native contract
cd android && ./gradlew :app:testDebugUnitTest            # Kotlin JVM unit tests (android/app/src/test)
cd android && ./gradlew :app:connectedDebugAndroidTest     # Kotlin instrumented tests on a connected phone
```

Setup notes:

- `drift`/`drift_dev` are pinned below 2.34.6: newer drift_dev needs an analyzer version that Flutter 3.41's pinned `meta` cannot use. Lift the pin after a Flutter upgrade.
- `android/gradle.properties` sets `kotlin.incremental=false` because the project (E:) and the pub cache (C:) are on different drives, which breaks Kotlin incremental caches on Windows.
- On the Xiaomi test phone, `connectedDebugAndroidTest` often fails with `INSTALL_FAILED_USER_RESTRICTED` (the on-screen install prompt is not answered in time). Instead, build with `./gradlew :app:assembleDebug :app:assembleDebugAndroidTest`, install `build/app/outputs/apk/debug/app-debug.apk` and `build/app/outputs/apk/androidTest/debug/app-debug-androidTest.apk` with `adb install -r -t` (tap Install on the phone), then run `adb shell am instrument -w -r io.github.shajed99.straw.test/androidx.test.runner.AndroidJUnitRunner`.
- Release signing is not set up yet; release builds still use the debug key (SDD section 11 describes the GitHub Actions signing).

## Testing

Test every change twice: run the checks yourself, and have Codex review or test it too (`codex exec -s read-only`). Fix what is important and repeat until nothing important is left.

## Planned architecture (details in docs/SDD.md)

Two layers that talk only over Pigeon-generated platform channels (`pigeons/straw_api.dart` is the contract):

- **Flutter (Dart)** — UI (Material 3), **GetX** for state, DI and navigation, media_kit player. Follow the GetX rules G-01–G-08 in SDD section 6.7: controllers get dependencies via constructor (only bindings call `Get.find`), one binding per route, `Rx` + `Obx` only (no `GetBuilder`), no `GetConnect`/`GetStorage`/GetX translations, tests use `Get.testMode` and `Get.reset`. Drift (SQLite) holds the **library, settings and app-update state**. The Flutter side never contacts video sites; it only calls GitHub for the app update check.
- **Android native (Kotlin)** — owns the **download queue** in Room, because downloads must run and survive reboots with no Flutter engine alive. A WorkManager foreground worker (`dataSync`) runs `TaskScheduler` → `TaskRunner`. Straw runs the pipeline itself: separate yt-dlp processes (youtubedl-android) for video and audio in parallel, then its own media step with no FFmpeg (SDD D-11): MediaMuxer for merging, LAME and libopus (`android/app/src/main/cpp`, built by CMake into `libstrawmedia.so`) and MediaCodec for audio conversion, building the file in the work dir and copying it into MediaStore. Finished tasks are handed to the Flutter library via `takeCompletedTasks()` / `ackImported()`.
- **Two Flutter engines** — `main()` for the app and `shareMain()` for the translucent `ShareActivity` bottom sheet (FlutterEngineGroup), so sharing doesn't leave the other app.
- **Input** — `ACTION_SEND` (text/plain) from other apps' Share menu is the main entry; pasting a link is a fallback. The app also has a browser (native WebView, `browser/`); its redesign follows [docs/BROWSER-DESIGN.md](docs/BROWSER-DESIGN.md) step by step.
- **Updates** — yt-dlp updated in-app from GitHub (checksum-verified); the app updates itself from GitHub Releases (FR-19).

## Hard constraints

- Never add DRM circumvention, paywall/login bypass, or region-lock bypass. DRM streams must be detected and refused.
- No analytics, crash reporting, ads SDKs or accounts. Network traffic goes only to the video site and GitHub.
- Only open-source dependencies (keeps F-Droid possible later); licence is GPL-3.0-or-later.
- Distributed via GitHub Releases only (no app stores). The app checks GitHub Releases for new versions and installs the checksum-verified APK itself (FR-19, PRD "App update flow").
- No video-site names or logos in the app name, icon or description.
- minSdk 26 (Android 8.0).
