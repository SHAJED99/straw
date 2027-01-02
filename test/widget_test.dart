import 'dart:async';

import 'package:straw/core/diagnostics.dart';
import 'package:straw/core/semver.dart';
import 'package:straw/preferences.dart';
import 'package:drift/native.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:flutter/services.dart';
import 'package:get/get.dart';
import 'package:material_ui/material_ui.dart';
import 'package:straw/data/db/app_database.dart';
import 'package:straw/data/native/straw_api.g.dart';
import 'package:straw/download_controller.dart';
import 'package:straw/main.dart';
import 'package:straw/download_views.dart';
import 'package:straw/library.dart';
import 'package:straw/data/models/app_settings.dart';
import 'package:straw/data/models/library_models.dart';
import 'package:straw/data/models/update_models.dart';

/// Accepts the rules, and the note about the official page that follows once.
Future<void> agree(WidgetTester tester) async {
  await tester.tap(find.text('I agree'));
  await tester.pumpAndSettle();
  if (find.text('Open official page').evaluate().isNotEmpty) {
    await tester.tap(find.text('OK'));
  }
}

class FakeApi extends StrawHostApi {
  int cancelledLookups = 0;
  @override
  Future<void> cancelBrowserLookup() async => cancelledLookups++;
  @override
  Future<void> configure(DownloadConfig config) async {}
  @override
  Future<void> setEngineAutoCheck(bool enabled) async {}
  @override
  Future<DeviceInfo> deviceInfo() async => DeviceInfo(
    sdkInt: 33,
    abis: ['arm64-v8a'],
    manufacturer: 'test',
    model: 'test',
    appVersion: '0.1.0',
    versionCode: 1,
    isLowRam: false,
  );
  MediaInfo? playlist;
  int? expectedDuration;
  bool wrongVideo = false;
  String? siteAnswer;
  final privateLookups = <bool>[];
  @override
  Future<MediaInfo> getBrowserInfo(
    String url,
    int? durationSec,
    bool isPrivate,
  ) async {
    privateLookups.add(isPrivate);
    expectedDuration = durationSec;
    if (wrongVideo) {
      throw PlatformException(code: 'E12', message: 'Video duration changed');
    }
    if (siteAnswer != null) {
      throw PlatformException(
        code: 'E99',
        message: siteAnswer,
        details: 'raw $siteAnswer',
      );
    }
    return getInfo(url);
  }

  List<TaskSnapshot> shown = [];
  bool duplicate = false;
  bool lostFolder = false;
  int? active;
  String version = '1', newest = '1';
  final retried = <int>[];
  @override
  Future<EngineState> updateEngine() async {
    version = newest;
    return engineState();
  }

  @override
  Future<void> retry(int taskId) async => retried.add(taskId);
  final removed = <int>[];
  @override
  Future<void> remove(int taskId) async {
    removed.add(taskId);
    shown = shown.where((t) => t.id != taskId).toList();
  }

  final opened = <String>[];
  @override
  Future<void> openFile(String contentUri, String mimeType) async {
    if (noApp) throw PlatformException(code: 'E99', message: 'No app');
    opened.add(contentUri);
  }

  bool noApp = false;

  final deleted = <String>[];
  @override
  Future<bool> deleteFile(String contentUri) async {
    deleted.add(contentUri);
    return true;
  }

  @override
  Future<List<bool>> filesExist(List<String> contentUris) async {
    await slowFiles?.future;
    return contentUris.map((_) => true).toList();
  }

  /// Open while the phone still looks at the saved files.
  Completer<void>? slowFiles;
  final queued = <EnqueueRequest>[];
  bool closed = false;
  @override
  Future<List<TaskSnapshot>> listTasks() async => shown;
  String? launch;
  @override
  Future<String?> takeLaunchUri() async => launch;
  @override
  Future<String?> takeSharedText() async => 'See https://example.org/movie';
  @override
  Future<EngineState> engineState() async =>
      EngineState(version: version, updating: false);
  int engineChecks = 0;
  @override
  Future<EngineState> checkEngineUpdate(bool force) {
    engineChecks++;
    return engineState();
  }

  @override
  Future<int?> findActiveTask(String normalisedUrl) async => active;
  @override
  Future<bool> notificationsAllowed() async => true;
  @override
  Future<bool> requestLegacyStoragePermission() async => true;
  @override
  Future<void> showToast(String message) async {}
  @override
  Future<void> closeShareSheet() async {
    closed = true;
  }

  @override
  Future<List<int>> enqueue(List<EnqueueRequest> requests) async {
    if (duplicate) throw PlatformException(code: 'ALREADY_QUEUED');
    if (lostFolder) {
      throw PlatformException(code: 'FOLDER', message: 'Choose it again.');
    }
    queued.addAll(requests);
    return [1];
  }

  @override
  Future<MediaInfo> getInfo(String url) async =>
      playlist ??
      MediaInfo(
        kind: InfoKind.single,
        sourceUrl: url,
        id: 'id',
        extractorKey: 'Generic',
        title: 'Test movie',
        isLive: false,
        hasDrm: false,
        videoOptions: [
          VideoOption(
            height: 720,
            codecLabel: 'H.264',
            container: 'MP4',
            needsProcessing: false,
            mayNotPlayOnOldPhones: false,
          ),
        ],
        audioOptions: [],
        subtitles: [],
        infoToken: 'cached',
        entries: [],
        hasMoreEntries: false,
        isChannel: false,
      );
}

class _BrowserApi extends FakeApi {
  @override
  Future<MediaInfo> getInfo(String url) async {
    if (url == 'https://example.org/movie') {
      throw PlatformException(code: 'E01', message: 'Unsupported URL');
    }
    return super.getInfo(url);
  }
}

void main() {
  testWidgets(
    'browser sheet can cancel and recheck before saving one selection',
    (tester) async {
      const channel = DownloadController.browserChannel;
      final messenger = tester.binding.defaultBinaryMessenger;
      final api = FakeApi();
      final c = Get.put(
        DownloadController(
          api,
          AppDatabase(NativeDatabase.memory()),
          const Stream.empty(),
        ),
      );
      const url = 'https://example.org/master.m3u8';
      Future<Object?> incoming(String method) async {
        Object? reply;
        await messenger.handlePlatformMessage(
          channel.name,
          channel.codec.encodeMethodCall(
            MethodCall(method, {'url': url, 'duration': 43, 'private': true}),
          ),
          (data) {
            reply = channel.codec.decodeEnvelope(data!);
          },
        );
        return reply;
      }

      var opens = 0;
      messenger.setMockMethodCallHandler(channel, (call) async {
        if (call.method != 'home') return null;
        if (++opens > 1) return 'downloads';
        c.settings.value = c.settings.value!.copyWith(quickDownload: true);
        final response = await incoming('lookup') as Map;
        // The app behind the browser must not show a private video or load its picture.
        expect(c.fromPrivate, isTrue);
        expect(api.privateLookups, [true]);
        await tester.pump();
        expect(find.byType(FormatPicker), findsNothing);
        expect((response['labels'] as List).first, contains('720p'));
        final before = api.cancelledLookups;
        await incoming('cancelLookup');
        expect(api.cancelledLookups, before + 1);
        expect(c.info.value, isNull);
        expect(api.queued, isEmpty);
        await incoming('lookup');
        return {
          'choice': 0,
          'url': url,
          'name': 'Browser sample',
          'selected': <String>[],
        };
      });
      addTearDown(() => messenger.setMockMethodCallHandler(channel, null));
      await tester.pumpWidget(const StrawApp());
      await tester.pumpAndSettle();
      await agree(tester);
      await tester.pumpAndSettle();

      expect(opens, 2);
      expect(api.queued.single.outputName, 'Browser sample');
      expect(api.queued.single.choice.maxHeight, 720);
      expect(api.queued.single.durationSec, 43);
      expect(api.queued.single.isPrivate, isTrue);
      await tester.pumpWidget(const SizedBox());
      Get.delete<DownloadController>();
      await tester.pumpAndSettle();
    },
  );
  testWidgets('a file from the browser is queued as the site described it', (
    tester,
  ) async {
    const channel = DownloadController.browserChannel;
    final messenger = tester.binding.defaultBinaryMessenger;
    final api = FakeApi();
    final db = AppDatabase(NativeDatabase.memory());
    Get.put(DownloadController(api, db, const Stream.empty()));
    Future<Object?> send(String method, [Object? args]) async {
      Object? reply;
      await messenger.handlePlatformMessage(
        channel.name,
        channel.codec.encodeMethodCall(MethodCall(method, args)),
        (data) => reply = channel.codec.decodeEnvelope(data!),
      );
      return reply;
    }

    Map file({bool again = false, String url = 'https://e.org/a%2Fb.pdf'}) => {
      'url': url,
      'name': 'Report.pdf',
      'mime': 'application/pdf',
      'size': 12,
      'userAgent': 'UA',
      'referer': 'https://e.org/',
      'private': true,
      'again': again,
    };
    // While the browser is open.
    Future<void> checks() async {
      expect(await send('saveFile', file()), {'status': 'added'});
      final task = api.queued.single;
      expect(task.url, 'https://e.org/a%2Fb.pdf');
      expect(task.choice.kind, MediaKind.file);
      expect(task.outputName, 'Report.pdf');
      expect(task.outputTreeUri, standardFolder);
      expect(task.file!.name, 'Report.pdf');
      expect(task.file!.sizeBytes, 12);
      expect(task.file!.referer, 'https://e.org/');
      expect(task.file!.isPrivate, isTrue);
      expect(task.isPrivate, isTrue);

      api.duplicate = true;
      expect(await send('saveFile', file()), {'status': 'queued'});
      api.duplicate = false;
      for (final bad in ['http://e.org/a', 'blob:https://e.org/1', 'x']) {
        expect(
          (await send('saveFile', file(url: bad)) as Map)['status'],
          'failed',
        );
      }
      expect(api.queued, hasLength(1));

      await importFiles(db, [
        CompletedTask(
          taskId: 1,
          sourceUrl: task.url,
          normalisedUrl: task.normalisedUrl,
          title: 'Report.pdf',
          kind: MediaKind.file,
          choice: FormatChoice(kind: MediaKind.file),
          formatLabel: 'PDF',
          contentUri: 'content://downloads/1',
          displayName: 'Report.pdf',
          mimeType: 'application/pdf',
          sizeBytes: 12,
          completedAtMs: 1,
        ),
      ]);
      expect(await send('saveFile', file()), {
        'status': 'exists',
        'name': 'Report.pdf',
      });
      expect(await send('openFile', task.url), isNull);
      expect(api.opened, ['content://downloads/1']);
      api.noApp = true;
      expect(await send('openFile', task.url), 'No app');
      expect(
        await send('openFile', 'https://e.org/other'),
        'This file is no longer on your phone.',
      );
      expect(await send('saveFile', file(again: true)), {'status': 'added'});
    }

    var done = 0;
    messenger.setMockMethodCallHandler(channel, (call) async {
      if (call.method == 'home' && done++ == 0) await checks();
      return null;
    });
    addTearDown(() => messenger.setMockMethodCallHandler(channel, null));
    await tester.pumpWidget(const StrawApp());
    await tester.pumpAndSettle();
    await agree(tester);
    await tester.pumpAndSettle();
    expect(done, greaterThan(0));
    expect(api.queued, hasLength(2));
    await tester.pumpWidget(const SizedBox());
    Get.delete<DownloadController>();
    await tester.pumpAndSettle();
  });

  test('a failed file never blames the engine', () {
    TaskSnapshot task(String code, {String? raw}) => TaskSnapshot(
      id: 1,
      sourceUrl: 'https://e.org/a.pdf',
      normalisedUrl: 'https://e.org/a.pdf',
      title: 'a.pdf',
      choice: FormatChoice(kind: MediaKind.file),
      status: TaskStatus.failed,
      downloadedBytes: 0,
      errorCode: code,
      rawError: raw,
      createdAtMs: 0,
    );
    for (final code in ['E02', 'E07', 'E12', 'E99', 'E05', 'E06', 'E09']) {
      final text = taskFailure(task(code, raw: 'HTTP Error 403')).toLowerCase();
      expect(text, isNot(contains('engine')), reason: code);
      expect(text, isNot(contains('video')), reason: code);
    }
    expect(taskFailure(task('E07')), 'The site no longer has this file.');
  });

  testWidgets('the new browser sheet adds a download without closing', (
    tester,
  ) async {
    const channel = DownloadController.browserChannel;
    final messenger = tester.binding.defaultBinaryMessenger;
    final api = FakeApi();
    final c = Get.put(
      DownloadController(
        api,
        AppDatabase(NativeDatabase.memory()),
        const Stream.empty(),
      ),
    );
    const url = 'https://example.org/story';
    Future<Object?> send(String method, [Object? args]) async {
      Object? reply;
      await messenger.handlePlatformMessage(
        channel.name,
        channel.codec.encodeMethodCall(MethodCall(method, args)),
        (data) => reply = channel.codec.decodeEnvelope(data!),
      );
      return reply;
    }

    Map confirm({bool again = false, String? folder}) => {
      'url': url,
      'choice': 0,
      'name': 'Mine',
      'folder': folder,
      'selected': <String>['en'],
      'again': again,
    };
    var opens = 0;
    messenger.setMockMethodCallHandler(channel, (call) async {
      if (call.method != 'home' || ++opens > 1) return null;
      final reply = await send('lookup', {'url': url}) as Map;
      final rows = reply['rows'] as List;
      expect(rows.length, (reply['labels'] as List).length);
      expect((rows.first as Map)['name'], '720p');
      expect(reply['video'], 0);

      api.duplicate = true;
      expect(await send('confirm', confirm()), {'status': 'queued'});
      api
        ..duplicate = false
        ..lostFolder = true;
      expect(await send('confirm', confirm(folder: 'content://gone')), {
        'status': 'folder',
        'error': 'Choose it again.',
      });
      api.lostFolder = false;
      expect(
        (await send('confirm', {...confirm(), 'url': 'https://other.org/'})
            as Map)['status'],
        'failed',
      );
      expect(api.queued, isEmpty);
      expect(c.info.value, isNotNull, reason: 'the sheet can try again');

      expect(await send('confirm', confirm()), {'status': 'added'});
      expect(c.info.value, isNull);
      expect(c.browsing.value, isTrue);
      final task = api.queued.single;
      expect(task.isPrivate, isFalse);
      expect(task.outputName, 'Mine');
      expect(task.subtitleLangs, ['en']);
      expect(task.outputTreeUri, standardFolder);
      expect(
        (await send('confirm', confirm()) as Map)['status'],
        'failed',
        reason: 'one confirmation, one task',
      );
      return null;
    });
    addTearDown(() => messenger.setMockMethodCallHandler(channel, null));
    await tester.pumpWidget(const StrawApp());
    await tester.pumpAndSettle();
    await agree(tester);
    await tester.pumpAndSettle();
    expect(api.queued, hasLength(1));
    expect(c.error.value, isEmpty);
    await tester.pumpWidget(const SizedBox());
    Get.delete<DownloadController>();
    await tester.pumpAndSettle();
  });
  for (final theme in [ThemeChoice.light, ThemeChoice.dark]) {
    testWidgets('screens hold at 320 dp and 200% text (${theme.name})', (
      tester,
    ) async {
      tester.view.physicalSize = const Size(320, 640);
      tester.view.devicePixelRatio = 1;
      tester.platformDispatcher.textScaleFactorTestValue = 2;
      addTearDown(tester.view.reset);
      addTearDown(tester.platformDispatcher.clearAllTestValues);
      TaskSnapshot task(int id, TaskStatus status) => TaskSnapshot(
        id: id,
        sourceUrl: 'https://example.org/$id',
        normalisedUrl: 'https://example.org/$id',
        title: 'A rather long title for download number $id',
        choice: FormatChoice(kind: MediaKind.video),
        status: status,
        percent: 42,
        speedBps: 3250586,
        etaSec: 75,
        downloadedBytes: 12345678,
        errorCode: status == TaskStatus.failed ? 'E99' : null,
        createdAtMs: 0,
      );
      final api = FakeApi()
        ..shown = [
          task(1, TaskStatus.downloading),
          task(2, TaskStatus.paused),
          task(3, TaskStatus.failed),
          task(4, TaskStatus.waitingForNetwork),
        ];
      final db = AppDatabase(NativeDatabase.memory());
      final c = Get.put(DownloadController(api, db, const Stream.empty()));
      final messenger = tester.binding.defaultBinaryMessenger;
      const channel = DownloadController.browserChannel;
      messenger.setMockMethodCallHandler(channel, (_) async => null);
      addTearDown(() => messenger.setMockMethodCallHandler(channel, null));
      await tester.pumpWidget(const StrawApp());
      // The running download keeps moving, so nothing here ever settles.
      await tester.pump(const Duration(seconds: 1));
      await tester.pump(const Duration(seconds: 1));
      await tester.ensureVisible(find.text('I agree'));
      await agree(tester);
      await tester.pump(const Duration(seconds: 1));
      await c.saveSettings(c.settings.value!.copyWith(theme: theme));
      for (final file in [1, 2]) {
        await db
            .into(db.savedFiles)
            .insert(
              SavedFilesCompanion.insert(
                nativeTaskId: file,
                contentUri: 'content://$file',
                displayName: 'A saved file with a long name $file.mp4',
                title: 'Title',
                mimeType: 'video/mp4',
                kind: MediaKind.video,
                sizeBytes: 5000000,
                sourceUrl: 'https://example.org/$file',
                normalisedUrl: 'https://example.org/$file',
                choiceKey: 'video',
                formatLabel: '1080p · H.264 · MP4',
                createdAtMs: file,
              ),
            );
      }
      for (final settings in [false, true]) {
        c.inSettings.value = settings;
        await tester.pump(const Duration(seconds: 1));
        for (var i = 0; i < 12; i++) {
          await tester.drag(
            find.byType(Scrollable).first,
            const Offset(0, -400),
          );
          await tester.pump(const Duration(milliseconds: 300));
          expect(
            tester.takeException(),
            isNull,
            reason: 'settings $settings, $i',
          );
        }
        // The end of each screen was reached.
        expect(
          settings
              ? find.text('Automatically, every 7 days on Wi-Fi')
              : find.text('A saved file with a long name 1').hitTestable(),
          findsOneWidget,
        );
      }
      await tester.pumpWidget(const SizedBox());
      Get.delete<DownloadController>();
      await tester.pump(const Duration(seconds: 1));
    }, timeout: const Timeout(Duration(seconds: 30)));
  }
  test('the start page names the download that is furthest on', () {
    TaskSnapshot task(String title, TaskStatus status, {int? speed}) =>
        TaskSnapshot(
          id: 1,
          sourceUrl: 'https://example.org/$title',
          normalisedUrl: 'https://example.org/$title',
          title: title,
          choice: FormatChoice(kind: MediaKind.video),
          status: status,
          percent: speed == null ? null : 42.4,
          speedBps: speed,
          etaSec: speed == null ? null : 75,
          downloadedBytes: 0,
          createdAtMs: 0,
        );
    expect(runningSummary([task('a', TaskStatus.failed)]), {'count': 0});
    expect(
      runningSummary([
        task('a', TaskStatus.queued),
        task('b', TaskStatus.downloading, speed: 3250586),
        task('c', TaskStatus.paused),
      ]),
      {
        'count': 2,
        'title': 'b',
        'percent': 42,
        'detail': 'Downloading · 42% · 3.1 MB/s · 1m 15s left',
      },
    );
  });
  test('the quality from Settings is preselected', () {
    VideoOption v(int height) => VideoOption(
      height: height,
      codecLabel: 'H.264',
      container: 'MP4',
      needsProcessing: false,
      mayNotPlayOnOldPhones: false,
    );
    MediaInfo media(List<int> heights) => MediaInfo(
      kind: InfoKind.single,
      sourceUrl: 'https://example.org/v',
      id: 'id',
      extractorKey: 'Generic',
      title: 'Clip',
      isLive: false,
      hasDrm: false,
      videoOptions: heights.map(v).toList(),
      audioOptions: [
        AudioOption(format: AudioFormat.m4a, needsConversion: false),
        AudioOption(format: AudioFormat.mp3, needsConversion: true),
      ],
      subtitles: [],
      entries: [],
      hasMoreEntries: false,
      isChannel: false,
    );
    int? video(List<int> heights, int? limit) => preferredRows(
      media(heights),
      AppSettings(defaultMaxHeight: limit),
    ).video;
    expect(video([2160, 1080, 720], 1080), 1);
    expect(video([2160, 1440, 720], 1080), 2);
    expect(video([2160, 1440], 1080), 1, reason: 'the lowest offered');
    expect(video([1080, 720], null), 0);
    expect(video([], 1080), isNull);
    expect(
      preferredRows(
        media([720]),
        const AppSettings(defaultAudioFormat: AudioFormat.mp3),
      ).audio,
      2,
    );
  });
  testWidgets('browser sheet gets a list, or the reason nothing can be saved', (
    tester,
  ) async {
    const channel = DownloadController.browserChannel;
    final messenger = tester.binding.defaultBinaryMessenger;
    final api = FakeApi();
    Get.put(
      DownloadController(
        api,
        AppDatabase(NativeDatabase.memory()),
        const Stream.empty(),
      ),
    );
    Future<Map> lookup() async {
      Object? reply;
      await messenger.handlePlatformMessage(
        channel.name,
        channel.codec.encodeMethodCall(
          const MethodCall('lookup', {'url': 'https://example.org/story'}),
        ),
        (data) => reply = channel.codec.decodeEnvelope(data!),
      );
      return reply as Map;
    }

    final replies = <Map>[];
    var opens = 0;
    messenger.setMockMethodCallHandler(channel, (call) async {
      if (call.method != 'home') return null;
      if (++opens > 1) return 'downloads';
      final single = await api.getInfo('https://example.org/story');
      MultiEntry entry(int i, String url, [String? code]) => MultiEntry(
        index: i,
        url: url,
        title: 'Part $i',
        durationSec: 60,
        unavailableCode: code,
      );
      api.playlist = MediaInfo(
        kind: InfoKind.multi,
        sourceUrl: single.sourceUrl,
        id: 'id',
        extractorKey: 'Generic',
        title: 'Two clips',
        isLive: false,
        hasDrm: false,
        videoOptions: [],
        audioOptions: [],
        subtitles: [],
        infoToken: 'cached',
        entries: [
          entry(1, 'http://example.org/1'),
          entry(2, 'https://example.org/2'),
          entry(3, 'https://example.org/3', 'E07'),
          entry(4, 'internal:4'),
        ],
        hasMoreEntries: true,
        isChannel: false,
      );
      replies.add(await lookup());
      api.playlist = single..hasDrm = true;
      replies.add(await lookup());
      api.active = 1;
      replies.add(await lookup());
      api.active = null;
      for (final answer in [
        'HTTP Error 406: Not Acceptable',
        'The extractor is attempting impersonation',
        'Unable to extract metadata',
      ]) {
        api.siteAnswer = answer;
        replies.add(await lookup());
      }
      return null;
    });
    addTearDown(() => messenger.setMockMethodCallHandler(channel, null));
    await tester.pumpWidget(const StrawApp());
    await tester.pumpAndSettle();
    await agree(tester);
    await tester.pumpAndSettle();

    expect(replies[0]['title'], 'Two clips');
    expect(replies[0]['more'], isTrue);
    expect(replies[0]['entries'], [
      ['Part 1', 'https://example.org/1', 60],
      ['Part 2', 'https://example.org/2', 60],
    ]);
    expect(replies[1]['code'], 'E03');
    expect(replies[1]['error'], contains('copy'));
    expect(replies[2]['code'], 'QUEUED');
    expect(replies[2]['error'], isNotEmpty);
    expect(replies.skip(3).map((r) => r['code']), ['SITE', 'SITE', 'E99']);
    expect(replies[3]['error'], contains('blocked'));
    expect(api.queued, isEmpty);
    await tester.pumpWidget(const SizedBox());
    Get.delete<DownloadController>();
    await tester.pumpAndSettle();
  });
  testWidgets(
    'browser rejects mismatched video without a thumbnail, formats or queue entry',
    (tester) async {
      final api = FakeApi()
        ..launch = 'downloads'
        ..wrongVideo = true;
      final c = Get.put(
        DownloadController(
          api,
          AppDatabase(NativeDatabase.memory()),
          const Stream.empty(),
        ),
      );
      await tester.pumpWidget(const StrawApp());
      await tester.pumpAndSettle();
      await agree(tester);
      await tester.pumpAndSettle();
      c.settings.value = c.settings.value!.copyWith(quickDownload: true);
      c.link.text = 'https://example.org/player';
      await c.inspect(
        browserSource: Uri.parse('https://example.org/master.m3u8'),
        playerSeconds: 3577,
      );
      await tester.pumpAndSettle();
      expect(c.info.value, isNull);
      expect(api.queued, isEmpty);
      expect(find.textContaining('different video'), findsOneWidget);
      expect(find.text('Back to video'), findsOneWidget);
      expect(find.byType(FormatPicker), findsNothing);
      await tester.pumpWidget(const SizedBox());
      Get.delete<DownloadController>();
      await tester.pumpAndSettle();
    },
  );
  testWidgets(
    'Cold notification opens downloads even with a saved browser preference',
    (tester) async {
      final db = AppDatabase(NativeDatabase.memory());
      await db
          .into(db.settingsEntries)
          .insert(const SettingsEntry(key: 'appMode', value: 'browser'));
      final api = FakeApi()..launch = 'downloads';
      final c = Get.put(DownloadController(api, db, const Stream.empty()));
      final messenger = tester.binding.defaultBinaryMessenger;
      const channel = DownloadController.browserChannel;
      final calls = <MethodCall>[];
      final themes = <String>[];
      final private = <bool>[];
      messenger.setMockMethodCallHandler(channel, (call) async {
        if (call.method == 'settings') {
          themes.add((call.arguments as Map)['theme'] as String);
          private.add((call.arguments as Map)['showPrivate'] as bool);
          return null;
        }
        calls.add(call);
        return 'downloads';
      });
      addTearDown(() => messenger.setMockMethodCallHandler(channel, null));
      await tester.pumpWidget(const StrawApp());
      await tester.pumpAndSettle();
      await agree(tester);
      await tester.pumpAndSettle();
      expect(calls, isEmpty);
      expect(find.text('Downloads'), findsOneWidget);
      c.onLaunchUri('browser');
      await tester.pumpAndSettle();
      expect(calls.single.arguments, true);
      expect(themes, ['system']);
      await c.saveSettings(
        c.settings.value!.copyWith(theme: ThemeChoice.light),
      );
      expect(themes, ['system', 'light']);
      await tester.pumpAndSettle();
      await tester.tap(find.byTooltip('Back to browser'));
      await tester.pumpAndSettle();
      expect(calls.last.arguments, false);
      expect(themes, ['system', 'light', 'light']);
      expect(private, everyElement(isFalse));
      await c.saveSettings(c.settings.value!.copyWith(showPrivateTabs: true));
      expect(private.last, isTrue);
      expect(
        (await db.select(db.settingsEntries).get()).map(
          (e) => '${e.key}=${e.value}',
        ),
        contains('private.capture=true'),
      );
      await tester.pumpWidget(const SizedBox());
      Get.delete<DownloadController>();
      await tester.pumpAndSettle();
    },
  );
  testWidgets(
    'Launcher opens browser, Downloads returns to browser and Quick download focuses link',
    (tester) async {
      final db = AppDatabase(NativeDatabase.memory());
      final api = FakeApi();
      final c = Get.put(DownloadController(api, db, const Stream.empty()));
      final methods = <String>[];
      final messenger = tester.binding.defaultBinaryMessenger;
      const channel = DownloadController.browserChannel;
      messenger.setMockMethodCallHandler(channel, (call) async {
        if (call.method == 'settings') return null;
        methods.add(call.method);
        return call.method == 'home'
            ? (methods.length == 1 ? 'downloads' : 'settings')
            : null;
      });
      addTearDown(() => messenger.setMockMethodCallHandler(channel, null));
      await tester.pumpWidget(const StrawApp());
      await tester.pumpAndSettle();
      await agree(tester);
      await tester.pumpAndSettle();
      expect(methods, ['home']);
      expect(find.text('Downloads'), findsOneWidget);
      expect(find.text('No downloads yet'), findsOneWidget);
      expect(find.text('Settings'), findsNothing);
      await tester.binding.handlePopRoute();
      await tester.pumpAndSettle();
      expect(methods, ['home', 'home']);
      expect(find.text('Settings'), findsOneWidget);
      expect(find.byType(FloatingActionButton), findsNothing);
      expect(find.text('App mode'), findsNothing);
      c.onLaunchUri('add');
      await tester.pumpAndSettle();
      expect(c.linkFocus.hasFocus, isTrue);
      c.onLaunchUri('downloads');
      await tester.pumpAndSettle();
      expect(find.text('Video link'), findsNothing);
      c.onLaunchUri('https://example.org/');
      await tester.pumpAndSettle();
      expect(methods.last, 'open');
      expect(api.queued, isEmpty);
      await tester.pumpWidget(const SizedBox());
      Get.delete<DownloadController>();
      await tester.pumpAndSettle();
    },
  );
  testWidgets(
    'unsupported share opens browser only on tap and always asks for quality',
    (tester) async {
      final api = _BrowserApi();
      final c = Get.put(
        DownloadController(
          api,
          AppDatabase(NativeDatabase.memory()),
          const Stream.empty(),
          sharing: true,
        ),
      );
      final messenger = tester.binding.defaultBinaryMessenger;
      const channel = DownloadController.browserChannel;
      var opens = 0;
      messenger.setMockMethodCallHandler(channel, (call) async {
        if (call.method == 'settings') return null;
        expect(call.method, 'open');
        expect(call.arguments, 'https://example.org/movie');
        opens++;
        return opens == 1
            ? null
            : {'url': 'https://cdn.example.org/video.m3u8', 'duration': 3577};
      });
      addTearDown(() => messenger.setMockMethodCallHandler(channel, null));
      await tester.pumpWidget(const StrawApp(share: true));
      await tester.pumpAndSettle();
      await agree(tester);
      await tester.pumpAndSettle();
      expect(opens, 0);
      c.settings.value = c.settings.value!.copyWith(quickDownload: true);
      final open = find.text('Open in Straw Browser');
      await tester.ensureVisible(open);
      await tester.pumpAndSettle();
      await tester.tap(open);
      await tester.pumpAndSettle();
      expect(c.link.text, contains('example.org/movie'));
      expect(api.queued, isEmpty);
      await tester.tap(open);
      await tester.pumpAndSettle();
      expect(opens, 2);
      expect(api.expectedDuration, 3577);
      expect(api.queued, isEmpty);
      await tester.tap(find.textContaining('720p'));
      await tester.pumpAndSettle();
      expect(api.queued, isEmpty);
      await tester.enterText(find.byType(TextField).last, 'Test flower');
      await tester.tap(find.text('Download').last);
      await tester.pumpAndSettle();
      expect(api.queued.single.outputName, 'Test flower');
      expect(api.queued.single.url, 'https://cdn.example.org/video.m3u8');
      expect(api.queued.single.choice.maxHeight, 720);
      await tester.pumpWidget(const SizedBox());
      Get.delete<DownloadController>();
      await tester.pumpAndSettle();
    },
  );
  testWidgets(
    'a page with several videos in a private tab is reviewed one by one',
    (tester) async {
      final api = _BrowserApi();
      final c = Get.put(
        DownloadController(
          api,
          AppDatabase(NativeDatabase.memory()),
          const Stream.empty(),
          sharing: true,
        ),
      );
      final messenger = tester.binding.defaultBinaryMessenger;
      const channel = DownloadController.browserChannel;
      messenger.setMockMethodCallHandler(
        channel,
        (call) async => call.method == 'settings'
            ? null
            : {'url': 'https://example.org/list', 'private': true},
      );
      addTearDown(() => messenger.setMockMethodCallHandler(channel, null));
      await tester.pumpWidget(const StrawApp(share: true));
      await tester.pumpAndSettle();
      await agree(tester);
      await tester.pumpAndSettle();
      api.playlist = MediaInfo(
        kind: InfoKind.multi,
        sourceUrl: 'https://example.org/list',
        id: 'id',
        extractorKey: 'Generic',
        title: 'Two clips',
        isLive: false,
        hasDrm: false,
        videoOptions: [],
        audioOptions: [],
        subtitles: [],
        entries: [
          MultiEntry(index: 1, url: 'http://example.org/1', title: 'Part 1'),
          MultiEntry(index: 2, url: 'internal:2', title: 'Part 2'),
        ],
        hasMoreEntries: false,
        isChannel: false,
      );
      final open = find.text('Open in Straw Browser');
      await tester.ensureVisible(open);
      await tester.pumpAndSettle();
      await tester.tap(open);
      await tester.pumpAndSettle();
      expect(find.text('Choose a video'), findsOneWidget);
      expect(find.byType(CheckboxListTile), findsNothing);
      expect(find.textContaining('Saved files remain'), findsOneWidget);
      api.playlist = null;
      await tester.tap(find.text('Part 2'));
      await tester.pumpAndSettle();
      expect(c.info.value!.kind, InfoKind.multi);
      await tester.tap(find.text('Part 1'));
      await tester.pumpAndSettle();
      expect(c.info.value!.sourceUrl, 'https://example.org/1');
      expect(c.fromPrivate, isTrue);
      expect(find.byType(Image), findsNothing);
      await tester.ensureVisible(find.textContaining('720p'));
      await tester.pumpAndSettle();
      await tester.tap(find.textContaining('720p'));
      await tester.pumpAndSettle();
      expect(find.text('File name'), findsOneWidget);
      expect(api.queued, isEmpty);
      await tester.pumpWidget(const SizedBox());
      Get.delete<DownloadController>();
      await tester.pumpAndSettle();
    },
  );
  setUp(() => Get.testMode = true);
  tearDown(Get.reset);
  test('direct files with unknown height keep their original format label', () {
    expect(
      videoLabel(
        VideoOption(
          height: 0,
          codecLabel: 'Original',
          container: 'MP4',
          needsProcessing: false,
          mayNotPlayOnOldPhones: false,
        ),
      ),
      'Original · MP4',
    );
    expect(
      videoLabel(
        VideoOption(
          height: 640,
          codecLabel: 'H.264',
          container: 'MP4',
          needsProcessing: false,
          mayNotPlayOnOldPhones: false,
          silent: true,
        ),
      ),
      '640p · H.264 · MP4 · No sound',
    );
  });

  testWidgets('Share Straw sends only the public download link and label', (
    tester,
  ) async {
    final calls = <MethodCall>[];
    final messenger = tester.binding.defaultBinaryMessenger;
    messenger.setMockMethodCallHandler(Diagnostics.channel, (call) async {
      // Startup may record the test environment's simulated update failure.
      if (!const ['record', 'origin'].contains(call.method)) calls.add(call);
      return null;
    });
    addTearDown(
      () => messenger.setMockMethodCallHandler(Diagnostics.channel, null),
    );
    Get.put(
      DownloadController(
        FakeApi()..launch = 'downloads',
        AppDatabase(NativeDatabase.memory()),
        const Stream.empty(),
      ),
    );
    await tester.pumpWidget(const StrawApp());
    await tester.pumpAndSettle();
    await agree(tester);
    await tester.pumpAndSettle();
    Get.find<DownloadController>().inSettings.value = true;
    await tester.pumpAndSettle();
    await tester.scrollUntilVisible(
      find.text('Share Straw'),
      250,
      scrollable: find.byType(Scrollable).first,
    );
    await tester.pumpAndSettle();
    expect(calls, isEmpty);
    await tester.tap(find.text('Share Straw'));
    await tester.pumpAndSettle();
    expect(calls.single.method, 'shareApp');
    expect(
      calls.single.arguments,
      'Save videos to your gallery with Straw for Android. No ads.\n'
      'https://shajed99.github.io/straw/',
    );
    await tester.pumpWidget(const SizedBox());
    Get.delete<DownloadController>();
    await tester.pumpAndSettle();
  });

  testWidgets('reviewing a report is local until Share is selected', (
    tester,
  ) async {
    final calls = <MethodCall>[];
    final messenger = tester.binding.defaultBinaryMessenger;
    messenger.setMockMethodCallHandler(Diagnostics.channel, (call) async {
      if (call.method != 'origin') calls.add(call);
      return call.method == 'read' ? 'Lookup HTTP 403' : null;
    });
    addTearDown(
      () => messenger.setMockMethodCallHandler(Diagnostics.channel, null),
    );
    final controller = Get.put(
      DownloadController(
        FakeApi(),
        AppDatabase(NativeDatabase.memory()),
        const Stream.empty(),
      ),
    );
    await tester.pumpWidget(const StrawApp());
    await tester.pumpAndSettle();
    final report = reportIssue(controller);
    await tester.pumpAndSettle();
    await tester.enterText(
      find.widgetWithText(TextField, 'Website'),
      'https://example.com/private?id=1',
    );
    await tester.enterText(
      find.widgetWithText(TextField, 'Steps'),
      'Held the video',
    );
    await tester.tap(find.text('Next'));
    await tester.pumpAndSettle();
    expect(
      tester.widget<SelectableText>(find.byType(SelectableText)).data,
      allOf(
        contains('Lookup HTTP 403'),
        startsWith('Website: example.com\nWhat I tapped: Held the video\n'),
      ),
    );
    expect(calls.map((e) => e.method), ['read']);
    await tester.tap(find.text('Share'));
    await tester.pumpAndSettle();
    await report;
    expect(calls.last.method, 'share');
    expect(calls.last.arguments, contains('Android API 33'));
    expect(calls.last.arguments, isNot(contains('https://')));
    await tester.pumpWidget(const SizedBox());
    Get.delete<DownloadController>();
    await tester.pumpAndSettle();
  });

  for (final origin in const ['official', 'other', '']) {
    testWidgets('the official page is told once, for "$origin"', (
      tester,
    ) async {
      final messenger = tester.binding.defaultBinaryMessenger;
      messenger.setMockMethodCallHandler(
        Diagnostics.channel,
        (call) async => call.method == 'origin' ? origin : null,
      );
      addTearDown(
        () => messenger.setMockMethodCallHandler(Diagnostics.channel, null),
      );
      tester.view.devicePixelRatio = 1;
      tester.view.physicalSize = const Size(320, 640);
      tester.platformDispatcher.textScaleFactorTestValue = 2;
      addTearDown(tester.view.reset);
      addTearDown(tester.platformDispatcher.clearTextScaleFactorTestValue);
      final db = AppDatabase(NativeDatabase.memory());
      // A user of an earlier version: the rules are accepted already.
      await db
          .into(db.settingsEntries)
          .insert(const SettingsEntry(key: 'notice.accepted', value: '1'));
      final c = Get.put(
        DownloadController(
          FakeApi()..launch = 'downloads',
          db,
          const Stream.empty(),
        ),
      );
      await tester.pumpWidget(const StrawApp());
      await tester.pumpAndSettle();
      expect(tester.takeException(), isNull);
      expect(find.text('Open official page'), findsOneWidget);
      expect(c.accepted.value, isFalse);
      expect(
        find.text('You have the official version.'),
        origin == 'official' ? findsOneWidget : findsNothing,
      );
      expect(
        find.text("This copy isn't the official version."),
        origin == 'other' ? findsOneWidget : findsNothing,
      );
      await tester.tap(find.text('OK'));
      await tester.pumpAndSettle();
      expect(c.accepted.value, isTrue);
      final kept = await db.select(db.settingsEntries).get();
      expect(kept.map((r) => r.key), contains('notice.official'));
      await c.tellOfficial();
      await tester.pumpAndSettle();
      expect(find.text('Open official page'), findsNothing);

      await tester.pumpWidget(
        const MaterialApp(home: Scaffold(body: OriginTile())),
      );
      expect(
        find.text('Official version'),
        origin == 'official' ? findsOneWidget : findsNothing,
      );
      expect(
        find.text('Not an official version'),
        origin == 'other' ? findsOneWidget : findsNothing,
      );
      await tester.pumpWidget(const SizedBox());
      Get.delete<DownloadController>();
      await tester.pumpAndSettle();
    });
  }

  testWidgets('the questions hold at 320 dp, 200% text and a keyboard', (
    tester,
  ) async {
    tester.view.devicePixelRatio = 1;
    tester.view.physicalSize = const Size(320, 640);
    tester.view.viewInsets = const FakeViewPadding(bottom: 280);
    tester.platformDispatcher.textScaleFactorTestValue = 2;
    addTearDown(tester.view.reset);
    addTearDown(tester.platformDispatcher.clearTextScaleFactorTestValue);
    for (final questions in const [ReportQuestions(), IdeaQuestions()]) {
      await tester.pumpWidget(MaterialApp(home: questions));
      await tester.pumpAndSettle();
      expect(tester.takeException(), isNull);
      await tester.ensureVisible(find.byType(TextField).last);
      await tester.pumpAndSettle();
      expect(find.text('Next').hitTestable(), findsOneWidget);
      expect(find.byType(TextField).last.hitTestable(), findsOneWidget);
    }
  });

  testWidgets('an idea needs words and carries no errors or phone details', (
    tester,
  ) async {
    final calls = <MethodCall>[];
    final messenger = tester.binding.defaultBinaryMessenger;
    messenger.setMockMethodCallHandler(Diagnostics.channel, (call) async {
      if (!const ['record', 'origin'].contains(call.method)) calls.add(call);
      return call.method == 'read' ? 'Lookup HTTP 403' : null;
    });
    addTearDown(
      () => messenger.setMockMethodCallHandler(Diagnostics.channel, null),
    );
    final controller = Get.put(
      DownloadController(
        FakeApi(),
        AppDatabase(NativeDatabase.memory()),
        const Stream.empty(),
      ),
    );
    await tester.pumpWidget(const StrawApp());
    await tester.pumpAndSettle();
    final idea = suggestIdea(controller);
    await tester.pumpAndSettle();
    final next = find.widgetWithText(FilledButton, 'Next');
    expect(tester.widget<FilledButton>(next).onPressed, isNull);
    await tester.enterText(
      find.widgetWithText(TextField, 'Your idea'),
      'Save at night',
    );
    await tester.pump();
    await tester.tap(next);
    await tester.pumpAndSettle();
    expect(calls, isEmpty);
    await tester.tap(find.text('Share'));
    await tester.pumpAndSettle();
    await idea;
    expect(calls.single.method, 'shareIdea');
    expect(
      calls.single.arguments,
      allOf(
        contains('Save at night'),
        isNot(contains('403')),
        isNot(contains('Android')),
      ),
    );
    await tester.pumpWidget(const SizedBox());
    Get.delete<DownloadController>();
    await tester.pumpAndSettle();
  });

  testWidgets('Downloads does not flash up before the browser', (tester) async {
    const channel = MethodChannel('straw/browser');
    final messenger = tester.binding.defaultBinaryMessenger;
    final closed = Completer<Object?>();
    messenger.setMockMethodCallHandler(
      channel,
      (call) => call.method == 'home' ? closed.future : Future.value(),
    );
    addTearDown(() => messenger.setMockMethodCallHandler(channel, null));
    Get.put(
      DownloadController(
        FakeApi(),
        AppDatabase(NativeDatabase.memory()),
        const Stream.empty(),
      ),
    );
    await tester.pumpWidget(const StrawApp());
    await tester.pumpAndSettle();
    await agree(tester);
    await tester.pumpAndSettle();
    expect(find.byType(Home), findsNothing);
    closed.complete('downloads');
    await tester.pumpAndSettle();
    expect(find.byType(Home), findsOneWidget);
    expect(find.text('Downloads'), findsOneWidget);
    await tester.pumpWidget(const SizedBox());
    Get.delete<DownloadController>();
    await tester.pumpAndSettle();
  });
  testWidgets('the last choice stands above the phone buttons', (tester) async {
    const strip = 48.0;
    tester.view.devicePixelRatio = 1;
    tester.view.physicalSize = const Size(390, 400);
    tester.view.padding = const FakeViewPadding(bottom: strip);
    tester.view.viewPadding = const FakeViewPadding(bottom: strip);
    addTearDown(tester.view.reset);
    String? chosen;
    await tester.pumpWidget(
      MaterialApp(
        home: Scaffold(
          body: ChoiceRow<String>(
            'Theme',
            value: 'System',
            values: const ['System', 'Light', 'Dark'],
            label: (v) => v,
            onChosen: (v) => chosen = v,
          ),
        ),
      ),
    );
    await tester.tap(find.text('Theme'));
    await tester.pumpAndSettle();
    final last = find.widgetWithText(ListTile, 'Dark');
    expect(tester.getRect(last).bottom, lessThanOrEqualTo(400 - strip));
    await tester.tap(last);
    await tester.pumpAndSettle();
    expect(chosen, 'Dark');
  });

  testWidgets('home rejects missing links and switches to settings', (
    tester,
  ) async {
    Get.put(
      DownloadController(
        FakeApi()..launch = 'downloads',
        AppDatabase(NativeDatabase.memory()),
        const Stream.empty(),
      ),
    );
    await tester.pumpWidget(const StrawApp());
    await tester.pumpAndSettle();
    await agree(tester);
    await tester.pumpAndSettle();
    await tester.tap(find.text('Add link'));
    await tester.pumpAndSettle();
    final link = tester.widget<TextField>(find.byType(TextField).first);
    expect(link.autocorrect, isFalse);
    expect(link.enableSuggestions, isFalse);
    await tester.tap(find.text('Find formats'));
    await tester.pumpAndSettle();
    expect(find.text('Paste a valid video link.'), findsOneWidget);
    Get.find<DownloadController>().engine.value = EngineState(
      version: '1',
      latestKnown: '2',
      updating: false,
    );
    await tester.pumpAndSettle();
    expect(find.byType(EnginePanel), findsNothing);
    Get.find<DownloadController>().inSettings.value = true;
    await tester.pumpAndSettle();
    expect(find.text('Theme'), findsOneWidget);
    Get.find<DownloadController>().report(
      PlatformException(
        code: 'E99',
        message: 'Could not check for an engine update',
      ),
    );
    await tester.pumpAndSettle();
    expect(find.text('Could not check for an engine update'), findsOneWidget);
    await tester.scrollUntilVisible(
      find.byType(EnginePanel),
      300,
      scrollable: find.byType(Scrollable).first,
    );
    expect(find.text('Update engine'), findsOneWidget);
    // A newer version may have come out since.
    expect(
      find.descendant(
        of: find.byType(EnginePanel),
        matching: find.text('Check for updates'),
      ),
      findsOneWidget,
    );
    expect(tester.takeException(), isNull);
    await tester.pumpWidget(const SizedBox());
    Get.delete<DownloadController>();
    await tester.pumpAndSettle();
  });
  testWidgets(
    'share chooses a format and passes the cached token to the queue',
    (tester) async {
      final api = FakeApi();
      Get.put(
        DownloadController(
          api,
          AppDatabase(NativeDatabase.memory()),
          const Stream.empty(),
          sharing: true,
        ),
      );
      await tester.pumpWidget(const StrawApp(share: true));
      await tester.pumpAndSettle();
      await agree(tester);
      await tester.pumpAndSettle();
      expect(find.byType(EnginePanel), findsNothing);
      expect(api.engineChecks, 0);
      await tester.tap(find.textContaining('720p'));
      await tester.pumpAndSettle();
      expect(api.queued.single.choice.maxHeight, 720);
      expect(api.queued.single.infoToken, 'cached');
      expect(api.closed, isTrue);
      await tester.pumpWidget(const SizedBox());
      Get.delete<DownloadController>();
      await tester.pumpAndSettle();
    },
  );
  testWidgets(
    'long playlist keeps quality visible and applies it only to selected videos',
    (tester) async {
      tester.view.devicePixelRatio = 1;
      tester.view.physicalSize = const Size(410, 920);
      addTearDown(tester.view.resetPhysicalSize);
      addTearDown(tester.view.resetDevicePixelRatio);
      final api = FakeApi();
      api.playlist = MediaInfo(
        kind: InfoKind.multi,
        sourceUrl: 'https://example.org/list',
        id: 'list',
        extractorKey: 'Generic',
        title: 'Example collection',
        isLive: false,
        hasDrm: false,
        videoOptions: [],
        audioOptions: [],
        subtitles: [],
        isChannel: true,
        hasMoreEntries: false,
        entries: List.generate(
          50,
          (i) => MultiEntry(
            index: i + 1,
            title: 'Sample $i',
            url: 'https://example.org/$i',
            unavailableCode: i == 2 ? 'E02' : null,
          ),
        ),
      );
      Get.put(
        DownloadController(
          api,
          AppDatabase(NativeDatabase.memory()),
          const Stream.empty(),
          sharing: true,
        ),
      );
      await tester.pumpWidget(const StrawApp(share: true));
      await tester.pumpAndSettle();
      await agree(tester);
      await tester.pumpAndSettle();
      expect(find.text('Download (0)').hitTestable(), findsOneWidget);
      await tester.tap(find.text('Select all'));
      await tester.pumpAndSettle();
      expect(find.text('Download (49)'), findsOneWidget);
      await tester.tap(find.text('Clear selection'));
      await tester.pumpAndSettle();
      await tester.tap(find.text('Sample 1'));
      await tester.pumpAndSettle();
      await tester.tap(find.text('1080p').hitTestable());
      await tester.pumpAndSettle();
      await tester.tap(find.text('480p').hitTestable().last);
      await tester.pumpAndSettle();
      expect(api.queued, isEmpty);
      await tester.drag(find.text('Sample 1'), const Offset(0, -470));
      await tester.pumpAndSettle();
      expect(find.text('480p').hitTestable(), findsOneWidget);
      await tester.tap(find.text('Download (1)'));
      await tester.pumpAndSettle();
      expect(api.queued.single.url, 'https://example.org/1');
      expect(api.queued.single.choice.maxHeight, 480);
      expect(api.closed, isTrue);
      await tester.pumpWidget(const SizedBox());
      Get.delete<DownloadController>();
      await tester.pumpAndSettle();
    },
  );

  for (final early in [true, false]) {
    testWidgets(
      'an active duplicate is a notice, not an error (early: $early)',
      (tester) async {
        final api = FakeApi()
          ..active = early ? 7 : null
          ..duplicate = !early;
        final c = Get.put(
          DownloadController(
            api,
            AppDatabase(NativeDatabase.memory()),
            const Stream.empty(),
            sharing: true,
          ),
        );
        await tester.pumpWidget(const StrawApp(share: true));
        await tester.pumpAndSettle();
        await agree(tester);
        await tester.pumpAndSettle();
        if (!early) {
          await tester.tap(find.textContaining('720p'));
          await tester.pumpAndSettle();
        }
        expect(find.text('Already in downloads'), findsOneWidget);
        expect(find.text('Copy error log'), findsNothing);
        expect(find.text('Report a problem'), findsNothing);
        expect(c.lastFailure, isNull);
        expect(api.closed, isFalse);
        await tester.pumpWidget(const SizedBox());
        Get.delete<DownloadController>();
        await tester.pumpAndSettle();
      },
    );
  }

  testWidgets('a 403 offers Update engine and retries only on a new version', (
    tester,
  ) async {
    final api = FakeApi()
      ..launch = 'downloads'
      ..shown = [
        TaskSnapshot(
          id: 5,
          sourceUrl: 'https://example.org/v',
          normalisedUrl: 'https://example.org/v',
          title: 'Refused video',
          status: TaskStatus.failed,
          choice: FormatChoice(kind: MediaKind.video),
          downloadedBytes: 0,
          errorCode: 'E99',
          rawError: 'ERROR: HTTP Error 403: Forbidden',
          createdAtMs: 1,
        ),
      ];
    Get.put(
      DownloadController(
        api,
        AppDatabase(NativeDatabase.memory()),
        const Stream.empty(),
      ),
    );
    await tester.pumpWidget(const StrawApp());
    await tester.pumpAndSettle();
    await agree(tester);
    await tester.pumpAndSettle();
    expect(find.text('Update engine'), findsNothing, reason: 'one short line');
    await tester.tap(find.text('Refused video'));
    await tester.pumpAndSettle();
    await tester.ensureVisible(find.text('Update engine'));
    await tester.tap(find.text('Update engine'));
    await tester.pumpAndSettle();
    expect(api.retried, isEmpty);
    api.newest = '2';
    await tester.tap(find.text('Update engine'));
    await tester.pumpAndSettle();
    expect(api.retried, [5]);
    expect(find.text('Copy error log'), findsNothing, reason: 'it is closed');
    await tester.pumpWidget(const SizedBox());
    Get.delete<DownloadController>();
    await tester.pumpAndSettle();
  });

  TaskSnapshot item(int id, TaskStatus status, {String? code, int? updated}) =>
      TaskSnapshot(
        updatedAtMs: updated,
        id: id,
        sourceUrl: 'https://example.org/$id',
        normalisedUrl: 'https://example.org/$id',
        title: 'Video $id',
        choice: FormatChoice(kind: MediaKind.video),
        status: status,
        downloadedBytes: 0,
        errorCode: code,
        createdAtMs: id,
      );
  Future<DownloadController> downloads(
    WidgetTester tester,
    FakeApi api,
    AppDatabase db,
  ) async {
    final messenger = tester.binding.defaultBinaryMessenger;
    const channel = DownloadController.browserChannel;
    messenger.setMockMethodCallHandler(channel, (_) async => null);
    addTearDown(() => messenger.setMockMethodCallHandler(channel, null));
    final c = Get.put(
      DownloadController(
        api..launch = 'downloads',
        db,
        const Stream<TaskEvent>.empty(),
      ),
    );
    await tester.pumpWidget(const StrawApp());
    await tester.pumpAndSettle();
    await agree(tester);
    await tester.pumpAndSettle();
    return c;
  }

  Future<void> save(AppDatabase db, int id, {bool audio = false}) => db
      .into(db.savedFiles)
      .insert(
        SavedFilesCompanion.insert(
          nativeTaskId: id,
          contentUri: 'content://$id',
          displayName: 'File $id.${audio ? 'm4a' : 'mp4'}',
          title: 'File $id',
          mimeType: audio ? 'audio/mp4' : 'video/mp4',
          kind: audio ? MediaKind.audio : MediaKind.video,
          sizeBytes: 5000000,
          sourceUrl: 'https://example.org/$id',
          normalisedUrl: 'https://example.org/$id',
          choiceKey: 'video',
          formatLabel: 'MP4',
          createdAtMs: id,
        ),
      );
  Future<void> leave(WidgetTester tester) async {
    await tester.pumpWidget(const SizedBox());
    Get.delete<DownloadController>();
    await tester.pumpAndSettle();
  }

  testWidgets('Downloads opens before every saved file was looked at', (
    tester,
  ) async {
    final db = AppDatabase(NativeDatabase.memory());
    final api = FakeApi();
    final messenger = tester.binding.defaultBinaryMessenger;
    const channel = DownloadController.browserChannel;
    messenger.setMockMethodCallHandler(
      channel,
      (call) async => call.method == 'home' ? 'downloads' : null,
    );
    addTearDown(() => messenger.setMockMethodCallHandler(channel, null));
    await save(db, 1);
    api.slowFiles = Completer<void>();
    Get.put(DownloadController(api, db, const Stream<TaskEvent>.empty()));
    await tester.pumpWidget(const StrawApp());
    await tester.pumpAndSettle();
    await agree(tester);
    await tester.pumpAndSettle();
    expect(find.text('Downloads'), findsOneWidget);
    expect(find.text('File 1'), findsOneWidget);
    api.slowFiles!.complete();
    await tester.pumpAndSettle();
    await leave(tester);
  });

  testWidgets('failures fold after three and are cleared together', (
    tester,
  ) async {
    final api = FakeApi()
      ..shown = [
        item(1, TaskStatus.paused),
        // The oldest download failed last, after a Retry.
        item(2, TaskStatus.failed, code: 'E05', updated: 100),
        for (var i = 3; i < 7; i++) item(i, TaskStatus.failed, code: 'E05'),
      ];
    await downloads(tester, api, AppDatabase(NativeDatabase.memory()));
    expect(find.text('In progress'), findsOneWidget);
    expect(find.text('Completed'), findsNothing);
    expect(find.text('Resume'), findsOneWidget);
    expect(find.text('Video 2'), findsOneWidget, reason: 'it failed last');
    expect(find.text('Video 6'), findsOneWidget);
    expect(find.text('Video 4'), findsNothing);
    expect(find.text('Video 3'), findsNothing);
    await tester.tap(find.text('Show all (5)'));
    await tester.pumpAndSettle();
    expect(find.text('Retry'), findsNWidgets(5));

    await tester.tap(find.byTooltip('Remove').first);
    await tester.pumpAndSettle();
    await tester.tap(find.text('Cancel'));
    await tester.pumpAndSettle();
    expect(api.removed, isEmpty);

    await tester.tap(find.text('Clear failed'));
    await tester.pumpAndSettle();
    expect(find.text('Clear all 5 failed downloads?'), findsOneWidget);
    await tester.tap(find.text('Clear'));
    await tester.pumpAndSettle();
    expect(api.removed.toSet(), {2, 3, 4, 5, 6});
    expect(find.text('Video 1'), findsOneWidget);
    expect(find.text('Clear failed'), findsNothing);
    await leave(tester);
  });

  testWidgets('one list holds both parts, and a search ends a selection', (
    tester,
  ) async {
    final db = AppDatabase(NativeDatabase.memory());
    for (var i = 1; i < 4; i++) {
      await save(db, i, audio: i == 3);
    }
    final api = FakeApi()..shown = [item(9, TaskStatus.paused)];
    final c = await downloads(tester, api, db);
    expect(
      tester.getTopLeft(find.text('In progress')).dy,
      lessThan(tester.getTopLeft(find.text('Completed')).dy),
    );
    expect(find.byType(FloatingActionButton), findsOneWidget);
    await tester.longPress(find.text('File 1'));
    await tester.pumpAndSettle();
    expect(find.text('1 selected'), findsOneWidget);
    expect(find.byType(FloatingActionButton), findsNothing);
    await tester.tap(find.text('Audio'));
    await tester.pumpAndSettle();
    expect(c.chosen, isEmpty, reason: 'nothing out of sight stays selected');
    expect(find.text('File 1'), findsNothing);
    expect(find.text('File 3'), findsOneWidget);
    await tester.longPress(find.text('File 3'));
    await tester.pumpAndSettle();
    await tester.binding.handlePopRoute();
    await tester.pumpAndSettle();
    expect(c.chosen, isEmpty, reason: 'Back ends the selection first');
    expect(find.text('Downloads'), findsOneWidget);
    await leave(tester);
  });

  testWidgets('Settings rows open a list, and the switches reach the browser', (
    tester,
  ) async {
    tester.view.physicalSize = const Size(393, 2400);
    tester.view.devicePixelRatio = 1;
    addTearDown(tester.view.reset);
    final db = AppDatabase(NativeDatabase.memory());
    final c = Get.put(
      DownloadController(
        FakeApi()..launch = 'downloads',
        db,
        const Stream.empty(),
      ),
    );
    final desktop = <bool>[];
    final ads = <bool>[];
    final messenger = tester.binding.defaultBinaryMessenger;
    const channel = DownloadController.browserChannel;
    messenger.setMockMethodCallHandler(channel, (call) async {
      if (call.method == 'settings') {
        desktop.add((call.arguments as Map)['desktopSites'] as bool);
        ads.add((call.arguments as Map)['blockAds'] as bool);
      }
      return null;
    });
    addTearDown(() => messenger.setMockMethodCallHandler(channel, null));
    await tester.pumpWidget(const StrawApp());
    await tester.pumpAndSettle();
    await agree(tester);
    await tester.pumpAndSettle();
    c.inSettings.value = true;
    await tester.pumpAndSettle();

    // Anywhere on the row, not only at its end.
    await tester.tap(find.text('Video quality'));
    await tester.pumpAndSettle();
    expect(find.byIcon(Icons.check), findsOneWidget);
    await tester.tap(find.text('Best'));
    await tester.pumpAndSettle();
    expect(c.settings.value!.defaultMaxHeight, isNull);
    expect(find.text('Best'), findsOneWidget);

    // Leaving the list changes nothing.
    await tester.tap(find.text('Parallel downloads'));
    await tester.pumpAndSettle();
    await tester.tapAt(const Offset(200, 20));
    await tester.pumpAndSettle();
    expect(c.settings.value!.parallelDownloads, 2);

    expect(desktop, everyElement(isFalse));
    await tester.tap(find.text('Desktop site'));
    await tester.pumpAndSettle();
    expect(c.settings.value!.desktopSites, isTrue);
    expect(desktop.last, isTrue);
    expect(ads, everyElement(isTrue));
    await tester.tap(find.text('Block ads and trackers'));
    await tester.pumpAndSettle();
    expect(c.settings.value!.blockAds, isFalse);
    expect(ads.last, isFalse);
    await tester.pumpWidget(const SizedBox());
    Get.delete<DownloadController>();
    await tester.pumpAndSettle();
  });
  testWidgets('a notification and Add link show the top of a long list', (
    tester,
  ) async {
    final db = AppDatabase(NativeDatabase.memory());
    for (var i = 1; i < 40; i++) {
      await save(db, i);
    }
    final c = await downloads(tester, FakeApi(), db);
    for (final (launch, seen) in [
      ('downloads', 'Completed'),
      ('add', 'Video link'),
    ]) {
      c.scroll.jumpTo(c.scroll.position.maxScrollExtent);
      await tester.pumpAndSettle();
      expect(find.text(seen).hitTestable(), findsNothing);
      c.onLaunchUri(launch);
      await tester.pumpAndSettle();
      expect(find.text(seen).hitTestable(), findsOneWidget);
    }
    expect(c.linkFocus.hasFocus, isTrue);
    expect(find.byType(FloatingActionButton), findsNothing);
    await leave(tester);
  });

  testWidgets('a long queue makes only the rows in sight', (tester) async {
    final c = await downloads(
      tester,
      FakeApi(),
      AppDatabase(NativeDatabase.memory()),
    );
    c.tasks.value = [for (var i = 1; i <= 500; i++) item(i, TaskStatus.queued)];
    await tester.pumpAndSettle();
    expect(find.byType(TaskRow).evaluate().length, inInclusiveRange(4, 40));
    c.scroll.jumpTo(c.scroll.position.maxScrollExtent);
    await tester.pumpAndSettle();
    expect(find.byKey(const ValueKey(500)), findsOneWidget);
    c.tasks.clear();
    await tester.pumpAndSettle();
    await leave(tester);
  });

  testWidgets('typing a search goes on when the last download ends', (
    tester,
  ) async {
    final db = AppDatabase(NativeDatabase.memory());
    final c = await downloads(tester, FakeApi(), db);
    await save(db, 1);
    await save(db, 2);
    c.tasks.value = [item(1, TaskStatus.queued)];
    await tester.pumpAndSettle();
    final field = find.widgetWithText(TextFormField, 'Search downloads');
    await tester.tap(field);
    await tester.pumpAndSettle();
    expect(tester.testTextInput.isVisible, isTrue);
    final before = tester.state(
      find.descendant(of: field, matching: find.byType(EditableText)),
    );
    c.tasks.clear();
    await tester.pumpAndSettle();
    expect(find.text('In progress'), findsNothing);
    expect(tester.testTextInput.isVisible, isTrue);
    expect(
      tester.state(
        find.descendant(of: field, matching: find.byType(EditableText)),
      ),
      same(before),
    );
    await leave(tester);
  });

  testWidgets('an update found after scrolling shows its news and button', (
    tester,
  ) async {
    final db = AppDatabase(NativeDatabase.memory());
    final c = await downloads(tester, FakeApi(), db);
    c.inSettings.value = true;
    await tester.pumpAndSettle();
    await tester.drag(find.byType(ListView), const Offset(0, -300));
    await tester.pumpAndSettle();
    c.updates.offer.value = AppUpdateOffer(
      version: SemVer.tryParse('9.0.0')!,
      releaseNotes: 'Something new',
      releaseUrl: 'https://example.org',
      apkUrl: 'https://example.org/a.apk',
    );
    await tester.pumpAndSettle();
    expect(tester.takeException(), isNull);
    await tester.ensureVisible(find.text('Update'));
    await tester.pumpAndSettle();
    expect(find.text('Update').hitTestable(), findsOneWidget);
    await tester.ensureVisible(find.text("What's new"));
    await tester.pumpAndSettle();
    await tester.tap(find.text("What's new"));
    await tester.pumpAndSettle();
    expect(find.text('Something new'), findsOneWidget);
    // The open row must not be read as the place of the page either.
    c.inSettings.value = false;
    await tester.pumpAndSettle();
    expect(tester.takeException(), isNull);
    c.inSettings.value = true;
    await tester.pumpAndSettle();
    expect(tester.takeException(), isNull);
    await leave(tester);
  });

  testWidgets('Back in Settings leaves it although files are selected', (
    tester,
  ) async {
    final db = AppDatabase(NativeDatabase.memory());
    final c = await downloads(tester, FakeApi(), db);
    final calls = <String>[];
    tester.binding.defaultBinaryMessenger.setMockMethodCallHandler(
      DownloadController.browserChannel,
      (call) async {
        calls.add(call.method);
        return null;
      },
    );
    await save(db, 1);
    await tester.pumpAndSettle();
    c.chosen.add(c.files.single.id);
    c.inSettings.value = true;
    await tester.pumpAndSettle();
    await tester.binding.handlePopRoute();
    await tester.pumpAndSettle();
    expect(calls, contains('home'));
    await leave(tester);
  });

  testWidgets('Back closes the form of a link that failed', (tester) async {
    final api = _BrowserApi()..launch = 'downloads';
    final c = await downloads(
      tester,
      api,
      AppDatabase(NativeDatabase.memory()),
    );
    c.addLink();
    c.link.text = 'https://example.org/movie';
    await c.inspect();
    await tester.pumpAndSettle();
    expect(find.text('Open in Straw Browser'), findsOneWidget);
    expect(find.byType(FloatingActionButton), findsNothing);
    await tester.binding.handlePopRoute();
    await tester.pumpAndSettle();
    expect(find.text('Video link'), findsNothing);
    expect(c.error.value, isEmpty);
    expect(find.byType(FloatingActionButton), findsOneWidget);
    await leave(tester);
  });

  testWidgets('a private failure leaves no log and no words of the engine', (
    tester,
  ) async {
    final api = FakeApi()..siteAnswer = 'ERROR: [site] secret-title: broken';
    final c = await downloads(
      tester,
      api,
      AppDatabase(NativeDatabase.memory()),
    );
    final noted = <Object?>[];
    tester.binding.defaultBinaryMessenger.setMockMethodCallHandler(
      Diagnostics.channel,
      (call) async {
        noted.add(call.arguments);
        return null;
      },
    );
    addTearDown(
      () => tester.binding.defaultBinaryMessenger.setMockMethodCallHandler(
        Diagnostics.channel,
        null,
      ),
    );
    for (final private in [true, false]) {
      await c.inspect(
        browserSource: Uri.parse('https://example.org/v'),
        browserUrl: 'https://example.org/v',
        private: private,
      );
      await tester.pumpAndSettle();
      expect(c.error.value, isNotEmpty);
      expect(
        find.text('Copy error log'),
        private ? findsNothing : findsOneWidget,
      );
      expect(
        (await c.errorLog(includeSite: false)).contains('raw ERROR'),
        !private,
      );
      expect(c.lastFailure?.message, private ? isNull : contains('secret'));
      expect(noted, private ? isEmpty : isNotEmpty);
    }
    await leave(tester);
  });

  testWidgets('a link copied in a private tab is not offered', (tester) async {
    final messenger = tester.binding.defaultBinaryMessenger;
    const channel = DownloadController.browserChannel;
    final c = await downloads(
      tester,
      FakeApi(),
      AppDatabase(NativeDatabase.memory()),
    );
    var secret = true;
    messenger.setMockMethodCallHandler(
      channel,
      (call) async => call.method == 'clipText' && !secret
          ? 'https://example.org/copied'
          : null,
    );
    c.settings.value = c.settings.value!.copyWith(clipboardDetection: true);
    await c.checkClipboard();
    expect(c.clipboard.value, isNull);
    secret = false;
    await c.checkClipboard();
    expect(c.clipboard.value, isNotNull);
    await leave(tester);
  });

  test('library shows, finds and sorts renamed files by file name', () async {
    final db = AppDatabase(NativeDatabase.memory());
    addTearDown(db.close);
    CompletedTask file(int id, String name) => CompletedTask(
      taskId: id,
      contentUri: 'content://video/$id',
      displayName: name,
      mimeType: 'video/mp4',
      kind: MediaKind.video,
      sizeBytes: 10,
      title: 'flower',
      sourceUrl: 'https://example.org',
      normalisedUrl: 'https://example.org',
      choice: FormatChoice(kind: MediaKind.video),
      formatLabel: 'MP4',
      completedAtMs: id,
    );
    await importFiles(db, [file(1, 'zebra.v2.mp4'), file(2, 'Garden.mp4')]);
    final rows = await db.select(db.savedFiles).get();
    List<String> names(String query) => libraryResults(
      rows,
      query,
      LibraryFilter.all,
      LibrarySort.name,
    ).map((f) => fileLabel(f.displayName)).toList();
    expect(names(''), ['Garden', 'zebra.v2']);
    expect(names('garden'), ['Garden']);
    expect(names('flower'), hasLength(2));
    expect(size(1306109854), ' · 1.22 GB');
    expect(size(1128375), ' · 1.1 MB');
    expect(size(12), ' · 1 KB');
  });

  test('engine words map to the right reason', () {
    expect(
      Diagnostics.classify('Sign in to confirm you\u2019re not a bot'),
      'Rate limited',
    );
    expect(
      Diagnostics.classify('Sign in to confirm your age'),
      'Age restricted',
    );
    expect(timeLeft(3671), '1h 1m left');
    expect(
      statusLabel(TaskStatus.downloading, TaskStage.waitingToRetry),
      'Waiting to retry',
    );
  });

  test('a new file at a deleted file\'s address replaces its record', () async {
    final db = AppDatabase(NativeDatabase.memory());
    addTearDown(db.close);
    CompletedTask done(int id) => CompletedTask(
      taskId: id,
      contentUri: 'content://folder/document/a.mp4',
      displayName: 'a.mp4',
      mimeType: 'video/mp4',
      kind: MediaKind.video,
      sizeBytes: id,
      title: 'a',
      sourceUrl: 'https://example.org/$id',
      normalisedUrl: 'https://example.org/$id',
      choice: FormatChoice(kind: MediaKind.video),
      formatLabel: '',
      completedAtMs: id,
    );
    await importFiles(db, [done(1)]);
    await importFiles(db, [done(2)]);
    expect((await db.select(db.savedFiles).get()).single.nativeTaskId, 2);
  });

  test('repeated completion delivery creates one library record', () async {
    final db = AppDatabase(NativeDatabase.memory());
    addTearDown(db.close);
    final done = CompletedTask(
      taskId: 1,
      contentUri: 'content://video/1',
      displayName: 'test.mp4',
      mimeType: 'video/mp4',
      kind: MediaKind.video,
      sizeBytes: 10,
      title: 'Test',
      sourceUrl: 'https://example.org',
      normalisedUrl: 'https://example.org',
      choice: FormatChoice(kind: MediaKind.video),
      formatLabel: 'MP4',
      completedAtMs: 100,
    );
    await importFiles(db, [done]);
    await importFiles(db, [done]);
    expect(
      (await db.select(db.savedFiles).get()).single.choiceKey,
      'video:best',
    );
  });
}
