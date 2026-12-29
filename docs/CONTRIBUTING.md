# Contributing to Straw

Use the Flutter, JDK and Android SDK versions in the [build instructions](../README.md#build). Run `flutter pub get` and build a debug APK before opening the Android project separately. Keep signing material and local SDK configuration out of Git.

## Changes

1. Describe the device, OS, WebView version and a reproducible public test case. Use media you have permission to download.
2. Keep Video Download as the default. Browser work belongs in the prerelease channel. Share the existing queue, storage and Library.
3. Add a regression test. For browser changes, record what you tested in [Browser QA](BROWSER-QA.md). Distinguish page rendering, media detection, format lookup and verified transfers.
4. Keep generated Dart and Kotlin bridge code in sync with `pigeons/straw_api.dart`. Regenerate with `dart run pigeon --input pigeons/straw_api.dart` when needed.

## Checks

Run `flutter analyze`, `flutter test` and, inside `android`, `./gradlew :app:testDebugUnitTest`. With an isolated test device, run `./gradlew :app:connectedDebugAndroidTest`. On Windows use `gradlew.bat`. Report skipped hardware checks explicitly.

Never post private page addresses, access tokens or raw logs in an issue. Share only the minimum information needed to reproduce the problem.
