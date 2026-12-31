import '../data/native/straw_api.g.dart';

extension FormatChoiceKey on FormatChoice {
  /// 'video:best', 'video:1080', 'audio:m4a', 'audio:mp3', 'file'. Used for duplicate checks.
  String get key => switch (kind) {
    MediaKind.video => 'video:${maxHeight ?? 'best'}',
    MediaKind.audio => 'audio:${(audioFormat ?? AudioFormat.m4a).name}',
    MediaKind.file => 'file',
  };
}
