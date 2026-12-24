package com.zeren.aera.data

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities

/**
 * Lightweight ConnectivityManager callback wrapper used to pause DshMux reconnect
 * backoff loops while the device has no validated network connection.
 */
class NetworkMonitor(
    context: Context,
    private val onOnlineChanged: (Boolean) -> Unit,
) {
    private val manager = context.applicationContext.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
    private var registered = false

    private val callback = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) {
            onOnlineChanged(true)
        }

        override fun onLost(network: Network) {
            onOnlineChanged(isCurrentlyOnline())
        }

        override fun onCapabilitiesChanged(network: Network, capabilities: NetworkCapabilities) {
            val online = capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
            onOnlineChanged(online)
        }
    }

    fun isCurrentlyOnline(): Boolean {
        val cm = manager ?: return true
        val active = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(active) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }

    fun start() {
        val cm = manager ?: return
        if (registered) return
        runCatching {
            cm.registerDefaultNetworkCallback(callback)
            registered = true
            onOnlineChanged(isCurrentlyOnline())
        }
    }

    fun stop() {
        val cm = manager ?: return
        if (!registered) return
        runCatching { cm.unregisterNetworkCallback(callback) }
        registered = false
    }
}
