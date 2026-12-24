// Spike S-05 (SDD section 14). Throw-away code on the spike branch.
//
// Two engines from one FlutterEngineGroup open the same Drift database in WAL
// mode and write to it at the same moment. The share engine also reports how
// long its first frame took after the activity's onCreate.
// ignore_for_file: avoid_print, depend_on_referenced_packages

import 'dart:async';

import 'package:drift/drift.dart';
import 'package:drift_flutter/drift_flutter.dart';
import 'package:flutter/material.dart' hide Table;
import 'package:sqlite3/common.dart';

class SpikeDb extends GeneratedDatabase {
  SpikeDb(super.executor);

  @override
  Iterable<TableInfo<Table, dynamic>> get allTables => const [];

  @override
  List<DatabaseSchemaEntity> get allSchemaEntities => const [];

  @override
  int get schemaVersion => 1;
}

void _log(String s) => print('STRAW_SPIKE $s');

void _setup(CommonDatabase db) {
  db.execute('PRAGMA journal_mode=WAL');
  db.execute('PRAGMA busy_timeout=5000');
}

SpikeDb _open(bool shared) => SpikeDb(
  driftDatabase(
    name: 'spike05',
    native: DriftNativeOptions(shareAcrossIsolates: shared, setup: _setup),
  ),
);

String _arg(List<String> args, String key) =>
    args.firstWhere((a) => a.startsWith('$key='), orElse: () => '$key=0').substring(key.length + 1);

Future<void> _hammer(String who, List<String> args) async {
  final shared = args.contains('shared');
  final startAt = int.parse(_arg(args, 'at'));
  final db = _open(shared);
  var errors = 0;
  String? firstErr;
  try {
    await db.customStatement(
      'CREATE TABLE IF NOT EXISTS t (id INTEGER PRIMARY KEY AUTOINCREMENT, who TEXT, at INTEGER)',
    );
    final mode = await db.customSelect('PRAGMA journal_mode').getSingle();
    _log('$who journal_mode=${mode.data.values.first} shared=$shared');
    final wait = startAt - DateTime.now().millisecondsSinceEpoch;
    if (wait > 0) await Future<void>.delayed(Duration(milliseconds: wait));
    final sw = Stopwatch()..start();
    for (var i = 0; i < 300; i++) {
      try {
        await db.transaction(() async {
          await db.customInsert(
            'INSERT INTO t (who, at) VALUES (?, ?)',
            variables: [Variable.withString(who), Variable.withInt(DateTime.now().microsecondsSinceEpoch)],
          );
          await db.customSelect('SELECT COUNT(*) AS c FROM t').getSingle();
        });
      } catch (e) {
        errors++;
        firstErr ??= '$e';
      }
    }
    final rows = await db.customSelect('SELECT who, COUNT(*) AS c FROM t GROUP BY who').get();
    _log(
      'RESULT S05 db who=$who shared=$shared errors=$errors ms=${sw.elapsedMilliseconds} '
      'counts=${rows.map((r) => r.data).toList()} firstErr=$firstErr',
    );
  } catch (e) {
    _log('RESULT S05 db who=$who shared=$shared OPEN-FAILED $e');
  } finally {
    await db.close();
  }
}

/// Headless engine standing in for the main app engine.
@pragma('vm:entry-point')
void spikeMainEngine(List<String> args) {
  WidgetsFlutterBinding.ensureInitialized();
  unawaited(_hammer('main', args));
}

/// UI engine standing in for the share sheet (ShareActivity).
@pragma('vm:entry-point')
void spikeShareEngine(List<String> args) {
  final t0 = int.parse(_arg(args, 't0'));
  WidgetsFlutterBinding.ensureInitialized();
  WidgetsBinding.instance.addPostFrameCallback((_) {
    _log('RESULT S05 firstFrame ${DateTime.now().millisecondsSinceEpoch - t0} ms after onCreate');
  });
  runApp(const _Sheet());
  unawaited(_hammer('share', args));
}

class _Sheet extends StatelessWidget {
  const _Sheet();

  @override
  Widget build(BuildContext context) {
    return MaterialApp(
      debugShowCheckedModeBanner: false,
      theme: ThemeData(colorSchemeSeed: const Color(0xFF2DD4A7)),
      home: Scaffold(
        backgroundColor: Colors.transparent,
        body: Align(
          alignment: Alignment.bottomCenter,
          child: Card(
            margin: EdgeInsets.zero,
            child: SizedBox(
              height: 280,
              width: double.infinity,
              child: Center(child: Text('Straw share sheet (spike S-05)')),
            ),
          ),
        ),
      ),
    );
  }
}
