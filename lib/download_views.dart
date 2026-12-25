import 'package:get/get.dart';

import 'core/error_code.dart';
import 'preferences.dart';
import 'package:material_ui/material_ui.dart';
import 'data/native/straw_api.g.dart';
import 'download_controller.dart';

String size(int? bytes) =>
    bytes == null ? '' : ' · ${(bytes / 1048576).toStringAsFixed(1)} MB';

class EmptyState extends StatelessWidget {
  const EmptyState(this.icon, this.title, this.detail, {super.key});
  final IconData icon;
  final String title, detail;
  @override
  Widget build(BuildContext context) => Padding(
    padding: const EdgeInsets.symmetric(vertical: 40, horizontal: 18),
    child: Column(
      children: [
        Icon(icon, color: Theme.of(context).colorScheme.primary, size: 46),
        const SizedBox(height: 14),
        Text(title, style: Theme.of(context).textTheme.titleMedium),
        const SizedBox(height: 5),
        Text(detail, textAlign: TextAlign.center),
      ],
    ),
  );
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
            TextButton(
              onPressed: () => copyLog(controller),
              child: const Text('Copy error log'),
            ),
            TextButton(
              onPressed: () => reportIssue(controller),
              child: const Text('Report a problem'),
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
          trailing: DropdownButton<int>(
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
        for (final video in [true, false])
          ListTile(
            title: Text(video ? 'Video folder' : 'Audio folder'),
            subtitle: Text(
              video
                  ? s.videoFolder?.displayName ?? 'Movies/Straw'
                  : s.audioFolder?.displayName ?? 'Music/Straw',
            ),
            leading: const Icon(Icons.folder_outlined),
            trailing: (video ? s.videoFolder : s.audioFolder) == null
                ? null
                : IconButton(
                    tooltip: 'Reset folder',
                    onPressed: () => c.chooseFolder(video, reset: true),
                    icon: const Icon(Icons.restore),
                  ),
            onTap: () => c.chooseFolder(video),
          ),
        SwitchListTile(
          title: const Text('Check for engine updates'),
          subtitle: const Text('On unmetered networks'),
          value: s.engineAutoCheck,
          onChanged: (v) => c.saveSettings(s.copyWith(engineAutoCheck: v)),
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
      return Card(
        child: Padding(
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
        ),
      );
    });
  }
}

String videoLabel(VideoOption v) => [
  if (v.height > 0) '${v.height}p',
  v.codecLabel,
  '${v.container}${size(v.estimatedBytes)}',
].join(' · ');

class FormatPicker extends GetView<DownloadController> {
  const FormatPicker(this.media, {super.key});
  final MediaInfo media;
  @override
  Widget build(BuildContext context) {
    final c = controller;
    return Obx(() {
      final busy = c.busy.value;
      Widget option(String label, FormatChoice choice) => ListTile(
        leading: Icon(
          choice.kind == MediaKind.video
              ? Icons.movie_outlined
              : Icons.headphones,
        ),
        title: Text(label),
        trailing: const Icon(Icons.file_download_outlined),
        enabled: !busy,
        onTap: () => c.enqueue(choice),
      );
      return Card(
        child: Column(
          crossAxisAlignment: CrossAxisAlignment.stretch,
          children: [
            if (media.thumbnailUrl?.startsWith('https://') == true)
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
                  media.uploader ?? 'Choose a format to download',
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
            const Divider(),
            if (media.kind == InfoKind.multi) ...[
              for (final entry in c.entries)
                CheckboxListTile(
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
              if (c.more.value)
                TextButton(
                  onPressed: busy ? null : c.loadMore,
                  child: const Text('Load more'),
                ),
              option(
                'Best video · ${c.selected.length} selected',
                FormatChoice(kind: MediaKind.video),
              ),
              option(
                '720p or lower',
                FormatChoice(kind: MediaKind.video, maxHeight: 720),
              ),
              for (final f in AudioFormat.values)
                option(
                  f.name.toUpperCase(),
                  FormatChoice(kind: MediaKind.audio, audioFormat: f),
                ),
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
              for (final v in media.videoOptions)
                option(
                  videoLabel(v),
                  FormatChoice(
                    kind: MediaKind.video,
                    maxHeight: v.height > 0 ? v.height : null,
                  ),
                ),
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

class TaskCard extends GetView<DownloadController> {
  const TaskCard(this.task, {super.key});
  final TaskSnapshot task;
  @override
  Widget build(BuildContext context) {
    final c = controller;
    final api = c.api;
    final status = task.status;
    final percent = task.percent;
    Widget action(
      IconData icon,
      String label,
      Future<void> Function(int) command,
    ) => IconButton(
      icon: Icon(icon),
      tooltip: label,
      onPressed: () => c.guard(() async {
        await command(task.id);
        await c.refreshTasks();
      }),
    );
    return Card(
      child: Padding(
        padding: const EdgeInsets.all(14),
        child: Column(
          crossAxisAlignment: CrossAxisAlignment.start,
          children: [
            Text(
              task.title,
              maxLines: 2,
              overflow: TextOverflow.ellipsis,
              style: Theme.of(context).textTheme.titleMedium,
            ),
            Row(
              children: [
                Expanded(
                  child: Text(
                    status == TaskStatus.failed
                        ? 'Failed · ${task.errorCode ?? 'E99'}'
                        : status == TaskStatus.waitingForNetwork
                        ? 'Waiting for network'
                        : '${task.stage?.name ?? status.name}${percent == null ? '' : ' · ${percent.round()}%'}${size(task.downloadedBytes)}',
                  ),
                ),
                if (status == TaskStatus.paused)
                  action(Icons.play_arrow, 'Resume', api.resume),
                if (status == TaskStatus.failed)
                  action(Icons.refresh, 'Retry', api.retry),
                if (status == TaskStatus.queued ||
                    status == TaskStatus.downloading)
                  action(Icons.pause, 'Pause', api.pause),
                action(Icons.close, 'Cancel download', api.cancel),
              ],
            ),
            if (status == TaskStatus.failed) ...[
              Text(
                task.rawError?.contains('HTTP Error 403') == true
                    ? 'The site rejected the media link. Retry will request fresh links.'
                    : failureReason(task.errorCode),
              ),
              Wrap(
                children: [
                  TextButton(
                    onPressed: () => copyLog(c, task),
                    child: const Text('Copy error log'),
                  ),
                  TextButton(
                    onPressed: () => reportIssue(c, task),
                    child: const Text('Report a problem'),
                  ),
                  if (ErrorCode.fromCode(task.errorCode).suggestsEngineUpdate)
                    TextButton(
                      onPressed: () => c.tab.value = 2,
                      child: const Text('Engine settings'),
                    ),
                ],
              ),
            ],
            if (status == TaskStatus.downloading && task.speedBps != null)
              Text(
                '${(task.speedBps! / 1024).round()} KB/s${task.etaSec == null ? '' : ' · ${task.etaSec}s left'}',
              ),
            if (status == TaskStatus.downloading ||
                status == TaskStatus.processing)
              LinearProgressIndicator(
                value: percent == null ? null : percent / 100,
              ),
          ],
        ),
      ),
    );
  }
}
