package io.github.shajed99.straw.core

import android.app.ActivityManager
import android.app.Application
import android.content.Context
import android.util.Log
import com.yausername.aria2c.Aria2c
import com.yausername.youtubedl_android.YoutubeDL
import com.yausername.youtubedl_android.YoutubeDLRequest
import io.github.shajed99.straw.BuildConfig
import io.github.shajed99.straw.data.ConfigStore
import io.github.shajed99.straw.media.MuxerSupport
import io.github.shajed99.straw.data.InfoCache
import io.github.shajed99.straw.data.NativeDb
import io.github.shajed99.straw.data.TaskEntity
import io.github.shajed99.straw.data.TaskRepository
import io.github.shajed99.straw.engine.EngineGate
import io.github.shajed99.straw.engine.EngineManager
import io.github.shajed99.straw.engine.EngineUpdater
import io.github.shajed99.straw.engine.JsChallengeBridge
import io.github.shajed99.straw.notify.Notifications
import io.github.shajed99.straw.pipeline.FileDownloader
import io.github.shajed99.straw.pipeline.InfoFetcher
import io.github.shajed99.straw.pipeline.PartDownloader
import io.github.shajed99.straw.pipeline.Processor
import io.github.shajed99.straw.pipeline.TaskRunner
import io.github.shajed99.straw.pipeline.YtDlpRunner
import io.github.shajed99.straw.queue.NetworkMonitor
import io.github.shajed99.straw.queue.QueueStarter
import io.github.shajed99.straw.queue.TaskEventBus
import io.github.shajed99.straw.queue.TaskRun
import io.github.shajed99.straw.queue.TaskScheduler
import io.github.shajed99.straw.storage.OutputTargetFactory
import io.github.shajed99.straw.storage.WorkDirs
import io.github.shajed99.straw.update.HttpsClient
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File

/**
 * Manual wiring for the native layer (SDD 7.2, D-09). Singletons are added here as
 * their classes are built.
 */
object ServiceLocator {
    private const val TAG = "Straw"

    lateinit var app: Application
        private set
    lateinit var db: NativeDb
        private set
    lateinit var config: ConfigStore
        private set
    val bus = TaskEventBus()
    lateinit var tasks: TaskRepository
        private set
    lateinit var network: NetworkMonitor
        private set
    lateinit var notifications: Notifications
        private set
    lateinit var scheduler: TaskScheduler
        private set
    lateinit var infoCache: InfoCache
        private set
    lateinit var ytdlp: YtDlpRunner
        private set
    lateinit var info: InfoFetcher
        private set
    lateinit var downloader: PartDownloader
        private set
    lateinit var targets: OutputTargetFactory
        private set
    lateinit var workDirs: WorkDirs
        private set
    lateinit var thumbsDir: File
        private set
    val processor = Processor()
    private val files = FileDownloader({ runCatching { android.webkit.CookieManager.getInstance().getCookie(it) }.getOrNull() })
    /** SRS-DL-21: parts one after the other on low-RAM phones. */
    var lowRam = false
    lateinit var muxerSupport: MuxerSupport
        private set
    lateinit var http: HttpsClient
        private set
    val engineGate = EngineGate()
    lateinit var jsBridge: JsChallengeBridge
        private set
    lateinit var engine: EngineManager
        private set
    val clock: Clock = Clock.SYSTEM
    val dispatchers = AppDispatchers()

    /** Long-lived scope for start-up work and the queue. */
    val scope = CoroutineScope(SupervisorJob() + dispatchers.io)

    private val ready = CompletableDeferred<Unit>()

    /** Completes when YoutubeDL and Aria2c are initialised (first run unpacks Python). */
    val engineReady: Deferred<Unit> get() = ready

    /** Completes when interrupted tasks are back in the queue; the worker waits for it. */
    lateinit var recovered: Deferred<Unit>
        private set

    @Volatile private var initialised = false

    fun init(app: Application) {
        if (initialised) return
        initialised = true
        this.app = app
        db = NativeDb.open(app)
        val prefs = app.getSharedPreferences(ConfigStore.PREFS, Context.MODE_PRIVATE)
        config = ConfigStore(prefs)
        muxerSupport = MuxerSupport(prefs, File(app.cacheDir, "muxer"))
        tasks = TaskRepository(db.tasks(), bus, clock)
        network = NetworkMonitor(app)
        notifications = Notifications(app).also { it.createChannels() }
        lowRam = (app.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager).isLowRamDevice
        workDirs = WorkDirs(File(app.filesDir, "tasks"))
        thumbsDir = File(app.filesDir, "thumbs")
        targets = OutputTargetFactory(app, config)
        scheduler = TaskScheduler(tasks, config.changes, network.state, ::runnerFor, notifications,
            ::finishCancelled, { workDirs.delete(it) }, ::prepareEngine)
        infoCache = InfoCache(File(app.cacheDir, "info"), clock)
        http = HttpsClient("Straw/${BuildConfig.VERSION_NAME}")
        jsBridge = JsChallengeBridge(app)
        ytdlp = YtDlpRunner(engineReady, File(app.cacheDir, "ytdlp"), engineGate) {
            if (jsBridge.ensureStarted()) jsBridge.ytDlpArgs() else emptyList()
        }
        val engineFile = File(app.noBackupFilesDir, "youtubedl-android/yt-dlp/yt-dlp")
        engine = EngineManager(
            prefs = prefs,
            updater = EngineUpdater(http, engineFile) {
                YoutubeDL.getInstance().execute(YoutubeDLRequest(emptyList<String>()).addOption("--version")).out
            },
            gate = engineGate,
            queueBusy = scheduler.isBusy,
            unmetered = { network.state.value.unmetered },
            clock = clock,
            bundledVersion = BuildConfig.BUNDLED_YTDLP,
            libraryVersion = { YoutubeDL.getInstance().version(app) },
            reinstallBundled = {
                engineFile.delete()
                YoutubeDL.getInstance().init_ytdlp(app, engineFile.parentFile!!)
            },
            scope = scope,
            downloadsAllowed = { network.state.value.allows(config.config.wifiOnly) },
            onInstalled = infoCache::clear,
        )
        info = InfoFetcher(ytdlp, infoCache)
        downloader = PartDownloader(ytdlp)

        scope.launch {
            try {
                val t0 = clock.nowMs()
                YoutubeDL.getInstance().init(app)
                Aria2c.getInstance().init(app)
                engine.syncBundled()
                jsBridge.installPlugin()
                Log.i(TAG, "engine ready in ${clock.nowMs() - t0} ms")
                ready.complete(Unit)
            } catch (t: Throwable) {
                // Every pipeline call awaits engineReady; a failure fails tasks with E99 and this cause.
                Log.e(TAG, "engine init failed", t)
                ready.completeExceptionally(t)
            }
        }
        scope.launch {
            bus.events.collect { event ->
                runCatching { notifications.progress(event) { tasks.get(event.taskId)?.let { it.customName ?: it.title } } }
                    .onFailure { Log.w(TAG, "Cannot show task progress", it) }
            }
        }
        recovered = scope.async {
            // A process that died mid-download left tasks Downloading; put them back in the queue.
            val moved = tasks.recoverAfterProcessStart()
            if (moved > 0) Log.i(TAG, "recovered $moved task(s) to Queued")
            runCatching { io.github.shajed99.straw.storage.PendingCleanup.run(app, tasks, targets) }
                .onFailure { Log.w(TAG, "Startup cleanup incomplete", it) }
            infoCache.deleteOlderThan()
            runCatching { io.github.shajed99.straw.update.AppInstaller.recover() }
                .onFailure { Log.w(TAG, "Update recovery failed", it) }
        }
        scope.launch {
            QueueStarter.dropOldQueue(app)
            recovered.await()
            if (tasks.hasWork()) QueueStarter.ensureRunning(app)
        }
    }

    /** Before a lookup or a first task: waits for the engine and updates a bundled one (SRS-ENG-07). */
    suspend fun prepareEngine() {
        try {
            engineReady.await()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Throwable) {
            return // YtDlpRunner reports the cause
        }
        // Right after a cold start Android may report no network for a moment.
        withTimeoutOrNull(3_000) { network.state.first { it.connected } }
        engine.updateBundled()
    }

    private fun runnerFor(task: TaskEntity): TaskRun =
        TaskRunner(task, tasks, info, downloader, processor, targets, workDirs, thumbsDir, lowRam, files) {
            muxerSupport.mp4Accepts("av01")
        }

    /** Cancel: the work dir and any half-saved file go within 5 s (SRS-DL-12). */
    suspend fun cleanUpCancelled(id: Long) {
        tasks.get(id)?.outputUri?.let { targets.discard(it) }
        workDirs.delete(id)
    }

    /** A cancelled task leaves nothing behind, not even its link. */
    suspend fun finishCancelled(id: Long) {
        cleanUpCancelled(id)
        tasks.removeCancelled(id)
    }
}
