package io.github.shajed99.straw.update

import android.app.Activity
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.os.Build
import android.widget.Toast
import io.github.shajed99.straw.MainActivity
import io.github.shajed99.straw.bridge.InstallStart
import io.github.shajed99.straw.core.ServiceLocator as sl
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.io.File
import java.security.MessageDigest
import java.lang.ref.WeakReference
import java.util.concurrent.atomic.AtomicBoolean

object AppInstaller {
    private val prefs get() = sl.app.getSharedPreferences("app_install", Context.MODE_PRIVATE)
    val directory get() = File(sl.app.cacheDir, "updates")
    private val waiting = AtomicBoolean()
    @Volatile private var screen = WeakReference<Activity>(null)

    fun foreground(activity: Activity?) { screen = WeakReference(activity) }

    fun digest(file: File): String {
        val hash = MessageDigest.getInstance("SHA-256")
        file.inputStream().buffered().use { input ->
            val buffer = ByteArray(65536)
            while (true) {
                val n = input.read(buffer)
                if (n < 0) break
                hash.update(buffer, 0, n)
            }
        }
        return hash.digest().joinToString("") { "%02x".format(it) }
    }

    fun recover() {
        val path = prefs.getString("pending", null)
        directory.listFiles()?.filter { it.path != path && it.isFile }?.forEach { it.delete() }
        if (path != null) schedule(path)
    }

    private fun schedule(path: String) {
        prefs.edit().putString("pending", path).commit()
        if (!waiting.compareAndSet(false, true)) return
        sl.scope.launch {
            try {
                sl.recovered.await()
                sl.scheduler.isBusy.first { !it }
                val target = prefs.getString("pending", null) ?: return@launch
                if (screen.get() != null && sl.app.packageManager.canRequestPackageInstalls()) {
                    install(target, false)
                } else {
                    sl.notifications.updateReady(Intent(sl.app, MainActivity::class.java)
                        .setAction("io.github.shajed99.straw.INSTALL_READY")
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP))
                }
            } catch (e: Exception) {
                android.util.Log.w("Straw", "Could not schedule update", e)
                clear()
            } finally { waiting.set(false) }
        }
    }

    fun resumePending() {
        prefs.getString("pending", null)?.let { schedule(it) }
    }

    fun clear() { prefs.edit().remove("pending").apply() }

    @Suppress("DEPRECATION")
    fun install(path: String, waitForIdle: Boolean): InstallStart {
        val apk = File(path).canonicalFile
        require(apk.parentFile == directory.canonicalFile && apk.name.matches(Regex("[a-f0-9]{64}[.]apk")))
        check(digest(apk) == apk.nameWithoutExtension) { "Update checksum mismatch" }
        val pm = sl.app.packageManager
        val archive = pm.getPackageArchiveInfo(path, 0)
        check(archive?.packageName == sl.app.packageName) { "Unexpected APK package" }
        if (!pm.canRequestPackageInstalls()) return InstallStart.NEEDS_PERMISSION
        if (waitForIdle && sl.scheduler.isBusy.value) {
            schedule(path)
            return InstallStart.SCHEDULED_WHEN_IDLE
        }
        val installer = pm.packageInstaller
        val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL)
        params.setAppPackageName(sl.app.packageName)
        params.setSize(apk.length())
        val id = installer.createSession(params)
        try {
            installer.openSession(id).use { session ->
                session.openWrite("base.apk", 0, apk.length()).use { out ->
                    apk.inputStream().use { it.copyTo(out) }
                    session.fsync(out)
                }
                val flags = PendingIntent.FLAG_UPDATE_CURRENT or
                    (if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0)
                val callback = PendingIntent.getBroadcast(sl.app, id, Intent(sl.app, InstallResult::class.java), flags)
                session.commit(callback.intentSender)
            }
            clear()
            apk.delete()
        } catch (e: Exception) {
            installer.abandonSession(id)
            throw e
        }
        return InstallStart.STARTED
    }

    fun confirm(intent: Intent) {
        val activity = screen.get()
        if (activity != null && !activity.isFinishing) activity.startActivity(intent)
        else sl.notifications.updateReady(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }
}

class InstallResult : BroadcastReceiver() {
    @Suppress("DEPRECATION")
    override fun onReceive(context: Context, intent: Intent) {
        when (intent.getIntExtra(PackageInstaller.EXTRA_STATUS, -1)) {
            PackageInstaller.STATUS_PENDING_USER_ACTION ->
                intent.getParcelableExtra<Intent>(Intent.EXTRA_INTENT)?.let(AppInstaller::confirm)
            PackageInstaller.STATUS_SUCCESS -> AppInstaller.clear()
            else -> Toast.makeText(context, "Straw update was not installed", Toast.LENGTH_LONG).show()
        }
    }
}
