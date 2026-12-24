import 'package:flutter_test/flutter_test.dart';
import 'package:straw/core/url_extractor.dart';

// SRS-INP-02, SRS-NFR-10
void main() {
  String? first(String text) => UrlExtractor.firstHttpUrl(text)?.toString();

  test('finds a URL inside other text', () {
    expect(first('Watch this! https://example.com/v/123 so good'), 'https://example.com/v/123');
  });

  test('takes the first of several URLs', () {
    expect(first('a http://one.test/x and https://two.test/y'), 'http://one.test/x');
  });

  test('scheme is matched in any case', () {
    expect(first('HTTPS://Example.com/a'), 'https://example.com/a'); // Uri lower-cases scheme and host
  });

  test('trims trailing punctuation', () {
    expect(first('see https://example.com/a.'), 'https://example.com/a');
    expect(first('see https://example.com/a?!'), 'https://example.com/a');
    expect(first('https://example.com/a, then'), 'https://example.com/a');
  });

  test('trims an unmatched closing bracket but keeps a matched one', () {
    expect(first('(link: https://example.com/a)'), 'https://example.com/a');
    expect(first('https://en.wikipedia.org/wiki/Straw_(drink)'), 'https://en.wikipedia.org/wiki/Straw_(drink)');
    expect(first('[https://example.com/b]'), 'https://example.com/b');
  });

  test('stops at quotes and angle brackets', () {
    expect(first('<a href="https://example.com/c">x</a>'), 'https://example.com/c');
  });

  test('no URL gives null', () {
    expect(first('no link here'), isNull);
    expect(first(''), isNull);
  });

  test('other schemes are ignored', () {
    expect(first('ftp://example.com/a file:///sdcard/x javascript:alert(1)'), isNull);
    expect(first('intent://x then https://ok.test/'), 'https://ok.test/');
  });

  test('a URL without a host is rejected', () {
    expect(first('https:// nothing'), isNull);
  });
}
