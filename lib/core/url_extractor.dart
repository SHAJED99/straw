/// Finds the link in shared text (SRS-INP-02, SRS-NFR-10; rules in SDD 6.2).
abstract final class UrlExtractor {
  static final _url = RegExp('https?://[^\\s<>"\'\\u0000-\\u001F]+', caseSensitive: false);
  static const _trailing = '.,;:!?';
  static const _pairs = {')': '(', ']': '[', '}': '{'};

  /// First http/https URL in [text], or null.
  static Uri? firstHttpUrl(String text) {
    final match = _url.firstMatch(text);
    if (match == null) return null;
    var url = match.group(0)!;

    // Trim trailing punctuation and closing brackets that were not opened inside the URL.
    while (url.isNotEmpty) {
      final last = url[url.length - 1];
      if (_trailing.contains(last)) {
        url = url.substring(0, url.length - 1);
        continue;
      }
      final open = _pairs[last];
      if (open != null && _count(url, last) > _count(url, open)) {
        url = url.substring(0, url.length - 1);
        continue;
      }
      break;
    }

    final uri = Uri.tryParse(url);
    if (uri == null || uri.host.isEmpty) return null;
    return uri;
  }

  static int _count(String s, String ch) => ch.allMatches(s).length;
}
