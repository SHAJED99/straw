import 'core/diagnostics.dart';
import 'dart:async';
import 'dart:ffi' show Abi;
import 'package:audio_service/audio_service.dart';
import 'package:drift/drift.dart' show Value;
import 'package:flutter/services.dart' show PlatformException;
import 'package:material_ui/material_ui.dart';
import 'package:media_kit/media_kit.dart';
import 'package:media_kit_video/media_kit_video.dart';
import 'data/db/app_database.dart';
import 'data/native/straw_api.g.dart' hide SubtitleTrack;
import 'core/format_labels.dart';

int resumePosition(int position, int duration) =>
    duration > 0 && duration - position <= 5000 ? 0 : position;

class Playback extends BaseAudioHandler with SeekHandler {
  Playback() {
    player.stream.playing.listen((_) => publish());
    player.stream.buffering.listen((_) => publish());
    player.stream.completed.listen((done) {
      if (done) {
        save();
        publish();
      }
    });
    player.stream.duration.listen((duration) {
      if (mediaItem.value != null) {
        mediaItem.add(mediaItem.value!.copyWith(duration: duration));
      }
    });
    player.stream.position.listen((position) {
      if ((position.inSeconds - lastSave).abs() >= 5) {
        lastSave = position.inSeconds;
        save();
        publish();
      }
    });
  }
  static Future<Playback>? _instance;
  static Future<Playback> get instance {
    MediaKit.ensureInitialized();
    return _instance ??= AudioService.init<Playback>(
      builder: Playback.new,
      config: const AudioServiceConfig(
        androidNotificationChannelId: 'io.github.shajed99.straw.playback',
        androidNotificationChannelName: 'Playback',
        androidNotificationIcon: 'drawable/ic_stat_straw',
        androidNotificationOngoing: true,
      ),
    );
  }

  final player = Player();
  // The x86_64 emulator's EGL cannot create mpv's GPU output surface.
  late final video = VideoController(
    player,
    configuration: Abi.current() == Abi.androidX64
        ? const VideoControllerConfiguration(
            vo: 'mediacodec_embed',
            hwdec: 'mediacodec',
          )
        : const VideoControllerConfiguration(),
  );
  SavedFileRow? file;
  AppDatabase? database;
  int lastSave = 0;
  bool loading = false;

  void publish() {
    if (file == null || loading) return;
    final s = player.state;
    playbackState.add(
      PlaybackState(
        controls: [
          MediaControl.rewind,
          s.playing ? MediaControl.pause : MediaControl.play,
          MediaControl.fastForward,
          MediaControl.stop,
        ],
        systemActions: const {MediaAction.seek},
        androidCompactActionIndices: const [0, 1, 2],
        processingState: s.completed
            ? AudioProcessingState.completed
            : s.buffering
            ? AudioProcessingState.buffering
            : AudioProcessingState.ready,
        playing: s.playing && !s.completed,
        updatePosition: s.position,
        bufferedPosition: s.buffer,
        speed: s.rate,
      ),
    );
  }

  Future<void> save() async {
    final row = file;
    final db = database;
    if (loading || row == null || db == null) return;
    final s = player.state;
    final pos = s.completed
        ? 0
        : resumePosition(s.position.inMilliseconds, s.duration.inMilliseconds);
    await (db.update(db.savedFiles)..where((f) => f.id.equals(row.id))).write(
      SavedFilesCompanion(lastPlayPositionMs: Value(pos)),
    );
  }

  Future<void> open(SavedFileRow row, AppDatabase db) async {
    if (file?.id == row.id && !player.state.completed) {
      await play();
      return;
    }
    await save();
    loading = true;
    try {
      await player.stop();
      file = row;
      database = db;
      lastSave = 0;
      mediaItem.add(
        MediaItem(
          id: row.contentUri,
          title: fileLabel(row.displayName),
          playable: true,
        ),
      );
      final pos = resumePosition(
        row.lastPlayPositionMs,
        (row.durationSec ?? 0) * 1000,
      );
      await player.open(
        Media(row.contentUri, start: Duration(milliseconds: pos)),
      );
    } finally {
      loading = false;
      publish();
    }
  }

  @override
  Future<void> play() async {
    if (player.state.completed) await player.seek(Duration.zero);
    await player.play();
  }

  @override
  Future<void> pause() async {
    await player.pause();
    await save();
  }

  @override
  Future<void> seek(Duration position) async {
    final end = player.state.duration.inMilliseconds;
    await player.seek(
      Duration(milliseconds: position.inMilliseconds.clamp(0, end)),
    );
    publish();
  }

  @override
  Future<void> fastForward() =>
      seek(player.state.position + const Duration(seconds: 10));
  @override
  Future<void> rewind() =>
      seek(player.state.position - const Duration(seconds: 10));
  @override
  Future<void> stop() async {
    await save();
    file = null;
    await player.stop();
    mediaItem.add(null);
    await super.stop();
  }
}

class PlayerScreen extends StatefulWidget {
  const PlayerScreen(this.file, this.api, this.db, {super.key});
  final SavedFileRow file;
  final StrawHostApi api;
  final AppDatabase db;
  @override
  State<PlayerScreen> createState() => _PlayerScreenState();
}

class _PlayerScreenState extends State<PlayerScreen>
    with WidgetsBindingObserver {
  Playback? playback;
  String? error;
  StreamSubscription<String>? errors;
  Map<String, String> captions = {};
  @override
  void initState() {
    super.initState();
    WidgetsBinding.instance.addObserver(this);
    start();
  }

  Future<void> start() async {
    try {
      final handler = await Playback.instance;
      if (!mounted) return;
      playback = handler;
      errors = handler.player.stream.error.listen((s) {
        Diagnostics.record('Playback', s);
        if (mounted) setState(() => error = s);
      });
      if (widget.file.kind == MediaKind.video) {
        handler.video;
        setState(() {});
      }
      await handler.open(widget.file, widget.db);
      if (!mounted) return;
      setState(() {});
      captions = await widget.api.savedSubtitles(widget.file.contentUri);
      if (mounted) setState(() {});
    } catch (e, stack) {
      Diagnostics.record('Player', e, stack);
      if (mounted) setState(() => error = e.toString());
    }
  }

  @override
  void didChangeAppLifecycleState(AppLifecycleState state) {
    if (state == AppLifecycleState.paused &&
        widget.file.kind == MediaKind.video) {
      playback?.pause();
    }
  }

  @override
  void dispose() {
    WidgetsBinding.instance.removeObserver(this);
    errors?.cancel();
    if (widget.file.kind == MediaKind.video) {
      playback?.stop();
    } else {
      playback?.save();
    }
    super.dispose();
  }

  String clock(Duration d) => d.toString().split('.').first;
  @override
  Widget build(BuildContext context) {
    final h = playback;
    return Scaffold(
      appBar: AppBar(
        title: Text(fileLabel(widget.file.displayName)),
        actions: [
          IconButton(
            tooltip: 'Open with',
            icon: const Icon(Icons.open_in_new),
            onPressed: () async {
              await h?.pause();
              try {
                await widget.api.openFile(
                  widget.file.contentUri,
                  widget.file.mimeType,
                );
              } on PlatformException catch (e) {
                await widget.api.showToast(
                  e.message ?? 'Could not open this file.',
                );
              }
            },
          ),
        ],
      ),
      body: SafeArea(
        child: h == null && error == null
            ? const Center(child: CircularProgressIndicator())
            : error != null
            ? Center(child: Text('Playback error\n$error'))
            : StreamBuilder<Duration>(
                stream: h!.player.stream.position,
                builder: (context, snapshot) {
                  final s = h.player.state;
                  final end = s.duration.inMilliseconds;
                  return Column(
                    children: [
                      Expanded(
                        child: widget.file.kind == MediaKind.video
                            ? Video(
                                controller: h.video,
                                controls: NoVideoControls,
                              )
                            : const Center(
                                child: Icon(Icons.headphones, size: 100),
                              ),
                      ),
                      Slider(
                        min: 0,
                        max: end > 0 ? end.toDouble() : 1,
                        value: s.position.inMilliseconds
                            .clamp(0, end)
                            .toDouble(),
                        onChanged: (v) =>
                            h.seek(Duration(milliseconds: v.round())),
                      ),
                      Text('${clock(s.position)} / ${clock(s.duration)}'),
                      Wrap(
                        alignment: WrapAlignment.center,
                        crossAxisAlignment: WrapCrossAlignment.center,
                        children: [
                          IconButton(
                            tooltip: 'Back 10 seconds',
                            icon: const Icon(Icons.replay_10),
                            onPressed: h.rewind,
                          ),
                          StreamBuilder<bool>(
                            stream: h.player.stream.playing,
                            builder: (_, snap) => IconButton.filled(
                              tooltip: h.player.state.playing
                                  ? 'Pause'
                                  : 'Play',
                              icon: Icon(
                                h.player.state.playing
                                    ? Icons.pause
                                    : Icons.play_arrow,
                              ),
                              onPressed: () async {
                                if (h.player.state.playing) {
                                  await h.pause();
                                } else {
                                  await h.play();
                                }
                                if (mounted) setState(() {});
                              },
                            ),
                          ),
                          IconButton(
                            tooltip: 'Forward 10 seconds',
                            icon: const Icon(Icons.forward_10),
                            onPressed: h.fastForward,
                          ),
                          PopupMenuButton<double>(
                            tooltip: 'Speed',
                            onSelected: (r) async {
                              await h.player.setRate(r);
                              h.publish();
                              if (mounted) setState(() {});
                            },
                            itemBuilder: (_) => [
                              for (var i = 2; i <= 8; i++)
                                PopupMenuItem(
                                  value: i / 4,
                                  child: Text('${i / 4}×'),
                                ),
                            ],
                            child: Padding(
                              padding: const EdgeInsets.all(12),
                              child: Text('${s.rate}×'),
                            ),
                          ),
                          if (widget.file.kind == MediaKind.video)
                            PopupMenuButton<SubtitleTrack>(
                              tooltip: 'Subtitles',
                              icon: const Icon(Icons.closed_caption_outlined),
                              onSelected: h.player.setSubtitleTrack,
                              itemBuilder: (_) => [
                                PopupMenuItem(
                                  value: SubtitleTrack.no(),
                                  child: const Text('Off'),
                                ),
                                for (final t
                                    in h.player.state.tracks.subtitle.where(
                                      (t) =>
                                          t.id != 'auto' &&
                                          t.id != 'no' &&
                                          !t.data,
                                    ))
                                  PopupMenuItem(
                                    value: t,
                                    child: Text(
                                      t.title ?? t.language ?? 'Track ${t.id}',
                                    ),
                                  ),
                                for (final entry in captions.entries)
                                  PopupMenuItem(
                                    value: SubtitleTrack.data(
                                      entry.value,
                                      title: entry.key,
                                    ),
                                    child: Text(entry.key),
                                  ),
                              ],
                            ),
                        ],
                      ),
                    ],
                  );
                },
              ),
      ),
    );
  }
}
