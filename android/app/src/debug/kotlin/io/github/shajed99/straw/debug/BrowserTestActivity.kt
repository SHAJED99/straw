package io.github.shajed99.straw.debug

import android.app.Activity
import android.content.SharedPreferences

/** An empty screen that hosts the browser window in tests. The user's own tabs and history stay untouched. */
class BrowserTestActivity : Activity() {
    override fun getSharedPreferences(name: String?, mode: Int): SharedPreferences =
        super.getSharedPreferences("test-$name", mode)
}
