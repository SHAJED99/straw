import 'package:drift/native.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:http/http.dart' as http;
import 'package:http/testing.dart';
import 'package:straw/app_updates.dart';
import 'package:straw/data/db/app_database.dart';
import 'package:straw/data/native/straw_api.g.dart';

class _Device extends StrawHostApi {
  @override
  Future<DeviceInfo> deviceInfo() async => DeviceInfo(
    sdkInt: 37,
    abis: ['arm64-v8a'],
    manufacturer: 'Google',
    model: 'Pixel',
    appVersion: '0.1.0',
    versionCode: 1000,
    isLowRam: false,
  );
}

void main() {
  for (final status in [403, 429]) {
    test('REST $status uses verified project tag and honors backoff', () async {
      final db = AppDatabase(NativeDatabase.memory());
      addTearDown(db.close);
      final requests = <String>[];
      final client = MockClient((req) async {
        requests.add('${req.method} ${req.url}');
        if (req.url.host == 'api.github.com') return http.Response('', status);
        if (req.method == 'HEAD') {
          return http.Response(
            '',
            302,
            headers: {'location': '$website/releases/tag/v0.1.1'},
          );
        }
        return http.Response('${'a' * 64}  straw-0.1.1-arm64-v8a.apk', 200);
      });
      final updates = Updates(_Device(), db, client: client);
      await updates.check(manual: true);
      expect(
        updates.offer.value?.apkUrl,
        '$website/releases/download/v0.1.1/straw-0.1.1-arm64-v8a.apk',
      );
      await updates.check();
      expect(requests.length, 3);
      await updates.check(manual: true);
      expect(requests.skip(3), [
        'HEAD $website/releases/latest',
        'GET $website/releases/download/v0.1.1/SHA256SUMS.txt',
      ]);
    });
  }
  test('rejects foreign redirects, invalid tags and prereleases', () async {
    for (final location in [
      'https://example.org/v1.0.0',
      '$website/releases/tag/v1.2.0-beta',
      '$website/releases/tag/v1.2.0?x',
    ]) {
      final client = MockClient(
        (_) async => http.Response('', 302, headers: {'location': location}),
      );
      await expectLater(
        releaseFromWeb(client, '0.1.0', []),
        throwsFormatException,
      );
    }
  });
  test(
    'no release, current version and missing checksums are distinct',
    () async {
      var location = '$website/releases';
      final client = MockClient(
        (req) async => req.method == 'HEAD'
            ? http.Response('', 302, headers: {'location': location})
            : http.Response('', 404),
      );
      await expectLater(
        releaseFromWeb(client, '0.1.0', []),
        throwsA(isA<NoRelease>()),
      );
      location = '$website/releases/tag/v0.1.1';
      expect(await releaseFromWeb(client, '0.1.1', []), isNull);
      final offer = await releaseFromWeb(client, '0.1.0', ['arm64-v8a']);
      expect(offer!.apkUrl, isNull);
    },
  );
}
