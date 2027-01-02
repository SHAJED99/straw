/// The texts of "Report a problem" (SRS-ERR-04) and "Suggest an idea" (SRS-ABT-03).
abstract final class Report {
  static final _host = RegExp(
    r'^[\p{L}\p{M}\p{N}_-]+(\.[\p{L}\p{M}\p{N}_-]+)+$',
    unicode: true,
  );
  static final _word = RegExp(
    r"^(?!(.*\p{N}){5})[\p{L}\p{M}\p{N}.,'&-]+$",
    unicode: true,
  );

  /// Only the name of the website in [typed], never the rest of its address:
  /// reports on GitHub are public, and a link may be private.
  static String site(String typed) {
    final words = typed.trim().split(RegExp(r'\s+'));
    for (final word in words) {
      final host = _hostOf(word);
      if (host != null) {
        return host.startsWith('www.') ? host.substring(4) : host;
      }
    }
    // A name such as "Example". Anything that may be a number, a login or a
    // broken link is left out whole.
    if (!words.every(_word.hasMatch)) return '';
    return String.fromCharCodes(words.join(' ').runes.take(60));
  }

  static String? _hostOf(String word) {
    try {
      // Uri writes the letters of other alphabets as %XX.
      final host = Uri.decodeComponent(
        Uri.parse(word.contains('://') ? word : 'https://$word').host,
      );
      return host.length <= 253 && _host.hasMatch(host) ? host : null;
    } on FormatException {
      return null;
    } on ArgumentError {
      return null;
    }
  }

  /// The title of the GitHub issue.
  static String title(String code, String site) => [
    'Straw',
    if (code.isNotEmpty) code else 'problem',
    if (site.isNotEmpty) 'on $site',
  ].join(' ');

  /// The answers as they stand at the top of a report. A link in [steps]
  /// becomes the name of its website.
  static String answers(String site, String steps) {
    final told = steps.trim().replaceAllMapped(
      RegExp(r'\S*[/?#@]\S*'),
      (word) =>
          _hostOf(word[0]!) ?? (word[0]!.contains('//') ? '(link)' : word[0]!),
    );
    return 'Website: ${site.isEmpty ? 'not given' : site}\n'
        'What I tapped: ${told.isEmpty ? 'not given' : told}';
  }

  /// The address of a GitHub draft. GitHub refuses addresses over 8 KB, so the
  /// end of a longer [body] is left out.
  static Uri draft(String repo, String title, String body) {
    Uri address(String body) => Uri.https('github.com', '/$repo/issues/new', {
      'title': title,
      'body': body,
    });
    var room = maxDraft - address('…').toString().length;
    final kept = <int>[];
    for (final rune in body.runes) {
      room -= Uri.encodeQueryComponent(String.fromCharCode(rune)).length;
      if (room < 0) return address('${String.fromCharCodes(kept)}…');
      kept.add(rune);
    }
    return address(body);
  }

  static const maxDraft = 7000;

  /// An idea's GitHub title: whole words of it, up to about 60 characters.
  static String ideaTitle(String idea) {
    final text = idea.trim().replaceAll(RegExp(r'\s+'), ' ');
    if (text.runes.length <= 60) return 'Idea: $text';
    final start = String.fromCharCodes(text.runes.take(60));
    final end = start.lastIndexOf(' ');
    return 'Idea: ${end > 0 ? start.substring(0, end) : start}…';
  }

  /// The whole text of an idea. It holds no errors and nothing about the phone.
  static String idea(String idea, String why, String version) => [
    'What I would like Straw to do:\n${idea.trim()}',
    if (why.trim().isNotEmpty) 'How it would help me:\n${why.trim()}',
    'Straw $version',
  ].join('\n\n');
}
