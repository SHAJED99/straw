package io.github.shajed99.straw

import io.flutter.embedding.android.FlutterActivity
import io.github.shajed99.straw.core.ServiceLocator
import io.github.shajed99.straw.queue.QueueStarter
import kotlinx.coroutines.launch

class MainActivity : FlutterActivity() {
    override fun onResume() {
        super.onResume()
        // After Android 15's time limit the worker cannot restart until Straw is in the
        // foreground (SDD 7.2, 8.3 step 7).
        val sl = ServiceLocator
        sl.scope.launch {
            sl.recovered.await()
            if (sl.tasks.hasWork()) QueueStarter.ensureRunning(applicationContext)
        }
    }
}
