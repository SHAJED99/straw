# Straw

A free, open-source Android video downloader. Share a video from any app to Straw, pick a quality, and it downloads in the background into your gallery.

**Early release.** Download signed APKs from [GitHub Releases](https://github.com/SHAJED99/straw/releases/latest), the only official download source. Choose the universal APK if you are unsure which CPU your phone uses. Android 8 or later is required.

Share [Straw for Android](https://shajed99.github.io/straw/) for a preview with the app logo and a link to the latest stable download.

## Using Straw

- **From another app:** share a video to Straw, choose the quality and tap **Download**.
- **In Straw's browser:** Straw opens in its browser. Search or enter an address. To save a video, hold it or use **Menu > Scan for videos**. Tap a link to a PDF, a ZIP or another file to save it.
- **With a link:** open **Menu > Downloads** and tap **Add link**.

**Downloads** lists what is in progress and what is completed. Long-press the launcher icon for **Quick download** on supported launchers.

Known adverts, trackers and pop-up ads are blocked. Turn this off in Settings, or for one site in the menu. Private tabs require a recent Android System WebView. Close all of them to clear their site data; saved files and their entries in Downloads remain. Straw does not hand login cookies to its video downloader. See the [privacy policy](docs/PRIVACY.md).

## Updates

Straw looks for a new stable release at most once a day, or with **Check for updates** in Settings. It ignores prereleases. Android normally blocks installing an older version over a newer one. The notes of each release are on [GitHub Releases](https://github.com/SHAJED99/straw/releases).

## Rules

Straw downloads only public videos. It does not bypass DRM, paywalls, logins or region locks. Download only content you own or have permission to save.

## Build

Tested with Flutter 3.50.1, JDK 21 and the Android SDK (API 36, CMake 3.22.1). The first Flutter Android build generates the Gradle wrapper.

```sh
flutter pub get
flutter run
```

## Documents

See the [privacy policy](docs/PRIVACY.md), [contribution guide](docs/CONTRIBUTING.md) and [browser test results](docs/BROWSER-QA.md).

Requirements and design are in [docs/](docs/): [BRD](docs/BRD.md), [PRD](docs/PRD.md), [SRS](docs/SRS.md), [SDD](docs/SDD.md).

## Reporting problems

Open an issue on GitHub. In the app, **Copy error log** gives the details to include.

## Licence

GPL-3.0-or-later. See [LICENSE](LICENSE).

The browser's list of advert and tracker hosts is made from EasyList and EasyPrivacy by [the EasyList authors](https://easylist.to/), GPL-3.0-or-later.
