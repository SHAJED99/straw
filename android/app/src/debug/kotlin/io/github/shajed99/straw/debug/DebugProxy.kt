package io.github.shajed99.straw.debug

import android.content.ContentProvider
import android.content.ContentValues
import android.net.Uri
import android.system.Os

/**
 * Debug builds only: `adb shell setprop debug.straw.proxy http://10.0.2.2:18899` sends the engine
 * through a proxy. The emulator's network loses the end of a reply when the server closes the
 * connection, which looks like "record layer failure". A provider runs before the app starts, so
 * every engine process inherits the setting.
 */
class DebugProxy : ContentProvider() {
    override fun onCreate(): Boolean {
        val proxy = Runtime.getRuntime().exec(arrayOf("getprop", "debug.straw.proxy"))
            .inputStream.bufferedReader().use { it.readText().trim() }
        if (proxy.isNotEmpty()) for (name in listOf("https_proxy", "http_proxy")) Os.setenv(name, proxy, true)
        return true
    }
    override fun query(u: Uri, p: Array<String>?, s: String?, a: Array<String>?, o: String?) = null
    override fun getType(uri: Uri) = null
    override fun insert(uri: Uri, values: ContentValues?) = null
    override fun delete(uri: Uri, s: String?, a: Array<String>?) = 0
    override fun update(uri: Uri, v: ContentValues?, s: String?, a: Array<String>?) = 0
}
