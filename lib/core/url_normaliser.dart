/// Normalises URLs for duplicate checks (SRS-INP-06; rules in SDD 6.2).
abstract final class UrlNormaliser {
  static const _dropExact = {'si', 'feature'};

  /// Old sites write names in other character sets, which Dart refuses to read.
  static String _decode(String name) {
    try {
      return Uri.decodeQueryComponent(name);
    } on FormatException {
      return name;
    } on ArgumentError {
      return name;
    }
  }

  static String normalise(Uri url) {
    final scheme = url.scheme.toLowerCase();
    final host = url.host.toLowerCase();
    final defaultPort =
        (scheme == 'http' && url.port == 80) ||
        (scheme == 'https' && url.port == 443);

    // Keep the remaining parameters in their original order, including repeats.
    final kept = <String>[];
    if (url.query.isNotEmpty) {
      for (final part in url.query.split('&')) {
        if (part.isEmpty) continue;
        final name = _decode(part.split('=').first).toLowerCase();
        if (_dropExact.contains(name) || name.startsWith('utm_')) continue;
        kept.add(part);
      }
    }

    final b = StringBuffer('$scheme://');
    if (url.userInfo.isNotEmpty) b.write('${url.userInfo}@');
    b.write(host);
    if (url.hasPort && !defaultPort) b.write(':${url.port}');
    b.write(url.path);
    if (kept.isNotEmpty) b.write('?${kept.join('&')}');
    // Some sites put the page itself after # ("#/video/1"); a plain #part is dropped.
    if (url.fragment.startsWith('/') || url.fragment.startsWith('!')) {
      b.write('#${url.fragment}');
    }
    return b.toString();
  }
}
