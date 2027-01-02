// `gateway-pairing › Gateways found on the local network`: the ESPHome devices that announce
// themselves by mDNS, heard through Android's network service discovery.
package org.rotisseur.system

import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.os.Build
import androidx.annotation.RequiresApi
import java.net.Inet4Address
import java.net.InetAddress
import org.rotisseur.pairing.GatewayAddress
import org.rotisseur.pairing.GatewayBrowser
import org.rotisseur.pairing.ServiceKind
import org.rotisseur.pairing.ServiceListener
import org.rotisseur.pairing.isOnLocalNetwork

/** How many times a name is resolved before Android 14, where a resolution can fail on a busy network. */
private const val RESOLVE_TRIES = 3

/** The gateways that [nsd] hears. Android calls back on a thread of its own. */
class NsdGatewayBrowser(private val nsd: NsdManager) : GatewayBrowser {
    private val resolutions = Resolutions(nsd)

    override fun browse(listener: ServiceListener): AutoCloseable {
        val discoveries = ServiceKind.entries.map { kind ->
            Discovery(kind, listener).also { nsd.discoverServices(kind.type, NsdManager.PROTOCOL_DNS_SD, it) }
        }
        return AutoCloseable {
            discoveries.forEach { discovery -> ignoringUnregistered { nsd.stopServiceDiscovery(discovery) } }
        }
    }

    override fun locate(name: String, located: (GatewayAddress) -> Unit): AutoCloseable =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            val located = LocatedCallback(located)
            nsd.registerServiceInfoCallback(webServer(name), Runnable::run, located)
            AutoCloseable { ignoringUnregistered { nsd.unregisterServiceInfoCallback(located) } }
        } else {
            resolutions.add(name, located)
        }
}

private fun webServer(name: String) = NsdServiceInfo().apply {
    serviceName = name
    serviceType = ServiceKind.WEB_SERVER.type
}

/** Android throws when what is stopped never started, or stopped by itself. */
private inline fun ignoringUnregistered(stop: () -> Unit) {
    try {
        stop()
    } catch (_: IllegalArgumentException) {
        // Nothing left to stop.
    }
}

/** The browse of one [kind] of service. A browse that fails to start finds nothing, as on an empty network. */
private class Discovery(private val kind: ServiceKind, private val listener: ServiceListener) :
    NsdManager.DiscoveryListener {
    override fun onServiceFound(info: NsdServiceInfo) = listener.found(kind, info.serviceName)

    override fun onServiceLost(info: NsdServiceInfo) = listener.lost(kind, info.serviceName)

    override fun onDiscoveryStarted(serviceType: String) = Unit

    override fun onDiscoveryStopped(serviceType: String) = Unit

    override fun onStartDiscoveryFailed(serviceType: String, errorCode: Int) = Unit

    override fun onStopDiscoveryFailed(serviceType: String, errorCode: Int) = Unit
}

/** From Android 14 on, a service is followed: its address is told again when it changes. */
@RequiresApi(Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
private class LocatedCallback(private val located: (GatewayAddress) -> Unit) : NsdManager.ServiceInfoCallback {
    override fun onServiceUpdated(info: NsdServiceInfo) {
        gatewayAddress(info.hostAddresses, info.port)?.let(located)
    }

    override fun onServiceLost() = Unit

    override fun onServiceInfoCallbackRegistrationFailed(errorCode: Int) = Unit

    override fun onServiceInfoCallbackUnregistered() = Unit
}

/** Before Android 14, a service is resolved once, and Android refuses two resolutions at a time. */
private class Resolutions(private val nsd: NsdManager) {
    private val waiting = ArrayDeque<Resolution>()
    private var running: Resolution? = null

    fun add(name: String, located: (GatewayAddress) -> Unit): AutoCloseable {
        val resolution = Resolution(name, located)
        synchronized(this) { waiting += resolution }
        next()
        return resolution
    }

    private fun next() {
        val resolution = synchronized(this) {
            if (running != null) return
            waiting.removeAll { it.closed }
            waiting.removeFirstOrNull().also { running = it }
        } ?: return
        resolution.tries += 1
        @Suppress("DEPRECATION") // Its successor comes with Android 14.
        nsd.resolveService(webServer(resolution.name), Resolved(resolution))
    }

    private fun done(resolution: Resolution, again: Boolean) {
        synchronized(this) {
            running = null
            if (again) waiting += resolution
        }
        next()
    }

    private class Resolution(val name: String, val located: (GatewayAddress) -> Unit) : AutoCloseable {
        /** Only the resolution that is running counts its tries. */
        @Volatile var tries = 0

        @Volatile var closed = false
            private set

        override fun close() {
            closed = true
        }
    }

    private inner class Resolved(private val resolution: Resolution) : NsdManager.ResolveListener {
        override fun onServiceResolved(info: NsdServiceInfo) {
            @Suppress("DEPRECATION") // Its successor comes with Android 14.
            val address = gatewayAddress(listOfNotNull(info.host), info.port)
            if (address != null && !resolution.closed) resolution.located(address)
            done(resolution, again = false)
        }

        override fun onResolveFailed(info: NsdServiceInfo, errorCode: Int) =
            done(resolution, again = resolution.tries < RESOLVE_TRIES)
    }
}

/**
 * The address to reach a web server by, out of those it announces: IPv4 first, which every ESPHome
 * device has by default. A link-local IPv6 address is left out: it means nothing without the
 * network interface it was heard on, which no URL can name.
 */
private fun gatewayAddress(announced: List<InetAddress>, port: Int): GatewayAddress? {
    val local = announced.filter { it.isOnLocalNetwork() && (it is Inet4Address || !it.isLinkLocalAddress) }
    val chosen = local.firstOrNull { it is Inet4Address } ?: local.firstOrNull()
    return chosen?.hostAddress?.let { GatewayAddress(it.substringBefore('%'), port) }
}
