import 'dart:convert';

import '../native/straw_api.g.dart';
import 'app_settings.dart';

/// Maps [AppSettings] to and from `settings_entries` rows (keys in SDD 6.5).
/// A missing or invalid value falls back to the default, so a bad row never breaks start-up.
abstract final class SettingsCodec {
  static const kind = 'format.kind';
  static const maxHeight = 'format.maxHeight';
  static const audio = 'format.audio';
  static const quickDownload = 'quickDownload';
  static const folderVideo = 'folder.video';
  static const folderAudio = 'folder.audio';
  static const wifiOnly = 'wifiOnly';
  static const parallel = 'parallel';
  static const subtitleLang = 'subtitle.lang';
  static const clipboardDetect = 'clipboard.detect';
  static const theme = 'theme';
  static const showPrivateTabs = 'private.capture';
  static const desktopSites = 'browser.desktop';
  static const blockAds = 'browser.blockAds';
  static const engineAutoCheck = 'engine.autoCheck';
  static const appUpdateAutoCheck = 'appUpdate.autoCheck';
  static const noticeAccepted = 'notice.accepted';

  /// Set once the user has seen where the official app is. Not a setting.
  static const noticeOfficial = 'notice.official';
  static const clipboardDismissed = 'clipboard.dismissed';

  static AppSettings decode(Map<String, String> e) {
    const d = AppSettings();
    return AppSettings(
      defaultKind:
          _enum(const [MediaKind.video, MediaKind.audio], e[kind]) ??
          d.defaultKind,
      defaultMaxHeight: switch (e[maxHeight]) {
        null => d.defaultMaxHeight,
        'best' => null,
        final v => _positiveInt(v) ?? d.defaultMaxHeight,
      },
      defaultAudioFormat:
          _enum(AudioFormat.values, e[audio]) ?? d.defaultAudioFormat,
      quickDownload: _bool(e[quickDownload]) ?? d.quickDownload,
      videoFolder: _folder(e[folderVideo]),
      audioFolder: _folder(e[folderAudio]),
      wifiOnly: _bool(e[wifiOnly]) ?? d.wifiOnly,
      parallelDownloads: switch (int.tryParse(e[parallel] ?? '')) {
        final n? when n >= 1 && n <= 5 => n,
        _ => d.parallelDownloads,
      },
      subtitleLang: _nonEmpty(e[subtitleLang]),
      clipboardDetection: _bool(e[clipboardDetect]) ?? d.clipboardDetection,
      theme: _enum(ThemeChoice.values, e[theme]) ?? d.theme,
      showPrivateTabs: _bool(e[showPrivateTabs]) ?? d.showPrivateTabs,
      desktopSites: _bool(e[desktopSites]) ?? d.desktopSites,
      blockAds: _bool(e[blockAds]) ?? d.blockAds,
      engineAutoCheck: _bool(e[engineAutoCheck]) ?? d.engineAutoCheck,
      appUpdateAutoCheck: _bool(e[appUpdateAutoCheck]) ?? d.appUpdateAutoCheck,
      acceptedNoticeVersion:
          int.tryParse(e[noticeAccepted] ?? '') ?? d.acceptedNoticeVersion,
      lastDismissedClipboardUrl: _nonEmpty(e[clipboardDismissed]),
    );
  }

  /// Every key with its value; null means the row is deleted.
  static Map<String, String?> encode(AppSettings s) => {
    kind: s.defaultKind.name,
    maxHeight: s.defaultMaxHeight?.toString() ?? 'best',
    audio: s.defaultAudioFormat.name,
    quickDownload: '${s.quickDownload}',
    folderVideo: s.videoFolder == null ? null : _folderJson(s.videoFolder!),
    folderAudio: s.audioFolder == null ? null : _folderJson(s.audioFolder!),
    wifiOnly: '${s.wifiOnly}',
    parallel: '${s.parallelDownloads.clamp(1, 5)}',
    subtitleLang: s.subtitleLang,
    clipboardDetect: '${s.clipboardDetection}',
    theme: s.theme.name,
    showPrivateTabs: '${s.showPrivateTabs}',
    desktopSites: '${s.desktopSites}',
    blockAds: '${s.blockAds}',
    engineAutoCheck: '${s.engineAutoCheck}',
    appUpdateAutoCheck: '${s.appUpdateAutoCheck}',
    noticeAccepted: '${s.acceptedNoticeVersion}',
    clipboardDismissed: s.lastDismissedClipboardUrl,
  };

  static T? _enum<T extends Enum>(List<T> values, String? name) {
    for (final v in values) {
      if (v.name == name) return v;
    }
    return null;
  }

  static bool? _bool(String? v) => switch (v) {
    'true' => true,
    'false' => false,
    _ => null,
  };

  static int? _positiveInt(String v) => switch (int.tryParse(v)) {
    final n? when n > 0 => n,
    _ => null,
  };

  static String? _nonEmpty(String? v) => v == null || v.isEmpty ? null : v;

  static FolderSetting? _folder(String? v) {
    if (v == null) return null;
    try {
      final m = jsonDecode(v);
      if (m is Map && m['treeUri'] is String && m['displayName'] is String) {
        return FolderSetting(
          treeUri: m['treeUri'] as String,
          displayName: m['displayName'] as String,
        );
      }
    } on FormatException {
      // fall through to the default folder
    }
    return null;
  }

  static String _folderJson(FolderSetting f) =>
      jsonEncode({'treeUri': f.treeUri, 'displayName': f.displayName});
}
