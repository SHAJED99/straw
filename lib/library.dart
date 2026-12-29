import 'core/diagnostics.dart';
import 'dart:io';
import 'package:flutter/services.dart';
import 'package:get/get.dart';
import 'package:material_ui/material_ui.dart';
import 'data/db/app_database.dart';
import 'data/models/library_models.dart';
import 'data/native/straw_api.g.dart';
import 'download_controller.dart';
import 'download_views.dart';
import 'app_updates.dart';
import 'player.dart';

List<SavedFileRow> libraryResults(
  Iterable<SavedFileRow> all,
  String query,
  LibraryFilter filter,
  LibrarySort sort,
) {
  final text = query.toLowerCase().trim();
  final list = all
      .where(
        (f) =>
            (filter == LibraryFilter.all || filter.name == f.kind.name) &&
            (f.displayName.toLowerCase().contains(text) ||
                f.title.toLowerCase().contains(text)),
      )
      .toList();
  list.sort(
    (a, b) => switch (sort) {
      LibrarySort.newest => b.createdAtMs.compareTo(a.createdAtMs),
      LibrarySort.oldest => a.createdAtMs.compareTo(b.createdAtMs),
      LibrarySort.name => a.displayName.toLowerCase().compareTo(
        b.displayName.toLowerCase(),
      ),
      LibrarySort.size => b.sizeBytes.compareTo(a.sizeBytes),
    },
  );
  return list;
}

class LibraryView extends GetView<DownloadController> {
  const LibraryView({super.key});

  Future<void> remove(BuildContext context, List<SavedFileRow> rows) async {
    final c = controller;
    if (!await confirm(
      context,
      'Delete from device?',
      rows.length == 1
          ? rows.single.displayName
          : 'Delete ${rows.length} selected files?',
      'Delete',
    )) {
      return;
    }
    var failures = 0;
    for (final file in rows) {
      try {
        if (!await c.api.deleteFile(file.contentUri)) {
          Diagnostics.record('Library delete', 'Permission denied');
          failures++;
          continue;
        }
        await (c.db.delete(
          c.db.savedFiles,
        )..where((t) => t.id.equals(file.id))).go();
        c.chosen.remove(file.id);
        final thumb = file.thumbnailPath;
        if (thumb != null && await File(thumb).exists()) {
          await File(thumb).delete();
        }
      } catch (e, stack) {
        Diagnostics.record('Library delete', e, stack);
        failures++;
      }
    }
    if (failures > 0) {
      c.error.value =
          'Could not delete $failures file(s). Check storage access.';
    }
  }

  void detail(BuildContext context, SavedFileRow f) {
    showDialog<void>(
      context: context,
      builder: (ctx) => AlertDialog(
        title: Text(f.displayName),
        content: SingleChildScrollView(
          child: SelectableText(
            '${f.formatLabel}${size(f.sizeBytes)}\n'
            '${DateTime.fromMillisecondsSinceEpoch(f.createdAtMs).toLocal().toString().split('.').first}\n\n${f.sourceUrl}',
          ),
        ),
        actions: [
          TextButton(
            onPressed: () {
              Clipboard.setData(ClipboardData(text: f.sourceUrl));
              Navigator.pop(ctx);
            },
            child: const Text('Copy source link'),
          ),
        ],
      ),
    );
  }

  @override
  Widget build(BuildContext context) {
    final c = controller;
    return Obx(() {
      final files = libraryResults(
        c.files,
        c.query.value,
        c.filter.value,
        c.sort.value,
      );
      final selection = c.files.where((f) => c.chosen.contains(f.id)).toList();
      void toggle(SavedFileRow f) {
        if (!c.chosen.remove(f.id)) c.chosen.add(f.id);
      }

      return Column(
        children: [
          TextFormField(
            initialValue: c.query.value,
            onChanged: (v) => c.query.value = v,
            decoration: const InputDecoration(
              labelText: 'Search library',
              prefixIcon: Icon(Icons.search),
            ),
          ),
          Wrap(
            spacing: 14,
            children: [
              DropdownButton<LibraryFilter>(
                value: c.filter.value,
                items: [
                  for (final f in LibraryFilter.values)
                    DropdownMenuItem(
                      value: f,
                      child: Text(f.name.capitalizeFirst!),
                    ),
                ],
                onChanged: (v) {
                  if (v != null) c.filter.value = v;
                },
              ),
              DropdownButton<LibrarySort>(
                value: c.sort.value,
                items: [
                  for (final f in LibrarySort.values)
                    DropdownMenuItem(
                      value: f,
                      child: Text(f.name.capitalizeFirst!),
                    ),
                ],
                onChanged: (v) {
                  if (v != null) c.sort.value = v;
                },
              ),
            ],
          ),
          if (selection.isNotEmpty)
            Row(
              children: [
                Expanded(child: Text('${selection.length} selected')),
                IconButton(
                  tooltip: 'Share selected',
                  icon: const Icon(Icons.share),
                  onPressed: () => c.guard(
                    () => c.api.shareFiles(
                      selection.map((f) => f.contentUri).toList(),
                      '*/*',
                    ),
                  ),
                ),
                IconButton(
                  tooltip: 'Delete selected',
                  icon: const Icon(Icons.delete_outline),
                  onPressed: () => remove(context, selection),
                ),
                IconButton(
                  tooltip: 'Clear selection',
                  icon: const Icon(Icons.close),
                  onPressed: c.chosen.clear,
                ),
              ],
            ),
          if (files.isEmpty)
            const EmptyState(
              Icons.video_library_outlined,
              'No matching files',
              'Completed downloads appear here.',
            ),
          for (final f in files)
            ListTile(
              contentPadding: EdgeInsets.zero,
              selected: c.chosen.contains(f.id),
              leading: selection.isNotEmpty
                  ? Checkbox(
                      value: c.chosen.contains(f.id),
                      onChanged: (_) => toggle(f),
                    )
                  : f.thumbnailPath != null
                  ? Image.file(
                      File(f.thumbnailPath!),
                      width: 58,
                      height: 46,
                      fit: BoxFit.cover,
                      errorBuilder: (_, _, _) =>
                          const Icon(Icons.movie_outlined),
                    )
                  : Icon(
                      f.kind == MediaKind.video
                          ? Icons.movie_outlined
                          : Icons.music_note,
                    ),
              title: Text(
                fileLabel(f.displayName),
                maxLines: 2,
                overflow: TextOverflow.ellipsis,
              ),
              subtitle: Text('${f.formatLabel}${size(f.sizeBytes)}'),
              onLongPress: () => toggle(f),
              onTap: () {
                if (selection.isNotEmpty) {
                  toggle(f);
                  return;
                }
                Navigator.push(
                  context,
                  MaterialPageRoute<void>(
                    builder: (_) => PlayerScreen(f, c.api, c.db),
                  ),
                );
              },
              trailing: PopupMenuButton<String>(
                itemBuilder: (_) => const [
                  PopupMenuItem(value: 'info', child: Text('File info')),
                  PopupMenuItem(value: 'external', child: Text('Open with…')),
                  PopupMenuItem(value: 'share', child: Text('Share')),
                  PopupMenuItem(value: 'select', child: Text('Select')),
                  PopupMenuItem(value: 'delete', child: Text('Delete file')),
                ],
                onSelected: (v) {
                  switch (v) {
                    case 'info':
                      detail(context, f);
                    case 'external':
                      c.guard(() => c.api.openFile(f.contentUri, f.mimeType));
                    case 'share':
                      c.guard(
                        () => c.api.shareFiles([f.contentUri], f.mimeType),
                      );
                    case 'select':
                      toggle(f);
                    case 'delete':
                      remove(context, [f]);
                  }
                },
              ),
            ),
        ],
      );
    });
  }
}
