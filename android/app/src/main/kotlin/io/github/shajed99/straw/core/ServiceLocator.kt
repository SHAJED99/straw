package io.github.shajed99.straw.core

import android.app.Application
import android.content.Context
import android.util.Log
import com.yausername.aria2c.Aria2c
import com.yausername.youtubedl_android.YoutubeDL
import io.github.shajed99.straw.data.ConfigStore
import io.github.shajed99.straw.data.InfoCache
import io.github.shajed99.straw.data.NativeDb
import io.github.shajed99.straw.data.TaskEntity
import io.github.shajed99.straw.data.TaskRepository
import io.github.shajed99.straw.errors.ErrorCode
import io.github.shajed99.straw.errors.StrawError
import io.github.shajed99.straw.notify.Notifications
import io.github.shajed99.straw.pipeline.InfoFetcher
import io.github.shajed99.straw.pipeline.YtDlpRunner
import io.github.shajed99.straw.queue.NetworkMonitor
import io.github.shajed99.straw.queue.QueueStarter
import io.github.shajed99.straw.queue.TaskEventBus
import io.github.shajed99.straw.queue.TaskOutcome
import io.github.shajed99.straw.queue.TaskRun
import io.github.shajed99.straw.queue.TaskScheduler
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import java.io.File

/**
 * Manual wiring for the native layer (SDD 7.2, D-09). Singletons are added here as
 * their classes are built: the pipeline and engine come later in Phase 3.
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
        config = ConfigStore(app.getSharedPreferences(ConfigStore.PREFS, Context.MODE_PRIVATE))
        tasks = TaskRepository(db.tasks(), bus, clock)
        network = NetworkMonitor(app)
        notifications = Notifications(app).also { it.createChannels() }
        scheduler = TaskScheduler(tasks, config.changes, network.state, ::runnerFor, notifications)
        infoCache = InfoCache(File(app.cacheDir, "info"), clock)
        // JsChallengeBridge.ytDlpArgs() joins extraArgs with the engine work (D-10).
        ytdlp = YtDlpRunner(engineReady, File(app.cacheDir, "ytdlp"))
        info = InfoFetcher(ytdlp, infoCache)

        scope.launch {
            try {
                val t0 = clock.nowMs()
                YoutubeDL.getInstance().init(app)
                Aria2c.getInstance().init(app)
                Log.i(TAG, "engine ready in ${clock.nowMs() - t0} ms")
                ready.complete(Unit)
            } catch (t: Throwable) {
                // Every pipeline call awaits engineReady; a failure fails tasks with E99 and this cause.
                Log.e(TAG, "engine init failed", t)
                ready.completeExceptionally(t)
            }
        }
        recovered = scope.async {
            // A process that died mid-download left tasks Downloading; put them back in the queue.
            val moved = tasks.recoverAfterProcessStart()
            if (moved > 0) Log.i(TAG, "recovered $moved task(s) to Queued")
            infoCache.deleteOlderThan()
        }
        scope.launch {
            recovered.await()
            if (tasks.hasWork()) QueueStarter.ensureRunning(app)
        }
    }

    /** Until the pipeline exists (Phase 3), every task fails cleanly with E99. */
    private fun runnerFor(task: TaskEntity): TaskRun = TaskRun {
        TaskOutcome.Failed(StrawError(ErrorCode.E99, "The download pipeline is not built yet"))
    }
}
