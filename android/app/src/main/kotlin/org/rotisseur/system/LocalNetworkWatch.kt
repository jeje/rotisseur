// When the phone joins a network a gateway may be on, from Android's connectivity service
// (`cook-monitoring` › Reconnection to a gateway): a lost stream is asked for again at once then,
// instead of waiting for its next try.
package org.rotisseur.system

import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import org.rotisseur.monitoring.NetworkWatch

/**
 * The Wi-Fi and Ethernet networks that [connectivity] tells of, whether they reach the internet or
 * not: a gateway is on the local network, and the mobile network never leads to it.
 */
class LocalNetworkWatch(private val connectivity: ConnectivityManager) : NetworkWatch {
    override fun watch(onBack: () -> Unit): AutoCloseable {
        // Android tells at once of the networks already there, which the phone does not join. Behind a VPN
        // the active network is the VPN's: at worst, a stream being opened starts over once.
        val present = connectivity.activeNetwork
        val callback = object : ConnectivityManager.NetworkCallback() {
            private var left = false

            override fun onAvailable(network: Network) {
                if (left || network != present) onBack()
            }

            override fun onLost(network: Network) {
                if (network == present) left = true
            }
        }
        connectivity.registerNetworkCallback(LOCAL_NETWORKS, callback)
        return AutoCloseable { connectivity.unregisterNetworkCallback(callback) }
    }

    private companion object {
        val LOCAL_NETWORKS: NetworkRequest = NetworkRequest.Builder()
            .removeCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
            .addTransportType(NetworkCapabilities.TRANSPORT_WIFI)
            .addTransportType(NetworkCapabilities.TRANSPORT_ETHERNET)
            .build()
    }
}
