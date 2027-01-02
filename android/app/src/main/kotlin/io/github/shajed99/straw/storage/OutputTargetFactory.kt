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
     *
     * [customName] and [customTreeUri] are the task's own name and folder (TaskEntity.customName,
     * .customTreeUri). Losing an explicitly chosen folder must never silently redirect a file.
     */
    suspend fun create(
        kind: MediaKind, title: String?, id: String, ext: String, mime: String,
        customName: String? = null, customTreeUri: String? = null,
    ): OutputTarget =
        withContext(Dispatchers.IO) {
            val base = FileNamer.baseName(customName, title, id, ext)
            val tree = treeFor(kind, customTreeUri)
            if (tree != null) {
                if (hasPermission(tree)) return@withContext saf(Uri.parse(tree), "$base.$ext", mime)
                Log.w(TAG, "custom folder permission lost; saving to the default folder")
                withContext(Dispatchers.Main) {
                    android.widget.Toast.makeText(ctx, "Folder access lost. Saving to the default Straw folder.",
                        android.widget.Toast.LENGTH_LONG).show()
                }
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val gateway = MediaStoreGateway(resolver)
                val name = FileNamer.unique(base, ext) { gateway.nameExists(kind, it) }
                val uri = gateway.insertPending(kind, name, mime)
                OutputTarget.MediaStoreItem(gateway, resolver, uri, gateway.displayName(uri) ?: name, mime)
            } else {
                val dir = legacyDir(kind)
                val file = FileNamer.inside(dir, FileNamer.unique(base, ext) { FileNamer.inside(dir, it).exists() })
                OutputTarget.LegacyFile(ctx, part(dir), file, mime)
            }
        }

    /**
     * Target for a subtitle saved beside the video (SRS-STO-05): `<video base name>.<lang>.srt` in
     * the same folder. MediaStore may not take an .srt in Movies/Straw; then Download/Straw.
     */
    suspend fun createSubtitle(
        kind: MediaKind, videoDisplayName: String, lang: String, customTreeUri: String? = null,
    ): OutputTarget =
        withContext(Dispatchers.IO) {
            val name = "${videoDisplayName.substringBeforeLast('.')}.${FileNamer.sanitize(lang, "sub")}.srt"
            val tree = treeFor(kind, customTreeUri)
            if (tree != null && hasPermission(tree)) return@withContext saf(Uri.parse(tree), name, SRT_MIME)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val gateway = MediaStoreGateway(resolver)
                val uri = try {
                    gateway.insertPendingFile(gateway.relativePath(kind), name, SRT_MIME)
                } catch (e: Exception) {
                    Log.i(TAG, "subtitle not allowed in ${gateway.relativePath(kind)} (${e.message}); using Download/Straw")
                    gateway.insertPendingFile("${Environment.DIRECTORY_DOWNLOADS}/Straw/", name, SRT_MIME)
                }
                OutputTarget.MediaStoreItem(gateway, resolver, uri, gateway.displayName(uri) ?: name, SRT_MIME)
            } else {
                val dir = legacyDir(kind)
                val file = FileNamer.inside(dir, name)
                OutputTarget.LegacyFile(ctx, part(dir), file, SRT_MIME, replace = true)
            }
        }

    /** Before Android 10: where a run that ended too soon already put [file]. Later versions drop the unfinished item instead. */
    suspend fun published(file: File, mime: String): FinalFile? =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) null else OutputTarget.LegacyFile.published(ctx, file, mime)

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

    @Suppress("DEPRECATION")
    private fun part(dir: File) = File.createTempFile(".straw", ".part", dir.apply { mkdirs() })

    private fun legacyDir(kind: MediaKind): File = when (kind) {
        MediaKind.VIDEO -> File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MOVIES), "Straw")
        MediaKind.AUDIO -> File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MUSIC), "Straw")
        MediaKind.FILE -> Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
    }

    private val captions get() = ctx.getSharedPreferences("saved_subtitles", Context.MODE_PRIVATE)

    fun rememberSubtitle(video: String, lang: String, location: String) {
        val entries = captions.getStringSet(video, emptySet()).orEmpty()
        captions.edit().putStringSet(video, entries + "$lang\n$location").apply()
    }

    fun savedSubtitles(video: String): Map<String, String> {
        val result = mutableMapOf<String, String>()
        var budget = 4 * 1024 * 1024
        for (entry in captions.getStringSet(video, emptySet()).orEmpty()) {
            if (budget == 0) break
            val uri = Uri.parse(entry.substringAfter('\n'))
            runCatching {
                resolver.openInputStream(uri)?.bufferedReader()?.use { reader ->
                    val data = CharArray(minOf(8192, budget))
                    val text = StringBuilder()
                    while (true) {
                        val n = reader.read(data)
                        if (n < 0) break
                        if (text.length + n > budget) return@use
                        text.append(data, 0, n)
                    }
                    result[entry.substringBefore('\n')] = text.toString()
                    budget -= text.length
                }
            }
        }
        return result
    }

    fun forgetSubtitles(video: String) { captions.edit().remove(video).apply() }

    /** The task's own folder while its permission holds, else the folder from settings for [kind]. */
    internal fun treeFor(kind: MediaKind, customTreeUri: String?): String? {
        if (customTreeUri == FileNamer.STANDARD_FOLDER) return null
        if (customTreeUri != null) {
            if (hasPermission(customTreeUri)) return customTreeUri
            throw SecurityException("Access to the selected download folder was lost")
        }
        return config.config.let {
            when (kind) {
                MediaKind.VIDEO -> it.videoTreeUri
                MediaKind.AUDIO -> it.audioTreeUri
                MediaKind.FILE -> null
            }
        }
    }

    private fun hasPermission(tree: String): Boolean =
        resolver.persistedUriPermissions.any { it.uri.toString() == tree && it.isWritePermission }

    /** The provider adds ' (1)' itself when the name is taken, so the final name is read back. */
    private fun saf(tree: Uri, name: String, mime: String): OutputTarget {
        val parent = DocumentsContract.buildDocumentUriUsingTree(tree, DocumentsContract.getTreeDocumentId(tree))
        val uri = DocumentsContract.createDocument(resolver, parent, mime, name)
            ?: throw java.io.IOException("cannot create $name in the custom folder")
        val actual = runCatching {
            resolver.query(uri, arrayOf(DocumentsContract.Document.COLUMN_DISPLAY_NAME), null, null, null)
                ?.use { if (it.moveToFirst()) it.getString(0) else null }
        }.getOrNull()
        return OutputTarget.SafDocument(resolver, uri, actual?.takeIf { it.isNotBlank() } ?: name, mime)
    }

    private companion object {
        const val TAG = "Straw"
        const val SRT_MIME = "application/x-subrip"
    }
}
