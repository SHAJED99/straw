package io.github.shajed99.straw.core

import android.app.Application
import android.content.Context
import android.util.Log
import com.yausername.aria2c.Aria2c
import com.yausername.youtubedl_android.YoutubeDL
import io.github.shajed99.straw.data.ConfigStore
import io.github.shajed99.straw.data.NativeDb
import io.github.shajed99.straw.data.TaskRepository
import io.github.shajed99.straw.queue.NetworkMonitor
import io.github.shajed99.straw.queue.TaskEventBus
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * Manual wiring for the native layer (SDD 7.2, D-09). Singletons are added here as
 * their classes are built: the scheduler, engine and notifications come later in Phase 3.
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
    val clock: Clock = Clock.SYSTEM
    val dispatchers = AppDispatchers()

    /** Long-lived scope for start-up work and the queue. */
    val scope = CoroutineScope(SupervisorJob() + dispatchers.io)

    private val ready = CompletableDeferred<Unit>()

    /** Completes when YoutubeDL and Aria2c are initialised (first run unpacks Python). */
    val engineReady: Deferred<Unit> get() = ready

    @Volatile private var initialised = false

    fun init(app: Application) {
        if (initialised) return
        initialised = true
        this.app = app
        db = NativeDb.open(app)
        config = ConfigStore(app.getSharedPreferences(ConfigStore.PREFS, Context.MODE_PRIVATE))
        tasks = TaskRepository(db.tasks(), bus, clock)
        network = NetworkMonitor(app)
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
        scope.launch {
            // A process that died mid-download left tasks Downloading; put them back in the queue.
            val moved = tasks.recoverAfterProcessStart()
            if (moved > 0) Log.i(TAG, "recovered $moved task(s) to Queued")
        }
    }
}
