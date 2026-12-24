import 'package:drift/drift.dart';
import 'package:drift_flutter/drift_flutter.dart';
import 'package:sqlite3/common.dart';

import '../native/straw_api.g.dart';
import 'tables.dart';

part 'app_database.g.dart';

/// Library, settings and app-update state (SDD 6.4). Both Flutter engines open this
/// file, so it runs in WAL mode with a busy timeout (S-05: no errors with two writers).
@DriftDatabase(tables: [SavedFiles, SettingsEntries, AppUpdateState])
class AppDatabase extends _$AppDatabase {
  AppDatabase(super.executor);

  /// The app's database file, `straw.sqlite` in the app documents folder.
  factory AppDatabase.open() => AppDatabase(
        driftDatabase(
          name: 'straw',
          native: const DriftNativeOptions(setup: configureConnection),
        ),
      );

  /// Every schema change adds a migration step and a migration test (SRS-DATA-01).
  @override
  int get schemaVersion => 1;

  @override
  MigrationStrategy get migration => MigrationStrategy(
        onCreate: (m) async {
          await m.createAll();
          await into(appUpdateState).insert(const AppUpdateStateCompanion(id: Value(1)));
        },
      );
}

/// Runs on every new SQLite connection.
void configureConnection(CommonDatabase db) {
  db.execute('PRAGMA journal_mode=WAL');
  db.execute('PRAGMA busy_timeout=5000');
}
