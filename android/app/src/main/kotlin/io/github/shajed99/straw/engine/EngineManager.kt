package io.github.shajed99.straw.engine

import android.content.SharedPreferences
import android.util.Log
import io.github.shajed99.straw.bridge.EngineState
import io.github.shajed99.straw.core.Clock
import io.github.shajed99.straw.errors.ErrorCode
import io.github.shajed99.straw.errors.StrawError
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull

/**
 * The yt-dlp version, update checks and installs (SDD 7.8, SRS-ENG-01…06). State lives in
 * SharedPreferences `straw_native` so it survives with no Flutter engine.
 *
 * @param queueBusy TaskScheduler.isBusy: an install waits until it is false (SRS-ENG-05)
 * @param unmetered whether the current network is unmetered (auto-checks only then, SRS-ENG-02)
 * @param bundledVersion the yt-dlp inside youtubedl-android (BuildConfig.BUNDLED_YTDLP)
 * @param libraryVersion the version youtubedl-android's own updater recorded, if it ever ran
 * @param reinstallBundled deletes the engine file and lets youtubedl-android unpack its bundled one
 * @param scope outlives the caller, so an automatic update is never cut off half-way
 * @param downloadsAllowed whether the network and the Wi-Fi only setting allow downloads now
 * @param onInstalled runs after a new engine is in place (drops info saved by the old one)
 */
class EngineManager(
    private val prefs: SharedPreferences,
    private val updater: EngineUpdater,
    private val gate: EngineGate,
    private val queueBusy: StateFlow<Boolean>,
    private val unmetered: () -> Boolean,
    private val clock: Clock,
    private val bundledVersion: String,
    private val libraryVersion: () -> String?,
    private val reinstallBundled: () -> Unit,
    private val scope: CoroutineScope,
    private val downloadsAllowed: () -> Boolean,
    private val onInstalled: () -> Unit = {},
) {
    private val ops = Mutex()
    private val autoLock = Any()
    private var autoJob: Job? = null          // guarded by autoLock
    private var lastAutoMs: Long? = null      // guarded by autoLock
    private val updating = MutableStateFlow(false)
    private val current = MutableStateFlow(read())

    /** Every change, for the Flutter event stream. */
    val states: StateFlow<EngineState> get() = current.asStateFlow()

    fun state(): EngineState = current.value

    /** Settings → Download engine → auto-check (default on). */
    var autoCheck: Boolean
        get() = prefs.getBoolean(AUTO_CHECK, true)
        set(value) { prefs.edit().putBoolean(AUTO_CHECK, value).apply() }

    /**
     * Asks GitHub for the latest release. force = false (app open): only with auto-check on, 7 days
     * after the last check and on an unmetered network; otherwise returns the stored state.
     */
    suspend fun check(force: Boolean): EngineState = ops.withLock {
        if (!force && !isDue(clock.nowMs(), lastCheckedAtMs(), autoCheck, unmetered())) return state()
        val latest = try {
            updater.latestVersion()
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            throw StrawError(ErrorCode.E99, "Could not check for an engine update", t.stackTraceToString())
        }
        val newer = latest.takeIf { EngineUpdater.compareVersions(it, installedVersion()) > 0 }
        prefs.edit()
            .putLong(LAST_CHECKED, clock.nowMs())
            .apply { if (newer != null) putString(LATEST, newer) else remove(LATEST) }
            .apply()
        publish()
    }

    /**
     * Installs the latest release once the queue is idle; the current engine stays on failure
     * (SRS-ENG-04, 05). Returns the state unchanged when already up to date.
     */
    suspend fun update(): EngineState = ops.withLock {
        updating.value = true
        publish()
        try {
            installLatest()
        } finally {
            updating.value = false
            publish()
        }
        state()
    }

    private suspend fun installLatest() {
        val release = try {
            updater.latestRelease()
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            throw StrawError(ErrorCode.E99, "Could not reach GitHub for the engine update", t.stackTraceToString())
        }
        if (EngineUpdater.compareVersions(release.tag, installedVersion()) <= 0) {
            prefs.edit().putLong(LAST_CHECKED, clock.nowMs()).remove(LATEST).apply()
            return
        }
        queueBusy.first { !it }
        try {
            gate.exclusive { updater.install(release) }
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            throw StrawError(ErrorCode.E99, "The engine update failed; the current engine stays", t.stackTraceToString())
        }
        prefs.edit()
            .putString(VERSION, release.tag)
            .putLong(LAST_CHECKED, clock.nowMs())
            .remove(LATEST)
            .apply()
        onInstalled()
    }

    /**
     * Replaces the bundled engine before its first use: sites block old engines, so a new install
     * could not download at all (SRS-ENG-07). Does nothing with auto-check off, while the network
     * or the Wi-Fi only setting forbids downloads, while a task runs, or once a newer engine is
     * installed. Callers share one attempt and wait at most [waitMs] for it. Never fails: the
     * bundled engine is used when the update does not work.
     */
    suspend fun updateBundled(waitMs: Long = AUTO_WAIT_MS) {
        val job = synchronized(autoLock) {
            autoJob?.takeIf { it.isActive } ?: run {
                if (!bundledUpdateDue()) return
                lastAutoMs = clock.nowMs()
                scope.launch {
                    try {
                        update()
                    } catch (e: StrawError) {
                        Log.w(TAG, "automatic engine update failed: ${e.message}")
                    }
                }.also { autoJob = it }
            }
        }
        withTimeoutOrNull(waitMs) { job.join() }
    }

    private fun bundledUpdateDue(): Boolean {
        if (!autoCheck || queueBusy.value || !downloadsAllowed()) return false
        if (EngineUpdater.compareVersions(installedVersion(), bundledVersion) > 0) return false
        val now = clock.nowMs()
        if (lastAutoMs?.let { now - it < AUTO_RETRY_MS } == true) return false
        // A recent check that found nothing newer: the bundled engine is the latest.
        return prefs.getString(LATEST, null) != null ||
            lastCheckedAtMs()?.let { now - it >= CHECK_INTERVAL_MS } != false
    }

    /**
     * Start-up, after youtubedl-android's init. youtubedl-android unpacks its bundled yt-dlp only
     * when no engine file exists, so after an app update a newer bundled engine would never replace
     * an older downloaded one: then the file is deleted and unpacked again.
     */
    fun syncBundled() {
        val installed = installedVersion()
        if (EngineUpdater.compareVersions(bundledVersion, installed) > 0) {
            reinstallBundled()
            prefs.edit().putString(VERSION, bundledVersion).apply()
        } else if (prefs.getString(VERSION, null) == null) {
            prefs.edit().putString(VERSION, installed).apply()
        }
        val latest = prefs.getString(LATEST, null)
        if (latest != null && EngineUpdater.compareVersions(latest, installedVersion()) <= 0) {
            prefs.edit().remove(LATEST).apply()
        }
        publish()
    }

    /** Straw's record, else youtubedl-android's updater's, else the bundled engine. */
    fun installedVersion(): String =
        prefs.getString(VERSION, null) ?: libraryVersion()?.takeIf { it.isNotBlank() } ?: bundledVersion

    private fun lastCheckedAtMs(): Long? = prefs.getLong(LAST_CHECKED, -1L).takeIf { it >= 0 }

    private fun read() = EngineState(
        version = installedVersion(),
        latestKnown = prefs.getString(LATEST, null),
        lastCheckedAtMs = lastCheckedAtMs(),
        updating = updating.value,
    )

    private fun publish(): EngineState = read().also { current.value = it }

    companion object {
        const val CHECK_INTERVAL_MS = 7L * 24 * 60 * 60 * 1000
        const val AUTO_WAIT_MS = 60_000L
        const val AUTO_RETRY_MS = 60_000L
        private const val TAG = "Straw"
        private const val VERSION = "engine.version"
        private const val LATEST = "engine.latestKnown"
        private const val LAST_CHECKED = "engine.lastCheckedAtMs"
        private const val AUTO_CHECK = "engine.autoCheck"

        /** SRS-ENG-02: auto-check on, 7 days since the last check (or never checked), unmetered. */
        fun isDue(nowMs: Long, lastCheckedAtMs: Long?, autoCheck: Boolean, unmetered: Boolean): Boolean =
            autoCheck && unmetered && (lastCheckedAtMs == null || nowMs - lastCheckedAtMs >= CHECK_INTERVAL_MS)
    }
}
