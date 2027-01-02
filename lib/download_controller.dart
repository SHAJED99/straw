import 'core/diagnostics.dart';
import 'dart:async';
import 'package:drift/drift.dart'
    show Value, InsertMode, OrderingTerm, BooleanExpressionOperators;
import 'package:flutter/foundation.dart' show mapEquals;
import 'package:flutter/services.dart';
import 'package:http/http.dart' as http;
import 'package:get/get.dart' hide Value;
import 'package:material_ui/material_ui.dart';
import 'core/choice_key.dart';
import 'core/error_code.dart';
import 'core/format_labels.dart';
import 'core/error_log.dart';
import 'app_updates.dart';
import 'preferences.dart' show showOfficialNotice;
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

  /// Who signed this copy: 'official', 'test', 'other', or '' when unknown.
  final origin = ''.obs;
  bool _toldOfficial = false;
  bool _agreeing = false;
  String? _pendingText;
  PlatformException? lastFailure;

  /// The error on screen is about a private tab: no log, no report.
  bool privateFailure = false;
  final Stream<TaskEvent> events;
  final bool sharing;
  final link = TextEditingController();
  static const browserChannel = MethodChannel('straw/browser');
  final adding = false.obs;
  final linkFocus = FocusNode();
  Map<String, Object?> _running = const {'count': 0};
  String? _pendingLaunch;
  bool fromBrowser = false;

  /// The looked-up video was chosen in a private tab.
  bool fromPrivate = false;
  final browserFallback = false.obs;
  final browsing = false.obs;

  /// True until the first screen is known. Downloads must not flash up before the browser.
  final starting = true.obs;
  final error = ''.obs;
  final notice = ''.obs;
  final busy = false.obs;
  final engineBusy = false.obs;
  final engine = Rxn<EngineState>();
  final settings = Rxn<AppSettings>();
  final tasks = <TaskSnapshot>[].obs;
  final files = <SavedFileRow>[].obs;
  final query = ''.obs;

  /// Settings instead of Downloads.
  final inSettings = false.obs;

  /// More than three failures stay folded until the user asks for them.
  final allFailures = false.obs;
  final scroll = ScrollController();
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
      _toldOfficial = rows.any((r) => r.key == SettingsCodec.noticeOfficial);
      // Nothing waits for it: what shows it changes when the answer comes.
      if (!sharing) Diagnostics.origin().then((o) => origin.value = o);
      final agreed = settings.value!.acceptedNoticeVersion >= 1;
      if (agreed) await tellOfficial();
      loaded.value = true;
      if (agreed) await start();
    });
  }

  /// Shown once, before anything else: where the official app is (SRS-ABT-05).
  Future<void> tellOfficial() async {
    if (sharing || _toldOfficial || !await showOfficialNotice(origin)) {
      return;
    }
    _toldOfficial = true;
    try {
      await db
          .into(db.settingsEntries)
          .insertOnConflictUpdate(
            const SettingsEntry(key: SettingsCodec.noticeOfficial, value: '1'),
          );
    } catch (e, stack) {
      // Shown again next time. It must not keep Straw from starting.
      Diagnostics.record('Official notice', e, stack);
    }
  }

  Future<void> agree() => guard(() async {
    if (_agreeing) return;
    _agreeing = true;
    try {
      await db
          .into(db.settingsEntries)
          .insertOnConflictUpdate(
            const SettingsEntry(key: SettingsCodec.noticeAccepted, value: '1'),
          );
      settings.value = settings.value!.copyWith(acceptedNoticeVersion: 1);
      await tellOfficial();
      await start();
    } finally {
      _agreeing = false;
    }
  });

  Future<void> start() async {
    if (accepted.value) return;
    accepted.value = true;
    final current = settings.value!;
    if (!sharing) {
      _events = events.listen(
        (_) => refreshTasks(),
        onError: (Object e, StackTrace s) => report(e, s),
      );
      _library =
          (db.select(
            db.savedFiles,
          )..orderBy([(t) => OrderingTerm.desc(t.createdAtMs)])).watch().listen(
            files.assignAll,
            onError: (Object e, StackTrace s) => report(e, s),
          );
      refreshTasks();
      guard(() async {
        try {
          final uri = await api.takeLaunchUri();
          if (!isClosed) onLaunchUri(_pendingLaunch ?? uri ?? 'browser');
          _pendingLaunch = null;
        } finally {
          if (!isClosed && !browsing.value) starting.value = false;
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
    // A link of a private tab must not be offered: dismissing the offer would store it.
    final uri = UrlExtractor.firstHttpUrl(
      await browserChannel.invokeMethod<String>('clipText') ?? '',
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
    linkFocus.dispose();
    scroll.dispose();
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

  /// The newest things of Downloads are at its top.
  void showTop() {
    inSettings.value = false;
    chosen.clear();
    WidgetsBinding.instance.addPostFrameCallback((_) {
      if (!isClosed && scroll.hasClients) scroll.jumpTo(0);
    });
  }

  void addLink() {
    showTop();
    if (busy.value) return;
    info.value = null;
    error.value = '';
    notice.value = '';
    adding.value = true;
    WidgetsBinding.instance.addPostFrameCallback((_) {
      if (!isClosed && adding.value) linkFocus.requestFocus();
    });
  }

  /// Ends the form for a link with whatever it found or refused.
  void closeForm() {
    linkFocus.unfocus();
    adding.value = false;
    browserFallback.value = false;
    fromBrowser = false;
    info.value = null;
    error.value = '';
    notice.value = '';
  }

  @override
  void onLaunchUri(String contentUri) {
    if (sharing || isClosed) return;
    if (!accepted.value) {
      _pendingLaunch = contentUri;
      return;
    }
    if (contentUri == 'browser' || contentUri.startsWith('https://')) {
      unawaited(
        openBrowser(
          home: contentUri == 'browser',
          launcher: contentUri == 'browser',
          externalPage: Uri.tryParse(contentUri),
        ),
      );
      return;
    }
    // A notification tapped over the player or a dialog must show what it names.
    Get.key.currentState?.popUntil((route) => route.isFirst);
    if (contentUri == 'add') return addLink();
    showTop();
    if (!busy.value && info.value == null) adding.value = false;
    if (contentUri == 'invalid') error.value = 'Use a public HTTPS address.';
    if (const ['downloads', 'invalid', 'completed'].contains(contentUri)) {
      guard(refreshLibrary);
      return;
    }
    guard(() async {
      await refreshTasks();
      final store = db;
      final file = await (store.select(
        store.savedFiles,
      )..where((t) => t.contentUri.equals(contentUri))).getSingleOrNull();
      if (file != null) await api.openFile(file.contentUri, file.mimeType);
    });
  }

  void report(Object e, [StackTrace? stack, bool private = false]) {
    if (!private) Diagnostics.record('App', e, stack);
    _failed(e, private);
    error.value = e is PlatformException ? (e.message ?? e.code) : e.toString();
  }

  /// The engine's words can name the video, so nothing but the code of a private failure is kept.
  void _failed(Object e, bool private) {
    privateFailure = private;
    lastFailure = e is! PlatformException
        ? null
        : private
        ? PlatformException(code: e.code)
        : e;
  }

  Future<String> errorLog({
    TaskSnapshot? task,
    bool includeSite = true,
    Uri? site,
  }) async {
    final device = await api.deviceInfo();
    final raw =
        task?.rawError ?? lastFailure?.details?.toString() ?? error.value;
    return ErrorLog.build(
      appVersion: device.appVersion,
      engineVersion: engine.value?.version ?? 'unknown',
      device: device,
      code: ErrorCode.fromCode(task?.errorCode ?? lastFailure?.code),
      failingUrl: includeSite
          ? site ?? UrlExtractor.firstHttpUrl(task?.sourceUrl ?? link.text)
          : null,
      raw: raw
          .replaceAll(RegExp(r'https?://\S+'), '[link]')
          .replaceAll(RegExp(r'token=\S+'), '[redacted]'),
    );
  }

  Future<void> guard(Future<void> Function() fn, {bool private = false}) async {
    try {
      await fn();
    } catch (e, stack) {
      report(e, stack, private);
    }
  }

  /// Removes failed downloads with what they had already received. One that was started
  /// again meanwhile stays.
  Future<void> clearFailed(List<TaskSnapshot> failed) => guard(() async {
    for (final task in failed) {
      await api.remove(task.id);
    }
    allFailures.value = false;
    await refreshTasks();
  });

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
          // A file that cannot be recorded must not stop the queue from updating.
          await guard(() async {
            final done = await api.takeCompletedTasks();
            await importFiles(db, done);
            await api.ackImported(done.map((t) => t.taskId).toList());
          });
        }
        tasks.assignAll(rows.where((t) => t.status != TaskStatus.completed));
        final running = runningSummary(tasks);
        if (!mapEquals(running, _running)) {
          _running = running;
          await browserChannel.invokeMethod<void>('count', running);
        }
      } while (_again && !isClosed);
    } catch (e, stack) {
      report(e, stack);
    } finally {
      _refreshing!.complete();
      _refreshing = null;
    }
  }

  /// The browser and the start-up window are native, so they do not see these settings.
  Future<void> sendBrowserSettings() =>
      browserChannel.invokeMethod<void>('settings', {
        'theme': (settings.value?.theme ?? ThemeChoice.system).name,
        'showPrivate': settings.value?.showPrivateTabs ?? false,
        'desktopSites': settings.value?.desktopSites ?? false,
        'blockAds': settings.value?.blockAds ?? false,
      });

  Future<void> openBrowser({
    bool home = false,
    bool launcher = false,
    Uri? externalPage,
  }) async {
    if (!accepted.value || busy.value || browsing.value) return;
    linkFocus.unfocus();
    var page = externalPage ?? UrlExtractor.firstHttpUrl(link.text);
    if (page != null && page.scheme == 'http') {
      page = page.replace(scheme: 'https');
    }
    if (!home &&
        (page == null || page.scheme != 'https' || page.userInfo.isNotEmpty)) {
      error.value = 'Paste a public HTTPS page to open in Straw Browser.';
      return;
    }
    if (fromPrivate) {
      // A private video that could not be added must not wait behind the browser.
      _request++;
      fromPrivate = false;
      lastFailure = null;
      info.value = null;
      error.value = '';
      notice.value = '';
    }
    var request = _request;
    browsing.value = true;
    bool pending = false;
    Uri? looked;
    void clearLookup() {
      if (!pending || isClosed || request != _request) return;
      pending = false;
      request = ++_request;
      // The engine would go on for up to a minute.
      unawaited(api.cancelBrowserLookup().catchError((_) {}));
      info.value = null;
      busy.value = false;
      fromBrowser = false;
      // Settings offers a report about the last failure; a closed sheet is over.
      lastFailure = null;
      error.value = '';
      notice.value = '';
      browserFallback.value = false;
    }

    if (!sharing) {
      browserChannel.setMethodCallHandler((call) async {
        if (isClosed || request != _request) return null;
        if (call.method == 'cancelLookup') {
          clearLookup();
          return null;
        }
        switch (call.method) {
          case 'confirm':
            final asked = _request;
            final reply = await confirmFromBrowser(call.arguments as Map);
            // The next sheet may already have its own lookup.
            if (reply['status'] == 'added' && asked == _request) {
              pending = false;
              info.value = null;
              fromBrowser = false;
            }
            return reply;
          case 'saveFile':
            return saveFileFromBrowser(call.arguments as Map);
          case 'openFile':
            final file = await _savedFile(
              fileKey(call.arguments as String),
              fileChoice,
            );
            return _open(file);
          case 'openSaved':
            final args = call.arguments as Map;
            final media = info.value;
            if (media == null || media.sourceUrl != args['url']) return null;
            final file = await _savedFile(
              UrlNormaliser.normalise(Uri.parse(media.sourceUrl)),
              browserFormats(media)[args['choice'] as int].$2,
            );
            return _open(file);
          case 'copyLog':
            await Clipboard.setData(
              ClipboardData(text: await errorLog(site: looked)),
            );
            return null;
          case 'updateEngine':
            return _updateEngineForBrowser();
        }
        if (call.method != 'lookup') throw MissingPluginException();
        final args = call.arguments as Map;
        final uri = Uri.tryParse(args['url'] as String);
        if (uri == null ||
            uri.scheme != 'https' ||
            uri.userInfo.isNotEmpty ||
            uri.host.isEmpty) {
          return null;
        }
        pending = true;
        looked = uri;
        final future = inspect(
          browserSource: uri,
          browserUrl: args['url'] as String,
          playerSeconds: args['duration'] as int?,
          private: args['private'] == true,
        );
        final lookup = request = _request;
        await future;
        if (isClosed || lookup != _request || !pending) return null;
        final media = info.value;
        if (media == null) {
          // The engine has no code for a blocked site; the sheet still shows that reason.
          var code = lastFailure?.code ?? (error.isEmpty ? 'QUEUED' : null);
          if (code == 'E99' && error.value != failureReason('E99')) {
            code = error.value == failureReason('E05') ? 'E05' : 'SITE';
          }
          return {
            'error': error.isNotEmpty ? error.value : notice.value,
            'code': code,
            'engineUpdate':
                engine.value?.latestKnown != null &&
                ErrorCode.fromCode(code).suggestsEngineUpdate,
          };
        }
        if (media.kind == InfoKind.multi) {
          return {
            'title': media.title,
            'more': media.hasMoreEntries,
            'entries': [
              for (final e in media.entries)
                if (e.unavailableCode == null && browserPage(e.url) != null)
                  [e.title ?? e.url, browserPage(e.url), e.durationSec],
            ],
          };
        }
        return {
          'title': media.title,
          'duration': media.durationSec,
          'videoCount': media.videoOptions.length,
          if (media.videoUnavailable ?? false) 'notice': onlySoundNotice,
          'labels': browserFormats(media).map((e) => e.$1).toList(),
          'rows': browserRows(media),
          'video': preferredRows(media, settings.value!).video,
          'audio': preferredRows(media, settings.value!).audio,
          'sound': settings.value!.defaultKind == MediaKind.audio,
          // Never fetched for a private tab, whatever the browser does with it.
          'thumbnail': fromPrivate ? null : media.thumbnailUrl,
          'videoFolder':
              settings.value?.videoFolder?.displayName ?? 'Movies/Straw',
          'audioFolder':
              settings.value?.audioFolder?.displayName ?? 'Music/Straw',
          'subtitles': [
            for (final s in media.subtitles) [s.lang, s.name],
          ],
          'selected': subtitles.toList(),
        };
      });
    }
    var resume = false;
    try {
      await sendBrowserSettings();
      final raw = await browserChannel.invokeMethod<Object>(
        home ? 'home' : 'open',
        home ? launcher : page.toString(),
      );
      if (raw == null || isClosed || request != _request) return;
      if (pending && raw is Map && raw['choice'] is int) {
        final media = info.value;
        if (media == null || raw['url'] != media.sourceUrl) return;
        final options = browserFormats(media);
        final index = raw['choice'] as int;
        if (index < 0 || index >= options.length || busy.value) return;
        pending = false;
        inSettings.value = false;
        subtitles.assignAll((raw['selected'] as List).cast<String>());
        await enqueue(
          options[index].$2,
          outputName: raw['name'] as String,
          outputTreeUri: raw['folder'] as String?,
        );
        if (!isClosed && error.isEmpty && request == _request) {
          if (info.value == null) await api.showToast('Added to downloads');
          info.value = null;
          fromBrowser = false;
          resume = true;
        }
        return;
      }
      clearLookup();
      if (raw is Map && raw['route'] is String) {
        onLaunchUri(raw['route'] as String);
        return;
      }
      if (raw == 'add') {
        addLink();
        return;
      }
      if (raw is String &&
          const ['downloads', 'library', 'settings'].contains(raw)) {
        if (!sharing) {
          inSettings.value = raw == 'settings';
          adding.value = false;
          // Not awaited: looking at every saved file can take long, and the screen would stay empty.
          if (!inSettings.value) unawaited(guard(refreshLibrary));
        }
        return;
      }
      final selectedUrl = raw is Map ? raw['url'] : null;
      final duration = raw is Map ? raw['duration'] : null;
      final private = raw is Map && raw['private'] == true;
      final source = selectedUrl is String ? Uri.tryParse(selectedUrl) : null;
      if (source == null ||
          source.scheme != 'https' ||
          source.host.isEmpty ||
          source.userInfo.isNotEmpty) {
        error.value = 'Unsupported media link.';
        return;
      }
      inSettings.value = false;
      await inspect(
        browserSource: source,
        browserUrl: selectedUrl as String,
        playerSeconds: duration is int ? duration : null,
        private: private,
      );
    } catch (e, stack) {
      if (!isClosed && request == _request) report(e, stack);
    } finally {
      if (!sharing) browserChannel.setMethodCallHandler(null);
      clearLookup();
      if (!isClosed) browsing.value = starting.value = false;
      if (resume && !isClosed) unawaited(openBrowser(home: true));
    }
  }

  Future<SavedFileRow?> _savedFile(String url, FormatChoice choice) async {
    final previous =
        await (db.select(db.savedFiles)
              ..where(
                (f) =>
                    f.normalisedUrl.equals(url) &
                    f.choiceKey.equals(choice.key),
              )
              ..orderBy([(t) => OrderingTerm.desc(t.createdAtMs)])
              ..limit(1))
            .getSingleOrNull();
    if (previous == null) return null;
    return (await api.filesExist([previous.contentUri])).single
        ? previous
        : null;
  }

  /// Queues what the browser's sheet confirmed. The sheet stays open with its choices
  /// until the reply says 'added'.
  Future<Map<String, Object?>> confirmFromBrowser(Map args) async {
    final media = info.value;
    final private = fromPrivate;
    final options = media == null ? null : browserFormats(media);
    final index = args['choice'] as int;
    if (media == null ||
        busy.value ||
        args['url'] != media.sourceUrl ||
        index < 0 ||
        index >= options!.length) {
      return _refused('This video is no longer open. Look it up again.');
    }
    busy.value = true;
    try {
      final choice = options[index].$2;
      final prefs = settings.value!;
      final standard = choice.kind == MediaKind.video
          ? prefs.videoFolder
          : prefs.audioFolder;
      return await _add(
        EnqueueRequest(
          url: media.sourceUrl,
          normalisedUrl: UrlNormaliser.normalise(Uri.parse(media.sourceUrl)),
          choice: choice,
          title: media.title,
          thumbnailUrl: media.thumbnailUrl,
          durationSec: media.durationSec,
          infoToken: media.infoToken,
          outputName: args['name'] as String,
          // Fixed now: a later change in Settings must not move this download.
          outputTreeUri:
              args['folder'] as String? ?? standard?.treeUri ?? standardFolder,
          subtitleLangs: (args['selected'] as List).cast<String>(),
          isPrivate: private,
        ),
        again: args['again'] == true,
        private: private,
      );
    } finally {
      busy.value = false;
    }
  }

  /// Why [file] could not be opened, or null when it was.
  Future<String?> _open(SavedFileRow? file) async {
    if (file == null) return 'This file is no longer on your phone.';
    try {
      await api.openFile(file.contentUri, file.mimeType);
      return null;
    } on PlatformException catch (e) {
      return e.message ?? 'Could not open this file.';
    }
  }

  /// Tells files apart by their whole address: what tracks a video link may name the file here.
  static String fileKey(String url) => url.split('#').first;

  static final fileChoice = FormatChoice(kind: MediaKind.file);

  /// Queues a file that is no video. It needs no lookup: the site already said what it is.
  Future<Map<String, Object?>> saveFileFromBrowser(Map args) async {
    final url = Uri.tryParse(args['url'] as String);
    if (url == null || url.scheme != 'https' || url.host.isEmpty) {
      return _refused('This file has no public https address.');
    }
    final name = args['name'] as String;
    final private = args['private'] == true;
    return _add(
      EnqueueRequest(
        // Exactly as the site wrote it; Dart's Uri may rewrite escapes.
        url: args['url'] as String,
        normalisedUrl: fileKey(args['url'] as String),
        choice: fileChoice,
        title: name,
        outputName: name,
        outputTreeUri: standardFolder,
        subtitleLangs: [],
        file: FileRequest(
          name: name,
          mimeType: args['mime'] as String?,
          sizeBytes: args['size'] as int?,
          userAgent: args['userAgent'] as String?,
          referer: args['referer'] as String?,
          isPrivate: private,
        ),
        isPrivate: private,
      ),
      again: args['again'] == true,
      private: private,
    );
  }

  static Map<String, Object?> _refused(String reason) => {
    'status': 'failed',
    'error': reason,
  };

  /// Everything between a tap on Download in the browser and the task in the queue.
  Future<Map<String, Object?>> _add(
    EnqueueRequest request, {
    required bool again,
    required bool private,
  }) async {
    try {
      if (!again) {
        final previous = await _savedFile(
          request.normalisedUrl,
          request.choice,
        );
        if (previous != null) {
          return {'status': 'exists', 'name': previous.displayName};
        }
      }
      if (!await api.requestLegacyStoragePermission()) {
        return {
          'status': 'storage',
          'error': 'Storage access is needed to save files.',
        };
      }
      if (!await api.notificationsAllowed()) {
        await api.requestNotificationPermission();
      }
      await api.enqueue([request]);
      await refreshTasks();
      return {'status': 'added'};
    } on PlatformException catch (e, stack) {
      if (e.code == 'ALREADY_QUEUED') return {'status': 'queued'};
      if (e.code == 'FOLDER') return {'status': 'folder', 'error': e.message};
      if (!private) Diagnostics.record('App', e, stack);
      return _refused('Could not add this download.');
    } catch (e, stack) {
      if (!private) Diagnostics.record('App', e, stack);
      return _refused('Could not add this download.');
    }
  }

  /// Whether the engine changed, so that trying again makes sense.
  Future<Map<String, Object?>> _updateEngineForBrowser() async {
    if (engineBusy.value) return {'error': 'The engine is being updated.'};
    engineBusy.value = true;
    try {
      final before = (await api.engineState()).version;
      final now = await api.updateEngine();
      engine.value = now;
      return {'changed': now.version != before};
    } catch (e, stack) {
      Diagnostics.record('Engine update', e, stack);
      return {'error': 'Could not update the engine. Try again later.'};
    } finally {
      engineBusy.value = false;
    }
  }

  /// The browser only looks up https pages.
  static String? browserPage(String url) {
    final secure = url.startsWith('http://')
        ? url.replaceFirst('http', 'https')
        : url;
    return secure.startsWith('https://') ? secure : null;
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

  /// [browserUrl] is the address exactly as the browser saw it; Dart's Uri may rewrite escapes.
  Future<void> inspect({
    Uri? browserSource,
    String? browserUrl,
    int? playerSeconds,
    bool private = false,
  }) async {
    if (!accepted.value) return;
    lastFailure = null;
    privateFailure = private;
    clipboard.value = null;
    final request = ++_request;
    final url = browserSource ?? UrlExtractor.firstHttpUrl(link.text);
    fromBrowser = browserSource != null;
    fromPrivate = private;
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
      final media = browserSource == null
          ? await api.getInfo(url.toString())
          : await api.getBrowserInfo(
              browserUrl ?? url.toString(),
              playerSeconds,
              private,
            );
      if (request != _request) return;
      if (media.hasDrm) {
        lastFailure = PlatformException(code: 'E03');
        error.value = failureReason('E03');
        return;
      }
      if (media.isLive) {
        lastFailure = PlatformException(code: 'E11');
        error.value = failureReason('E11');
        return;
      }
      if (media.kind == InfoKind.single &&
          media.videoOptions.isEmpty &&
          media.audioOptions.isEmpty) {
        browserFallback.value = url.scheme.startsWith('http');
        error.value = 'No downloadable formats found.';
        if (!private) Diagnostics.record('Lookup', error.value);
        return;
      }
      if (browserSource != null &&
          RegExp(r'\.(mp4|webm)$', caseSensitive: false).hasMatch(url.path) &&
          media.videoOptions.length == 1 &&
          !media.videoOptions.single.needsProcessing) {
        media.videoOptions.single.estimatedBytes ??= await _directSize(url);
        if (request != _request) return;
      }
      // A verified direct file may omit duration. Keep the player's value for retries.
      if (browserSource != null) media.durationSec ??= playerSeconds;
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
      if (!sharing &&
          browserSource == null &&
          prefs.quickDownload &&
          media.kind == InfoKind.single) {
        final choice = prefs.defaultChoice;
        // A video without sound is only saved when the user picks it.
        if (choice.kind == MediaKind.video &&
                media.videoOptions.isNotEmpty &&
                !media.videoOptions.any((v) => v.silent ?? false) ||
            choice.kind == MediaKind.audio &&
                media.audioOptions.any((a) => a.format == choice.audioFormat)) {
          await enqueue(choice);
        }
      }
    } catch (e, stack) {
      if (request != _request) return;
      _failed(e, private);
      if (lastFailure?.code == 'E12') {
        error.value = failureReason('E12');
        if (!private) {
          Diagnostics.record('Lookup', 'E12: browser source mismatch');
        }
        return;
      }
      final category = Diagnostics.classify(e.toString());
      browserFallback.value =
          url.scheme.startsWith('http') &&
          (lastFailure?.code == 'E01' || category == 'Unsupported link');
      if (!private) Diagnostics.record('Lookup', e, stack);
      // The engine's own verdict beats words found in its message.
      if (const {
        'E02', 'E03', 'E04', 'E06', 'E07', 'E08', 'E09', 'E11', //
      }.contains(lastFailure?.code)) {
        error.value = failureReason(lastFailure!.code);
        return;
      }
      error.value = switch (category) {
        'TLS rejected' ||
        'IP blocked' ||
        'HTTP 403' ||
        'HTTP 405' ||
        'HTTP 406' =>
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

  /// One video of a page opened in the browser. It gets the same checks and the same
  /// name and folder step as any other browser video (SRS-BRW-04).
  Future<void> openEntry(MultiEntry entry) async {
    final page = browserPage(entry.url);
    if (page == null || busy.value) return;
    await inspect(
      browserSource: Uri.parse(page),
      browserUrl: page,
      playerSeconds: entry.durationSec,
      private: fromPrivate,
    );
  }

  Future<void> loadMore() async {
    final media = info.value!;
    final private = fromPrivate;
    busy.value = true;
    try {
      final page = await api.getEntries(
        media.sourceUrl,
        entries.length,
        50,
        private,
      );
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
    } catch (e, stack) {
      if (media == info.value) report(e, stack, private);
    } finally {
      // Another lookup has its own.
      if (media == info.value) busy.value = false;
    }
  }

  Future<void> enqueue(
    FormatChoice choice, {
    String? outputName,
    String? outputTreeUri,
  }) async {
    if (busy.value && fromBrowser) return;
    final media = info.value!;
    final private = fromPrivate;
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
            isPrivate: private,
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
        final previous = await _savedFile(
          requests.single.normalisedUrl,
          choice,
        );
        if (previous != null) {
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
      adding.value = false;
      fromBrowser = false;
      link.clear();
      if (sharing) {
        await api.showToast('Added to Straw');
        await api.closeShareSheet();
      } else {
        await refreshTasks();
      }
    }, private: private);
    busy.value = false;
  }

  Future<void> applySettings(AppSettings value) async {
    await api.configure(value.toDownloadConfig());
    await api.setEngineAutoCheck(value.engineAutoCheck);
    if (!value.clipboardDetection) clipboard.value = null;
    settings.value = value;
  }

  Future<void> saveSettings(AppSettings value) => guard(() async {
    final before = settings.value;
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
    if (value.theme != before?.theme ||
        value.showPrivateTabs != before?.showPrivateTabs ||
        value.desktopSites != before?.desktopSites ||
        value.blockAds != before?.blockAds) {
      await sendBrowserSettings();
    }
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

  /// Installs the latest engine, then retries [task] if that changed the engine. True when it did.
  Future<bool> updateEngineAndRetry(TaskSnapshot task) async {
    if (engineBusy.value) return false;
    var retried = false;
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
      retried = true;
      await api.retry(task.id);
      await refreshTasks();
    });
    engineBusy.value = false;
    // An error is shown on the screen behind.
    return retried || error.isNotEmpty;
  }
}

const alreadyQueued = 'Already in downloads';

/// The task's own folder is Movies/Straw or Music/Straw, whatever Settings say later.
const standardFolder = 'standard';

Future<void> importFiles(
  AppDatabase db,
  List<CompletedTask> done,
) => db.transaction(() async {
  for (final t in done) {
    // A custom folder reuses the address of a deleted file for a new one with the same name.
    await (db.delete(db.savedFiles)..where(
          (f) =>
              f.contentUri.equals(t.contentUri) &
              f.nativeTaskId.equals(t.taskId).not(),
        ))
        .go();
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
