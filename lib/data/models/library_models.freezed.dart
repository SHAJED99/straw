// GENERATED CODE - DO NOT MODIFY BY HAND
// coverage:ignore-file
// ignore_for_file: type=lint
// ignore_for_file: unused_element, deprecated_member_use, deprecated_member_use_from_same_package, use_function_type_syntax_for_parameters, unnecessary_const, avoid_init_to_null, invalid_override_different_default_values_named, prefer_expression_function_bodies, annotate_overrides, invalid_annotation_target, unnecessary_question_mark

part of 'library_models.dart';

// **************************************************************************
// FreezedGenerator
// **************************************************************************

// dart format off
T _$identity<T>(T value) => value;
/// @nodoc
mixin _$SavedFile {

 int get id; int get nativeTaskId; String get contentUri; String get displayName; String get title; String get mimeType; MediaKind get kind; int get sizeBytes; int? get durationSec; String get sourceUrl; String get normalisedUrl; String get choiceKey; String get formatLabel; String? get thumbnailPath; int get createdAtMs; int get lastPlayPositionMs;
/// Create a copy of SavedFile
/// with the given fields replaced by the non-null parameter values.
@JsonKey(includeFromJson: false, includeToJson: false)
@pragma('vm:prefer-inline')
$SavedFileCopyWith<SavedFile> get copyWith => _$SavedFileCopyWithImpl<SavedFile>(this as SavedFile, _$identity);



@override
bool operator ==(Object other) {
  return identical(this, other) || (other.runtimeType == runtimeType&&other is SavedFile&&(identical(other.id, id) || other.id == id)&&(identical(other.nativeTaskId, nativeTaskId) || other.nativeTaskId == nativeTaskId)&&(identical(other.contentUri, contentUri) || other.contentUri == contentUri)&&(identical(other.displayName, displayName) || other.displayName == displayName)&&(identical(other.title, title) || other.title == title)&&(identical(other.mimeType, mimeType) || other.mimeType == mimeType)&&(identical(other.kind, kind) || other.kind == kind)&&(identical(other.sizeBytes, sizeBytes) || other.sizeBytes == sizeBytes)&&(identical(other.durationSec, durationSec) || other.durationSec == durationSec)&&(identical(other.sourceUrl, sourceUrl) || other.sourceUrl == sourceUrl)&&(identical(other.normalisedUrl, normalisedUrl) || other.normalisedUrl == normalisedUrl)&&(identical(other.choiceKey, choiceKey) || other.choiceKey == choiceKey)&&(identical(other.formatLabel, formatLabel) || other.formatLabel == formatLabel)&&(identical(other.thumbnailPath, thumbnailPath) || other.thumbnailPath == thumbnailPath)&&(identical(other.createdAtMs, createdAtMs) || other.createdAtMs == createdAtMs)&&(identical(other.lastPlayPositionMs, lastPlayPositionMs) || other.lastPlayPositionMs == lastPlayPositionMs));
}


@override
int get hashCode => Object.hash(runtimeType,id,nativeTaskId,contentUri,displayName,title,mimeType,kind,sizeBytes,durationSec,sourceUrl,normalisedUrl,choiceKey,formatLabel,thumbnailPath,createdAtMs,lastPlayPositionMs);

@override
String toString() {
  return 'SavedFile(id: $id, nativeTaskId: $nativeTaskId, contentUri: $contentUri, displayName: $displayName, title: $title, mimeType: $mimeType, kind: $kind, sizeBytes: $sizeBytes, durationSec: $durationSec, sourceUrl: $sourceUrl, normalisedUrl: $normalisedUrl, choiceKey: $choiceKey, formatLabel: $formatLabel, thumbnailPath: $thumbnailPath, createdAtMs: $createdAtMs, lastPlayPositionMs: $lastPlayPositionMs)';
}


}

/// @nodoc
abstract mixin class $SavedFileCopyWith<$Res>  {
  factory $SavedFileCopyWith(SavedFile value, $Res Function(SavedFile) _then) = _$SavedFileCopyWithImpl;
@useResult
$Res call({
 int id, int nativeTaskId, String contentUri, String displayName, String title, String mimeType, MediaKind kind, int sizeBytes, int? durationSec, String sourceUrl, String normalisedUrl, String choiceKey, String formatLabel, String? thumbnailPath, int createdAtMs, int lastPlayPositionMs
});




}
/// @nodoc
class _$SavedFileCopyWithImpl<$Res>
    implements $SavedFileCopyWith<$Res> {
  _$SavedFileCopyWithImpl(this._self, this._then);

  final SavedFile _self;
  final $Res Function(SavedFile) _then;

/// Create a copy of SavedFile
/// with the given fields replaced by the non-null parameter values.
@pragma('vm:prefer-inline') @override $Res call({Object? id = null,Object? nativeTaskId = null,Object? contentUri = null,Object? displayName = null,Object? title = null,Object? mimeType = null,Object? kind = null,Object? sizeBytes = null,Object? durationSec = freezed,Object? sourceUrl = null,Object? normalisedUrl = null,Object? choiceKey = null,Object? formatLabel = null,Object? thumbnailPath = freezed,Object? createdAtMs = null,Object? lastPlayPositionMs = null,}) {
  return _then(_self.copyWith(
id: null == id ? _self.id : id // ignore: cast_nullable_to_non_nullable
as int,nativeTaskId: null == nativeTaskId ? _self.nativeTaskId : nativeTaskId // ignore: cast_nullable_to_non_nullable
as int,contentUri: null == contentUri ? _self.contentUri : contentUri // ignore: cast_nullable_to_non_nullable
as String,displayName: null == displayName ? _self.displayName : displayName // ignore: cast_nullable_to_non_nullable
as String,title: null == title ? _self.title : title // ignore: cast_nullable_to_non_nullable
as String,mimeType: null == mimeType ? _self.mimeType : mimeType // ignore: cast_nullable_to_non_nullable
as String,kind: null == kind ? _self.kind : kind // ignore: cast_nullable_to_non_nullable
as MediaKind,sizeBytes: null == sizeBytes ? _self.sizeBytes : sizeBytes // ignore: cast_nullable_to_non_nullable
as int,durationSec: freezed == durationSec ? _self.durationSec : durationSec // ignore: cast_nullable_to_non_nullable
as int?,sourceUrl: null == sourceUrl ? _self.sourceUrl : sourceUrl // ignore: cast_nullable_to_non_nullable
as String,normalisedUrl: null == normalisedUrl ? _self.normalisedUrl : normalisedUrl // ignore: cast_nullable_to_non_nullable
as String,choiceKey: null == choiceKey ? _self.choiceKey : choiceKey // ignore: cast_nullable_to_non_nullable
as String,formatLabel: null == formatLabel ? _self.formatLabel : formatLabel // ignore: cast_nullable_to_non_nullable
as String,thumbnailPath: freezed == thumbnailPath ? _self.thumbnailPath : thumbnailPath // ignore: cast_nullable_to_non_nullable
as String?,createdAtMs: null == createdAtMs ? _self.createdAtMs : createdAtMs // ignore: cast_nullable_to_non_nullable
as int,lastPlayPositionMs: null == lastPlayPositionMs ? _self.lastPlayPositionMs : lastPlayPositionMs // ignore: cast_nullable_to_non_nullable
as int,
  ));
}

}


/// Adds pattern-matching-related methods to [SavedFile].
extension SavedFilePatterns on SavedFile {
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

@optionalTypeArgs TResult maybeMap<TResult extends Object?>(TResult Function( _SavedFile value)?  $default,{required TResult orElse(),}){
final _that = this;
switch (_that) {
case _SavedFile() when $default != null:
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

@optionalTypeArgs TResult map<TResult extends Object?>(TResult Function( _SavedFile value)  $default,){
final _that = this;
switch (_that) {
case _SavedFile():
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

@optionalTypeArgs TResult? mapOrNull<TResult extends Object?>(TResult? Function( _SavedFile value)?  $default,){
final _that = this;
switch (_that) {
case _SavedFile() when $default != null:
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

@optionalTypeArgs TResult maybeWhen<TResult extends Object?>(TResult Function( int id,  int nativeTaskId,  String contentUri,  String displayName,  String title,  String mimeType,  MediaKind kind,  int sizeBytes,  int? durationSec,  String sourceUrl,  String normalisedUrl,  String choiceKey,  String formatLabel,  String? thumbnailPath,  int createdAtMs,  int lastPlayPositionMs)?  $default,{required TResult orElse(),}) {final _that = this;
switch (_that) {
case _SavedFile() when $default != null:
return $default(_that.id,_that.nativeTaskId,_that.contentUri,_that.displayName,_that.title,_that.mimeType,_that.kind,_that.sizeBytes,_that.durationSec,_that.sourceUrl,_that.normalisedUrl,_that.choiceKey,_that.formatLabel,_that.thumbnailPath,_that.createdAtMs,_that.lastPlayPositionMs);case _:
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

@optionalTypeArgs TResult when<TResult extends Object?>(TResult Function( int id,  int nativeTaskId,  String contentUri,  String displayName,  String title,  String mimeType,  MediaKind kind,  int sizeBytes,  int? durationSec,  String sourceUrl,  String normalisedUrl,  String choiceKey,  String formatLabel,  String? thumbnailPath,  int createdAtMs,  int lastPlayPositionMs)  $default,) {final _that = this;
switch (_that) {
case _SavedFile():
return $default(_that.id,_that.nativeTaskId,_that.contentUri,_that.displayName,_that.title,_that.mimeType,_that.kind,_that.sizeBytes,_that.durationSec,_that.sourceUrl,_that.normalisedUrl,_that.choiceKey,_that.formatLabel,_that.thumbnailPath,_that.createdAtMs,_that.lastPlayPositionMs);case _:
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

@optionalTypeArgs TResult? whenOrNull<TResult extends Object?>(TResult? Function( int id,  int nativeTaskId,  String contentUri,  String displayName,  String title,  String mimeType,  MediaKind kind,  int sizeBytes,  int? durationSec,  String sourceUrl,  String normalisedUrl,  String choiceKey,  String formatLabel,  String? thumbnailPath,  int createdAtMs,  int lastPlayPositionMs)?  $default,) {final _that = this;
switch (_that) {
case _SavedFile() when $default != null:
return $default(_that.id,_that.nativeTaskId,_that.contentUri,_that.displayName,_that.title,_that.mimeType,_that.kind,_that.sizeBytes,_that.durationSec,_that.sourceUrl,_that.normalisedUrl,_that.choiceKey,_that.formatLabel,_that.thumbnailPath,_that.createdAtMs,_that.lastPlayPositionMs);case _:
  return null;

}
}

}

/// @nodoc


class _SavedFile implements SavedFile {
  const _SavedFile({required this.id, required this.nativeTaskId, required this.contentUri, required this.displayName, required this.title, required this.mimeType, required this.kind, required this.sizeBytes, this.durationSec, required this.sourceUrl, required this.normalisedUrl, required this.choiceKey, required this.formatLabel, this.thumbnailPath, required this.createdAtMs, this.lastPlayPositionMs = 0});
  

@override final  int id;
@override final  int nativeTaskId;
@override final  String contentUri;
@override final  String displayName;
@override final  String title;
@override final  String mimeType;
@override final  MediaKind kind;
@override final  int sizeBytes;
@override final  int? durationSec;
@override final  String sourceUrl;
@override final  String normalisedUrl;
@override final  String choiceKey;
@override final  String formatLabel;
@override final  String? thumbnailPath;
@override final  int createdAtMs;
@override@JsonKey() final  int lastPlayPositionMs;

/// Create a copy of SavedFile
/// with the given fields replaced by the non-null parameter values.
@override @JsonKey(includeFromJson: false, includeToJson: false)
@pragma('vm:prefer-inline')
_$SavedFileCopyWith<_SavedFile> get copyWith => __$SavedFileCopyWithImpl<_SavedFile>(this, _$identity);



@override
bool operator ==(Object other) {
  return identical(this, other) || (other.runtimeType == runtimeType&&other is _SavedFile&&(identical(other.id, id) || other.id == id)&&(identical(other.nativeTaskId, nativeTaskId) || other.nativeTaskId == nativeTaskId)&&(identical(other.contentUri, contentUri) || other.contentUri == contentUri)&&(identical(other.displayName, displayName) || other.displayName == displayName)&&(identical(other.title, title) || other.title == title)&&(identical(other.mimeType, mimeType) || other.mimeType == mimeType)&&(identical(other.kind, kind) || other.kind == kind)&&(identical(other.sizeBytes, sizeBytes) || other.sizeBytes == sizeBytes)&&(identical(other.durationSec, durationSec) || other.durationSec == durationSec)&&(identical(other.sourceUrl, sourceUrl) || other.sourceUrl == sourceUrl)&&(identical(other.normalisedUrl, normalisedUrl) || other.normalisedUrl == normalisedUrl)&&(identical(other.choiceKey, choiceKey) || other.choiceKey == choiceKey)&&(identical(other.formatLabel, formatLabel) || other.formatLabel == formatLabel)&&(identical(other.thumbnailPath, thumbnailPath) || other.thumbnailPath == thumbnailPath)&&(identical(other.createdAtMs, createdAtMs) || other.createdAtMs == createdAtMs)&&(identical(other.lastPlayPositionMs, lastPlayPositionMs) || other.lastPlayPositionMs == lastPlayPositionMs));
}


@override
int get hashCode => Object.hash(runtimeType,id,nativeTaskId,contentUri,displayName,title,mimeType,kind,sizeBytes,durationSec,sourceUrl,normalisedUrl,choiceKey,formatLabel,thumbnailPath,createdAtMs,lastPlayPositionMs);

@override
String toString() {
  return 'SavedFile(id: $id, nativeTaskId: $nativeTaskId, contentUri: $contentUri, displayName: $displayName, title: $title, mimeType: $mimeType, kind: $kind, sizeBytes: $sizeBytes, durationSec: $durationSec, sourceUrl: $sourceUrl, normalisedUrl: $normalisedUrl, choiceKey: $choiceKey, formatLabel: $formatLabel, thumbnailPath: $thumbnailPath, createdAtMs: $createdAtMs, lastPlayPositionMs: $lastPlayPositionMs)';
}


}

/// @nodoc
abstract mixin class _$SavedFileCopyWith<$Res> implements $SavedFileCopyWith<$Res> {
  factory _$SavedFileCopyWith(_SavedFile value, $Res Function(_SavedFile) _then) = __$SavedFileCopyWithImpl;
@override @useResult
$Res call({
 int id, int nativeTaskId, String contentUri, String displayName, String title, String mimeType, MediaKind kind, int sizeBytes, int? durationSec, String sourceUrl, String normalisedUrl, String choiceKey, String formatLabel, String? thumbnailPath, int createdAtMs, int lastPlayPositionMs
});




}
/// @nodoc
class __$SavedFileCopyWithImpl<$Res>
    implements _$SavedFileCopyWith<$Res> {
  __$SavedFileCopyWithImpl(this._self, this._then);

  final _SavedFile _self;
  final $Res Function(_SavedFile) _then;

/// Create a copy of SavedFile
/// with the given fields replaced by the non-null parameter values.
@override @pragma('vm:prefer-inline') $Res call({Object? id = null,Object? nativeTaskId = null,Object? contentUri = null,Object? displayName = null,Object? title = null,Object? mimeType = null,Object? kind = null,Object? sizeBytes = null,Object? durationSec = freezed,Object? sourceUrl = null,Object? normalisedUrl = null,Object? choiceKey = null,Object? formatLabel = null,Object? thumbnailPath = freezed,Object? createdAtMs = null,Object? lastPlayPositionMs = null,}) {
  return _then(_SavedFile(
id: null == id ? _self.id : id // ignore: cast_nullable_to_non_nullable
as int,nativeTaskId: null == nativeTaskId ? _self.nativeTaskId : nativeTaskId // ignore: cast_nullable_to_non_nullable
as int,contentUri: null == contentUri ? _self.contentUri : contentUri // ignore: cast_nullable_to_non_nullable
as String,displayName: null == displayName ? _self.displayName : displayName // ignore: cast_nullable_to_non_nullable
as String,title: null == title ? _self.title : title // ignore: cast_nullable_to_non_nullable
as String,mimeType: null == mimeType ? _self.mimeType : mimeType // ignore: cast_nullable_to_non_nullable
as String,kind: null == kind ? _self.kind : kind // ignore: cast_nullable_to_non_nullable
as MediaKind,sizeBytes: null == sizeBytes ? _self.sizeBytes : sizeBytes // ignore: cast_nullable_to_non_nullable
as int,durationSec: freezed == durationSec ? _self.durationSec : durationSec // ignore: cast_nullable_to_non_nullable
as int?,sourceUrl: null == sourceUrl ? _self.sourceUrl : sourceUrl // ignore: cast_nullable_to_non_nullable
as String,normalisedUrl: null == normalisedUrl ? _self.normalisedUrl : normalisedUrl // ignore: cast_nullable_to_non_nullable
as String,choiceKey: null == choiceKey ? _self.choiceKey : choiceKey // ignore: cast_nullable_to_non_nullable
as String,formatLabel: null == formatLabel ? _self.formatLabel : formatLabel // ignore: cast_nullable_to_non_nullable
as String,thumbnailPath: freezed == thumbnailPath ? _self.thumbnailPath : thumbnailPath // ignore: cast_nullable_to_non_nullable
as String?,createdAtMs: null == createdAtMs ? _self.createdAtMs : createdAtMs // ignore: cast_nullable_to_non_nullable
as int,lastPlayPositionMs: null == lastPlayPositionMs ? _self.lastPlayPositionMs : lastPlayPositionMs // ignore: cast_nullable_to_non_nullable
as int,
  ));
}


}

/// @nodoc
mixin _$LibraryQuery {

 String get search; LibrarySort get sort; LibraryFilter get filter;
/// Create a copy of LibraryQuery
/// with the given fields replaced by the non-null parameter values.
@JsonKey(includeFromJson: false, includeToJson: false)
@pragma('vm:prefer-inline')
$LibraryQueryCopyWith<LibraryQuery> get copyWith => _$LibraryQueryCopyWithImpl<LibraryQuery>(this as LibraryQuery, _$identity);



@override
bool operator ==(Object other) {
  return identical(this, other) || (other.runtimeType == runtimeType&&other is LibraryQuery&&(identical(other.search, search) || other.search == search)&&(identical(other.sort, sort) || other.sort == sort)&&(identical(other.filter, filter) || other.filter == filter));
}


@override
int get hashCode => Object.hash(runtimeType,search,sort,filter);

@override
String toString() {
  return 'LibraryQuery(search: $search, sort: $sort, filter: $filter)';
}


}

/// @nodoc
abstract mixin class $LibraryQueryCopyWith<$Res>  {
  factory $LibraryQueryCopyWith(LibraryQuery value, $Res Function(LibraryQuery) _then) = _$LibraryQueryCopyWithImpl;
@useResult
$Res call({
 String search, LibrarySort sort, LibraryFilter filter
});




}
/// @nodoc
class _$LibraryQueryCopyWithImpl<$Res>
    implements $LibraryQueryCopyWith<$Res> {
  _$LibraryQueryCopyWithImpl(this._self, this._then);

  final LibraryQuery _self;
  final $Res Function(LibraryQuery) _then;

/// Create a copy of LibraryQuery
/// with the given fields replaced by the non-null parameter values.
@pragma('vm:prefer-inline') @override $Res call({Object? search = null,Object? sort = null,Object? filter = null,}) {
  return _then(_self.copyWith(
search: null == search ? _self.search : search // ignore: cast_nullable_to_non_nullable
as String,sort: null == sort ? _self.sort : sort // ignore: cast_nullable_to_non_nullable
as LibrarySort,filter: null == filter ? _self.filter : filter // ignore: cast_nullable_to_non_nullable
as LibraryFilter,
  ));
}

}


/// Adds pattern-matching-related methods to [LibraryQuery].
extension LibraryQueryPatterns on LibraryQuery {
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

@optionalTypeArgs TResult maybeMap<TResult extends Object?>(TResult Function( _LibraryQuery value)?  $default,{required TResult orElse(),}){
final _that = this;
switch (_that) {
case _LibraryQuery() when $default != null:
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

@optionalTypeArgs TResult map<TResult extends Object?>(TResult Function( _LibraryQuery value)  $default,){
final _that = this;
switch (_that) {
case _LibraryQuery():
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

@optionalTypeArgs TResult? mapOrNull<TResult extends Object?>(TResult? Function( _LibraryQuery value)?  $default,){
final _that = this;
switch (_that) {
case _LibraryQuery() when $default != null:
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

@optionalTypeArgs TResult maybeWhen<TResult extends Object?>(TResult Function( String search,  LibrarySort sort,  LibraryFilter filter)?  $default,{required TResult orElse(),}) {final _that = this;
switch (_that) {
case _LibraryQuery() when $default != null:
return $default(_that.search,_that.sort,_that.filter);case _:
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

@optionalTypeArgs TResult when<TResult extends Object?>(TResult Function( String search,  LibrarySort sort,  LibraryFilter filter)  $default,) {final _that = this;
switch (_that) {
case _LibraryQuery():
return $default(_that.search,_that.sort,_that.filter);case _:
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

@optionalTypeArgs TResult? whenOrNull<TResult extends Object?>(TResult? Function( String search,  LibrarySort sort,  LibraryFilter filter)?  $default,) {final _that = this;
switch (_that) {
case _LibraryQuery() when $default != null:
return $default(_that.search,_that.sort,_that.filter);case _:
  return null;

}
}

}

/// @nodoc


class _LibraryQuery implements LibraryQuery {
  const _LibraryQuery({this.search = '', this.sort = LibrarySort.newest, this.filter = LibraryFilter.all});
  

@override@JsonKey() final  String search;
@override@JsonKey() final  LibrarySort sort;
@override@JsonKey() final  LibraryFilter filter;

/// Create a copy of LibraryQuery
/// with the given fields replaced by the non-null parameter values.
@override @JsonKey(includeFromJson: false, includeToJson: false)
@pragma('vm:prefer-inline')
_$LibraryQueryCopyWith<_LibraryQuery> get copyWith => __$LibraryQueryCopyWithImpl<_LibraryQuery>(this, _$identity);



@override
bool operator ==(Object other) {
  return identical(this, other) || (other.runtimeType == runtimeType&&other is _LibraryQuery&&(identical(other.search, search) || other.search == search)&&(identical(other.sort, sort) || other.sort == sort)&&(identical(other.filter, filter) || other.filter == filter));
}


@override
int get hashCode => Object.hash(runtimeType,search,sort,filter);

@override
String toString() {
  return 'LibraryQuery(search: $search, sort: $sort, filter: $filter)';
}


}

/// @nodoc
abstract mixin class _$LibraryQueryCopyWith<$Res> implements $LibraryQueryCopyWith<$Res> {
  factory _$LibraryQueryCopyWith(_LibraryQuery value, $Res Function(_LibraryQuery) _then) = __$LibraryQueryCopyWithImpl;
@override @useResult
$Res call({
 String search, LibrarySort sort, LibraryFilter filter
});




}
/// @nodoc
class __$LibraryQueryCopyWithImpl<$Res>
    implements _$LibraryQueryCopyWith<$Res> {
  __$LibraryQueryCopyWithImpl(this._self, this._then);

  final _LibraryQuery _self;
  final $Res Function(_LibraryQuery) _then;

/// Create a copy of LibraryQuery
/// with the given fields replaced by the non-null parameter values.
@override @pragma('vm:prefer-inline') $Res call({Object? search = null,Object? sort = null,Object? filter = null,}) {
  return _then(_LibraryQuery(
search: null == search ? _self.search : search // ignore: cast_nullable_to_non_nullable
as String,sort: null == sort ? _self.sort : sort // ignore: cast_nullable_to_non_nullable
as LibrarySort,filter: null == filter ? _self.filter : filter // ignore: cast_nullable_to_non_nullable
as LibraryFilter,
  ));
}


}

// dart format on
