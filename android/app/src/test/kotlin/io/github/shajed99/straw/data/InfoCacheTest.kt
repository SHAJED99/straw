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
    private val dir by lazy { tmp.newFolder("info") }
    private val cache by lazy { InfoCache(dir, Clock { now }) }

    @Test fun putThenGetWhileFresh() {
        val token = cache.put("{\"id\":\"x\"}")
        cache.keep(token)
        assertEquals("{\"id\":\"x\"}", cache.get(token)!!.readText())
        now += 31 * 60_000
        assertNull(cache.get(token))
        assertNotNull(cache.get(token, maxAgeMs = 60 * 60_000))
    }

    /** SRS-BRW-05: looking a video up and cancelling must not leave its details on the phone. */
    @Test fun aLookupReachesTheDiskOnlyWhenConfirmed() {
        val token = cache.put("{\"title\":\"secret\"}")
        assertEquals(0, dir.list()!!.size)
        assertNull(cache.get(token))
        cache.keep(token)
        assertEquals(listOf("$token.json"), dir.list()!!.toList())
        cache.keep(token)
        assertEquals("{\"title\":\"secret\"}", cache.get(token)!!.readText())
    }

    @Test fun forgetsOldLookupsThatWereNeverConfirmed() {
        val tokens = List(5) { cache.put("{}") }
        tokens.forEach(cache::keep)
        assertNull(cache.get(tokens.first()))
        tokens.drop(1).forEach { assertNotNull(cache.get(it)) }
    }

    @Test fun aLateConfirmationKeepsTheRealAge() {
        val token = cache.put("{}")
        now += 40 * 60_000
        cache.keep(token)
        assertNull("the links may have expired", cache.get(token))
        assertNotNull(cache.get(token, maxAgeMs = Long.MAX_VALUE))
    }

    @Test fun hugeLookupsDoNotPileUp() {
        val old = cache.put("a".repeat(5_000_000))
        val new = cache.put("b".repeat(9_000_000))
        listOf(old, new).forEach(cache::keep)
        assertNull(cache.get(old))
        assertNotNull(cache.get(new))
    }

    @Test fun runningTasksDoNotPushOutAnOpenLookup() {
        val open = cache.put("{}")
        val tasks = List(8) { cache.store("{}") }
        tasks.forEach { assertNotNull(cache.get(it)) }
        cache.keep(open)
        assertNotNull(cache.get(open))
        assertEquals(0, dir.list()!!.count { it.endsWith(".tmp") })
    }

    @Test fun clearAlsoForgetsLookupsInMemory() {
        val token = cache.put("{}")
        cache.clear()
        cache.keep(token)
        assertNull(cache.get(token))
    }

    @Test fun rejectsBadTokens() {
        assertNull(cache.get("../../etc/passwd"))
        assertNull(cache.get("00000000-0000-0000-0000-000000000000"))
    }

    @Test fun deleteOlderThan() {
        val token = cache.put("{}")
        cache.keep(token)
        now += 25 * 3_600_000L
        cache.deleteOlderThan()
        assertNull(cache.get(token, maxAgeMs = Long.MAX_VALUE))
    }
}
