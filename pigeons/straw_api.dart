// Flutter–native contract (SDD section 5, SRS-IF-01 to IF-09). Source of truth:
// after any change run `dart run pigeon --input pigeons/straw_api.dart` and update the SDD.
import 'package:pigeon/pigeon.dart';

@ConfigurePigeon(PigeonOptions(
  dartPackageName: 'straw',
  dartOut: 'lib/data/native/straw_api.g.dart',
  kotlinOut: 'android/app/src/main/kotlin/io/github/shajed99/straw/bridge/StrawApi.g.kt',
  kotlinOptions: KotlinOptions(package: 'io.github.shajed99.straw.bridge'),
))

// ---------- Enums ----------

/// Saved by position in the library, so new kinds go at the end.
enum MediaKind { video, audio, file }

enum AudioFormat { m4a, mp3 }

enum InfoKind { single, multi }

enum TaskStatus {
  queued, downloading, processing, paused,
  waitingForNetwork, failed, cancelled, completed,
}

/// Detail shown under the status.
enum TaskStage {
  preparing,        // fetching info, resolving format, checking space
  downloading,      // media parts are downloading
  waitingToRetry,   // network error, waiting 5 s / 30 s / 2 min
  merging,          // stream copy into one file (MediaMuxer), or HLS rewrap
  converting,       // audio conversion (MP3, or Opus → AAC)
  saving,           // copying into MediaStore / SAF / public folder
}

enum InstallStart { started, scheduledWhenIdle, needsPermission }

// ---------- Info ----------

class VideoOption {
  late int height;               // the shorter side: 2160, 1440, 1080, …; 0 = unknown
  int? estimatedBytes;           // video + audio; null = unknown
  late String codecLabel;        // 'H.264' | 'HEVC' | 'VP9' | 'AV1' | 'HLS' | 'Original'
  late String container;         // 'MP4' | 'WebM' (VP9 is saved as WebM, D-05)
  late bool needsProcessing;     // true when streams must be merged
  late bool mayNotPlayOnOldPhones; // true for AV1
  bool? silent;                  // true when the video has no sound at all
}

class AudioOption {
  late AudioFormat format;
  int? estimatedBytes;
  late bool needsConversion;     // MP3: always; M4A: only if the site offers Opus only
}

class SubtitleTrack {
  late String lang;              // BCP-47 code from the site, e.g. 'en', 'bn'
  late String name;              // display name, e.g. 'English'
  late bool isAuto;              // auto-generated
}

class MultiEntry {
  late int index;                // 1-based position in the list
  late String url;
  String? title;
  String? thumbnailUrl;
  int? durationSec;
  String? unavailableCode;       // 'E02' | 'E03' | 'E07' | null when downloadable
}

class MediaInfo {
  late InfoKind kind;
  late String sourceUrl;         // the URL that was fetched
  late String id;                // site's id for the item or list
  late String extractorKey;      // yt-dlp extractor, e.g. 'Generic'
  late String title;
  String? uploader;
  int? durationSec;
  String? thumbnailUrl;
  late bool isLive;
  late bool hasDrm;
  // single only (empty lists for multi)
  late List<VideoOption> videoOptions;   // highest first
  late List<AudioOption> audioOptions;   // [m4a, mp3]
  late List<SubtitleTrack> subtitles;    // uploaded first, then auto
  String? infoToken;             // id of the cached info JSON, passed back in enqueue
  // multi only
  int? entryCount;               // null when unknown (channels)
  late List<MultiEntry> entries; // first page (up to 50)
  late bool hasMoreEntries;
  late bool isChannel;           // channel or profile: nothing pre-selected
  bool? videoUnavailable;        // single: the site has video, but none Straw can save
}

class EntryPage {
  late List<MultiEntry> entries;
  late bool hasMore;
}

// ---------- Tasks ----------

class FormatChoice {
  late MediaKind kind;
  int? maxHeight;                // video only; null = best available
  AudioFormat? audioFormat;      // audio only; required when kind == audio
}

/// What the browser knew about a linked file that is no video.
class FileRequest {
  late String name;              // with its extension
  String? mimeType;
  int? sizeBytes;
  String? userAgent;
  String? referer;               // the page with the link
  late bool isPrivate;           // from a private tab: sent without cookies
}

class EnqueueRequest {
  late String url;
  late String normalisedUrl;     // from Dart UrlNormaliser
  String? title;
  String? thumbnailUrl;
  int? durationSec;
  late FormatChoice choice;
  late List<String> subtitleLangs;  // empty = none
  String? infoToken;             // from MediaInfo, single videos only
  String? outputName;            // per-task file base name (no folder); null = from title
  String? outputTreeUri;         // per-task SAF tree (content://…); 'standard' = Movies/Straw or Music/Straw; null = folder from settings
  FileRequest? file;             // required when choice.kind == file
  bool? isPrivate;               // from a private tab: notifications do not name it
}

class TaskSnapshot {
  late int id;
  late String sourceUrl;
  late String normalisedUrl;
  late String title;             // falls back to the URL until info is known
  String? thumbnailUrl;
  late FormatChoice choice;
  late TaskStatus status;
  TaskStage? stage;
  double? percent;
  late int downloadedBytes;
  int? totalBytes;
  int? speedBps;
  int? etaSec;
  String? errorCode;
  String? rawError;              // max 20 KB
  late int createdAtMs;
  int? updatedAtMs;              // last change; the newest failure is listed first
}

class TaskEvent {
  late int taskId;
  late TaskStatus status;
  TaskStage? stage;
  double? percent;
  late int downloadedBytes;
  int? totalBytes;
  int? speedBps;
  int? etaSec;
  String? errorCode;
}

class CompletedTask {
  late int taskId;
  late String contentUri;        // content:// (MediaStore or SAF) or file:// on API 26–28
  late String displayName;       // file name with extension
  late String mimeType;
  late MediaKind kind;
  late int sizeBytes;
  int? durationSec;
  late String title;
  late String sourceUrl;
  late String normalisedUrl;
  late FormatChoice choice;
  late String formatLabel;       // e.g. '1080p · H.264 · MP4', 'MP3 · 192 kbps'
  String? thumbnailPath;         // app-private JPEG for the library grid
  late int completedAtMs;
}

// ---------- Config, engine, device ----------

class DownloadConfig {
  late int parallelDownloads;    // 1–5
  late bool wifiOnly;
  String? videoTreeUri;          // SAF tree URI or null = Movies/Straw
  String? audioTreeUri;          // SAF tree URI or null = Music/Straw
}

class EngineState {
  late String version;           // yt-dlp version, e.g. '2026.12.20'
  String? latestKnown;           // newer version found by the last check
  int? lastCheckedAtMs;
  late bool updating;
}

class DeviceInfo {
  late int sdkInt;
  late List<String> abis;        // Build.SUPPORTED_ABIS order
  late String manufacturer;
  late String model;
  late String appVersion;        // '1.2.3'
  late int versionCode;
  late bool isLowRam;            // ActivityManager.isLowRamDevice or RAM < 3 GB
}

class FolderPick {
  late String treeUri;
  late String displayName;
}

// ---------- Host API (Dart → Kotlin) ----------

@HostApi()
abstract class StrawHostApi {
  // Info (SRS-INF)
  @async MediaInfo getBrowserInfo(String url, int? durationSec, bool isPrivate);
  void cancelBrowserLookup();                                 // the sheet closed: stops its engine process
  @async MediaInfo getInfo(String url);                       // 30 s timeout → E99 'timeout'
  @async EntryPage getEntries(String url, int offset, int limit, bool isPrivate);

  // Queue (SRS-DL)
  @async List<int> enqueue(List<EnqueueRequest> requests);    // returns task ids, same order
  @async void pause(int taskId);
  @async void resume(int taskId);
  @async void cancel(int taskId);
  @async void retry(int taskId);
  @async void remove(int taskId);                             // Failed → Cancelled and delete row
  @async List<TaskSnapshot> listTasks();                      // every task not yet imported or removed
  @async int? findActiveTask(String normalisedUrl);           // non-terminal task id or null
  @async List<CompletedTask> takeCompletedTasks();
  @async void ackImported(List<int> taskIds);
  void configure(DownloadConfig config);

  // Engine (SRS-ENG)
  EngineState engineState();
  @async EngineState checkEngineUpdate(bool force);           // force = ignore 7-day and unmetered rules
  @async EngineState updateEngine();                          // waits until the queue is idle
  void setEngineAutoCheck(bool enabled);

  // App update (SRS-UPD)
  bool canInstallPackages();
  void openInstallPermissionSettings();
  @async String downloadUpdateApk(String url, String expectedSha256, String version); // returns file path
  @async InstallStart installApk(String path, bool waitForIdle);

  // Device and permissions
  DeviceInfo deviceInfo();
  bool notificationsAllowed();
  @async bool requestNotificationPermission();                // Android 13+; true on older
  @async bool requestLegacyStoragePermission();               // Android 8–9; true on 10+
  @async FolderPick? pickFolder();                            // ACTION_OPEN_DOCUMENT_TREE

  // Files (SRS-LIB)
  void openFile(String contentUri, String mimeType);          // ACTION_VIEW chooser ("Open with…")
  void shareFiles(List<String> contentUris, String mimeType);
  @async List<bool> filesExist(List<String> contentUris);
  @async Map<String, String> savedSubtitles(String contentUri);
  @async bool deleteFile(String contentUri);

  // Share activity (SRS-INP)
  String? takeSharedText();                                   // text of the intent that opened ShareActivity
  String? takeLaunchUri();                                    // file to open, from a "Download complete" tap
  void closeShareSheet();                                     // finish ShareActivity
  void showToast(String message);                             // Android Toast; survives the sheet closing
}

// ---------- Flutter API (Kotlin → Dart) ----------

@FlutterApi()
abstract class StrawFlutterApi {
  void onSharedText(String text);      // new share while the sheet is open
  void onLaunchUri(String contentUri); // notification tapped while the app is open
}

// ---------- Event stream (Kotlin → Dart) ----------

@EventChannelApi()
abstract class StrawEventApi {
  TaskEvent taskEvents();
}
