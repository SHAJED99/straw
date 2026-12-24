package io.github.shajed99.straw.data

import android.content.SharedPreferences
import io.github.shajed99.straw.bridge.DownloadConfig
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * The queue settings Dart sends through StrawHostApi.configure (SDD 7.4), kept in
 * SharedPreferences `straw_native` so the worker has them with no Flutter engine alive.
 */
class ConfigStore(private val prefs: SharedPreferences) {

    private val state = MutableStateFlow(read())

    val changes: StateFlow<DownloadConfig> get() = state

    /** Default: 2 parallel downloads, any network, default folders. */
    var config: DownloadConfig
        get() = state.value
        set(value) {
            val clean = value.copy(parallelDownloads = value.parallelDownloads.coerceIn(1L, 5L))
            prefs.edit()
                .putLong(PARALLEL, clean.parallelDownloads)
                .putBoolean(WIFI_ONLY, clean.wifiOnly)
                .putString(VIDEO_TREE, clean.videoTreeUri)
                .putString(AUDIO_TREE, clean.audioTreeUri)
                .apply()
            state.value = clean
        }

    private fun read() = DownloadConfig(
        parallelDownloads = prefs.getLong(PARALLEL, 2L).coerceIn(1L, 5L),
        wifiOnly = prefs.getBoolean(WIFI_ONLY, false),
        videoTreeUri = prefs.getString(VIDEO_TREE, null),
        audioTreeUri = prefs.getString(AUDIO_TREE, null),
    )

    companion object {
        const val PREFS = "straw_native"
        private const val PARALLEL = "parallel"
        private const val WIFI_ONLY = "wifiOnly"
        private const val VIDEO_TREE = "videoTreeUri"
        private const val AUDIO_TREE = "audioTreeUri"
    }
}
