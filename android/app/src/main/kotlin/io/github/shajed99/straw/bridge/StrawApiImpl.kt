package io.github.shajed99.straw.bridge

import io.github.shajed99.straw.core.ServiceLocator as sl
import io.github.shajed99.straw.data.fileTask
import io.github.shajed99.straw.queue.QueueStarter
import io.flutter.plugin.common.BinaryMessenger
import io.github.shajed99.straw.errors.ErrorCode
import io.github.shajed99.straw.errors.StrawError
import io.github.shajed99.straw.pipeline.BrowserIdentity
import io.github.shajed99.straw.pipeline.FileDownloader
import io.github.shajed99.straw.pipeline.InfoFetcher
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.supervisorScope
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

    /** The one lookup that counts. Set on the main thread before its work begins, so no Cancel can miss it. */
    private var browserLookup: Job? = null
    override fun cancelBrowserLookup() {
        browserLookup?.cancel()
        browserLookup = null
    }
    /** The user moved on to another source, so the engine stops working on the previous one. */
    private fun startLookup(): Job {
        cancelBrowserLookup()
        return Job().also { browserLookup = it }
    }
    private suspend fun <T> whileWanted(turn: Job, work: suspend () -> T): T = supervisorScope {
        val next = async(start = CoroutineStart.LAZY) { work() }
        val link = turn.invokeOnCompletion { next.cancel() }
        try {
            next.await()
        } catch (e: CancellationException) {
            ensureActive()
            throw StrawError(ErrorCode.E99, "Lookup replaced")
        } finally {
            link.dispose()
        }
    }

    private val selectedPlaylist = activity::selectedPlaylist
    private val inPrivateTab = activity::inPrivateTab

    override fun getBrowserInfo(url: String, durationSec: Long?, isPrivate: Boolean, callback: (Result<MediaInfo>) -> Unit) {
        val playlist = selectedPlaylist()
        val secret = isPrivate || inPrivateTab()
        val turn = startLookup()
        io(callback) {
            require(io.github.shajed99.straw.browser.BrowserSource.page(url) != null)
            val (info, token) = whileWanted(turn) {
                sl.prepareEngine()
                sl.info.fetch(url, InfoFetcher.PAGE_TIMEOUT_MS, browser = true, durationSec = durationSec, playlist = playlist, listAllowed = true, secret = secret)
            }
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

    override fun getEntries(url: String, offset: Long, limit: Long, isPrivate: Boolean, callback: (Result<EntryPage>) -> Unit) {
        val secret = isPrivate || inPrivateTab()
        io(callback) {
            require(isWebUrl(url) && offset in 0L..(Int.MAX_VALUE - 50).toLong() && limit in 1L..50L)
            val (entries, more) = sl.info.fetchEntries(url, offset.toInt(), limit.toInt(), secret)
            EntryPage(entries.page(offset), more && entries.isNotEmpty())
        }
    }

    override fun enqueue(requests: List<EnqueueRequest>, callback: (Result<List<Long>>) -> Unit) = io(callback) {
        require(requests.isNotEmpty() && requests.all { isWebUrl(it.url) && (it.choice.kind == MediaKind.FILE) == (it.file != null) })
        for (request in requests) {
            val tree = io.github.shajed99.straw.storage.FileNamer.cleanTreeUri(request.outputTreeUri) ?: continue
            if (tree == io.github.shajed99.straw.storage.FileNamer.STANDARD_FOLDER) continue
            if (!android.provider.DocumentsContract.isTreeUri(android.net.Uri.parse(tree)) ||
                folders.persistedUriPermissions.none { it.uri.toString() == tree && it.isWritePermission }) {
                throw FlutterError("FOLDER", "Straw can no longer save in this folder. Choose it again.")
            }
        }
        enqueueLock.withLock {
            val unique = requests.distinctBy { it.normalisedUrl }
            val ids = mutableListOf<Long>()
            for (r in unique) {
                if (tasks.findActive(r.normalisedUrl) != null) continue
                // Before the task exists: a running queue may start it at once.
                val video = r.infoToken?.let(sl.info::confirm)
                // A finished file that could not be saved stays for Retry. The same address may give another one now.
                val failed = tasks.findFailed(r.normalisedUrl)?.takeUnless { java.io.File(sl.workDirs.of(it), FileDownloader.DONE).exists() }
                if (failed == null) ids += tasks.insert(listOf(r)).onEach { id ->
                    video?.let { BrowserIdentity.remember(r.url, it, sl.workDirs.of(id)) }
                }
                else if (requeue(failed, r, video)) ids += failed
            }
            if (ids.isEmpty()) throw FlutterError("ALREADY_QUEUED", "Already in downloads")
            QueueStarter.ensureRunning(sl.app)
            ids
        }
    }

    /** Sharing a failed video again restarts it. Parts of another format or video must not be reused. */
    private suspend fun requeue(id: Long, r: EnqueueRequest, video: String?): Boolean {
        val old = tasks.get(id) ?: return false
        val same = old.kind == r.choice.kind && old.maxHeight == r.choice.maxHeight?.toInt() &&
            old.audioFormat == r.choice.audioFormat && old.subtitleLangs == r.subtitleLangs.joinToString(",") &&
            (r.fileTask()?.continues(old, r.url) ?: BrowserIdentity.sameParts(r.url, video, sl.workDirs.of(id)))
        if (!same) sl.cleanUpCancelled(id)
        video?.let { BrowserIdentity.remember(r.url, it, sl.workDirs.of(id)) }
        return tasks.requeueFailed(id, r)
    }

    override fun pause(taskId: Long, callback: (Result<Unit>) -> Unit) = io(callback) {
        if (!stopTask(taskId, TaskStatus.PAUSED, setOf(TaskStatus.QUEUED), sl.scheduler::pause)) {
            throw FlutterError("E99", "This download can't be paused right now.")
        }
    }

    /**
     * Stops a running task through the scheduler, or moves an idle one itself. Between "queued" and
     * "running" neither works for a moment, so it tries again: a task must never look stopped while
     * it runs. True when the task is stopping or already in [to].
     */
    private suspend fun stopTask(id: Long, to: TaskStatus, idle: Set<TaskStatus>, stop: (Long) -> Boolean): Boolean {
        repeat(20) {
            if (stop(id)) return true
            if (tasks.transition(id, to, from = idle)) {
                if (to == TaskStatus.CANCELLED) sl.finishCancelled(id)
                return true
            }
            val status = tasks.get(id)?.status
            if (status == to || status == null && to == TaskStatus.CANCELLED) return true
            if (status != TaskStatus.DOWNLOADING && status !in idle) return false
            kotlinx.coroutines.delay(50)
        }
        return false
    }

    private suspend fun restart(id: Long, expected: TaskStatus) {
        check(tasks.get(id)?.status == expected && tasks.transition(id, TaskStatus.QUEUED))
        QueueStarter.ensureRunning(sl.app)
    }

    override fun resume(taskId: Long, callback: (Result<Unit>) -> Unit) = io(callback) { restart(taskId, TaskStatus.PAUSED) }
    override fun retry(taskId: Long, callback: (Result<Unit>) -> Unit) = io(callback) { restart(taskId, TaskStatus.FAILED) }
    override fun cancel(taskId: Long, callback: (Result<Unit>) -> Unit) = io(callback) {
        val idle = setOf(TaskStatus.QUEUED, TaskStatus.PAUSED, TaskStatus.WAITING_FOR_NETWORK, TaskStatus.FAILED)
        if (!stopTask(taskId, TaskStatus.CANCELLED, idle, sl.scheduler::cancel)) {
            throw FlutterError("E99", "This download can't be cancelled right now.")
        }
    }

    override fun remove(taskId: Long, callback: (Result<Unit>) -> Unit) = io(callback) {
        // In one step: a task that was started again meanwhile, or even finished, stays.
        if (tasks.transition(taskId, TaskStatus.CANCELLED, from = setOf(TaskStatus.FAILED))) sl.finishCancelled(taskId)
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
