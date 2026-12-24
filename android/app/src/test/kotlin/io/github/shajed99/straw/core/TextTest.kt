package io.github.shajed99.straw.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test

class TextTest {
    @Test fun shortStringUnchanged() {
        val s = "abc"
        assertSame(s, s.cutUtf8(3))
    }

    @Test fun cutsAsciiAtLimit() = assertEquals("ab", "abcd".cutUtf8(2))

    @Test fun neverSplitsACharacter() {
        // "আ" is 3 bytes in UTF-8; 5 bytes allow "a" + one Bangla letter, not half of the second.
        assertEquals("aআ", "aআআ".cutUtf8(5))
        assertEquals("a", "aআ".cutUtf8(3))
        // 4-byte emoji
        assertEquals("", "😀".cutUtf8(3))
    }
}
