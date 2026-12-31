package io.github.shajed99.straw.bridge

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.DocumentsContract
import android.provider.MediaStore
import android.provider.Settings
import android.widget.Toast
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.FileProvider
import io.github.shajed99.straw.BuildConfig
import io.github.shajed99.straw.core.ServiceLocator as sl
import io.github.shajed99.straw.errors.StrawError
import kotlinx.coroutines.*
import io.github.shajed99.straw.update.AppInstaller
import java.io.File


abstract class AndroidApi(private val activity: BridgeActivity) : StrawHostApi {
    protected val scope = MainScope()
    private val resolver = activity.contentResolver
    private var permission: ((Result<Boolean>) -> Unit)? = null
    private var folder: ((Result<FolderPick?>) -> Unit)? = null
    fun dispose() { scope.cancel() }

    protected fun <T> io(callback: (Result<T>) -> Unit, work: suspend () -> T) {
        scope.launch {
            val result = try {
                Result.success(withContext(Dispatchers.IO) { sl.recovered.await(); work() })
            } catch (e: CancellationException) {
                throw e
            } catch (e: FlutterError) {
                Result.failure(e)
            } catch (e: StrawError) {
                Result.failure(FlutterError(e.code.name, e.message, e.raw?.take(20480)))
            } catch (e: Exception) {
                Result.failure(FlutterError("E99", e.message ?: "Operation failed"))
            }
            callback(result)
        }
    }

    override fun deviceInfo() = DeviceInfo(
        Build.VERSION.SDK_INT.toLong(), Build.SUPPORTED_ABIS.toList(), Build.MANUFACTURER,
        Build.MODEL, BuildConfig.VERSION_NAME, BuildConfig.VERSION_CODE.toLong(), sl.lowRam,
    )
    override fun notificationsAllowed() = NotificationManagerCompat.from(activity).areNotificationsEnabled()
    private fun request(name: String, callback: (Result<Boolean>) -> Unit) {
        when {
            activity.checkSelfPermission(name) == PackageManager.PERMISSION_GRANTED -> callback(Result.success(true))
            permission != null -> callback(Result.failure(FlutterError("E99", "Permission request in progress")))
            else -> {
                permission = callback
                activity.requestPermissions(arrayOf(name), BridgeActivity.PERMISSION)
            }
        }
    }
    fun permissionResult(granted: Boolean) {
        val callback = permission
        permission = null
        callback?.invoke(Result.success(granted))
    }
    override fun requestNotificationPermission(callback: (Result<Boolean>) -> Unit) {
        if (Build.VERSION.SDK_INT >= 33) request(Manifest.permission.POST_NOTIFICATIONS, callback)
        else callback(Result.success(notificationsAllowed()))
    }
    override fun requestLegacyStoragePermission(callback: (Result<Boolean>) -> Unit) {
        if (Build.VERSION.SDK_INT <= 28) request(Manifest.permission.WRITE_EXTERNAL_STORAGE, callback)
        else callback(Result.success(true))
    }
    override fun pickFolder(callback: (Result<FolderPick?>) -> Unit) {
        if (folder != null) return callback(Result.failure(FlutterError("E99", "Folder picker already open")))
        folder = callback
        activity.startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT_TREE), BridgeActivity.FOLDER)
    }
    fun folderResult(uri: Uri?) {
        val callback = folder
        folder = null
        callback?.invoke(runCatching {
            uri?.let {
                resolver.takePersistableUriPermission(it, Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
                FolderPick(it.toString(), it.lastPathSegment?.substringAfterLast(':') ?: "Folder")
            }
        }.recoverCatching { throw FlutterError("E99", "Cannot access this folder") })
    }

    private fun external(uri: String): Uri {
        val parsed = Uri.parse(uri)
        if (parsed.scheme == "content") return parsed
        require(parsed.scheme == "file")
        return provider(File(requireNotNull(parsed.path)))
    }
    private fun provider(file: File) = FileProvider.getUriForFile(activity, activity.packageName + ".files", file)
    override fun openFile(contentUri: String, mimeType: String) {
        try {
            activity.startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(external(contentUri), mimeType)
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION))
        } catch (_: ActivityNotFoundException) {
            throw FlutterError("E99", "No app on this phone can open this file.")
        }
    }
    override fun shareFiles(contentUris: List<String>, mimeType: String) {
        val files = ArrayList(contentUris.map(::external))
        val send = if (files.size == 1) Intent(Intent.ACTION_SEND).putExtra(Intent.EXTRA_STREAM, files.first())
            else Intent(Intent.ACTION_SEND_MULTIPLE).putParcelableArrayListExtra(Intent.EXTRA_STREAM, files)
        activity.startActivity(Intent.createChooser(send.setType(mimeType).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION), null))
    }
    override fun filesExist(contentUris: List<String>, callback: (Result<List<Boolean>>) -> Unit) = io(callback) {
        contentUris.map {
            try {
                resolver.openFileDescriptor(external(it), "r")?.close()
                true
            } catch (e: Exception) {
                // Permission and transient provider failures are not evidence of deletion.
                !isMissing(e)
            }
        }
    }
    /** A folder provider reports a deleted document as an IllegalArgumentException naming the cause. */
    private fun isMissing(e: Exception) = e is java.io.FileNotFoundException ||
        e is IllegalArgumentException && e.message?.contains("FileNotFoundException") == true
    override fun savedSubtitles(contentUri: String, callback: (Result<Map<String, String>>) -> Unit) =
        io(callback) { sl.targets.savedSubtitles(contentUri) }
    override fun deleteFile(contentUri: String, callback: (Result<Boolean>) -> Unit) = io(callback) {
        val uri = external(contentUri)
        // Providers of custom folders refuse ContentResolver.delete().
        val removed = if (DocumentsContract.isDocumentUri(activity, uri)) {
            try {
                DocumentsContract.deleteDocument(resolver, uri)
            } catch (e: Exception) {
                if (isMissing(e)) true else throw e
            }
        } else deleteMedia(uri)
        if (removed) sl.targets.forgetSubtitles(contentUri)
        removed
    }
    /** Before Android 10 only pictures and videos go with their entry; other files would stay on the phone. */
    private fun deleteMedia(uri: Uri): Boolean {
        @Suppress("DEPRECATION") val column = MediaStore.MediaColumns.DATA
        val path = if (Build.VERSION.SDK_INT >= 29 || uri.authority != MediaStore.AUTHORITY) null
        else resolver.query(uri, arrayOf(column), null, null, null)?.use { if (it.moveToFirst()) it.getString(0) else null }
        val file = path?.let(::File)
        if (file != null && file.exists() && !file.delete()) return false
        return resolver.delete(uri, null, null) > 0 || file != null
    }
    override fun takeSharedText() = activity.sharedText.also { activity.sharedText = null }
    override fun takeLaunchUri() = activity.launchUri.also { activity.launchUri = null }
    override fun closeShareSheet() { if (activity.share) activity.finish() }
    override fun showToast(message: String) { Toast.makeText(activity, message, Toast.LENGTH_SHORT).show() }

    override fun canInstallPackages() = activity.packageManager.canRequestPackageInstalls()
    override fun openInstallPermissionSettings() {
        activity.startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:" + activity.packageName)))
    }
    private val updates get() = File(activity.cacheDir, "updates")
    override fun downloadUpdateApk(url: String, expectedSha256: String, version: String, callback: (Result<String>) -> Unit) = io(callback) {
        require(url.startsWith("https://github.com/SHAJED99/straw/releases/download/", ignoreCase = true))
        require(expectedSha256.matches(Regex("[a-fA-F0-9]{64}")))
        updates.mkdirs()
        val tmp = File.createTempFile("update", ".part", updates)
        try {
            check(sl.network.allows(sl.config.config.wifiOnly)) { "Waiting for an allowed network" }
            var last = 0L
            sl.http.download(url, tmp) { done, total ->
                check(sl.network.allows(sl.config.config.wifiOnly)) { "Network no longer allowed" }
                val now = android.os.SystemClock.elapsedRealtime()
                if (now - last >= 500) {
                    sl.notifications.updateProgress(done, total)
                    last = now
                }
            }
            check(AppInstaller.digest(tmp).equals(expectedSha256, true)) { "Update checksum mismatch" }
            val apk = File(updates, expectedSha256.lowercase() + ".apk")
            check(tmp.renameTo(apk))
            apk.absolutePath
        } finally { tmp.delete(); sl.notifications.clearUpdateProgress() }
    }
    override fun installApk(path: String, waitForIdle: Boolean, callback: (Result<InstallStart>) -> Unit) =
        io(callback) { AppInstaller.install(path, waitForIdle) }
}
