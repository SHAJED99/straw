package io.github.shajed99.straw.storage

import android.content.Context
import android.os.Build
import android.provider.MediaStore
import io.github.shajed99.straw.bridge.TaskStatus
import io.github.shajed99.straw.data.TaskRepository
import java.io.File

/** Runs behind the recovery barrier, before any worker may create an output. */
object PendingCleanup {
    suspend fun run(context: Context, tasks: TaskRepository, targets: OutputTargetFactory) {
        val root = File(context.filesDir, "tasks")
        for (dir in root.listFiles().orEmpty()) {
            val id = dir.name.toLongOrNull() ?: continue
            if (dir.isDirectory && dir.canonicalFile == dir.absoluteFile && disposable(tasks.get(id)?.status)) {
                dir.deleteRecursively()
            }
        }
        // Only remove recorded legacy partials. A matching name alone does not
        // establish ownership in a public folder.
        for (status in listOf(TaskStatus.FAILED, TaskStatus.CANCELLED)) {
            for (task in tasks.byStatus(status)) {
                val path = task.outputUri ?: continue
                if (path.startsWith("/") && File(path).name.matches(Regex("""\..+\.part"""))) {
                    targets.discard(path)
                    if (!File(path).exists()) tasks.clearOutput(task.id)
                }
            }
        }
        for (task in tasks.byStatus(TaskStatus.CANCELLED)) tasks.removeCancelled(task.id)
        if (Build.VERSION.SDK_INT < 29) return
        val protected = tasks.visible().filterNot { it.status == TaskStatus.FAILED }
            .mapNotNull { it.outputUri?.substringAfterLast('/')?.toLongOrNull() }.toSet()
        val collection = MediaStore.Files.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        val where = "is_pending=1 AND owner_package_name=? AND relative_path IN (?,?,?,?)"
        val args = arrayOf(context.packageName, "Movies/Straw/", "Music/Straw/", "Download/Straw/", "Download/")
        val resolver = context.contentResolver
        val ids = mutableListOf<Long>()
        @Suppress("DEPRECATION")
        resolver.query(MediaStore.setIncludePending(collection), arrayOf("_id"), where, args, null)?.use {
            while (it.moveToNext()) ids.add(it.getLong(0))
        }
        for (id in ids) if (id !in protected) {
            resolver.delete(collection, "$where AND _id=?", args + id.toString())
        }
    }

    internal fun disposable(status: TaskStatus?) =
        status == null || status == TaskStatus.CANCELLED || status == TaskStatus.COMPLETED
}
