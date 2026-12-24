package io.github.shajed99.straw.storage

import java.io.File

/** Private per-task folders `filesDir/tasks/<taskId>/` (SDD 8.2, SRS-DL-11). */
class WorkDirs(private val root: File) {
    fun of(taskId: Long): File = File(root, taskId.toString())

    /** Deletes the task's folder and everything in it. */
    fun delete(taskId: Long): Boolean = of(taskId).let { !it.exists() || it.deleteRecursively() }
}
