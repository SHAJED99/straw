import 'package:drift/drift.dart';

import '../native/straw_api.g.dart';

/// Library of finished downloads (SDD 6.4, SRS-LIB, SRS-DATA).
@DataClassName('SavedFileRow')
@TableIndex(name: 'idx_saved_norm', columns: {#normalisedUrl})
@TableIndex(name: 'idx_saved_created', columns: {#createdAtMs})
class SavedFiles extends Table {
  IntColumn get id => integer().autoIncrement()();
  IntColumn get nativeTaskId => integer().unique()();
  TextColumn get contentUri => text().unique()();
  TextColumn get displayName => text()();
  TextColumn get title => text()();
  TextColumn get mimeType => text()();
  IntColumn get kind => intEnum<MediaKind>()();
  IntColumn get sizeBytes => integer()();
  IntColumn get durationSec => integer().nullable()();
  TextColumn get sourceUrl => text()();
  TextColumn get normalisedUrl => text()();
  TextColumn get choiceKey => text()();
  TextColumn get formatLabel => text()();
  TextColumn get thumbnailPath => text().nullable()();
  IntColumn get createdAtMs => integer()();
  IntColumn get lastPlayPositionMs => integer().withDefault(const Constant(0))();
}

/// Key/value settings; keys and formats in SDD 6.5.
@DataClassName('SettingsEntry')
class SettingsEntries extends Table {
  TextColumn get key => text()();
  TextColumn get value => text()();

  @override
  Set<Column> get primaryKey => {key};
}

/// App self-update state, a single row with id 1 (SRS-UPD).
@DataClassName('AppUpdateStateRow')
class AppUpdateState extends Table {
  @override
  String get tableName => 'app_update_state';

  IntColumn get id => integer().withDefault(const Constant(1))();
  TextColumn get latestVersion => text().nullable()();
  TextColumn get releaseNotes => text().nullable()();
  TextColumn get releaseUrl => text().nullable()();
  TextColumn get apkUrl => text().nullable()();
  TextColumn get apkSha256 => text().nullable()();
  IntColumn get lastCheckedAtMs => integer().nullable()();
  IntColumn get rateLimitedUntilMs => integer().nullable()();
  TextColumn get dismissedVersion => text().nullable()();
  IntColumn get dismissedAtMs => integer().nullable()();
  TextColumn get downloadedApkPath => text().nullable()();

  @override
  Set<Column> get primaryKey => {id};

  @override
  List<String> get customConstraints => ['CHECK (id = 1)'];
}
