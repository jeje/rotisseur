// The gateways followed, without Android: which stream each monitored probe reads, from what the app
// saved (`cook-monitoring` › Monitoring through a gateway, Reconnection to a gateway). The app's
// foreground service holds one of these for the whole process.
package org.rotisseur.monitoring

import java.io.IOException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import org.rotisseur.pairing.GatewayBrowser
import org.rotisseur.pairing.GatewayCredentials
import org.rotisseur.pairing.GatewayProbeStore
import org.rotisseur.pairing.SavedGatewayProbe
import org.rotisseur.pairing.StreamOpener

/** Tells when the phone joins a network a gateway may be on, behind an interface. */
fun interface NetworkWatch {
    /**
     * Calls [onBack], from any thread, each time the phone joins such a network, until what it
     * returns is closed. The network the phone is on already is not one it joins.
     */
    fun watch(onBack: () -> Unit): AutoCloseable
}

/**
 * The gateways of the probes monitored: one [GatewayStream] per gateway, which all its probes share,
 * opened with what [store] holds and closed with the last of them. The [network] is watched only
 * while a gateway is followed.
 *
 * @param scope Where the saved probes are read and written; the methods here never wait for them.
 * @param nowMillis The monotonic clock of the monitors.
 * @param wallMillis The wall clock, for when a probe was last followed.
 */
class GatewayStreams(
    private val store: GatewayProbeStore,
    private val opener: StreamOpener,
    private val browser: GatewayBrowser,
    private val network: NetworkWatch,
    private val scope: CoroutineScope,
    private val nowMillis: () -> Long,
    private val wallMillis: () -> Long,
) {
    private val gateways = mutableMapOf<String, Gateway>()
    private var networkWatch: AutoCloseable? = null

    /**
     * Follows for [monitor] the probe saved under [key], until what it returns is closed. A probe no
     * longer saved ends the monitoring.
     */
    fun follow(key: String, monitor: CookMonitor): FollowedGatewayProbe = Followed(key, monitor).also(::read)

    /** Joins the gateway of [followed] once its saved probe is read, tried again on the next tick. */
    private fun read(followed: Followed) {
        if (followed.closed || followed.reading) return
        followed.reading = true
        onStore {
            try {
                when (val probe = saved(followed.key)) {
                    null -> followed.monitor.stop()
                    else -> join(followed, probe, store.credentials(probe))
                }
            } finally {
                followed.reading = false
            }
        }
    }

    /** Runs [act] on the saved probes. A cook goes on when a full phone cannot read or write them. */
    private fun onStore(act: suspend () -> Unit) {
        scope.launch {
            try {
                act()
            } catch (_: IOException) {
                // What follows the probe tries again: the next tick, the next minute or the person.
            }
        }
    }

    private suspend fun saved(key: String): SavedGatewayProbe? = store.probes.first().firstOrNull { it.key == key }

    @Synchronized
    private fun join(followed: Followed, probe: SavedGatewayProbe, credentials: GatewayCredentials?) {
        if (followed.closed) return
        val gateway = gateways.getOrPut(probe.gateway) { Gateway(stream(probe, credentials)) }
        // Another probe may have opened this gateway before the person entered its password.
        gateway.stream.enter(credentials)
        gateway.probes++
        followed.joined = Joined(probe.gateway, gateway, gateway.stream.follow(probe.device, followed.monitor))
        if (networkWatch == null) networkWatch = network.watch(::networkBack)
    }

    private fun stream(probe: SavedGatewayProbe, credentials: GatewayCredentials?) = GatewayStream(
        address = probe.address,
        announcedName = probe.announcedName,
        credentials = credentials,
        opener = opener,
        browser = browser,
        nowMillis = nowMillis,
        onMoved = { address -> probe.announcedName?.let { onStore { store.moved(it, address) } } },
    )

    private fun networkBack() {
        val followed = synchronized(this) { gateways.values.map { it.stream } }
        followed.forEach { it.networkBack() }
    }

    @Synchronized
    private fun leave(followed: Followed) {
        if (followed.closed) return
        followed.closed = true
        val (key, gateway, following) = followed.joined ?: return
        following.close()
        if (--gateway.probes == 0) gateways -= key
        if (gateways.isEmpty()) {
            networkWatch?.close()
            networkWatch = null
        }
    }

    private class Gateway(val stream: GatewayStream, var probes: Int = 0)

    private data class Joined(val key: String, val gateway: Gateway, val following: AutoCloseable)

    private inner class Followed(val key: String, val monitor: CookMonitor) : FollowedGatewayProbe {
        /** The gateway's stream, once the saved probe is read. */
        @Volatile
        var joined: Joined? = null

        @Volatile
        var closed = false

        /** Whether the saved probe is being read. */
        @Volatile
        var reading = false
        private var recordedAtMillis: Long? = null

        override fun tick(atMillis: Long) {
            val stream = joined?.gateway?.stream ?: return read(this)
            stream.tick(atMillis)
            val recorded = recordedAtMillis
            if (recorded != null && atMillis - recorded < RECORDED_EVERY_MILLIS) return
            val state = monitor.state(atMillis)
            if (state.stream != StreamState.OPEN || state.link != LinkView.Heard) return
            recordedAtMillis = atMillis
            onStore { store.followed(key, wallMillis()) }
        }

        override fun enterAgain() {
            val stream = joined?.gateway?.stream ?: return
            onStore { saved(key)?.let { stream.enter(store.credentials(it)) } }
        }

        override fun close() = leave(this)
    }

    private companion object {
        /** How often a probe heard is recorded as such, for its row in the list. */
        const val RECORDED_EVERY_MILLIS = 60_000L
    }
}

/** A probe followed through its gateway. Closing it leaves the gateway's stream to its other probes. */
interface FollowedGatewayProbe : AutoCloseable {
    /** The time on the app's timer, every second. */
    fun tick(atMillis: Long)

    /**
     * The person opened the probe again, maybe after entering its gateway's password: a stream the
     * gateway refused is asked for again with the password saved now. Any other stays as it is.
     */
    fun enterAgain()
}
