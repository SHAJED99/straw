package io.github.shajed99.straw.data

import android.util.Log
import io.github.shajed99.straw.bridge.EnqueueRequest
import io.github.shajed99.straw.bridge.TaskEvent
import io.github.shajed99.straw.bridge.TaskStage
import io.github.shajed99.straw.bridge.TaskStatus
import io.github.shajed99.straw.core.Clock
import io.github.shajed99.straw.core.RAW_ERROR_MAX_BYTES
import io.github.shajed99.straw.core.cutUtf8
import io.github.shajed99.straw.errors.ErrorCode
import io.github.shajed99.straw.errors.StrawError
import io.github.shajed99.straw.pipeline.DownloadPlan
import io.github.shajed99.straw.pipeline.FileTask
import io.github.shajed99.straw.queue.ProgressThrottle
import io.github.shajed99.straw.queue.TaskEventBus
import io.github.shajed99.straw.queue.TaskStateMachine
import io.github.shajed99.straw.storage.FileNamer
import io.github.shajed99.straw.storage.FinalFile
import io.github.shajed99.straw.storage.OutputTarget
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.concurrent.ConcurrentHashMap

/** Byte progress of a running task. */
data class Progress(
    val downloadedBytes: Long,
    val totalBytes: Long?,
    val speedBps: Long?,
    val etaSec: Long?,
) {
    /** 0.0–100.0, or null when the total is unknown. */
    val percent: Double?
        get() = percentOf(downloadedBytes, totalBytes)
}

internal fun percentOf(downloaded: Long, total: Long?): Double? =
    if (total == null || total <= 0) null else (downloaded * 100.0 / total).coerceIn(0.0, 100.0)

/**
 * The only writer of the `tasks` table (SDD 7.4; SRS-DL-03, DL-09, INP-08).
 *
 * Every read-check-write runs under one [Mutex], so two callers cannot both move the same task.
 * Speed and time left are kept in memory only; bytes are written at most every 5 s and on every
 * status change.
 */
class TaskRepository(
    private val dao: TaskDao,
    private val bus: TaskEventBus,
    private val clock: Clock,
    private val throttle: ProgressThrottle = ProgressThrottle(clock),
) {
    private val mutex = Mutex()
    private val live = ConcurrentHashMap<Long, Progress>()
    /** 0–100 of the current media step (MERGING, CONVERTING) of a PROCESSING task; memory only. */
    private val stepPercent = ConcurrentHashMap<Long, Double>()
    /** Ids of PROCESSING tasks, so the scheduler can decide without a database read. */
    private val processingIds = ConcurrentHashMap.newKeySet<Long>()
    private val changeFlow = MutableSharedFlow<Unit>(
        extraBufferCapacity = 1,
        onBufferOverflow = BufferOverflow.DROP_OLDEST,
    )

    /** Fires on every insert, status change and removal. */
    val changes: Flow<Unit> = changeFlow.asSharedFlow()

    /** Adds the requests as QUEUED tasks, in order. Returns their ids in the same order. */
    suspend fun insert(requests: List<EnqueueRequest>): List<Long> {
        if (requests.isEmpty()) return emptyList()
        val now = clock.nowMs()
        val rows = requests.map { r ->
            TaskEntity(
                sourceUrl = r.url,
                normalisedUrl = r.normalisedUrl,
                title = r.title,
                thumbnailUrl = r.thumbnailUrl,
                durationSec = r.durationSec,
                kind = r.choice.kind,
                maxHeight = r.choice.maxHeight?.toInt(),
                audioFormat = r.choice.audioFormat,
                subtitleLangs = r.subtitleLangs.joinToString(","),
                infoToken = r.infoToken,
                fileRequest = r.fileTask()?.toJson(),
                secret = r.secret,
                createdAtMs = now,
                updatedAtMs = now,
                customName = FileNamer.cleanCustomName(r.outputName),
                customTreeUri = FileNamer.cleanTreeUri(r.outputTreeUri),
            )
        }
        val ids = mutex.withLock { dao.insertAll(rows) }
        ids.zip(rows).forEach { (id, row) -> bus.emit(eventOf(row.copy(id = id))) }
        changeFlow.tryEmit(Unit)
        return ids
    }

    suspend fun get(id: Long): TaskEntity? = dao.get(id)

    /** Id of a queued, running, paused or waiting task with this normalised URL, or null (SRS-INP-08). */
    suspend fun findActive(normalisedUrl: String): Long? = dao.findByUrl(normalisedUrl, ACTIVE)

    /** Id of a Failed task with this normalised URL, or null. */
    suspend fun findFailed(normalisedUrl: String): Long? =
        dao.findByUrl(normalisedUrl, listOf(TaskStatus.FAILED))

    /** Queues a Failed task again with the format picked now (SRS-INP-09). False if it is not Failed. */
    suspend fun requeueFailed(id: Long, r: EnqueueRequest): Boolean {
        if (dao.get(id)?.status != TaskStatus.FAILED) return false
        return move(id, TaskStatus.QUEUED, null, null) {
            it.copy(
                sourceUrl = r.url,
                // What a private tab called it stays private.
                title = r.title ?: it.title.takeIf { _ -> r.secret || !it.secret },
                thumbnailUrl = r.thumbnailUrl ?: it.thumbnailUrl,
                durationSec = r.durationSec ?: it.durationSec,
                kind = r.choice.kind,
                maxHeight = r.choice.maxHeight?.toInt(),
                audioFormat = r.choice.audioFormat,
                subtitleLangs = r.subtitleLangs.joinToString(","),
                infoToken = r.infoToken,
                fileRequest = r.fileTask()?.toJson(),
                secret = r.secret,
                customName = FileNamer.cleanCustomName(r.outputName),
                customTreeUri = FileNamer.cleanTreeUri(r.outputTreeUri),
                formatLabel = null,
                estimatedBytes = null,
                totalBytes = null,
                downloadedBytes = 0,
            )
        }
    }

    suspend fun byStatus(status: TaskStatus): List<TaskEntity> = dao.byStatus(status)

    suspend fun nextQueued(limit: Int): List<TaskEntity> =
        if (limit <= 0) emptyList() else dao.nextQueued(limit)

    /**
     * Moves a task to [to] if TaskStateMachine allows it, persists it and emits a status event.
     * FAILED stores [error] (E99 when null); FAILED → QUEUED (retry) clears the error and the
     * retry count. Returns false, and logs, when the move is not allowed or the task is gone.
     */
    suspend fun transition(
        id: Long,
        to: TaskStatus,
        stage: TaskStage? = null,
        error: StrawError? = null,
        /** When set, the task moves only if it is in one of these states right now. */
        from: Set<TaskStatus>? = null,
    ): Boolean = move(id, to, stage, error, from) { it }

    /** DOWNLOADING or PROCESSING → COMPLETED, storing the saved file. False if not allowed. */
    suspend fun complete(id: Long, result: FinalFile, thumbnailPath: String?): Boolean =
        move(id, TaskStatus.COMPLETED, null, null) {
            it.copy(
                outputUri = result.uri,
                outputName = result.displayName,
                outputMime = result.mime,
                outputBytes = result.sizeBytes,
                thumbnailPath = thumbnailPath,
            )
        }

    private suspend fun move(
        id: Long,
        to: TaskStatus,
        stage: TaskStage?,
        error: StrawError?,
        from: Set<TaskStatus>? = null,
        patch: (TaskEntity) -> TaskEntity,
    ): Boolean {
        val updated = mutex.withLock {
            val t = dao.get(id) ?: return false
            if (from != null && t.status !in from) return false
            if (!TaskStateMachine.canMove(t.status, to)) {
                Log.w(TAG, "task $id: refused ${t.status} → $to")
                return false
            }
            var u = t.copy(status = to, stage = stage, updatedAtMs = clock.nowMs())
            live[id]?.let { p ->
                u = u.copy(downloadedBytes = p.downloadedBytes, totalBytes = p.totalBytes ?: t.totalBytes)
            }
            when {
                to == TaskStatus.FAILED -> u = u.copy(
                    errorCode = (error?.code ?: ErrorCode.E99).name,
                    rawError = (error?.raw ?: error?.message)?.cutUtf8(RAW_ERROR_MAX_BYTES),
                )
                to == TaskStatus.QUEUED && t.status == TaskStatus.FAILED ->
                    // Never retry a rejected media URL from cached metadata. Keep
                    // local parts and preserve the fast retry for processing/storage.
                    u = u.copy(
                        errorCode = null, rawError = null, attempt = 0,
                        infoToken = if (t.errorCode in listOf("E06", "E10")) t.infoToken else null,
                    )
            }
            if (to !in TaskStateMachine.running) {
                live.remove(id)
                throttle.forget(id)
            }
            stepPercent.remove(id)
            if (to == TaskStatus.PROCESSING) processingIds.add(id) else processingIds.remove(id)
            u = patch(u)
            dao.update(u)
            u
        }
        if (to == TaskStatus.FAILED) {
            val http = Regex("""(?i)HTTP(?: Error)?[ :]+([45]\d\d)\b""")
                .find(updated.rawError.orEmpty())?.groupValues?.get(1)
            io.github.shajed99.straw.core.Diagnostics.record(
                "Download ${updated.errorCode} bytes=${updated.downloadedBytes}" +
                    (http?.let { " HTTP $it" } ?: "")
            )
        }
        bus.emit(eventOf(updated))
        changeFlow.tryEmit(Unit)
        return true
    }

    /** Changes the stage of a running task; ignored otherwise. */
    suspend fun setStage(id: Long, stage: TaskStage) {
        val updated = mutex.withLock {
            val t = dao.get(id) ?: return
            if (t.status !in TaskStateMachine.running || t.stage == stage) return
            stepPercent.remove(id)
            t.copy(stage = stage, updatedAtMs = clock.nowMs()).also { dao.update(it) }
        }
        bus.emit(eventOf(updated))
    }

    /** Percent (0–100) of the current media step of a PROCESSING task; emits through ProgressThrottle. */
    suspend fun stepProgress(id: Long, percent: Double) {
        stepPercent[id] = percent.coerceIn(0.0, 100.0)
        if (!throttle.check(id).emit) return
        val t = dao.get(id)
        if (t == null || t.status != TaskStatus.PROCESSING) {
            stepPercent.remove(id)
            return
        }
        bus.emit(eventOf(t))
    }

    /** Stores the network retries used so far (0–3, SRS-DL-07). */
    suspend fun setAttempt(id: Long, attempt: Int) {
        mutex.withLock {
            val t = dao.get(id) ?: return
            dao.update(t.copy(attempt = attempt, updatedAtMs = clock.nowMs()))
        }
    }

    /** Stores what the run resolved: title, thumbnail and duration (kept if null), size estimate and label. */
    suspend fun setPlan(id: Long, plan: DownloadPlan, title: String?, thumbnailUrl: String?, durationSec: Long?, infoToken: String? = null) {
        val updated = mutex.withLock {
            val t = dao.get(id) ?: return
            t.copy(
                title = title ?: t.title,
                thumbnailUrl = thumbnailUrl ?: t.thumbnailUrl,
                durationSec = durationSec ?: t.durationSec,
                infoToken = infoToken ?: t.infoToken,
                estimatedBytes = plan.estimatedBytes,
                totalBytes = t.totalBytes ?: plan.estimatedBytes,
                formatLabel = plan.label,
                updatedAtMs = clock.nowMs(),
            ).also { dao.update(it) }
        }
        bus.emit(eventOf(updated))
        changeFlow.tryEmit(Unit)
    }

    /** Remembers where the file is being saved, so a later run can discard a leftover. */
    suspend fun setOutput(id: Long, target: OutputTarget) {
        mutex.withLock {
            val t = dao.get(id) ?: return
            dao.update(
                t.copy(
                    outputUri = target.location,
                    outputName = target.displayName,
                    outputMime = target.mime,
                    updatedAtMs = clock.nowMs(),
                ),
            )
        }
    }

    /** Forgets a discarded output location. */
    suspend fun clearOutput(id: Long) {
        mutex.withLock {
            val t = dao.get(id) ?: return
            if (t.outputUri == null) return
            dao.update(t.copy(outputUri = null, outputName = null, outputMime = null, updatedAtMs = clock.nowMs()))
        }
    }

    /** Emits through ProgressThrottle (≤ 1 per 500 ms); persists at most every 5 s. */
    suspend fun progress(id: Long, p: Progress) {
        live[id] = p
        val d = throttle.check(id)
        if (!d.emit && !d.persist) return
        val event = mutex.withLock {
            val t = dao.get(id)
            if (t == null || t.status !in TaskStateMachine.running) {
                live.remove(id)
                return
            }
            val u = if (d.persist) {
                t.copy(
                    downloadedBytes = p.downloadedBytes,
                    totalBytes = p.totalBytes ?: t.totalBytes,
                    updatedAtMs = clock.nowMs(),
                ).also { dao.update(it) }
            } else t
            if (d.emit) eventOf(u) else null
        }
        event?.let(bus::emit)
    }

    /** True while the task is PROCESSING: it can no longer be paused and needs no network (PRD task states). */
    fun isProcessing(id: Long): Boolean = id in processingIds

    /** Last progress of a running task, with speed and time left, for snapshots. */
    fun liveProgress(id: Long): Progress? = live[id]

    /** Tasks Home shows: everything except Cancelled and Completed-and-imported. */
    suspend fun visible(): List<TaskEntity> = dao.visible()

    /** Completed tasks the Flutter library has not imported yet. */
    suspend fun takeCompleted(): List<TaskEntity> = dao.completedNotImported()

    /** Deletes the rows once the library holds them. */
    suspend fun markImported(ids: List<Long>) {
        if (ids.isEmpty()) return
        mutex.withLock { dao.delete(ids) }
        changeFlow.tryEmit(Unit)
    }

    /** Deletes the row. The caller stops the task and deletes its files first. */
    suspend fun remove(id: Long) {
        mutex.withLock { dao.delete(listOf(id)) }
        live.remove(id)
        stepPercent.remove(id)
        processingIds.remove(id)
        throttle.forget(id)
        changeFlow.tryEmit(Unit)
    }

    /**
     * Deletes a cancelled task's row with its link. Kept while a half-saved file recorded in it is
     * still on disk, so the next start can delete that file.
     */
    suspend fun removeCancelled(id: Long) {
        val task = dao.get(id) ?: return
        if (task.status != TaskStatus.CANCELLED) return
        if (task.outputUri?.let { it.startsWith("/") && java.io.File(it).exists() } == true) return
        remove(id)
    }

    /** DOWNLOADING, PROCESSING, WAITING_FOR_NETWORK → QUEUED (SRS-DL-09). Returns the count. */
    suspend fun recoverAfterProcessStart(): Int {
        var moved = 0
        for (status in RECOVER) {
            for (t in dao.byStatus(status)) {
                if (transition(t.id, TaskStatus.QUEUED)) moved++
            }
        }
        return moved
    }

    /** True when any task is Queued, Downloading, Processing or Waiting for network. */
    suspend fun hasWork(): Boolean = dao.workCount() > 0

    fun eventOf(t: TaskEntity): TaskEvent {
        val p = live[t.id]
        val downloaded = p?.downloadedBytes ?: t.downloadedBytes
        val total = p?.totalBytes ?: t.totalBytes
        return TaskEvent(
            taskId = t.id,
            status = t.status,
            stage = t.stage,
            // While processing, the bar shows the media step; the byte counts stay as downloaded.
            percent = if (t.status == TaskStatus.PROCESSING) stepPercent[t.id] else percentOf(downloaded, total),
            downloadedBytes = downloaded,
            totalBytes = total,
            speedBps = p?.speedBps,
            etaSec = p?.etaSec,
            errorCode = t.errorCode,
        )
    }

    private companion object {
        const val TAG = "Straw"
        val ACTIVE = TaskStatus.entries.filterNot { it in TaskStateMachine.terminal || it == TaskStatus.FAILED }
        val RECOVER = listOf(TaskStatus.DOWNLOADING, TaskStatus.PROCESSING, TaskStatus.WAITING_FOR_NETWORK)
    }
}

/** The file the browser asked for; null for a video. */
internal fun EnqueueRequest.fileTask() = file?.let { FileTask(it.name, it.mimeType, it.sizeBytes, it.userAgent, it.referer, it.isPrivate) }

internal val EnqueueRequest.secret get() = isPrivate == true || file?.isPrivate == true
