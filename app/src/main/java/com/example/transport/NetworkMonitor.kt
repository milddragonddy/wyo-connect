package com.example.transport

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.os.Build
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.distinctUntilChanged

data class NetworkStatus(
    val isOnline: Boolean = false,
    val transportLabel: String = "Offline • Mesh Ready",
    val isWifi: Boolean = false,
    val isCellular: Boolean = false,
    val isSatellite: Boolean = false
)

class NetworkMonitor(context: Context) {
    private val connectivityManager =
        context.applicationContext.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager

    fun observeNetworkStatus(): Flow<NetworkStatus> = callbackFlow {
        fun snapshotStatus(): NetworkStatus {
            val activeNetwork = connectivityManager.activeNetwork
            val caps = activeNetwork?.let { connectivityManager.getNetworkCapabilities(it) }
            val hasInternet = caps?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true &&
                caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)

            val isWifi = caps?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true
            val isCellular = caps?.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) == true
            val isEthernet = caps?.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) == true
            val isSatellite = if (Build.VERSION.SDK_INT >= 35 && caps != null) {
                try {
                    // NetworkCapabilities.TRANSPORT_SATELLITE = 10 on API 35+
                    caps.hasTransport(10)
                } catch (_: Exception) {
                    false
                }
            } else {
                false
            }

            val label = when {
                !hasInternet -> "Offline • Bluetooth & Wi-Fi Direct Active"
                isSatellite -> "Satellite Link Connected"
                isWifi -> "International / Wi-Fi Connected"
                isCellular -> "Cellular Network Connected"
                isEthernet -> "Wired / Fiber Network Connected"
                else -> "Internet Connected"
            }

            return NetworkStatus(
                isOnline = hasInternet,
                transportLabel = label,
                isWifi = isWifi,
                isCellular = isCellular,
                isSatellite = isSatellite
            )
        }

        trySend(snapshotStatus())

        val callback = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                trySend(snapshotStatus())
            }

            override fun onCapabilitiesChanged(network: Network, networkCapabilities: NetworkCapabilities) {
                trySend(snapshotStatus())
            }

            override fun onLost(network: Network) {
                trySend(snapshotStatus())
            }
        }

        val request = NetworkRequest.Builder()
            .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
            .build()

        try {
            connectivityManager.registerNetworkCallback(request, callback)
        } catch (_: Exception) {
            trySend(snapshotStatus())
        }

        awaitClose {
            try {
                connectivityManager.unregisterNetworkCallback(callback)
            } catch (_: Exception) {
            }
        }
    }.distinctUntilChanged()
}
