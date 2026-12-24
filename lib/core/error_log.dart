import 'dart:convert';

import '../data/native/straw_api.g.dart';
import 'error_code.dart';

/// The text behind "Copy log" and "Report a problem" (SRS-ERR-03).
abstract final class ErrorLog {
  static const maxBytes = 20 * 1024;

  static String build({
    required String appVersion,
    required String engineVersion,
    required DeviceInfo device,
    required ErrorCode code,
    required Uri? failingUrl, // only its host is written
    required String? raw,
  }) {
    final header = [
      'Straw $appVersion',
      'Engine yt-dlp $engineVersion',
      'Android API ${device.sdkInt}',
      'Device ${device.manufacturer} ${device.model}',
      'ABI ${device.abis.isEmpty ? 'unknown' : device.abis.first}',
      'Error ${code.code}',
      'Site ${failingUrl?.host.isNotEmpty == true ? failingUrl!.host : 'unknown'}',
      '',
    ].join('\n');
    final text = raw == null || raw.isEmpty ? header : '$header\n$raw';
    return _cutUtf8(text, maxBytes);
  }

  /// Cuts [text] to at most [max] UTF-8 bytes without splitting a character.
  static String _cutUtf8(String text, int max) {
    final bytes = utf8.encode(text);
    if (bytes.length <= max) return text;
    var end = max;
    while (end > 0 && (bytes[end] & 0xC0) == 0x80) {
      end--; // step back over continuation bytes
    }
    return utf8.decode(bytes.sublist(0, end));
  }
}
