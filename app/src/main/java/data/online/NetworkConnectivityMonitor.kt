package data.online

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Monitors active network connectivity and metered/cellular status cleanly via ConnectivityManager.
 */
class NetworkConnectivityMonitor(context: Context) {

    private val connectivityManager =
        context.applicationContext.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager

    private val _isOnline = MutableStateFlow(computeIsOnline())
    val isOnline: StateFlow<Boolean> = _isOnline.asStateFlow()

    private val _isMeteredConnection = MutableStateFlow(computeIsMetered())
    val isMeteredConnection: StateFlow<Boolean> = _isMeteredConnection.asStateFlow()

    private val callback = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) {
            refreshState()
        }

        override fun onLost(network: Network) {
            refreshState()
        }

        override fun onCapabilitiesChanged(network: Network, capabilities: NetworkCapabilities) {
            refreshState()
        }
    }

    init {
        try {
            val request = NetworkRequest.Builder()
                .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                .build()
            connectivityManager?.registerNetworkCallback(request, callback)
        } catch (_: Throwable) {
            // Safe fallback on restricted test environments
        }
    }

    enum class NetworkQualityTier {
        OFFLINE,
        CONSTRAINED,
        STANDARD,
        FAST
    }

    fun refreshState() {
        _isOnline.value = computeIsOnline()
        _isMeteredConnection.value = computeIsMetered()
    }

    fun isCurrentlyOnline(): Boolean = computeIsOnline()
    fun isCurrentlyMetered(): Boolean = computeIsMetered()

    fun getEstimatedDownstreamKbps(): Int {
        val cm = connectivityManager ?: return 0
        return runCatching {
            val active = cm.activeNetwork ?: return@runCatching 0
            val caps = cm.getNetworkCapabilities(active) ?: return@runCatching 0
            caps.linkDownstreamBandwidthKbps.coerceAtLeast(0)
        }.getOrDefault(0)
    }

    fun getCurrentQualityTier(): NetworkQualityTier {
        val cm = connectivityManager ?: return NetworkQualityTier.STANDARD
        return runCatching {
            val active = cm.activeNetwork ?: return@runCatching NetworkQualityTier.OFFLINE
            val caps = cm.getNetworkCapabilities(active) ?: return@runCatching NetworkQualityTier.OFFLINE
            if (!caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)) {
                return@runCatching NetworkQualityTier.OFFLINE
            }
            val downstreamKbps = runCatching { caps.linkDownstreamBandwidthKbps }.getOrDefault(0)
            val metered = runCatching { cm.isActiveNetworkMetered }.getOrDefault(false)
            val isWifiOrEthernet = caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) ||
                caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)

            when {
                downstreamKbps in 1..1500 -> NetworkQualityTier.CONSTRAINED
                metered -> NetworkQualityTier.CONSTRAINED
                isWifiOrEthernet && (downstreamKbps == 0 || downstreamKbps >= 5000) -> NetworkQualityTier.FAST
                else -> NetworkQualityTier.STANDARD
            }
        }.getOrDefault(NetworkQualityTier.STANDARD)
    }

    private fun computeIsOnline(): Boolean {
        val cm = connectivityManager ?: return true
        return runCatching {
            val active = cm.activeNetwork ?: return@runCatching false
            val caps = cm.getNetworkCapabilities(active) ?: return@runCatching false
            caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
        }.getOrDefault(true)
    }

    private fun computeIsMetered(): Boolean {
        val cm = connectivityManager ?: return false
        return runCatching { cm.isActiveNetworkMetered }.getOrDefault(false)
    }

    fun unregister() {
        try {
            connectivityManager?.unregisterNetworkCallback(callback)
        } catch (_: Throwable) {
        }
    }
}
