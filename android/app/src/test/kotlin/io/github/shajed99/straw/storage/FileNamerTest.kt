package io.github.shajed99.straw.storage

import org.junit.Assert.assertEquals
import org.junit.Test

class FileNamerTest {
    @Test fun removesForbiddenCharacters() {
        assertEquals("ab cd", FileNamer.sanitize("a\\b/: *?\"<>| c\u0001d", "id"))
        assertEquals("Live set", FileNamer.sanitize("  ..Live \t\n set.. ", "id"))
    }

    @Test fun emptyBecomesTheId() {
        assertEquals("abc123", FileNamer.sanitize(null, "abc123"))
        assertEquals("abc123", FileNamer.sanitize("   ", "abc123"))
        assertEquals("abc123", FileNamer.sanitize("???...", "abc123"))
    }

    @Test fun cutsTo120WithoutSplittingAnEmoji() {
        assertEquals(120, FileNamer.sanitize("x".repeat(200), "id").length)
        val s = FileNamer.sanitize("x".repeat(119) + "😀" + "y", "id")
        assertEquals("x".repeat(119), s)
    }

    @Test fun uniqueAddsNumbers() {
        val taken = setOf("Song.mp3", "Song (2).mp3")
        assertEquals("Song (3).mp3", FileNamer.unique("Song", "mp3") { it in taken })
        assertEquals("Other.mp3", FileNamer.unique("Other", "mp3") { it in taken })
    }
}
