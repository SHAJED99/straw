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
  e99;

  /// 'E01' … 'E11', 'E99'.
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
