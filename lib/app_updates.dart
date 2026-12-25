import 'core/diagnostics.dart';
import 'dart:convert';
import 'package:drift/drift.dart' show Value;
import 'package:get/get.dart' hide Value;
import 'package:http/http.dart' as http;
import 'package:material_ui/material_ui.dart';
import 'package:url_launcher/url_launcher.dart';
import 'core/semver.dart';
import 'data/db/app_database.dart';
import 'data/models/update_models.dart';
import 'data/native/straw_api.g.dart';

const repo = 'SHAJED99/straw';
const website = 'https://github.com/$repo';
const dayMs = 86400000;

String? checksum(String sums, String name) {
  final pattern = RegExp(r'^([A-Fa-f0-9]{64})\s+\*?(.+)$');
  for (final line in const LineSplitter().convert(sums)) {
    final m = pattern.firstMatch(line);
    if (m != null && m[2] == name) return m[1]!.toLowerCase();
  }
  return null;
}

AppUpdateOffer? selectRelease(
  Map<String, dynamic> data,
  String current,
  List<String> abis,
) {
  if (data['draft'] != false || data['prerelease'] != false) return null;
  final tag = data['tag_name'] as String? ?? '';
  final version = SemVer.tryParse(tag);
  final installed = SemVer.tryParse(current);
  if (version == null ||
      installed == null ||
      tag != 'v$version' ||
      !(version > installed)) {
    return null;
  }
  final names = (data['assets'] as List).map((a) => a['name']).toSet();
  String? apk;
  for (final abi in [...abis, 'universal']) {
    final name = 'straw-$version-$abi.apk';
    if (names.contains(name)) {
      apk = '$website/releases/download/$tag/$name';
      break;
    }
  }
  return AppUpdateOffer(
    version: version,
    releaseNotes: data['body'] as String? ?? '',
    releaseUrl: '$website/releases/tag/$tag',
    apkUrl: apk,
  );
}

/// GitHub's public latest-release redirect works independently of REST quotas.
/// Reconstruct asset URLs locally, only from a canonical tag for this project.
Future<AppUpdateOffer?> releaseFromWeb(
  http.Client client,
  String current,
  List<String> abis,
) async {
  final request = http.Request('HEAD', Uri.parse('$website/releases/latest'))
    ..followRedirects = false;
  final response = await client
      .send(request)
      .timeout(const Duration(seconds: 15));
  await response.stream.drain<void>().timeout(const Duration(seconds: 15));
  final location = response.headers['location'];
  if (![301, 302, 303, 307, 308].contains(response.statusCode) ||
      location == null) {
    throw const FormatException('Missing release redirect');
  }
  if (location == '$website/releases') throw const NoRelease();
  const prefix = '$website/releases/tag/';
  if (!location.startsWith(prefix)) {
    throw const FormatException('Unexpected repository');
  }
  final tag = location.substring(prefix.length);
  final version = SemVer.tryParse(tag);
  final installed = SemVer.tryParse(current);
  if (version == null || tag != 'v$version' || installed == null) {
    throw const FormatException('Invalid release version');
  }
  if (!(version > installed)) return null;
  final sums = await client
      .get(Uri.parse('$website/releases/download/$tag/SHA256SUMS.txt'))
      .timeout(const Duration(seconds: 15));
  final names = [...abis, 'universal'].map((abi) => 'straw-$version-$abi.apk');
  return selectRelease(
    {
      'tag_name': tag,
      'draft': false,
      'prerelease': false,
      'assets': [
        if (sums.statusCode == 200)
          for (final name in names)
            if (checksum(sums.body, name) != null) {'name': name},
      ],
    },
    current,
    abis,
  );
}

class NoRelease implements Exception {
  const NoRelease();
}

class Updates {
  Updates(this.api, this.db, {http.Client? client})
    : client = client ?? http.Client();
  final StrawHostApi api;
  final AppDatabase db;
  final offer = Rxn<AppUpdateOffer>();
  final busy = false.obs;
  final message = ''.obs;
  final installed = ''.obs;
  final http.Client client;
  int get now => DateTime.now().millisecondsSinceEpoch;
  Future<void> save(AppUpdateStateCompanion changes) async {
    await db.update(db.appUpdateState).write(changes);
  }

  Future<void> check({bool manual = false, bool auto = true}) async {
    if (busy.value) return;
    busy.value = true;
    message.value = '';
    try {
      final device = await api.deviceInfo();
      installed.value = device.appVersion;
      final row = await db.select(db.appUpdateState).getSingle();
      final dismissed = now - (row.dismissedAtMs ?? 0) < 3 * dayMs;
      if (!manual && (!auto || now - (row.lastCheckedAtMs ?? 0) < dayMs)) {
        final v = SemVer.tryParse(row.latestVersion ?? '');
        if (v != null &&
            v > (SemVer.tryParse(device.appVersion) ?? v) &&
            row.releaseUrl != null &&
            !(dismissed && row.dismissedVersion == '$v')) {
          offer.value = AppUpdateOffer(
            version: v,
            releaseNotes: row.releaseNotes ?? '',
            releaseUrl: row.releaseUrl!,
            apkUrl: row.apkUrl,
          );
        }
        return;
      }
      await save(AppUpdateStateCompanion(lastCheckedAtMs: Value(now)));
      final AppUpdateOffer? next;
      if ((row.rateLimitedUntilMs ?? 0) > now) {
        next = await releaseFromWeb(client, device.appVersion, device.abis);
      } else {
        final res = await client
            .get(
              Uri.https('api.github.com', '/repos/$repo/releases/latest'),
              headers: {'User-Agent': 'Straw/${device.appVersion}'},
            )
            .timeout(const Duration(seconds: 15));
        if (res.statusCode == 403 || res.statusCode == 429) {
          final reset = int.tryParse(res.headers['x-ratelimit-reset'] ?? '');
          final until = reset == null
              ? now + 3600000
              : (reset * 1000).clamp(now + 60000, now + dayMs).toInt();
          await save(AppUpdateStateCompanion(rateLimitedUntilMs: Value(until)));
          next = await releaseFromWeb(client, device.appVersion, device.abis);
        } else if (res.statusCode == 404) {
          throw const NoRelease();
        } else if (res.statusCode == 200) {
          next = selectRelease(
            jsonDecode(utf8.decode(res.bodyBytes)) as Map<String, dynamic>,
            device.appVersion,
            device.abis,
          );
        } else {
          throw http.ClientException('GitHub HTTP ${res.statusCode}');
        }
      }
      await save(
        AppUpdateStateCompanion(
          latestVersion: Value(next?.version.toString()),
          releaseNotes: Value(next?.releaseNotes),
          releaseUrl: Value(next?.releaseUrl),
          apkUrl: Value(next?.apkUrl),
        ),
      );
      offer.value =
          !manual &&
              dismissed &&
              row.dismissedVersion == next?.version.toString()
          ? null
          : next;
      if (manual && next == null) message.value = 'Straw is up to date.';
    } on NoRelease {
      offer.value = null;
      await save(
        const AppUpdateStateCompanion(
          latestVersion: Value(null),
          releaseNotes: Value(null),
          releaseUrl: Value(null),
          apkUrl: Value(null),
        ),
      );
      if (manual) message.value = 'No public release is available.';
    } catch (e, stack) {
      Diagnostics.record('Update check', e, stack);
      if (manual) {
        message.value = "Couldn't check for updates. Try again later.";
      }
    } finally {
      busy.value = false;
    }
  }

  Future<void> later() async {
    await save(
      AppUpdateStateCompanion(
        dismissedVersion: Value(offer.value?.version.toString()),
        dismissedAtMs: Value(now),
      ),
    );
    offer.value = null;
  }

  Future<void> install(BuildContext context) async {
    final next = offer.value;
    if (next == null || busy.value) return;
    busy.value = true;
    message.value = '';
    try {
      final url = next.apkUrl;
      if (url == null) {
        await launchUrl(
          Uri.parse(next.releaseUrl),
          mode: LaunchMode.externalApplication,
        );
        return;
      }
      if (!await api.canInstallPackages()) {
        if (!context.mounted) return;
        if (await confirm(
          context,
          'Allow app updates?',
          'Android needs permission to install updates from Straw. Enable it for Straw, then tap Update again.',
          'Open settings',
        )) {
          await api.openInstallPermissionSettings();
        }
        return;
      }
      final sums = await client
          .get(Uri.parse(url).resolve('SHA256SUMS.txt'))
          .timeout(const Duration(seconds: 20));
      final hash = checksum(sums.body, Uri.parse(url).pathSegments.last);
      if (sums.statusCode != 200 || hash == null) {
        message.value =
            'No verified checksum for this APK. Installation stopped.';
        return;
      }
      message.value = 'Downloading and verifying the update…';
      final path = await api.downloadUpdateApk(
        url,
        hash,
        next.version.toString(),
      );
      final active = (await api.listTasks()).any(
        (t) =>
            t.status == TaskStatus.downloading ||
            t.status == TaskStatus.processing,
      );
      if (!context.mounted) return;
      if (active &&
          !await confirm(
            context,
            'Downloads in progress',
            'Install once active downloads finish?',
            'Install later',
          )) {
        message.value = 'Installation cancelled.';
        return;
      }
      final result = await api.installApk(path, true);
      message.value = switch (result) {
        InstallStart.started => 'Confirm installation in Android.',
        InstallStart.scheduledWhenIdle =>
          'Installation scheduled after downloads.',
        InstallStart.needsPermission =>
          'Allow installation in Android settings.',
      };
    } catch (e, stack) {
      Diagnostics.record('Update install', e, stack);
      message.value = 'Update stopped. $e';
    } finally {
      busy.value = false;
    }
  }
}

Future<bool> confirm(
  BuildContext context,
  String title,
  String body,
  String action,
) async =>
    await showDialog<bool>(
      context: context,
      builder: (ctx) => AlertDialog(
        title: Text(title),
        content: Text(body),
        actions: [
          TextButton(
            onPressed: () => Navigator.pop(ctx),
            child: const Text('Cancel'),
          ),
          FilledButton(
            onPressed: () => Navigator.pop(ctx, true),
            child: Text(action),
          ),
        ],
      ),
    ) ??
    false;

class UpdatePanel extends StatelessWidget {
  const UpdatePanel(this.updates, {super.key, this.settings = false});
  final Updates updates;
  final bool settings;
  @override
  Widget build(BuildContext context) => Obx(() {
    final u = updates;
    final offer = u.offer.value;
    if (offer == null && !settings) return const SizedBox.shrink();
    return Card(
      child: Padding(
        padding: const EdgeInsets.all(16),
        child: Column(
          crossAxisAlignment: CrossAxisAlignment.start,
          children: [
            Text(
              offer == null
                  ? 'Straw ${u.installed.value}'
                  : 'Straw ${offer.version} available',
              style: Theme.of(context).textTheme.titleMedium,
            ),
            if (offer != null && offer.releaseNotes.isNotEmpty)
              ExpansionTile(
                title: const Text("What's new"),
                children: [Text(offer.releaseNotes)],
              ),
            if (u.message.isNotEmpty) Text(u.message.value),
            if (u.busy.value)
              const LinearProgressIndicator()
            else
              Wrap(
                children: [
                  if (offer != null) ...[
                    FilledButton(
                      onPressed: () => u.install(context),
                      child: Text(
                        offer.apkUrl == null ? 'Open release page' : 'Update',
                      ),
                    ),
                    TextButton(onPressed: u.later, child: const Text('Later')),
                  ],
                  if (settings)
                    TextButton(
                      onPressed: () => u.check(manual: true),
                      child: const Text('Check now'),
                    ),
                ],
              ),
          ],
        ),
      ),
    );
  });
}
