import 'package:freezed_annotation/freezed_annotation.dart';

import '../native/straw_api.g.dart';

part 'app_settings.freezed.dart';

enum ThemeChoice { system, light, dark }

@freezed
abstract class FolderSetting with _$FolderSetting {
  const factory FolderSetting({
    required String treeUri,
    required String displayName,
  }) = _FolderSetting;
}

/// User settings (SDD 6.5, PRD settings defaults). Stored by [SettingsCodec].
@freezed
abstract class AppSettings with _$AppSettings {
  const factory AppSettings({
    @Default(MediaKind.video) MediaKind defaultKind,
    @Default(1080) int? defaultMaxHeight, // null = Best
    @Default(AudioFormat.m4a) AudioFormat defaultAudioFormat,
    @Default(false) bool quickDownload,
    FolderSetting? videoFolder, // null = Movies/Straw
    FolderSetting? audioFolder, // null = Music/Straw
    @Default(false) bool wifiOnly,
    @Default(2) int parallelDownloads, // 1–5
    String? subtitleLang,
    @Default(false) bool clipboardDetection,
    @Default(ThemeChoice.system) ThemeChoice theme,
    @Default(false)
    bool showPrivateTabs, // in screenshots, recording and mirroring
    @Default(false) bool desktopSites, // ask websites for their desktop version
    @Default(true)
    bool blockAds, // adverts, trackers and pop-up ads in the browser
    @Default(true) bool engineAutoCheck,
    @Default(true) bool appUpdateAutoCheck,
    @Default(0) int acceptedNoticeVersion,
    String? lastDismissedClipboardUrl,
  }) = _AppSettings;
}

extension AppSettingsX on AppSettings {
  /// The queue settings the native side needs (StrawHostApi.configure).
  DownloadConfig toDownloadConfig() => DownloadConfig(
    parallelDownloads: parallelDownloads,
    wifiOnly: wifiOnly,
    videoTreeUri: videoFolder?.treeUri,
    audioTreeUri: audioFolder?.treeUri,
  );

  FormatChoice get defaultChoice => switch (defaultKind) {
    // Files are saved as they are; there is nothing to prefer.
    MediaKind.video || MediaKind.file => FormatChoice(
      kind: MediaKind.video,
      maxHeight: defaultMaxHeight,
    ),
    MediaKind.audio => FormatChoice(
      kind: MediaKind.audio,
      audioFormat: defaultAudioFormat,
    ),
  };
}
