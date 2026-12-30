package io.github.shajed99.straw.pipeline

import android.os.StatFs
import io.github.shajed99.straw.errors.ErrorCode
import io.github.shajed99.straw.errors.StrawError
import java.io.File
import kotlin.math.ceil

/** Free-space check before a download (SDD 8.10, SRS-DL-10). */
object SpaceChecker {

    /**
     * [finished] is the processed file of an earlier run, which only has to be copied.
     * Throws StrawError(E06, requiredBytes = shortfall) when the work dir's volume is too full.
     */
    fun check(plan: DownloadPlan, workDir: File, targetVolume: File?, finished: File? = null) {
        val already = workDir.walkTopDown().filter { it.isFile }.sumOf { it.length() }
        val workFree = StatFs(workDir.absolutePath).availableBytes
        val targetFree = targetVolume?.let { StatFs(it.absolutePath).availableBytes }
        val short = if (finished != null) copyShortfall(finished.length(), targetFree ?: workFree)
            else shortfall(plan, already, workFree, targetFree)
        short?.let { missing ->
            throw StrawError(
                ErrorCode.E06,
                "Not enough free space: ${missing / 1_048_576 + 1} MB more needed",
                requiredBytes = missing,
            )
        }
    }

    /**
     * Bytes missing, or null when there is room. Files already in the work dir (a resumed
     * download) count as written. An unknown estimate passes; ENOSPC later maps to E06.
     */
    internal fun shortfall(plan: DownloadPlan, alreadyInWorkDir: Long, workFree: Long, targetFree: Long?): Long? {
        val estimate = plan.estimatedBytes ?: return null
        val download = maxOf(plan.downloadBytes ?: 0, estimate)
        val work = download - estimate + ceil(estimate * plan.spaceMultiplier).toLong() - alreadyInWorkDir
        val target = ceil(estimate * TARGET_MULTIPLIER).toLong()
        val missing = maxOf(work - workFree, if (targetFree != null) target - targetFree else 0L)
        return missing.takeIf { it > 0 }
    }

    internal fun copyShortfall(bytes: Long, free: Long): Long? =
        (ceil(bytes * TARGET_MULTIPLIER).toLong() - free).takeIf { it > 0 }

    /** A target on another volume (SAF on an SD card) only needs room for the copy. */
    private const val TARGET_MULTIPLIER = 1.1
}
