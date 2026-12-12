package com.example.data.api

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.os.Build
import com.example.data.model.NetworkStatusState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

object NetworkMonitor {
    private val _status = MutableStateFlow(NetworkStatusState())
    val status: StateFlow<NetworkStatusState> = _status.asStateFlow()

    @Volatile
    private var initialized = false
    @Volatile
    private var appContext: Context? = null

    fun setStatusForTest(state: NetworkStatusState) {
        _status.value = state
    }

    fun init(context: Context) {
        appContext = context.applicationContext
        if (initialized) return
        initialized = true
        runCatching {
            val cm = context.applicationContext.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
                ?: return
            refresh(cm)
            cm.registerDefaultNetworkCallback(object : ConnectivityManager.NetworkCallback() {
                override fun onAvailable(network: Network) = refresh(cm)
                override fun onLost(network: Network) = refresh(cm)
                override fun onCapabilitiesChanged(network: Network, caps: NetworkCapabilities) = refresh(cm)
            })
        }
    }

    /**
     * Re-checks live connectivity on user actions / recovery.
     * Note: NetworkMonitor is strictly advisory; requests still attempt real sockets
     * because VPNs, Private DNS, or Android emulators can falsely report offline/unvalidated caps.
     */
    fun reprobe(context: Context? = appContext) {
        val ctx = context ?: return
        runCatching {
            val cm = ctx.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return
            refresh(cm)
        }
    }

    fun markLikelyOnlineFromSocketSuccess() {
        val cur = _status.value
        if (!cur.isOnline) {
            _status.value = cur.copy(isOnline = true)
        }
    }

    private fun refresh(cm: ConnectivityManager) {
        runCatching {
            val active = cm.activeNetwork
            val caps = if (active != null) cm.getNetworkCapabilities(active) else null
            // Unknown/null caps stays optimistic for Data Saver & online hints so we never silently suppress loads
            val online = if (caps != null) {
                caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
            } else {
                false
            }
            val wifi = if (caps != null) {
                caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) ||
                    caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)
            } else {
                true
            }
            val metered = if (caps != null) cm.isActiveNetworkMetered else false
            val sysSaver = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                cm.restrictBackgroundStatus == ConnectivityManager.RESTRICT_BACKGROUND_STATUS_ENABLED
            } else false
            _status.value = NetworkStatusState(
                isOnline = online,
                isWifi = wifi,
                isMetered = metered,
                isSystemDataSaver = sysSaver
            )
        }
    }
}
