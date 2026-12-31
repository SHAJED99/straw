package io.github.shajed99.straw.storage

import android.content.ContentResolver
import android.content.ContentValues
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import androidx.annotation.RequiresApi
import io.github.shajed99.straw.bridge.MediaKind

/** Straw's items in Movies/Straw, Music/Straw and Download, API 29+ (SDD 7.6, SRS-STO-01). */
@RequiresApi(Build.VERSION_CODES.Q)
class MediaStoreGateway(private val resolver: ContentResolver) {

    private fun collection(kind: MediaKind): Uri = when (kind) {
        MediaKind.VIDEO -> MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        MediaKind.AUDIO -> MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        MediaKind.FILE -> MediaStore.Downloads.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
    }

    fun relativePath(kind: MediaKind) = when (kind) {
        MediaKind.VIDEO -> "Movies/Straw/"
        MediaKind.AUDIO -> "Music/Straw/"
        // Where every browser puts files, so other apps find them.
        MediaKind.FILE -> "Download/"
    }

    /** Inserts an item with IS_PENDING = 1, hidden from other apps until [publish]. */
    fun insertPending(kind: MediaKind, displayName: String, mime: String): Uri {
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, displayName)
            put(MediaStore.MediaColumns.MIME_TYPE, mime)
            put(MediaStore.MediaColumns.RELATIVE_PATH, relativePath(kind))
            put(MediaStore.MediaColumns.IS_PENDING, 1)
        }
        return resolver.insert(collection(kind), values)
            ?: throw java.io.IOException("MediaStore refused to create $displayName")
    }

    /**
     * A non-media file (an .srt) in [relativePath], pending like [insertPending]. MediaProvider
     * may refuse some MIME types in Movies/; the caller then tries Download/Straw/.
     */
    fun insertPendingFile(relativePath: String, displayName: String, mime: String): Uri {
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, displayName)
            put(MediaStore.MediaColumns.MIME_TYPE, mime)
            put(MediaStore.MediaColumns.RELATIVE_PATH, relativePath)
            put(MediaStore.MediaColumns.IS_PENDING, 1)
        }
        return resolver.insert(MediaStore.Files.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY), values)
            ?: throw java.io.IOException("MediaStore refused to create $displayName in $relativePath")
    }

    /** The name MediaStore actually gave the item (it renames on a clash). */
    fun displayName(uri: Uri): String? =
        resolver.query(uri, arrayOf(MediaStore.MediaColumns.DISPLAY_NAME), null, null, null)?.use {
            if (it.moveToFirst()) it.getString(0) else null
        }

    fun publish(uri: Uri) {
        val values = ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }
        resolver.update(uri, values, null, null)
    }

    fun delete(uri: Uri): Boolean = runCatching { resolver.delete(uri, null, null) > 0 }.getOrDefault(false)

    /** Whether Straw's folder for [kind] already holds [displayName] (only items Straw can see). */
    fun nameExists(kind: MediaKind, displayName: String): Boolean =
        resolver.query(
            collection(kind),
            arrayOf(MediaStore.MediaColumns._ID),
            "${MediaStore.MediaColumns.DISPLAY_NAME} = ? AND ${MediaStore.MediaColumns.RELATIVE_PATH} = ?",
            arrayOf(displayName, relativePath(kind)),
            null,
        )?.use { it.count > 0 } ?: false
}
