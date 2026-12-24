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

    /** 'name.ext', or 'name (2).ext', 'name (3).ext', … while [exists] says the name is taken. */
    fun unique(base: String, ext: String, exists: (String) -> Boolean): String {
        var candidate = "$base.$ext"
        var n = 2
        while (exists(candidate)) candidate = "$base (${n++}).$ext"
        return candidate
    }
}
