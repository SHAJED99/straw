import 'error_code.dart';

/// The only exception the native wrapper lets through (SRS-IF-07).
class StrawException implements Exception {
  const StrawException(this.code, this.message, {this.raw, this.requiredBytes});

  final ErrorCode code;

  /// Short reason for logs.
  final String message;

  /// Engine text, at most 20 KB.
  final String? raw;

  /// E06 only: bytes the user has to free.
  final int? requiredBytes;

  @override
  String toString() => 'StrawException(${code.code}: $message)';
}
