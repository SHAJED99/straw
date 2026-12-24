package io.github.shajed99.straw.storage

import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.DocumentsContract
import android.util.Log
import io.github.shajed99.straw.bridge.MediaKind
import io.github.shajed99.straw.data.ConfigStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/** Picks and creates the output target for a task (SDD 8.8). */
class OutputTargetFactory(private val ctx: Context, private val config: ConfigStore) {

    private val resolver get() = ctx.contentResolver

    /**
     * Custom folder with a valid SAF permission → SafDocument; otherwise the default folder:
     * MediaStoreItem on API 29+, LegacyFile on 26–28. A lost SAF permission falls back to the
     * default folder (SRS-STO-03; telling the user comes with the bridge).
     */
    suspend fun create(kind: MediaKind, title: String?, id: String, ext: String, mime: String): OutputTarget =
        withContext(Dispatchers.IO) {
            val base = FileNamer.sanitize(title, id)
            val tree = config.config.let { if (kind == MediaKind.VIDEO) it.videoTreeUri else it.audioTreeUri }
            if (tree != null) {
                if (hasPermission(tree)) return@withContext saf(Uri.parse(tree), "$base.$ext", mime)
                Log.w(TAG, "custom folder permission lost; saving to the default folder")
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val gateway = MediaStoreGateway(resolver)
                val name = FileNamer.unique(base, ext) { gateway.nameExists(kind, it) }
                val uri = gateway.insertPending(kind, name, mime)
                OutputTarget.MediaStoreItem(gateway, resolver, uri, gateway.displayName(uri) ?: name, mime)
            } else {
                @Suppress("DEPRECATION")
                val dir = File(
                    Environment.getExternalStoragePublicDirectory(
                        if (kind == MediaKind.VIDEO) Environment.DIRECTORY_MOVIES else Environment.DIRECTORY_MUSIC,
                    ),
                    "Straw",
                )
                val name = FileNamer.unique(base, ext) { File(dir, it).exists() }
                OutputTarget.LegacyFile(ctx, File(dir, ".$name.part"), File(dir, name), mime)
            }
        }

    /** Deletes what an earlier, interrupted run left at [location] (TaskEntity.outputUri). */
    suspend fun discard(location: String) = withContext(Dispatchers.IO) {
        runCatching {
            if (location.startsWith("content://")) {
                val uri = Uri.parse(location)
                if (DocumentsContract.isDocumentUri(ctx, uri)) DocumentsContract.deleteDocument(resolver, uri)
                else resolver.delete(uri, null, null)
            } else {
                File(location).delete()
            }
        }.onFailure { Log.w(TAG, "could not discard $location: ${it.message}") }
        Unit
    }

    private fun hasPermission(tree: String): Boolean =
        resolver.persistedUriPermissions.any { it.uri.toString() == tree && it.isWritePermission }

    /** The provider adds ' (1)' itself when the name is taken. */
    private fun saf(tree: Uri, name: String, mime: String): OutputTarget {
        val parent = DocumentsContract.buildDocumentUriUsingTree(tree, DocumentsContract.getTreeDocumentId(tree))
        val uri = DocumentsContract.createDocument(resolver, parent, mime, name)
            ?: throw java.io.IOException("cannot create $name in the custom folder")
        return OutputTarget.SafDocument(resolver, uri, name, mime)
    }

    private companion object {
        const val TAG = "Straw"
    }
}
