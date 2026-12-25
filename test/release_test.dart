import 'package:flutter_test/flutter_test.dart';
import 'package:straw/app_updates.dart';
import 'package:straw/player.dart';

void main() {
  final release = {
    'tag_name': 'v1.12.0',
    'draft': false,
    'prerelease': false,
    'body': 'notes',
    'assets': [
      {'name': 'straw-1.12.0-armeabi-v7a.apk'},
      {'name': 'straw-1.12.0-arm64-v8a.apk'},
    ],
  };
  test('release selection respects ABI order and semantic version', () {
    final offer = selectRelease(release, '1.9.0', [
      'x86_64',
      'arm64-v8a',
      'armeabi-v7a',
    ]);
    expect(offer!.apkUrl, endsWith('/v1.12.0/straw-1.12.0-arm64-v8a.apk'));
    expect(selectRelease(release, '1.12.0', []), isNull);
    expect(selectRelease(release, '2.0.0', []), isNull);
    expect(selectRelease(release, '1.0.0', ['x86_64'])!.apkUrl, isNull);
  });
  test('reject malformed, prerelease and draft versions', () {
    for (final change in [
      {'tag_name': 'bad'},
      {'tag_name': '1.1.0'},
      {'draft': true},
      {'prerelease': true},
    ]) {
      expect(selectRelease({...release, ...change}, '0.1.0', []), isNull);
    }
  });
  test('checksum must match the exact asset name', () {
    final hash = 'AB' * 32;
    expect(checksum('$hash  a.apk\r\n', 'a.apk'), hash.toLowerCase());
    expect(checksum('$hash  ab.apk', 'a.apk'), isNull);
    expect(checksum('abcd  a.apk', 'a.apk'), isNull);
  });
  test('finished tracks start from the beginning', () {
    expect(resumePosition(95000, 100000), 0);
    expect(resumePosition(94999, 100000), 94999);
    expect(resumePosition(4100, 0), 4100);
  });
}
