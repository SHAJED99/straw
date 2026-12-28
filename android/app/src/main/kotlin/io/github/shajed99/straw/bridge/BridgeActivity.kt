package io.github.shajed99.straw.bridge

import io.github.shajed99.straw.browser.BrowserSource
import io.github.shajed99.straw.browser.StrawBrowser
import io.flutter.plugin.common.MethodChannel
import android.content.Context
import android.content.Intent
import io.flutter.FlutterInjector
import io.flutter.embedding.android.FlutterActivity
import io.flutter.embedding.android.FlutterActivityLaunchConfigs.BackgroundMode
import io.flutter.embedding.engine.FlutterEngine
import io.flutter.embedding.engine.FlutterEngineGroup
import io.flutter.embedding.engine.dart.DartExecutor

abstract class BridgeActivity : FlutterActivity() {
    private var browser: MethodChannel? = null
    private var viewer: StrawBrowser? = null
    private var diagnostics: io.flutter.plugin.common.MethodChannel? = null
    private var api: StrawApiImpl? = null
    open val share = false
    var sharedText: String? = null
    var launchUri: String? = null

    private fun receive(value: Intent) {
        if (share && value.action == Intent.ACTION_SEND) {
            sharedText = value.getCharSequenceExtra(Intent.EXTRA_TEXT)?.toString()
        } else if (!share) {
            launchUri = value.dataString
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
                    call.method == "dispose" -> {
                        viewer?.dispose()
                        viewer = null
                        result.success(null)
                    }
                    call.method !in listOf("open", "home") -> result.notImplemented()
                    call.method == "open" && BrowserSource.page(page) == null ->
                        result.error("invalid", "Use a public HTTPS page.", null)
                    viewer?.isShowing == true -> result.error("busy", "Browser already open.", null)
                    else -> try {
                        val dialog = viewer ?: StrawBrowser(this@BridgeActivity).also { viewer = it }
                        dialog.open(if (call.method == "open") page else null) { result.success(it) }
                    } catch (_: Exception) {
                        viewer?.dispose()
                        viewer = null
                        result.error("browser", "Could not open Android System WebView.", null)
                    }
                }
            }
        }
        diagnostics = io.github.shajed99.straw.core.Diagnostics.bind(this, flutterEngine.dartExecutor.binaryMessenger)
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
        else super.onActivityResult(requestCode, resultCode, data)
    }

    companion object {
        private var engines: FlutterEngineGroup? = null
        const val PERMISSION = 5401
        const val FOLDER = 5402
    }
}

class ShareActivity : BridgeActivity() {
    override val share get() = true
}
