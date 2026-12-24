import 'package:freezed_annotation/freezed_annotation.dart';

import '../../core/semver.dart';

part 'update_models.freezed.dart';

/// A newer Straw release this phone can install (SRS-UPD).
@freezed
abstract class AppUpdateOffer with _$AppUpdateOffer {
  const factory AppUpdateOffer({
    required SemVer version,
    required String releaseNotes,
    required String releaseUrl,
    String? apkUrl, // null → show "Open release page" (SRS-UPD-05)
    String? apkSha256, // null → install refused (SRS-UPD-07)
  }) = _AppUpdateOffer;
}

/// The parts of a GitHub release Straw reads.
@freezed
abstract class GithubRelease with _$GithubRelease {
  const factory GithubRelease({
    required String tagName,
    required String body,
    required String htmlUrl,
    required bool draft,
    required bool prerelease,
    required List<GithubAsset> assets,
  }) = _GithubRelease;
}

@freezed
abstract class GithubAsset with _$GithubAsset {
  const factory GithubAsset({required String name, required String downloadUrl, required int size}) = _GithubAsset;
}
