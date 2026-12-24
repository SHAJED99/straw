import 'dart:convert';

import 'package:flutter_test/flutter_test.dart';
import 'package:straw/core/error_code.dart';
import 'package:straw/core/error_log.dart';
import 'package:straw/data/native/straw_api.g.dart';

// SRS-ERR-03
void main() {
  final device = DeviceInfo(
    sdkInt: 35,
    abis: ['arm64-v8a', 'armeabi-v7a'],
    manufacturer: 'Xiaomi',
    model: '23073RPBFG',
    appVersion: '0.1.0',
    versionCode: 1,
    isLowRam: false,
  );

  String build({String? raw, Uri? url}) => ErrorLog.build(
        appVersion: '0.1.0',
        engineVersion: '2026.12.12',
        device: device,
        code: ErrorCode.e07,
        failingUrl: url,
        raw: raw,
      );

  test('has every field and only the host of the URL', () {
    final log = build(raw: 'ERROR: Video unavailable', url: Uri.parse('https://www.example.com/watch?v=secret123'));
    for (final part in ['Straw 0.1.0', 'yt-dlp 2026.12.12', 'API 35', 'Xiaomi 23073RPBFG', 'arm64-v8a', 'E07',
      'www.example.com', 'ERROR: Video unavailable']) {
      expect(log, contains(part));
    }
    expect(log, isNot(contains('secret123')));
    expect(log, isNot(contains('/watch')));
  });

  test('missing URL and raw text are fine', () {
    final log = build();
    expect(log, contains('Site unknown'));
  });

  test('cut to 20 KB without splitting a character', () {
    final log = build(raw: 'é' * 30000);
    final bytes = utf8.encode(log).length;
    expect(bytes, lessThanOrEqualTo(ErrorLog.maxBytes));
    expect(bytes, greaterThan(ErrorLog.maxBytes - 4));
    expect(log, startsWith('Straw 0.1.0'));
  });

  test('error codes parse and suggest engine updates', () {
    expect(ErrorCode.fromCode('E05'), ErrorCode.e05);
    expect(ErrorCode.fromCode('e11'), ErrorCode.e11);
    expect(ErrorCode.fromCode('E42'), ErrorCode.e99);
    expect(ErrorCode.fromCode(null), ErrorCode.e99);
    expect(ErrorCode.e01.code, 'E01');
    expect(ErrorCode.values.where((c) => c.suggestsEngineUpdate), [ErrorCode.e01, ErrorCode.e07, ErrorCode.e99]);
  });
}
