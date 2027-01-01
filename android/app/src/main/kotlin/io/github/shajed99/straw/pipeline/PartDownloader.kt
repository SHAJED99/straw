package io.github.shajed99.straw.pipeline

import android.util.Log
import io.github.shajed99.straw.data.Progress
import io.github.shajed99.straw.errors.ErrorCode
import io.github.shajed99.straw.errors.StrawError
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import java.io.File
import java.util.concurrent.ConcurrentHashMap

/** What the download step left in the work dir. */
data class DownloadedParts(
    val media: Map<PartRole, File>,
    val thumbnail: File?,
    val subtitles: Map<String, File>,
)

/**
 * Downloads a plan's parts, one yt-dlp process each (SDD 7.5; SRS-DL-05, 16, 17, 21).
 *
 * Parts run in parallel unless [lowRam]; the extras (thumbnail, subtitles) run beside them and
 * never fail the task. A part whose finished file is already in the work dir is skipped, and
 * yt-dlp's `--continue` resumes `.part` files, so Retry and resume do not download again.
 * The caller first removes what another plan left behind ([dropOtherFormats]).
 * Cancelling the caller kills the processes (YtDlpRunner).
 */
class PartDownloader(private val ytdlp: YtDlpRunner) {

    suspend fun download(
        plan: DownloadPlan,
        infoJson: File,
        workDir: File,
        lowRam: Boolean,
        onProgress: (Progress) -> Unit,
    ): DownloadedParts {
        workDir.mkdirs()
        val latest = ConcurrentHashMap<PartRole, PartProgress>()
        fun report() = onProgress(sumProgress(plan.parts, latest))

        suspend fun part(spec: PartSpec): Pair<PartRole, File> {
            finishedFile(workDir, spec.role.stem)?.let { done ->
                latest[spec.role] = PartProgress(done.length(), done.length(), null, null)
                report()
                return spec.role to done
            }
            ytdlp.run(YtDlpArgs.part(infoJson, spec, workDir, plan.useAria2c, plan.failOnMissingPieces)) { line ->
                ProgressParser.parse(line)?.let {
                    latest[spec.role] = it
                    report()
                }
            }
            val file = finishedFile(workDir, spec.role.stem)
                ?: throw StrawError(ErrorCode.E99, "yt-dlp finished but ${spec.role.stem}.${spec.ext} is missing")
            latest[spec.role] = PartProgress(file.length(), file.length(), null, null)
            report()
            return spec.role to file
        }

        suspend fun extras() {
            if (File(workDir, EXTRAS_DONE).exists()) return
            try {
                ytdlp.run(YtDlpArgs.extras(infoJson, workDir, plan.subtitleLangs), EXTRAS_TIMEOUT_MS)
                File(workDir, EXTRAS_DONE).createNewFile()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "thumbnail/subtitles skipped: ${e.message}")
            }
        }

        // No report before the parts speak: a resumed task would flash 0 bytes.
        val media = coroutineScope {
            if (lowRam) {
                val files = plan.parts.map { part(it) }
                extras()
                files
            } else {
                val ex = async { extras() }
                val files = plan.parts.map { async { part(it) } }.awaitAll()
                ex.await()
                files
            }
        }.toMap()
        return DownloadedParts(media, thumbnailIn(workDir), subtitlesIn(workDir))
    }

    companion object {
        private const val TAG = "Straw"
        private const val EXTRAS_DONE = "extra.done"
        private const val EXTRAS_TIMEOUT_MS = 120_000L
        private val IMAGE_EXTS = setOf("jpg", "jpeg", "png", "webp")
        private val SUB_EXTS = setOf("srt", "vtt")
        private val UNFINISHED = listOf(".part", ".ytdl", ".aria2", ".temp")

        /**
         * A later run fetches fresh info and may resolve to another format, or to two streams instead
         * of one file. Its bytes must not be appended to a partial file of the old one, so those files
         * go. `format.<stem>` records the id. Straw 0.1.4 and older did not, so what they left is unknown and goes too.
         */
        internal fun dropOtherFormats(workDir: File, parts: List<PartSpec>) {
            if (PartRole.entries.none { File(workDir, "format.${it.stem}").isFile }) {
                workDir.listFiles()?.filter { f -> f.name == "conv.m4a" || PartRole.entries.any { f.name.startsWith("${it.stem}.") } }?.forEach { it.delete() }
            }
            for (role in PartRole.entries) {
                val marker = File(workDir, "format.${role.stem}")
                val id = parts.firstOrNull { it.role == role }?.formatId
                if (marker.isFile && marker.readText() != id) {
                    workDir.listFiles()?.filter { it.name.startsWith("${role.stem}.") }?.forEach { it.delete() }
                    File(workDir, "conv.m4a").delete()
                    marker.delete()
                }
                if (id != null) marker.writeText(id)
            }
        }

        /** Some of the media is already on disk, finished or not. */
        internal fun hasBytes(workDir: File): Boolean = workDir.listFiles().orEmpty().any { f ->
            PartRole.entries.any { f.name.startsWith("${it.stem}.") } && !f.name.endsWith(".ytdl") && f.length() > 0
        }

        /** `<stem>.<ext>` once yt-dlp has finished it; null while only partial files exist. */
        internal fun finishedFile(workDir: File, stem: String): File? =
            workDir.listFiles()?.filter { f ->
                f.isFile && f.name.startsWith("$stem.") && f.name.count { it == '.' } == 1 &&
                    UNFINISHED.none { f.name.endsWith(it) }
            }?.maxByOrNull { it.length() }

        /** `extra.<ext>` image written by --write-thumbnail. */
        internal fun thumbnailIn(workDir: File): File? =
            workDir.listFiles()?.firstOrNull { f ->
                f.name.startsWith("extra.") && f.extension.lowercase() in IMAGE_EXTS && f.length() > 0
            }

        /** `extra.<lang>.<srt|vtt>` written by --write-subs; SRT wins over VTT for a language. */
        internal fun subtitlesIn(workDir: File): Map<String, File> =
            workDir.listFiles().orEmpty()
                .filter { it.name.startsWith("extra.") && it.extension.lowercase() in SUB_EXTS && it.length() > 0 }
                .sortedBy { if (it.extension.lowercase() == "srt") 0 else 1 }
                .groupBy { it.name.removePrefix("extra.").substringBeforeLast('.') }
                .mapValues { it.value.first() }
    }
}
