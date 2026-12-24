package io.github.shajed99.straw.queue

import io.github.shajed99.straw.errors.ErrorCode
import io.github.shajed99.straw.storage.FinalFile

/** What the scheduler tells the user through notifications (Notifications implements it). */
interface TaskNotifier {
    /** "Downloading [active] of [total]" on the foreground notification. */
    fun summary(active: Int, total: Int)
    fun taskCompleted(taskId: Long, title: String, file: FinalFile)
    fun taskFailed(taskId: Long, title: String, code: ErrorCode)
    fun cancelTask(taskId: Long)
}
