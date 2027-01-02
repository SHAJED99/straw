import 'package:flutter_test/flutter_test.dart';
import 'package:straw/core/report.dart';

/// SRS-ERR-04: a report names the website, never the full link.
void main() {
  test('only the name of the website is kept', () {
    for (final (typed, site) in const [
      ('example.com', 'example.com'),
      ('  https://www.Example.com/watch?v=secret#t=1 ', 'example.com'),
      ('m.example.com/private/abc', 'm.example.com'),
      ('https://me:pass@example.com/x', 'example.com'),
      ('Look at this https://example.com/p/1', 'example.com'),
      ('https://bücher.de/a', 'bücher.de'),
      ('Example', 'Example'),
      ('my phone', 'my phone'),
      ('intent://token/secret', ''),
      ('example.com%2Fprivate%3Ftoken%3Dsecret', ''),
      ('example.com%FF', ''),
      ('tel:+8801712345678', ''),
      ('alice:password', ''),
      ('password: hunter2', ''),
      ('01712345678', ''),
      ('415-555-0123', ''),
      ('Channel 4', 'Channel 4'),
      ('', ''),
    ]) {
      expect(Report.site(typed), site, reason: typed);
    }
  });

  test('links in the steps lose their private part', () {
    expect(
      Report.answers('', 'Opened https://example.com/a?token=secret twice'),
      endsWith('Opened example.com twice'),
    );
    expect(
      Report.answers('', 'Opened example.com/private?token=secret, on/off'),
      endsWith('Opened example.com on/off'),
    );
    expect(Report.answers('', '//example.com/a?b'), endsWith(': (link)'));
    expect(Report.answers('', 'x://%FF/secret'), endsWith('tapped: (link)'));
  });

  test('a draft address stays short enough for GitHub', () {
    expect(Report.site('a' * 10000).length, 60);
    final short = Report.draft('a/b', 'T', 'Body & more');
    expect(short.path, '/a/b/issues/new');
    expect(short.queryParameters, {'title': 'T', 'body': 'Body & more'});
    final long = Report.draft('a/b', 'T', '👨‍👩‍👧‍👦' * 400);
    expect(long.toString().length, lessThanOrEqualTo(Report.maxDraft));
    expect(long.queryParameters['body'], endsWith('…'));
  });

  test('the title and the answers hold without answers too', () {
    expect(Report.title('E01', 'example.com'), 'Straw E01 on example.com');
    expect(Report.title('', ''), 'Straw problem');
    expect(
      Report.answers('', ' '),
      'Website: not given\nWhat I tapped: not given',
    );
    expect(
      Report.answers('example.com', 'Held the video\n'),
      'Website: example.com\nWhat I tapped: Held the video',
    );
  });

  test('an idea has a short title and a text without phone details', () {
    expect(Report.ideaTitle(' Save\nat night '), 'Idea: Save at night');
    expect(
      Report.ideaTitle('${'word ' * 11}longest of them all'),
      'Idea: ${('word ' * 11).trim()}…',
    );
    expect(Report.ideaTitle('😀' * 61), 'Idea: ${'😀' * 60}…');
    expect(
      Report.idea('Save at night ', 'Cheaper data', '0.5.0'),
      'What I would like Straw to do:\nSave at night\n\n'
      'How it would help me:\nCheaper data\n\nStraw 0.5.0',
    );
    expect(Report.idea('A', ' ', '1'), isNot(contains('help me')));
  });
}
