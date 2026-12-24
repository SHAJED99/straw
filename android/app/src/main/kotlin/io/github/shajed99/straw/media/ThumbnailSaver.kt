package io.github.shajed99.straw.media

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import java.io.File
import java.io.IOException

/** The library's thumbnail (SDD 7.5): any image yt-dlp wrote → JPEG, longest side at most 1280 px. */
object ThumbnailSaver {
    private const val MAX_SIDE = 1280
    private const val QUALITY = 90

    fun toJpeg(input: File, out: File) {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(input.absolutePath, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) throw IOException("not an image: ${input.name}")
        var sample = 1
        while (maxOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= MAX_SIDE) sample *= 2
        val decoded = BitmapFactory.decodeFile(input.absolutePath, BitmapFactory.Options().apply { inSampleSize = sample })
            ?: throw IOException("cannot decode ${input.name}")
        val longest = maxOf(decoded.width, decoded.height)
        val bitmap = if (longest > MAX_SIDE) {
            val scale = MAX_SIDE.toFloat() / longest
            Bitmap.createScaledBitmap(decoded, Math.round(decoded.width * scale), Math.round(decoded.height * scale), true)
        } else decoded
        out.parentFile?.mkdirs()
        val tmp = File(out.parentFile, out.name + ".tmp")
        tmp.outputStream().use { bitmap.compress(Bitmap.CompressFormat.JPEG, QUALITY, it) }
        if (bitmap !== decoded) bitmap.recycle()
        decoded.recycle()
        if (!tmp.renameTo(out)) throw IOException("cannot write ${out.name}")
    }
}
