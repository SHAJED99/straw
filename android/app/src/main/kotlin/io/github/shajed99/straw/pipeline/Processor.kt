package io.github.shajed99.straw.pipeline

import android.media.MediaFormat
import android.media.MediaMuxer
import io.github.shajed99.straw.bridge.MediaKind
import io.github.shajed99.straw.bridge.TaskStage
import io.github.shajed99.straw.errors.ErrorCode
import io.github.shajed99.straw.errors.ErrorMapper
import io.github.shajed99.straw.errors.StrawError
import io.github.shajed99.straw.media.AudioTranscoder
import io.github.shajed99.straw.media.Remuxer
import io.github.shajed99.straw.media.TsJoins
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.job
import kotlinx.coroutines.withContext
import java.io.File
import java.io.RandomAccessFile
import kotlin.coroutines.coroutineContext

/**
 * The media step (SDD 8.7, D-11). Returns the finished file in the work dir: the single part
 * itself for Processing.None, otherwise `out.<ext>`.
 *
 * Every output is written to a `.part` file through a RandomAccessFile descriptor (MediaMuxer
 * seeks back to finish the file) and renamed when complete, so a finished `out.<ext>` can be
 * reused by Retry. The parts are deleted once the output is complete. Pause and Cancel stop the
 * work between samples and delete the unfinished output.
 */
class Processor {

    /**
     * [onStage] is told CONVERTING or MERGING before each step (Merge with AAC conversion has
     * both); [onPercent] gets 0–100 for the current step. Media failures become E10 (out of space
     * stays E06); the parts are kept for Retry.
     */
    suspend fun process(
        plan: DownloadPlan,
        parts: DownloadedParts,
        workDir: File,
        onStage: suspend (TaskStage) -> Unit = {},
        onPercent: (Double) -> Unit = {},
    ): File {
        val processing = plan.processing
        if (processing == Processing.None) {
            return parts.media.values.singleOrNull()
                ?: throw StrawError(ErrorCode.E99, "a plan without processing needs exactly one part")
        }
        finishedOutput(plan, workDir)?.let { return it }

        val job = coroutineContext.job
        withContext(Dispatchers.IO) { 
            // A part that cannot be changed is saved as it is. A full phone would leave its gaps in, so that is a failure.
            parts.media.values.forEach { part ->
                runCatching { TsJoins.close(part) { !job.isActive } }.onFailure { e ->
                    ErrorMapper.fromThrowable(e).let { if (it.code == ErrorCode.E06) throw it }
                }
            }
        }

        val out = File(workDir, "out.${plan.outputExt}")
        val percent: (Double) -> Unit = { onPercent(it * 100.0) }
        when (processing) {
            is Processing.Rewrap -> {
                // The part is SINGLE or, for a separate sound stream, AUDIO.
                val s = parts.media.values.singleOrNull()
                    ?: throw StrawError(ErrorCode.E99, "a rewrap needs exactly one part")
                val a = aacTrack(s, workDir, onStage, percent)
                // An M4A takes only the sound; a video without its picture is a failure, not a file.
                val inputs = if (plan.kind == MediaKind.AUDIO) listOf(Remuxer.Input(a, "audio/"))
                    else listOf(Remuxer.Input(s, "video/"), Remuxer.Input(a, "audio/", optional = true))
                onStage(TaskStage.MERGING)
                step(out) { fd, cancelled ->
                    Remuxer.mux(inputs, fd, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4, percent, cancelled)
                }
            }
            is Processing.Merge -> {
                val v = part(parts, PartRole.VIDEO)
                val a = part(parts, PartRole.AUDIO)
                    .let { if (processing.container == Container.MP4) aacTrack(it, workDir, onStage, percent) else it }
                val format = when (processing.container) {
                    Container.MP4 -> MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4
                    Container.WEBM -> MediaMuxer.OutputFormat.MUXER_OUTPUT_WEBM
                }
                onStage(TaskStage.MERGING)
                step(out) { fd, cancelled ->
                    Remuxer.mux(listOf(Remuxer.Input(v, "video/"), Remuxer.Input(a, "audio/")), fd, format, percent, cancelled)
                }
            }
            is Processing.ConvertAudio -> {
                // Sites with only combined files give one SINGLE part; its audio track is decoded.
                val a = parts.media.values.singleOrNull() ?: part(parts, PartRole.AUDIO)
                onStage(TaskStage.CONVERTING)
                step(out) { fd, cancelled ->
                    when (processing.to) {
                        AudioTarget.MP3_192 -> java.io.FileOutputStream(fd).buffered(1 shl 16).let { os ->
                            AudioTranscoder.toMp3(a, os, MP3_KBPS, onProgress = percent, cancelled = cancelled)
                            os.flush()
                        }
                        AudioTarget.AAC_128 -> AudioTranscoder.toAac(a, fd, AAC_KBPS, percent, cancelled)
                    }
                }
            }
            Processing.None -> error("unreachable")
        }

        // The output is complete: the parts and the converted audio are no longer needed.
        parts.media.values.forEach { it.delete() }
        File(workDir, "conv.m4a").delete()
        return out
    }

    /**
     * [src] itself when its sound can be copied into MP4 (or it has none), else its sound as AAC in
     * `conv.m4a`. Reads the real track: sites leave the codec out or name it wrongly.
     */
    private suspend fun aacTrack(
        src: File, workDir: File, onStage: suspend (TaskStage) -> Unit, percent: (Double) -> Unit,
    ): File {
        val mime = withContext(Dispatchers.IO) { runCatching { Remuxer.trackMime(src, "audio/") } }
        if (mime.isSuccess && (mime.getOrNull() == null || mime.getOrNull() == MediaFormat.MIMETYPE_AUDIO_AAC)) return src
        onStage(TaskStage.CONVERTING)
        val aac = File(workDir, "conv.m4a")
        if (!aac.exists()) {
            step(aac) { fd, cancelled -> AudioTranscoder.toAac(src, fd, AAC_KBPS, percent, cancelled) }
        }
        return aac
    }

    /**
     * Runs one media call on the IO dispatcher, writing [target] through `<target>.part`.
     * A stop of the coroutine sets the cancelled flag the media classes check between samples.
     */
    private suspend fun step(target: File, work: (java.io.FileDescriptor, () -> Boolean) -> Unit) {
        val tmp = File(target.parentFile, "${target.name}.part")
        tmp.delete()
        val job = coroutineContext.job
        try {
            withContext(Dispatchers.IO) {
                RandomAccessFile(tmp, "rw").use { raf ->
                    work(raf.fd) { !job.isActive }
                    raf.fd.sync()
                }
            }
            if (!tmp.renameTo(target)) throw java.io.IOException("cannot rename ${tmp.name}")
        } catch (e: Throwable) {
            tmp.delete()
            coroutineContext.ensureActive()
            if (e is CancellationException) throw e
            val mapped = ErrorMapper.fromThrowable(e)
            throw if (mapped.code == ErrorCode.E06) mapped
            else StrawError(ErrorCode.E10, "The media step failed: ${e.message ?: e.javaClass.simpleName}", mapped.raw)
        }
    }

    private fun part(parts: DownloadedParts, role: PartRole): File =
        parts.media[role] ?: throw StrawError(ErrorCode.E99, "the plan needs a ${role.name} part")

    companion object {
        const val AAC_KBPS = 128
        const val MP3_KBPS = 192

        /** `out.<ext>` from an earlier run that finished processing, or null. */
        fun finishedOutput(plan: DownloadPlan, workDir: File): File? =
            if (plan.processing == Processing.None) null
            else File(workDir, "out.${plan.outputExt}").takeIf { it.isFile && it.length() > 0 }
    }
}
