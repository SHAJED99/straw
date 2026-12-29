package io.github.shajed99.straw.bridge

import io.github.shajed99.straw.core.ServiceLocator as sl
import io.github.shajed99.straw.queue.QueueStarter
import io.flutter.plugin.common.BinaryMessenger
import kotlinx.coroutines.Job
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.launch

class StrawApiImpl(activity: BridgeActivity, messenger: BinaryMessenger) : AndroidApi(activity) {
    private val tasks = sl.tasks
    private val folders = activity.contentResolver
    private companion object { val enqueueLock = Mutex() }
    val flutter = StrawFlutterApi(messenger)
    init {
        StrawHostApi.setUp(messenger, this)
        TaskEventsStreamHandler.register(messenger, object : TaskEventsStreamHandler() {
            private var subscription: Job? = null
            override fun onListen(p0: Any?, sink: PigeonEventSink<TaskEvent>) {
                subscription?.cancel()
                subscription = scope.launch { sl.bus.events.collect { sink.success(it) } }
            }
            override fun onCancel(p0: Any?) { subscription?.cancel() }
        })
    }

    private val selectedPlaylist = activity::selectedPlaylist

    override fun getBrowserInfo(url: String, durationSec: Long?, callback: (Result<MediaInfo>) -> Unit) {
        val playlist = selectedPlaylist()
        io(callback) {
            require(io.github.shajed99.straw.browser.BrowserSource.selected(url) != null)
            sl.prepareEngine()
            val (info, token) = sl.info.fetch(url, browser = true, durationSec = durationSec, playlist = playlist)
            val title = playlist?.displayTitle(url, info.title) ?: info.title
            info.copy(title = title).media(url, token, sl.muxerSupport.mp4Accepts("av01"))
        }
    }

    override fun getInfo(url: String, callback: (Result<MediaInfo>) -> Unit) = io(callback) {
        require(isWebUrl(url))
        sl.prepareEngine()
        val (info, token) = sl.info.fetch(url)
        info.media(url, token, sl.muxerSupport.mp4Accepts("av01"))
    }

    override fun getEntries(url: String, offset: Long, limit: Long, callback: (Result<EntryPage>) -> Unit) = io(callback) {
        require(isWebUrl(url) && offset in 0L..(Int.MAX_VALUE - 50).toLong() && limit in 1L..50L)
        val (entries, more) = sl.info.fetchEntries(url, offset.toInt(), limit.toInt())
        EntryPage(entries.page(offset), more && entries.isNotEmpty())
    }

    override fun enqueue(requests: List<EnqueueRequest>, callback: (Result<List<Long>>) -> Unit) = io(callback) {
        require(requests.isNotEmpty() && requests.all { isWebUrl(it.url) })
        for (request in requests) {
            val tree = io.github.shajed99.straw.storage.FileNamer.cleanTreeUri(request.outputTreeUri) ?: continue
            require(android.provider.DocumentsContract.isTreeUri(android.net.Uri.parse(tree)) &&
                folders.persistedUriPermissions.any { it.uri.toString() == tree && it.isWritePermission })
        }
        enqueueLock.withLock {
            val unique = requests.distinctBy { it.normalisedUrl }
            val ids = mutableListOf<Long>()
            for (r in unique) {
                if (tasks.findActive(r.normalisedUrl) != null) continue
                val failed = tasks.findFailed(r.normalisedUrl)
                if (failed == null) ids += tasks.insert(listOf(r))
                else if (requeue(failed, r)) ids += failed
            }
            if (ids.isEmpty()) throw FlutterError("ALREADY_QUEUED", "Already in downloads")
            QueueStarter.ensureRunning(sl.app)
            ids
        }
    }

    /** Sharing a failed video again restarts it. Parts of another format must not be reused. */
    private suspend fun requeue(id: Long, r: EnqueueRequest): Boolean {
        val old = tasks.get(id) ?: return false
        val same = old.kind == r.choice.kind && old.maxHeight == r.choice.maxHeight?.toInt() &&
            old.audioFormat == r.choice.audioFormat && old.subtitleLangs == r.subtitleLangs.joinToString(",")
        if (!same) sl.cleanUpCancelled(id)
        return tasks.requeueFailed(id, r)
    }

    override fun pause(taskId: Long, callback: (Result<Unit>) -> Unit) = io(callback) {
        if (!sl.scheduler.pause(taskId)) {
            check(tasks.get(taskId)?.status == TaskStatus.QUEUED && tasks.transition(taskId, TaskStatus.PAUSED))
        }
    }

    private suspend fun restart(id: Long, expected: TaskStatus) {
        check(tasks.get(id)?.status == expected && tasks.transition(id, TaskStatus.QUEUED))
        QueueStarter.ensureRunning(sl.app)
    }

    override fun resume(taskId: Long, callback: (Result<Unit>) -> Unit) = io(callback) { restart(taskId, TaskStatus.PAUSED) }
    override fun retry(taskId: Long, callback: (Result<Unit>) -> Unit) = io(callback) { restart(taskId, TaskStatus.FAILED) }
    override fun cancel(taskId: Long, callback: (Result<Unit>) -> Unit) = io(callback) {
        if (!sl.scheduler.cancel(taskId)) {
            check(tasks.get(taskId)?.status !in io.github.shajed99.straw.queue.TaskStateMachine.running)
            check(tasks.transition(taskId, TaskStatus.CANCELLED))
            sl.cleanUpCancelled(taskId)
        }
    }

    override fun remove(taskId: Long, callback: (Result<Unit>) -> Unit) = io(callback) {
        val task = tasks.get(taskId) ?: return@io
        check(task.status in setOf(TaskStatus.FAILED, TaskStatus.CANCELLED, TaskStatus.COMPLETED))
        if (task.status != TaskStatus.COMPLETED) sl.cleanUpCancelled(taskId)
        tasks.remove(taskId)
    }

    override fun listTasks(callback: (Result<List<TaskSnapshot>>) -> Unit) = io(callback) {
        tasks.visible().map { it.snapshot(tasks.eventOf(it)) }
    }
    override fun findActiveTask(normalisedUrl: String, callback: (Result<Long?>) -> Unit) =
        io(callback) { tasks.findActive(normalisedUrl) }
    override fun takeCompletedTasks(callback: (Result<List<CompletedTask>>) -> Unit) =
        io(callback) { tasks.takeCompleted().map { it.completed() } }
    override fun ackImported(taskIds: List<Long>, callback: (Result<Unit>) -> Unit) =
        io(callback) {
            val completed = tasks.takeCompleted().map { it.id }.toSet()
            tasks.markImported(taskIds.filter { it in completed })
        }

    override fun configure(config: DownloadConfig) {
        val previous = sl.config.config
        sl.config.config = config
        if (previous.wifiOnly && !config.wifiOnly) sl.scope.launch {
            sl.recovered.await()
            if (tasks.hasWork()) QueueStarter.ensureRunning(sl.app)
        }
    }
    override fun engineState() = sl.engine.state()
    override fun setEngineAutoCheck(enabled: Boolean) { sl.engine.autoCheck = enabled }
    override fun checkEngineUpdate(force: Boolean, callback: (Result<EngineState>) -> Unit) = io(callback) {
        sl.engineReady.await()
        sl.engine.check(force)
    }
    override fun updateEngine(callback: (Result<EngineState>) -> Unit) = io(callback) {
        sl.engineReady.await()
        sl.engine.update()
    }
}
