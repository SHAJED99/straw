import '../data/native/straw_api.g.dart';

String size(int? bytes) => switch (bytes) {
  null => '',
  >= 1073741824 => ' · ${(bytes / 1073741824).toStringAsFixed(2)} GB',
  _ => ' · ${(bytes / 1048576).toStringAsFixed(1)} MB',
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
].join(' · ');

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
