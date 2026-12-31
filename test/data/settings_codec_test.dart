import 'package:flutter_test/flutter_test.dart';
import 'package:straw/data/models/app_settings.dart';
import 'package:straw/data/models/settings_codec.dart';
import 'package:straw/data/native/straw_api.g.dart';

// SDD 6.5 settings keys; PRD settings defaults.
void main() {
  test('empty storage gives the PRD defaults', () {
    final s = SettingsCodec.decode({});
    expect(s, const AppSettings());
    expect(s.defaultMaxHeight, 1080);
    expect(s.parallelDownloads, 2);
    expect(s.clipboardDetection, isFalse);
    expect(s.defaultChoice.kind, MediaKind.video);
    expect(s.defaultChoice.maxHeight, 1080);
  });

  test('round trip keeps every field', () {
    const s = AppSettings(
      defaultKind: MediaKind.audio,
      defaultMaxHeight: null,
      defaultAudioFormat: AudioFormat.mp3,
      quickDownload: true,
      videoFolder: FolderSetting(treeUri: 'content://tree/v', displayName: 'Videos'),
      wifiOnly: true,
      parallelDownloads: 5,
      subtitleLang: 'bn',
      clipboardDetection: true,
      theme: ThemeChoice.dark,
      showPrivateTabs: true,
      desktopSites: true,
      blockAds: false,
      engineAutoCheck: false,
      appUpdateAutoCheck: false,
      acceptedNoticeVersion: 3,
      lastDismissedClipboardUrl: 'https://example.com/x',
    );
    final stored = {
      for (final e in SettingsCodec.encode(s).entries)
        if (e.value != null) e.key: e.value!,
    };
    expect(stored[SettingsCodec.maxHeight], 'best');
    expect(stored.containsKey(SettingsCodec.folderAudio), isFalse);
    expect(SettingsCodec.decode(stored), s);
  });

  test('bad values fall back to defaults', () {
    final s = SettingsCodec.decode({
      SettingsCodec.kind: 'podcast',
      SettingsCodec.maxHeight: '-5',
      SettingsCodec.parallel: '9',
      SettingsCodec.wifiOnly: 'yes',
      SettingsCodec.folderVideo: '{not json',
      SettingsCodec.folderAudio: '{"treeUri": 3}',
      SettingsCodec.theme: 'blue',
    });
    expect(s, const AppSettings());
  });

  test('audio default choice and download config', () {
    const s = AppSettings(
      defaultKind: MediaKind.audio,
      defaultAudioFormat: AudioFormat.mp3,
      parallelDownloads: 3,
      audioFolder: FolderSetting(treeUri: 'content://tree/a', displayName: 'Music'),
    );
    expect(s.defaultChoice.audioFormat, AudioFormat.mp3);
    expect(s.defaultChoice.maxHeight, isNull);
    final c = s.toDownloadConfig();
    expect(c.parallelDownloads, 3);
    expect(c.audioTreeUri, 'content://tree/a');
    expect(c.videoTreeUri, isNull);
  });
}
