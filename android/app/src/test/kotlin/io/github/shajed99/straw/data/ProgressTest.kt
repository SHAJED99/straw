package io.github.shajed99.straw.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ProgressTest {
    @Test fun percentIs0To100() {
        assertEquals(25.0, Progress(250, 1000, null, null).percent!!, 1e-9)
        assertEquals(100.0, Progress(1200, 1000, null, null).percent!!, 1e-9)
    }

    @Test fun unknownOrZeroTotalGivesNull() {
        assertNull(Progress(10, null, null, null).percent)
        assertNull(Progress(10, 0, null, null).percent)
    }
}
