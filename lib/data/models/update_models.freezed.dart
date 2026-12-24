// GENERATED CODE - DO NOT MODIFY BY HAND
// coverage:ignore-file
// ignore_for_file: type=lint
// ignore_for_file: unused_element, deprecated_member_use, deprecated_member_use_from_same_package, use_function_type_syntax_for_parameters, unnecessary_const, avoid_init_to_null, invalid_override_different_default_values_named, prefer_expression_function_bodies, annotate_overrides, invalid_annotation_target, unnecessary_question_mark

part of 'update_models.dart';

// **************************************************************************
// FreezedGenerator
// **************************************************************************

// dart format off
T _$identity<T>(T value) => value;
/// @nodoc
mixin _$AppUpdateOffer {

 SemVer get version; String get releaseNotes; String get releaseUrl; String? get apkUrl;// null → show "Open release page" (SRS-UPD-05)
 String? get apkSha256;
/// Create a copy of AppUpdateOffer
/// with the given fields replaced by the non-null parameter values.
@JsonKey(includeFromJson: false, includeToJson: false)
@pragma('vm:prefer-inline')
$AppUpdateOfferCopyWith<AppUpdateOffer> get copyWith => _$AppUpdateOfferCopyWithImpl<AppUpdateOffer>(this as AppUpdateOffer, _$identity);



@override
bool operator ==(Object other) {
  return identical(this, other) || (other.runtimeType == runtimeType&&other is AppUpdateOffer&&(identical(other.version, version) || other.version == version)&&(identical(other.releaseNotes, releaseNotes) || other.releaseNotes == releaseNotes)&&(identical(other.releaseUrl, releaseUrl) || other.releaseUrl == releaseUrl)&&(identical(other.apkUrl, apkUrl) || other.apkUrl == apkUrl)&&(identical(other.apkSha256, apkSha256) || other.apkSha256 == apkSha256));
}


@override
int get hashCode => Object.hash(runtimeType,version,releaseNotes,releaseUrl,apkUrl,apkSha256);

@override
String toString() {
  return 'AppUpdateOffer(version: $version, releaseNotes: $releaseNotes, releaseUrl: $releaseUrl, apkUrl: $apkUrl, apkSha256: $apkSha256)';
}


}

/// @nodoc
abstract mixin class $AppUpdateOfferCopyWith<$Res>  {
  factory $AppUpdateOfferCopyWith(AppUpdateOffer value, $Res Function(AppUpdateOffer) _then) = _$AppUpdateOfferCopyWithImpl;
@useResult
$Res call({
 SemVer version, String releaseNotes, String releaseUrl, String? apkUrl, String? apkSha256
});




}
/// @nodoc
class _$AppUpdateOfferCopyWithImpl<$Res>
    implements $AppUpdateOfferCopyWith<$Res> {
  _$AppUpdateOfferCopyWithImpl(this._self, this._then);

  final AppUpdateOffer _self;
  final $Res Function(AppUpdateOffer) _then;

/// Create a copy of AppUpdateOffer
/// with the given fields replaced by the non-null parameter values.
@pragma('vm:prefer-inline') @override $Res call({Object? version = null,Object? releaseNotes = null,Object? releaseUrl = null,Object? apkUrl = freezed,Object? apkSha256 = freezed,}) {
  return _then(_self.copyWith(
version: null == version ? _self.version : version // ignore: cast_nullable_to_non_nullable
as SemVer,releaseNotes: null == releaseNotes ? _self.releaseNotes : releaseNotes // ignore: cast_nullable_to_non_nullable
as String,releaseUrl: null == releaseUrl ? _self.releaseUrl : releaseUrl // ignore: cast_nullable_to_non_nullable
as String,apkUrl: freezed == apkUrl ? _self.apkUrl : apkUrl // ignore: cast_nullable_to_non_nullable
as String?,apkSha256: freezed == apkSha256 ? _self.apkSha256 : apkSha256 // ignore: cast_nullable_to_non_nullable
as String?,
  ));
}

}


/// Adds pattern-matching-related methods to [AppUpdateOffer].
extension AppUpdateOfferPatterns on AppUpdateOffer {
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

@optionalTypeArgs TResult maybeMap<TResult extends Object?>(TResult Function( _AppUpdateOffer value)?  $default,{required TResult orElse(),}){
final _that = this;
switch (_that) {
case _AppUpdateOffer() when $default != null:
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

@optionalTypeArgs TResult map<TResult extends Object?>(TResult Function( _AppUpdateOffer value)  $default,){
final _that = this;
switch (_that) {
case _AppUpdateOffer():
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

@optionalTypeArgs TResult? mapOrNull<TResult extends Object?>(TResult? Function( _AppUpdateOffer value)?  $default,){
final _that = this;
switch (_that) {
case _AppUpdateOffer() when $default != null:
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

@optionalTypeArgs TResult maybeWhen<TResult extends Object?>(TResult Function( SemVer version,  String releaseNotes,  String releaseUrl,  String? apkUrl,  String? apkSha256)?  $default,{required TResult orElse(),}) {final _that = this;
switch (_that) {
case _AppUpdateOffer() when $default != null:
return $default(_that.version,_that.releaseNotes,_that.releaseUrl,_that.apkUrl,_that.apkSha256);case _:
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

@optionalTypeArgs TResult when<TResult extends Object?>(TResult Function( SemVer version,  String releaseNotes,  String releaseUrl,  String? apkUrl,  String? apkSha256)  $default,) {final _that = this;
switch (_that) {
case _AppUpdateOffer():
return $default(_that.version,_that.releaseNotes,_that.releaseUrl,_that.apkUrl,_that.apkSha256);case _:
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

@optionalTypeArgs TResult? whenOrNull<TResult extends Object?>(TResult? Function( SemVer version,  String releaseNotes,  String releaseUrl,  String? apkUrl,  String? apkSha256)?  $default,) {final _that = this;
switch (_that) {
case _AppUpdateOffer() when $default != null:
return $default(_that.version,_that.releaseNotes,_that.releaseUrl,_that.apkUrl,_that.apkSha256);case _:
  return null;

}
}

}

/// @nodoc


class _AppUpdateOffer implements AppUpdateOffer {
  const _AppUpdateOffer({required this.version, required this.releaseNotes, required this.releaseUrl, this.apkUrl, this.apkSha256});
  

@override final  SemVer version;
@override final  String releaseNotes;
@override final  String releaseUrl;
@override final  String? apkUrl;
// null → show "Open release page" (SRS-UPD-05)
@override final  String? apkSha256;

/// Create a copy of AppUpdateOffer
/// with the given fields replaced by the non-null parameter values.
@override @JsonKey(includeFromJson: false, includeToJson: false)
@pragma('vm:prefer-inline')
_$AppUpdateOfferCopyWith<_AppUpdateOffer> get copyWith => __$AppUpdateOfferCopyWithImpl<_AppUpdateOffer>(this, _$identity);



@override
bool operator ==(Object other) {
  return identical(this, other) || (other.runtimeType == runtimeType&&other is _AppUpdateOffer&&(identical(other.version, version) || other.version == version)&&(identical(other.releaseNotes, releaseNotes) || other.releaseNotes == releaseNotes)&&(identical(other.releaseUrl, releaseUrl) || other.releaseUrl == releaseUrl)&&(identical(other.apkUrl, apkUrl) || other.apkUrl == apkUrl)&&(identical(other.apkSha256, apkSha256) || other.apkSha256 == apkSha256));
}


@override
int get hashCode => Object.hash(runtimeType,version,releaseNotes,releaseUrl,apkUrl,apkSha256);

@override
String toString() {
  return 'AppUpdateOffer(version: $version, releaseNotes: $releaseNotes, releaseUrl: $releaseUrl, apkUrl: $apkUrl, apkSha256: $apkSha256)';
}


}

/// @nodoc
abstract mixin class _$AppUpdateOfferCopyWith<$Res> implements $AppUpdateOfferCopyWith<$Res> {
  factory _$AppUpdateOfferCopyWith(_AppUpdateOffer value, $Res Function(_AppUpdateOffer) _then) = __$AppUpdateOfferCopyWithImpl;
@override @useResult
$Res call({
 SemVer version, String releaseNotes, String releaseUrl, String? apkUrl, String? apkSha256
});




}
/// @nodoc
class __$AppUpdateOfferCopyWithImpl<$Res>
    implements _$AppUpdateOfferCopyWith<$Res> {
  __$AppUpdateOfferCopyWithImpl(this._self, this._then);

  final _AppUpdateOffer _self;
  final $Res Function(_AppUpdateOffer) _then;

/// Create a copy of AppUpdateOffer
/// with the given fields replaced by the non-null parameter values.
@override @pragma('vm:prefer-inline') $Res call({Object? version = null,Object? releaseNotes = null,Object? releaseUrl = null,Object? apkUrl = freezed,Object? apkSha256 = freezed,}) {
  return _then(_AppUpdateOffer(
version: null == version ? _self.version : version // ignore: cast_nullable_to_non_nullable
as SemVer,releaseNotes: null == releaseNotes ? _self.releaseNotes : releaseNotes // ignore: cast_nullable_to_non_nullable
as String,releaseUrl: null == releaseUrl ? _self.releaseUrl : releaseUrl // ignore: cast_nullable_to_non_nullable
as String,apkUrl: freezed == apkUrl ? _self.apkUrl : apkUrl // ignore: cast_nullable_to_non_nullable
as String?,apkSha256: freezed == apkSha256 ? _self.apkSha256 : apkSha256 // ignore: cast_nullable_to_non_nullable
as String?,
  ));
}


}

/// @nodoc
mixin _$GithubRelease {

 String get tagName; String get body; String get htmlUrl; bool get draft; bool get prerelease; List<GithubAsset> get assets;
/// Create a copy of GithubRelease
/// with the given fields replaced by the non-null parameter values.
@JsonKey(includeFromJson: false, includeToJson: false)
@pragma('vm:prefer-inline')
$GithubReleaseCopyWith<GithubRelease> get copyWith => _$GithubReleaseCopyWithImpl<GithubRelease>(this as GithubRelease, _$identity);



@override
bool operator ==(Object other) {
  return identical(this, other) || (other.runtimeType == runtimeType&&other is GithubRelease&&(identical(other.tagName, tagName) || other.tagName == tagName)&&(identical(other.body, body) || other.body == body)&&(identical(other.htmlUrl, htmlUrl) || other.htmlUrl == htmlUrl)&&(identical(other.draft, draft) || other.draft == draft)&&(identical(other.prerelease, prerelease) || other.prerelease == prerelease)&&const DeepCollectionEquality().equals(other.assets, assets));
}


@override
int get hashCode => Object.hash(runtimeType,tagName,body,htmlUrl,draft,prerelease,const DeepCollectionEquality().hash(assets));

@override
String toString() {
  return 'GithubRelease(tagName: $tagName, body: $body, htmlUrl: $htmlUrl, draft: $draft, prerelease: $prerelease, assets: $assets)';
}


}

/// @nodoc
abstract mixin class $GithubReleaseCopyWith<$Res>  {
  factory $GithubReleaseCopyWith(GithubRelease value, $Res Function(GithubRelease) _then) = _$GithubReleaseCopyWithImpl;
@useResult
$Res call({
 String tagName, String body, String htmlUrl, bool draft, bool prerelease, List<GithubAsset> assets
});




}
/// @nodoc
class _$GithubReleaseCopyWithImpl<$Res>
    implements $GithubReleaseCopyWith<$Res> {
  _$GithubReleaseCopyWithImpl(this._self, this._then);

  final GithubRelease _self;
  final $Res Function(GithubRelease) _then;

/// Create a copy of GithubRelease
/// with the given fields replaced by the non-null parameter values.
@pragma('vm:prefer-inline') @override $Res call({Object? tagName = null,Object? body = null,Object? htmlUrl = null,Object? draft = null,Object? prerelease = null,Object? assets = null,}) {
  return _then(_self.copyWith(
tagName: null == tagName ? _self.tagName : tagName // ignore: cast_nullable_to_non_nullable
as String,body: null == body ? _self.body : body // ignore: cast_nullable_to_non_nullable
as String,htmlUrl: null == htmlUrl ? _self.htmlUrl : htmlUrl // ignore: cast_nullable_to_non_nullable
as String,draft: null == draft ? _self.draft : draft // ignore: cast_nullable_to_non_nullable
as bool,prerelease: null == prerelease ? _self.prerelease : prerelease // ignore: cast_nullable_to_non_nullable
as bool,assets: null == assets ? _self.assets : assets // ignore: cast_nullable_to_non_nullable
as List<GithubAsset>,
  ));
}

}


/// Adds pattern-matching-related methods to [GithubRelease].
extension GithubReleasePatterns on GithubRelease {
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

@optionalTypeArgs TResult maybeMap<TResult extends Object?>(TResult Function( _GithubRelease value)?  $default,{required TResult orElse(),}){
final _that = this;
switch (_that) {
case _GithubRelease() when $default != null:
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

@optionalTypeArgs TResult map<TResult extends Object?>(TResult Function( _GithubRelease value)  $default,){
final _that = this;
switch (_that) {
case _GithubRelease():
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

@optionalTypeArgs TResult? mapOrNull<TResult extends Object?>(TResult? Function( _GithubRelease value)?  $default,){
final _that = this;
switch (_that) {
case _GithubRelease() when $default != null:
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

@optionalTypeArgs TResult maybeWhen<TResult extends Object?>(TResult Function( String tagName,  String body,  String htmlUrl,  bool draft,  bool prerelease,  List<GithubAsset> assets)?  $default,{required TResult orElse(),}) {final _that = this;
switch (_that) {
case _GithubRelease() when $default != null:
return $default(_that.tagName,_that.body,_that.htmlUrl,_that.draft,_that.prerelease,_that.assets);case _:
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

@optionalTypeArgs TResult when<TResult extends Object?>(TResult Function( String tagName,  String body,  String htmlUrl,  bool draft,  bool prerelease,  List<GithubAsset> assets)  $default,) {final _that = this;
switch (_that) {
case _GithubRelease():
return $default(_that.tagName,_that.body,_that.htmlUrl,_that.draft,_that.prerelease,_that.assets);case _:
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

@optionalTypeArgs TResult? whenOrNull<TResult extends Object?>(TResult? Function( String tagName,  String body,  String htmlUrl,  bool draft,  bool prerelease,  List<GithubAsset> assets)?  $default,) {final _that = this;
switch (_that) {
case _GithubRelease() when $default != null:
return $default(_that.tagName,_that.body,_that.htmlUrl,_that.draft,_that.prerelease,_that.assets);case _:
  return null;

}
}

}

/// @nodoc


class _GithubRelease implements GithubRelease {
  const _GithubRelease({required this.tagName, required this.body, required this.htmlUrl, required this.draft, required this.prerelease, required final  List<GithubAsset> assets}): _assets = assets;
  

@override final  String tagName;
@override final  String body;
@override final  String htmlUrl;
@override final  bool draft;
@override final  bool prerelease;
 final  List<GithubAsset> _assets;
@override List<GithubAsset> get assets {
  if (_assets is EqualUnmodifiableListView) return _assets;
  // ignore: implicit_dynamic_type
  return EqualUnmodifiableListView(_assets);
}


/// Create a copy of GithubRelease
/// with the given fields replaced by the non-null parameter values.
@override @JsonKey(includeFromJson: false, includeToJson: false)
@pragma('vm:prefer-inline')
_$GithubReleaseCopyWith<_GithubRelease> get copyWith => __$GithubReleaseCopyWithImpl<_GithubRelease>(this, _$identity);



@override
bool operator ==(Object other) {
  return identical(this, other) || (other.runtimeType == runtimeType&&other is _GithubRelease&&(identical(other.tagName, tagName) || other.tagName == tagName)&&(identical(other.body, body) || other.body == body)&&(identical(other.htmlUrl, htmlUrl) || other.htmlUrl == htmlUrl)&&(identical(other.draft, draft) || other.draft == draft)&&(identical(other.prerelease, prerelease) || other.prerelease == prerelease)&&const DeepCollectionEquality().equals(other._assets, _assets));
}


@override
int get hashCode => Object.hash(runtimeType,tagName,body,htmlUrl,draft,prerelease,const DeepCollectionEquality().hash(_assets));

@override
String toString() {
  return 'GithubRelease(tagName: $tagName, body: $body, htmlUrl: $htmlUrl, draft: $draft, prerelease: $prerelease, assets: $assets)';
}


}

/// @nodoc
abstract mixin class _$GithubReleaseCopyWith<$Res> implements $GithubReleaseCopyWith<$Res> {
  factory _$GithubReleaseCopyWith(_GithubRelease value, $Res Function(_GithubRelease) _then) = __$GithubReleaseCopyWithImpl;
@override @useResult
$Res call({
 String tagName, String body, String htmlUrl, bool draft, bool prerelease, List<GithubAsset> assets
});




}
/// @nodoc
class __$GithubReleaseCopyWithImpl<$Res>
    implements _$GithubReleaseCopyWith<$Res> {
  __$GithubReleaseCopyWithImpl(this._self, this._then);

  final _GithubRelease _self;
  final $Res Function(_GithubRelease) _then;

/// Create a copy of GithubRelease
/// with the given fields replaced by the non-null parameter values.
@override @pragma('vm:prefer-inline') $Res call({Object? tagName = null,Object? body = null,Object? htmlUrl = null,Object? draft = null,Object? prerelease = null,Object? assets = null,}) {
  return _then(_GithubRelease(
tagName: null == tagName ? _self.tagName : tagName // ignore: cast_nullable_to_non_nullable
as String,body: null == body ? _self.body : body // ignore: cast_nullable_to_non_nullable
as String,htmlUrl: null == htmlUrl ? _self.htmlUrl : htmlUrl // ignore: cast_nullable_to_non_nullable
as String,draft: null == draft ? _self.draft : draft // ignore: cast_nullable_to_non_nullable
as bool,prerelease: null == prerelease ? _self.prerelease : prerelease // ignore: cast_nullable_to_non_nullable
as bool,assets: null == assets ? _self._assets : assets // ignore: cast_nullable_to_non_nullable
as List<GithubAsset>,
  ));
}


}

/// @nodoc
mixin _$GithubAsset {

 String get name; String get downloadUrl; int get size;
/// Create a copy of GithubAsset
/// with the given fields replaced by the non-null parameter values.
@JsonKey(includeFromJson: false, includeToJson: false)
@pragma('vm:prefer-inline')
$GithubAssetCopyWith<GithubAsset> get copyWith => _$GithubAssetCopyWithImpl<GithubAsset>(this as GithubAsset, _$identity);



@override
bool operator ==(Object other) {
  return identical(this, other) || (other.runtimeType == runtimeType&&other is GithubAsset&&(identical(other.name, name) || other.name == name)&&(identical(other.downloadUrl, downloadUrl) || other.downloadUrl == downloadUrl)&&(identical(other.size, size) || other.size == size));
}


@override
int get hashCode => Object.hash(runtimeType,name,downloadUrl,size);

@override
String toString() {
  return 'GithubAsset(name: $name, downloadUrl: $downloadUrl, size: $size)';
}


}

/// @nodoc
abstract mixin class $GithubAssetCopyWith<$Res>  {
  factory $GithubAssetCopyWith(GithubAsset value, $Res Function(GithubAsset) _then) = _$GithubAssetCopyWithImpl;
@useResult
$Res call({
 String name, String downloadUrl, int size
});




}
/// @nodoc
class _$GithubAssetCopyWithImpl<$Res>
    implements $GithubAssetCopyWith<$Res> {
  _$GithubAssetCopyWithImpl(this._self, this._then);

  final GithubAsset _self;
  final $Res Function(GithubAsset) _then;

/// Create a copy of GithubAsset
/// with the given fields replaced by the non-null parameter values.
@pragma('vm:prefer-inline') @override $Res call({Object? name = null,Object? downloadUrl = null,Object? size = null,}) {
  return _then(_self.copyWith(
name: null == name ? _self.name : name // ignore: cast_nullable_to_non_nullable
as String,downloadUrl: null == downloadUrl ? _self.downloadUrl : downloadUrl // ignore: cast_nullable_to_non_nullable
as String,size: null == size ? _self.size : size // ignore: cast_nullable_to_non_nullable
as int,
  ));
}

}


/// Adds pattern-matching-related methods to [GithubAsset].
extension GithubAssetPatterns on GithubAsset {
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

@optionalTypeArgs TResult maybeMap<TResult extends Object?>(TResult Function( _GithubAsset value)?  $default,{required TResult orElse(),}){
final _that = this;
switch (_that) {
case _GithubAsset() when $default != null:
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

@optionalTypeArgs TResult map<TResult extends Object?>(TResult Function( _GithubAsset value)  $default,){
final _that = this;
switch (_that) {
case _GithubAsset():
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

@optionalTypeArgs TResult? mapOrNull<TResult extends Object?>(TResult? Function( _GithubAsset value)?  $default,){
final _that = this;
switch (_that) {
case _GithubAsset() when $default != null:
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

@optionalTypeArgs TResult maybeWhen<TResult extends Object?>(TResult Function( String name,  String downloadUrl,  int size)?  $default,{required TResult orElse(),}) {final _that = this;
switch (_that) {
case _GithubAsset() when $default != null:
return $default(_that.name,_that.downloadUrl,_that.size);case _:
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

@optionalTypeArgs TResult when<TResult extends Object?>(TResult Function( String name,  String downloadUrl,  int size)  $default,) {final _that = this;
switch (_that) {
case _GithubAsset():
return $default(_that.name,_that.downloadUrl,_that.size);case _:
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

@optionalTypeArgs TResult? whenOrNull<TResult extends Object?>(TResult? Function( String name,  String downloadUrl,  int size)?  $default,) {final _that = this;
switch (_that) {
case _GithubAsset() when $default != null:
return $default(_that.name,_that.downloadUrl,_that.size);case _:
  return null;

}
}

}

/// @nodoc


class _GithubAsset implements GithubAsset {
  const _GithubAsset({required this.name, required this.downloadUrl, required this.size});
  

@override final  String name;
@override final  String downloadUrl;
@override final  int size;

/// Create a copy of GithubAsset
/// with the given fields replaced by the non-null parameter values.
@override @JsonKey(includeFromJson: false, includeToJson: false)
@pragma('vm:prefer-inline')
_$GithubAssetCopyWith<_GithubAsset> get copyWith => __$GithubAssetCopyWithImpl<_GithubAsset>(this, _$identity);



@override
bool operator ==(Object other) {
  return identical(this, other) || (other.runtimeType == runtimeType&&other is _GithubAsset&&(identical(other.name, name) || other.name == name)&&(identical(other.downloadUrl, downloadUrl) || other.downloadUrl == downloadUrl)&&(identical(other.size, size) || other.size == size));
}


@override
int get hashCode => Object.hash(runtimeType,name,downloadUrl,size);

@override
String toString() {
  return 'GithubAsset(name: $name, downloadUrl: $downloadUrl, size: $size)';
}


}

/// @nodoc
abstract mixin class _$GithubAssetCopyWith<$Res> implements $GithubAssetCopyWith<$Res> {
  factory _$GithubAssetCopyWith(_GithubAsset value, $Res Function(_GithubAsset) _then) = __$GithubAssetCopyWithImpl;
@override @useResult
$Res call({
 String name, String downloadUrl, int size
});




}
/// @nodoc
class __$GithubAssetCopyWithImpl<$Res>
    implements _$GithubAssetCopyWith<$Res> {
  __$GithubAssetCopyWithImpl(this._self, this._then);

  final _GithubAsset _self;
  final $Res Function(_GithubAsset) _then;

/// Create a copy of GithubAsset
/// with the given fields replaced by the non-null parameter values.
@override @pragma('vm:prefer-inline') $Res call({Object? name = null,Object? downloadUrl = null,Object? size = null,}) {
  return _then(_GithubAsset(
name: null == name ? _self.name : name // ignore: cast_nullable_to_non_nullable
as String,downloadUrl: null == downloadUrl ? _self.downloadUrl : downloadUrl // ignore: cast_nullable_to_non_nullable
as String,size: null == size ? _self.size : size // ignore: cast_nullable_to_non_nullable
as int,
  ));
}


}

// dart format on
