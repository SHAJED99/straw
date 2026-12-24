package io.github.shajed99.straw.storage

/** A file saved into shared storage, as OutputTarget.commit returns it (SDD 7.6). */
data class FinalFile(
    /** content:// (MediaStore or SAF) or file:// on API 26–28. */
    val uri: String,
    val displayName: String,
    val mime: String,
    val sizeBytes: Long,
)
