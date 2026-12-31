import 'package:flutter_test/flutter_test.dart';
import 'package:straw/core/url_normaliser.dart';

// SRS-INP-06
void main() {
  String n(String url) => UrlNormaliser.normalise(Uri.parse(url));

  test('lower-cases scheme and host, keeps path case', () {
    expect(
      n('HTTPS://WWW.Example.COM/Watch/AbC'),
      'https://www.example.com/Watch/AbC',
    );
  });

  test('removes the fragment', () {
    expect(n('https://example.com/v#t=30'), 'https://example.com/v');
    expect(
      n('https://example.com/#/v/1'),
      isNot(n('https://example.com/#/v/2')),
    );
  });

  test('removes utm_*, si and feature, keeps the rest in order', () {
    expect(
      n(
        'https://example.com/watch?v=abc&utm_source=x&si=123&t=10&feature=share&UTM_Medium=y',
      ),
      'https://example.com/watch?v=abc&t=10',
    );
  });

  test('drops an empty query', () {
    expect(n('https://example.com/a?si=1'), 'https://example.com/a');
    expect(n('https://example.com/a?'), 'https://example.com/a');
  });

  test('drops default ports only', () {
    expect(n('https://example.com:443/a'), 'https://example.com/a');
    expect(n('http://example.com:80/a'), 'http://example.com/a');
    expect(n('https://example.com:8443/a'), 'https://example.com:8443/a');
  });

  test('a name in another character set stays as it is', () {
    expect(
      n('https://e.org/d.php?caf%E9.pdf&utm_a=1'),
      'https://e.org/d.php?caf%E9.pdf',
    );
  });

  test('same video shared two ways compares equal', () {
    expect(n('https://youtu.be/abc?si=XYZ'), n('https://YOUTU.BE/abc#x'));
  });
}
