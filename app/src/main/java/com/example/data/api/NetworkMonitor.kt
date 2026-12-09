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

    fun setStatusForTest(state: NetworkStatusState) {
        _status.value = state
    }

    fun init(context: Context) {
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

    private fun refresh(cm: ConnectivityManager) {
        runCatching {
            val active = cm.activeNetwork
            val caps = if (active != null) cm.getNetworkCapabilities(active) else null
            val online = caps != null && caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
            val wifi = caps?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true ||
                caps?.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) == true
            val metered = cm.isActiveNetworkMetered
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
