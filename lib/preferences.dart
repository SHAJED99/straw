import 'core/diagnostics.dart';
import 'package:flutter/services.dart';
import 'package:get/get.dart';
import 'package:material_ui/material_ui.dart';
import 'package:url_launcher/url_launcher.dart';
import 'app_updates.dart';
import 'core/url_normaliser.dart';
import 'data/models/app_settings.dart';
import 'data/native/straw_api.g.dart';
import 'download_controller.dart';
import 'download_views.dart';

class Notice extends GetView<DownloadController> {
  const Notice({super.key});
  @override
  Widget build(BuildContext context) => Scaffold(
    body: SafeArea(
      child: Center(
        child: SingleChildScrollView(
          padding: const EdgeInsets.all(28),
          child: Obx(() {
            final c = controller;
            if (!c.loaded.value && c.error.isEmpty) {
              return const CircularProgressIndicator();
            }
            return Column(
              crossAxisAlignment: CrossAxisAlignment.start,
              mainAxisSize: MainAxisSize.min,
              children: [
                Icon(
                  Icons.download_rounded,
                  size: 48,
                  color: Theme.of(context).colorScheme.primary,
                ),
                const SizedBox(height: 24),
                Text(
                  'Welcome to Straw',
                  style: Theme.of(context).textTheme.headlineMedium,
                ),
                const SizedBox(height: 16),
                const Text(
                  'Download only public content you own or have permission to save. Respect the rules of the site you use. Straw does not bypass DRM, logins, paywalls or regional restrictions.',
                ),
                const SizedBox(height: 16),
                const Text(
                  'Your library stays on this device. Straw checks GitHub for updates. You can turn off automatic checks in Settings.',
                ),
                if (c.error.isNotEmpty) Text(c.error.value),
                const SizedBox(height: 24),
                if (c.loaded.value)
                  FilledButton(
                    onPressed: c.agree,
                    child: const Text('I agree'),
                  ),
                if (c.sharing)
                  TextButton(
                    onPressed: c.api.closeShareSheet,
                    child: const Text('Cancel'),
                  ),
              ],
            );
          }),
        ),
      ),
    ),
  );
}

class ClipboardPrompt extends GetView<DownloadController> {
  const ClipboardPrompt({super.key});
  @override
  Widget build(BuildContext context) {
    final c = controller;
    return Obx(() {
      final url = c.clipboard.value;
      if (url == null) return const SizedBox.shrink();
      return Card(
        child: ListTile(
          title: const Text('Download copied link?'),
          subtitle: Text(url.host),
          onTap: () {
            c.link.text = url.toString();
            c.adding.value = true;
            c.inspect();
          },
          trailing: IconButton(
            tooltip: 'Dismiss',
            icon: const Icon(Icons.close),
            onPressed: () {
              c.clipboard.value = null;
              c.saveSettings(
                c.settings.value!.copyWith(
                  lastDismissedClipboardUrl: UrlNormaliser.normalise(url),
                ),
              );
            },
          ),
        ),
      );
    });
  }
}

class Preferences extends GetView<DownloadController> {
  const Preferences({super.key});
  @override
  Widget build(BuildContext context) => Obx(() {
    final c = controller;
    final s = c.settings.value!;
    Widget select<T>(
      String title,
      T value,
      List<T> values,
      String Function(T) label,
      AppSettings Function(T) apply,
    ) => ListTile(
      title: Text(title),
      trailing: DropdownButtonHideUnderline(
        child: DropdownButton<T>(
          value: value,
          items: [
            for (final item in values)
              DropdownMenuItem(value: item, child: Text(label(item))),
          ],
          onChanged: (v) {
            if (v != null) c.saveSettings(apply(v));
          },
        ),
      ),
    );
    return Column(
      crossAxisAlignment: CrossAxisAlignment.stretch,
      children: [
        Section('Appearance', [
          select(
            'Theme',
            s.theme,
            ThemeChoice.values,
            (v) => v.name.capitalizeFirst!,
            (v) => s.copyWith(theme: v),
          ),
        ]),
        Section('Downloads', [
          select(
            'Default format',
            s.defaultKind,
            MediaKind.values,
            (v) => v.name.capitalizeFirst!,
            (v) => s.copyWith(defaultKind: v),
          ),
          if (s.defaultKind == MediaKind.video)
            select(
              'Video quality',
              s.defaultMaxHeight ?? 0,
              {
                0,
                2160,
                1440,
                1080,
                720,
                480,
                360,
                s.defaultMaxHeight ?? 0,
              }.toList(),
              (v) => v == 0 ? 'Best' : '${v}p',
              (v) => s.copyWith(defaultMaxHeight: v == 0 ? null : v),
            )
          else
            select(
              'Audio format',
              s.defaultAudioFormat,
              AudioFormat.values,
              (v) => v.name.toUpperCase(),
              (v) => s.copyWith(defaultAudioFormat: v),
            ),
          SwitchListTile(
            title: const Text('Quick download'),
            subtitle: const Text(
              'Skip the picker for pasted single links when possible',
            ),
            value: s.quickDownload,
            onChanged: (v) => c.saveSettings(s.copyWith(quickDownload: v)),
          ),
          ListTile(
            title: const Text('Preferred subtitles'),
            subtitle: Text(s.subtitleLang ?? 'None'),
            trailing: const Icon(Icons.chevron_right),
            onTap: () async {
              var lang = s.subtitleLang ?? '';
              final result = await showDialog<String>(
                context: context,
                builder: (ctx) => AlertDialog(
                  title: const Text('Subtitle language'),
                  content: TextFormField(
                    initialValue: lang,
                    autofocus: true,
                    decoration: const InputDecoration(
                      hintText: 'en, bn or another language code',
                    ),
                    onChanged: (v) => lang = v.trim(),
                  ),
                  actions: [
                    TextButton(
                      onPressed: () => Navigator.pop(ctx, ''),
                      child: const Text('None'),
                    ),
                    FilledButton(
                      onPressed: () => Navigator.pop(ctx, lang),
                      child: const Text('Save'),
                    ),
                  ],
                ),
              );
              if (result != null) {
                await c.saveSettings(
                  s.copyWith(subtitleLang: result.isEmpty ? null : result),
                );
              }
            },
          ),
          const QueueSettings(),
        ]),
        Section('Privacy', [
          SwitchListTile(
            title: const Text('Detect copied links'),
            subtitle: const Text('Read the clipboard when Straw opens'),
            value: s.clipboardDetection,
            onChanged: (v) => c.saveSettings(s.copyWith(clipboardDetection: v)),
          ),
          SwitchListTile(
            title: const Text('Show private tabs in screenshots'),
            subtitle: const Text(
              'Also in screen recording and mirroring. Other apps that capture the screen can see them too.',
            ),
            value: s.showPrivateTabs,
            onChanged: (v) => c.saveSettings(s.copyWith(showPrivateTabs: v)),
          ),
        ]),
        Section('Updates', [
          UpdatePanel(c.updates, settings: true),
          SwitchListTile(
            title: const Text('Check for app updates'),
            subtitle: const Text('Once a day on GitHub'),
            value: s.appUpdateAutoCheck,
            onChanged: (v) => c.saveSettings(s.copyWith(appUpdateAutoCheck: v)),
          ),
          const EnginePanel(),
          SwitchListTile(
            title: const Text('Check for engine updates'),
            subtitle: const Text('On unmetered networks'),
            value: s.engineAutoCheck,
            onChanged: (v) => c.saveSettings(s.copyWith(engineAutoCheck: v)),
          ),
        ]),
      ],
    );
  });
}

Future<void> copyLog(DownloadController c, [TaskSnapshot? task]) => c.guard(
  () async {
    await Clipboard.setData(ClipboardData(text: await c.errorLog(task: task)));
    await c.api.showToast('Error log copied');
  },
);

Future<void> reportIssue(
  DownloadController c, [
  TaskSnapshot? task,
]) => c.guard(() async {
  final device = await c.api.deviceInfo();
  final code = task?.errorCode ?? c.lastFailure?.code ?? '';
  final history = await Diagnostics.read();
  final category = Diagnostics.classify(
    task?.rawError ?? c.lastFailure?.message ?? '',
  );
  final report = [
    'Straw ${device.appVersion} (${device.versionCode})',
    'Engine ${c.engine.value?.version ?? 'unknown'}',
    'Android API ${device.sdkInt} · ${device.manufacturer} ${device.model}',
    device.abis.join(', '),
    if (code.isNotEmpty) 'Error $code $category',
    if (task != null) 'Received ${task.downloadedBytes} bytes',
    '',
    if (history.isNotEmpty) 'Recent errors (UTC)' else 'No recent errors',
    history,
  ].join('\n');
  final context = Get.key.currentState?.overlay?.context;
  if (context == null || !context.mounted) return;
  final action = await showDialog<String>(
    context: context,
    builder: (dialog) => AlertDialog(
      title: const Text('Review error report'),
      content: SingleChildScrollView(
        child: Column(
          crossAxisAlignment: CrossAxisAlignment.start,
          children: [
            const Text(
              'Up to 20 recent errors are kept on this device. Choose what to do with this report.',
            ),
            const SizedBox(height: 12),
            SelectableText(report, style: const TextStyle(fontSize: 13)),
          ],
        ),
      ),
      actions: [
        if (history.isNotEmpty)
          TextButton(
            onPressed: () => Navigator.pop(dialog, 'clear'),
            child: const Text('Clear history'),
          ),
        TextButton(
          onPressed: () => Navigator.pop(dialog, 'copy'),
          child: const Text('Copy'),
        ),
        TextButton(
          onPressed: () => Navigator.pop(dialog, 'issue'),
          child: const Text('GitHub draft'),
        ),
        FilledButton(
          onPressed: () => Navigator.pop(dialog, 'share'),
          child: const Text('Share'),
        ),
        TextButton(
          onPressed: () => Navigator.pop(dialog),
          child: const Text('Close'),
        ),
      ],
    ),
  );
  switch (action) {
    case 'clear':
      await Diagnostics.clear();
      await c.api.showToast('Error history cleared');
    case 'copy':
      await Clipboard.setData(ClipboardData(text: report));
      await c.api.showToast('Report copied');
    case 'share':
      await Diagnostics.share(report);
    case 'issue':
      final draft = report.length > 1200
          ? '${report.substring(0, 1200)}…'
          : report;
      await launchUrl(
        Uri.https('github.com', '/$repo/issues/new', {
          'title': 'Straw $code',
          'body': 'What happened?\n\nSteps to reproduce\n\n$draft',
        }),
        mode: LaunchMode.externalApplication,
      );
  }
});

class AboutSection extends GetView<DownloadController> {
  const AboutSection({super.key});
  @override
  Widget build(BuildContext context) => Section('About', [
    ListTile(
      title: const Text('Share Straw'),
      subtitle: const Text('Share the Android download page'),
      leading: const Icon(Icons.share_outlined),
      onTap: () => controller.guard(
        () => Diagnostics.channel.invokeMethod<void>(
          'shareApp',
          'Save videos to your gallery with Straw for Android. No ads.\n'
              'https://shajed99.github.io/straw/',
        ),
      ),
    ),
    ListTile(
      title: const Text('About Straw'),
      subtitle: const Text('GPL-3.0-or-later'),
      leading: const Icon(Icons.info_outline),
      onTap: () => showAboutDialog(
        context: context,
        applicationName: 'Straw',
        applicationVersion: controller.updates.installed.value,
        applicationLegalese: 'GPL-3.0-or-later',
        children: [
          Text('Engine yt-dlp ${controller.engine.value?.version}'),
          const Text(
            'Native components\nyoutubedl-android · GPL-3.0\nyt-dlp · Unlicense\nPython · PSF\naria2c · GPL-2.0 or later\nLAME · LGPL-2.0 or later\nOpus · BSD-3-Clause',
          ),
        ],
      ),
    ),
    ListTile(
      title: const Text('Source code'),
      leading: const Icon(Icons.code),
      onTap: () =>
          launchUrl(Uri.parse(website), mode: LaunchMode.externalApplication),
    ),
    ListTile(
      title: const Text('Report a problem'),
      subtitle: const Text('Review, share or clear recent errors'),
      leading: const Icon(Icons.bug_report_outlined),
      onTap: () => reportIssue(controller),
    ),
  ]);
}
