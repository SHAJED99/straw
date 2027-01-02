import 'package:flutter/foundation.dart';
import 'package:flutter/services.dart';

/// Only fixed categories and app stack locations enter the local history.
abstract final class Diagnostics {
  static const channel = MethodChannel('straw/diagnostics');

  static void install() {
    final framework = FlutterError.onError;
    FlutterError.onError = (details) {
      record('Flutter', details.exception, details.stack);
      framework?.call(details);
    };
    final previous = PlatformDispatcher.instance.onError;
    PlatformDispatcher.instance.onError = (error, stack) {
      record('Async', error, stack);
      return previous?.call(error, stack) ?? false;
    };
  }

  static String classify(String message) {
    final text = message.toLowerCase().replaceAll('\u2019', "'");
    final status = RegExp(r'http(?: error)?[ :]+([45]\d\d)\b').firstMatch(text);
    if (status != null) return 'HTTP ${status[1]}';
    for (final item in const {
      'tls fingerprint': 'TLS rejected',
      'attempting impersonation': 'TLS rejected',
      'ip address is blocked': 'IP blocked',
      'authentication is required': 'Login required',
      'login required': 'Login required',
      "confirm you're not a bot": 'Rate limited',
      'confirm your age': 'Age restricted',
      'sign in': 'Login required',
      'no video found': 'No public video',
      'no downloadable formats': 'No formats',
      'unsupported url': 'Unsupported link',
      'no address associated': 'DNS lookup failed',
      'timed out': 'Timeout',
      'timeout': 'Timeout',
      'did not answer within': 'Timeout',
      'rate limit': 'Rate limited',
      'private video': 'Private video',
      'unavailable': 'Unavailable',
      'permission denied': 'Permission denied',
      'no space left': 'Storage full',
    }.entries) {
      if (text.contains(item.key)) return item.value;
    }
    return '';
  }

  static String summary(Object error, [StackTrace? stack]) {
    final code =
        error is PlatformException && RegExp(r'^E\d\d$').hasMatch(error.code)
        ? error.code
        : '';
    final frames = RegExp(
      r'package:straw/[\w/]+\.dart:\d+(?::\d+)?',
    ).allMatches(stack?.toString() ?? '').take(4).map((m) => m[0]!);
    return [
      error.runtimeType.toString(),
      code,
      classify(error.toString()),
      ...frames,
    ].where((s) => s.isNotEmpty).join(' ');
  }

  static Future<void> record(
    String source,
    Object error, [
    StackTrace? stack,
  ]) async {
    try {
      await channel.invokeMethod<void>(
        'record',
        '$source ${summary(error, stack)}',
      );
    } catch (_) {
      // Reporting must never trigger another error, even during engine teardown.
    }
  }

  /// Who signed this copy, from OfficialCopy.kt. Empty when Android does not tell.
  static Future<String> origin() async {
    try {
      return await channel.invokeMethod<String>('origin') ?? '';
    } catch (_) {
      return '';
    }
  }

  static Future<String> read() async =>
      await channel.invokeMethod<String>('read') ?? '';
  static Future<void> clear() => channel.invokeMethod<void>('clear');
  static Future<void> share(String text) =>
      channel.invokeMethod<void>('share', text);
}
