package io.github.shajed99.straw

import io.github.shajed99.straw.bridge.BridgeActivity
import io.github.shajed99.straw.core.ServiceLocator
import io.github.shajed99.straw.queue.QueueStarter
import kotlinx.coroutines.launch
import android.content.Intent
import android.content.pm.ShortcutInfo
import android.content.pm.ShortcutManager
import android.graphics.drawable.Icon
import io.github.shajed99.straw.notify.Notifications

class MainActivity : BridgeActivity() {
    override fun onCreate(savedInstanceState: android.os.Bundle?) {
        super.onCreate(savedInstanceState)
        // A launcher may disable shortcuts or rate-limit updates.
        runCatching {
            val manager = getSystemService(ShortcutManager::class.java)
            if (manager.dynamicShortcuts.none { it.id == "quick_download" }) {
                val quick = ShortcutInfo.Builder(this, "quick_download")
                    .setShortLabel("Quick download")
                    .setIcon(Icon.createWithResource(this, R.mipmap.ic_launcher))
                    .setIntent(Intent(this, MainActivity::class.java).setAction(Notifications.ACTION_ADD))
                    .build()
                manager.addDynamicShortcuts(listOf(quick))
            }
        }
    }

    override fun onPause() {
        io.github.shajed99.straw.update.AppInstaller.foreground(null)
        super.onPause()
    }

    override fun onResume() {
        super.onResume()
        // After Android 15's time limit the worker cannot restart until Straw is in the
        // foreground (SDD 7.2, 8.3 step 7).
        io.github.shajed99.straw.update.AppInstaller.foreground(this)
        if (intent.action == "io.github.shajed99.straw.INSTALL_READY") {
            intent.action = null
            io.github.shajed99.straw.update.AppInstaller.resumePending()
        }
        val sl = ServiceLocator
        sl.scope.launch {
            sl.recovered.await()
            if (sl.tasks.hasWork()) QueueStarter.ensureRunning(applicationContext)
        }
    }
}
