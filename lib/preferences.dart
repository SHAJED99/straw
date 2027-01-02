import 'core/diagnostics.dart';
import 'core/report.dart';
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
              // Still while the note about the official page stands over it.
              return c.settings.value == null
                  ? const CircularProgressIndicator()
                  : const SizedBox.shrink();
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
    ) => ChoiceRow<T>(
      title,
      value: value,
      values: values,
      label: label,
      onChosen: (v) => c.saveSettings(apply(v)),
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
        Section('Browser', [
          SwitchListTile(
            title: const Text('Desktop site'),
            subtitle: const Text(
              'Open pages as on a computer. The browser menu changes one tab.',
            ),
            value: s.desktopSites,
            onChanged: (v) => c.saveSettings(s.copyWith(desktopSites: v)),
          ),
          SwitchListTile(
            title: const Text('Block ads and trackers'),
            subtitle: const Text(
              'Also stops pop-up ads. If a page breaks, the browser menu '
              'allows ads on that site.',
            ),
            value: s.blockAds,
            onChanged: (v) => c.saveSettings(s.copyWith(blockAds: v)),
          ),
        ]),
        Section('Downloads', [
          select(
            'Default format',
            s.defaultKind,
            const [MediaKind.video, MediaKind.audio],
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
          SwitchListTile(
            title: const Text('Quick download'),
            subtitle: const Text(
              'Start pasted links without asking for a format',
            ),
            value: s.quickDownload,
            onChanged: (v) => c.saveSettings(s.copyWith(quickDownload: v)),
          ),
          const QueueSettings(),
        ]),
        const Section('Folders', [FolderSettings()]),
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
              'Also in recordings and mirroring. Other apps can capture them too.',
            ),
            value: s.showPrivateTabs,
            onChanged: (v) => c.saveSettings(s.copyWith(showPrivateTabs: v)),
          ),
        ]),
        Section('Updates', [
          UpdatePanel(c.updates, settings: true),
          SwitchListTile(
            title: const Text('Check for app updates'),
            subtitle: const Text('Automatically, once a day'),
            value: s.appUpdateAutoCheck,
            onChanged: (v) => c.saveSettings(s.copyWith(appUpdateAutoCheck: v)),
          ),
          const EnginePanel(),
          SwitchListTile(
            title: const Text('Check for engine updates'),
            subtitle: const Text('Automatically, every 7 days on Wi-Fi'),
            value: s.engineAutoCheck,
            onChanged: (v) => c.saveSettings(s.copyWith(engineAutoCheck: v)),
          ),
        ]),
      ],
    );
  });
}

/// A setting with a few values: the chosen one stands below the name, and a tap opens the list.
class ChoiceRow<T> extends StatelessWidget {
  const ChoiceRow(
    this.title, {
    super.key,
    required this.value,
    required this.values,
    required this.label,
    required this.onChosen,
  });
  final String title;
  final T value;
  final List<T> values;
  final String Function(T) label;
  final ValueChanged<T> onChosen;

  @override
  Widget build(BuildContext context) => ListTile(
    title: Text(title),
    subtitle: Text(label(value)),
    trailing: const Icon(Icons.chevron_right),
    onTap: () async {
      // In a record, because a value may itself be null.
      final chosen = await showModalBottomSheet<(T,)>(
        context: context,
        showDragHandle: true,
        isScrollControlled: true,
        useSafeArea: true,
        builder: (sheet) => SingleChildScrollView(
          // The sheet reaches below the phone's own buttons.
          padding: EdgeInsets.fromLTRB(
            18,
            0,
            18,
            18 + MediaQuery.viewPaddingOf(sheet).bottom,
          ),
          child: Section(title, [
            for (final v in values)
              ListTile(
                title: Text(label(v)),
                selected: v == value,
                trailing: v == value ? const Icon(Icons.check) : null,
                onTap: () => Navigator.pop(sheet, (v,)),
              ),
          ]),
        ),
      );
      if (chosen != null) onChosen(chosen.$1);
    },
  );
}

/// True when it was shown and closed.
Future<bool> showOfficialNotice(RxString origin) async {
  final context = Get.key.currentState?.overlay?.context;
  if (context == null || !context.mounted) return false;
  await showDialog<void>(
    context: context,
    barrierDismissible: false,
    builder: (dialog) => AlertDialog(
      title: const Text('Get Straw only from the official page'),
      scrollable: true,
      content: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          const Text(
            'Straw is free. Copies from other websites may have been changed.',
          ),
          const SizedBox(height: 12),
          const Text('The official page is\nshajed99.github.io/straw'),
          Obx(
            () => switch (origin.value) {
              'official' => const Padding(
                padding: EdgeInsets.only(top: 12),
                child: Text('You have the official version.'),
              ),
              'other' => Padding(
                padding: const EdgeInsets.only(top: 12),
                child: Text(
                  "This copy isn't the official version.",
                  style: TextStyle(
                    color: Theme.of(dialog).colorScheme.error,
                    fontWeight: FontWeight.w600,
                  ),
                ),
              ),
              _ => const SizedBox.shrink(),
            },
          ),
        ],
      ),
      actions: [
        TextButton(
          onPressed: () {
            Navigator.pop(dialog);
            openOfficialPage();
          },
          child: const Text('Open official page'),
        ),
        FilledButton(
          onPressed: () => Navigator.pop(dialog),
          child: const Text('OK'),
        ),
      ],
    ),
  );
  return true;
}

Future<void> openOfficialPage() async {
  try {
    await launchUrl(
      Uri.parse(officialPage),
      mode: LaunchMode.externalApplication,
    );
  } catch (e, stack) {
    Diagnostics.record('Official page', e, stack);
  }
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
  final context = Get.key.currentState?.overlay?.context;
  if (context == null || !context.mounted) return;
  final answers = await showDialog<(String, String)>(
    context: context,
    builder: (_) => const ReportQuestions(),
  );
  if (answers == null || !context.mounted) return;
  final site = Report.site(answers.$1);
  final told = Report.answers(site, answers.$2);
  final details = [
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
  final report = '$told\n\n$details';
  final action = await showDialog<String>(
    context: context,
    builder: (dialog) => AlertDialog(
      title: const Text('Review error report'),
      content: SingleChildScrollView(
        child: Column(
          crossAxisAlignment: CrossAxisAlignment.start,
          children: [
            const Text(
              'Up to 20 recent errors are kept on this device. Choose what to do with this report. GitHub draft sends it to GitHub, where it becomes public when you post it.',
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
      final draft = details.length > 1200
          ? '${details.substring(0, 1200)}…'
          : details;
      await launchUrl(
        Report.draft(
          repo,
          Report.title(code, site),
          '$told\n\nWhat happened?\n\n\n$draft',
        ),
        mode: LaunchMode.externalApplication,
      );
  }
});

/// Asks what a report needs to be of use. Both answers may stay empty.
class ReportQuestions extends StatefulWidget {
  const ReportQuestions({super.key});
  @override
  State<ReportQuestions> createState() => _ReportQuestionsState();
}

class _ReportQuestionsState extends State<ReportQuestions> {
  final site = TextEditingController(), steps = TextEditingController();

  @override
  void dispose() {
    site.dispose();
    steps.dispose();
    super.dispose();
  }

  @override
  Widget build(BuildContext context) => AlertDialog(
    title: const Text('Report a problem'),
    scrollable: true,
    content: Column(
      mainAxisSize: MainAxisSize.min,
      crossAxisAlignment: CrossAxisAlignment.start,
      children: [
        const Text(
          'These answers help to find the problem. You can read the whole report before you send it.',
        ),
        const SizedBox(height: 16),
        const Text('Which website?'),
        const SizedBox(height: 8),
        TextField(
          controller: site,
          keyboardType: TextInputType.url,
          textInputAction: TextInputAction.next,
          autocorrect: false,
          decoration: const InputDecoration(
            labelText: 'Website',
            hintText: 'example.com',
            helperText: 'Only its name is used, not the full link.',
            helperMaxLines: 3,
            border: OutlineInputBorder(),
          ),
        ),
        const SizedBox(height: 16),
        const Text('What did you tap?'),
        const SizedBox(height: 8),
        TextField(
          controller: steps,
          minLines: 2,
          maxLines: 4,
          maxLength: 300,
          textCapitalization: TextCapitalization.sentences,
          decoration: const InputDecoration(
            labelText: 'Steps',
            helperText: 'Leave out private links and personal details.',
            helperMaxLines: 3,
            border: OutlineInputBorder(),
          ),
        ),
      ],
    ),
    actions: [
      TextButton(
        onPressed: () => Navigator.pop(context),
        child: const Text('Cancel'),
      ),
      FilledButton(
        onPressed: () => Navigator.pop(context, (site.text, steps.text)),
        child: const Text('Next'),
      ),
    ],
  );
}

/// Asks for an idea and shows it whole. It leaves Straw only when the user
/// copies it, shares it or opens the GitHub draft.
Future<void> suggestIdea(DownloadController c) => c.guard(() async {
  final version = (await c.api.deviceInfo()).appVersion;
  final context = Get.key.currentState?.overlay?.context;
  if (context == null || !context.mounted) return;
  final answers = await showDialog<(String, String)>(
    context: context,
    builder: (_) => const IdeaQuestions(),
  );
  if (answers == null || !context.mounted) return;
  final text = Report.idea(answers.$1, answers.$2, version);
  final action = await showDialog<String>(
    context: context,
    builder: (dialog) => AlertDialog(
      title: const Text('Review your idea'),
      scrollable: true,
      content: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          const Text(
            'GitHub draft sends this text to GitHub. It becomes public when you post it there, which needs an account.',
          ),
          const SizedBox(height: 12),
          SelectableText(text, style: const TextStyle(fontSize: 13)),
        ],
      ),
      actions: [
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
    case 'copy':
      await Clipboard.setData(ClipboardData(text: text));
      await c.api.showToast('Idea copied');
    case 'share':
      await Diagnostics.channel.invokeMethod<void>('shareIdea', text);
    case 'issue':
      await launchUrl(
        Report.draft(repo, Report.ideaTitle(answers.$1), text),
        mode: LaunchMode.externalApplication,
      );
  }
});

/// The idea itself is needed, the reason may stay empty.
class IdeaQuestions extends StatefulWidget {
  const IdeaQuestions({super.key});
  @override
  State<IdeaQuestions> createState() => _IdeaQuestionsState();
}

class _IdeaQuestionsState extends State<IdeaQuestions> {
  final idea = TextEditingController(), why = TextEditingController();

  @override
  void dispose() {
    idea.dispose();
    why.dispose();
    super.dispose();
  }

  @override
  Widget build(BuildContext context) => AlertDialog(
    title: const Text('Suggest an idea'),
    scrollable: true,
    content: Column(
      mainAxisSize: MainAxisSize.min,
      crossAxisAlignment: CrossAxisAlignment.start,
      children: [
        const Text('You can read the whole text before you send it.'),
        const SizedBox(height: 16),
        const Text('What would you like Straw to do?'),
        const SizedBox(height: 8),
        TextField(
          controller: idea,
          minLines: 2,
          maxLines: 5,
          maxLength: 400,
          textCapitalization: TextCapitalization.sentences,
          decoration: const InputDecoration(
            labelText: 'Your idea',
            border: OutlineInputBorder(),
          ),
        ),
        const SizedBox(height: 16),
        const Text('How would it help you?'),
        const SizedBox(height: 8),
        TextField(
          controller: why,
          minLines: 2,
          maxLines: 4,
          maxLength: 200,
          textCapitalization: TextCapitalization.sentences,
          decoration: const InputDecoration(
            labelText: 'Reason',
            helperText: 'You can leave this empty.',
            helperMaxLines: 3,
            border: OutlineInputBorder(),
          ),
        ),
      ],
    ),
    actions: [
      TextButton(
        onPressed: () => Navigator.pop(context),
        child: const Text('Cancel'),
      ),
      ValueListenableBuilder(
        valueListenable: idea,
        builder: (context, value, _) => FilledButton(
          onPressed: value.text.trim().isEmpty
              ? null
              : () => Navigator.pop(context, (idea.text, why.text)),
          child: const Text('Next'),
        ),
      ),
    ],
  );
}

/// Whether the Straw project signed this copy (SRS-ABT-04).
class OriginTile extends GetView<DownloadController> {
  const OriginTile({super.key});
  @override
  Widget build(BuildContext context) => Obx(() {
    final colors = Theme.of(context).colorScheme;
    return switch (controller.origin.value) {
      'official' => ListTile(
        title: const Text('Official version'),
        subtitle: const Text('Signed by the Straw project'),
        trailing: Icon(Icons.verified_outlined, color: colors.secondary),
      ),
      'test' => const ListTile(
        title: Text('Test build'),
        subtitle: Text('Not an official version'),
      ),
      'other' => ListTile(
        title: const Text('Not an official version'),
        subtitle: const Text('Get the official app'),
        trailing: Icon(Icons.warning_amber_rounded, color: colors.error),
        onTap: openOfficialPage,
      ),
      _ => const SizedBox.shrink(),
    };
  });
}

class AboutSection extends GetView<DownloadController> {
  const AboutSection({super.key});
  @override
  Widget build(BuildContext context) => Section('About', [
    const OriginTile(),
    ListTile(
      title: const Text('Share Straw'),
      subtitle: const Text('Share the Android download page'),
      onTap: () => controller.guard(
        () => Diagnostics.channel.invokeMethod<void>(
          'shareApp',
          'Save videos to your gallery with Straw for Android. No ads.\n'
              '$officialPage',
        ),
      ),
    ),
    ListTile(
      title: const Text('About Straw'),
      subtitle: const Text('GPL-3.0-or-later'),
      onTap: () => showAboutDialog(
        context: context,
        applicationName: 'Straw',
        applicationVersion: controller.updates.installed.value,
        applicationLegalese: 'GPL-3.0-or-later',
        children: [
          Text('Engine yt-dlp ${controller.engine.value?.version}'),
          const Text(
            'Native components\nyoutubedl-android · GPL-3.0\nyt-dlp · Unlicense\nPython · PSF\naria2c · GPL-2.0 or later\nLAME · LGPL-2.0 or later\nOpus · BSD-3-Clause\n\nAd and tracker list: EasyList and EasyPrivacy by the EasyList authors (https://easylist.to/) · GPL-3.0-or-later',
          ),
        ],
      ),
    ),
    ListTile(
      title: const Text('Source code'),
      onTap: () =>
          launchUrl(Uri.parse(website), mode: LaunchMode.externalApplication),
    ),
    ListTile(
      title: const Text('Report a problem'),
      subtitle: const Text("Something doesn't work"),
      onTap: () => reportIssue(controller),
    ),
    ListTile(
      title: const Text('Suggest an idea'),
      subtitle: const Text('Tell us what would make Straw better'),
      onTap: () => suggestIdea(controller),
    ),
  ]);
}
