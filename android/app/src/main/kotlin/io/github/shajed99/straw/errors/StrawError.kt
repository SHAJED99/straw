package io.github.shajed99.straw.errors

/**
 * A failure with a user-facing code (SDD 7.7). [raw] is the engine output or stack trace for
 * the error log; [requiredBytes] is set for E06 (not enough space).
 */
data class StrawError(
    val code: ErrorCode,
    override val message: String,
    val raw: String? = null,
    val requiredBytes: Long? = null,
) : Exception(message)
