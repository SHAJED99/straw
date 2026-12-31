package io.github.shajed99.straw.pipeline

import android.util.Log
import android.webkit.MimeTypeMap
import io.github.shajed99.straw.bridge.FormatChoice
import io.github.shajed99.straw.bridge.MediaKind
import io.github.shajed99.straw.bridge.TaskStage
import io.github.shajed99.straw.bridge.TaskStatus
import io.github.shajed99.straw.data.Progress
import io.github.shajed99.straw.data.TaskEntity
import io.github.shajed99.straw.data.TaskRepository
import io.github.shajed99.straw.errors.ErrorCode
import io.github.shajed99.straw.errors.ErrorMapper
import io.github.shajed99.straw.errors.StrawError
import io.github.shajed99.straw.media.SubtitleConverter
import io.github.shajed99.straw.media.ThumbnailSaver
import io.github.shajed99.straw.queue.RetryPolicy
import io.github.shajed99.straw.queue.TaskOutcome
import io.github.shajed99.straw.queue.TaskRun
import io.github.shajed99.straw.storage.FinalFile
import io.github.shajed99.straw.storage.OutputTarget
import io.github.shajed99.straw.storage.OutputTargetFactory
import io.github.shajed99.straw.storage.WorkDirs
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.launch
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.io.File

/**
 * One run of one task (SDD 8.2). The scheduler has already moved it to DOWNLOADING/PREPARING,
 * and stores the outcome. Throws CancellationException on pause, cancel, network loss or a
 * system stop; the work dir stays so the next run resumes.
 */
class TaskRunner(
    private val task: TaskEntity,
    private val repo: TaskRepository,
    private val info: InfoFetcher,
    private val downloader: PartDownloader,
    private val processor: Processor,
    private val targets: OutputTargetFactory,
    private val workDirs: WorkDirs,
    private val thumbsDir: File,
    private val lowRam: Boolean,
    private val files: FileDownloader,
    private val av1InMp4: () -> Boolean = { false },
) : TaskRun {

    /** Network retries used by this task, over all its steps (SRS-DL-07). */
    private var attempt = task.attempt

    override suspend fun run(): TaskOutcome = try {
        runSteps()
    } catch (e: CancellationException) {
        throw e
    } catch (t: Throwable) {
        if (t !is StrawError) Log.e(TAG, "task ${task.id} failed", t)
        val error = ErrorMapper.fromThrowable(t)
        // A Retry starts with the best file again, unless the second copy can be continued.
        val dir = workDirs.of(task.id)
        val resumable = error.code in setOf(ErrorCode.E05, ErrorCode.E06) || ErrorMapper.isRefusal(error)
        if (!resumable || !PartDownloader.hasBytes(dir)) File(dir, REFUSED).delete()
        TaskOutcome.Failed(error)
    }

    private suspend fun runSteps(): TaskOutcome.Completed {
        val id = task.id
        val workDir = workDirs.of(id).apply { mkdirs() }

        // A run that died while saving left a pending item; drop it so the name is free again.
        task.outputUri?.let {
            targets.discard(it)
            repo.clearOutput(id)
        }
        if (task.kind == MediaKind.FILE) return saveFile(workDir)

        val (ytInfo, infoJson) = withRetries(TaskStage.PREPARING) { info.forTask(task, workDir) }
        val choice = FormatChoice(task.kind, task.maxHeight?.toLong(), task.audioFormat)
        val langs = task.subtitleLangs.split(',').filter { it.isNotBlank() }
        val resolvedTitle = if (task.customName != null) task.title ?: ytInfo.title else ytInfo.title

        // Formats the site refused in this or an earlier run, so a resumed task does not start over.
        val refusedFile = File(workDir, REFUSED)
        var refused = runCatching { refusedFile.readLines().toSet() }.getOrDefault(emptySet())
        fun alternative() = FormatResolver.alternative(ytInfo, choice, langs, av1InMp4(), refused)
        var plan = alternative() ?: FormatResolver.plan(ytInfo, choice, langs, av1InMp4())
        var refusal: StrawError? = null
        var fetched: DownloadedParts? = null
        while (fetched == null) {
            repo.setPlan(id, plan, resolvedTitle, ytInfo.thumbnail, ytInfo.duration?.toLong(), infoJson.nameWithoutExtension)
            Log.i(TAG, "task $id: ${plan.label}, parts ${plan.parts.joinToString { "${it.role.stem}=${it.formatId}" }}")

            // Old bytes this plan cannot use must not count as downloaded.
            PartDownloader.dropOtherFormats(workDir, plan.parts)
            val finished = Processor.finishedOutput(plan, workDir)
            SpaceChecker.check(plan, workDir, null, finished)

            // A Retry after processing finished reuses out.<ext>; the parts are already gone.
            if (finished != null) {
                Log.i(TAG, "task $id: reusing the processed file")
                fetched = DownloadedParts(emptyMap(), PartDownloader.thumbnailIn(workDir), PartDownloader.subtitlesIn(workDir))
                break
            }
            try {
                fetched = withRetries(TaskStage.DOWNLOADING) { downloadOnce(plan, infoJson, workDir) }
            } catch (e: StrawError) {
                val isRefusal = ErrorMapper.isRefusal(e)
                if (isRefusal) refusal = refusal ?: e
                // With bytes on disk the link has only expired: Retry continues them with a fresh one.
                val other = if (isRefusal && !PartDownloader.hasBytes(workDir)) {
                    refused = refused + plan.parts.map { it.formatId }
                    alternative()
                } else null
                // The first refusal says more than a vague failure of the second copy.
                if (other == null) throw if (isRefusal || e.code == ErrorCode.E99) refusal ?: e else e
                Log.i(TAG, "task $id: the site refused $refused; trying another copy")
                refusedFile.writeText(refused.joinToString("\n"))
                plan = other
            }
        }
        val parts = checkNotNull(fetched)

        val file = if (plan.needsProcessing) {
            val stage = if (plan.processing is Processing.ConvertAudio) TaskStage.CONVERTING else TaskStage.MERGING
            repo.transition(id, TaskStatus.PROCESSING, stage)
            processWithProgress(plan, parts, workDir)
        } else {
            parts.media.values.single()
        }

        val thumbPath = parts.thumbnail?.let { src ->
            val out = File(thumbsDir, "$id.jpg")
            runCatching { ThumbnailSaver.toJpeg(src, out) }
                .onFailure { Log.w(TAG, "task $id: thumbnail skipped: ${it.message}") }
                .map { out.absolutePath }.getOrNull()
        }
        val subtitles = toSrt(parts.subtitles, workDir)

        val title = repo.get(id)?.title ?: ytInfo.title
        val target = targets.create(
            task.kind, title, ytInfo.id.ifEmpty { "video-$id" }, plan.outputExt, plan.outputMime,
            customName = task.customName, customTreeUri = task.customTreeUri,
        )
        val saved = save(target, file)
        saveSubtitles(saved, subtitles)

        workDirs.delete(id)
        return TaskOutcome.Completed(saved, thumbPath)
    }

    /** A file that is no video: no engine, no formats, saved as it comes. */
    private suspend fun saveFile(workDir: File): TaskOutcome.Completed {
        val id = task.id
        val request = FileTask.parse(task.fileRequest) ?: throw StrawError(ErrorCode.E99, "The file's details are missing")
        val ext = request.ext
        // By the name the user sees: a type that does not fit it would make Android change the name.
        val mime = MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext.lowercase()) ?: "application/octet-stream"
        val plan = DownloadPlan(listOf(PartSpec(PartRole.SINGLE, "file", ext, request.size)), Processing.None, ext, mime,
            MediaKind.FILE, emptyList(), request.size, useAria2c = false, label = ext.uppercase().ifEmpty { "File" })
        repo.setPlan(id, plan, task.title, null, null)
        val file = withRetries(TaskStage.DOWNLOADING) {
            withProgress { files.download(task.sourceUrl, request, workDir, it) }
        }
        targets.published(file, mime)?.let { return TaskOutcome.Completed(it, null) }
        val target = targets.create(MediaKind.FILE, request.name.removeSuffix(".$ext"), "file-$id", ext, mime,
            customName = task.customName, customTreeUri = task.customTreeUri)
        // The work dir goes when the queue knows that the task is done (ServiceLocator): a link may work only once.
        return TaskOutcome.Completed(save(target, file), null)
    }

    private suspend fun save(target: OutputTarget, file: File): FinalFile {
        repo.setOutput(task.id, target)
        repo.setStage(task.id, TaskStage.SAVING)
        return commitOrAbort(target, file)
    }

    /** Network errors (E05) are retried after 5 s, 30 s and 2 min (SRS-DL-07). */
    private suspend fun <T> withRetries(stage: TaskStage, block: suspend () -> T): T {
        repo.setStage(task.id, stage)
        while (true) {
            try {
                return block()
            } catch (e: StrawError) {
                val wait = if (RetryPolicy.isRetryable(e.code)) RetryPolicy.delayFor(attempt) else null
                if (wait == null) throw e
                attempt++
                Log.i(TAG, "task ${task.id}: ${e.message}; retry $attempt in $wait s")
                repo.setAttempt(task.id, attempt)
                repo.setStage(task.id, TaskStage.WAITING_TO_RETRY)
                delay(wait * 1000)
                repo.setStage(task.id, stage)
            }
        }
    }

    private suspend fun downloadOnce(plan: DownloadPlan, infoJson: File, workDir: File): DownloadedParts =
        withProgress { downloader.download(plan, infoJson, workDir, lowRam, it) }

    /** Progress comes on another thread; a conflated flow hands the latest value to the repository. */
    private suspend fun <T> withProgress(download: suspend ((Progress) -> Unit) -> T): T =
        coroutineScope {
            val latest = MutableStateFlow<Progress?>(null)
            val writer = launch { latest.filterNotNull().collect { repo.progress(task.id, it) } }
            val done = try {
                download { latest.value = it }
            } finally {
                writer.cancel()
            }
            // The writer may not have seen the final value; status changes copy it into the row.
            latest.value?.let { repo.progress(task.id, it) }
            done
        }

    /** The media step reports from the IO thread; a conflated flow hands the percent to the repository. */
    private suspend fun processWithProgress(plan: DownloadPlan, parts: DownloadedParts, workDir: File): File =
        coroutineScope {
            val latest = MutableStateFlow<Double?>(null)
            val writer = launch { latest.filterNotNull().collect { repo.stepProgress(task.id, it) } }
            try {
                processor.process(plan, parts, workDir, onStage = { repo.setStage(task.id, it) }) { latest.value = it }
            } finally {
                writer.cancel()
            }
        }

    /** Subtitles as SRT in the work dir (`sub.<lang>.srt`); a file that fails to convert is skipped. */
    private fun toSrt(subs: Map<String, File>, workDir: File): Map<String, File> =
        subs.mapNotNull { (lang, f) ->
            if (f.extension.equals("srt", ignoreCase = true)) return@mapNotNull lang to f
            runCatching {
                val srt = SubtitleConverter.vttToSrt(f.readText())
                if (srt.isBlank()) null
                else File(workDir, "sub.$lang.srt").apply { writeText(srt) }
            }.onFailure { Log.w(TAG, "task ${task.id}: subtitle $lang skipped: ${it.message}") }
                .getOrNull()?.let { lang to it }
        }.toMap()

    /** SRS-STO-05 is a Should: a subtitle that cannot be saved is logged and the task still completes. */
    private suspend fun saveSubtitles(video: FinalFile, subs: Map<String, File>) {
        for ((lang, file) in subs) {
            var target: OutputTarget? = null
            try {
                target = targets.createSubtitle(task.kind, video.displayName, lang, task.customTreeUri)
                val result = target.commit(file) { }
                targets.rememberSubtitle(video.uri, lang, result.uri)
                Log.i(TAG, "task ${task.id}: subtitle saved as ${target.displayName}")
            } catch (e: CancellationException) {
                withContext(NonCancellable) { target?.abort() }
                throw e
            } catch (t: Throwable) {
                withContext(NonCancellable) { target?.abort() }
                Log.w(TAG, "task ${task.id}: subtitle $lang not saved: ${t.message}")
            }
        }
    }

    /** Any failure or stop after the target exists deletes the half-written item. */
    private suspend fun commitOrAbort(target: OutputTarget, file: File) = try {
        target.commit(file) { }
    } catch (t: Throwable) {
        withContext(NonCancellable) {
            target.abort()
            repo.clearOutput(task.id)
        }
        throw t
    }

    private companion object {
        const val TAG = "Straw"
        const val REFUSED = "refused"
    }
}
