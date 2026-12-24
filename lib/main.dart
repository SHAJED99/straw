import 'package:flutter/material.dart';
import 'package:get/get.dart';

// Spike branch only: keeps the S-05 entry points in the AOT snapshot.
export 'spike/s05.dart';

/// Placeholder entry point. The real start-up (bootstrap, AppBinding, AppPages)
/// is described in docs/SDD.md section 6.1 and replaces this once built.
void main() {
  runApp(const StrawApp());
}

class StrawApp extends StatelessWidget {
  const StrawApp({super.key});

  static const seed = Color(0xFF2DD4A7); // Straw mint (BRD Branding)

  @override
  Widget build(BuildContext context) {
    return GetMaterialApp(
      title: 'Straw',
      debugShowCheckedModeBanner: false,
      theme: ThemeData(colorSchemeSeed: seed, useMaterial3: true),
      darkTheme: ThemeData(
        colorSchemeSeed: seed,
        brightness: Brightness.dark,
        useMaterial3: true,
      ),
      home: const _PlaceholderHome(),
    );
  }
}

class _PlaceholderHome extends StatelessWidget {
  const _PlaceholderHome();

  @override
  Widget build(BuildContext context) {
    return const Scaffold(
      body: Center(
        child: Text('Straw', style: TextStyle(fontSize: 32)),
      ),
    );
  }
}
