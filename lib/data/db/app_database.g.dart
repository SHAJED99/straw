// GENERATED CODE - DO NOT MODIFY BY HAND

part of 'app_database.dart';

// ignore_for_file: type=lint
class $SavedFilesTable extends SavedFiles
    with TableInfo<$SavedFilesTable, SavedFileRow> {
  @override
  final GeneratedDatabase attachedDatabase;
  final String? _alias;
  $SavedFilesTable(this.attachedDatabase, [this._alias]);
  static const VerificationMeta _idMeta = const VerificationMeta('id');
  @override
  late final GeneratedColumn<int> id = GeneratedColumn<int>(
    'id',
    aliasedName,
    false,
    hasAutoIncrement: true,
    type: DriftSqlType.int,
    requiredDuringInsert: false,
    defaultConstraints: GeneratedColumn.constraintIsAlways(
      'PRIMARY KEY AUTOINCREMENT',
    ),
  );
  static const VerificationMeta _nativeTaskIdMeta = const VerificationMeta(
    'nativeTaskId',
  );
  @override
  late final GeneratedColumn<int> nativeTaskId = GeneratedColumn<int>(
    'native_task_id',
    aliasedName,
    false,
    type: DriftSqlType.int,
    requiredDuringInsert: true,
    defaultConstraints: GeneratedColumn.constraintIsAlways('UNIQUE'),
  );
  static const VerificationMeta _contentUriMeta = const VerificationMeta(
    'contentUri',
  );
  @override
  late final GeneratedColumn<String> contentUri = GeneratedColumn<String>(
    'content_uri',
    aliasedName,
    false,
    type: DriftSqlType.string,
    requiredDuringInsert: true,
    defaultConstraints: GeneratedColumn.constraintIsAlways('UNIQUE'),
  );
  static const VerificationMeta _displayNameMeta = const VerificationMeta(
    'displayName',
  );
  @override
  late final GeneratedColumn<String> displayName = GeneratedColumn<String>(
    'display_name',
    aliasedName,
    false,
    type: DriftSqlType.string,
    requiredDuringInsert: true,
  );
  static const VerificationMeta _titleMeta = const VerificationMeta('title');
  @override
  late final GeneratedColumn<String> title = GeneratedColumn<String>(
    'title',
    aliasedName,
    false,
    type: DriftSqlType.string,
    requiredDuringInsert: true,
  );
  static const VerificationMeta _mimeTypeMeta = const VerificationMeta(
    'mimeType',
  );
  @override
  late final GeneratedColumn<String> mimeType = GeneratedColumn<String>(
    'mime_type',
    aliasedName,
    false,
    type: DriftSqlType.string,
    requiredDuringInsert: true,
  );
  @override
  late final GeneratedColumnWithTypeConverter<MediaKind, int> kind =
      GeneratedColumn<int>(
        'kind',
        aliasedName,
        false,
        type: DriftSqlType.int,
        requiredDuringInsert: true,
      ).withConverter<MediaKind>($SavedFilesTable.$converterkind);
  static const VerificationMeta _sizeBytesMeta = const VerificationMeta(
    'sizeBytes',
  );
  @override
  late final GeneratedColumn<int> sizeBytes = GeneratedColumn<int>(
    'size_bytes',
    aliasedName,
    false,
    type: DriftSqlType.int,
    requiredDuringInsert: true,
  );
  static const VerificationMeta _durationSecMeta = const VerificationMeta(
    'durationSec',
  );
  @override
  late final GeneratedColumn<int> durationSec = GeneratedColumn<int>(
    'duration_sec',
    aliasedName,
    true,
    type: DriftSqlType.int,
    requiredDuringInsert: false,
  );
  static const VerificationMeta _sourceUrlMeta = const VerificationMeta(
    'sourceUrl',
  );
  @override
  late final GeneratedColumn<String> sourceUrl = GeneratedColumn<String>(
    'source_url',
    aliasedName,
    false,
    type: DriftSqlType.string,
    requiredDuringInsert: true,
  );
  static const VerificationMeta _normalisedUrlMeta = const VerificationMeta(
    'normalisedUrl',
  );
  @override
  late final GeneratedColumn<String> normalisedUrl = GeneratedColumn<String>(
    'normalised_url',
    aliasedName,
    false,
    type: DriftSqlType.string,
    requiredDuringInsert: true,
  );
  static const VerificationMeta _choiceKeyMeta = const VerificationMeta(
    'choiceKey',
  );
  @override
  late final GeneratedColumn<String> choiceKey = GeneratedColumn<String>(
    'choice_key',
    aliasedName,
    false,
    type: DriftSqlType.string,
    requiredDuringInsert: true,
  );
  static const VerificationMeta _formatLabelMeta = const VerificationMeta(
    'formatLabel',
  );
  @override
  late final GeneratedColumn<String> formatLabel = GeneratedColumn<String>(
    'format_label',
    aliasedName,
    false,
    type: DriftSqlType.string,
    requiredDuringInsert: true,
  );
  static const VerificationMeta _thumbnailPathMeta = const VerificationMeta(
    'thumbnailPath',
  );
  @override
  late final GeneratedColumn<String> thumbnailPath = GeneratedColumn<String>(
    'thumbnail_path',
    aliasedName,
    true,
    type: DriftSqlType.string,
    requiredDuringInsert: false,
  );
  static const VerificationMeta _createdAtMsMeta = const VerificationMeta(
    'createdAtMs',
  );
  @override
  late final GeneratedColumn<int> createdAtMs = GeneratedColumn<int>(
    'created_at_ms',
    aliasedName,
    false,
    type: DriftSqlType.int,
    requiredDuringInsert: true,
  );
  static const VerificationMeta _lastPlayPositionMsMeta =
      const VerificationMeta('lastPlayPositionMs');
  @override
  late final GeneratedColumn<int> lastPlayPositionMs = GeneratedColumn<int>(
    'last_play_position_ms',
    aliasedName,
    false,
    type: DriftSqlType.int,
    requiredDuringInsert: false,
    defaultValue: const Constant(0),
  );
  @override
  List<GeneratedColumn> get $columns => [
    id,
    nativeTaskId,
    contentUri,
    displayName,
    title,
    mimeType,
    kind,
    sizeBytes,
    durationSec,
    sourceUrl,
    normalisedUrl,
    choiceKey,
    formatLabel,
    thumbnailPath,
    createdAtMs,
    lastPlayPositionMs,
  ];
  @override
  String get aliasedName => _alias ?? actualTableName;
  @override
  String get actualTableName => $name;
  static const String $name = 'saved_files';
  @override
  VerificationContext validateIntegrity(
    Insertable<SavedFileRow> instance, {
    bool isInserting = false,
  }) {
    final context = VerificationContext();
    final data = instance.toColumns(true);
    if (data.containsKey('id')) {
      context.handle(_idMeta, id.isAcceptableOrUnknown(data['id']!, _idMeta));
    }
    if (data.containsKey('native_task_id')) {
      context.handle(
        _nativeTaskIdMeta,
        nativeTaskId.isAcceptableOrUnknown(
          data['native_task_id']!,
          _nativeTaskIdMeta,
        ),
      );
    } else if (isInserting) {
      context.missing(_nativeTaskIdMeta);
    }
    if (data.containsKey('content_uri')) {
      context.handle(
        _contentUriMeta,
        contentUri.isAcceptableOrUnknown(data['content_uri']!, _contentUriMeta),
      );
    } else if (isInserting) {
      context.missing(_contentUriMeta);
    }
    if (data.containsKey('display_name')) {
      context.handle(
        _displayNameMeta,
        displayName.isAcceptableOrUnknown(
          data['display_name']!,
          _displayNameMeta,
        ),
      );
    } else if (isInserting) {
      context.missing(_displayNameMeta);
    }
    if (data.containsKey('title')) {
      context.handle(
        _titleMeta,
        title.isAcceptableOrUnknown(data['title']!, _titleMeta),
      );
    } else if (isInserting) {
      context.missing(_titleMeta);
    }
    if (data.containsKey('mime_type')) {
      context.handle(
        _mimeTypeMeta,
        mimeType.isAcceptableOrUnknown(data['mime_type']!, _mimeTypeMeta),
      );
    } else if (isInserting) {
      context.missing(_mimeTypeMeta);
    }
    if (data.containsKey('size_bytes')) {
      context.handle(
        _sizeBytesMeta,
        sizeBytes.isAcceptableOrUnknown(data['size_bytes']!, _sizeBytesMeta),
      );
    } else if (isInserting) {
      context.missing(_sizeBytesMeta);
    }
    if (data.containsKey('duration_sec')) {
      context.handle(
        _durationSecMeta,
        durationSec.isAcceptableOrUnknown(
          data['duration_sec']!,
          _durationSecMeta,
        ),
      );
    }
    if (data.containsKey('source_url')) {
      context.handle(
        _sourceUrlMeta,
        sourceUrl.isAcceptableOrUnknown(data['source_url']!, _sourceUrlMeta),
      );
    } else if (isInserting) {
      context.missing(_sourceUrlMeta);
    }
    if (data.containsKey('normalised_url')) {
      context.handle(
        _normalisedUrlMeta,
        normalisedUrl.isAcceptableOrUnknown(
          data['normalised_url']!,
          _normalisedUrlMeta,
        ),
      );
    } else if (isInserting) {
      context.missing(_normalisedUrlMeta);
    }
    if (data.containsKey('choice_key')) {
      context.handle(
        _choiceKeyMeta,
        choiceKey.isAcceptableOrUnknown(data['choice_key']!, _choiceKeyMeta),
      );
    } else if (isInserting) {
      context.missing(_choiceKeyMeta);
    }
    if (data.containsKey('format_label')) {
      context.handle(
        _formatLabelMeta,
        formatLabel.isAcceptableOrUnknown(
          data['format_label']!,
          _formatLabelMeta,
        ),
      );
    } else if (isInserting) {
      context.missing(_formatLabelMeta);
    }
    if (data.containsKey('thumbnail_path')) {
      context.handle(
        _thumbnailPathMeta,
        thumbnailPath.isAcceptableOrUnknown(
          data['thumbnail_path']!,
          _thumbnailPathMeta,
        ),
      );
    }
    if (data.containsKey('created_at_ms')) {
      context.handle(
        _createdAtMsMeta,
        createdAtMs.isAcceptableOrUnknown(
          data['created_at_ms']!,
          _createdAtMsMeta,
        ),
      );
    } else if (isInserting) {
      context.missing(_createdAtMsMeta);
    }
    if (data.containsKey('last_play_position_ms')) {
      context.handle(
        _lastPlayPositionMsMeta,
        lastPlayPositionMs.isAcceptableOrUnknown(
          data['last_play_position_ms']!,
          _lastPlayPositionMsMeta,
        ),
      );
    }
    return context;
  }

  @override
  Set<GeneratedColumn> get $primaryKey => {id};
  @override
  SavedFileRow map(Map<String, dynamic> data, {String? tablePrefix}) {
    final effectivePrefix = tablePrefix != null ? '$tablePrefix.' : '';
    return SavedFileRow(
      id: attachedDatabase.typeMapping.read(
        DriftSqlType.int,
        data['${effectivePrefix}id'],
      )!,
      nativeTaskId: attachedDatabase.typeMapping.read(
        DriftSqlType.int,
        data['${effectivePrefix}native_task_id'],
      )!,
      contentUri: attachedDatabase.typeMapping.read(
        DriftSqlType.string,
        data['${effectivePrefix}content_uri'],
      )!,
      displayName: attachedDatabase.typeMapping.read(
        DriftSqlType.string,
        data['${effectivePrefix}display_name'],
      )!,
      title: attachedDatabase.typeMapping.read(
        DriftSqlType.string,
        data['${effectivePrefix}title'],
      )!,
      mimeType: attachedDatabase.typeMapping.read(
        DriftSqlType.string,
        data['${effectivePrefix}mime_type'],
      )!,
      kind: $SavedFilesTable.$converterkind.fromSql(
        attachedDatabase.typeMapping.read(
          DriftSqlType.int,
          data['${effectivePrefix}kind'],
        )!,
      ),
      sizeBytes: attachedDatabase.typeMapping.read(
        DriftSqlType.int,
        data['${effectivePrefix}size_bytes'],
      )!,
      durationSec: attachedDatabase.typeMapping.read(
        DriftSqlType.int,
        data['${effectivePrefix}duration_sec'],
      ),
      sourceUrl: attachedDatabase.typeMapping.read(
        DriftSqlType.string,
        data['${effectivePrefix}source_url'],
      )!,
      normalisedUrl: attachedDatabase.typeMapping.read(
        DriftSqlType.string,
        data['${effectivePrefix}normalised_url'],
      )!,
      choiceKey: attachedDatabase.typeMapping.read(
        DriftSqlType.string,
        data['${effectivePrefix}choice_key'],
      )!,
      formatLabel: attachedDatabase.typeMapping.read(
        DriftSqlType.string,
        data['${effectivePrefix}format_label'],
      )!,
      thumbnailPath: attachedDatabase.typeMapping.read(
        DriftSqlType.string,
        data['${effectivePrefix}thumbnail_path'],
      ),
      createdAtMs: attachedDatabase.typeMapping.read(
        DriftSqlType.int,
        data['${effectivePrefix}created_at_ms'],
      )!,
      lastPlayPositionMs: attachedDatabase.typeMapping.read(
        DriftSqlType.int,
        data['${effectivePrefix}last_play_position_ms'],
      )!,
    );
  }

  @override
  $SavedFilesTable createAlias(String alias) {
    return $SavedFilesTable(attachedDatabase, alias);
  }

  static JsonTypeConverter2<MediaKind, int, int> $converterkind =
      const EnumIndexConverter<MediaKind>(MediaKind.values);
}

class SavedFileRow extends DataClass implements Insertable<SavedFileRow> {
  final int id;
  final int nativeTaskId;
  final String contentUri;
  final String displayName;
  final String title;
  final String mimeType;
  final MediaKind kind;
  final int sizeBytes;
  final int? durationSec;
  final String sourceUrl;
  final String normalisedUrl;
  final String choiceKey;
  final String formatLabel;
  final String? thumbnailPath;
  final int createdAtMs;
  final int lastPlayPositionMs;
  const SavedFileRow({
    required this.id,
    required this.nativeTaskId,
    required this.contentUri,
    required this.displayName,
    required this.title,
    required this.mimeType,
    required this.kind,
    required this.sizeBytes,
    this.durationSec,
    required this.sourceUrl,
    required this.normalisedUrl,
    required this.choiceKey,
    required this.formatLabel,
    this.thumbnailPath,
    required this.createdAtMs,
    required this.lastPlayPositionMs,
  });
  @override
  Map<String, Expression> toColumns(bool nullToAbsent) {
    final map = <String, Expression>{};
    map['id'] = Variable<int>(id);
    map['native_task_id'] = Variable<int>(nativeTaskId);
    map['content_uri'] = Variable<String>(contentUri);
    map['display_name'] = Variable<String>(displayName);
    map['title'] = Variable<String>(title);
    map['mime_type'] = Variable<String>(mimeType);
    {
      map['kind'] = Variable<int>($SavedFilesTable.$converterkind.toSql(kind));
    }
    map['size_bytes'] = Variable<int>(sizeBytes);
    if (!nullToAbsent || durationSec != null) {
      map['duration_sec'] = Variable<int>(durationSec);
    }
    map['source_url'] = Variable<String>(sourceUrl);
    map['normalised_url'] = Variable<String>(normalisedUrl);
    map['choice_key'] = Variable<String>(choiceKey);
    map['format_label'] = Variable<String>(formatLabel);
    if (!nullToAbsent || thumbnailPath != null) {
      map['thumbnail_path'] = Variable<String>(thumbnailPath);
    }
    map['created_at_ms'] = Variable<int>(createdAtMs);
    map['last_play_position_ms'] = Variable<int>(lastPlayPositionMs);
    return map;
  }

  SavedFilesCompanion toCompanion(bool nullToAbsent) {
    return SavedFilesCompanion(
      id: Value(id),
      nativeTaskId: Value(nativeTaskId),
      contentUri: Value(contentUri),
      displayName: Value(displayName),
      title: Value(title),
      mimeType: Value(mimeType),
      kind: Value(kind),
      sizeBytes: Value(sizeBytes),
      durationSec: durationSec == null && nullToAbsent
          ? const Value.absent()
          : Value(durationSec),
      sourceUrl: Value(sourceUrl),
      normalisedUrl: Value(normalisedUrl),
      choiceKey: Value(choiceKey),
      formatLabel: Value(formatLabel),
      thumbnailPath: thumbnailPath == null && nullToAbsent
          ? const Value.absent()
          : Value(thumbnailPath),
      createdAtMs: Value(createdAtMs),
      lastPlayPositionMs: Value(lastPlayPositionMs),
    );
  }

  factory SavedFileRow.fromJson(
    Map<String, dynamic> json, {
    ValueSerializer? serializer,
  }) {
    serializer ??= driftRuntimeOptions.defaultSerializer;
    return SavedFileRow(
      id: serializer.fromJson<int>(json['id']),
      nativeTaskId: serializer.fromJson<int>(json['nativeTaskId']),
      contentUri: serializer.fromJson<String>(json['contentUri']),
      displayName: serializer.fromJson<String>(json['displayName']),
      title: serializer.fromJson<String>(json['title']),
      mimeType: serializer.fromJson<String>(json['mimeType']),
      kind: $SavedFilesTable.$converterkind.fromJson(
        serializer.fromJson<int>(json['kind']),
      ),
      sizeBytes: serializer.fromJson<int>(json['sizeBytes']),
      durationSec: serializer.fromJson<int?>(json['durationSec']),
      sourceUrl: serializer.fromJson<String>(json['sourceUrl']),
      normalisedUrl: serializer.fromJson<String>(json['normalisedUrl']),
      choiceKey: serializer.fromJson<String>(json['choiceKey']),
      formatLabel: serializer.fromJson<String>(json['formatLabel']),
      thumbnailPath: serializer.fromJson<String?>(json['thumbnailPath']),
      createdAtMs: serializer.fromJson<int>(json['createdAtMs']),
      lastPlayPositionMs: serializer.fromJson<int>(json['lastPlayPositionMs']),
    );
  }
  @override
  Map<String, dynamic> toJson({ValueSerializer? serializer}) {
    serializer ??= driftRuntimeOptions.defaultSerializer;
    return <String, dynamic>{
      'id': serializer.toJson<int>(id),
      'nativeTaskId': serializer.toJson<int>(nativeTaskId),
      'contentUri': serializer.toJson<String>(contentUri),
      'displayName': serializer.toJson<String>(displayName),
      'title': serializer.toJson<String>(title),
      'mimeType': serializer.toJson<String>(mimeType),
      'kind': serializer.toJson<int>(
        $SavedFilesTable.$converterkind.toJson(kind),
      ),
      'sizeBytes': serializer.toJson<int>(sizeBytes),
      'durationSec': serializer.toJson<int?>(durationSec),
      'sourceUrl': serializer.toJson<String>(sourceUrl),
      'normalisedUrl': serializer.toJson<String>(normalisedUrl),
      'choiceKey': serializer.toJson<String>(choiceKey),
      'formatLabel': serializer.toJson<String>(formatLabel),
      'thumbnailPath': serializer.toJson<String?>(thumbnailPath),
      'createdAtMs': serializer.toJson<int>(createdAtMs),
      'lastPlayPositionMs': serializer.toJson<int>(lastPlayPositionMs),
    };
  }

  SavedFileRow copyWith({
    int? id,
    int? nativeTaskId,
    String? contentUri,
    String? displayName,
    String? title,
    String? mimeType,
    MediaKind? kind,
    int? sizeBytes,
    Value<int?> durationSec = const Value.absent(),
    String? sourceUrl,
    String? normalisedUrl,
    String? choiceKey,
    String? formatLabel,
    Value<String?> thumbnailPath = const Value.absent(),
    int? createdAtMs,
    int? lastPlayPositionMs,
  }) => SavedFileRow(
    id: id ?? this.id,
    nativeTaskId: nativeTaskId ?? this.nativeTaskId,
    contentUri: contentUri ?? this.contentUri,
    displayName: displayName ?? this.displayName,
    title: title ?? this.title,
    mimeType: mimeType ?? this.mimeType,
    kind: kind ?? this.kind,
    sizeBytes: sizeBytes ?? this.sizeBytes,
    durationSec: durationSec.present ? durationSec.value : this.durationSec,
    sourceUrl: sourceUrl ?? this.sourceUrl,
    normalisedUrl: normalisedUrl ?? this.normalisedUrl,
    choiceKey: choiceKey ?? this.choiceKey,
    formatLabel: formatLabel ?? this.formatLabel,
    thumbnailPath: thumbnailPath.present
        ? thumbnailPath.value
        : this.thumbnailPath,
    createdAtMs: createdAtMs ?? this.createdAtMs,
    lastPlayPositionMs: lastPlayPositionMs ?? this.lastPlayPositionMs,
  );
  SavedFileRow copyWithCompanion(SavedFilesCompanion data) {
    return SavedFileRow(
      id: data.id.present ? data.id.value : this.id,
      nativeTaskId: data.nativeTaskId.present
          ? data.nativeTaskId.value
          : this.nativeTaskId,
      contentUri: data.contentUri.present
          ? data.contentUri.value
          : this.contentUri,
      displayName: data.displayName.present
          ? data.displayName.value
          : this.displayName,
      title: data.title.present ? data.title.value : this.title,
      mimeType: data.mimeType.present ? data.mimeType.value : this.mimeType,
      kind: data.kind.present ? data.kind.value : this.kind,
      sizeBytes: data.sizeBytes.present ? data.sizeBytes.value : this.sizeBytes,
      durationSec: data.durationSec.present
          ? data.durationSec.value
          : this.durationSec,
      sourceUrl: data.sourceUrl.present ? data.sourceUrl.value : this.sourceUrl,
      normalisedUrl: data.normalisedUrl.present
          ? data.normalisedUrl.value
          : this.normalisedUrl,
      choiceKey: data.choiceKey.present ? data.choiceKey.value : this.choiceKey,
      formatLabel: data.formatLabel.present
          ? data.formatLabel.value
          : this.formatLabel,
      thumbnailPath: data.thumbnailPath.present
          ? data.thumbnailPath.value
          : this.thumbnailPath,
      createdAtMs: data.createdAtMs.present
          ? data.createdAtMs.value
          : this.createdAtMs,
      lastPlayPositionMs: data.lastPlayPositionMs.present
          ? data.lastPlayPositionMs.value
          : this.lastPlayPositionMs,
    );
  }

  @override
  String toString() {
    return (StringBuffer('SavedFileRow(')
          ..write('id: $id, ')
          ..write('nativeTaskId: $nativeTaskId, ')
          ..write('contentUri: $contentUri, ')
          ..write('displayName: $displayName, ')
          ..write('title: $title, ')
          ..write('mimeType: $mimeType, ')
          ..write('kind: $kind, ')
          ..write('sizeBytes: $sizeBytes, ')
          ..write('durationSec: $durationSec, ')
          ..write('sourceUrl: $sourceUrl, ')
          ..write('normalisedUrl: $normalisedUrl, ')
          ..write('choiceKey: $choiceKey, ')
          ..write('formatLabel: $formatLabel, ')
          ..write('thumbnailPath: $thumbnailPath, ')
          ..write('createdAtMs: $createdAtMs, ')
          ..write('lastPlayPositionMs: $lastPlayPositionMs')
          ..write(')'))
        .toString();
  }

  @override
  int get hashCode => Object.hash(
    id,
    nativeTaskId,
    contentUri,
    displayName,
    title,
    mimeType,
    kind,
    sizeBytes,
    durationSec,
    sourceUrl,
    normalisedUrl,
    choiceKey,
    formatLabel,
    thumbnailPath,
    createdAtMs,
    lastPlayPositionMs,
  );
  @override
  bool operator ==(Object other) =>
      identical(this, other) ||
      (other is SavedFileRow &&
          other.id == this.id &&
          other.nativeTaskId == this.nativeTaskId &&
          other.contentUri == this.contentUri &&
          other.displayName == this.displayName &&
          other.title == this.title &&
          other.mimeType == this.mimeType &&
          other.kind == this.kind &&
          other.sizeBytes == this.sizeBytes &&
          other.durationSec == this.durationSec &&
          other.sourceUrl == this.sourceUrl &&
          other.normalisedUrl == this.normalisedUrl &&
          other.choiceKey == this.choiceKey &&
          other.formatLabel == this.formatLabel &&
          other.thumbnailPath == this.thumbnailPath &&
          other.createdAtMs == this.createdAtMs &&
          other.lastPlayPositionMs == this.lastPlayPositionMs);
}

class SavedFilesCompanion extends UpdateCompanion<SavedFileRow> {
  final Value<int> id;
  final Value<int> nativeTaskId;
  final Value<String> contentUri;
  final Value<String> displayName;
  final Value<String> title;
  final Value<String> mimeType;
  final Value<MediaKind> kind;
  final Value<int> sizeBytes;
  final Value<int?> durationSec;
  final Value<String> sourceUrl;
  final Value<String> normalisedUrl;
  final Value<String> choiceKey;
  final Value<String> formatLabel;
  final Value<String?> thumbnailPath;
  final Value<int> createdAtMs;
  final Value<int> lastPlayPositionMs;
  const SavedFilesCompanion({
    this.id = const Value.absent(),
    this.nativeTaskId = const Value.absent(),
    this.contentUri = const Value.absent(),
    this.displayName = const Value.absent(),
    this.title = const Value.absent(),
    this.mimeType = const Value.absent(),
    this.kind = const Value.absent(),
    this.sizeBytes = const Value.absent(),
    this.durationSec = const Value.absent(),
    this.sourceUrl = const Value.absent(),
    this.normalisedUrl = const Value.absent(),
    this.choiceKey = const Value.absent(),
    this.formatLabel = const Value.absent(),
    this.thumbnailPath = const Value.absent(),
    this.createdAtMs = const Value.absent(),
    this.lastPlayPositionMs = const Value.absent(),
  });
  SavedFilesCompanion.insert({
    this.id = const Value.absent(),
    required int nativeTaskId,
    required String contentUri,
    required String displayName,
    required String title,
    required String mimeType,
    required MediaKind kind,
    required int sizeBytes,
    this.durationSec = const Value.absent(),
    required String sourceUrl,
    required String normalisedUrl,
    required String choiceKey,
    required String formatLabel,
    this.thumbnailPath = const Value.absent(),
    required int createdAtMs,
    this.lastPlayPositionMs = const Value.absent(),
  }) : nativeTaskId = Value(nativeTaskId),
       contentUri = Value(contentUri),
       displayName = Value(displayName),
       title = Value(title),
       mimeType = Value(mimeType),
       kind = Value(kind),
       sizeBytes = Value(sizeBytes),
       sourceUrl = Value(sourceUrl),
       normalisedUrl = Value(normalisedUrl),
       choiceKey = Value(choiceKey),
       formatLabel = Value(formatLabel),
       createdAtMs = Value(createdAtMs);
  static Insertable<SavedFileRow> custom({
    Expression<int>? id,
    Expression<int>? nativeTaskId,
    Expression<String>? contentUri,
    Expression<String>? displayName,
    Expression<String>? title,
    Expression<String>? mimeType,
    Expression<int>? kind,
    Expression<int>? sizeBytes,
    Expression<int>? durationSec,
    Expression<String>? sourceUrl,
    Expression<String>? normalisedUrl,
    Expression<String>? choiceKey,
    Expression<String>? formatLabel,
    Expression<String>? thumbnailPath,
    Expression<int>? createdAtMs,
    Expression<int>? lastPlayPositionMs,
  }) {
    return RawValuesInsertable({
      if (id != null) 'id': id,
      if (nativeTaskId != null) 'native_task_id': nativeTaskId,
      if (contentUri != null) 'content_uri': contentUri,
      if (displayName != null) 'display_name': displayName,
      if (title != null) 'title': title,
      if (mimeType != null) 'mime_type': mimeType,
      if (kind != null) 'kind': kind,
      if (sizeBytes != null) 'size_bytes': sizeBytes,
      if (durationSec != null) 'duration_sec': durationSec,
      if (sourceUrl != null) 'source_url': sourceUrl,
      if (normalisedUrl != null) 'normalised_url': normalisedUrl,
      if (choiceKey != null) 'choice_key': choiceKey,
      if (formatLabel != null) 'format_label': formatLabel,
      if (thumbnailPath != null) 'thumbnail_path': thumbnailPath,
      if (createdAtMs != null) 'created_at_ms': createdAtMs,
      if (lastPlayPositionMs != null)
        'last_play_position_ms': lastPlayPositionMs,
    });
  }

  SavedFilesCompanion copyWith({
    Value<int>? id,
    Value<int>? nativeTaskId,
    Value<String>? contentUri,
    Value<String>? displayName,
    Value<String>? title,
    Value<String>? mimeType,
    Value<MediaKind>? kind,
    Value<int>? sizeBytes,
    Value<int?>? durationSec,
    Value<String>? sourceUrl,
    Value<String>? normalisedUrl,
    Value<String>? choiceKey,
    Value<String>? formatLabel,
    Value<String?>? thumbnailPath,
    Value<int>? createdAtMs,
    Value<int>? lastPlayPositionMs,
  }) {
    return SavedFilesCompanion(
      id: id ?? this.id,
      nativeTaskId: nativeTaskId ?? this.nativeTaskId,
      contentUri: contentUri ?? this.contentUri,
      displayName: displayName ?? this.displayName,
      title: title ?? this.title,
      mimeType: mimeType ?? this.mimeType,
      kind: kind ?? this.kind,
      sizeBytes: sizeBytes ?? this.sizeBytes,
      durationSec: durationSec ?? this.durationSec,
      sourceUrl: sourceUrl ?? this.sourceUrl,
      normalisedUrl: normalisedUrl ?? this.normalisedUrl,
      choiceKey: choiceKey ?? this.choiceKey,
      formatLabel: formatLabel ?? this.formatLabel,
      thumbnailPath: thumbnailPath ?? this.thumbnailPath,
      createdAtMs: createdAtMs ?? this.createdAtMs,
      lastPlayPositionMs: lastPlayPositionMs ?? this.lastPlayPositionMs,
    );
  }

  @override
  Map<String, Expression> toColumns(bool nullToAbsent) {
    final map = <String, Expression>{};
    if (id.present) {
      map['id'] = Variable<int>(id.value);
    }
    if (nativeTaskId.present) {
      map['native_task_id'] = Variable<int>(nativeTaskId.value);
    }
    if (contentUri.present) {
      map['content_uri'] = Variable<String>(contentUri.value);
    }
    if (displayName.present) {
      map['display_name'] = Variable<String>(displayName.value);
    }
    if (title.present) {
      map['title'] = Variable<String>(title.value);
    }
    if (mimeType.present) {
      map['mime_type'] = Variable<String>(mimeType.value);
    }
    if (kind.present) {
      map['kind'] = Variable<int>(
        $SavedFilesTable.$converterkind.toSql(kind.value),
      );
    }
    if (sizeBytes.present) {
      map['size_bytes'] = Variable<int>(sizeBytes.value);
    }
    if (durationSec.present) {
      map['duration_sec'] = Variable<int>(durationSec.value);
    }
    if (sourceUrl.present) {
      map['source_url'] = Variable<String>(sourceUrl.value);
    }
    if (normalisedUrl.present) {
      map['normalised_url'] = Variable<String>(normalisedUrl.value);
    }
    if (choiceKey.present) {
      map['choice_key'] = Variable<String>(choiceKey.value);
    }
    if (formatLabel.present) {
      map['format_label'] = Variable<String>(formatLabel.value);
    }
    if (thumbnailPath.present) {
      map['thumbnail_path'] = Variable<String>(thumbnailPath.value);
    }
    if (createdAtMs.present) {
      map['created_at_ms'] = Variable<int>(createdAtMs.value);
    }
    if (lastPlayPositionMs.present) {
      map['last_play_position_ms'] = Variable<int>(lastPlayPositionMs.value);
    }
    return map;
  }

  @override
  String toString() {
    return (StringBuffer('SavedFilesCompanion(')
          ..write('id: $id, ')
          ..write('nativeTaskId: $nativeTaskId, ')
          ..write('contentUri: $contentUri, ')
          ..write('displayName: $displayName, ')
          ..write('title: $title, ')
          ..write('mimeType: $mimeType, ')
          ..write('kind: $kind, ')
          ..write('sizeBytes: $sizeBytes, ')
          ..write('durationSec: $durationSec, ')
          ..write('sourceUrl: $sourceUrl, ')
          ..write('normalisedUrl: $normalisedUrl, ')
          ..write('choiceKey: $choiceKey, ')
          ..write('formatLabel: $formatLabel, ')
          ..write('thumbnailPath: $thumbnailPath, ')
          ..write('createdAtMs: $createdAtMs, ')
          ..write('lastPlayPositionMs: $lastPlayPositionMs')
          ..write(')'))
        .toString();
  }
}

class $SettingsEntriesTable extends SettingsEntries
    with TableInfo<$SettingsEntriesTable, SettingsEntry> {
  @override
  final GeneratedDatabase attachedDatabase;
  final String? _alias;
  $SettingsEntriesTable(this.attachedDatabase, [this._alias]);
  static const VerificationMeta _keyMeta = const VerificationMeta('key');
  @override
  late final GeneratedColumn<String> key = GeneratedColumn<String>(
    'key',
    aliasedName,
    false,
    type: DriftSqlType.string,
    requiredDuringInsert: true,
  );
  static const VerificationMeta _valueMeta = const VerificationMeta('value');
  @override
  late final GeneratedColumn<String> value = GeneratedColumn<String>(
    'value',
    aliasedName,
    false,
    type: DriftSqlType.string,
    requiredDuringInsert: true,
  );
  @override
  List<GeneratedColumn> get $columns => [key, value];
  @override
  String get aliasedName => _alias ?? actualTableName;
  @override
  String get actualTableName => $name;
  static const String $name = 'settings_entries';
  @override
  VerificationContext validateIntegrity(
    Insertable<SettingsEntry> instance, {
    bool isInserting = false,
  }) {
    final context = VerificationContext();
    final data = instance.toColumns(true);
    if (data.containsKey('key')) {
      context.handle(
        _keyMeta,
        key.isAcceptableOrUnknown(data['key']!, _keyMeta),
      );
    } else if (isInserting) {
      context.missing(_keyMeta);
    }
    if (data.containsKey('value')) {
      context.handle(
        _valueMeta,
        value.isAcceptableOrUnknown(data['value']!, _valueMeta),
      );
    } else if (isInserting) {
      context.missing(_valueMeta);
    }
    return context;
  }

  @override
  Set<GeneratedColumn> get $primaryKey => {key};
  @override
  SettingsEntry map(Map<String, dynamic> data, {String? tablePrefix}) {
    final effectivePrefix = tablePrefix != null ? '$tablePrefix.' : '';
    return SettingsEntry(
      key: attachedDatabase.typeMapping.read(
        DriftSqlType.string,
        data['${effectivePrefix}key'],
      )!,
      value: attachedDatabase.typeMapping.read(
        DriftSqlType.string,
        data['${effectivePrefix}value'],
      )!,
    );
  }

  @override
  $SettingsEntriesTable createAlias(String alias) {
    return $SettingsEntriesTable(attachedDatabase, alias);
  }
}

class SettingsEntry extends DataClass implements Insertable<SettingsEntry> {
  final String key;
  final String value;
  const SettingsEntry({required this.key, required this.value});
  @override
  Map<String, Expression> toColumns(bool nullToAbsent) {
    final map = <String, Expression>{};
    map['key'] = Variable<String>(key);
    map['value'] = Variable<String>(value);
    return map;
  }

  SettingsEntriesCompanion toCompanion(bool nullToAbsent) {
    return SettingsEntriesCompanion(key: Value(key), value: Value(value));
  }

  factory SettingsEntry.fromJson(
    Map<String, dynamic> json, {
    ValueSerializer? serializer,
  }) {
    serializer ??= driftRuntimeOptions.defaultSerializer;
    return SettingsEntry(
      key: serializer.fromJson<String>(json['key']),
      value: serializer.fromJson<String>(json['value']),
    );
  }
  @override
  Map<String, dynamic> toJson({ValueSerializer? serializer}) {
    serializer ??= driftRuntimeOptions.defaultSerializer;
    return <String, dynamic>{
      'key': serializer.toJson<String>(key),
      'value': serializer.toJson<String>(value),
    };
  }

  SettingsEntry copyWith({String? key, String? value}) =>
      SettingsEntry(key: key ?? this.key, value: value ?? this.value);
  SettingsEntry copyWithCompanion(SettingsEntriesCompanion data) {
    return SettingsEntry(
      key: data.key.present ? data.key.value : this.key,
      value: data.value.present ? data.value.value : this.value,
    );
  }

  @override
  String toString() {
    return (StringBuffer('SettingsEntry(')
          ..write('key: $key, ')
          ..write('value: $value')
          ..write(')'))
        .toString();
  }

  @override
  int get hashCode => Object.hash(key, value);
  @override
  bool operator ==(Object other) =>
      identical(this, other) ||
      (other is SettingsEntry &&
          other.key == this.key &&
          other.value == this.value);
}

class SettingsEntriesCompanion extends UpdateCompanion<SettingsEntry> {
  final Value<String> key;
  final Value<String> value;
  final Value<int> rowid;
  const SettingsEntriesCompanion({
    this.key = const Value.absent(),
    this.value = const Value.absent(),
    this.rowid = const Value.absent(),
  });
  SettingsEntriesCompanion.insert({
    required String key,
    required String value,
    this.rowid = const Value.absent(),
  }) : key = Value(key),
       value = Value(value);
  static Insertable<SettingsEntry> custom({
    Expression<String>? key,
    Expression<String>? value,
    Expression<int>? rowid,
  }) {
    return RawValuesInsertable({
      if (key != null) 'key': key,
      if (value != null) 'value': value,
      if (rowid != null) 'rowid': rowid,
    });
  }

  SettingsEntriesCompanion copyWith({
    Value<String>? key,
    Value<String>? value,
    Value<int>? rowid,
  }) {
    return SettingsEntriesCompanion(
      key: key ?? this.key,
      value: value ?? this.value,
      rowid: rowid ?? this.rowid,
    );
  }

  @override
  Map<String, Expression> toColumns(bool nullToAbsent) {
    final map = <String, Expression>{};
    if (key.present) {
      map['key'] = Variable<String>(key.value);
    }
    if (value.present) {
      map['value'] = Variable<String>(value.value);
    }
    if (rowid.present) {
      map['rowid'] = Variable<int>(rowid.value);
    }
    return map;
  }

  @override
  String toString() {
    return (StringBuffer('SettingsEntriesCompanion(')
          ..write('key: $key, ')
          ..write('value: $value, ')
          ..write('rowid: $rowid')
          ..write(')'))
        .toString();
  }
}

class $AppUpdateStateTable extends AppUpdateState
    with TableInfo<$AppUpdateStateTable, AppUpdateStateRow> {
  @override
  final GeneratedDatabase attachedDatabase;
  final String? _alias;
  $AppUpdateStateTable(this.attachedDatabase, [this._alias]);
  static const VerificationMeta _idMeta = const VerificationMeta('id');
  @override
  late final GeneratedColumn<int> id = GeneratedColumn<int>(
    'id',
    aliasedName,
    false,
    type: DriftSqlType.int,
    requiredDuringInsert: false,
    defaultValue: const Constant(1),
  );
  static const VerificationMeta _latestVersionMeta = const VerificationMeta(
    'latestVersion',
  );
  @override
  late final GeneratedColumn<String> latestVersion = GeneratedColumn<String>(
    'latest_version',
    aliasedName,
    true,
    type: DriftSqlType.string,
    requiredDuringInsert: false,
  );
  static const VerificationMeta _releaseNotesMeta = const VerificationMeta(
    'releaseNotes',
  );
  @override
  late final GeneratedColumn<String> releaseNotes = GeneratedColumn<String>(
    'release_notes',
    aliasedName,
    true,
    type: DriftSqlType.string,
    requiredDuringInsert: false,
  );
  static const VerificationMeta _releaseUrlMeta = const VerificationMeta(
    'releaseUrl',
  );
  @override
  late final GeneratedColumn<String> releaseUrl = GeneratedColumn<String>(
    'release_url',
    aliasedName,
    true,
    type: DriftSqlType.string,
    requiredDuringInsert: false,
  );
  static const VerificationMeta _apkUrlMeta = const VerificationMeta('apkUrl');
  @override
  late final GeneratedColumn<String> apkUrl = GeneratedColumn<String>(
    'apk_url',
    aliasedName,
    true,
    type: DriftSqlType.string,
    requiredDuringInsert: false,
  );
  static const VerificationMeta _apkSha256Meta = const VerificationMeta(
    'apkSha256',
  );
  @override
  late final GeneratedColumn<String> apkSha256 = GeneratedColumn<String>(
    'apk_sha256',
    aliasedName,
    true,
    type: DriftSqlType.string,
    requiredDuringInsert: false,
  );
  static const VerificationMeta _lastCheckedAtMsMeta = const VerificationMeta(
    'lastCheckedAtMs',
  );
  @override
  late final GeneratedColumn<int> lastCheckedAtMs = GeneratedColumn<int>(
    'last_checked_at_ms',
    aliasedName,
    true,
    type: DriftSqlType.int,
    requiredDuringInsert: false,
  );
  static const VerificationMeta _rateLimitedUntilMsMeta =
      const VerificationMeta('rateLimitedUntilMs');
  @override
  late final GeneratedColumn<int> rateLimitedUntilMs = GeneratedColumn<int>(
    'rate_limited_until_ms',
    aliasedName,
    true,
    type: DriftSqlType.int,
    requiredDuringInsert: false,
  );
  static const VerificationMeta _dismissedVersionMeta = const VerificationMeta(
    'dismissedVersion',
  );
  @override
  late final GeneratedColumn<String> dismissedVersion = GeneratedColumn<String>(
    'dismissed_version',
    aliasedName,
    true,
    type: DriftSqlType.string,
    requiredDuringInsert: false,
  );
  static const VerificationMeta _dismissedAtMsMeta = const VerificationMeta(
    'dismissedAtMs',
  );
  @override
  late final GeneratedColumn<int> dismissedAtMs = GeneratedColumn<int>(
    'dismissed_at_ms',
    aliasedName,
    true,
    type: DriftSqlType.int,
    requiredDuringInsert: false,
  );
  static const VerificationMeta _downloadedApkPathMeta = const VerificationMeta(
    'downloadedApkPath',
  );
  @override
  late final GeneratedColumn<String> downloadedApkPath =
      GeneratedColumn<String>(
        'downloaded_apk_path',
        aliasedName,
        true,
        type: DriftSqlType.string,
        requiredDuringInsert: false,
      );
  @override
  List<GeneratedColumn> get $columns => [
    id,
    latestVersion,
    releaseNotes,
    releaseUrl,
    apkUrl,
    apkSha256,
    lastCheckedAtMs,
    rateLimitedUntilMs,
    dismissedVersion,
    dismissedAtMs,
    downloadedApkPath,
  ];
  @override
  String get aliasedName => _alias ?? actualTableName;
  @override
  String get actualTableName => $name;
  static const String $name = 'app_update_state';
  @override
  VerificationContext validateIntegrity(
    Insertable<AppUpdateStateRow> instance, {
    bool isInserting = false,
  }) {
    final context = VerificationContext();
    final data = instance.toColumns(true);
    if (data.containsKey('id')) {
      context.handle(_idMeta, id.isAcceptableOrUnknown(data['id']!, _idMeta));
    }
    if (data.containsKey('latest_version')) {
      context.handle(
        _latestVersionMeta,
        latestVersion.isAcceptableOrUnknown(
          data['latest_version']!,
          _latestVersionMeta,
        ),
      );
    }
    if (data.containsKey('release_notes')) {
      context.handle(
        _releaseNotesMeta,
        releaseNotes.isAcceptableOrUnknown(
          data['release_notes']!,
          _releaseNotesMeta,
        ),
      );
    }
    if (data.containsKey('release_url')) {
      context.handle(
        _releaseUrlMeta,
        releaseUrl.isAcceptableOrUnknown(data['release_url']!, _releaseUrlMeta),
      );
    }
    if (data.containsKey('apk_url')) {
      context.handle(
        _apkUrlMeta,
        apkUrl.isAcceptableOrUnknown(data['apk_url']!, _apkUrlMeta),
      );
    }
    if (data.containsKey('apk_sha256')) {
      context.handle(
        _apkSha256Meta,
        apkSha256.isAcceptableOrUnknown(data['apk_sha256']!, _apkSha256Meta),
      );
    }
    if (data.containsKey('last_checked_at_ms')) {
      context.handle(
        _lastCheckedAtMsMeta,
        lastCheckedAtMs.isAcceptableOrUnknown(
          data['last_checked_at_ms']!,
          _lastCheckedAtMsMeta,
        ),
      );
    }
    if (data.containsKey('rate_limited_until_ms')) {
      context.handle(
        _rateLimitedUntilMsMeta,
        rateLimitedUntilMs.isAcceptableOrUnknown(
          data['rate_limited_until_ms']!,
          _rateLimitedUntilMsMeta,
        ),
      );
    }
    if (data.containsKey('dismissed_version')) {
      context.handle(
        _dismissedVersionMeta,
        dismissedVersion.isAcceptableOrUnknown(
          data['dismissed_version']!,
          _dismissedVersionMeta,
        ),
      );
    }
    if (data.containsKey('dismissed_at_ms')) {
      context.handle(
        _dismissedAtMsMeta,
        dismissedAtMs.isAcceptableOrUnknown(
          data['dismissed_at_ms']!,
          _dismissedAtMsMeta,
        ),
      );
    }
    if (data.containsKey('downloaded_apk_path')) {
      context.handle(
        _downloadedApkPathMeta,
        downloadedApkPath.isAcceptableOrUnknown(
          data['downloaded_apk_path']!,
          _downloadedApkPathMeta,
        ),
      );
    }
    return context;
  }

  @override
  Set<GeneratedColumn> get $primaryKey => {id};
  @override
  AppUpdateStateRow map(Map<String, dynamic> data, {String? tablePrefix}) {
    final effectivePrefix = tablePrefix != null ? '$tablePrefix.' : '';
    return AppUpdateStateRow(
      id: attachedDatabase.typeMapping.read(
        DriftSqlType.int,
        data['${effectivePrefix}id'],
      )!,
      latestVersion: attachedDatabase.typeMapping.read(
        DriftSqlType.string,
        data['${effectivePrefix}latest_version'],
      ),
      releaseNotes: attachedDatabase.typeMapping.read(
        DriftSqlType.string,
        data['${effectivePrefix}release_notes'],
      ),
      releaseUrl: attachedDatabase.typeMapping.read(
        DriftSqlType.string,
        data['${effectivePrefix}release_url'],
      ),
      apkUrl: attachedDatabase.typeMapping.read(
        DriftSqlType.string,
        data['${effectivePrefix}apk_url'],
      ),
      apkSha256: attachedDatabase.typeMapping.read(
        DriftSqlType.string,
        data['${effectivePrefix}apk_sha256'],
      ),
      lastCheckedAtMs: attachedDatabase.typeMapping.read(
        DriftSqlType.int,
        data['${effectivePrefix}last_checked_at_ms'],
      ),
      rateLimitedUntilMs: attachedDatabase.typeMapping.read(
        DriftSqlType.int,
        data['${effectivePrefix}rate_limited_until_ms'],
      ),
      dismissedVersion: attachedDatabase.typeMapping.read(
        DriftSqlType.string,
        data['${effectivePrefix}dismissed_version'],
      ),
      dismissedAtMs: attachedDatabase.typeMapping.read(
        DriftSqlType.int,
        data['${effectivePrefix}dismissed_at_ms'],
      ),
      downloadedApkPath: attachedDatabase.typeMapping.read(
        DriftSqlType.string,
        data['${effectivePrefix}downloaded_apk_path'],
      ),
    );
  }

  @override
  $AppUpdateStateTable createAlias(String alias) {
    return $AppUpdateStateTable(attachedDatabase, alias);
  }
}

class AppUpdateStateRow extends DataClass
    implements Insertable<AppUpdateStateRow> {
  final int id;
  final String? latestVersion;
  final String? releaseNotes;
  final String? releaseUrl;
  final String? apkUrl;
  final String? apkSha256;
  final int? lastCheckedAtMs;
  final int? rateLimitedUntilMs;
  final String? dismissedVersion;
  final int? dismissedAtMs;
  final String? downloadedApkPath;
  const AppUpdateStateRow({
    required this.id,
    this.latestVersion,
    this.releaseNotes,
    this.releaseUrl,
    this.apkUrl,
    this.apkSha256,
    this.lastCheckedAtMs,
    this.rateLimitedUntilMs,
    this.dismissedVersion,
    this.dismissedAtMs,
    this.downloadedApkPath,
  });
  @override
  Map<String, Expression> toColumns(bool nullToAbsent) {
    final map = <String, Expression>{};
    map['id'] = Variable<int>(id);
    if (!nullToAbsent || latestVersion != null) {
      map['latest_version'] = Variable<String>(latestVersion);
    }
    if (!nullToAbsent || releaseNotes != null) {
      map['release_notes'] = Variable<String>(releaseNotes);
    }
    if (!nullToAbsent || releaseUrl != null) {
      map['release_url'] = Variable<String>(releaseUrl);
    }
    if (!nullToAbsent || apkUrl != null) {
      map['apk_url'] = Variable<String>(apkUrl);
    }
    if (!nullToAbsent || apkSha256 != null) {
      map['apk_sha256'] = Variable<String>(apkSha256);
    }
    if (!nullToAbsent || lastCheckedAtMs != null) {
      map['last_checked_at_ms'] = Variable<int>(lastCheckedAtMs);
    }
    if (!nullToAbsent || rateLimitedUntilMs != null) {
      map['rate_limited_until_ms'] = Variable<int>(rateLimitedUntilMs);
    }
    if (!nullToAbsent || dismissedVersion != null) {
      map['dismissed_version'] = Variable<String>(dismissedVersion);
    }
    if (!nullToAbsent || dismissedAtMs != null) {
      map['dismissed_at_ms'] = Variable<int>(dismissedAtMs);
    }
    if (!nullToAbsent || downloadedApkPath != null) {
      map['downloaded_apk_path'] = Variable<String>(downloadedApkPath);
    }
    return map;
  }

  AppUpdateStateCompanion toCompanion(bool nullToAbsent) {
    return AppUpdateStateCompanion(
      id: Value(id),
      latestVersion: latestVersion == null && nullToAbsent
          ? const Value.absent()
          : Value(latestVersion),
      releaseNotes: releaseNotes == null && nullToAbsent
          ? const Value.absent()
          : Value(releaseNotes),
      releaseUrl: releaseUrl == null && nullToAbsent
          ? const Value.absent()
          : Value(releaseUrl),
      apkUrl: apkUrl == null && nullToAbsent
          ? const Value.absent()
          : Value(apkUrl),
      apkSha256: apkSha256 == null && nullToAbsent
          ? const Value.absent()
          : Value(apkSha256),
      lastCheckedAtMs: lastCheckedAtMs == null && nullToAbsent
          ? const Value.absent()
          : Value(lastCheckedAtMs),
      rateLimitedUntilMs: rateLimitedUntilMs == null && nullToAbsent
          ? const Value.absent()
          : Value(rateLimitedUntilMs),
      dismissedVersion: dismissedVersion == null && nullToAbsent
          ? const Value.absent()
          : Value(dismissedVersion),
      dismissedAtMs: dismissedAtMs == null && nullToAbsent
          ? const Value.absent()
          : Value(dismissedAtMs),
      downloadedApkPath: downloadedApkPath == null && nullToAbsent
          ? const Value.absent()
          : Value(downloadedApkPath),
    );
  }

  factory AppUpdateStateRow.fromJson(
    Map<String, dynamic> json, {
    ValueSerializer? serializer,
  }) {
    serializer ??= driftRuntimeOptions.defaultSerializer;
    return AppUpdateStateRow(
      id: serializer.fromJson<int>(json['id']),
      latestVersion: serializer.fromJson<String?>(json['latestVersion']),
      releaseNotes: serializer.fromJson<String?>(json['releaseNotes']),
      releaseUrl: serializer.fromJson<String?>(json['releaseUrl']),
      apkUrl: serializer.fromJson<String?>(json['apkUrl']),
      apkSha256: serializer.fromJson<String?>(json['apkSha256']),
      lastCheckedAtMs: serializer.fromJson<int?>(json['lastCheckedAtMs']),
      rateLimitedUntilMs: serializer.fromJson<int?>(json['rateLimitedUntilMs']),
      dismissedVersion: serializer.fromJson<String?>(json['dismissedVersion']),
      dismissedAtMs: serializer.fromJson<int?>(json['dismissedAtMs']),
      downloadedApkPath: serializer.fromJson<String?>(
        json['downloadedApkPath'],
      ),
    );
  }
  @override
  Map<String, dynamic> toJson({ValueSerializer? serializer}) {
    serializer ??= driftRuntimeOptions.defaultSerializer;
    return <String, dynamic>{
      'id': serializer.toJson<int>(id),
      'latestVersion': serializer.toJson<String?>(latestVersion),
      'releaseNotes': serializer.toJson<String?>(releaseNotes),
      'releaseUrl': serializer.toJson<String?>(releaseUrl),
      'apkUrl': serializer.toJson<String?>(apkUrl),
      'apkSha256': serializer.toJson<String?>(apkSha256),
      'lastCheckedAtMs': serializer.toJson<int?>(lastCheckedAtMs),
      'rateLimitedUntilMs': serializer.toJson<int?>(rateLimitedUntilMs),
      'dismissedVersion': serializer.toJson<String?>(dismissedVersion),
      'dismissedAtMs': serializer.toJson<int?>(dismissedAtMs),
      'downloadedApkPath': serializer.toJson<String?>(downloadedApkPath),
    };
  }

  AppUpdateStateRow copyWith({
    int? id,
    Value<String?> latestVersion = const Value.absent(),
    Value<String?> releaseNotes = const Value.absent(),
    Value<String?> releaseUrl = const Value.absent(),
    Value<String?> apkUrl = const Value.absent(),
    Value<String?> apkSha256 = const Value.absent(),
    Value<int?> lastCheckedAtMs = const Value.absent(),
    Value<int?> rateLimitedUntilMs = const Value.absent(),
    Value<String?> dismissedVersion = const Value.absent(),
    Value<int?> dismissedAtMs = const Value.absent(),
    Value<String?> downloadedApkPath = const Value.absent(),
  }) => AppUpdateStateRow(
    id: id ?? this.id,
    latestVersion: latestVersion.present
        ? latestVersion.value
        : this.latestVersion,
    releaseNotes: releaseNotes.present ? releaseNotes.value : this.releaseNotes,
    releaseUrl: releaseUrl.present ? releaseUrl.value : this.releaseUrl,
    apkUrl: apkUrl.present ? apkUrl.value : this.apkUrl,
    apkSha256: apkSha256.present ? apkSha256.value : this.apkSha256,
    lastCheckedAtMs: lastCheckedAtMs.present
        ? lastCheckedAtMs.value
        : this.lastCheckedAtMs,
    rateLimitedUntilMs: rateLimitedUntilMs.present
        ? rateLimitedUntilMs.value
        : this.rateLimitedUntilMs,
    dismissedVersion: dismissedVersion.present
        ? dismissedVersion.value
        : this.dismissedVersion,
    dismissedAtMs: dismissedAtMs.present
        ? dismissedAtMs.value
        : this.dismissedAtMs,
    downloadedApkPath: downloadedApkPath.present
        ? downloadedApkPath.value
        : this.downloadedApkPath,
  );
  AppUpdateStateRow copyWithCompanion(AppUpdateStateCompanion data) {
    return AppUpdateStateRow(
      id: data.id.present ? data.id.value : this.id,
      latestVersion: data.latestVersion.present
          ? data.latestVersion.value
          : this.latestVersion,
      releaseNotes: data.releaseNotes.present
          ? data.releaseNotes.value
          : this.releaseNotes,
      releaseUrl: data.releaseUrl.present
          ? data.releaseUrl.value
          : this.releaseUrl,
      apkUrl: data.apkUrl.present ? data.apkUrl.value : this.apkUrl,
      apkSha256: data.apkSha256.present ? data.apkSha256.value : this.apkSha256,
      lastCheckedAtMs: data.lastCheckedAtMs.present
          ? data.lastCheckedAtMs.value
          : this.lastCheckedAtMs,
      rateLimitedUntilMs: data.rateLimitedUntilMs.present
          ? data.rateLimitedUntilMs.value
          : this.rateLimitedUntilMs,
      dismissedVersion: data.dismissedVersion.present
          ? data.dismissedVersion.value
          : this.dismissedVersion,
      dismissedAtMs: data.dismissedAtMs.present
          ? data.dismissedAtMs.value
          : this.dismissedAtMs,
      downloadedApkPath: data.downloadedApkPath.present
          ? data.downloadedApkPath.value
          : this.downloadedApkPath,
    );
  }

  @override
  String toString() {
    return (StringBuffer('AppUpdateStateRow(')
          ..write('id: $id, ')
          ..write('latestVersion: $latestVersion, ')
          ..write('releaseNotes: $releaseNotes, ')
          ..write('releaseUrl: $releaseUrl, ')
          ..write('apkUrl: $apkUrl, ')
          ..write('apkSha256: $apkSha256, ')
          ..write('lastCheckedAtMs: $lastCheckedAtMs, ')
          ..write('rateLimitedUntilMs: $rateLimitedUntilMs, ')
          ..write('dismissedVersion: $dismissedVersion, ')
          ..write('dismissedAtMs: $dismissedAtMs, ')
          ..write('downloadedApkPath: $downloadedApkPath')
          ..write(')'))
        .toString();
  }

  @override
  int get hashCode => Object.hash(
    id,
    latestVersion,
    releaseNotes,
    releaseUrl,
    apkUrl,
    apkSha256,
    lastCheckedAtMs,
    rateLimitedUntilMs,
    dismissedVersion,
    dismissedAtMs,
    downloadedApkPath,
  );
  @override
  bool operator ==(Object other) =>
      identical(this, other) ||
      (other is AppUpdateStateRow &&
          other.id == this.id &&
          other.latestVersion == this.latestVersion &&
          other.releaseNotes == this.releaseNotes &&
          other.releaseUrl == this.releaseUrl &&
          other.apkUrl == this.apkUrl &&
          other.apkSha256 == this.apkSha256 &&
          other.lastCheckedAtMs == this.lastCheckedAtMs &&
          other.rateLimitedUntilMs == this.rateLimitedUntilMs &&
          other.dismissedVersion == this.dismissedVersion &&
          other.dismissedAtMs == this.dismissedAtMs &&
          other.downloadedApkPath == this.downloadedApkPath);
}

class AppUpdateStateCompanion extends UpdateCompanion<AppUpdateStateRow> {
  final Value<int> id;
  final Value<String?> latestVersion;
  final Value<String?> releaseNotes;
  final Value<String?> releaseUrl;
  final Value<String?> apkUrl;
  final Value<String?> apkSha256;
  final Value<int?> lastCheckedAtMs;
  final Value<int?> rateLimitedUntilMs;
  final Value<String?> dismissedVersion;
  final Value<int?> dismissedAtMs;
  final Value<String?> downloadedApkPath;
  const AppUpdateStateCompanion({
    this.id = const Value.absent(),
    this.latestVersion = const Value.absent(),
    this.releaseNotes = const Value.absent(),
    this.releaseUrl = const Value.absent(),
    this.apkUrl = const Value.absent(),
    this.apkSha256 = const Value.absent(),
    this.lastCheckedAtMs = const Value.absent(),
    this.rateLimitedUntilMs = const Value.absent(),
    this.dismissedVersion = const Value.absent(),
    this.dismissedAtMs = const Value.absent(),
    this.downloadedApkPath = const Value.absent(),
  });
  AppUpdateStateCompanion.insert({
    this.id = const Value.absent(),
    this.latestVersion = const Value.absent(),
    this.releaseNotes = const Value.absent(),
    this.releaseUrl = const Value.absent(),
    this.apkUrl = const Value.absent(),
    this.apkSha256 = const Value.absent(),
    this.lastCheckedAtMs = const Value.absent(),
    this.rateLimitedUntilMs = const Value.absent(),
    this.dismissedVersion = const Value.absent(),
    this.dismissedAtMs = const Value.absent(),
    this.downloadedApkPath = const Value.absent(),
  });
  static Insertable<AppUpdateStateRow> custom({
    Expression<int>? id,
    Expression<String>? latestVersion,
    Expression<String>? releaseNotes,
    Expression<String>? releaseUrl,
    Expression<String>? apkUrl,
    Expression<String>? apkSha256,
    Expression<int>? lastCheckedAtMs,
    Expression<int>? rateLimitedUntilMs,
    Expression<String>? dismissedVersion,
    Expression<int>? dismissedAtMs,
    Expression<String>? downloadedApkPath,
  }) {
    return RawValuesInsertable({
      if (id != null) 'id': id,
      if (latestVersion != null) 'latest_version': latestVersion,
      if (releaseNotes != null) 'release_notes': releaseNotes,
      if (releaseUrl != null) 'release_url': releaseUrl,
      if (apkUrl != null) 'apk_url': apkUrl,
      if (apkSha256 != null) 'apk_sha256': apkSha256,
      if (lastCheckedAtMs != null) 'last_checked_at_ms': lastCheckedAtMs,
      if (rateLimitedUntilMs != null)
        'rate_limited_until_ms': rateLimitedUntilMs,
      if (dismissedVersion != null) 'dismissed_version': dismissedVersion,
      if (dismissedAtMs != null) 'dismissed_at_ms': dismissedAtMs,
      if (downloadedApkPath != null) 'downloaded_apk_path': downloadedApkPath,
    });
  }

  AppUpdateStateCompanion copyWith({
    Value<int>? id,
    Value<String?>? latestVersion,
    Value<String?>? releaseNotes,
    Value<String?>? releaseUrl,
    Value<String?>? apkUrl,
    Value<String?>? apkSha256,
    Value<int?>? lastCheckedAtMs,
    Value<int?>? rateLimitedUntilMs,
    Value<String?>? dismissedVersion,
    Value<int?>? dismissedAtMs,
    Value<String?>? downloadedApkPath,
  }) {
    return AppUpdateStateCompanion(
      id: id ?? this.id,
      latestVersion: latestVersion ?? this.latestVersion,
      releaseNotes: releaseNotes ?? this.releaseNotes,
      releaseUrl: releaseUrl ?? this.releaseUrl,
      apkUrl: apkUrl ?? this.apkUrl,
      apkSha256: apkSha256 ?? this.apkSha256,
      lastCheckedAtMs: lastCheckedAtMs ?? this.lastCheckedAtMs,
      rateLimitedUntilMs: rateLimitedUntilMs ?? this.rateLimitedUntilMs,
      dismissedVersion: dismissedVersion ?? this.dismissedVersion,
      dismissedAtMs: dismissedAtMs ?? this.dismissedAtMs,
      downloadedApkPath: downloadedApkPath ?? this.downloadedApkPath,
    );
  }

  @override
  Map<String, Expression> toColumns(bool nullToAbsent) {
    final map = <String, Expression>{};
    if (id.present) {
      map['id'] = Variable<int>(id.value);
    }
    if (latestVersion.present) {
      map['latest_version'] = Variable<String>(latestVersion.value);
    }
    if (releaseNotes.present) {
      map['release_notes'] = Variable<String>(releaseNotes.value);
    }
    if (releaseUrl.present) {
      map['release_url'] = Variable<String>(releaseUrl.value);
    }
    if (apkUrl.present) {
      map['apk_url'] = Variable<String>(apkUrl.value);
    }
    if (apkSha256.present) {
      map['apk_sha256'] = Variable<String>(apkSha256.value);
    }
    if (lastCheckedAtMs.present) {
      map['last_checked_at_ms'] = Variable<int>(lastCheckedAtMs.value);
    }
    if (rateLimitedUntilMs.present) {
      map['rate_limited_until_ms'] = Variable<int>(rateLimitedUntilMs.value);
    }
    if (dismissedVersion.present) {
      map['dismissed_version'] = Variable<String>(dismissedVersion.value);
    }
    if (dismissedAtMs.present) {
      map['dismissed_at_ms'] = Variable<int>(dismissedAtMs.value);
    }
    if (downloadedApkPath.present) {
      map['downloaded_apk_path'] = Variable<String>(downloadedApkPath.value);
    }
    return map;
  }

  @override
  String toString() {
    return (StringBuffer('AppUpdateStateCompanion(')
          ..write('id: $id, ')
          ..write('latestVersion: $latestVersion, ')
          ..write('releaseNotes: $releaseNotes, ')
          ..write('releaseUrl: $releaseUrl, ')
          ..write('apkUrl: $apkUrl, ')
          ..write('apkSha256: $apkSha256, ')
          ..write('lastCheckedAtMs: $lastCheckedAtMs, ')
          ..write('rateLimitedUntilMs: $rateLimitedUntilMs, ')
          ..write('dismissedVersion: $dismissedVersion, ')
          ..write('dismissedAtMs: $dismissedAtMs, ')
          ..write('downloadedApkPath: $downloadedApkPath')
          ..write(')'))
        .toString();
  }
}

abstract class _$AppDatabase extends GeneratedDatabase {
  _$AppDatabase(QueryExecutor e) : super(e);
  $AppDatabaseManager get managers => $AppDatabaseManager(this);
  late final $SavedFilesTable savedFiles = $SavedFilesTable(this);
  late final $SettingsEntriesTable settingsEntries = $SettingsEntriesTable(
    this,
  );
  late final $AppUpdateStateTable appUpdateState = $AppUpdateStateTable(this);
  late final Index idxSavedNorm = Index(
    'idx_saved_norm',
    'CREATE INDEX idx_saved_norm ON saved_files (normalised_url)',
  );
  late final Index idxSavedCreated = Index(
    'idx_saved_created',
    'CREATE INDEX idx_saved_created ON saved_files (created_at_ms)',
  );
  @override
  Iterable<TableInfo<Table, Object?>> get allTables =>
      allSchemaEntities.whereType<TableInfo<Table, Object?>>();
  @override
  List<DatabaseSchemaEntity> get allSchemaEntities => [
    savedFiles,
    settingsEntries,
    appUpdateState,
    idxSavedNorm,
    idxSavedCreated,
  ];
}

typedef $$SavedFilesTableCreateCompanionBuilder =
    SavedFilesCompanion Function({
      Value<int> id,
      required int nativeTaskId,
      required String contentUri,
      required String displayName,
      required String title,
      required String mimeType,
      required MediaKind kind,
      required int sizeBytes,
      Value<int?> durationSec,
      required String sourceUrl,
      required String normalisedUrl,
      required String choiceKey,
      required String formatLabel,
      Value<String?> thumbnailPath,
      required int createdAtMs,
      Value<int> lastPlayPositionMs,
    });
typedef $$SavedFilesTableUpdateCompanionBuilder =
    SavedFilesCompanion Function({
      Value<int> id,
      Value<int> nativeTaskId,
      Value<String> contentUri,
      Value<String> displayName,
      Value<String> title,
      Value<String> mimeType,
      Value<MediaKind> kind,
      Value<int> sizeBytes,
      Value<int?> durationSec,
      Value<String> sourceUrl,
      Value<String> normalisedUrl,
      Value<String> choiceKey,
      Value<String> formatLabel,
      Value<String?> thumbnailPath,
      Value<int> createdAtMs,
      Value<int> lastPlayPositionMs,
    });

class $$SavedFilesTableFilterComposer
    extends Composer<_$AppDatabase, $SavedFilesTable> {
  $$SavedFilesTableFilterComposer({
    required super.$db,
    required super.$table,
    super.joinBuilder,
    super.$addJoinBuilderToRootComposer,
    super.$removeJoinBuilderFromRootComposer,
  });
  ColumnFilters<int> get id => $composableBuilder(
    column: $table.id,
    builder: (column) => ColumnFilters(column),
  );

  ColumnFilters<int> get nativeTaskId => $composableBuilder(
    column: $table.nativeTaskId,
    builder: (column) => ColumnFilters(column),
  );

  ColumnFilters<String> get contentUri => $composableBuilder(
    column: $table.contentUri,
    builder: (column) => ColumnFilters(column),
  );

  ColumnFilters<String> get displayName => $composableBuilder(
    column: $table.displayName,
    builder: (column) => ColumnFilters(column),
  );

  ColumnFilters<String> get title => $composableBuilder(
    column: $table.title,
    builder: (column) => ColumnFilters(column),
  );

  ColumnFilters<String> get mimeType => $composableBuilder(
    column: $table.mimeType,
    builder: (column) => ColumnFilters(column),
  );

  ColumnWithTypeConverterFilters<MediaKind, MediaKind, int> get kind =>
      $composableBuilder(
        column: $table.kind,
        builder: (column) => ColumnWithTypeConverterFilters(column),
      );

  ColumnFilters<int> get sizeBytes => $composableBuilder(
    column: $table.sizeBytes,
    builder: (column) => ColumnFilters(column),
  );

  ColumnFilters<int> get durationSec => $composableBuilder(
    column: $table.durationSec,
    builder: (column) => ColumnFilters(column),
  );

  ColumnFilters<String> get sourceUrl => $composableBuilder(
    column: $table.sourceUrl,
    builder: (column) => ColumnFilters(column),
  );

  ColumnFilters<String> get normalisedUrl => $composableBuilder(
    column: $table.normalisedUrl,
    builder: (column) => ColumnFilters(column),
  );

  ColumnFilters<String> get choiceKey => $composableBuilder(
    column: $table.choiceKey,
    builder: (column) => ColumnFilters(column),
  );

  ColumnFilters<String> get formatLabel => $composableBuilder(
    column: $table.formatLabel,
    builder: (column) => ColumnFilters(column),
  );

  ColumnFilters<String> get thumbnailPath => $composableBuilder(
    column: $table.thumbnailPath,
    builder: (column) => ColumnFilters(column),
  );

  ColumnFilters<int> get createdAtMs => $composableBuilder(
    column: $table.createdAtMs,
    builder: (column) => ColumnFilters(column),
  );

  ColumnFilters<int> get lastPlayPositionMs => $composableBuilder(
    column: $table.lastPlayPositionMs,
    builder: (column) => ColumnFilters(column),
  );
}

class $$SavedFilesTableOrderingComposer
    extends Composer<_$AppDatabase, $SavedFilesTable> {
  $$SavedFilesTableOrderingComposer({
    required super.$db,
    required super.$table,
    super.joinBuilder,
    super.$addJoinBuilderToRootComposer,
    super.$removeJoinBuilderFromRootComposer,
  });
  ColumnOrderings<int> get id => $composableBuilder(
    column: $table.id,
    builder: (column) => ColumnOrderings(column),
  );

  ColumnOrderings<int> get nativeTaskId => $composableBuilder(
    column: $table.nativeTaskId,
    builder: (column) => ColumnOrderings(column),
  );

  ColumnOrderings<String> get contentUri => $composableBuilder(
    column: $table.contentUri,
    builder: (column) => ColumnOrderings(column),
  );

  ColumnOrderings<String> get displayName => $composableBuilder(
    column: $table.displayName,
    builder: (column) => ColumnOrderings(column),
  );

  ColumnOrderings<String> get title => $composableBuilder(
    column: $table.title,
    builder: (column) => ColumnOrderings(column),
  );

  ColumnOrderings<String> get mimeType => $composableBuilder(
    column: $table.mimeType,
    builder: (column) => ColumnOrderings(column),
  );

  ColumnOrderings<int> get kind => $composableBuilder(
    column: $table.kind,
    builder: (column) => ColumnOrderings(column),
  );

  ColumnOrderings<int> get sizeBytes => $composableBuilder(
    column: $table.sizeBytes,
    builder: (column) => ColumnOrderings(column),
  );

  ColumnOrderings<int> get durationSec => $composableBuilder(
    column: $table.durationSec,
    builder: (column) => ColumnOrderings(column),
  );

  ColumnOrderings<String> get sourceUrl => $composableBuilder(
    column: $table.sourceUrl,
    builder: (column) => ColumnOrderings(column),
  );

  ColumnOrderings<String> get normalisedUrl => $composableBuilder(
    column: $table.normalisedUrl,
    builder: (column) => ColumnOrderings(column),
  );

  ColumnOrderings<String> get choiceKey => $composableBuilder(
    column: $table.choiceKey,
    builder: (column) => ColumnOrderings(column),
  );

  ColumnOrderings<String> get formatLabel => $composableBuilder(
    column: $table.formatLabel,
    builder: (column) => ColumnOrderings(column),
  );

  ColumnOrderings<String> get thumbnailPath => $composableBuilder(
    column: $table.thumbnailPath,
    builder: (column) => ColumnOrderings(column),
  );

  ColumnOrderings<int> get createdAtMs => $composableBuilder(
    column: $table.createdAtMs,
    builder: (column) => ColumnOrderings(column),
  );

  ColumnOrderings<int> get lastPlayPositionMs => $composableBuilder(
    column: $table.lastPlayPositionMs,
    builder: (column) => ColumnOrderings(column),
  );
}

class $$SavedFilesTableAnnotationComposer
    extends Composer<_$AppDatabase, $SavedFilesTable> {
  $$SavedFilesTableAnnotationComposer({
    required super.$db,
    required super.$table,
    super.joinBuilder,
    super.$addJoinBuilderToRootComposer,
    super.$removeJoinBuilderFromRootComposer,
  });
  GeneratedColumn<int> get id =>
      $composableBuilder(column: $table.id, builder: (column) => column);

  GeneratedColumn<int> get nativeTaskId => $composableBuilder(
    column: $table.nativeTaskId,
    builder: (column) => column,
  );

  GeneratedColumn<String> get contentUri => $composableBuilder(
    column: $table.contentUri,
    builder: (column) => column,
  );

  GeneratedColumn<String> get displayName => $composableBuilder(
    column: $table.displayName,
    builder: (column) => column,
  );

  GeneratedColumn<String> get title =>
      $composableBuilder(column: $table.title, builder: (column) => column);

  GeneratedColumn<String> get mimeType =>
      $composableBuilder(column: $table.mimeType, builder: (column) => column);

  GeneratedColumnWithTypeConverter<MediaKind, int> get kind =>
      $composableBuilder(column: $table.kind, builder: (column) => column);

  GeneratedColumn<int> get sizeBytes =>
      $composableBuilder(column: $table.sizeBytes, builder: (column) => column);

  GeneratedColumn<int> get durationSec => $composableBuilder(
    column: $table.durationSec,
    builder: (column) => column,
  );

  GeneratedColumn<String> get sourceUrl =>
      $composableBuilder(column: $table.sourceUrl, builder: (column) => column);

  GeneratedColumn<String> get normalisedUrl => $composableBuilder(
    column: $table.normalisedUrl,
    builder: (column) => column,
  );

  GeneratedColumn<String> get choiceKey =>
      $composableBuilder(column: $table.choiceKey, builder: (column) => column);

  GeneratedColumn<String> get formatLabel => $composableBuilder(
    column: $table.formatLabel,
    builder: (column) => column,
  );

  GeneratedColumn<String> get thumbnailPath => $composableBuilder(
    column: $table.thumbnailPath,
    builder: (column) => column,
  );

  GeneratedColumn<int> get createdAtMs => $composableBuilder(
    column: $table.createdAtMs,
    builder: (column) => column,
  );

  GeneratedColumn<int> get lastPlayPositionMs => $composableBuilder(
    column: $table.lastPlayPositionMs,
    builder: (column) => column,
  );
}

class $$SavedFilesTableTableManager
    extends
        RootTableManager<
          _$AppDatabase,
          $SavedFilesTable,
          SavedFileRow,
          $$SavedFilesTableFilterComposer,
          $$SavedFilesTableOrderingComposer,
          $$SavedFilesTableAnnotationComposer,
          $$SavedFilesTableCreateCompanionBuilder,
          $$SavedFilesTableUpdateCompanionBuilder,
          (
            SavedFileRow,
            BaseReferences<_$AppDatabase, $SavedFilesTable, SavedFileRow>,
          ),
          SavedFileRow,
          PrefetchHooks Function()
        > {
  $$SavedFilesTableTableManager(_$AppDatabase db, $SavedFilesTable table)
    : super(
        TableManagerState(
          db: db,
          table: table,
          createFilteringComposer: () =>
              $$SavedFilesTableFilterComposer($db: db, $table: table),
          createOrderingComposer: () =>
              $$SavedFilesTableOrderingComposer($db: db, $table: table),
          createComputedFieldComposer: () =>
              $$SavedFilesTableAnnotationComposer($db: db, $table: table),
          updateCompanionCallback:
              ({
                Value<int> id = const Value.absent(),
                Value<int> nativeTaskId = const Value.absent(),
                Value<String> contentUri = const Value.absent(),
                Value<String> displayName = const Value.absent(),
                Value<String> title = const Value.absent(),
                Value<String> mimeType = const Value.absent(),
                Value<MediaKind> kind = const Value.absent(),
                Value<int> sizeBytes = const Value.absent(),
                Value<int?> durationSec = const Value.absent(),
                Value<String> sourceUrl = const Value.absent(),
                Value<String> normalisedUrl = const Value.absent(),
                Value<String> choiceKey = const Value.absent(),
                Value<String> formatLabel = const Value.absent(),
                Value<String?> thumbnailPath = const Value.absent(),
                Value<int> createdAtMs = const Value.absent(),
                Value<int> lastPlayPositionMs = const Value.absent(),
              }) => SavedFilesCompanion(
                id: id,
                nativeTaskId: nativeTaskId,
                contentUri: contentUri,
                displayName: displayName,
                title: title,
                mimeType: mimeType,
                kind: kind,
                sizeBytes: sizeBytes,
                durationSec: durationSec,
                sourceUrl: sourceUrl,
                normalisedUrl: normalisedUrl,
                choiceKey: choiceKey,
                formatLabel: formatLabel,
                thumbnailPath: thumbnailPath,
                createdAtMs: createdAtMs,
                lastPlayPositionMs: lastPlayPositionMs,
              ),
          createCompanionCallback:
              ({
                Value<int> id = const Value.absent(),
                required int nativeTaskId,
                required String contentUri,
                required String displayName,
                required String title,
                required String mimeType,
                required MediaKind kind,
                required int sizeBytes,
                Value<int?> durationSec = const Value.absent(),
                required String sourceUrl,
                required String normalisedUrl,
                required String choiceKey,
                required String formatLabel,
                Value<String?> thumbnailPath = const Value.absent(),
                required int createdAtMs,
                Value<int> lastPlayPositionMs = const Value.absent(),
              }) => SavedFilesCompanion.insert(
                id: id,
                nativeTaskId: nativeTaskId,
                contentUri: contentUri,
                displayName: displayName,
                title: title,
                mimeType: mimeType,
                kind: kind,
                sizeBytes: sizeBytes,
                durationSec: durationSec,
                sourceUrl: sourceUrl,
                normalisedUrl: normalisedUrl,
                choiceKey: choiceKey,
                formatLabel: formatLabel,
                thumbnailPath: thumbnailPath,
                createdAtMs: createdAtMs,
                lastPlayPositionMs: lastPlayPositionMs,
              ),
          withReferenceMapper: (p0) => p0
              .map((e) => (e.readTable(table), BaseReferences(db, table, e)))
              .toList(),
          prefetchHooksCallback: null,
        ),
      );
}

typedef $$SavedFilesTableProcessedTableManager =
    ProcessedTableManager<
      _$AppDatabase,
      $SavedFilesTable,
      SavedFileRow,
      $$SavedFilesTableFilterComposer,
      $$SavedFilesTableOrderingComposer,
      $$SavedFilesTableAnnotationComposer,
      $$SavedFilesTableCreateCompanionBuilder,
      $$SavedFilesTableUpdateCompanionBuilder,
      (
        SavedFileRow,
        BaseReferences<_$AppDatabase, $SavedFilesTable, SavedFileRow>,
      ),
      SavedFileRow,
      PrefetchHooks Function()
    >;
typedef $$SettingsEntriesTableCreateCompanionBuilder =
    SettingsEntriesCompanion Function({
      required String key,
      required String value,
      Value<int> rowid,
    });
typedef $$SettingsEntriesTableUpdateCompanionBuilder =
    SettingsEntriesCompanion Function({
      Value<String> key,
      Value<String> value,
      Value<int> rowid,
    });

class $$SettingsEntriesTableFilterComposer
    extends Composer<_$AppDatabase, $SettingsEntriesTable> {
  $$SettingsEntriesTableFilterComposer({
    required super.$db,
    required super.$table,
    super.joinBuilder,
    super.$addJoinBuilderToRootComposer,
    super.$removeJoinBuilderFromRootComposer,
  });
  ColumnFilters<String> get key => $composableBuilder(
    column: $table.key,
    builder: (column) => ColumnFilters(column),
  );

  ColumnFilters<String> get value => $composableBuilder(
    column: $table.value,
    builder: (column) => ColumnFilters(column),
  );
}

class $$SettingsEntriesTableOrderingComposer
    extends Composer<_$AppDatabase, $SettingsEntriesTable> {
  $$SettingsEntriesTableOrderingComposer({
    required super.$db,
    required super.$table,
    super.joinBuilder,
    super.$addJoinBuilderToRootComposer,
    super.$removeJoinBuilderFromRootComposer,
  });
  ColumnOrderings<String> get key => $composableBuilder(
    column: $table.key,
    builder: (column) => ColumnOrderings(column),
  );

  ColumnOrderings<String> get value => $composableBuilder(
    column: $table.value,
    builder: (column) => ColumnOrderings(column),
  );
}

class $$SettingsEntriesTableAnnotationComposer
    extends Composer<_$AppDatabase, $SettingsEntriesTable> {
  $$SettingsEntriesTableAnnotationComposer({
    required super.$db,
    required super.$table,
    super.joinBuilder,
    super.$addJoinBuilderToRootComposer,
    super.$removeJoinBuilderFromRootComposer,
  });
  GeneratedColumn<String> get key =>
      $composableBuilder(column: $table.key, builder: (column) => column);

  GeneratedColumn<String> get value =>
      $composableBuilder(column: $table.value, builder: (column) => column);
}

class $$SettingsEntriesTableTableManager
    extends
        RootTableManager<
          _$AppDatabase,
          $SettingsEntriesTable,
          SettingsEntry,
          $$SettingsEntriesTableFilterComposer,
          $$SettingsEntriesTableOrderingComposer,
          $$SettingsEntriesTableAnnotationComposer,
          $$SettingsEntriesTableCreateCompanionBuilder,
          $$SettingsEntriesTableUpdateCompanionBuilder,
          (
            SettingsEntry,
            BaseReferences<_$AppDatabase, $SettingsEntriesTable, SettingsEntry>,
          ),
          SettingsEntry,
          PrefetchHooks Function()
        > {
  $$SettingsEntriesTableTableManager(
    _$AppDatabase db,
    $SettingsEntriesTable table,
  ) : super(
        TableManagerState(
          db: db,
          table: table,
          createFilteringComposer: () =>
              $$SettingsEntriesTableFilterComposer($db: db, $table: table),
          createOrderingComposer: () =>
              $$SettingsEntriesTableOrderingComposer($db: db, $table: table),
          createComputedFieldComposer: () =>
              $$SettingsEntriesTableAnnotationComposer($db: db, $table: table),
          updateCompanionCallback:
              ({
                Value<String> key = const Value.absent(),
                Value<String> value = const Value.absent(),
                Value<int> rowid = const Value.absent(),
              }) => SettingsEntriesCompanion(
                key: key,
                value: value,
                rowid: rowid,
              ),
          createCompanionCallback:
              ({
                required String key,
                required String value,
                Value<int> rowid = const Value.absent(),
              }) => SettingsEntriesCompanion.insert(
                key: key,
                value: value,
                rowid: rowid,
              ),
          withReferenceMapper: (p0) => p0
              .map((e) => (e.readTable(table), BaseReferences(db, table, e)))
              .toList(),
          prefetchHooksCallback: null,
        ),
      );
}

typedef $$SettingsEntriesTableProcessedTableManager =
    ProcessedTableManager<
      _$AppDatabase,
      $SettingsEntriesTable,
      SettingsEntry,
      $$SettingsEntriesTableFilterComposer,
      $$SettingsEntriesTableOrderingComposer,
      $$SettingsEntriesTableAnnotationComposer,
      $$SettingsEntriesTableCreateCompanionBuilder,
      $$SettingsEntriesTableUpdateCompanionBuilder,
      (
        SettingsEntry,
        BaseReferences<_$AppDatabase, $SettingsEntriesTable, SettingsEntry>,
      ),
      SettingsEntry,
      PrefetchHooks Function()
    >;
typedef $$AppUpdateStateTableCreateCompanionBuilder =
    AppUpdateStateCompanion Function({
      Value<int> id,
      Value<String?> latestVersion,
      Value<String?> releaseNotes,
      Value<String?> releaseUrl,
      Value<String?> apkUrl,
      Value<String?> apkSha256,
      Value<int?> lastCheckedAtMs,
      Value<int?> rateLimitedUntilMs,
      Value<String?> dismissedVersion,
      Value<int?> dismissedAtMs,
      Value<String?> downloadedApkPath,
    });
typedef $$AppUpdateStateTableUpdateCompanionBuilder =
    AppUpdateStateCompanion Function({
      Value<int> id,
      Value<String?> latestVersion,
      Value<String?> releaseNotes,
      Value<String?> releaseUrl,
      Value<String?> apkUrl,
      Value<String?> apkSha256,
      Value<int?> lastCheckedAtMs,
      Value<int?> rateLimitedUntilMs,
      Value<String?> dismissedVersion,
      Value<int?> dismissedAtMs,
      Value<String?> downloadedApkPath,
    });

class $$AppUpdateStateTableFilterComposer
    extends Composer<_$AppDatabase, $AppUpdateStateTable> {
  $$AppUpdateStateTableFilterComposer({
    required super.$db,
    required super.$table,
    super.joinBuilder,
    super.$addJoinBuilderToRootComposer,
    super.$removeJoinBuilderFromRootComposer,
  });
  ColumnFilters<int> get id => $composableBuilder(
    column: $table.id,
    builder: (column) => ColumnFilters(column),
  );

  ColumnFilters<String> get latestVersion => $composableBuilder(
    column: $table.latestVersion,
    builder: (column) => ColumnFilters(column),
  );

  ColumnFilters<String> get releaseNotes => $composableBuilder(
    column: $table.releaseNotes,
    builder: (column) => ColumnFilters(column),
  );

  ColumnFilters<String> get releaseUrl => $composableBuilder(
    column: $table.releaseUrl,
    builder: (column) => ColumnFilters(column),
  );

  ColumnFilters<String> get apkUrl => $composableBuilder(
    column: $table.apkUrl,
    builder: (column) => ColumnFilters(column),
  );

  ColumnFilters<String> get apkSha256 => $composableBuilder(
    column: $table.apkSha256,
    builder: (column) => ColumnFilters(column),
  );

  ColumnFilters<int> get lastCheckedAtMs => $composableBuilder(
    column: $table.lastCheckedAtMs,
    builder: (column) => ColumnFilters(column),
  );

  ColumnFilters<int> get rateLimitedUntilMs => $composableBuilder(
    column: $table.rateLimitedUntilMs,
    builder: (column) => ColumnFilters(column),
  );

  ColumnFilters<String> get dismissedVersion => $composableBuilder(
    column: $table.dismissedVersion,
    builder: (column) => ColumnFilters(column),
  );

  ColumnFilters<int> get dismissedAtMs => $composableBuilder(
    column: $table.dismissedAtMs,
    builder: (column) => ColumnFilters(column),
  );

  ColumnFilters<String> get downloadedApkPath => $composableBuilder(
    column: $table.downloadedApkPath,
    builder: (column) => ColumnFilters(column),
  );
}

class $$AppUpdateStateTableOrderingComposer
    extends Composer<_$AppDatabase, $AppUpdateStateTable> {
  $$AppUpdateStateTableOrderingComposer({
    required super.$db,
    required super.$table,
    super.joinBuilder,
    super.$addJoinBuilderToRootComposer,
    super.$removeJoinBuilderFromRootComposer,
  });
  ColumnOrderings<int> get id => $composableBuilder(
    column: $table.id,
    builder: (column) => ColumnOrderings(column),
  );

  ColumnOrderings<String> get latestVersion => $composableBuilder(
    column: $table.latestVersion,
    builder: (column) => ColumnOrderings(column),
  );

  ColumnOrderings<String> get releaseNotes => $composableBuilder(
    column: $table.releaseNotes,
    builder: (column) => ColumnOrderings(column),
  );

  ColumnOrderings<String> get releaseUrl => $composableBuilder(
    column: $table.releaseUrl,
    builder: (column) => ColumnOrderings(column),
  );

  ColumnOrderings<String> get apkUrl => $composableBuilder(
    column: $table.apkUrl,
    builder: (column) => ColumnOrderings(column),
  );

  ColumnOrderings<String> get apkSha256 => $composableBuilder(
    column: $table.apkSha256,
    builder: (column) => ColumnOrderings(column),
  );

  ColumnOrderings<int> get lastCheckedAtMs => $composableBuilder(
    column: $table.lastCheckedAtMs,
    builder: (column) => ColumnOrderings(column),
  );

  ColumnOrderings<int> get rateLimitedUntilMs => $composableBuilder(
    column: $table.rateLimitedUntilMs,
    builder: (column) => ColumnOrderings(column),
  );

  ColumnOrderings<String> get dismissedVersion => $composableBuilder(
    column: $table.dismissedVersion,
    builder: (column) => ColumnOrderings(column),
  );

  ColumnOrderings<int> get dismissedAtMs => $composableBuilder(
    column: $table.dismissedAtMs,
    builder: (column) => ColumnOrderings(column),
  );

  ColumnOrderings<String> get downloadedApkPath => $composableBuilder(
    column: $table.downloadedApkPath,
    builder: (column) => ColumnOrderings(column),
  );
}

class $$AppUpdateStateTableAnnotationComposer
    extends Composer<_$AppDatabase, $AppUpdateStateTable> {
  $$AppUpdateStateTableAnnotationComposer({
    required super.$db,
    required super.$table,
    super.joinBuilder,
    super.$addJoinBuilderToRootComposer,
    super.$removeJoinBuilderFromRootComposer,
  });
  GeneratedColumn<int> get id =>
      $composableBuilder(column: $table.id, builder: (column) => column);

  GeneratedColumn<String> get latestVersion => $composableBuilder(
    column: $table.latestVersion,
    builder: (column) => column,
  );

  GeneratedColumn<String> get releaseNotes => $composableBuilder(
    column: $table.releaseNotes,
    builder: (column) => column,
  );

  GeneratedColumn<String> get releaseUrl => $composableBuilder(
    column: $table.releaseUrl,
    builder: (column) => column,
  );

  GeneratedColumn<String> get apkUrl =>
      $composableBuilder(column: $table.apkUrl, builder: (column) => column);

  GeneratedColumn<String> get apkSha256 =>
      $composableBuilder(column: $table.apkSha256, builder: (column) => column);

  GeneratedColumn<int> get lastCheckedAtMs => $composableBuilder(
    column: $table.lastCheckedAtMs,
    builder: (column) => column,
  );

  GeneratedColumn<int> get rateLimitedUntilMs => $composableBuilder(
    column: $table.rateLimitedUntilMs,
    builder: (column) => column,
  );

  GeneratedColumn<String> get dismissedVersion => $composableBuilder(
    column: $table.dismissedVersion,
    builder: (column) => column,
  );

  GeneratedColumn<int> get dismissedAtMs => $composableBuilder(
    column: $table.dismissedAtMs,
    builder: (column) => column,
  );

  GeneratedColumn<String> get downloadedApkPath => $composableBuilder(
    column: $table.downloadedApkPath,
    builder: (column) => column,
  );
}

class $$AppUpdateStateTableTableManager
    extends
        RootTableManager<
          _$AppDatabase,
          $AppUpdateStateTable,
          AppUpdateStateRow,
          $$AppUpdateStateTableFilterComposer,
          $$AppUpdateStateTableOrderingComposer,
          $$AppUpdateStateTableAnnotationComposer,
          $$AppUpdateStateTableCreateCompanionBuilder,
          $$AppUpdateStateTableUpdateCompanionBuilder,
          (
            AppUpdateStateRow,
            BaseReferences<
              _$AppDatabase,
              $AppUpdateStateTable,
              AppUpdateStateRow
            >,
          ),
          AppUpdateStateRow,
          PrefetchHooks Function()
        > {
  $$AppUpdateStateTableTableManager(
    _$AppDatabase db,
    $AppUpdateStateTable table,
  ) : super(
        TableManagerState(
          db: db,
          table: table,
          createFilteringComposer: () =>
              $$AppUpdateStateTableFilterComposer($db: db, $table: table),
          createOrderingComposer: () =>
              $$AppUpdateStateTableOrderingComposer($db: db, $table: table),
          createComputedFieldComposer: () =>
              $$AppUpdateStateTableAnnotationComposer($db: db, $table: table),
          updateCompanionCallback:
              ({
                Value<int> id = const Value.absent(),
                Value<String?> latestVersion = const Value.absent(),
                Value<String?> releaseNotes = const Value.absent(),
                Value<String?> releaseUrl = const Value.absent(),
                Value<String?> apkUrl = const Value.absent(),
                Value<String?> apkSha256 = const Value.absent(),
                Value<int?> lastCheckedAtMs = const Value.absent(),
                Value<int?> rateLimitedUntilMs = const Value.absent(),
                Value<String?> dismissedVersion = const Value.absent(),
                Value<int?> dismissedAtMs = const Value.absent(),
                Value<String?> downloadedApkPath = const Value.absent(),
              }) => AppUpdateStateCompanion(
                id: id,
                latestVersion: latestVersion,
                releaseNotes: releaseNotes,
                releaseUrl: releaseUrl,
                apkUrl: apkUrl,
                apkSha256: apkSha256,
                lastCheckedAtMs: lastCheckedAtMs,
                rateLimitedUntilMs: rateLimitedUntilMs,
                dismissedVersion: dismissedVersion,
                dismissedAtMs: dismissedAtMs,
                downloadedApkPath: downloadedApkPath,
              ),
          createCompanionCallback:
              ({
                Value<int> id = const Value.absent(),
                Value<String?> latestVersion = const Value.absent(),
                Value<String?> releaseNotes = const Value.absent(),
                Value<String?> releaseUrl = const Value.absent(),
                Value<String?> apkUrl = const Value.absent(),
                Value<String?> apkSha256 = const Value.absent(),
                Value<int?> lastCheckedAtMs = const Value.absent(),
                Value<int?> rateLimitedUntilMs = const Value.absent(),
                Value<String?> dismissedVersion = const Value.absent(),
                Value<int?> dismissedAtMs = const Value.absent(),
                Value<String?> downloadedApkPath = const Value.absent(),
              }) => AppUpdateStateCompanion.insert(
                id: id,
                latestVersion: latestVersion,
                releaseNotes: releaseNotes,
                releaseUrl: releaseUrl,
                apkUrl: apkUrl,
                apkSha256: apkSha256,
                lastCheckedAtMs: lastCheckedAtMs,
                rateLimitedUntilMs: rateLimitedUntilMs,
                dismissedVersion: dismissedVersion,
                dismissedAtMs: dismissedAtMs,
                downloadedApkPath: downloadedApkPath,
              ),
          withReferenceMapper: (p0) => p0
              .map((e) => (e.readTable(table), BaseReferences(db, table, e)))
              .toList(),
          prefetchHooksCallback: null,
        ),
      );
}

typedef $$AppUpdateStateTableProcessedTableManager =
    ProcessedTableManager<
      _$AppDatabase,
      $AppUpdateStateTable,
      AppUpdateStateRow,
      $$AppUpdateStateTableFilterComposer,
      $$AppUpdateStateTableOrderingComposer,
      $$AppUpdateStateTableAnnotationComposer,
      $$AppUpdateStateTableCreateCompanionBuilder,
      $$AppUpdateStateTableUpdateCompanionBuilder,
      (
        AppUpdateStateRow,
        BaseReferences<_$AppDatabase, $AppUpdateStateTable, AppUpdateStateRow>,
      ),
      AppUpdateStateRow,
      PrefetchHooks Function()
    >;

class $AppDatabaseManager {
  final _$AppDatabase _db;
  $AppDatabaseManager(this._db);
  $$SavedFilesTableTableManager get savedFiles =>
      $$SavedFilesTableTableManager(_db, _db.savedFiles);
  $$SettingsEntriesTableTableManager get settingsEntries =>
      $$SettingsEntriesTableTableManager(_db, _db.settingsEntries);
  $$AppUpdateStateTableTableManager get appUpdateState =>
      $$AppUpdateStateTableTableManager(_db, _db.appUpdateState);
}
