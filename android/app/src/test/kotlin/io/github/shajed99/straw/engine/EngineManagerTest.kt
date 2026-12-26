package io.github.shajed99.straw.engine

import android.content.SharedPreferences
import io.github.shajed99.straw.errors.ErrorCode
import io.github.shajed99.straw.errors.StrawError
import io.github.shajed99.straw.update.HttpsClient
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.File

/** SRS-ENG-02…05: check rules, idle-queue install, failure keeps the engine, bundled sync. */
class EngineManagerTest {
    private val day = 24L * 60 * 60 * 1000
    private var now = 100 * day
    private val prefs = MemoryPrefs()
    private val busy = MutableStateFlow(false)
    private var unmetered = true
    private var latest = "2026.12.20"
    private var latestCalls = 0
    private val installed = mutableListOf<String>()
    private var installFails = false
    private var reinstalled = 0
    private var allowed = true
    private var cleared = 0
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    @After fun stop() = scope.cancel()

    private fun manager(libraryVersion: String? = null, bundled: String = "2025.11.12"): EngineManager {
        val fake = FakeUpdater()
        return EngineManager(
            prefs, fake, EngineGate(), busy, { unmetered }, { now }, bundled, { libraryVersion }, { reinstalled++ },
            scope, { allowed }, { cleared++ },
        )
    }

    private inner class FakeUpdater : EngineUpdater(HttpsClient("t"), File("unused"), { "" }) {
        override suspend fun latestRelease(): Release {
            latestCalls++
            return Release(latest, "https://github.com/b", "https://github.com/s")
        }
        override suspend fun install(release: Release) {
            if (installFails) throw IllegalStateException("checksum mismatch")
            installed += release.tag
        }
    }

    @Test fun dueRule() {
        assertTrue(EngineManager.isDue(10 * day, null, autoCheck = true, unmetered = true))
        assertFalse(EngineManager.isDue(10 * day, 4 * day, autoCheck = true, unmetered = true))
        assertTrue(EngineManager.isDue(11 * day, 4 * day, autoCheck = true, unmetered = true))
        assertFalse(EngineManager.isDue(11 * day, null, autoCheck = true, unmetered = false))
        assertFalse(EngineManager.isDue(11 * day, null, autoCheck = false, unmetered = true))
    }

    @Test fun autoCheckRespectsRulesAndForceIgnoresThem() = runBlocking {
        val m = manager()
        m.syncBundled()
        assertEquals("2025.11.12", m.state().version)
        assertEquals("2026.12.20", m.check(force = false).latestKnown)
        assertEquals(1, latestCalls)
        now += day
        m.check(force = false)
        assertEquals(1, latestCalls)          // within 7 days
        now += 7 * day
        unmetered = false
        m.check(force = false)
        assertEquals(1, latestCalls)          // metered
        m.check(force = true)
        assertEquals(2, latestCalls)
        assertEquals(now, m.state().lastCheckedAtMs)
    }

    @Test fun updateWaitsForIdleQueueThenRecordsVersion() = runBlocking {
        val m = manager()
        m.syncBundled()
        busy.value = true
        val job = async { m.update() }
        delay(100)
        assertTrue(installed.isEmpty())
        assertTrue(m.state().updating)
        busy.value = false
        val s = withTimeout(2000) { job.await() }
        assertEquals(listOf("2026.12.20"), installed)
        assertEquals("2026.12.20", s.version)
        assertNull(s.latestKnown)
        assertFalse(s.updating)
        assertEquals("2026.12.20", manager().state().version)   // persisted
    }

    @Test fun failedUpdateKeepsVersionAndThrowsE99() = runBlocking {
        val m = manager()
        m.syncBundled()
        m.check(force = true)
        installFails = true
        try {
            m.update()
            fail("expected E99")
        } catch (e: StrawError) {
            assertEquals(ErrorCode.E99, e.code)
        }
        assertEquals("2025.11.12", m.state().version)
        assertEquals("2026.12.20", m.state().latestKnown)
        assertFalse(m.state().updating)
    }

    @Test fun upToDateUpdateInstallsNothing() = runBlocking {
        latest = "2025.11.12"
        val m = manager()
        m.syncBundled()
        m.update()
        assertTrue(installed.isEmpty())
    }

    @Test fun bundledEngineIsReplacedOnceBeforeFirstUse() = runBlocking {
        val m = manager()
        m.syncBundled()
        listOf(async { m.updateBundled() }, async { m.updateBundled() }).forEach { it.await() }
        assertEquals(listOf("2026.12.20"), installed)
        assertEquals("2026.12.20", m.state().version)
        assertEquals(1, cleared)
        latest = "2027.01.01"
        now += 30 * day
        m.updateBundled()                     // no longer the bundled engine: the user decides
        assertEquals(1, installed.size)
    }

    @Test fun bundledUpdateRespectsSettingsNetworkAndQueue() = runBlocking {
        val m = manager()
        m.syncBundled()
        allowed = false
        m.updateBundled()
        allowed = true
        busy.value = true
        m.updateBundled()
        busy.value = false
        m.autoCheck = false
        m.updateBundled()
        assertEquals(0, latestCalls)
        m.autoCheck = true
        m.updateBundled()
        assertEquals(1, installed.size)
    }

    @Test fun failedBundledUpdateDoesNotThrowAndWaitsBeforeRetrying() = runBlocking {
        val m = manager()
        m.syncBundled()
        installFails = true
        m.updateBundled()
        assertEquals("2025.11.12", m.state().version)
        installFails = false
        m.updateBundled()
        assertTrue(installed.isEmpty())
        now += EngineManager.AUTO_RETRY_MS
        m.updateBundled()
        assertEquals(1, installed.size)
    }

    @Test fun bundledUpdateSkipsWhenACheckFoundNothingNewer() = runBlocking {
        latest = "2025.11.12"
        val m = manager()
        m.syncBundled()
        m.updateBundled()
        now += day
        m.updateBundled()
        assertEquals(1, latestCalls)
    }

    @Test fun syncBundledReplacesAnOlderDownloadedEngine() {
        prefs.edit().putString("engine.version", "2025.10.01").apply()
        val m = manager(bundled = "2025.11.12")
        m.syncBundled()
        assertEquals(1, reinstalled)
        assertEquals("2025.11.12", m.state().version)
    }

    @Test fun syncBundledKeepsANewerEngineAndLearnsTheLibraryVersion() {
        val m = manager(libraryVersion = "2026.12.12")
        m.syncBundled()
        assertEquals(0, reinstalled)
        assertEquals("2026.12.12", m.state().version)
        assertEquals("2026.12.12", prefs.getString("engine.version", null))
    }

    /** Enough SharedPreferences for EngineManager. */
    private class MemoryPrefs : SharedPreferences {
        val map = HashMap<String, Any?>()
        override fun getAll(): MutableMap<String, *> = map
        override fun getString(key: String, defValue: String?) = map[key] as String? ?: defValue
        override fun getStringSet(key: String, defValues: MutableSet<String>?) = defValues
        override fun getInt(key: String, defValue: Int) = map[key] as Int? ?: defValue
        override fun getLong(key: String, defValue: Long) = map[key] as Long? ?: defValue
        override fun getFloat(key: String, defValue: Float) = map[key] as Float? ?: defValue
        override fun getBoolean(key: String, defValue: Boolean) = map[key] as Boolean? ?: defValue
        override fun contains(key: String) = map.containsKey(key)
        override fun registerOnSharedPreferenceChangeListener(l: SharedPreferences.OnSharedPreferenceChangeListener?) {}
        override fun unregisterOnSharedPreferenceChangeListener(l: SharedPreferences.OnSharedPreferenceChangeListener?) {}
        override fun edit(): SharedPreferences.Editor = object : SharedPreferences.Editor {
            val changes = HashMap<String, Any?>()
            val removed = HashSet<String>()
            override fun putString(key: String, value: String?): SharedPreferences.Editor = apply { changes[key] = value }
            override fun putStringSet(key: String, values: MutableSet<String>?): SharedPreferences.Editor = apply { changes[key] = values }
            override fun putInt(key: String, value: Int): SharedPreferences.Editor = apply { changes[key] = value }
            override fun putLong(key: String, value: Long): SharedPreferences.Editor = apply { changes[key] = value }
            override fun putFloat(key: String, value: Float): SharedPreferences.Editor = apply { changes[key] = value }
            override fun putBoolean(key: String, value: Boolean): SharedPreferences.Editor = apply { changes[key] = value }
            override fun remove(key: String): SharedPreferences.Editor = apply { removed += key }
            override fun clear(): SharedPreferences.Editor = apply { removed += map.keys }
            override fun commit(): Boolean { apply(); return true }
            override fun apply() {
                removed.forEach { map.remove(it) }
                map.putAll(changes)
            }
        }
    }
}
