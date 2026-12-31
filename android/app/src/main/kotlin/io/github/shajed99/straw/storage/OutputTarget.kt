package io.github.shajed99.straw.storage

import android.content.ContentResolver
import android.content.Context
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.provider.DocumentsContract
import android.system.Os
import androidx.annotation.RequiresApi
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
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

    /**
     * API 26–28, default folder: a hidden '.straw<number>.part' of this task alone in the public folder,
     * renamed, then scanned. Unless [replace], a file that took the name meanwhile is kept.
     */
    class LegacyFile(
        private val ctx: Context,
        val partFile: File,
        finalFile: File,
        override val mime: String,
        private val replace: Boolean = false,
    ) : OutputTarget {
        var finalFile = finalFile
            private set
        private var published = false
        private var source: File? = null
        override val displayName: String get() = finalFile.name
        override val location: String get() = partFile.absolutePath

        override suspend fun commit(file: File, onPercent: (Double) -> Unit): FinalFile {
            withContext(Dispatchers.IO) {
                partFile.parentFile?.mkdirs()
                FileOutputStream(partFile).use { copy(file, it, onPercent) }
                val done = synchronized(names) {
                    // Renaming replaces what is there, also a file of another app. An empty one of our own keeps the name free.
                    while (!replace && !finalFile.createNewFile()) {
                        val dir = finalFile.parentFile
                        finalFile = File(dir, FileNamer.unique(finalFile.nameWithoutExtension, finalFile.extension) { File(dir, it).exists() })
                    }
                    // Straw may end before the queue learns the name ([published]).
                    if (!replace) { source = file; note(file).writeText(finalFile.path) }
                    partFile.renameTo(finalFile).also { published = it; if (!it && !replace) finalFile.delete() }
                }
                if (!done) throw IOException("cannot rename ${partFile.name}")
            }
            return known(ctx, finalFile, mime)
        }

        override suspend fun abort() {
            withContext(Dispatchers.IO) {
                partFile.delete()
                // Stopped after the file got its name: the queue does not know it, so nobody else would delete it.
                if (published && source?.let { runCatching { same(finalFile, it) }.getOrDefault(false) } != false) finalFile.delete()
                source?.let { note(it).delete() }
            }
        }

        companion object {
            private fun note(file: File) = File("${file.path}.saved")

            /** Where an earlier run already put [file] from the work dir, or null. */
            suspend fun published(ctx: Context, file: File, mime: String): FinalFile? {
                val saved = withContext(Dispatchers.IO) {
                    val f = runCatching { File(note(file).readText()) }.getOrNull() ?: return@withContext null
                    // Somebody may have put another file there since.
                    f.takeIf { runCatching { same(it, file) }.getOrDefault(false) }.also { if (it == null) note(file).delete() }
                } ?: return null
                return known(ctx, saved, mime)
            }

            private fun same(a: File, b: File): Boolean {
                if (!a.isFile || a.length() != b.length()) return false
                val one = ByteArray(BLOCK); val two = ByteArray(BLOCK)
                a.inputStream().use { open -> val x = java.io.DataInputStream(open); java.io.DataInputStream(b.inputStream()).use { y ->
                    var left = a.length()
                    while (left > 0) {
                        val n = minOf(left, BLOCK.toLong()).toInt()
                        x.readFully(one, 0, n); y.readFully(two, 0, n)
                        if (!one.contentEquals(two)) return false
                        left -= n
                    }
                    // Another app may have put its own file there while this one was read.
                    val read = Os.fstat(open.fd); val now = Os.stat(a.path)
                    return read.st_ino == now.st_ino && read.st_dev == now.st_dev && now.st_size == b.length()
                } }
            }

            /** Tells Android about the finished [f]. */
            private suspend fun known(ctx: Context, f: File, mime: String): FinalFile {
                val uri = withTimeoutOrNull(SCAN_TIMEOUT_MS) {
                    suspendCancellableCoroutine<Uri?> { cont ->
                        MediaScannerConnection.scanFile(ctx, arrayOf(f.absolutePath), arrayOf(mime)) { _, uri -> if (cont.isActive) cont.resume(uri) }
                    }
                } ?: Uri.fromFile(f)
                return FinalFile(uri.toString(), f.name, mime, f.length())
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
        /** Two downloads that end together must not choose the same name. */
        private val names = Any()

        /** Stops when the download is cancelled. */
        internal suspend fun copy(file: File, out: OutputStream, onPercent: (Double) -> Unit) {
            val here = currentCoroutineContext()
            val total = file.length().coerceAtLeast(1)
            val buf = ByteArray(BLOCK)
            var done = 0L
            file.inputStream().use { input ->
                while (true) {
                    here.ensureActive()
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
