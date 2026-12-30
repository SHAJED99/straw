package io.github.shajed99.straw.storage

/** File names for saved files (SDD 8.9, SRS-STO-04). Pure. */
object FileNamer {
    const val MAX_TITLE = 120

    private val forbidden = Regex("[\\u0000-\\u001F\\u007F\\\\/:*?\"<>|]")
    private val spaces = Regex("\\s+")

    fun sanitize(title: String?, fallbackId: String): String {
        if (title.isNullOrBlank()) return fallbackId
        var s = title.replace(forbidden, "").replace(spaces, " ").trim(' ', '.')
        if (s.length > MAX_TITLE) {
            var end = MAX_TITLE
            if (Character.isHighSurrogate(s[end - 1])) end--
            s = s.substring(0, end).trimEnd(' ', '.')
        }
        return s.ifEmpty { fallbackId }
    }

    /**
     * Base name for a saved file: the per-task [customName] when it has something usable
     * left after sanitising (a trailing '.<ext>' matching the output type is dropped, since
     * the extension always comes from the format), else the sanitised [title], else [fallbackId].
     */
    fun baseName(customName: String?, title: String?, fallbackId: String, ext: String): String {
        val fromTitle = sanitize(title, fallbackId)
        val custom = customName?.trim()?.let {
            if (ext.isNotEmpty() && it.endsWith(".$ext", ignoreCase = true)) it.dropLast(ext.length + 1) else it
        }
        return sanitize(custom, fromTitle)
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
        var candidate = "$base.$ext"
        var n = 2
        while (exists(candidate)) candidate = "$base (${n++}).$ext"
        return candidate
    }
}
