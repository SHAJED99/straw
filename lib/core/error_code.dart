/// Error codes shown to the user (PRD error table, SRS-ERR-01).
enum ErrorCode {
  e01,
  e02,
  e03,
  e04,
  e05,
  e06,
  e07,
  e08,
  e09,
  e10,
  e11,
  e12,
  e99;

  /// 'E01' … 'E12', 'E99'.
  String get code => name.toUpperCase();

  /// Parses 'E01' (any case); unknown or null → [e99].
  static ErrorCode fromCode(String? code) {
    if (code == null) return e99;
    final lower = code.trim().toLowerCase();
    for (final c in values) {
      if (c.name == lower) return c;
    }
    return e99;
  }

  /// Errors that a newer engine may fix (SRS-ENG-06).
  bool get suggestsEngineUpdate => this == e01 || this == e07 || this == e99;
}

/// The same for a file that is no video. The engine has no part in it, but a link often works only once.
String fileFailureReason(String? code) => switch (ErrorCode.fromCode(code)) {
  ErrorCode.e05 || ErrorCode.e06 || ErrorCode.e09 => failureReason(code),
  ErrorCode.e07 => 'The site no longer has this file.',
  ErrorCode.e12 =>
    'The site sent a web page instead of the file. Open the page again and tap the link once more.',
  _ =>
    'The site did not send this file. Open the page again and tap the link once more.',
};

String failureReason(String? code) => switch (ErrorCode.fromCode(code)) {
  ErrorCode.e01 => "Straw can't download from this link.",
  ErrorCode.e02 =>
    'Private videos and links that need a login are unsupported.',
  ErrorCode.e03 => 'This video is copy-protected.',
  ErrorCode.e04 => 'This video is unavailable in your country.',
  ErrorCode.e05 => 'Check your internet connection.',
  ErrorCode.e06 => 'Free up storage and try again.',
  ErrorCode.e07 => 'This video is no longer available.',
  ErrorCode.e08 => 'Age-restricted videos require a login.',
  ErrorCode.e09 => 'The site is limiting downloads. Try again later.',
  ErrorCode.e10 => 'Could not process the downloaded file.',
  ErrorCode.e11 => 'Wait until the live stream ends.',
  ErrorCode.e12 =>
    "The site returned a different video or an unverified source. Nothing was downloaded.",
  ErrorCode.e99 => 'Download failed. Try again or check for engine updates.',
};
