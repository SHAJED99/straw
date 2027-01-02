package io.github.shajed99.straw.storage

import org.junit.Assert.assertTrue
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

    /** The id comes from the site too. */
    @Test fun anIdCannotNameAnotherFolder() {
        for (id in listOf("../../DCIM/x", "..\\..\\x", "/sdcard/x", "..", "...", ".", "a/../../b", "x\u0000/y", "/", "")) {
            val name = FileNamer.baseName("***", "???", id, "mp4")
            assertTrue("$id gave $name", name.isNotEmpty() && name.none { it in "/\\\u0000" } && !name.startsWith("."))
            val dir = java.io.File("Straw")
            assertEquals(dir, FileNamer.inside(dir, FileNamer.unique(name, "mp4") { false }).parentFile)
        }
        assertEquals("download", FileNamer.baseName(null, null, "..", "mp4"))
        assertTrue(FileNamer.sanitize(null, "文".repeat(300)).toByteArray().size <= 200)
        assertEquals("", FileNamer.sanitize("??", ""))
    }

    @Test fun aNameThatLeavesItsFolderIsRefused() {
        for (bad in listOf("", ".", "..", "../x.mp4", "a/b.mp4", "a\\b.mp4", "x.mp4/../../y")) {
            assertTrue(bad, runCatching { FileNamer.inside(java.io.File("Straw"), bad) }.isFailure)
        }
    }

    @Test fun cutsTo120WithoutSplittingAnEmoji() {
        assertEquals(120, FileNamer.sanitize("x".repeat(200), "id").length)
        val s = FileNamer.sanitize("x".repeat(119) + "😀" + "y", "id")
        assertEquals("x".repeat(119), s)
    }

    @Test fun aLongNameFitsTheStorageInEveryScript() {
        for (letter in listOf("a", "é", "文", "😀")) {
            val name = FileNamer.sanitize(letter.repeat(120), "id")
            assertTrue(letter, FileNamer.unique(name, "pdf") { "(" !in it }.toByteArray().size < 255)
            assertEquals("no half letter", "", name.replace(letter, ""))
            assertTrue(name.length >= 60)
            assertTrue(FileNamer.fits(name))
            assertEquals(letter, letter == "a", FileNamer.fits(letter.repeat(120)))
        }
    }

    @Test fun uniqueAddsNumbers() {
        val taken = setOf("Song.mp3", "Song (2).mp3")
        assertEquals("Song (3).mp3", FileNamer.unique("Song", "mp3") { it in taken })
        assertEquals("Other.mp3", FileNamer.unique("Other", "mp3") { it in taken })
    }

    @Test fun baseNamePrefersTheCustomName() {
        assertEquals("My clip", FileNamer.baseName("My clip", "Video title", "id", "mp4"))
        assertEquals("Video title", FileNamer.baseName(null, "Video title", "id", "mp4"))
        assertEquals("id", FileNamer.baseName(null, null, "id", "mp4"))
    }

    @Test fun baseNameSanitizesTheCustomName() {
        assertEquals("ab cd", FileNamer.baseName(" a/b:  c*d ", "t", "id", "mp4"))
        assertEquals(120, FileNamer.baseName("x".repeat(300), "t", "id", "mp4").length)
    }

    @Test fun baseNameDropsAMatchingExtensionOnly() {
        assertEquals("song", FileNamer.baseName("song.MP3", "t", "id", "mp3"))
        assertEquals("song.v2", FileNamer.baseName("song.v2", "t", "id", "mp3"))
        assertEquals("clip.mkv", FileNamer.baseName("clip.mkv", "t", "id", "mp4"))
    }

    @Test fun unusableCustomNameFallsBackToTheTitle() {
        assertEquals("Video title", FileNamer.baseName("   ", "Video title", "id", "mp4"))
        assertEquals("Video title", FileNamer.baseName("??/..", "Video title", "id", "mp4"))
        assertEquals("Video title", FileNamer.baseName(".mp4", "Video title", "id", "mp4"))
        assertEquals("id", FileNamer.baseName("***", null, "id", "mp4"))
    }

    @Test fun aFileWithoutAnEndingGetsNoDot() {
        assertEquals("README", FileNamer.unique("README", "") { false })
        assertEquals("README (2)", FileNamer.unique("README", "") { it == "README" })
        assertEquals("README", FileNamer.baseName("README", null, "id", ""))
    }

    @Test fun cleansRequestValues() {
        assertEquals(null, FileNamer.cleanCustomName(null))
        assertEquals(null, FileNamer.cleanCustomName("  "))
        assertEquals("a b", FileNamer.cleanCustomName(" a b "))
        assertEquals(null, FileNamer.cleanTreeUri(null))
        assertEquals(null, FileNamer.cleanTreeUri(" "))
        val tree = "content://com.android.externalstorage.documents/tree/primary%3AMovies"
        assertEquals(tree, FileNamer.cleanTreeUri(" $tree "))
        assertEquals(FileNamer.STANDARD_FOLDER, FileNamer.cleanTreeUri("standard"))
    }

    @Test(expected = IllegalArgumentException::class)
    fun refusesATreeThatIsNotContent() {
        FileNamer.cleanTreeUri("file:///sdcard/Movies")
    }
}
