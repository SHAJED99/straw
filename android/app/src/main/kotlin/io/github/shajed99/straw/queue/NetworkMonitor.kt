package io.github.shajed99.straw.queue

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Tracks the default network (SRS-DL-06, DL-08). "Connected" means the network offers internet;
 * it does not wait for Android's validation check, which fails on some networks that work.
 */
class NetworkMonitor(context: Context) {
    data class State(val connected: Boolean, val unmetered: Boolean) {
        fun allows(wifiOnly: Boolean): Boolean = connected && (!wifiOnly || unmetered)

        companion object {
            val NONE = State(connected = false, unmetered = false)

            fun of(caps: NetworkCapabilities?): State = if (caps == null) NONE else State(
                connected = caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET),
                unmetered = caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED),
            )
        }
    }

    private val cm = context.getSystemService(ConnectivityManager::class.java)
    private val flow = MutableStateFlow(State.of(cm.getNetworkCapabilities(cm.activeNetwork)))
    val state: StateFlow<State> = flow.asStateFlow()

    init {
        cm.registerDefaultNetworkCallback(object : ConnectivityManager.NetworkCallback() {
            override fun onCapabilitiesChanged(network: Network, caps: NetworkCapabilities) {
                flow.value = State.of(caps)
            }

            override fun onLost(network: Network) {
                flow.value = State.NONE
            }
        })
    }

    fun allows(wifiOnly: Boolean): Boolean = state.value.allows(wifiOnly)
}
