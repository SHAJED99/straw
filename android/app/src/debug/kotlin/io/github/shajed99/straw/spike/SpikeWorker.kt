package io.github.shajed99.straw.spike

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.pm.ServiceInfo
import android.os.Build
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.work.CoroutineWorker
import androidx.work.ForegroundInfo
import androidx.work.WorkerParameters
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import java.io.File

/**
 * Spike S-06: a foreground (dataSync) CoroutineWorker, like DownloadWorker
 * (SDD 7.4), that writes a heartbeat every 5 s. Used to see whether it
 * survives swipe-away and what stop reason the Android 15 time limit gives.
 */
class SpikeWorker(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {

    override suspend fun doWork(): Result {
        val minutes = inputData.getInt("minutes", 10)
        val beats = File(applicationContext.filesDir, "s06-heartbeat.txt")
        val start = System.currentTimeMillis()
        setForeground(info(0))
        Log.i(TAG, "S06 worker started, minutes=$minutes")
        try {
            while (System.currentTimeMillis() - start < minutes * 60_000L) {
                val s = (System.currentTimeMillis() - start) / 1000
                beats.appendText("$s\n")
                Log.i(TAG, "S06 beat ${s}s")
                if (s % 30 == 0L) setForeground(info(s))
                delay(5_000)
            }
            Log.i(TAG, "RESULT S06 worker completed ${minutes} min")
            return Result.success()
        } catch (e: CancellationException) {
            Log.i(TAG, "RESULT S06 worker stopped after ${(System.currentTimeMillis() - start) / 1000}s " +
                "stopReason=${if (Build.VERSION.SDK_INT >= 31) stopReason else -1}")
            throw e
        }
    }

    override suspend fun getForegroundInfo() = info(0)

    private fun info(seconds: Long): ForegroundInfo {
        val nm = applicationContext.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL, "Spike downloads", NotificationManager.IMPORTANCE_LOW)
        )
        val n = NotificationCompat.Builder(applicationContext, CHANNEL)
            .setSmallIcon(android.R.drawable.stat_sys_download)
            .setContentTitle("Straw spike S-06")
            .setContentText("Running ${seconds}s")
            .setOngoing(true)
            .build()
        return ForegroundInfo(42, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
    }

    companion object {
        private const val TAG = "STRAW_SPIKE"
        private const val CHANNEL = "spike"
    }
}
