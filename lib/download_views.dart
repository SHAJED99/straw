import 'package:get/get.dart';

import 'core/error_code.dart';
import 'core/choice_key.dart';
import 'preferences.dart';
import 'app_updates.dart' show confirm;
import 'package:material_ui/material_ui.dart';
import 'data/native/straw_api.g.dart';
import 'download_controller.dart';
import 'core/format_labels.dart';

export 'core/format_labels.dart';

class EmptyState extends StatelessWidget {
  const EmptyState(
    this.icon,
    this.title,
    this.detail, {
    super.key,
    this.action,
  });
  final IconData icon;
  final String title, detail;

  /// The next step, when there is one.
  final (String, VoidCallback)? action;
  @override
  Widget build(BuildContext context) {
    final theme = Theme.of(context);
    return Padding(
      padding: const EdgeInsets.symmetric(vertical: 40, horizontal: 18),
      child: Column(
        children: [
          Icon(icon, color: theme.colorScheme.onSurfaceVariant, size: 46),
          const SizedBox(height: 14),
          Text(
            title,
            textAlign: TextAlign.center,
            style: theme.textTheme.titleMedium,
          ),
          const SizedBox(height: 5),
          Text(
            detail,
            textAlign: TextAlign.center,
            style: theme.textTheme.bodyMedium?.copyWith(
              color: theme.colorScheme.onSurfaceVariant,
            ),
          ),
          if (action case (final label, final run)?) ...[
            const SizedBox(height: 16),
            OutlinedButton(onPressed: run, child: Text(label)),
          ],
        ],
      ),
    );
  }
}

class SectionTitle extends StatelessWidget {
  const SectionTitle(this.text, {super.key, this.end});
  final String text;

  /// Something to do with the whole section. Large words push it to the next line.
  final Widget? end;
  @override
  Widget build(BuildContext context) => Padding(
    padding: EdgeInsets.fromLTRB(4, end == null ? 20 : 12, 0, 8),
    child: Wrap(
      alignment: WrapAlignment.spaceBetween,
      crossAxisAlignment: WrapCrossAlignment.center,
      children: [
        Semantics(
          header: true,
          child: Text(text, style: Theme.of(context).textTheme.titleSmall),
        ),
        ?end,
      ],
    ),
  );
}

/// Rows that belong together: a heading and one flat surface.
class Section extends StatelessWidget {
  const Section(this.title, this.children, {super.key});
  final String? title;
  final List<Widget> children;
  @override
  Widget build(BuildContext context) {
    final theme = Theme.of(context);
    return Column(
      crossAxisAlignment: CrossAxisAlignment.stretch,
      children: [
        if (title != null) SectionTitle(title!),
        Material(
          color: theme.colorScheme.surfaceContainer,
          borderRadius: BorderRadius.circular(20),
          clipBehavior: Clip.antiAlias,
          child: Column(
            crossAxisAlignment: CrossAxisAlignment.stretch,
            children: children,
          ),
        ),
      ],
    );
  }
}

/// The rows of a long section, made only when they come into sight. They keep their state
/// when others appear or go, because each belongs to an id.
class SectionRows extends StatelessWidget {
  const SectionRows({
    super.key,
    required this.ids,
    required this.row,
    this.end,
  });
  final List<int> ids;
  final IndexedWidgetBuilder row;

  /// A last row that belongs to no id.
  final Widget? end;

  @override
  Widget build(BuildContext context) {
    const round = Radius.circular(20);
    final places = {for (final (i, id) in ids.indexed) id: i};
    final count = ids.length + (end == null ? 0 : 1);
    return SliverList(
      delegate: SliverChildBuilderDelegate(
        childCount: count,
        findChildIndexCallback: (key) =>
            key is ValueKey<int> ? places[key.value] : null,
        (context, i) => Material(
          key: i < ids.length ? ValueKey(ids[i]) : const ValueKey('end'),
          color: Theme.of(context).colorScheme.surfaceContainer,
          borderRadius: BorderRadius.vertical(
            top: i == 0 ? round : Radius.zero,
            bottom: i == count - 1 ? round : Radius.zero,
          ),
          clipBehavior: Clip.antiAlias,
          child: i < ids.length ? row(context, i) : end,
        ),
      ),
    );
  }
}

class ErrorNotice extends GetView<DownloadController> {
  const ErrorNotice({super.key});
  @override
  Widget build(BuildContext context) => Obx(() {
    if (controller.error.isEmpty) return const SizedBox.shrink();
    return Card(
      color: Theme.of(context).colorScheme.errorContainer,
      child: ListTile(
        title: Text(controller.error.value),
        // A private failure offers no log.
        subtitle: controller.privateFailure
            ? null
            : Wrap(
                children: [
                  for (final (label, run) in [
                    ('Copy error log', copyLog),
                    ('Report a problem', reportIssue),
                  ])
                    TextButton(
                      style: TextButton.styleFrom(
                        foregroundColor: Theme.of(
                          context,
                        ).colorScheme.onErrorContainer,
                      ),
                      onPressed: () => run(controller),
                      child: Text(label),
                    ),
                ],
              ),
        trailing: IconButton(
          tooltip: 'Dismiss',
          icon: const Icon(Icons.close),
          onPressed: () => controller.error.value = '',
        ),
      ),
    );
  });
}

class InfoNotice extends GetView<DownloadController> {
  const InfoNotice({super.key});
  @override
  Widget build(BuildContext context) => Obx(
    () => controller.notice.isEmpty
        ? const SizedBox.shrink()
        : Card(
            child: ListTile(
              leading: const Icon(Icons.info_outline),
              title: Text(controller.notice.value),
              trailing: IconButton(
                tooltip: 'Dismiss',
                icon: const Icon(Icons.close),
                onPressed: () => controller.notice.value = '',
              ),
            ),
          ),
  );
}

/// When downloads run; part of the Downloads group in Settings.
class QueueSettings extends GetView<DownloadController> {
  const QueueSettings({super.key});
  @override
  Widget build(BuildContext context) => Obx(() {
    final c = controller;
    final s = c.settings.value;
    if (s == null) return const SizedBox.shrink();
    return Column(
      children: [
        SwitchListTile(
          title: const Text('Wi-Fi only'),
          subtitle: const Text('Wait for Wi-Fi before downloading'),
          value: s.wifiOnly,
          onChanged: (v) => c.saveSettings(s.copyWith(wifiOnly: v)),
        ),
        ChoiceRow<int>(
          'Parallel downloads',
          value: s.parallelDownloads,
          values: const [1, 2, 3, 4, 5],
          label: (n) => n == 1 ? 'One at a time' : '$n at the same time',
          onChosen: (n) => c.saveSettings(s.copyWith(parallelDownloads: n)),
        ),
      ],
    );
  });
}

/// Where files are saved.
class FolderSettings extends GetView<DownloadController> {
  const FolderSettings({super.key});
  @override
  Widget build(BuildContext context) => Obx(() {
    final c = controller;
    final s = c.settings.value;
    if (s == null) return const SizedBox.shrink();
    return Column(
      children: [
        for (final video in [true, false])
          ListTile(
            title: Text(video ? 'Video folder' : 'Audio folder'),
            subtitle: Text(
              video
                  ? s.videoFolder?.displayName ?? 'Movies/Straw'
                  : s.audioFolder?.displayName ?? 'Music/Straw',
            ),
            trailing: (video ? s.videoFolder : s.audioFolder) == null
                ? const Icon(Icons.chevron_right)
                : IconButton(
                    tooltip: 'Reset folder',
                    onPressed: () => c.chooseFolder(video, reset: true),
                    icon: const Icon(Icons.restore),
                  ),
            onTap: () => c.chooseFolder(video),
          ),
      ],
    );
  });
}

class EnginePanel extends GetView<DownloadController> {
  const EnginePanel({super.key});
  @override
  Widget build(BuildContext context) {
    final c = controller;
    return Obx(() {
      final engine = c.engine.value;
      final latest = engine?.latestKnown;
      return VersionRow(
        'Download engine',
        version: 'yt-dlp ${engine?.version ?? '…'}',
        busy: c.engineBusy.value,
        news: latest == null
            ? null
            : 'Version $latest is available. Updating can fix failed downloads.',
        onCheck: () => c.updateEngine(install: false),
        actions: [
          if (latest != null)
            FilledButton(
              onPressed: () => c.updateEngine(install: true),
              child: const Text('Update engine'),
            ),
        ],
      );
    });
  }
}

/// A part of Straw that can be updated. A tap looks for a newer version; a found one has its own button.
class VersionRow extends StatelessWidget {
  const VersionRow(
    this.name, {
    super.key,
    required this.version,
    required this.busy,
    this.onCheck,
    this.news,
    this.more,
    this.actions = const [],
  });
  final String name, version;
  final bool busy;

  /// Null where nobody looks for updates by hand.
  final VoidCallback? onCheck;

  /// What the last check found.
  final String? news;
  final Widget? more;
  final List<Widget> actions;

  @override
  Widget build(BuildContext context) => Column(
    crossAxisAlignment: CrossAxisAlignment.stretch,
    children: [
      ListTile(
        title: Text(name),
        subtitle: Column(
          crossAxisAlignment: CrossAxisAlignment.start,
          children: [
            Text(version),
            if (news != null) Text(news!),
            if (!busy && onCheck != null)
              Text(
                'Check for updates',
                style: TextStyle(
                  color: Theme.of(context).colorScheme.secondary,
                  fontWeight: FontWeight.w600,
                ),
              ),
          ],
        ),
        onTap: busy ? null : onCheck,
      ),
      ?more,
      if (busy)
        const Padding(
          padding: EdgeInsets.fromLTRB(16, 0, 16, 16),
          child: LinearProgressIndicator(),
        )
      else if (actions.isNotEmpty)
        Padding(
          padding: const EdgeInsets.fromLTRB(16, 0, 16, 12),
          child: Wrap(spacing: 8, children: actions),
        ),
    ],
  );
}

class _SaveDialog extends StatefulWidget {
  const _SaveDialog(this.controller, this.media, this.choice, this.label);
  final DownloadController controller;
  final MediaInfo media;
  final FormatChoice choice;
  final String label;
  @override
  State<_SaveDialog> createState() => _SaveDialogState();
}

class _SaveDialogState extends State<_SaveDialog> {
  late final name = TextEditingController(
    text: widget.media.title
        .replaceAll(RegExp(r'[\x00-\x1f\\/:*?"<>|]'), '')
        .trim(),
  );
  FolderPick? folder;
  String? problem;
  bool picking = false;
  @override
  void dispose() {
    name.dispose();
    super.dispose();
  }

  @override
  Widget build(BuildContext context) {
    final video = widget.choice.kind == MediaKind.video;
    final settings = widget.controller.settings.value!;
    final destination =
        folder?.displayName ??
        (video
            ? settings.videoFolder?.displayName ?? 'Movies/Straw'
            : settings.audioFolder?.displayName ?? 'Music/Straw');
    return AlertDialog(
      title: Text(video ? 'Download video' : 'Download audio'),
      scrollable: true,
      content: Column(
        mainAxisSize: MainAxisSize.min,
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          Text(widget.label),
          const SizedBox(height: 18),
          TextField(
            controller: name,
            decoration: InputDecoration(
              labelText: 'File name',
              errorText: problem,
              border: const OutlineInputBorder(),
            ),
          ),
          ListTile(
            contentPadding: EdgeInsets.zero,
            leading: const Icon(Icons.folder_outlined),
            title: const Text('Save to'),
            subtitle: Text(destination),
            trailing: const Icon(Icons.edit_outlined),
            onTap: picking
                ? null
                : () async {
                    setState(() => picking = true);
                    try {
                      final result = await widget.controller.api.pickFolder();
                      if (mounted && result != null) {
                        setState(() => folder = result);
                      }
                    } catch (_) {
                      if (mounted) {
                        setState(
                          () => problem = 'Could not open the folder picker.',
                        );
                      }
                    } finally {
                      if (mounted) setState(() => picking = false);
                    }
                  },
          ),
          if (folder != null)
            TextButton(
              onPressed: () => setState(() => folder = null),
              child: const Text('Use default folder'),
            ),
        ],
      ),
      actions: [
        TextButton(
          onPressed: () => Navigator.pop(context),
          child: const Text('Cancel'),
        ),
        FilledButton(
          onPressed: picking
              ? null
              : () {
                  final text = name.text.trim();
                  if (text.isEmpty ||
                      RegExp(r'^\.+$|[\x00-\x1f\\/:*?"<>|]').hasMatch(text)) {
                    setState(() => problem = 'Enter a valid file name.');
                    return;
                  }
                  Navigator.pop(context, (text, folder?.treeUri));
                },
          child: const Text('Download'),
        ),
      ],
    );
  }
}

class FormatPicker extends GetView<DownloadController> {
  const FormatPicker(this.media, {super.key});
  final MediaInfo media;
  @override
  Widget build(BuildContext context) {
    final c = controller;
    return Obx(() {
      final busy = c.busy.value;
      Widget heading(String text) => Padding(
        padding: const EdgeInsets.fromLTRB(16, 12, 16, 0),
        child: Text(text, style: Theme.of(context).textTheme.titleSmall),
      );
      Widget option(String label, FormatChoice choice) => ListTile(
        leading: Icon(
          choice.kind == MediaKind.video
              ? Icons.movie_outlined
              : Icons.headphones,
        ),
        title: Text(label),
        trailing: const Icon(Icons.file_download_outlined),
        enabled: !busy,
        onTap: () async {
          if (!c.fromBrowser) return c.enqueue(choice);
          final save = await showDialog<(String, String?)>(
            context: context,
            builder: (_) => _SaveDialog(c, media, choice, label),
          );
          if (save != null && c.info.value == media && !c.busy.value) {
            await c.enqueue(
              choice,
              outputName: save.$1,
              outputTreeUri: save.$2,
            );
          }
        },
      );
      return Card(
        child: Column(
          crossAxisAlignment: CrossAxisAlignment.stretch,
          children: [
            // A picture request would leave the private tab.
            if (!c.fromPrivate &&
                media.kind == InfoKind.single &&
                media.thumbnailUrl?.startsWith('https://') == true)
              ClipRRect(
                borderRadius: const BorderRadius.vertical(
                  top: Radius.circular(12),
                ),
                child: Image.network(
                  media.thumbnailUrl!,
                  height: 150,
                  fit: BoxFit.cover,
                  errorBuilder: (_, _, _) => const SizedBox.shrink(),
                ),
              ),
            ListTile(
              title: Text(
                media.title,
                maxLines: 3,
                overflow: TextOverflow.ellipsis,
              ),
              subtitle: Text(
                [
                  media.kind == InfoKind.multi && c.fromBrowser
                      ? 'Choose a video'
                      : media.kind == InfoKind.multi
                      ? 'Select videos and choose a quality'
                      : media.uploader ?? 'Choose a format to download',
                  if (media.durationSec case final int seconds)
                    '${seconds ~/ 60}:${(seconds % 60).toString().padLeft(2, '0')}',
                ].join(' · '),
              ),
              trailing: IconButton(
                tooltip: 'Back to link',
                onPressed: busy ? null : () => c.info.value = null,
                icon: const Icon(Icons.close),
              ),
            ),
            if (c.fromPrivate)
              const Padding(
                padding: EdgeInsets.fromLTRB(16, 0, 16, 12),
                child: Text(
                  'Saved files remain in Downloads and the destination folder.',
                ),
              ),
            const Divider(),
            if (media.kind == InfoKind.multi && c.fromBrowser) ...[
              const _PageVideos(),
            ] else if (media.kind == InfoKind.multi) ...[
              const _PlaylistPicker(),
            ] else ...[
              if (media.subtitles.isNotEmpty)
                ExpansionTile(
                  // Without its own key it reads the page's scroll position as its state and fails.
                  key: const PageStorageKey('subtitles'),
                  title: const Text('Subtitles'),
                  children: [
                    for (final s in media.subtitles)
                      CheckboxListTile(
                        title: Text('${s.name}${s.isAuto ? ' (auto)' : ''}'),
                        value: c.subtitles.contains(s.lang),
                        onChanged: (v) {
                          if (v == true) {
                            c.subtitles.add(s.lang);
                          } else {
                            c.subtitles.remove(s.lang);
                          }
                        },
                      ),
                  ],
                ),
              if (media.videoUnavailable ?? false)
                const Padding(
                  padding: EdgeInsets.fromLTRB(16, 8, 16, 0),
                  child: Text(onlySoundNotice),
                ),
              if (media.videoOptions.isNotEmpty) heading('Video'),
              for (final v in media.videoOptions)
                option(
                  videoLabel(v),
                  FormatChoice(
                    kind: MediaKind.video,
                    maxHeight: v.height > 0 ? v.height : null,
                  ),
                ),
              if (media.audioOptions.isNotEmpty) heading('Audio only'),
              for (final a in media.audioOptions)
                option(
                  '${a.format.name.toUpperCase()}${size(a.estimatedBytes)}',
                  FormatChoice(kind: MediaKind.audio, audioFormat: a.format),
                ),
            ],
          ],
        ),
      );
    });
  }
}

/// The videos of a page opened in the browser: one at a time, each with its own check.
class _PageVideos extends GetView<DownloadController> {
  const _PageVideos();

  @override
  Widget build(BuildContext context) => Obx(() {
    final c = controller;
    final busy = c.busy.value;
    final entries = c.entries.toList();
    final more = c.more.value;
    return ConstrainedBox(
      constraints: BoxConstraints(
        maxHeight: MediaQuery.sizeOf(context).height * .4,
      ),
      child: ListView.builder(
        primary: false,
        shrinkWrap: true,
        padding: EdgeInsets.zero,
        itemCount: entries.length + (more ? 1 : 0),
        itemBuilder: (context, index) {
          if (index == entries.length) {
            return TextButton(
              onPressed: busy ? null : c.loadMore,
              child: const Text('Load more'),
            );
          }
          final entry = entries[index];
          final usable =
              entry.unavailableCode == null &&
              DownloadController.browserPage(entry.url) != null;
          return ListTile(
            leading: const Icon(Icons.movie_outlined),
            title: Text(
              entry.title ?? entry.url,
              maxLines: 2,
              overflow: TextOverflow.ellipsis,
            ),
            subtitle: usable ? null : const Text('Unavailable'),
            trailing: const Icon(Icons.chevron_right),
            enabled: usable && !busy,
            onTap: () => c.openEntry(entry),
          );
        },
      ),
    );
  });
}

class _PlaylistPicker extends GetView<DownloadController> {
  const _PlaylistPicker();

  @override
  Widget build(BuildContext context) => Obx(() {
    final c = controller;
    final busy = c.busy.value;
    final selected = c.selected.length;
    final choice = c.playlistChoice.value;
    final choices = <String, FormatChoice>{
      'Best available': FormatChoice(kind: MediaKind.video),
      for (final h in {
        2160,
        1440,
        1080,
        720,
        480,
        360,
        240,
        144,
        ?choice.maxHeight,
      })
        '${h}p': FormatChoice(kind: MediaKind.video, maxHeight: h),
      for (final audio in AudioFormat.values)
        'Audio · ${audio.name.toUpperCase()}': FormatChoice(
          kind: MediaKind.audio,
          audioFormat: audio,
        ),
    };
    final entries = c.entries.toList();
    final more = c.more.value;
    final available = entries
        .where((e) => e.unavailableCode == null)
        .map((e) => e.index)
        .toSet();
    final all = available.isNotEmpty && c.selected.containsAll(available);
    return Column(
      crossAxisAlignment: CrossAxisAlignment.stretch,
      children: [
        Padding(
          padding: const EdgeInsets.fromLTRB(16, 12, 16, 4),
          child: DropdownButtonFormField<String>(
            key: ValueKey(choice.key),
            initialValue: choice.key,
            isExpanded: true,
            decoration: const InputDecoration(
              labelText: 'Download quality',
              border: OutlineInputBorder(),
            ),
            items: [
              for (final item in choices.entries)
                DropdownMenuItem(value: item.value.key, child: Text(item.key)),
            ],
            onChanged: busy
                ? null
                : (key) {
                    if (key == null) return;
                    c.playlistChoice.value = choices.values.firstWhere(
                      (v) => v.key == key,
                    );
                  },
          ),
        ),
        if (choice.maxHeight != null)
          const Padding(
            padding: EdgeInsets.symmetric(horizontal: 16),
            child: Text('Quality may vary by video.'),
          ),
        Padding(
          padding: const EdgeInsets.symmetric(horizontal: 12, vertical: 6),
          child: Wrap(
            alignment: WrapAlignment.spaceBetween,
            crossAxisAlignment: WrapCrossAlignment.center,
            children: [
              TextButton(
                onPressed: busy || available.isEmpty
                    ? null
                    : () {
                        if (all) {
                          c.selected.clear();
                        } else {
                          c.selected.addAll(available);
                        }
                      },
                child: Text(
                  all
                      ? 'Clear selection'
                      : more
                      ? 'Select loaded'
                      : 'Select all',
                ),
              ),
              FilledButton.icon(
                onPressed: busy || selected == 0
                    ? null
                    : () => c.enqueue(choice),
                icon: const Icon(Icons.download_rounded),
                label: Text('Download ($selected)'),
              ),
            ],
          ),
        ),
        const Divider(height: 1),
        ConstrainedBox(
          constraints: BoxConstraints(
            maxHeight: MediaQuery.sizeOf(context).height * .32,
          ),
          child: ListView.builder(
            primary: false,
            shrinkWrap: true,
            padding: EdgeInsets.zero,
            itemCount: entries.length + (more ? 1 : 0),
            itemBuilder: (context, index) {
              if (index == entries.length) {
                return TextButton(
                  onPressed: busy ? null : c.loadMore,
                  child: const Text('Load more'),
                );
              }
              final entry = entries[index];
              return Obx(
                () => CheckboxListTile(
                  title: Text(
                    entry.title ?? entry.url,
                    maxLines: 2,
                    overflow: TextOverflow.ellipsis,
                  ),
                  subtitle: entry.unavailableCode == null
                      ? null
                      : const Text('Unavailable'),
                  value: c.selected.contains(entry.index),
                  onChanged: entry.unavailableCode != null || busy
                      ? null
                      : (v) {
                          if (v == true) {
                            c.selected.add(entry.index);
                          } else {
                            c.selected.remove(entry.index);
                          }
                        },
                ),
              );
            },
          ),
        ),
      ],
    );
  });
}

/// Everything that is not finished yet: running, waiting, paused and failed.
class QueueView extends GetView<DownloadController> {
  const QueueView({super.key});

  Future<void> clear(BuildContext context, List<TaskSnapshot> failed) async {
    if (await confirm(
      context,
      failed.length == 1
          ? 'Clear 1 failed download?'
          : 'Clear all ${failed.length} failed downloads?',
      'What they had already received is deleted, so Retry is no longer possible.',
      'Clear',
    )) {
      await controller.clearFailed(failed);
    }
  }

  @override
  Widget build(BuildContext context) => Obx(() {
    final c = controller;
    final running = c.tasks.where((t) => t.status != TaskStatus.failed);
    // The newest failure first: it is the one the user just heard about.
    final failed = c.tasks.where((t) => t.status == TaskStatus.failed).toList()
      ..sort(
        (a, b) => (b.updatedAtMs ?? b.createdAtMs).compareTo(
          a.updatedAtMs ?? a.createdAtMs,
        ),
      );
    final folded = failed.length > 3 && !c.allFailures.value;
    final shown = [...running, ...folded ? failed.take(3) : failed];
    return SliverMainAxisGroup(
      slivers: [
        SliverToBoxAdapter(
          child: SectionTitle(
            'In progress',
            end: failed.isEmpty
                ? null
                : TextButton(
                    onPressed: () => clear(context, failed),
                    child: const Text('Clear failed'),
                  ),
          ),
        ),
        SectionRows(
          ids: [for (final task in shown) task.id],
          row: (_, i) => TaskRow(shown[i]),
          end: folded
              ? TextButton(
                  onPressed: () => c.allFailures.value = true,
                  child: Text('Show all (${failed.length})'),
                )
              : null,
        ),
      ],
    );
  });
}

String taskFailure(TaskSnapshot task) => task.isFile
    ? fileFailureReason(task.errorCode)
    : task.refused
    ? 'The site refused the download. Update the engine, or retry with fresh links.'
    : failureReason(task.errorCode);

extension on TaskSnapshot {
  bool get isFile => choice.kind == MediaKind.file;
  bool get refused => rawError?.contains('HTTP Error 403') == true;
}

class TaskRow extends GetView<DownloadController> {
  const TaskRow(this.task, {super.key});
  final TaskSnapshot task;

  @override
  Widget build(BuildContext context) {
    final c = controller;
    final status = task.status;
    final failed = status == TaskStatus.failed;
    final percent = task.percent;
    final speed = status == TaskStatus.downloading ? task.speedBps : null;
    final theme = Theme.of(context);
    // Beside large words the buttons leave no room for the title.
    final large = MediaQuery.textScalerOf(context).scale(14) > 18;
    VoidCallback run(Future<void> Function(int) command) =>
        () => c.guard(() async {
          await command(task.id);
          await c.refreshTasks();
        });
    final state = [
      status == TaskStatus.waitingForNetwork
          ? 'Waiting for network'
          : statusLabel(status, task.stage),
      if (percent != null) '${percent.round()}%',
      if (speed != null) speedLabel(speed),
      if (speed != null && task.etaSec != null) timeLeft(task.etaSec!),
    ].join(' · ');
    final words = InkWell(
      onTap: failed ? () => showFailure(context, c, task) : null,
      child: Padding(
        padding: EdgeInsets.fromLTRB(16, 12, large ? 16 : 4, large ? 4 : 12),
        child: Column(
          crossAxisAlignment: CrossAxisAlignment.stretch,
          children: [
            Text(
              task.title,
              maxLines: large ? 2 : 1,
              overflow: TextOverflow.ellipsis,
              style: theme.textTheme.bodyLarge,
            ),
            if (status == TaskStatus.downloading ||
                status == TaskStatus.processing)
              Padding(
                padding: const EdgeInsets.symmetric(vertical: 6),
                child: LinearProgressIndicator(
                  value: percent == null ? null : percent / 100,
                  minHeight: 4,
                  borderRadius: BorderRadius.circular(2),
                ),
              ),
            Text(
              failed
                  ? taskFailure(task)
                  : speed == null
                  ? '$state${size(task.downloadedBytes)}'
                  : state,
              maxLines: failed && !large ? 1 : 3,
              overflow: TextOverflow.ellipsis,
              style: theme.textTheme.bodyMedium?.copyWith(
                color: failed
                    ? theme.colorScheme.error
                    : theme.colorScheme.onSurfaceVariant,
              ),
            ),
          ],
        ),
      ),
    );
    final actions = [
      if (failed)
        TextButton(onPressed: run(c.api.retry), child: const Text('Retry'))
      // A word, so Resume is not mistaken for Play.
      else if (status == TaskStatus.paused)
        TextButton(onPressed: run(c.api.resume), child: const Text('Resume'))
      else if (status == TaskStatus.queued || status == TaskStatus.downloading)
        IconButton(
          tooltip: 'Pause',
          onPressed: run(c.api.pause),
          icon: const Icon(Icons.pause),
        ),
      IconButton(
        tooltip: failed ? 'Remove' : 'Cancel download',
        onPressed: !failed
            ? run(c.api.cancel)
            : () async {
                if (await confirm(
                  context,
                  'Remove failed download?',
                  '${task.title}\n\nWhat it had already received is deleted.',
                  'Remove',
                )) {
                  await c.clearFailed([task]);
                }
              },
        icon: const Icon(Icons.close),
      ),
      const SizedBox(width: 4),
    ];
    return large
        ? Column(
            crossAxisAlignment: CrossAxisAlignment.stretch,
            children: [
              words,
              Row(mainAxisAlignment: MainAxisAlignment.end, children: actions),
            ],
          )
        : Row(
            children: [
              Expanded(child: words),
              ...actions,
            ],
          );
  }
}

/// Why a download failed and everything that can be done about it.
Future<void> showFailure(
  BuildContext context,
  DownloadController c,
  TaskSnapshot task,
) => showDialog<void>(
  context: context,
  builder: (ctx) {
    void leave(Future<void> Function() then) {
      Navigator.pop(ctx);
      then();
    }

    return AlertDialog(
      scrollable: true,
      title: Text(task.title, maxLines: 3, overflow: TextOverflow.ellipsis),
      content: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          Text(taskFailure(task)),
          const SizedBox(height: 8),
          Text(
            'Failed · ${task.errorCode ?? 'E99'}${size(task.downloadedBytes)}',
            style: Theme.of(ctx).textTheme.bodyMedium?.copyWith(
              color: Theme.of(ctx).colorScheme.onSurfaceVariant,
            ),
          ),
          const SizedBox(height: 12),
          TextButton(
            onPressed: () => copyLog(c, task),
            child: const Text('Copy error log'),
          ),
          TextButton(
            onPressed: () => leave(() => reportIssue(c, task)),
            child: const Text('Report a problem'),
          ),
          if (!task.isFile &&
              ErrorCode.fromCode(task.errorCode).suggestsEngineUpdate)
            Obx(() {
              if (!task.refused && c.engine.value?.latestKnown == null) {
                return TextButton(
                  onPressed: () => leave(() async {
                    // Back would only end the selection, which Settings does not show.
                    c.chosen.clear();
                    c.inSettings.value = true;
                  }),
                  child: const Text('Engine settings'),
                );
              }
              final updating = c.engineBusy.value;
              return TextButton(
                onPressed: updating
                    ? null
                    : () async {
                        if (await c.updateEngineAndRetry(task) && ctx.mounted) {
                          Navigator.pop(ctx);
                        }
                      },
                child: Text(updating ? 'Updating engine…' : 'Update engine'),
              );
            }),
        ],
      ),
      actions: [
        TextButton(
          onPressed: () => Navigator.pop(ctx),
          child: const Text('Close'),
        ),
        FilledButton(
          onPressed: () => leave(
            () => c.guard(() async {
              await c.api.retry(task.id);
              await c.refreshTasks();
            }),
          ),
          child: const Text('Retry'),
        ),
      ],
    );
  },
);
