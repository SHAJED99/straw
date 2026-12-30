package io.github.shajed99.straw.browser

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.LruCache
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import java.io.File
import java.security.MessageDigest
import java.util.concurrent.Executors

/** Icons that visited sites supplied themselves. Nothing is ever fetched for them, and private tabs add none. */
internal class SiteIcons(private val folder: File) {
    private val memory = LruCache<String, ImageBitmap>(60)
    private val missing = mutableSetOf<String>()

    private fun key(host: String) = host.removePrefix("www.")
    private fun file(host: String) = File(folder, MessageDigest.getInstance("SHA-256").digest(key(host).toByteArray())
        .take(12).joinToString("") { "%02x".format(it) } + ".png")

    fun keep(host: String, picture: Bitmap) {
        if (picture.width < 16 || picture.height < 16) return
        // Sites may send several sizes; the sharpest one is kept.
        val old = memory[key(host)]
        if (old != null && old.width >= minOf(picture.width, SIZE)) return
        val icon = if (picture.width > SIZE) Bitmap.createScaledBitmap(picture, SIZE, SIZE, true) else picture.copy(Bitmap.Config.ARGB_8888, false) ?: return
        memory.put(key(host), icon.asImageBitmap())
        missing -= key(host)
        disk.execute {
            runCatching {
                folder.mkdirs()
                file(host).outputStream().use { icon.compress(Bitmap.CompressFormat.PNG, 100, it) }
                folder.listFiles().orEmpty().sortedByDescending { it.lastModified() }.drop(MAX).forEach { it.delete() }
            }
        }
    }

    /** Small files, read once per host. */
    fun of(host: String?): ImageBitmap? {
        val name = key(host ?: return null)
        memory[name]?.let { return it }
        if (name in missing) return null
        val icon = runCatching { file(host).takeIf { it.isFile }?.let { BitmapFactory.decodeFile(it.path) } }.getOrNull()?.asImageBitmap()
        if (icon == null) missing += name else memory.put(name, icon)
        return icon
    }

    /** Forgets all sites but the hosts in [keep]. */
    fun clear(keep: Collection<String> = emptyList()) {
        memory.evictAll()
        missing.clear()
        val stay = keep.map { file(it).name }.toSet()
        disk.execute { folder.listFiles()?.forEach { if (it.name !in stay) it.delete() } }
    }

    private companion object {
        val disk = Executors.newSingleThreadExecutor()
        const val SIZE = 96
        const val MAX = 200
    }
}
