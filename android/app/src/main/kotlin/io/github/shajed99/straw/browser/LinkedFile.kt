package io.github.shajed99.straw.browser

import io.github.shajed99.straw.storage.FileNamer
import java.net.URLDecoder

/** A file that is no video, which a site offers for download. */
internal class LinkedFile(
    val url: String,
    /** Without [ext]; the user can change it. */
    val base: String,
    /** Fixed, so an app cannot pass for a document. May be empty. */
    val ext: String,
    val mime: String?,
    val size: Long?,
    val userAgent: String?,
    /** The page with the link. */
    val referer: String?,
) {
    val end get() = if (ext.isEmpty()) "" else ".$ext"
    /** Android can install it. */
    val isApp get() = isApp(base + end)
    /** The same under a [name] the user gave it. */
    fun isApp(name: String) = mime == APK || name.substringAfterLast('.', "").lowercase() in APPS
    val kind get() = if (isApp) "App" else if (ext.isEmpty()) "File" else ext.uppercase()

    companion object {
        private const val APK = "application/vnd.android.package-archive"
        private val APPS = setOf("apk", "apks", "xapk", "apkm", "aab")
        /** Endings of a program on the server, which say nothing about the file it sends. */
        private val SCRIPTS = setOf("php", "asp", "aspx", "jsp", "cgi", "do", "ashx", "html", "htm")
        /** Types that say no more than "some file". */
        private val VAGUE = setOf("", "application/octet-stream", "binary/octet-stream", "application/force-download", "application/x-download", "application/download")
        private val STAR = Regex("""filename\*\s*=\s*([\w-]+)'[^']*'([^;]+)""", RegexOption.IGNORE_CASE)
        private val QUOTED = Regex("""filename\s*=\s*"((?:\\.|[^"\\])*)"""", RegexOption.IGNORE_CASE)
        private val PLAIN = Regex("""filename\s*=\s*([^;"]+)""", RegexOption.IGNORE_CASE)
        private val ENDING = Regex("[A-Za-z0-9]{1,10}")
        /** Invisible signs, which can also turn the reading direction and so hide the true ending. */
        private val HIDDEN = Regex("\\p{Cf}")

        /** [extensionOf] knows the usual ending for a type, [known] whether an ending has a type. */
        fun of(url: String, disposition: String?, type: String?, length: Long, userAgent: String?, referer: String?,
               extensionOf: (String) -> String?, known: (String) -> Boolean): LinkedFile {
            val mime = type?.substringBefore(';')?.trim()?.lowercase().orEmpty()
            val said = disposition?.let(::saidName)
            val path = url.substringBefore('#').substringBefore('?')
            val full = clean(said ?: decode(path.substringAfter("://").substringAfter('/', "").trimEnd('/').substringAfterLast('/'), "UTF-8"))
            var ext = full.substringAfterLast('.', "").takeIf { ENDING.matches(it) && full.length > it.length + 1 }.orEmpty()
            var base = if (ext.isEmpty()) full else full.dropLast(ext.length + 1)
            val usual = if (mime in VAGUE) null else extensionOf(mime)
            if (usual != null && (ext.isEmpty() || said == null && ext.lowercase() in SCRIPTS && !ext.equals(usual, true))) ext = usual
            // "Report v1.2" and "2301.12345" have no ending, only a dot.
            else if (usual != null && ext[0].isDigit() && !known(ext.lowercase()) && ext.lowercase() !in APPS) { base = full; ext = usual }
            // The type is what Android goes by when it opens the file.
            if (mime == APK && ext.lowercase() !in APPS) { base = full; ext = "apk" }
            base = FileNamer.sanitize(base, "")
            if (base.isEmpty()) base = FileNamer.sanitize(BrowserSource.page(url)?.host, "download")
            return LinkedFile(url, base, ext, mime.ifEmpty { null }, length.takeIf { it > 0 }, userAgent, referer)
        }

        private fun saidName(text: String): String? {
            val name = STAR.find(text)?.let { decode(it.groupValues[2].trim().trim('"'), it.groupValues[1]) }
                ?: QUOTED.find(text)?.groupValues?.get(1)?.replace(Regex("""\\(.)"""), "$1")?.let { if ('%' in it) decode(it, "UTF-8") else it }
                ?: PLAIN.find(text)?.groupValues?.get(1)?.trim()?.let { if ('%' in it) decode(it, "UTF-8") else it }
            return name?.takeIf { clean(it).isNotEmpty() }
        }

        /** Only the name, never a folder, and as it will be saved: the ending must not change after this. */
        private fun clean(name: String) = FileNamer.plain(name.replace(HIDDEN, "").substringAfterLast('/').substringAfterLast('\\'))

        /** In an address and in these headers a plus is a plus. */
        private fun decode(text: String, charset: String) =
            runCatching { URLDecoder.decode(text.replace("+", "%2B"), charset) }.getOrDefault(text)

        /** "820 KB", "3.4 MB", "1.20 GB". */
        fun sizeText(bytes: Long): String = when {
            bytes >= 1 shl 30 -> String.format(java.util.Locale.US, "%.2f GB", bytes / 1073741824.0)
            bytes >= 1 shl 20 -> String.format(java.util.Locale.US, "%.1f MB", bytes / 1048576.0)
            else -> "${(bytes + 1023) / 1024} KB"
        }
    }
}
