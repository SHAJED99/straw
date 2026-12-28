# Straw

A free, open-source Android video downloader. Share a video from any app to Straw, pick a quality, and it downloads in the background into your gallery.

**Early release.** Download signed APKs from [GitHub Releases](https://github.com/SHAJED99/straw/releases/latest), the only official download source. Choose the universal APK if you are unsure which CPU your phone uses. Android 8 or later is required.

Share [Straw for Android](https://shajed99.github.io/straw/) for a preview with the app logo and a link to the latest stable download.

## Using Straw Browser (v0.2.0 prerelease)

If a public HTTPS page returns **Unsupported link**, tap **Open in Straw Browser**. You can also paste the page and tap the globe beside Paste. Play the video, tap **Sources**, choose a file or stream, then select an available format. Even with Quick download enabled, the browser waits for your choice.

Straw looks for MP4, WebM, HLS and DASH URLs. Some players expose no usable link. The browser does not forward login cookies or authorization headers.

## Rules

Straw downloads only public videos. It does not bypass DRM, paywalls, logins or region locks. Download only content you own or have permission to save.

## Build

Tested with Flutter 3.50.1, JDK 21 and the Android SDK (API 36, CMake 3.22.1). The first Flutter Android build generates the Gradle wrapper.

```sh
flutter pub get
flutter run
```

## Documents

Requirements and design are in [docs/](docs/): [BRD](docs/BRD.md), [PRD](docs/PRD.md), [SRS](docs/SRS.md), [SDD](docs/SDD.md).

## Reporting problems

Open an issue on GitHub. In the app, **Copy error log** gives the details to include.

## Licence

GPL-3.0-or-later. See [LICENSE](LICENSE).
