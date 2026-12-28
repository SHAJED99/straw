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

class StrawApp extends GetView<DownloadController> {
  const StrawApp({super.key, this.share = false});
  final bool share;
  @override
  Widget build(BuildContext context) {
    ThemeData theme(Brightness brightness) => ThemeData(
      brightness: brightness,
      colorSchemeSeed: const Color(0xff22c69b),
      useMaterial3: true,
    );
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
        theme: theme(Brightness.light),
        darkTheme: theme(Brightness.dark),
        navigatorKey: Get.key,
        home: Obx(
          () => controller.accepted.value ? const Home() : const Notice(),
        ),
      ),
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
      return Material(
        color: Colors.black38,
        child: SafeArea(
          child: Column(
            children: [
              Expanded(
                child: GestureDetector(
                  behavior: HitTestBehavior.opaque,
                  onTap: c.api.closeShareSheet,
                  child: const SizedBox.expand(),
                ),
              ),
              Container(
                constraints: BoxConstraints(
                  maxHeight: MediaQuery.sizeOf(context).height * .8,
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
      );
    }
    return Obx(
      () => Scaffold(
        appBar: AppBar(
          actions: [
            if (c.browserMode.value)
              TextButton.icon(
                onPressed: c.busy.value || c.browsing.value
                    ? null
                    : () => c.openBrowser(home: true),
                icon: const Icon(Icons.language),
                label: const Text('Browser'),
              ),
          ],
          title: Row(
            children: [
              Image.asset(
                'assets/branding/straw.png',
                width: 32,
                height: 32,
                excludeFromSemantics: true,
              ),
              const SizedBox(width: 10),
              const Text(
                'Straw',
                style: TextStyle(fontWeight: FontWeight.w800),
              ),
            ],
          ),
        ),
        body: SafeArea(
          child: RefreshIndicator(
            onRefresh: c.tab.value == 1
                ? () => c.guard(c.refreshLibrary)
                : c.refreshTasks,
            child: ListView(
              physics: const AlwaysScrollableScrollPhysics(),
              padding: const EdgeInsets.fromLTRB(18, 8, 18, 30),
              children: [
                if (c.error.isNotEmpty && c.tab.value != 0) const ErrorNotice(),
                if (c.tab.value == 0) ...[
                  if (c.clipboard.value != null) const ClipboardPrompt(),
                  UpdatePanel(c.updates),
                  const Composer(),
                  const SizedBox(height: 24),
                  Text(
                    'Download queue',
                    style: Theme.of(context).textTheme.titleLarge,
                  ),
                  const SizedBox(height: 10),
                  if (c.tasks.isEmpty)
                    const EmptyState(
                      Icons.download_outlined,
                      'No downloads yet',
                      'Paste a link above or share one from another app.',
                    ),
                  for (final task in c.tasks) TaskCard(task),
                ] else if (c.tab.value == 1)
                  const LibraryView()
                else ...[
                  ListTile(
                    leading: const Icon(Icons.swap_horiz_rounded),
                    title: const Text('App mode'),
                    subtitle: Text(
                      c.browserMode.value ? 'Browser' : 'Video Download',
                    ),
                    trailing: const Icon(Icons.chevron_right),
                    onTap: c.busy.value
                        ? null
                        : () async {
                            final mode = await showModalBottomSheet<bool>(
                              context: context,
                              showDragHandle: true,
                              builder: (ctx) => SafeArea(
                                child: Column(
                                  mainAxisSize: MainAxisSize.min,
                                  children: [
                                    Text(
                                      'App mode',
                                      style: Theme.of(ctx).textTheme.titleLarge,
                                    ),
                                    for (final browser in [false, true])
                                      ListTile(
                                        leading: Icon(
                                          browser
                                              ? Icons.language
                                              : Icons.download_outlined,
                                        ),
                                        title: Text(
                                          browser
                                              ? 'Browser'
                                              : 'Video Download',
                                        ),
                                        subtitle: Text(
                                          browser
                                              ? 'Search, browse and hold a video to save it'
                                              : 'Paste links or share from other apps',
                                        ),
                                        trailing: c.browserMode.value == browser
                                            ? const Icon(Icons.check)
                                            : null,
                                        onTap: () =>
                                            Navigator.pop(ctx, browser),
                                      ),
                                  ],
                                ),
                              ),
                            );
                            if (mode != null) await c.changeMode(mode);
                          },
                  ),
                  const Preferences(),
                  const QueueSettings(),
                  const EnginePanel(),
                  UpdatePanel(c.updates, settings: true),
                  const AboutSection(),
                ],
              ],
            ),
          ),
        ),
        bottomNavigationBar: NavigationBar(
          selectedIndex: c.tab.value,
          onDestinationSelected: (i) {
            c.tab.value = i;
            if (i == 1) c.guard(c.refreshLibrary);
          },
          destinations: const [
            NavigationDestination(
              icon: Icon(Icons.downloading_rounded),
              label: 'Downloads',
            ),
            NavigationDestination(
              icon: Icon(Icons.video_library_outlined),
              label: 'Library',
            ),
            NavigationDestination(
              icon: Icon(Icons.settings_outlined),
              label: 'Settings',
            ),
          ],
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
                border: const OutlineInputBorder(),
                suffixIcon: Row(
                  mainAxisSize: MainAxisSize.min,
                  children: [
                    if (c.browserMode.value)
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
              c.browserFallback.value &&
              (c.sharing || c.browserMode.value))
            OutlinedButton.icon(
              onPressed: loading || c.browsing.value ? null : c.openBrowser,
              icon: const Icon(Icons.language_rounded),
              label: const Text('Open in Straw Browser'),
            ),
          if (media != null) FormatPicker(media),
        ],
      );
    });
  }
}
