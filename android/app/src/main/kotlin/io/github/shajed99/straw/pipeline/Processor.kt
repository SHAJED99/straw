package io.github.shajed99.straw.pipeline

import io.github.shajed99.straw.errors.ErrorCode
import io.github.shajed99.straw.errors.StrawError
import java.io.File

/**
 * The media step (SDD 8.7). Returns the finished file in the work dir: the single part itself
 * for Processing.None, otherwise `out.<ext>`.
 *
 * Merge, Rewrap and ConvertAudio arrive with the media classes from spike/engine (Remuxer,
 * AudioTranscoder); until then they fail with E10 and the parts stay for Retry.
 */
class Processor {

    suspend fun process(plan: DownloadPlan, parts: DownloadedParts, workDir: File, onPercent: (Double) -> Unit): File =
        when (plan.processing) {
            Processing.None -> parts.media.values.singleOrNull()
                ?: throw StrawError(ErrorCode.E99, "a plan without processing needs exactly one part")
            else -> throw StrawError(ErrorCode.E10, "The media step is not built yet (${plan.processing})")
        }
}
