import 'core/diagnostics.dart';
import 'package:flutter/services.dart';
import 'package:get/get.dart';
import 'package:material_ui/material_ui.dart';
import 'data/db/app_database.dart';
import 'data/native/straw_api.g.dart';
import 'download_controller.dart';
import 'download_views.dart';
import 'app_updates.dart';
import 'preferences.dart';
import 'library.dart';
import 'data/models/app_settings.dart';

void main() => bootstrap(false);

void bootstrap(bool share) {
  WidgetsFlutterBinding.ensureInitialized();
  Diagnostics.install();
  AppBinding(share).dependencies();
  runApp(StrawApp(share: share));
}

@pragma('vm:entry-point')
void shareMain() => bootstrap(true);

class AppBinding extends Bindings {
  AppBinding(this.share);
  final bool share;
  @override
  void dependencies() {
    Get.put(
      DownloadController(
        StrawHostApi(),
        AppDatabase.open(),
        taskEvents(),
        sharing: share,
      ),
    );
  }
}

/// The native browser copies these colours in res/values/browser_theme.xml.
ThemeData strawTheme(Brightness brightness) {
  final colors = brightness == Brightness.light ? _light : _dark;
  // The same letters and flat surfaces as the native browser (BrowserTheme.kt).
  const plain = TextStyle(letterSpacing: 0);
  const text = TextTheme(
    titleLarge: plain,
    titleMedium: plain,
    titleSmall: plain,
    bodyLarge: plain,
    bodyMedium: plain,
    bodySmall: plain,
    labelLarge: plain,
    labelMedium: plain,
    labelSmall: plain,
  );
  RoundedRectangleBorder round(double radius) =>
      RoundedRectangleBorder(borderRadius: BorderRadius.circular(radius));
  OutlineInputBorder field(BorderSide side) => OutlineInputBorder(
    borderRadius: BorderRadius.circular(16),
    borderSide: side,
  );
  return ThemeData(
    colorScheme: colors,
    useMaterial3: true,
    textTheme: text,
    appBarTheme: AppBarTheme(
      backgroundColor: colors.surface,
      scrolledUnderElevation: 0,
      centerTitle: false,
      titleTextStyle: TextStyle(
        color: colors.onSurface,
        fontSize: 22,
        fontWeight: FontWeight.w600,
      ),
    ),
    cardTheme: CardThemeData(
      elevation: 0,
      color: colors.surfaceContainer,
      margin: const EdgeInsets.symmetric(vertical: 6),
      shape: round(20),
    ),
    inputDecorationTheme: InputDecorationTheme(
      filled: true,
      fillColor: colors.surfaceContainer,
      border: field(BorderSide.none),
      enabledBorder: field(BorderSide.none),
      focusedBorder: field(BorderSide(color: colors.secondary, width: 2)),
      errorBorder: field(BorderSide(color: colors.error)),
      focusedErrorBorder: field(BorderSide(color: colors.error, width: 2)),
    ),
    // Selection never relies on the pale colour alone.
    navigationBarTheme: NavigationBarThemeData(
      backgroundColor: colors.surfaceContainer,
      indicatorColor: colors.secondaryContainer,
      indicatorShape: StadiumBorder(
        side: BorderSide(color: colors.secondary, width: 2),
      ),
      iconTheme: WidgetStateProperty.resolveWith(
        (states) => IconThemeData(
          color: states.contains(WidgetState.selected)
              ? colors.onSecondaryContainer
              : colors.onSurfaceVariant,
        ),
      ),
      labelTextStyle: WidgetStateProperty.resolveWith(
        (states) => states.contains(WidgetState.selected)
            ? TextStyle(
                fontSize: 12,
                color: colors.onSurface,
                fontWeight: FontWeight.w700,
              )
            : TextStyle(fontSize: 12, color: colors.onSurfaceVariant),
      ),
    ),
    switchTheme: SwitchThemeData(
      trackColor: WidgetStateProperty.resolveWith(
        (states) =>
            states.contains(WidgetState.selected) &&
                !states.contains(WidgetState.disabled)
            ? colors.tertiary
            : null,
      ),
      thumbColor: WidgetStateProperty.resolveWith(
        (states) =>
            states.contains(WidgetState.selected) &&
                !states.contains(WidgetState.disabled)
            ? colors.onTertiary
            : null,
      ),
    ),
    textButtonTheme: TextButtonThemeData(
      style: TextButton.styleFrom(foregroundColor: colors.secondary),
    ),
    progressIndicatorTheme: ProgressIndicatorThemeData(color: colors.tertiary),
  );
}

/// The logo's teal and mint, docs/BROWSER-DESIGN.md "Colours".
const _light = ColorScheme(
  brightness: Brightness.light,
  primary: Color(0xff0f3d3e),
  onPrimary: Color(0xffffffff),
  primaryContainer: Color(0xffbff3e3),
  onPrimaryContainer: Color(0xff0f3d3e),
  secondary: Color(0xff0b7a64),
  onSecondary: Color(0xffffffff),
  secondaryContainer: Color(0xffbff3e3),
  onSecondaryContainer: Color(0xff0f3d3e),
  tertiary: Color(0xff14ae90),
  onTertiary: Color(0xffffffff),
  tertiaryContainer: Color(0xffd5e3f7),
  onTertiaryContainer: Color(0xff0e2526),
  error: Color(0xffba1a1a),
  onError: Color(0xffffffff),
  errorContainer: Color(0xffffdad6),
  onErrorContainer: Color(0xff410002),
  surface: Color(0xfff4fbf9),
  onSurface: Color(0xff0e2526),
  onSurfaceVariant: Color(0xff3f4f4e),
  surfaceContainerLowest: Color(0xffffffff),
  surfaceContainerLow: Color(0xffffffff),
  surfaceContainer: Color(0xffe6f2ef),
  surfaceContainerHigh: Color(0xffffffff),
  surfaceContainerHighest: Color(0xffdcebe7),
  outline: Color(0xff6b7f7c),
  outlineVariant: Color(0xffdcebe7),
  inverseSurface: Color(0xff0e2526),
  onInverseSurface: Color(0xfff4fbf9),
  inversePrimary: Color(0xffbff3e3),
  surfaceTint: Color(0x00000000),
);
const _dark = ColorScheme(
  brightness: Brightness.dark,
  primary: Color(0xff2dd4a7),
  onPrimary: Color(0xff062b2c),
  primaryContainer: Color(0xff173b3c),
  onPrimaryContainer: Color(0xffddebe8),
  secondary: Color(0xff2dd4a7),
  onSecondary: Color(0xff062b2c),
  secondaryContainer: Color(0xff173b3c),
  onSecondaryContainer: Color(0xffddebe8),
  tertiary: Color(0xff2dd4a7),
  onTertiary: Color(0xff062b2c),
  tertiaryContainer: Color(0xff22335c),
  onTertiaryContainer: Color(0xffddebe8),
  error: Color(0xffffb4ab),
  onError: Color(0xff690005),
  errorContainer: Color(0xff4a1512),
  onErrorContainer: Color(0xffffdad6),
  surface: Color(0xff0a1f20),
  onSurface: Color(0xffddebe8),
  onSurfaceVariant: Color(0xffa9c2be),
  surfaceContainerLowest: Color(0xff123233),
  surfaceContainerLow: Color(0xff123233),
  surfaceContainer: Color(0xff123233),
  surfaceContainerHigh: Color(0xff173b3c),
  surfaceContainerHighest: Color(0xff1f4a4b),
  outline: Color(0xff7f9995),
  outlineVariant: Color(0xff1f4a4b),
  inverseSurface: Color(0xffddebe8),
  onInverseSurface: Color(0xff0a1f20),
  inversePrimary: Color(0xff062b2c),
  surfaceTint: Color(0x00000000),
);

class StrawApp extends GetView<DownloadController> {
  const StrawApp({super.key, this.share = false});
  final bool share;
  @override
  Widget build(BuildContext context) {
    return Obx(
      () => MaterialApp(
        themeMode: switch (controller.settings.value?.theme) {
          ThemeChoice.dark => ThemeMode.dark,
          ThemeChoice.light => ThemeMode.light,
          _ => ThemeMode.system,
        },
        title: 'Straw',
        debugShowCheckedModeBanner: false,
        color: share ? Colors.transparent : null,
        theme: strawTheme(Brightness.light),
        darkTheme: strawTheme(Brightness.dark),
        navigatorKey: Get.key,
        builder: (context, child) =>
            SystemBars(Theme.of(context).colorScheme.surface, child: child!),
        home: Obx(
          () => !controller.accepted.value
              ? const Notice()
              : controller.starting.value && !controller.sharing
              ? const Scaffold()
              : const Home(),
        ),
      ),
    );
  }
}

/// Android's bottom bar in the colour above it. Flutter makes it black before Android 15.
class SystemBars extends StatelessWidget {
  const SystemBars(this.color, {super.key, required this.child});
  final Color color;
  final Widget child;
  @override
  Widget build(BuildContext context) {
    final dark = Theme.of(context).brightness == Brightness.dark;
    return AnnotatedRegion<SystemUiOverlayStyle>(
      value: (dark ? SystemUiOverlayStyle.light : SystemUiOverlayStyle.dark)
          .copyWith(
            systemNavigationBarColor: color,
            systemNavigationBarIconBrightness: dark
                ? Brightness.light
                : Brightness.dark,
          ),
      child: child,
    );
  }
}

class Home extends GetView<DownloadController> {
  const Home({super.key});
  @override
  Widget build(BuildContext context) {
    final c = controller;
    final colors = Theme.of(context).colorScheme;
    if (c.sharing) {
      // Flutter does not move this sheet above the keyboard by itself.
      final keyboard = MediaQuery.viewInsetsOf(context).bottom;
      return Material(
        color: Colors.black38,
        child: SafeArea(
          child: Padding(
            padding: EdgeInsets.only(bottom: keyboard),
            child: Column(
              children: [
                Expanded(
                  child: GestureDetector(
                    behavior: HitTestBehavior.opaque,
                    // The sheet has its own Close button for screen readers.
                    excludeFromSemantics: true,
                    onTap: c.api.closeShareSheet,
                    child: const SizedBox.expand(),
                  ),
                ),
                Container(
                  constraints: BoxConstraints(
                    maxHeight:
                        (MediaQuery.sizeOf(context).height - keyboard) * .8,
                  ),
                  decoration: BoxDecoration(
                    color: colors.surface,
                    borderRadius: const BorderRadius.vertical(
                      top: Radius.circular(28),
                    ),
                  ),
                  child: ListView(
                    shrinkWrap: true,
                    padding: const EdgeInsets.all(18),
                    children: [
                      ListTile(
                        title: const Text('Save with Straw'),
                        leading: const Icon(Icons.download_rounded),
                        trailing: IconButton(
                          tooltip: 'Close',
                          onPressed: c.api.closeShareSheet,
                          icon: const Icon(Icons.close),
                        ),
                      ),
                      const Composer(),
                    ],
                  ),
                ),
              ],
            ),
          ),
        ),
      );
    }
    return Obx(
      () => PopScope(
        canPop: c.browsing.value,
        onPopInvokedWithResult: (popped, _) {
          if (popped) return;
          if (c.adding.value && !c.busy.value) {
            c.linkFocus.unfocus();
            c.adding.value = false;
            c.info.value = null;
          } else {
            c.openBrowser(home: true);
          }
        },
        child: Scaffold(
          appBar: AppBar(
            leading: IconButton(
              tooltip: 'Back to browser',
              onPressed: c.busy.value || c.browsing.value
                  ? null
                  : () => c.openBrowser(home: true),
              icon: const Icon(Icons.arrow_back),
            ),
            title: Text(c.tab.value == 2 ? 'Settings' : 'Downloads'),
            actions: [
              // Beside large words the title would be cut off.
              if (c.tab.value != 2 &&
                  MediaQuery.textScalerOf(context).scale(14) > 18)
                IconButton(
                  tooltip: 'Add link',
                  onPressed: c.busy.value ? null : c.addLink,
                  icon: const Icon(Icons.add),
                )
              else if (c.tab.value != 2)
                TextButton.icon(
                  onPressed: c.busy.value ? null : c.addLink,
                  icon: const Icon(Icons.add),
                  label: const Text('Add link'),
                ),
            ],
          ),
          body: SafeArea(
            child: RefreshIndicator(
              onRefresh: c.tab.value == 1
                  ? () => c.guard(c.refreshLibrary)
                  : c.refreshTasks,
              child: ListView(
                // Each list keeps its own place.
                key: PageStorageKey('list ${c.tab.value}'),
                physics: const AlwaysScrollableScrollPhysics(),
                padding: const EdgeInsets.fromLTRB(18, 8, 18, 30),
                children: [
                  if (c.error.isNotEmpty && c.tab.value != 0)
                    const ErrorNotice(),
                  if (c.tab.value == 0) ...[
                    if (c.clipboard.value != null) const ClipboardPrompt(),
                    UpdatePanel(c.updates),
                    if (c.adding.value ||
                        c.busy.value ||
                        c.info.value != null ||
                        c.error.isNotEmpty ||
                        c.notice.isNotEmpty)
                      const Composer(),
                    const SizedBox(height: 12),
                    if (c.tasks.isEmpty)
                      EmptyState(
                        Icons.download_outlined,
                        c.files.isEmpty
                            ? 'No downloads yet'
                            : 'No active downloads',
                        'Tap Add link or hold a video in the browser.',
                        action: c.browsing.value || c.busy.value
                            ? null
                            : ('Open browser', () => c.openBrowser(home: true)),
                      ),
                    for (final task in c.tasks) TaskCard(task),
                  ] else if (c.tab.value == 1)
                    const LibraryView()
                  else ...[
                    const Preferences(),
                    const AboutSection(),
                  ],
                ],
              ),
            ),
          ),
          bottomNavigationBar: c.tab.value == 2
              ? null
              : SystemBars(
                  colors.surfaceContainer,
                  child: NavigationBar(
                    selectedIndex: c.tab.value,
                    onDestinationSelected: (i) {
                      c.tab.value = i;
                      if (i == 1) c.guard(c.refreshLibrary);
                    },
                    destinations: const [
                      NavigationDestination(
                        icon: Icon(Icons.downloading_rounded),
                        label: 'Active',
                      ),
                      NavigationDestination(
                        icon: Icon(Icons.video_library_outlined),
                        label: 'Completed',
                      ),
                    ],
                  ),
                ),
        ),
      ),
    );
  }
}

class Composer extends GetView<DownloadController> {
  const Composer({super.key});
  @override
  Widget build(BuildContext context) {
    final c = controller;
    return Obx(() {
      final media = c.info.value;
      final loading = c.busy.value;
      return Column(
        crossAxisAlignment: CrossAxisAlignment.stretch,
        children: [
          if (media == null && (!c.sharing || !loading)) ...[
            TextField(
              controller: c.link,
              focusNode: c.linkFocus,
              enabled: !loading,
              keyboardType: TextInputType.url,
              autocorrect: false,
              enableSuggestions: false,
              onSubmitted: (_) => c.inspect(),
              textInputAction: TextInputAction.go,
              decoration: InputDecoration(
                labelText: 'Video link',
                hintText: 'https://…',
                prefixIcon: const Icon(Icons.link),
                suffixIcon: Row(
                  mainAxisSize: MainAxisSize.min,
                  children: [
                    if (!c.sharing)
                      IconButton(
                        tooltip: 'Open in Straw Browser',
                        onPressed: loading || c.browsing.value
                            ? null
                            : c.openBrowser,
                        icon: const Icon(Icons.language_rounded),
                      ),
                    IconButton(
                      tooltip: 'Paste',
                      icon: const Icon(Icons.content_paste_rounded),
                      onPressed: () async {
                        final data = await Clipboard.getData(
                          Clipboard.kTextPlain,
                        );
                        if (data?.text != null) c.link.text = data!.text!;
                      },
                    ),
                  ],
                ),
              ),
            ),
            const SizedBox(height: 12),
            FilledButton.icon(
              onPressed: loading ? null : c.inspect,
              icon: const Icon(Icons.search),
              label: const Text('Find formats'),
            ),
          ],
          if (loading) ...[
            const SizedBox(height: 12),
            const LinearProgressIndicator(),
            const SizedBox(height: 8),
            Text(media == null ? 'Looking up video…' : 'Please wait…'),
          ],
          if (c.notice.isNotEmpty)
            Card(
              child: ListTile(
                leading: const Icon(Icons.info_outline),
                title: Text(c.notice.value),
                trailing: IconButton(
                  tooltip: 'Dismiss',
                  icon: const Icon(Icons.close),
                  onPressed: () => c.notice.value = '',
                ),
              ),
            ),
          if (c.error.isNotEmpty) const ErrorNotice(),
          if (c.error.isNotEmpty &&
              c.fromBrowser &&
              c.lastFailure?.code == 'E12')
            OutlinedButton.icon(
              onPressed: loading || c.browsing.value
                  ? null
                  : () => c.openBrowser(home: true),
              icon: const Icon(Icons.arrow_back),
              label: const Text('Back to video'),
            ),
          if (c.error.isNotEmpty && c.browserFallback.value)
            OutlinedButton.icon(
              onPressed: loading || c.browsing.value ? null : c.openBrowser,
              icon: const Icon(Icons.language_rounded),
              label: const Text('Open in Straw Browser'),
            ),
          // Not behind the open browser: it may be about a private tab.
          if (media != null && !c.browsing.value) FormatPicker(media),
        ],
      );
    });
  }
}
