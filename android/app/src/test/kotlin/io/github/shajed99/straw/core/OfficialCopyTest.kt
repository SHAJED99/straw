package io.github.shajed99.straw.core

import io.github.shajed99.straw.core.OfficialCopy.Origin
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** SRS-ABT-04. The real certificate is checked on a signed release. */
class OfficialCopyTest {
    private val other = "someone else".toByteArray()

    @Test fun anotherSignerIsNotOfficial() {
        assertEquals(Origin.OTHER, OfficialCopy.judge(listOf(other), debug = false))
        assertEquals(Origin.OTHER, OfficialCopy.judge(listOf(other, other), debug = false))
    }

    @Test fun debugBuildsAreTestBuilds() = assertEquals(Origin.TEST, OfficialCopy.judge(listOf(other), debug = true))

    @Test fun noAnswerIsNoWarning() = assertNull(OfficialCopy.judge(emptyList(), debug = false))

    @Test fun fingerprintsAreLowerCaseHex() {
        assertTrue(Regex("[0-9a-f]{64}").matches(OfficialCopy.FINGERPRINT))
        assertEquals("ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad", OfficialCopy.sha256("abc".toByteArray()))
    }
}
