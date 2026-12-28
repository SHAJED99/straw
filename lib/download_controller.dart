import 'core/diagnostics.dart';
import 'dart:async';
import 'package:drift/drift.dart'
    show Value, InsertMode, OrderingTerm, BooleanExpressionOperators;
import 'package:flutter/services.dart';
import 'package:http/http.dart' as http;
import 'package:get/get.dart' hide Value;
import 'package:material_ui/material_ui.dart';
import 'core/choice_key.dart';
import 'core/error_code.dart';
import 'core/error_log.dart';
import 'app_updates.dart';
import 'data/models/library_models.dart';
import 'core/url_extractor.dart';
import 'core/url_normaliser.dart';
import 'data/db/app_database.dart';
import 'data/native/straw_api.g.dart';
import 'data/models/app_settings.dart';
import 'data/models/settings_codec.dart';

class DownloadController extends GetxController
    with WidgetsBindingObserver
    implements StrawFlutterApi {
  DownloadController(this.api, this.db, this.events, {this.sharing = false});
  final StrawHostApi api;
  final AppDatabase db;
  late final updates = Updates(api, db);
  final clipboard = Rxn<Uri>();
  final chosen = <int>{}.obs;
  final sort = LibrarySort.newest.obs;
  final filter = LibraryFilter.all.obs;
  final loaded = false.obs;
  final accepted = false.obs;
  String? _pendingText;
  PlatformException? lastFailure;
  final Stream<TaskEvent> events;
  final bool sharing;
  final link = TextEditingController();
  static const browserChannel = MethodChannel('straw/browser');
  static const _modeKey = 'appMode';
  final browserMode = false.obs;
  bool fromBrowser = false;
  final browserFallback = false.obs;
  final browsing = false.obs;
  final error = ''.obs;
  final notice = ''.obs;
  final busy = false.obs;
  final engineBusy = false.obs;
  final engine = Rxn<EngineState>();
  final settings = Rxn<AppSettings>();
  final tasks = <TaskSnapshot>[].obs;
  final files = <SavedFileRow>[].obs;
  final query = ''.obs;
  final tab = 0.obs;
  final info = Rxn<MediaInfo>();
  final selected = <int>{}.obs;
  final playlistChoice = FormatChoice(kind: MediaKind.video).obs;
  final entries = <MultiEntry>[].obs;
  final more = false.obs;
  final subtitles = <String>{}.obs;
  StreamSubscription<TaskEvent>? _events;
  StreamSubscription<List<SavedFileRow>>? _library;
  Completer<void>? _refreshing;
  bool _again = false;
  int _request = 0;

  @override
  void onReady() {
    super.onReady();
    WidgetsBinding.instance.addObserver(this);
    StrawFlutterApi.setUp(this);
    guard(() async {
      final rows = await db.select(db.settingsEntries).get();
      settings.value = SettingsCodec.decode({
        for (final r in rows) r.key: r.value,
      });
      browserMode.value = rows.any(
        (r) => r.key == _modeKey && r.value == 'browser',
      );
      loaded.value = true;
      if (settings.value!.acceptedNoticeVersion >= 1) await start();
    });
  }

  Future<void> agree() => guard(() async {
    await db
        .into(db.settingsEntries)
        .insertOnConflictUpdate(
          const SettingsEntry(key: SettingsCodec.noticeAccepted, value: '1'),
        );
    settings.value = settings.value!.copyWith(acceptedNoticeVersion: 1);
    await start();
  });

  Future<void> start() async {
    if (accepted.value) return;
    accepted.value = true;
    final current = settings.value!;
    if (!sharing) {
      _events = events.listen((_) => refreshTasks(), onError: report);
      _library =
          (db.select(db.savedFiles)
                ..orderBy([(t) => OrderingTerm.desc(t.createdAtMs)]))
              .watch()
              .listen(files.assignAll, onError: report);
      refreshTasks();
      guard(() async {
        final uri = await api.takeLaunchUri();
        if (uri != null) {
          onLaunchUri(uri);
        } else if (browserMode.value && !isClosed) {
          await openBrowser(home: true);
        }
      });
      updates.check(auto: current.appUpdateAutoCheck);
      guard(checkClipboard);
    }
    await applySettings(current);
    engine.value = await api.engineState();
    if (sharing) {
      final initial = await api.takeSharedText();
      onSharedText(_pendingText ?? initial ?? '');
    }
    if (!sharing && current.engineAutoCheck) {
      try {
        engine.value = await api.checkEngineUpdate(false);
      } on PlatformException catch (e, stack) {
        Diagnostics.record('Engine update', e, stack);
      }
    }
  }

  Future<void> checkClipboard() async {
    final prefs = settings.value;
    if (sharing || !accepted.value || prefs?.clipboardDetection != true) return;
    final uri = UrlExtractor.firstHttpUrl(
      (await Clipboard.getData(Clipboard.kTextPlain))?.text ?? '',
    );
    clipboard.value = null;
    if (uri == null) return;
    final key = UrlNormaliser.normalise(uri);
    if (key == prefs!.lastDismissedClipboardUrl ||
        await api.findActiveTask(key) != null) {
      return;
    }
    final saved =
        await (db.select(db.savedFiles)
              ..where((t) => t.normalisedUrl.equals(key))
              ..limit(1))
            .getSingleOrNull();
    if (saved == null) clipboard.value = uri;
  }

  Future<void> refreshLibrary() async {
    await refreshTasks();
    final rows = await db.select(db.savedFiles).get();
    if (rows.isEmpty) return;
    final exists = await api.filesExist(rows.map((f) => f.contentUri).toList());
    final absent = [
      for (var i = 0; i < rows.length; i++)
        if (!exists[i]) rows[i].id,
    ];
    if (absent.isNotEmpty) {
      await (db.delete(db.savedFiles)..where((t) => t.id.isIn(absent))).go();
      chosen.removeAll(absent);
    }
  }

  @override
  void didChangeAppLifecycleState(AppLifecycleState state) {
    if (!sharing && accepted.value && state == AppLifecycleState.resumed) {
      refreshTasks();
      guard(checkClipboard);
      guard(() async {
        engine.value = await api.engineState();
      });
    }
  }

  @override
  void onClose() {
    WidgetsBinding.instance.removeObserver(this);
    StrawFlutterApi.setUp(null);
    _events?.cancel();
    _library?.cancel();
    updates.client.close();
    db.close();
    link.dispose();
    super.onClose();
  }

  @override
  void onSharedText(String text) {
    if (!accepted.value) {
      _pendingText = text;
      return;
    }
    link.text = text;
    inspect();
  }

  @override
  void onLaunchUri(String contentUri) {
    if (!accepted.value || sharing) return;
    tab.value = 1;
    guard(() async {
      await refreshTasks();
      final store = db;
      final file = await (store.select(
        store.savedFiles,
      )..where((t) => t.contentUri.equals(contentUri))).getSingleOrNull();
      if (file != null) await api.openFile(file.contentUri, file.mimeType);
    });
  }

  void report(Object e, [StackTrace? stack]) {
    Diagnostics.record('App', e, stack);
    lastFailure = e is PlatformException ? e : null;
    error.value = e is PlatformException ? (e.message ?? e.code) : e.toString();
  }

  Future<String> errorLog({TaskSnapshot? task, bool includeSite = true}) async {
    final device = await api.deviceInfo();
    final raw =
        task?.rawError ?? lastFailure?.details?.toString() ?? error.value;
    return ErrorLog.build(
      appVersion: device.appVersion,
      engineVersion: engine.value?.version ?? 'unknown',
      device: device,
      code: ErrorCode.fromCode(task?.errorCode ?? lastFailure?.code),
      failingUrl: includeSite
          ? UrlExtractor.firstHttpUrl(task?.sourceUrl ?? link.text)
          : null,
      raw: raw
          .replaceAll(RegExp(r'https?://\S+'), '[link]')
          .replaceAll(RegExp(r'token=\S+'), '[redacted]'),
    );
  }

  Future<void> guard(Future<void> Function() fn) async {
    try {
      await fn();
    } catch (e, stack) {
      report(e, stack);
    }
  }

  Future<void> refreshTasks() async {
    if (sharing) return;
    if (_refreshing != null) {
      _again = true;
      return _refreshing!.future;
    }
    _refreshing = Completer<void>();
    try {
      do {
        _again = false;
        final rows = await api.listTasks();
        if (rows.any((t) => t.status == TaskStatus.completed)) {
          final done = await api.takeCompletedTasks();
          await importFiles(db, done);
          await api.ackImported(done.map((t) => t.taskId).toList());
        }
        tasks.assignAll(rows.where((t) => t.status != TaskStatus.completed));
      } while (_again && !isClosed);
    } catch (e, stack) {
      report(e, stack);
    } finally {
      _refreshing!.complete();
      _refreshing = null;
    }
  }

  Future<void> changeMode(bool browser) => guard(() async {
    if (sharing || busy.value) return;
    await db
        .into(db.settingsEntries)
        .insertOnConflictUpdate(
          SettingsEntry(key: _modeKey, value: browser ? 'browser' : 'video'),
        );
    browserMode.value = browser;
    tab.value = 0;
    if (browser) {
      await openBrowser(home: true);
    } else {
      await browserChannel.invokeMethod<void>('dispose');
    }
  });

  Future<void> openBrowser({bool home = false}) async {
    if (!accepted.value || busy.value || browsing.value) return;
    final page = UrlExtractor.firstHttpUrl(link.text);
    if (!home &&
        (page == null || page.scheme != 'https' || page.userInfo.isNotEmpty)) {
      error.value = 'Paste a public HTTPS page to open in Straw Browser.';
      return;
    }
    final request = _request;
    browsing.value = true;
    try {
      final raw = await browserChannel.invokeMethod<String>(
        home ? 'home' : 'open',
        home ? null : page.toString(),
      );
      if (raw == null || isClosed || request != _request) return;
      if (raw == 'video') {
        if (!sharing) await changeMode(false);
        return;
      }
      if (const ['downloads', 'library', 'settings'].contains(raw)) {
        if (!sharing) {
          tab.value = const ['downloads', 'library', 'settings'].indexOf(raw);
          if (tab.value == 1) await refreshLibrary();
        }
        return;
      }
      final source = Uri.tryParse(raw);
      if (source == null ||
          source.scheme != 'https' ||
          source.host.isEmpty ||
          source.userInfo.isNotEmpty) {
        error.value = 'Unsupported media link.';
        return;
      }
      tab.value = 0;
      await inspect(browserSource: source);
    } catch (e, stack) {
      if (!isClosed && request == _request) report(e, stack);
    } finally {
      if (!isClosed) browsing.value = false;
    }
  }

  // Direct files sometimes have no size in extractor metadata.
  Future<int?> _directSize(Uri url) async {
    final client = http.Client();
    try {
      final request = http.Request('HEAD', url)..followRedirects = false;
      final response = await client
          .send(request)
          .timeout(const Duration(seconds: 3));
      final bytes = response.contentLength;
      if (response.statusCode == 200 && bytes != null && bytes > 0) {
        return bytes;
      }
    } on Exception {
      // A blocked HEAD request should never prevent format selection.
    } finally {
      client.close();
    }
    return null;
  }

  Future<void> inspect({Uri? browserSource}) async {
    if (!accepted.value) return;
    lastFailure = null;
    clipboard.value = null;
    final request = ++_request;
    final url = browserSource ?? UrlExtractor.firstHttpUrl(link.text);
    fromBrowser = browserSource != null;
    browserFallback.value = false;
    error.value = '';
    notice.value = '';
    info.value = null;
    selected.clear();
    subtitles.clear();
    busy.value = false;
    if (url == null) {
      error.value = 'Paste a valid video link.';
      return;
    }
    busy.value = true;
    try {
      if (await api.findActiveTask(UrlNormaliser.normalise(url)) != null) {
        if (request == _request) {
          notice.value = alreadyQueued;
        }
        return;
      }
      if (request != _request) return;
      final media = await api.getInfo(url.toString());
      if (request != _request) return;
      if (media.hasDrm) {
        error.value = 'This video is copy-protected.';
        return;
      }
      if (media.isLive) {
        error.value = 'Wait until the live stream ends.';
        return;
      }
      if (media.kind == InfoKind.single &&
          media.videoOptions.isEmpty &&
          media.audioOptions.isEmpty) {
        browserFallback.value = url.scheme == 'https';
        error.value = 'No downloadable formats found.';
        Diagnostics.record('Lookup', error.value);
        return;
      }
      if (browserSource != null &&
          RegExp(r'\.(mp4|webm)$', caseSensitive: false).hasMatch(url.path) &&
          media.videoOptions.length == 1 &&
          !media.videoOptions.single.needsProcessing) {
        media.videoOptions.single.estimatedBytes ??= await _directSize(url);
        if (request != _request) return;
      }
      playlistChoice.value = settings.value!.defaultChoice;
      entries.assignAll(media.entries);
      if (!media.isChannel) {
        selected.addAll(
          media.entries
              .where((e) => e.unavailableCode == null)
              .map((e) => e.index),
        );
      }
      more.value = media.hasMoreEntries;
      info.value = media;
      final prefs = settings.value!;
      final preferred = prefs.subtitleLang?.toLowerCase();
      for (final track in media.subtitles) {
        final lang = track.lang.toLowerCase();
        if (lang == preferred || lang == '$preferred-orig') {
          subtitles.add(track.lang);
          break;
        }
      }
      if (browserSource == null &&
          prefs.quickDownload &&
          media.kind == InfoKind.single) {
        final choice = prefs.defaultChoice;
        if (choice.kind == MediaKind.video && media.videoOptions.isNotEmpty ||
            choice.kind == MediaKind.audio &&
                media.audioOptions.any((a) => a.format == choice.audioFormat)) {
          await enqueue(choice);
        }
      }
    } catch (e, stack) {
      if (request != _request) return;
      lastFailure = e is PlatformException ? e : null;
      final category = Diagnostics.classify(e.toString());
      browserFallback.value =
          url.scheme == 'https' &&
          (lastFailure?.code == 'E01' || category == 'Unsupported link');
      Diagnostics.record('Lookup', e, stack);
      error.value = switch (category) {
        'TLS rejected' || 'IP blocked' || 'HTTP 403' =>
          'The site blocked this request. Try a different public link.',
        'No public video' =>
          'No public video found. Check that the link works without signing in.',
        'Login required' || 'Private video' => failureReason('E02'),
        'Unsupported link' => failureReason('E01'),
        'Timeout' || 'DNS lookup failed' => failureReason('E05'),
        'HTTP 429' || 'Rate limited' => failureReason('E09'),
        _ => failureReason(lastFailure?.code),
      };
    } finally {
      if (request == _request) busy.value = false;
      // The lookup may have replaced the bundled engine (SRS-ENG-07).
      unawaited(
        api.engineState().then<void>((e) {
          if (!isClosed) engine.value = e;
        }, onError: (_) {}),
      );
    }
  }

  Future<void> loadMore() async {
    final media = info.value!;
    busy.value = true;
    await guard(() async {
      final page = await api.getEntries(media.sourceUrl, entries.length, 50);
      if (media != info.value) return;
      entries.addAll(page.entries);
      if (!media.isChannel) {
        selected.addAll(
          page.entries
              .where((e) => e.unavailableCode == null)
              .map((e) => e.index),
        );
      }
      more.value = page.hasMore;
    });
    busy.value = false;
  }

  Future<void> enqueue(
    FormatChoice choice, {
    String? outputName,
    String? outputTreeUri,
  }) async {
    if (busy.value && fromBrowser) return;
    final media = info.value!;
    busy.value = true;
    error.value = '';
    notice.value = '';
    await guard(() async {
      final requests = <EnqueueRequest>[];
      void add(String url, String? title, String? image, int? duration) {
        requests.add(
          EnqueueRequest(
            url: url,
            normalisedUrl: UrlNormaliser.normalise(Uri.parse(url)),
            choice: choice,
            title: title,
            thumbnailUrl: image,
            durationSec: duration,
            infoToken: media.infoToken,
            outputName: outputName,
            outputTreeUri: outputTreeUri,
            subtitleLangs: subtitles.toList(),
          ),
        );
      }

      if (media.kind == InfoKind.single) {
        add(
          media.sourceUrl,
          media.title,
          media.thumbnailUrl,
          media.durationSec,
        );
      } else {
        for (final item in entries.where((e) => selected.contains(e.index))) {
          add(item.url, item.title, item.thumbnailUrl, item.durationSec);
        }
      }
      if (requests.isEmpty) {
        error.value = 'Select a video first.';
        return;
      }
      if (requests.length == 1) {
        final previous =
            await (db.select(db.savedFiles)
                  ..where(
                    (f) =>
                        f.normalisedUrl.equals(requests.single.normalisedUrl) &
                        f.choiceKey.equals(choice.key),
                  )
                  ..orderBy([(t) => OrderingTerm.desc(t.createdAtMs)])
                  ..limit(1))
                .getSingleOrNull();
        if (previous != null &&
            (await api.filesExist([previous.contentUri])).single) {
          final context = Get.key.currentContext;
          if (context == null || !context.mounted) return;
          final action = await showDialog<String>(
            context: context,
            builder: (ctx) => AlertDialog(
              title: const Text('Already downloaded'),
              content: Text(previous.displayName),
              actions: [
                TextButton(
                  onPressed: () => Navigator.pop(ctx, 'open'),
                  child: const Text('Open'),
                ),
                FilledButton(
                  onPressed: () => Navigator.pop(ctx, 'again'),
                  child: const Text('Download again'),
                ),
              ],
            ),
          );
          if (action == 'open') {
            await api.openFile(previous.contentUri, previous.mimeType);
          }
          if (action != 'again') return;
        }
      }
      if (!await api.requestLegacyStoragePermission()) {
        error.value = 'Storage access is needed to save files.';
        return;
      }
      if (!await api.notificationsAllowed()) {
        await api.requestNotificationPermission();
      }
      try {
        await api.enqueue(requests);
      } on PlatformException catch (e) {
        if (e.code != 'ALREADY_QUEUED') rethrow;
        notice.value = alreadyQueued;
        return;
      }
      info.value = null;
      fromBrowser = false;
      link.clear();
      if (sharing) {
        await api.showToast('Added to Straw');
        await api.closeShareSheet();
      } else {
        await refreshTasks();
      }
    });
    busy.value = false;
  }

  Future<void> applySettings(AppSettings value) async {
    await api.configure(value.toDownloadConfig());
    await api.setEngineAutoCheck(value.engineAutoCheck);
    if (!value.clipboardDetection) clipboard.value = null;
    settings.value = value;
  }

  Future<void> saveSettings(AppSettings value) => guard(() async {
    final store = db;
    final encoded = SettingsCodec.encode(value);
    await store.transaction(() async {
      for (final key in encoded.keys) {
        final text = encoded[key];
        if (text == null) {
          await (store.delete(
            store.settingsEntries,
          )..where((r) => r.key.equals(key))).go();
        } else {
          await store
              .into(store.settingsEntries)
              .insertOnConflictUpdate(SettingsEntry(key: key, value: text));
        }
      }
    });
    await applySettings(value);
  });

  Future<void> chooseFolder(bool video, {bool reset = false}) =>
      guard(() async {
        final result = reset ? null : await api.pickFolder();
        if (!reset && result == null) return;
        final folder = result == null
            ? null
            : FolderSetting(
                treeUri: result.treeUri,
                displayName: result.displayName,
              );
        final current = settings.value!;
        await saveSettings(
          video
              ? current.copyWith(videoFolder: folder)
              : current.copyWith(audioFolder: folder),
        );
      });

  Future<void> updateEngine({bool install = false}) async {
    engineBusy.value = true;
    error.value = '';
    await guard(() async {
      engine.value = install
          ? await api.updateEngine()
          : await api.checkEngineUpdate(true);
      if (engine.value?.latestKnown == null) {
        await api.showToast('Engine is up to date');
      }
    });
    engineBusy.value = false;
  }

  /// Installs the latest engine, then retries [task] if that changed the engine.
  Future<void> updateEngineAndRetry(TaskSnapshot task) async {
    if (engineBusy.value) return;
    engineBusy.value = true;
    error.value = '';
    await guard(() async {
      final before = (await api.engineState()).version;
      final now = await api.updateEngine();
      engine.value = now;
      if (now.version == before) {
        await api.showToast('Engine is up to date');
        return;
      }
      await api.retry(task.id);
      await refreshTasks();
    });
    engineBusy.value = false;
  }
}

const alreadyQueued = 'Already in downloads';

Future<void> importFiles(AppDatabase db, List<CompletedTask> done) =>
    db.transaction(() async {
      for (final t in done) {
        await db
            .into(db.savedFiles)
            .insert(
              SavedFilesCompanion.insert(
                nativeTaskId: t.taskId,
                contentUri: t.contentUri,
                displayName: t.displayName,
                title: t.title,
                mimeType: t.mimeType,
                kind: t.kind,
                sizeBytes: t.sizeBytes,
                durationSec: Value(t.durationSec),
                sourceUrl: t.sourceUrl,
                normalisedUrl: t.normalisedUrl,
                choiceKey: t.choice.key,
                formatLabel: t.formatLabel,
                thumbnailPath: Value(t.thumbnailPath),
                createdAtMs: t.completedAtMs,
              ),
              mode: InsertMode.insertOrIgnore,
            );
        final saved = await (db.select(
          db.savedFiles,
        )..where((f) => f.contentUri.equals(t.contentUri))).getSingleOrNull();
        if (saved == null || saved.nativeTaskId != t.taskId) {
          throw StateError('Could not import ${t.displayName}');
        }
      }
    });
