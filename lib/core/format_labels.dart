import '../data/models/app_settings.dart';
import '../data/native/straw_api.g.dart';

String size(int? bytes) => switch (bytes) {
  null => '',
  >= 1073741824 => ' · ${(bytes / 1073741824).toStringAsFixed(2)} GB',
  > 0 && < 1048576 => ' · ${(bytes / 1024).ceil()} KB',
  _ => ' · ${(bytes / 1048576).toStringAsFixed(1)} MB',
};

String statusLabel(TaskStatus status, TaskStage? stage) => switch (stage) {
  TaskStage.preparing => 'Preparing',
  TaskStage.downloading => 'Downloading',
  TaskStage.waitingToRetry => 'Waiting to retry',
  TaskStage.merging => 'Merging',
  TaskStage.converting => 'Converting',
  TaskStage.saving => 'Saving',
  null => switch (status) {
    TaskStatus.queued => 'Queued',
    TaskStatus.downloading => 'Downloading',
    TaskStatus.processing => 'Processing',
    TaskStatus.paused => 'Paused',
    TaskStatus.waitingForNetwork => 'Waiting for network',
    TaskStatus.completed => 'Completed',
    TaskStatus.failed => 'Failed',
    TaskStatus.cancelled => 'Cancelled',
  },
};

String speedLabel(int bytes) => bytes >= 1048576
    ? '${(bytes / 1048576).toStringAsFixed(1)} MB/s'
    : '${(bytes / 1024).round()} KB/s';

/// '45s left', '3m 20s left', '1h 5m left'.
String timeLeft(int seconds) => switch (seconds) {
  >= 3600 => '${seconds ~/ 3600}h ${seconds % 3600 ~/ 60}m left',
  >= 60 => '${seconds ~/ 60}m ${seconds % 60}s left',
  _ => '${seconds}s left',
};

/// Running downloads for the browser's start page: how many, and the one that is furthest on.
Map<String, Object?> runningSummary(List<TaskSnapshot> tasks) {
  final running = tasks
      .where(
        (t) => const {
          TaskStatus.queued,
          TaskStatus.downloading,
          TaskStatus.processing,
          TaskStatus.waitingForNetwork,
        }.contains(t.status),
      )
      .toList();
  int rank(TaskSnapshot t) => switch (t.status) {
    TaskStatus.downloading || TaskStatus.processing => 0,
    TaskStatus.waitingForNetwork => 1,
    _ => 2,
  };
  TaskSnapshot? first;
  for (final t in running) {
    if (first == null || rank(t) < rank(first)) first = t;
  }
  final speed = first?.status == TaskStatus.downloading
      ? first!.speedBps
      : null;
  final eta = first?.etaSec;
  final percent = first?.percent?.round().clamp(0, 100);
  return {
    'count': running.length,
    if (first != null) ...{
      'title': first.title,
      'percent': percent,
      'detail': [
        statusLabel(first.status, first.stage),
        if (percent != null) '$percent%',
        if (speed != null) speedLabel(speed),
        if (speed != null && eta != null) timeLeft(eta),
      ].join(' · '),
    },
  };
}

/// The saved file's name without its extension: what the user chose to call it.
String fileLabel(String displayName) {
  final dot = displayName.lastIndexOf('.');
  return dot > 0 ? displayName.substring(0, dot) : displayName;
}

String videoLabel(VideoOption v) => [
  if (v.height > 0) '${v.height}p',
  v.codecLabel,
  '${v.container}${size(v.estimatedBytes)}',
  if (v.silent ?? false) 'No sound',
].join(' · ');

/// Shown when the site has video that Straw cannot save, so only sound is offered.
const onlySoundNotice =
    "Straw can't save this video's picture. Only the sound is available.";

/// The rows of the browser's download sheet, in the order of [browserFormats].
/// Structured, so the sheet never reads meaning out of a label.
List<Map<String, Object?>> browserRows(MediaInfo media) => [
  for (final v in media.videoOptions)
    {
      'audio': false,
      'name': v.height > 0 ? '${v.height}p' : v.codecLabel,
      'detail': [if (v.height > 0) v.codecLabel, v.container].join(' · '),
      'size': _sizeText(v.estimatedBytes),
      'silent': v.silent ?? false,
    },
  for (final a in media.audioOptions)
    {
      'audio': true,
      'name': a.format.name.toUpperCase(),
      'detail': '',
      'size': _sizeText(a.estimatedBytes),
      'silent': false,
    },
];

String? _sizeText(int? bytes) =>
    bytes == null ? null : size(bytes).replaceFirst(' · ', '');

/// The positions in [browserFormats] that match Settings best: the highest quality
/// not above the preferred one, else the lowest offered; the preferred audio format,
/// else the first. Null when nothing of that kind is offered.
({int? video, int? audio}) preferredRows(MediaInfo media, AppSettings prefs) {
  final videos = media.videoOptions;
  final limit = prefs.defaultMaxHeight;
  int? video;
  for (var i = 0; i < videos.length; i++) {
    final height = videos[i].height;
    if (limit != null && height > limit) continue;
    if (video == null || height > videos[video].height) video = i;
  }
  if (video == null && videos.isNotEmpty) {
    video = 0;
    for (var i = 1; i < videos.length; i++) {
      if (videos[i].height < videos[video!].height) video = i;
    }
  }
  final sounds = media.audioOptions;
  final match = sounds.indexWhere((a) => a.format == prefs.defaultAudioFormat);
  return (
    video: video,
    audio: sounds.isEmpty ? null : videos.length + (match < 0 ? 0 : match),
  );
}

List<(String, FormatChoice)> browserFormats(MediaInfo media) => [
  for (final v in media.videoOptions)
    (
      videoLabel(v),
      FormatChoice(
        kind: MediaKind.video,
        maxHeight: v.height > 0 ? v.height : null,
      ),
    ),
  for (final a in media.audioOptions)
    (
      '${a.format.name.toUpperCase()}${size(a.estimatedBytes)}',
      FormatChoice(kind: MediaKind.audio, audioFormat: a.format),
    ),
];
