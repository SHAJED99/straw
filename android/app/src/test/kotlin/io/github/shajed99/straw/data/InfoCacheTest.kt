package io.github.shajed99.straw.data

import io.github.shajed99.straw.core.Clock
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class InfoCacheTest {
    @get:Rule val tmp = TemporaryFolder()
    private var now = System.currentTimeMillis()
    private val cache by lazy { InfoCache(tmp.newFolder("info"), Clock { now }) }

    @Test fun putThenGetWhileFresh() {
        val token = cache.put("{\"id\":\"x\"}")
        assertEquals("{\"id\":\"x\"}", cache.get(token)!!.readText())
        now += 31 * 60_000
        assertNull(cache.get(token))
        assertNotNull(cache.get(token, maxAgeMs = 60 * 60_000))
    }

    @Test fun rejectsBadTokens() {
        assertNull(cache.get("../../etc/passwd"))
        assertNull(cache.get("00000000-0000-0000-0000-000000000000"))
    }

    @Test fun deleteOlderThan() {
        val token = cache.put("{}")
        now += 25 * 3_600_000L
        cache.deleteOlderThan()
        assertNull(cache.get(token, maxAgeMs = Long.MAX_VALUE))
    }
}
