package io.github.shajed99.straw.storage

import android.content.ContentResolver
import android.content.Context
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.provider.DocumentsContract
import androidx.annotation.RequiresApi
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.OutputStream
import kotlin.coroutines.resume

/**
 * Where a finished file goes (SDD 7.6; SRS-STO-01…03, DL-11, DL-18). Every target receives a
 * finished file from the work dir and copies it in 1 MB blocks; nothing else writes into shared
 * storage.
 */
sealed interface OutputTarget {
    val displayName: String
    val mime: String
    /** What TaskRepository.setOutput stores so a later run can discard a leftover: a URI or a path. */
    val location: String

    /** Copies [file] in, then makes it visible (IS_PENDING = 0, rename, or nothing for SAF). */
    suspend fun commit(file: File, onPercent: (Double) -> Unit): FinalFile

    /** Deletes whatever was created (pending item, hidden file, SAF document). */
    suspend fun abort()

    /** API 29+, default folder: a MediaStore item inserted with IS_PENDING = 1. */
    @RequiresApi(Build.VERSION_CODES.Q)
    class MediaStoreItem(
        private val gateway: MediaStoreGateway,
        private val resolver: ContentResolver,
        val uri: Uri,
        override val displayName: String,
        override val mime: String,
    ) : OutputTarget {
        override val location: String get() = uri.toString()

        override suspend fun commit(file: File, onPercent: (Double) -> Unit): FinalFile = withContext(Dispatchers.IO) {
            val pfd = resolver.openFileDescriptor(uri, "w") ?: throw IOException("cannot open $uri")
            pfd.use { FileOutputStream(it.fileDescriptor).use { out -> copy(file, out, onPercent) } }
            gateway.publish(uri)
            FinalFile(uri.toString(), displayName, mime, file.length())
        }

        override suspend fun abort() {
            withContext(Dispatchers.IO) { gateway.delete(uri) }
        }
    }

    /** API 26–28, default folder: hidden '.<name>.part' in the public folder, renamed, then scanned. */
    class LegacyFile(
        private val ctx: Context,
        val partFile: File,
        val finalFile: File,
        override val mime: String,
    ) : OutputTarget {
        override val displayName: String get() = finalFile.name
        override val location: String get() = partFile.absolutePath

        override suspend fun commit(file: File, onPercent: (Double) -> Unit): FinalFile {
            withContext(Dispatchers.IO) {
                partFile.parentFile?.mkdirs()
                FileOutputStream(partFile).use { copy(file, it, onPercent) }
                if (!partFile.renameTo(finalFile)) throw IOException("cannot rename ${partFile.name}")
            }
            val uri = withTimeoutOrNull(SCAN_TIMEOUT_MS) { scan(finalFile) } ?: Uri.fromFile(finalFile)
            return FinalFile(uri.toString(), displayName, mime, finalFile.length())
        }

        override suspend fun abort() {
            withContext(Dispatchers.IO) { partFile.delete() }
        }

        private suspend fun scan(f: File): Uri? = suspendCancellableCoroutine { cont ->
            MediaScannerConnection.scanFile(ctx, arrayOf(f.absolutePath), arrayOf(mime)) { _, uri ->
                if (cont.isActive) cont.resume(uri)
            }
        }
    }

    /** Custom folder: a SAF document created in the chosen tree (SRS-STO-03). */
    class SafDocument(
        private val resolver: ContentResolver,
        val uri: Uri,
        override val displayName: String,
        override val mime: String,
    ) : OutputTarget {
        override val location: String get() = uri.toString()

        override suspend fun commit(file: File, onPercent: (Double) -> Unit): FinalFile = withContext(Dispatchers.IO) {
            val out = resolver.openOutputStream(uri, "w") ?: throw IOException("cannot open $uri")
            out.use { copy(file, it, onPercent) }
            FinalFile(uri.toString(), displayName, mime, file.length())
        }

        override suspend fun abort() {
            withContext(Dispatchers.IO) { runCatching { DocumentsContract.deleteDocument(resolver, uri) } }
        }
    }

    companion object {
        private const val BLOCK = 1 shl 20
        private const val SCAN_TIMEOUT_MS = 10_000L

        internal fun copy(file: File, out: OutputStream, onPercent: (Double) -> Unit) {
            val total = file.length().coerceAtLeast(1)
            val buf = ByteArray(BLOCK)
            var done = 0L
            file.inputStream().use { input ->
                while (true) {
                    val n = input.read(buf)
                    if (n < 0) break
                    out.write(buf, 0, n)
                    done += n
                    onPercent(done * 100.0 / total)
                }
            }
            out.flush()
        }
    }
}
