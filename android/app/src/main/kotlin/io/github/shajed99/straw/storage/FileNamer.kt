package io.github.shajed99.straw.storage

import java.io.File

/** File names for saved files (SDD 8.9, SRS-STO-04). Pure. */
object FileNamer {
    const val MAX_TITLE = 120
    /** Storage takes 255 for the whole name, with its number and ending. A Chinese character is 3 of them. */
    private const val MAX_BYTES = 200

    private val forbidden = Regex("[\\u0000-\\u001F\\u007F\\\\/:*?\"<>|]")
    private val spaces = Regex("\\s+")

    /** [title] with only what a file name may have, at its full length. */
    fun plain(title: String): String = title.replace(forbidden, "").replace(spaces, " ").trim(' ', '.')

    /** [name] would be saved as it is. */
    fun fits(name: String) = plain(name).let { sanitize(it, it) == it }

    /** [fallbackId] comes from the site like the title, so it gets the same treatment. Empty when neither is usable. */
    fun sanitize(title: String?, fallbackId: String): String = cut(plain(title.orEmpty())).ifEmpty { cut(plain(fallbackId)) }

    private fun cut(plain: String): String {
        var s = plain
        if (s.length > MAX_TITLE) {
            var end = MAX_TITLE
            if (Character.isHighSurrogate(s[end - 1])) end--
            s = s.substring(0, end).trimEnd(' ', '.')
        }
        while (s.toByteArray().size > MAX_BYTES) s = s.substring(0, s.offsetByCodePoints(s.length, -1)).trimEnd(' ', '.')
        return s
    }

    /** [name] in [dir]. Fails for a name that would leave it. */
    fun inside(dir: File, name: String): File {
        require(name.isNotEmpty() && name != "." && name != ".." && name.none { it == '/' || it == '\\' || it == '\u0000' }) { "not a file name" }
        return File(dir, name)
    }

    /**
     * Base name for a saved file: the per-task [customName] when it has something usable
     * left after sanitising (a trailing '.<ext>' matching the output type is dropped, since
     * the extension always comes from the format), else the sanitised [title], else [fallbackId],
     * else "download".
     */
    fun baseName(customName: String?, title: String?, fallbackId: String, ext: String): String {
        val fromTitle = sanitize(title, fallbackId)
        val custom = customName?.trim()?.let {
            if (ext.isNotEmpty() && it.endsWith(".$ext", ignoreCase = true)) it.dropLast(ext.length + 1) else it
        }
        return sanitize(custom, fromTitle).ifEmpty { "download" }
    }

    /** A per-task name from EnqueueRequest: trimmed, null when blank. */
    fun cleanCustomName(value: String?): String? = value?.trim()?.takeIf { it.isNotEmpty() }

    /** Instead of a folder: Movies/Straw or Music/Straw, whatever Settings say later. */
    const val STANDARD_FOLDER = "standard"

    /** A per-task folder from EnqueueRequest: null when blank, [STANDARD_FOLDER] or a content:// tree URI. */
    fun cleanTreeUri(value: String?): String? {
        val v = value?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        if (v == STANDARD_FOLDER) return v
        require(v.startsWith("content://")) { "outputTreeUri must be a content:// tree URI" }
        return v
    }

    /** 'name.ext', or 'name (2).ext', 'name (3).ext', … while [exists] says the name is taken. */
    fun unique(base: String, ext: String, exists: (String) -> Boolean): String {
        val end = if (ext.isEmpty()) "" else ".$ext"
        var candidate = "$base$end"
        var n = 2
        while (exists(candidate)) candidate = "$base (${n++})$end"
        return candidate
    }
}
