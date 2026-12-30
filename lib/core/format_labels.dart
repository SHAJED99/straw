import '../data/native/straw_api.g.dart';

String size(int? bytes) => switch (bytes) {
  null => '',
  >= 1073741824 => ' · ${(bytes / 1073741824).toStringAsFixed(2)} GB',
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

/// '45s left', '3m 20s left', '1h 5m left'.
String timeLeft(int seconds) => switch (seconds) {
  >= 3600 => '${seconds ~/ 3600}h ${seconds % 3600 ~/ 60}m left',
  >= 60 => '${seconds ~/ 60}m ${seconds % 60}s left',
  _ => '${seconds}s left',
};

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
