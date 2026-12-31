# Straw

A free, open-source Android video downloader. Share a video from any app to Straw, pick a quality, and it downloads in the background into your gallery.

**Early release.** Download signed APKs from [GitHub Releases](https://github.com/SHAJED99/straw/releases/latest), the only official download source. Choose the universal APK if you are unsure which CPU your phone uses. Android 8 or later is required.

Share [Straw for Android](https://shajed99.github.io/straw/) for a preview with the app logo and a link to the latest stable download.

## Release channels

[v0.1.4](https://github.com/SHAJED99/straw/releases/tag/v0.1.4) is the stable downloader. [v0.3.0](https://github.com/SHAJED99/straw/releases/tag/v0.3.0) is an optional prerelease. Stable update checks skip prereleases. The signed prerelease upgrades an existing stable installation. Android normally blocks installing older versions over it.

## Browser-first development preview

The current source opens the browser after onboarding. The toolbar offers Back, Forward, Home, Tabs and Menu. To save a video, hold it or use **Menu > Scan for videos**. **Menu > Downloads** lists what is in progress and what is completed; **Add link** there takes a pasted URL. Back returns to the page. Normal page addresses are restored locally and load on selection. Private tabs are excluded.

Progress, failure and pause notifications open Downloads. A completed notification opens the saved file. Long-press the launcher icon for **Quick download** on supported launchers. Sharing a link opens the quality picker. Public HTTPS links opened with Straw go to the browser.

## Using the published v0.3.0 prerelease

1. Open **Settings > App mode > Browser**. The default is **Video Download**. Straw remembers your choice.
2. Enter a public HTTPS address or search with Google. Start a video and hold it, tap **Sources**, or use **Download** in full screen.
3. Choose a source and an available format. Review the filename and folder, then tap **Download**. Browser downloads always require confirmation.
4. Use the down arrow for Downloads or the menu for Library and Settings. Tap **Browser** to return to the tab. Switch back to Video Download from the browser menu.

Tabs stay in memory. Normal history and bookmarks stay on the device. Private tabs require a compatible Android System WebView. Close all private tabs to clear their site data. Saved files, queue entries and Library records remain visible. Browsing contacts sites and their resources. Searches go to Google.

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

See the [privacy policy](docs/PRIVACY.md), [contribution guide](docs/CONTRIBUTING.md) and [browser test results](docs/BROWSER-QA.md).

Requirements and design are in [docs/](docs/): [BRD](docs/BRD.md), [PRD](docs/PRD.md), [SRS](docs/SRS.md), [SDD](docs/SDD.md).

## Reporting problems

Open an issue on GitHub. In the app, **Copy error log** gives the details to include.

## Licence

GPL-3.0-or-later. See [LICENSE](LICENSE).

The browser's list of advert and tracker hosts is made from EasyList and EasyPrivacy by [the EasyList authors](https://easylist.to/), GPL-3.0-or-later.
