// A probe's link through its gateway's event stream (`cook-monitoring` › Monitoring through a
// gateway): the second of the service's links, beside the Bluetooth one of GattProbeLink.kt. What
// the stream says and when it is asked for again are `:monitoring`'s, tested there without Android;
// this file gives them the phone's clock, network and storage.
package org.rotisseur.system

import android.content.Context
import android.net.ConnectivityManager
import android.net.nsd.NsdManager
import android.os.SystemClock
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import org.rotisseur.cook.MonitoredProbe
import org.rotisseur.cook.ProbeLink
import org.rotisseur.monitoring.AlertChange
import org.rotisseur.monitoring.CookMonitor
import org.rotisseur.monitoring.Ending
import org.rotisseur.monitoring.FollowedGatewayProbe
import org.rotisseur.monitoring.GatewayStreams
import org.rotisseur.monitoring.MonitorState
import org.rotisseur.pairing.GatewayClient

/** The link of [probe], saved through a gateway, over the stream that [streams] shares. */
class StreamProbeLink(
    private val streams: GatewayStreams,
    override val probe: MonitoredProbe,
    acknowledged: Boolean = false,
    startCoreCelsius: Float? = null,
) : ProbeLink {
    private val monitoring = CookMonitor(probe.driverKey, acknowledged, startCoreCelsius, throughGateway = true)
    private var followed: FollowedGatewayProbe? = null

    override fun start() {
        followed = streams.follow(probe.address, monitoring)
    }

    override fun tick(atMillis: Long) {
        // The stream first: a gateway silent for too long is closed before the monitor is read.
        followed?.tick(atMillis)
        monitoring.tick(atMillis)
    }

    override fun state(atMillis: Long): MonitorState = monitoring.state(atMillis)

    override fun takeAlerts(): List<AlertChange> = monitoring.takeAlerts()

    override fun acknowledge() = monitoring.acknowledge()

    override fun retry() = wake()

    /** A gateway's stream goes on without Bluetooth. */
    override fun bluetoothOn() = Unit

    override fun wake() {
        followed?.enterAgain()
    }

    override fun stop(ending: Ending) {
        monitoring.stop(ending)
        leave()
    }

    override fun close() {
        leave()
        monitoring.close()
    }

    private fun leave() {
        followed?.close()
        followed = null
    }

    companion object {
        private var shared: GatewayStreams? = null

        /** The streams of this process: the probes of one gateway share its stream. Main thread only. */
        fun streams(context: Context): GatewayStreams = shared ?: with(context.applicationContext) {
            GatewayStreams(
                store = gatewayProbeStore(),
                opener = GatewayClient(),
                browser = NsdGatewayBrowser(checkNotNull(getSystemService(NsdManager::class.java))),
                network = LocalNetworkWatch(getSystemService(ConnectivityManager::class.java)),
                scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate),
                nowMillis = SystemClock::elapsedRealtime,
                wallMillis = System::currentTimeMillis,
            )
        }.also { shared = it }
    }
}
