import 'package:freezed_annotation/freezed_annotation.dart';

import '../native/straw_api.g.dart';

part 'library_models.freezed.dart';

/// A finished download in the library; same fields as table `saved_files` (SDD 6.4).
@freezed
abstract class SavedFile with _$SavedFile {
  const factory SavedFile({
    required int id,
    required int nativeTaskId,
    required String contentUri,
    required String displayName,
    required String title,
    required String mimeType,
    required MediaKind kind,
    required int sizeBytes,
    int? durationSec,
    required String sourceUrl,
    required String normalisedUrl,
    required String choiceKey,
    required String formatLabel,
    String? thumbnailPath,
    required int createdAtMs,
    @Default(0) int lastPlayPositionMs,
  }) = _SavedFile;
}

enum LibrarySort { newest, oldest, name, size }

/// The names of the kinds, and all of them.
enum LibraryFilter { all, video, audio, file }

@freezed
abstract class LibraryQuery with _$LibraryQuery {
  const factory LibraryQuery({
    @Default('') String search,
    @Default(LibrarySort.newest) LibrarySort sort,
    @Default(LibraryFilter.all) LibraryFilter filter,
  }) = _LibraryQuery;
}
