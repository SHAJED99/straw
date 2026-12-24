package io.github.shajed99.straw.spike

import android.content.Context
import android.os.Bundle
import android.os.Process
import android.os.SystemClock
import android.util.Log
import io.flutter.FlutterInjector
import io.flutter.embedding.android.FlutterActivity
import io.flutter.embedding.android.FlutterActivityLaunchConfigs.BackgroundMode
import io.flutter.embedding.engine.FlutterEngine
import io.flutter.embedding.engine.FlutterEngineGroup
import io.flutter.embedding.engine.dart.DartExecutor

/**
 * Spike S-05: a translucent activity whose engine is spawned from a
 * FlutterEngineGroup, next to a headless "main" engine; both open Drift.
 * Extras: boolean "shared" selects drift_flutter's shareAcrossIsolates.
 */
class SpikeShareActivity : FlutterActivity() {

    private var t0 = 0L

    override fun onCreate(savedInstanceState: Bundle?) {
        t0 = System.currentTimeMillis()
        val procAge = SystemClock.uptimeMillis() - Process.getStartUptimeMillis()
        Log.i(TAG, "S05 onCreate processAgeMs=$procAge warmGroup=${group != null}")
        super.onCreate(savedInstanceState)
    }

    override fun getBackgroundMode() = BackgroundMode.transparent

    override fun provideFlutterEngine(context: Context): FlutterEngine {
        val t = System.currentTimeMillis()
        val g = group ?: FlutterEngineGroup(context.applicationContext).also { group = it }
        val shared = intent.getBooleanExtra("shared", false)
        val startAt = System.currentTimeMillis() + 2500
        val args = listOf("t0=$t0", "at=$startAt") + if (shared) listOf("shared") else emptyList()
        val bundle = FlutterInjector.instance().flutterLoader().findAppBundlePath()

        fun spawn(entry: String) = g.createAndRunEngine(
            FlutterEngineGroup.Options(context)
                .setDartEntrypoint(DartExecutor.DartEntrypoint(bundle, "package:straw/spike/s05.dart", entry))
                .setDartEntrypointArgs(args)
        )

        val share = spawn("spikeShareEngine")
        Log.i(TAG, "S05 share engine spawned in ${System.currentTimeMillis() - t} ms")
        mainEngine?.destroy()
        mainEngine = spawn("spikeMainEngine")
        return share
    }

    override fun shouldDestroyEngineWithHost() = true

    companion object {
        private const val TAG = "STRAW_SPIKE"
        private var group: FlutterEngineGroup? = null
        private var mainEngine: FlutterEngine? = null
    }
}
