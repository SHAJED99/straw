import 'package:flutter_test/flutter_test.dart';
import 'package:straw/core/semver.dart';

// SRS-UPD-03
void main() {
  test('parses tags with and without v', () {
    expect(SemVer.tryParse('v1.2.3'), const SemVer(1, 2, 3));
    expect(SemVer.tryParse('1.2.3'), const SemVer(1, 2, 3));
    expect(SemVer.tryParse(' v10.0.12 ').toString(), '10.0.12');
  });

  test('unparsable tags give null', () {
    for (final t in ['', 'v1.2', '1.2.3.4', 'v1.2.3-beta', 'latest', 'V1.2.3x', '1..3']) {
      expect(SemVer.tryParse(t), isNull, reason: t);
    }
  });

  test('orders numerically, not as text', () {
    expect(SemVer.tryParse('1.10.0')! > SemVer.tryParse('1.9.9')!, isTrue);
    expect(SemVer.tryParse('2.0.0')! > SemVer.tryParse('1.99.99')!, isTrue);
    expect(SemVer.tryParse('1.0.1')! < SemVer.tryParse('1.0.2')!, isTrue);
    expect(SemVer.tryParse('1.0.0')!.compareTo(SemVer.tryParse('v1.0.0')!), 0);
  });
}
