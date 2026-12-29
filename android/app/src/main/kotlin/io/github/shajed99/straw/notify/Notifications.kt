package io.github.shajed99.straw.notify

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.net.Uri
import android.os.Build
import android.os.SystemClock
import io.github.shajed99.straw.bridge.TaskEvent
import io.github.shajed99.straw.bridge.TaskStatus
import io.github.shajed99.straw.queue.TaskStateMachine
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.work.ForegroundInfo
import io.github.shajed99.straw.MainActivity
import io.github.shajed99.straw.R
import io.github.shajed99.straw.errors.ErrorCode
import io.github.shajed99.straw.queue.TaskNotifier
import io.github.shajed99.straw.storage.FinalFile

/**
 * Channels and notifications (SDD 7.10). Every post checks the notification permission first:
 * on Android 13+ the user may refuse it, and downloads still run (PRD).
 */
class Notifications(private val ctx: Context) : TaskNotifier {
    private val nm = NotificationManagerCompat.from(ctx)

    fun createChannels() {
        val m = ctx.getSystemService(NotificationManager::class.java)
        m.createNotificationChannels(listOf(
            NotificationChannel(CH_DOWNLOADS, "Downloads", NotificationManager.IMPORTANCE_LOW),
            NotificationChannel(CH_COMPLETED, "Finished downloads", NotificationManager.IMPORTANCE_DEFAULT),
            NotificationChannel(CH_UPDATES, "App updates", NotificationManager.IMPORTANCE_LOW),
            NotificationChannel(CH_SYSTEM, "Paused downloads", NotificationManager.IMPORTANCE_DEFAULT),
        ))
    }

    /** The worker's foreground notification (id 1). */
    fun foregroundInfo(active: Int, total: Int): ForegroundInfo =
        ForegroundInfo(ID_SUMMARY, summaryNotification(active, total), ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)

    override fun summary(active: Int, total: Int) = post(ID_SUMMARY, summaryNotification(active, total))

    /** Removes the summary when the worker ends. */
    fun clearSummary() = nm.cancel(ID_SUMMARY)

    override fun taskCompleted(taskId: Long, title: String, file: FinalFile) {
        nm.cancel(progressId(taskId))
        val open = Intent(ctx, MainActivity::class.java)
            .setAction(ACTION_OPEN_FILE)
            .setDataAndType(Uri.parse(file.uri), file.mime)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        post(doneId(taskId), NotificationCompat.Builder(ctx, CH_COMPLETED)
            .setSmallIcon(R.drawable.ic_stat_straw)
            .setContentTitle("Download complete")
            .setContentText(title)
            .setContentIntent(activity(open, doneId(taskId)))
            .setAutoCancel(true)
            .build())
    }

    override fun taskFailed(taskId: Long, title: String, code: ErrorCode) {
        nm.cancel(progressId(taskId))
        post(doneId(taskId), NotificationCompat.Builder(ctx, CH_COMPLETED)
            .setSmallIcon(R.drawable.ic_stat_straw)
            .setContentTitle("Download failed")
            .setContentText("$title · ${code.name}")
            .setContentIntent(activity(appIntent(), doneId(taskId)))
            .setAutoCancel(true)
            .build())
    }

    override fun cancelTask(taskId: Long) {
        nm.cancel(progressId(taskId))
        nm.cancel(doneId(taskId))
    }

    /** Android 15 stopped the worker after its daily time limit (SRS-DL-13). */
    fun timeLimitReached() {
        post(ID_TIME_LIMIT, NotificationCompat.Builder(ctx, CH_SYSTEM)
            .setSmallIcon(R.drawable.ic_stat_straw)
            .setContentTitle("Downloads paused")
            .setContentText("Downloads paused by Android's time limit. Open Straw to continue.")
            .setStyle(NotificationCompat.BigTextStyle()
                .bigText("Downloads paused by Android's time limit. Open Straw to continue."))
            .setContentIntent(activity(appIntent(), ID_TIME_LIMIT))
            .setAutoCancel(true)
            .build())
    }

    /** Clears the time-limit notice once the queue runs again. */
    fun clearTimeLimit() = nm.cancel(ID_TIME_LIMIT)

    private val lastProgress = mutableMapOf<Long, Long>()

    /** Called sequentially by the event collector. Never throttle removal. */
    suspend fun progress(event: TaskEvent, title: suspend () -> String?) {
        val id = event.taskId
        if (event.status !in TaskStateMachine.running) {
            lastProgress.remove(id)
            nm.cancel(progressId(id))
            // Retried or cancelled: an old "Download failed" no longer applies.
            if (event.status == TaskStatus.QUEUED || event.status == TaskStatus.CANCELLED) nm.cancel(doneId(id))
            return
        }
        val now = SystemClock.elapsedRealtime()
        if (now - (lastProgress[id] ?: -1000L) < 1000L) return
        lastProgress[id] = now
        val percent = event.percent?.toInt()?.coerceIn(0, 100)
        val details = listOfNotNull(
            event.stage?.name?.lowercase()?.replace('_', ' ')?.replaceFirstChar { it.uppercase() },
            percent?.let { "$it%" },
            event.speedBps?.let { "${it / 1024} KB/s" },
            event.etaSec?.let(::timeLeft),
        ).joinToString(" · ")
        post(progressId(id), NotificationCompat.Builder(ctx, CH_DOWNLOADS)
            .setSmallIcon(R.drawable.ic_stat_straw)
            .setContentTitle(title() ?: "Straw download")
            .setContentText(details)
            .setProgress(100, percent ?: 0, percent == null)
            .setOnlyAlertOnce(true).setSilent(true).setOngoing(true)
            .setContentIntent(activity(appIntent(), progressId(id))).build())
    }

    fun updateProgress(done: Long, total: Long?) {
        val percent = total?.takeIf { it > 0 }?.let { (100 * done / it).toInt() }
        post(ID_UPDATE_PROGRESS, NotificationCompat.Builder(ctx, CH_UPDATES)
            .setSmallIcon(R.drawable.ic_stat_straw).setContentTitle("Downloading Straw update")
            .setProgress(100, percent ?: 0, percent == null).setOnlyAlertOnce(true).setOngoing(true).build())
    }

    fun clearUpdateProgress() = nm.cancel(ID_UPDATE_PROGRESS)

    fun updateReady(intent: Intent) {
        post(ID_UPDATE_READY, NotificationCompat.Builder(ctx, CH_UPDATES)
            .setSmallIcon(R.drawable.ic_stat_straw)
            .setContentTitle("Straw update ready")
            .setContentText("Tap to install")
            .setContentIntent(activity(intent, ID_UPDATE_READY))
            .setAutoCancel(true).build())
    }

    private fun summaryNotification(active: Int, total: Int) = NotificationCompat.Builder(ctx, CH_DOWNLOADS)
        .setSmallIcon(R.drawable.ic_stat_straw)
        .setContentTitle(if (active > 0) "Downloading $active of $total" else "Preparing downloads")
        .setContentIntent(activity(appIntent(), ID_SUMMARY))
        .addAction(R.drawable.ic_stat_straw, "Add link",
            activity(appIntent().setAction(ACTION_ADD), ID_SUMMARY))
        .setOngoing(true)
        .setOnlyAlertOnce(true)
        .setSilent(true)
        .build()

    private fun appIntent() = Intent(ctx, MainActivity::class.java)
        .setAction(ACTION_DOWNLOADS)
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)

    private fun activity(intent: Intent, requestCode: Int): PendingIntent = PendingIntent.getActivity(
        ctx, requestCode, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    private fun post(id: Int, n: android.app.Notification) {
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) return
        try {
            nm.notify(id, n)
        } catch (_: SecurityException) {
            // Permission revoked between the check and the post.
        }
    }

    companion object {
        const val CH_DOWNLOADS = "downloads"
        const val CH_COMPLETED = "completed"
        const val CH_UPDATES = "updates"
        const val CH_SYSTEM = "system"
        const val ID_SUMMARY = 1
        const val ID_UPDATE_PROGRESS = 2
        const val ID_UPDATE_READY = 3
        const val ID_TIME_LIMIT = 4
        const val ACTION_DOWNLOADS = "io.github.shajed99.straw.DOWNLOADS"
        const val ACTION_ADD = "io.github.shajed99.straw.ADD_LINK"
        const val ACTION_OPEN_FILE = "io.github.shajed99.straw.OPEN_FILE"

        /** '45s left', '3m 20s left', '1h 5m left'. */
        internal fun timeLeft(seconds: Long): String = when {
            seconds >= 3600 -> "${seconds / 3600}h ${seconds % 3600 / 60}m left"
            seconds >= 60 -> "${seconds / 60}m ${seconds % 60}s left"
            else -> "${seconds}s left"
        }

        fun progressId(taskId: Long) = (1_000 + taskId).toInt()
        fun doneId(taskId: Long) = (100_000 + taskId).toInt()
    }
}
