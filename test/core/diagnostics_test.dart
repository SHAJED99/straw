import 'package:flutter/services.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:straw/core/diagnostics.dart';

void main() {
  TestWidgetsFlutterBinding.ensureInitialized();
  test('only categories and app frames enter the report', () {
    final text = Diagnostics.summary(
      PlatformException(
        code: 'E99',
        message: 'HTTP Error 403: https://private.example/?token=secret',
        details: 'Bearer sensitive',
      ),
      StackTrace.fromString(
        '#0 Foo (package:straw/player.dart:4:12)\n#1 file:///private/name',
      ),
    );
    expect(
      text,
      'PlatformException E99 HTTP 403 package:straw/player.dart:4:12',
    );
  });
  test('blocked lookups and sign-in errors are distinct', () {
    expect(Diagnostics.classify('TLS fingerprint'), 'TLS rejected');
    expect(
      Diagnostics.classify(
        'The extractor is attempting impersonation, but no target is available',
      ),
      'TLS rejected',
    );
    expect(
      Diagnostics.classify('Account authentication is required'),
      'Login required',
    );
    expect(Diagnostics.classify('IP address is blocked'), 'IP blocked');
  });
  test('missing platform channel cannot cause another crash', () async {
    await Diagnostics.record('Flutter', StateError('private data'));
  });
}
