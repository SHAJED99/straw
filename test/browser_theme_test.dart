import 'dart:io';

import 'package:flutter_test/flutter_test.dart';
import 'package:material_ui/material_ui.dart';
import 'package:straw/main.dart';

/// SRS-UI-01: the native browser uses the same Material 3 colours as the app.
void main() {
  final xml = File(
    'android/app/src/main/res/values/browser_theme.xml',
  ).readAsStringSync();
  final native = {
    for (final m in RegExp(
      r'<color name="(\w+)">#(\w{6})</color>',
    ).allMatches(xml))
      m[1]!: Color(int.parse('ff${m[2]}', radix: 16)),
  };

  for (final brightness in Brightness.values) {
    final name = brightness.name;
    test('browser colours match the $name scheme', () {
      final s = strawTheme(brightness).colorScheme;
      final expected = {
        'surface': s.surface,
        'surface_container_low': s.surfaceContainerLow,
        'surface_container': s.surfaceContainer,
        'surface_container_high': s.surfaceContainerHigh,
        'surface_container_highest': s.surfaceContainerHighest,
        'on_surface': s.onSurface,
        'on_surface_variant': s.onSurfaceVariant,
        'primary': s.primary,
        'on_primary': s.onPrimary,
        'secondary_container': s.secondaryContainer,
        'on_secondary_container': s.onSecondaryContainer,
        'secondary': s.secondary,
        'tertiary': s.tertiary,
        'tertiary_container': s.tertiaryContainer,
        'outline': s.outline,
        'error': s.error,
      };
      expect(
        native.keys.where((k) => k.startsWith('straw_${name}_')).toSet(),
        expected.keys.map((k) => 'straw_${name}_$k').toSet(),
      );
      expected.forEach((role, color) {
        expect(
          native['straw_${name}_$role']!.toARGB32(),
          color.toARGB32(),
          reason: '$name $role',
        );
      });
    });

    test('browser text is readable in the $name theme', () {
      Color c(String role) => native['straw_${name}_$role']!;
      void compare(Color one, Color two, String reason) {
        final a = one.computeLuminance() + .05;
        final b = two.computeLuminance() + .05;
        expect(
          a > b ? a / b : b / a,
          greaterThanOrEqualTo(4.5),
          reason: reason,
        );
      }

      void check(String front, String back) =>
          compare(c(front), c(back), '$front on $back');
      void checkPrivate(String front, String back) => compare(
        native['straw_private_$front']!,
        native['straw_private_$back']!,
        'private $front on $back',
      );

      // The first frame uses the same background.
      expect(
        xml,
        contains('<color name="straw_start">@color/straw_light_surface<'),
      );
      for (final back in [
        'surface',
        'surface_container_low',
        'surface_container',
        'surface_container_high',
        'surface_container_highest',
        'tertiary_container',
      ]) {
        for (final front in ['on_surface', 'on_surface_variant', 'primary']) {
          check(front, back);
        }
      }
      check('on_surface', 'secondary_container');
      check('on_secondary_container', 'secondary_container');
      check('on_primary', 'primary');
      check('error', 'surface_container_high');
      check('error', 'surface_container_low');
      // Links.
      check('secondary', 'surface');
      check('secondary', 'surface_container');
      check('secondary', 'surface_container_high');
      for (final back in ['page', 'bar', 'raised']) {
        for (final front in ['text', 'muted', 'accent', 'error']) {
          checkPrivate(front, back);
        }
      }
      checkPrivate('on_accent', 'accent');
    });
  }
}
