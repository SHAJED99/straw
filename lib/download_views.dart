import 'package:get/get.dart';

import 'core/error_code.dart';
import 'core/choice_key.dart';
import 'preferences.dart';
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
        if (title != null)
          Padding(
            padding: const EdgeInsets.fromLTRB(4, 20, 4, 8),
            child: Semantics(
              header: true,
              child: Text(title!, style: theme.textTheme.titleSmall),
            ),
          ),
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

class ErrorNotice extends GetView<DownloadController> {
  const ErrorNotice({super.key});
  @override
  Widget build(BuildContext context) => Obx(
    () => Card(
      color: Theme.of(context).colorScheme.errorContainer,
      child: ListTile(
        title: Text(controller.error.value),
        subtitle: Wrap(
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
    ),
  );
}

/// Where and how files are saved; part of the Downloads group in Settings.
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
          value: s.wifiOnly,
          onChanged: (v) => c.saveSettings(s.copyWith(wifiOnly: v)),
        ),
        ListTile(
          title: const Text('Parallel downloads'),
          trailing: DropdownButtonHideUnderline(
            child: DropdownButton<int>(
              value: s.parallelDownloads,
              items: [
                for (var i = 1; i <= 5; i++)
                  DropdownMenuItem(value: i, child: Text('$i')),
              ],
              onChanged: (n) {
                if (n != null) c.saveSettings(s.copyWith(parallelDownloads: n));
              },
            ),
          ),
        ),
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
      return Padding(
        padding: const EdgeInsets.all(16),
        child: Column(
          crossAxisAlignment: CrossAxisAlignment.start,
          children: [
            Text(
              'Download engine',
              style: Theme.of(context).textTheme.titleMedium,
            ),
            Text('yt-dlp ${engine?.version ?? '…'}'),
            if (latest != null)
              Text(
                'Version $latest is available. Updating can fix failed downloads.',
              ),
            const SizedBox(height: 10),
            if (c.engineBusy.value)
              const LinearProgressIndicator()
            else
              OutlinedButton.icon(
                onPressed: () => c.updateEngine(install: latest != null),
                icon: const Icon(Icons.refresh),
                label: Text(
                  latest == null ? 'Check for updates' : 'Update engine',
                ),
              ),
          ],
        ),
      );
    });
  }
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
                  'Saved files remain in Downloads, Library and the destination folder.',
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

class TaskCard extends GetView<DownloadController> {
  const TaskCard(this.task, {super.key});
  final TaskSnapshot task;
  @override
  Widget build(BuildContext context) {
    final c = controller;
    final api = c.api;
    final status = task.status;
    final percent = task.percent;
    final rejected = task.rawError?.contains('HTTP Error 403') == true;
    final theme = Theme.of(context);
    final quiet = theme.textTheme.bodyMedium?.copyWith(
      color: theme.colorScheme.onSurfaceVariant,
    );
    VoidCallback run(Future<void> Function(int) command) =>
        () => c.guard(() async {
          await command(task.id);
          await c.refreshTasks();
        });
    return Card(
      child: Padding(
        padding: const EdgeInsets.fromLTRB(16, 8, 8, 12),
        child: Column(
          crossAxisAlignment: CrossAxisAlignment.start,
          children: [
            Row(
              crossAxisAlignment: CrossAxisAlignment.start,
              children: [
                Expanded(
                  child: Padding(
                    padding: const EdgeInsets.only(top: 10),
                    child: Text(
                      task.title,
                      maxLines: 2,
                      overflow: TextOverflow.ellipsis,
                      style: theme.textTheme.titleMedium,
                    ),
                  ),
                ),
                IconButton(
                  icon: const Icon(Icons.close),
                  tooltip: 'Cancel download',
                  onPressed: run(c.api.cancel),
                ),
              ],
            ),
            Text(
              status == TaskStatus.failed
                  ? 'Failed · ${task.errorCode ?? 'E99'}'
                  : status == TaskStatus.waitingForNetwork
                  ? 'Waiting for network'
                  : '${statusLabel(status, task.stage)}${percent == null ? '' : ' · ${percent.round()}%'}${size(task.downloadedBytes)}',
              style: status == TaskStatus.failed
                  ? quiet?.copyWith(color: theme.colorScheme.error)
                  : quiet,
            ),
            if (status == TaskStatus.failed) ...[
              Text(
                rejected
                    ? 'The site refused the download. Update the engine, or retry with fresh links.'
                    : failureReason(task.errorCode),
              ),
              const SizedBox(height: 4),
              Wrap(
                spacing: 4,
                crossAxisAlignment: WrapCrossAlignment.center,
                children: [
                  FilledButton.tonalIcon(
                    onPressed: run(api.retry),
                    icon: const Icon(Icons.refresh),
                    label: const Text('Retry'),
                  ),
                  TextButton(
                    onPressed: () => copyLog(c, task),
                    child: const Text('Copy error log'),
                  ),
                  TextButton(
                    onPressed: () => reportIssue(c, task),
                    child: const Text('Report a problem'),
                  ),
                  if (ErrorCode.fromCode(task.errorCode).suggestsEngineUpdate)
                    Obx(() {
                      if (!rejected && c.engine.value?.latestKnown == null) {
                        return TextButton(
                          onPressed: () => c.tab.value = 2,
                          child: const Text('Engine settings'),
                        );
                      }
                      final updating = c.engineBusy.value;
                      return TextButton(
                        onPressed: updating
                            ? null
                            : () => c.updateEngineAndRetry(task),
                        child: Text(
                          updating ? 'Updating engine…' : 'Update engine',
                        ),
                      );
                    }),
                ],
              ),
            ],
            if (status == TaskStatus.downloading && task.speedBps != null)
              Text(
                '${speedLabel(task.speedBps!)}${task.etaSec == null ? '' : ' · ${timeLeft(task.etaSec!)}'}',
                style: quiet,
              ),
            if (status == TaskStatus.downloading ||
                status == TaskStatus.processing)
              Padding(
                padding: const EdgeInsets.only(top: 10, right: 8),
                child: LinearProgressIndicator(
                  value: percent == null ? null : percent / 100,
                  minHeight: 6,
                  borderRadius: BorderRadius.circular(3),
                ),
              ),
            // A word, so Resume is not mistaken for Play.
            if (status == TaskStatus.paused)
              FilledButton.tonalIcon(
                onPressed: run(api.resume),
                icon: const Icon(Icons.download_rounded),
                label: const Text('Resume'),
              ),
            if (status == TaskStatus.queued || status == TaskStatus.downloading)
              TextButton.icon(
                onPressed: run(api.pause),
                icon: const Icon(Icons.pause),
                label: const Text('Pause'),
              ),
          ],
        ),
      ),
    );
  }
}
