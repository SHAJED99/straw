import 'package:drift/drift.dart' hide isNull;
import 'package:drift/native.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:straw/data/db/app_database.dart';
import 'package:straw/data/native/straw_api.g.dart';

// SDD 6.4, SRS-DATA-01
void main() {
  late AppDatabase db;

  setUp(() => db = AppDatabase(NativeDatabase.memory(setup: configureConnection)));
  tearDown(() => db.close());

  SavedFilesCompanion file(int taskId, String uri) => SavedFilesCompanion.insert(
        nativeTaskId: taskId,
        contentUri: uri,
        displayName: 'Video.mp4',
        title: 'Video',
        mimeType: 'video/mp4',
        kind: MediaKind.video,
        sizeBytes: 1000,
        sourceUrl: 'https://example.com/v',
        normalisedUrl: 'https://example.com/v',
        choiceKey: 'video:1080',
        formatLabel: '1080p · H.264 · MP4',
        createdAtMs: 1,
      );

  test('a new database has the single app_update_state row', () async {
    final rows = await db.select(db.appUpdateState).get();
    expect(rows, hasLength(1));
    expect(rows.single.id, 1);
    expect(rows.single.latestVersion, isNull);
  });

  test('app_update_state refuses a second row', () async {
    expect(
      () => db.into(db.appUpdateState).insert(const AppUpdateStateCompanion(id: Value(2))),
      throwsA(isA<SqliteException>()),
    );
  });

  test('saved_files: enum round trip, defaults and unique task id', () async {
    await db.into(db.savedFiles).insert(file(7, 'content://media/1'));
    final row = await db.select(db.savedFiles).getSingle();
    expect(row.kind, MediaKind.video);
    expect(row.lastPlayPositionMs, 0);
    expect(row.durationSec, isNull);

    // Importing the same native task twice must not create a second row.
    await db.into(db.savedFiles).insert(file(7, 'content://media/2'), mode: InsertMode.insertOrIgnore);
    expect(await db.select(db.savedFiles).get(), hasLength(1));
  });

  test('settings entries upsert by key', () async {
    await db.into(db.settingsEntries).insertOnConflictUpdate(SettingsEntriesCompanion.insert(key: 'theme', value: 'dark'));
    await db.into(db.settingsEntries).insertOnConflictUpdate(SettingsEntriesCompanion.insert(key: 'theme', value: 'light'));
    final rows = await db.select(db.settingsEntries).get();
    expect(rows.single.value, 'light');
  });

  test('indexes from SDD 6.4 exist', () async {
    final names = await db
        .customSelect("SELECT name FROM sqlite_master WHERE type = 'index' AND name LIKE 'idx_saved_%'")
        .map((r) => r.read<String>('name'))
        .get();
    expect(names, containsAll(['idx_saved_norm', 'idx_saved_created']));
  });
}
