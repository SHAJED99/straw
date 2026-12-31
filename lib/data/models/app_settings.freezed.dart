// GENERATED CODE - DO NOT MODIFY BY HAND
// coverage:ignore-file
// ignore_for_file: type=lint
// ignore_for_file: unused_element, deprecated_member_use, deprecated_member_use_from_same_package, use_function_type_syntax_for_parameters, unnecessary_const, avoid_init_to_null, invalid_override_different_default_values_named, prefer_expression_function_bodies, annotate_overrides, invalid_annotation_target, unnecessary_question_mark

part of 'app_settings.dart';

// **************************************************************************
// FreezedGenerator
// **************************************************************************

// dart format off
T _$identity<T>(T value) => value;
/// @nodoc
mixin _$FolderSetting {

 String get treeUri; String get displayName;
/// Create a copy of FolderSetting
/// with the given fields replaced by the non-null parameter values.
@JsonKey(includeFromJson: false, includeToJson: false)
@pragma('vm:prefer-inline')
$FolderSettingCopyWith<FolderSetting> get copyWith => _$FolderSettingCopyWithImpl<FolderSetting>(this as FolderSetting, _$identity);



@override
bool operator ==(Object other) {
  return identical(this, other) || (other.runtimeType == runtimeType&&other is FolderSetting&&(identical(other.treeUri, treeUri) || other.treeUri == treeUri)&&(identical(other.displayName, displayName) || other.displayName == displayName));
}


@override
int get hashCode => Object.hash(runtimeType,treeUri,displayName);

@override
String toString() {
  return 'FolderSetting(treeUri: $treeUri, displayName: $displayName)';
}


}

/// @nodoc
abstract mixin class $FolderSettingCopyWith<$Res>  {
  factory $FolderSettingCopyWith(FolderSetting value, $Res Function(FolderSetting) _then) = _$FolderSettingCopyWithImpl;
@useResult
$Res call({
 String treeUri, String displayName
});




}
/// @nodoc
class _$FolderSettingCopyWithImpl<$Res>
    implements $FolderSettingCopyWith<$Res> {
  _$FolderSettingCopyWithImpl(this._self, this._then);

  final FolderSetting _self;
  final $Res Function(FolderSetting) _then;

/// Create a copy of FolderSetting
/// with the given fields replaced by the non-null parameter values.
@pragma('vm:prefer-inline') @override $Res call({Object? treeUri = null,Object? displayName = null,}) {
  return _then(_self.copyWith(
treeUri: null == treeUri ? _self.treeUri : treeUri // ignore: cast_nullable_to_non_nullable
as String,displayName: null == displayName ? _self.displayName : displayName // ignore: cast_nullable_to_non_nullable
as String,
  ));
}

}


/// Adds pattern-matching-related methods to [FolderSetting].
extension FolderSettingPatterns on FolderSetting {
/// A variant of `map` that fallback to returning `orElse`.
///
/// It is equivalent to doing:
/// ```dart
/// switch (sealedClass) {
///   case final Subclass value:
///     return ...;
///   case _:
///     return orElse();
/// }
/// ```

@optionalTypeArgs TResult maybeMap<TResult extends Object?>(TResult Function( _FolderSetting value)?  $default,{required TResult orElse(),}){
final _that = this;
switch (_that) {
case _FolderSetting() when $default != null:
return $default(_that);case _:
  return orElse();

}
}
/// A `switch`-like method, using callbacks.
///
/// Callbacks receives the raw object, upcasted.
/// It is equivalent to doing:
/// ```dart
/// switch (sealedClass) {
///   case final Subclass value:
///     return ...;
///   case final Subclass2 value:
///     return ...;
/// }
/// ```

@optionalTypeArgs TResult map<TResult extends Object?>(TResult Function( _FolderSetting value)  $default,){
final _that = this;
switch (_that) {
case _FolderSetting():
return $default(_that);case _:
  throw StateError('Unexpected subclass');

}
}
/// A variant of `map` that fallback to returning `null`.
///
/// It is equivalent to doing:
/// ```dart
/// switch (sealedClass) {
///   case final Subclass value:
///     return ...;
///   case _:
///     return null;
/// }
/// ```

@optionalTypeArgs TResult? mapOrNull<TResult extends Object?>(TResult? Function( _FolderSetting value)?  $default,){
final _that = this;
switch (_that) {
case _FolderSetting() when $default != null:
return $default(_that);case _:
  return null;

}
}
/// A variant of `when` that fallback to an `orElse` callback.
///
/// It is equivalent to doing:
/// ```dart
/// switch (sealedClass) {
///   case Subclass(:final field):
///     return ...;
///   case _:
///     return orElse();
/// }
/// ```

@optionalTypeArgs TResult maybeWhen<TResult extends Object?>(TResult Function( String treeUri,  String displayName)?  $default,{required TResult orElse(),}) {final _that = this;
switch (_that) {
case _FolderSetting() when $default != null:
return $default(_that.treeUri,_that.displayName);case _:
  return orElse();

}
}
/// A `switch`-like method, using callbacks.
///
/// As opposed to `map`, this offers destructuring.
/// It is equivalent to doing:
/// ```dart
/// switch (sealedClass) {
///   case Subclass(:final field):
///     return ...;
///   case Subclass2(:final field2):
///     return ...;
/// }
/// ```

@optionalTypeArgs TResult when<TResult extends Object?>(TResult Function( String treeUri,  String displayName)  $default,) {final _that = this;
switch (_that) {
case _FolderSetting():
return $default(_that.treeUri,_that.displayName);case _:
  throw StateError('Unexpected subclass');

}
}
/// A variant of `when` that fallback to returning `null`
///
/// It is equivalent to doing:
/// ```dart
/// switch (sealedClass) {
///   case Subclass(:final field):
///     return ...;
///   case _:
///     return null;
/// }
/// ```

@optionalTypeArgs TResult? whenOrNull<TResult extends Object?>(TResult? Function( String treeUri,  String displayName)?  $default,) {final _that = this;
switch (_that) {
case _FolderSetting() when $default != null:
return $default(_that.treeUri,_that.displayName);case _:
  return null;

}
}

}

/// @nodoc


class _FolderSetting implements FolderSetting {
  const _FolderSetting({required this.treeUri, required this.displayName});
  

@override final  String treeUri;
@override final  String displayName;

/// Create a copy of FolderSetting
/// with the given fields replaced by the non-null parameter values.
@override @JsonKey(includeFromJson: false, includeToJson: false)
@pragma('vm:prefer-inline')
_$FolderSettingCopyWith<_FolderSetting> get copyWith => __$FolderSettingCopyWithImpl<_FolderSetting>(this, _$identity);



@override
bool operator ==(Object other) {
  return identical(this, other) || (other.runtimeType == runtimeType&&other is _FolderSetting&&(identical(other.treeUri, treeUri) || other.treeUri == treeUri)&&(identical(other.displayName, displayName) || other.displayName == displayName));
}


@override
int get hashCode => Object.hash(runtimeType,treeUri,displayName);

@override
String toString() {
  return 'FolderSetting(treeUri: $treeUri, displayName: $displayName)';
}


}

/// @nodoc
abstract mixin class _$FolderSettingCopyWith<$Res> implements $FolderSettingCopyWith<$Res> {
  factory _$FolderSettingCopyWith(_FolderSetting value, $Res Function(_FolderSetting) _then) = __$FolderSettingCopyWithImpl;
@override @useResult
$Res call({
 String treeUri, String displayName
});




}
/// @nodoc
class __$FolderSettingCopyWithImpl<$Res>
    implements _$FolderSettingCopyWith<$Res> {
  __$FolderSettingCopyWithImpl(this._self, this._then);

  final _FolderSetting _self;
  final $Res Function(_FolderSetting) _then;

/// Create a copy of FolderSetting
/// with the given fields replaced by the non-null parameter values.
@override @pragma('vm:prefer-inline') $Res call({Object? treeUri = null,Object? displayName = null,}) {
  return _then(_FolderSetting(
treeUri: null == treeUri ? _self.treeUri : treeUri // ignore: cast_nullable_to_non_nullable
as String,displayName: null == displayName ? _self.displayName : displayName // ignore: cast_nullable_to_non_nullable
as String,
  ));
}


}

/// @nodoc
mixin _$AppSettings {

 MediaKind get defaultKind; int? get defaultMaxHeight;// null = Best
 AudioFormat get defaultAudioFormat; bool get quickDownload; FolderSetting? get videoFolder;// null = Movies/Straw
 FolderSetting? get audioFolder;// null = Music/Straw
 bool get wifiOnly; int get parallelDownloads;// 1–5
 String? get subtitleLang; bool get clipboardDetection; ThemeChoice get theme; bool get showPrivateTabs;// in screenshots, recording and mirroring
 bool get desktopSites;// ask websites for their desktop version
 bool get blockAds;// adverts, trackers and pop-up ads in the browser
 bool get engineAutoCheck; bool get appUpdateAutoCheck; int get acceptedNoticeVersion; String? get lastDismissedClipboardUrl;
/// Create a copy of AppSettings
/// with the given fields replaced by the non-null parameter values.
@JsonKey(includeFromJson: false, includeToJson: false)
@pragma('vm:prefer-inline')
$AppSettingsCopyWith<AppSettings> get copyWith => _$AppSettingsCopyWithImpl<AppSettings>(this as AppSettings, _$identity);



@override
bool operator ==(Object other) {
  return identical(this, other) || (other.runtimeType == runtimeType&&other is AppSettings&&(identical(other.defaultKind, defaultKind) || other.defaultKind == defaultKind)&&(identical(other.defaultMaxHeight, defaultMaxHeight) || other.defaultMaxHeight == defaultMaxHeight)&&(identical(other.defaultAudioFormat, defaultAudioFormat) || other.defaultAudioFormat == defaultAudioFormat)&&(identical(other.quickDownload, quickDownload) || other.quickDownload == quickDownload)&&(identical(other.videoFolder, videoFolder) || other.videoFolder == videoFolder)&&(identical(other.audioFolder, audioFolder) || other.audioFolder == audioFolder)&&(identical(other.wifiOnly, wifiOnly) || other.wifiOnly == wifiOnly)&&(identical(other.parallelDownloads, parallelDownloads) || other.parallelDownloads == parallelDownloads)&&(identical(other.subtitleLang, subtitleLang) || other.subtitleLang == subtitleLang)&&(identical(other.clipboardDetection, clipboardDetection) || other.clipboardDetection == clipboardDetection)&&(identical(other.theme, theme) || other.theme == theme)&&(identical(other.showPrivateTabs, showPrivateTabs) || other.showPrivateTabs == showPrivateTabs)&&(identical(other.desktopSites, desktopSites) || other.desktopSites == desktopSites)&&(identical(other.blockAds, blockAds) || other.blockAds == blockAds)&&(identical(other.engineAutoCheck, engineAutoCheck) || other.engineAutoCheck == engineAutoCheck)&&(identical(other.appUpdateAutoCheck, appUpdateAutoCheck) || other.appUpdateAutoCheck == appUpdateAutoCheck)&&(identical(other.acceptedNoticeVersion, acceptedNoticeVersion) || other.acceptedNoticeVersion == acceptedNoticeVersion)&&(identical(other.lastDismissedClipboardUrl, lastDismissedClipboardUrl) || other.lastDismissedClipboardUrl == lastDismissedClipboardUrl));
}


@override
int get hashCode => Object.hash(runtimeType,defaultKind,defaultMaxHeight,defaultAudioFormat,quickDownload,videoFolder,audioFolder,wifiOnly,parallelDownloads,subtitleLang,clipboardDetection,theme,showPrivateTabs,desktopSites,blockAds,engineAutoCheck,appUpdateAutoCheck,acceptedNoticeVersion,lastDismissedClipboardUrl);

@override
String toString() {
  return 'AppSettings(defaultKind: $defaultKind, defaultMaxHeight: $defaultMaxHeight, defaultAudioFormat: $defaultAudioFormat, quickDownload: $quickDownload, videoFolder: $videoFolder, audioFolder: $audioFolder, wifiOnly: $wifiOnly, parallelDownloads: $parallelDownloads, subtitleLang: $subtitleLang, clipboardDetection: $clipboardDetection, theme: $theme, showPrivateTabs: $showPrivateTabs, desktopSites: $desktopSites, blockAds: $blockAds, engineAutoCheck: $engineAutoCheck, appUpdateAutoCheck: $appUpdateAutoCheck, acceptedNoticeVersion: $acceptedNoticeVersion, lastDismissedClipboardUrl: $lastDismissedClipboardUrl)';
}


}

/// @nodoc
abstract mixin class $AppSettingsCopyWith<$Res>  {
  factory $AppSettingsCopyWith(AppSettings value, $Res Function(AppSettings) _then) = _$AppSettingsCopyWithImpl;
@useResult
$Res call({
 MediaKind defaultKind, int? defaultMaxHeight, AudioFormat defaultAudioFormat, bool quickDownload, FolderSetting? videoFolder, FolderSetting? audioFolder, bool wifiOnly, int parallelDownloads, String? subtitleLang, bool clipboardDetection, ThemeChoice theme, bool showPrivateTabs, bool desktopSites, bool blockAds, bool engineAutoCheck, bool appUpdateAutoCheck, int acceptedNoticeVersion, String? lastDismissedClipboardUrl
});


$FolderSettingCopyWith<$Res>? get videoFolder;$FolderSettingCopyWith<$Res>? get audioFolder;

}
/// @nodoc
class _$AppSettingsCopyWithImpl<$Res>
    implements $AppSettingsCopyWith<$Res> {
  _$AppSettingsCopyWithImpl(this._self, this._then);

  final AppSettings _self;
  final $Res Function(AppSettings) _then;

/// Create a copy of AppSettings
/// with the given fields replaced by the non-null parameter values.
@pragma('vm:prefer-inline') @override $Res call({Object? defaultKind = null,Object? defaultMaxHeight = freezed,Object? defaultAudioFormat = null,Object? quickDownload = null,Object? videoFolder = freezed,Object? audioFolder = freezed,Object? wifiOnly = null,Object? parallelDownloads = null,Object? subtitleLang = freezed,Object? clipboardDetection = null,Object? theme = null,Object? showPrivateTabs = null,Object? desktopSites = null,Object? blockAds = null,Object? engineAutoCheck = null,Object? appUpdateAutoCheck = null,Object? acceptedNoticeVersion = null,Object? lastDismissedClipboardUrl = freezed,}) {
  return _then(_self.copyWith(
defaultKind: null == defaultKind ? _self.defaultKind : defaultKind // ignore: cast_nullable_to_non_nullable
as MediaKind,defaultMaxHeight: freezed == defaultMaxHeight ? _self.defaultMaxHeight : defaultMaxHeight // ignore: cast_nullable_to_non_nullable
as int?,defaultAudioFormat: null == defaultAudioFormat ? _self.defaultAudioFormat : defaultAudioFormat // ignore: cast_nullable_to_non_nullable
as AudioFormat,quickDownload: null == quickDownload ? _self.quickDownload : quickDownload // ignore: cast_nullable_to_non_nullable
as bool,videoFolder: freezed == videoFolder ? _self.videoFolder : videoFolder // ignore: cast_nullable_to_non_nullable
as FolderSetting?,audioFolder: freezed == audioFolder ? _self.audioFolder : audioFolder // ignore: cast_nullable_to_non_nullable
as FolderSetting?,wifiOnly: null == wifiOnly ? _self.wifiOnly : wifiOnly // ignore: cast_nullable_to_non_nullable
as bool,parallelDownloads: null == parallelDownloads ? _self.parallelDownloads : parallelDownloads // ignore: cast_nullable_to_non_nullable
as int,subtitleLang: freezed == subtitleLang ? _self.subtitleLang : subtitleLang // ignore: cast_nullable_to_non_nullable
as String?,clipboardDetection: null == clipboardDetection ? _self.clipboardDetection : clipboardDetection // ignore: cast_nullable_to_non_nullable
as bool,theme: null == theme ? _self.theme : theme // ignore: cast_nullable_to_non_nullable
as ThemeChoice,showPrivateTabs: null == showPrivateTabs ? _self.showPrivateTabs : showPrivateTabs // ignore: cast_nullable_to_non_nullable
as bool,desktopSites: null == desktopSites ? _self.desktopSites : desktopSites // ignore: cast_nullable_to_non_nullable
as bool,blockAds: null == blockAds ? _self.blockAds : blockAds // ignore: cast_nullable_to_non_nullable
as bool,engineAutoCheck: null == engineAutoCheck ? _self.engineAutoCheck : engineAutoCheck // ignore: cast_nullable_to_non_nullable
as bool,appUpdateAutoCheck: null == appUpdateAutoCheck ? _self.appUpdateAutoCheck : appUpdateAutoCheck // ignore: cast_nullable_to_non_nullable
as bool,acceptedNoticeVersion: null == acceptedNoticeVersion ? _self.acceptedNoticeVersion : acceptedNoticeVersion // ignore: cast_nullable_to_non_nullable
as int,lastDismissedClipboardUrl: freezed == lastDismissedClipboardUrl ? _self.lastDismissedClipboardUrl : lastDismissedClipboardUrl // ignore: cast_nullable_to_non_nullable
as String?,
  ));
}
/// Create a copy of AppSettings
/// with the given fields replaced by the non-null parameter values.
@override
@pragma('vm:prefer-inline')
$FolderSettingCopyWith<$Res>? get videoFolder {
    if (_self.videoFolder == null) {
    return null;
  }

  return $FolderSettingCopyWith<$Res>(_self.videoFolder!, (value) {
    return _then(_self.copyWith(videoFolder: value));
  });
}/// Create a copy of AppSettings
/// with the given fields replaced by the non-null parameter values.
@override
@pragma('vm:prefer-inline')
$FolderSettingCopyWith<$Res>? get audioFolder {
    if (_self.audioFolder == null) {
    return null;
  }

  return $FolderSettingCopyWith<$Res>(_self.audioFolder!, (value) {
    return _then(_self.copyWith(audioFolder: value));
  });
}
}


/// Adds pattern-matching-related methods to [AppSettings].
extension AppSettingsPatterns on AppSettings {
/// A variant of `map` that fallback to returning `orElse`.
///
/// It is equivalent to doing:
/// ```dart
/// switch (sealedClass) {
///   case final Subclass value:
///     return ...;
///   case _:
///     return orElse();
/// }
/// ```

@optionalTypeArgs TResult maybeMap<TResult extends Object?>(TResult Function( _AppSettings value)?  $default,{required TResult orElse(),}){
final _that = this;
switch (_that) {
case _AppSettings() when $default != null:
return $default(_that);case _:
  return orElse();

}
}
/// A `switch`-like method, using callbacks.
///
/// Callbacks receives the raw object, upcasted.
/// It is equivalent to doing:
/// ```dart
/// switch (sealedClass) {
///   case final Subclass value:
///     return ...;
///   case final Subclass2 value:
///     return ...;
/// }
/// ```

@optionalTypeArgs TResult map<TResult extends Object?>(TResult Function( _AppSettings value)  $default,){
final _that = this;
switch (_that) {
case _AppSettings():
return $default(_that);case _:
  throw StateError('Unexpected subclass');

}
}
/// A variant of `map` that fallback to returning `null`.
///
/// It is equivalent to doing:
/// ```dart
/// switch (sealedClass) {
///   case final Subclass value:
///     return ...;
///   case _:
///     return null;
/// }
/// ```

@optionalTypeArgs TResult? mapOrNull<TResult extends Object?>(TResult? Function( _AppSettings value)?  $default,){
final _that = this;
switch (_that) {
case _AppSettings() when $default != null:
return $default(_that);case _:
  return null;

}
}
/// A variant of `when` that fallback to an `orElse` callback.
///
/// It is equivalent to doing:
/// ```dart
/// switch (sealedClass) {
///   case Subclass(:final field):
///     return ...;
///   case _:
///     return orElse();
/// }
/// ```

@optionalTypeArgs TResult maybeWhen<TResult extends Object?>(TResult Function( MediaKind defaultKind,  int? defaultMaxHeight,  AudioFormat defaultAudioFormat,  bool quickDownload,  FolderSetting? videoFolder,  FolderSetting? audioFolder,  bool wifiOnly,  int parallelDownloads,  String? subtitleLang,  bool clipboardDetection,  ThemeChoice theme,  bool showPrivateTabs,  bool desktopSites,  bool blockAds,  bool engineAutoCheck,  bool appUpdateAutoCheck,  int acceptedNoticeVersion,  String? lastDismissedClipboardUrl)?  $default,{required TResult orElse(),}) {final _that = this;
switch (_that) {
case _AppSettings() when $default != null:
return $default(_that.defaultKind,_that.defaultMaxHeight,_that.defaultAudioFormat,_that.quickDownload,_that.videoFolder,_that.audioFolder,_that.wifiOnly,_that.parallelDownloads,_that.subtitleLang,_that.clipboardDetection,_that.theme,_that.showPrivateTabs,_that.desktopSites,_that.blockAds,_that.engineAutoCheck,_that.appUpdateAutoCheck,_that.acceptedNoticeVersion,_that.lastDismissedClipboardUrl);case _:
  return orElse();

}
}
/// A `switch`-like method, using callbacks.
///
/// As opposed to `map`, this offers destructuring.
/// It is equivalent to doing:
/// ```dart
/// switch (sealedClass) {
///   case Subclass(:final field):
///     return ...;
///   case Subclass2(:final field2):
///     return ...;
/// }
/// ```

@optionalTypeArgs TResult when<TResult extends Object?>(TResult Function( MediaKind defaultKind,  int? defaultMaxHeight,  AudioFormat defaultAudioFormat,  bool quickDownload,  FolderSetting? videoFolder,  FolderSetting? audioFolder,  bool wifiOnly,  int parallelDownloads,  String? subtitleLang,  bool clipboardDetection,  ThemeChoice theme,  bool showPrivateTabs,  bool desktopSites,  bool blockAds,  bool engineAutoCheck,  bool appUpdateAutoCheck,  int acceptedNoticeVersion,  String? lastDismissedClipboardUrl)  $default,) {final _that = this;
switch (_that) {
case _AppSettings():
return $default(_that.defaultKind,_that.defaultMaxHeight,_that.defaultAudioFormat,_that.quickDownload,_that.videoFolder,_that.audioFolder,_that.wifiOnly,_that.parallelDownloads,_that.subtitleLang,_that.clipboardDetection,_that.theme,_that.showPrivateTabs,_that.desktopSites,_that.blockAds,_that.engineAutoCheck,_that.appUpdateAutoCheck,_that.acceptedNoticeVersion,_that.lastDismissedClipboardUrl);case _:
  throw StateError('Unexpected subclass');

}
}
/// A variant of `when` that fallback to returning `null`
///
/// It is equivalent to doing:
/// ```dart
/// switch (sealedClass) {
///   case Subclass(:final field):
///     return ...;
///   case _:
///     return null;
/// }
/// ```

@optionalTypeArgs TResult? whenOrNull<TResult extends Object?>(TResult? Function( MediaKind defaultKind,  int? defaultMaxHeight,  AudioFormat defaultAudioFormat,  bool quickDownload,  FolderSetting? videoFolder,  FolderSetting? audioFolder,  bool wifiOnly,  int parallelDownloads,  String? subtitleLang,  bool clipboardDetection,  ThemeChoice theme,  bool showPrivateTabs,  bool desktopSites,  bool blockAds,  bool engineAutoCheck,  bool appUpdateAutoCheck,  int acceptedNoticeVersion,  String? lastDismissedClipboardUrl)?  $default,) {final _that = this;
switch (_that) {
case _AppSettings() when $default != null:
return $default(_that.defaultKind,_that.defaultMaxHeight,_that.defaultAudioFormat,_that.quickDownload,_that.videoFolder,_that.audioFolder,_that.wifiOnly,_that.parallelDownloads,_that.subtitleLang,_that.clipboardDetection,_that.theme,_that.showPrivateTabs,_that.desktopSites,_that.blockAds,_that.engineAutoCheck,_that.appUpdateAutoCheck,_that.acceptedNoticeVersion,_that.lastDismissedClipboardUrl);case _:
  return null;

}
}

}

/// @nodoc


class _AppSettings implements AppSettings {
  const _AppSettings({this.defaultKind = MediaKind.video, this.defaultMaxHeight = 1080, this.defaultAudioFormat = AudioFormat.m4a, this.quickDownload = false, this.videoFolder, this.audioFolder, this.wifiOnly = false, this.parallelDownloads = 2, this.subtitleLang, this.clipboardDetection = false, this.theme = ThemeChoice.system, this.showPrivateTabs = false, this.desktopSites = false, this.blockAds = true, this.engineAutoCheck = true, this.appUpdateAutoCheck = true, this.acceptedNoticeVersion = 0, this.lastDismissedClipboardUrl});
  

@override@JsonKey() final  MediaKind defaultKind;
@override@JsonKey() final  int? defaultMaxHeight;
// null = Best
@override@JsonKey() final  AudioFormat defaultAudioFormat;
@override@JsonKey() final  bool quickDownload;
@override final  FolderSetting? videoFolder;
// null = Movies/Straw
@override final  FolderSetting? audioFolder;
// null = Music/Straw
@override@JsonKey() final  bool wifiOnly;
@override@JsonKey() final  int parallelDownloads;
// 1–5
@override final  String? subtitleLang;
@override@JsonKey() final  bool clipboardDetection;
@override@JsonKey() final  ThemeChoice theme;
@override@JsonKey() final  bool showPrivateTabs;
// in screenshots, recording and mirroring
@override@JsonKey() final  bool desktopSites;
// ask websites for their desktop version
@override@JsonKey() final  bool blockAds;
// adverts, trackers and pop-up ads in the browser
@override@JsonKey() final  bool engineAutoCheck;
@override@JsonKey() final  bool appUpdateAutoCheck;
@override@JsonKey() final  int acceptedNoticeVersion;
@override final  String? lastDismissedClipboardUrl;

/// Create a copy of AppSettings
/// with the given fields replaced by the non-null parameter values.
@override @JsonKey(includeFromJson: false, includeToJson: false)
@pragma('vm:prefer-inline')
_$AppSettingsCopyWith<_AppSettings> get copyWith => __$AppSettingsCopyWithImpl<_AppSettings>(this, _$identity);



@override
bool operator ==(Object other) {
  return identical(this, other) || (other.runtimeType == runtimeType&&other is _AppSettings&&(identical(other.defaultKind, defaultKind) || other.defaultKind == defaultKind)&&(identical(other.defaultMaxHeight, defaultMaxHeight) || other.defaultMaxHeight == defaultMaxHeight)&&(identical(other.defaultAudioFormat, defaultAudioFormat) || other.defaultAudioFormat == defaultAudioFormat)&&(identical(other.quickDownload, quickDownload) || other.quickDownload == quickDownload)&&(identical(other.videoFolder, videoFolder) || other.videoFolder == videoFolder)&&(identical(other.audioFolder, audioFolder) || other.audioFolder == audioFolder)&&(identical(other.wifiOnly, wifiOnly) || other.wifiOnly == wifiOnly)&&(identical(other.parallelDownloads, parallelDownloads) || other.parallelDownloads == parallelDownloads)&&(identical(other.subtitleLang, subtitleLang) || other.subtitleLang == subtitleLang)&&(identical(other.clipboardDetection, clipboardDetection) || other.clipboardDetection == clipboardDetection)&&(identical(other.theme, theme) || other.theme == theme)&&(identical(other.showPrivateTabs, showPrivateTabs) || other.showPrivateTabs == showPrivateTabs)&&(identical(other.desktopSites, desktopSites) || other.desktopSites == desktopSites)&&(identical(other.blockAds, blockAds) || other.blockAds == blockAds)&&(identical(other.engineAutoCheck, engineAutoCheck) || other.engineAutoCheck == engineAutoCheck)&&(identical(other.appUpdateAutoCheck, appUpdateAutoCheck) || other.appUpdateAutoCheck == appUpdateAutoCheck)&&(identical(other.acceptedNoticeVersion, acceptedNoticeVersion) || other.acceptedNoticeVersion == acceptedNoticeVersion)&&(identical(other.lastDismissedClipboardUrl, lastDismissedClipboardUrl) || other.lastDismissedClipboardUrl == lastDismissedClipboardUrl));
}


@override
int get hashCode => Object.hash(runtimeType,defaultKind,defaultMaxHeight,defaultAudioFormat,quickDownload,videoFolder,audioFolder,wifiOnly,parallelDownloads,subtitleLang,clipboardDetection,theme,showPrivateTabs,desktopSites,blockAds,engineAutoCheck,appUpdateAutoCheck,acceptedNoticeVersion,lastDismissedClipboardUrl);

@override
String toString() {
  return 'AppSettings(defaultKind: $defaultKind, defaultMaxHeight: $defaultMaxHeight, defaultAudioFormat: $defaultAudioFormat, quickDownload: $quickDownload, videoFolder: $videoFolder, audioFolder: $audioFolder, wifiOnly: $wifiOnly, parallelDownloads: $parallelDownloads, subtitleLang: $subtitleLang, clipboardDetection: $clipboardDetection, theme: $theme, showPrivateTabs: $showPrivateTabs, desktopSites: $desktopSites, blockAds: $blockAds, engineAutoCheck: $engineAutoCheck, appUpdateAutoCheck: $appUpdateAutoCheck, acceptedNoticeVersion: $acceptedNoticeVersion, lastDismissedClipboardUrl: $lastDismissedClipboardUrl)';
}


}

/// @nodoc
abstract mixin class _$AppSettingsCopyWith<$Res> implements $AppSettingsCopyWith<$Res> {
  factory _$AppSettingsCopyWith(_AppSettings value, $Res Function(_AppSettings) _then) = __$AppSettingsCopyWithImpl;
@override @useResult
$Res call({
 MediaKind defaultKind, int? defaultMaxHeight, AudioFormat defaultAudioFormat, bool quickDownload, FolderSetting? videoFolder, FolderSetting? audioFolder, bool wifiOnly, int parallelDownloads, String? subtitleLang, bool clipboardDetection, ThemeChoice theme, bool showPrivateTabs, bool desktopSites, bool blockAds, bool engineAutoCheck, bool appUpdateAutoCheck, int acceptedNoticeVersion, String? lastDismissedClipboardUrl
});


@override $FolderSettingCopyWith<$Res>? get videoFolder;@override $FolderSettingCopyWith<$Res>? get audioFolder;

}
/// @nodoc
class __$AppSettingsCopyWithImpl<$Res>
    implements _$AppSettingsCopyWith<$Res> {
  __$AppSettingsCopyWithImpl(this._self, this._then);

  final _AppSettings _self;
  final $Res Function(_AppSettings) _then;

/// Create a copy of AppSettings
/// with the given fields replaced by the non-null parameter values.
@override @pragma('vm:prefer-inline') $Res call({Object? defaultKind = null,Object? defaultMaxHeight = freezed,Object? defaultAudioFormat = null,Object? quickDownload = null,Object? videoFolder = freezed,Object? audioFolder = freezed,Object? wifiOnly = null,Object? parallelDownloads = null,Object? subtitleLang = freezed,Object? clipboardDetection = null,Object? theme = null,Object? showPrivateTabs = null,Object? desktopSites = null,Object? blockAds = null,Object? engineAutoCheck = null,Object? appUpdateAutoCheck = null,Object? acceptedNoticeVersion = null,Object? lastDismissedClipboardUrl = freezed,}) {
  return _then(_AppSettings(
defaultKind: null == defaultKind ? _self.defaultKind : defaultKind // ignore: cast_nullable_to_non_nullable
as MediaKind,defaultMaxHeight: freezed == defaultMaxHeight ? _self.defaultMaxHeight : defaultMaxHeight // ignore: cast_nullable_to_non_nullable
as int?,defaultAudioFormat: null == defaultAudioFormat ? _self.defaultAudioFormat : defaultAudioFormat // ignore: cast_nullable_to_non_nullable
as AudioFormat,quickDownload: null == quickDownload ? _self.quickDownload : quickDownload // ignore: cast_nullable_to_non_nullable
as bool,videoFolder: freezed == videoFolder ? _self.videoFolder : videoFolder // ignore: cast_nullable_to_non_nullable
as FolderSetting?,audioFolder: freezed == audioFolder ? _self.audioFolder : audioFolder // ignore: cast_nullable_to_non_nullable
as FolderSetting?,wifiOnly: null == wifiOnly ? _self.wifiOnly : wifiOnly // ignore: cast_nullable_to_non_nullable
as bool,parallelDownloads: null == parallelDownloads ? _self.parallelDownloads : parallelDownloads // ignore: cast_nullable_to_non_nullable
as int,subtitleLang: freezed == subtitleLang ? _self.subtitleLang : subtitleLang // ignore: cast_nullable_to_non_nullable
as String?,clipboardDetection: null == clipboardDetection ? _self.clipboardDetection : clipboardDetection // ignore: cast_nullable_to_non_nullable
as bool,theme: null == theme ? _self.theme : theme // ignore: cast_nullable_to_non_nullable
as ThemeChoice,showPrivateTabs: null == showPrivateTabs ? _self.showPrivateTabs : showPrivateTabs // ignore: cast_nullable_to_non_nullable
as bool,desktopSites: null == desktopSites ? _self.desktopSites : desktopSites // ignore: cast_nullable_to_non_nullable
as bool,blockAds: null == blockAds ? _self.blockAds : blockAds // ignore: cast_nullable_to_non_nullable
as bool,engineAutoCheck: null == engineAutoCheck ? _self.engineAutoCheck : engineAutoCheck // ignore: cast_nullable_to_non_nullable
as bool,appUpdateAutoCheck: null == appUpdateAutoCheck ? _self.appUpdateAutoCheck : appUpdateAutoCheck // ignore: cast_nullable_to_non_nullable
as bool,acceptedNoticeVersion: null == acceptedNoticeVersion ? _self.acceptedNoticeVersion : acceptedNoticeVersion // ignore: cast_nullable_to_non_nullable
as int,lastDismissedClipboardUrl: freezed == lastDismissedClipboardUrl ? _self.lastDismissedClipboardUrl : lastDismissedClipboardUrl // ignore: cast_nullable_to_non_nullable
as String?,
  ));
}

/// Create a copy of AppSettings
/// with the given fields replaced by the non-null parameter values.
@override
@pragma('vm:prefer-inline')
$FolderSettingCopyWith<$Res>? get videoFolder {
    if (_self.videoFolder == null) {
    return null;
  }

  return $FolderSettingCopyWith<$Res>(_self.videoFolder!, (value) {
    return _then(_self.copyWith(videoFolder: value));
  });
}/// Create a copy of AppSettings
/// with the given fields replaced by the non-null parameter values.
@override
@pragma('vm:prefer-inline')
$FolderSettingCopyWith<$Res>? get audioFolder {
    if (_self.audioFolder == null) {
    return null;
  }

  return $FolderSettingCopyWith<$Res>(_self.audioFolder!, (value) {
    return _then(_self.copyWith(audioFolder: value));
  });
}
}

// dart format on
