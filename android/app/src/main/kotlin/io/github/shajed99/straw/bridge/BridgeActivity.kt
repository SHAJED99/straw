package io.github.shajed99.straw.bridge

import io.github.shajed99.straw.browser.AdBlocker
import io.github.shajed99.straw.browser.BrowserSession
import io.github.shajed99.straw.browser.BrowserSource
import io.github.shajed99.straw.browser.Browser
import io.github.shajed99.straw.browser.BrowserWindow
import io.github.shajed99.straw.browser.Running
import io.github.shajed99.straw.browser.StrawBrowser
import io.github.shajed99.straw.browser.blockCapture
import io.flutter.plugin.common.MethodChannel
import io.github.shajed99.straw.notify.Notifications
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import io.flutter.FlutterInjector
import io.flutter.embedding.android.FlutterActivity
import io.flutter.embedding.android.FlutterActivityLaunchConfigs.BackgroundMode
import io.flutter.embedding.engine.FlutterEngine
import io.flutter.embedding.engine.FlutterEngineGroup
import io.flutter.embedding.engine.dart.DartExecutor

abstract class BridgeActivity : FlutterActivity() {
    private var activeDownloads = 0
    private var running: Running? = null
    private var browser: MethodChannel? = null
    private var viewer: Browser? = null
    /** Straw's Theme setting: light, dark or system. */
    private var theme = "system"
    private var themeSent = false
    private var showPrivate = false
    private var desktopSites = false
    /** Android keeps this per app, so the next start opens in the right colours. */
    private fun rememberTheme(next: String) {
        theme = next
        themeSent = true
        if (android.os.Build.VERSION.SDK_INT < 31) return
        getSystemService(android.app.UiModeManager::class.java).setApplicationNightMode(when (next) {
            "light" -> android.app.UiModeManager.MODE_NIGHT_NO
            "dark" -> android.app.UiModeManager.MODE_NIGHT_YES
            else -> android.app.UiModeManager.MODE_NIGHT_AUTO
        })
    }
    private fun dark() = when (theme) {
        "light" -> false
        "dark" -> true
        else -> resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES
    }
    internal fun selectedPlaylist() = viewer?.selectedRequest
    /** The page the user is on, or chose a video from, is in a private tab. */
    internal fun inPrivateTab() = viewer?.inPrivateTab == true
    private var filesPicked: ((Int, Intent?) -> Unit)? = null
    /** For a page that wants to upload something. */
    private fun pickFiles(intent: Intent, done: (Int, Intent?) -> Unit): Boolean {
        filesPicked?.invoke(RESULT_CANCELED, null)
        filesPicked = done
        return try {
            startActivityForResult(intent, FILES)
            true
        } catch (_: android.content.ActivityNotFoundException) {
            filesPicked = null
            false
        }
    }
    private fun createBrowser(channel: MethodChannel?): Browser {
        val folder = { callback: (Result<FolderPick?>) -> Unit -> requireNotNull(api).pickFolder(callback) }
        return if (oldBrowser) StrawBrowser(this, ::dark, { showPrivate }, channel, folder)
            else BrowserWindow(this, ::dark, { showPrivate }, channel, folder, ::pickFiles, { desktopSites })
    }
    private var diagnostics: io.flutter.plugin.common.MethodChannel? = null
    private var api: StrawApiImpl? = null
    open val share = false
    var sharedText: String? = null
    var launchUri: String? = null

    private fun receive(value: Intent) {
        if (share && value.action == Intent.ACTION_SEND) {
            sharedText = value.getCharSequenceExtra(Intent.EXTRA_TEXT)?.toString()
        } else if (!share) {
            launchUri = when (value.action) {
                Notifications.ACTION_DOWNLOADS -> "downloads"
                Notifications.ACTION_ADD -> "add"
                Notifications.ACTION_OPEN_FILE -> value.dataString
                    ?.takeIf { value.data?.scheme in setOf("content", "file") } ?: "completed"
                Intent.ACTION_VIEW -> value.dataString?.let { BrowserSource.secure(it) ?: it }?.takeIf { BrowserSource.page(it) != null } ?: "invalid"
                Intent.ACTION_MAIN -> "browser"
                else -> null
            }
        }
    }

    override fun provideFlutterEngine(context: Context): FlutterEngine {
        if (!share) return com.ryanheise.audioservice.AudioServicePlugin.getFlutterEngine(context)
        val group = engines ?: FlutterEngineGroup(applicationContext).also { engines = it }
        val entry = DartExecutor.DartEntrypoint(
            FlutterInjector.instance().flutterLoader().findAppBundlePath(),
            if (share) "shareMain" else "main",
        )
        return group.createAndRunEngine(FlutterEngineGroup.Options(context)
            .setDartEntrypoint(entry).setAutomaticallyRegisterPlugins(false)).also {
                it.plugins.add(com.github.dart_lang.jni.JniPlugin())
                it.plugins.add(com.github.dart_lang.jni_flutter.JniFlutterPlugin())
                it.plugins.add(io.flutter.plugins.urllauncher.UrlLauncherPlugin())
            }
    }

    override fun shouldDestroyEngineWithHost() = share
    override fun getBackgroundMode() = if (share) BackgroundMode.transparent else BackgroundMode.opaque

    override fun configureFlutterEngine(flutterEngine: FlutterEngine) {
        receive(intent)
        browser = MethodChannel(flutterEngine.dartExecutor.binaryMessenger, "straw/browser").apply {
            setMethodCallHandler { call, result ->
                val page = call.arguments as? String
                when {
                    call.method == "count" -> {
                        activeDownloads = call.argument<Int>("count") ?: 0
                        running = call.argument<String>("title")?.let { Running(it, call.argument<String>("detail").orEmpty(), call.argument<Int>("percent")) }
                        viewer?.showCount(activeDownloads, running)
                        result.success(null)
                    }
                    call.method == "settings" -> {
                        showPrivate = call.argument<Boolean>("showPrivate") == true
                        desktopSites = call.argument<Boolean>("desktopSites") == true
                        val blockAds = call.argument<Boolean>("blockAds") == true
                        if (blockAds != AdBlocker.on) BrowserSession.forgetPages()
                        AdBlocker.use(blockAds, this@BridgeActivity)
                        viewer?.protect()
                        val next = call.argument<String>("theme") ?: "system"
                        if (next != theme || !themeSent) rememberTheme(next)
                        viewer?.restyle()
                        result.success(null)
                    }
                    call.method == "clipText" -> result.success(BrowserWindow.clipText(this@BridgeActivity))
                    call.method == "dispose" -> {
                        viewer?.dispose()
                        viewer = null
                        result.success(null)
                    }
                    call.method !in listOf("open", "home") -> result.notImplemented()
                    call.method == "open" && BrowserSource.page(page) == null ->
                        result.error("invalid", "Use a public HTTPS page.", null)
                    viewer?.isShowing() == true -> result.error("busy", "Browser already open.", null)
                    else -> try {
                        val dialog = viewer ?: createBrowser(if (share) null else this).also { viewer = it }
                        // Left over from a private video that could not be added.
                        if (!share) window.blockCapture(false)
                        dialog.showCount(activeDownloads, running)
                        dialog.open(if (call.method == "open") page else null) { result.success(it) }
                        if (call.method == "home" && call.arguments == true) dialog.route("browser")
                    } catch (_: Exception) {
                        viewer?.dispose()
                        viewer = null
                        result.error("browser", "Could not open Android System WebView.", null)
                    }
                }
            }
        }
        diagnostics = io.github.shajed99.straw.core.Diagnostics.bind(this, flutterEngine.dartExecutor.binaryMessenger, ::inPrivateTab)
        api = StrawApiImpl(this, flutterEngine.dartExecutor.binaryMessenger)
    }

    override fun cleanUpFlutterEngine(flutterEngine: FlutterEngine) {
        browser?.setMethodCallHandler(null)
        browser = null
        viewer?.dispose()
        viewer = null
        diagnostics?.setMethodCallHandler(null)
        diagnostics = null
        api?.dispose()
        api = null
        super.cleanUpFlutterEngine(flutterEngine)
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        viewer?.restyle()
    }

    override fun onPause() {
        viewer?.pausePage()
        super.onPause()
    }

    override fun onResume() {
        super.onResume()
        viewer?.resumePage()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        receive(intent)
        val dialog = viewer
        val route = launchUri
        if (dialog != null && dialog.isShowing() && route != null) {
            launchUri = null
            dialog.route(route)
            return
        }
        sharedText?.let { text -> api?.flutter?.onSharedText(text) { if (it.isSuccess && sharedText == text) sharedText = null } }
        launchUri?.let { uri -> api?.flutter?.onLaunchUri(uri) { if (it.isSuccess && launchUri == uri) launchUri = null } }
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == PERMISSION) api?.permissionResult(grantResults.firstOrNull() == 0)
    }

    @Deprecated("Used by FlutterActivity")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        if (requestCode == FOLDER) api?.folderResult(if (resultCode == RESULT_OK) data?.data else null)
        else if (requestCode == FILES) filesPicked.also { filesPicked = null }?.invoke(resultCode, data)
        else super.onActivityResult(requestCode, resultCode, data)
    }

    companion object {
        /** In debug builds `adb shell setprop debug.straw.browser old` brings the old browser back. */
        private val oldBrowser by lazy {
            io.github.shajed99.straw.BuildConfig.DEBUG &&
                Runtime.getRuntime().exec(arrayOf("getprop", "debug.straw.browser")).inputStream.bufferedReader().readText().trim() == "old"
        }
        private var engines: FlutterEngineGroup? = null
        const val PERMISSION = 5401
        const val FOLDER = 5402
        const val FILES = 5403
    }
}

class ShareActivity : BridgeActivity() {
    override val share get() = true
}
