package io.github.shajed99.straw.data

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import io.github.shajed99.straw.browser.WebAddress
import io.github.shajed99.straw.bridge.AudioFormat
import io.github.shajed99.straw.bridge.MediaKind
import io.github.shajed99.straw.bridge.TaskStage
import io.github.shajed99.straw.bridge.TaskStatus

/**
 * One download (SDD 7.3). Enums are the Pigeon-generated ones, stored by name
 * ('QUEUED', 'VIDEO', …) through Room's built-in enum support.
 */
@Entity(
    tableName = "tasks",
    indices = [Index("normalisedUrl"), Index("status")],
)
data class TaskEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val sourceUrl: String,
    val normalisedUrl: String,
    val title: String? = null,
    val thumbnailUrl: String? = null,
    val durationSec: Long? = null,
    val kind: MediaKind,
    val maxHeight: Int? = null,
    val audioFormat: AudioFormat? = null,
    /** Comma-separated language codes, may be empty. */
    val subtitleLangs: String = "",
    val infoToken: String? = null,
    val status: TaskStatus = TaskStatus.QUEUED,
    val stage: TaskStage? = null,
    @ColumnInfo(defaultValue = "0") val downloadedBytes: Long = 0,
    val totalBytes: Long? = null,
    val estimatedBytes: Long? = null,
    val errorCode: String? = null,
    /** At most 20 KB. */
    val rawError: String? = null,
    /** Network retries used, 0–3. */
    @ColumnInfo(defaultValue = "0") val attempt: Int = 0,
    val formatLabel: String? = null,
    val outputUri: String? = null,
    val outputName: String? = null,
    val outputMime: String? = null,
    val outputBytes: Long? = null,
    /** files/thumbs/<id>.jpg */
    val thumbnailPath: String? = null,
    @ColumnInfo(defaultValue = "0") val importedToLibrary: Boolean = false,
    /** FIFO order. */
    val createdAtMs: Long,
    val updatedAtMs: Long,
    /** Per-task file base name from EnqueueRequest.outputName; null = from the title (DB v2). */
    val customName: String? = null,
    /** Per-task SAF tree from EnqueueRequest.outputTreeUri; null = folder from settings (DB v2). */
    val customTreeUri: String? = null,
    /** FileTask as JSON, for a file that is no video (DB v3). */
    val fileRequest: String? = null,
    /** Chosen in a private tab (DB v4). */
    @ColumnInfo(defaultValue = "0") val secret: Boolean = false,
) {
    /** What a notification calls it: others may see the screen, and a link can hold more than a name. */
    val publicName: String
        get() = if (secret) SECRET_NAME else listOfNotNull(customName, title)
            // A video without a title got its address instead.
            .firstOrNull { it.isNotBlank() && "://" !in it } ?: WebAddress.parse(sourceUrl)?.host ?: "Download"

    companion object { const val SECRET_NAME = "Private download" }
}
