// One gateway followed, without Android: a single event stream, whatever the number of its probes
// monitored, asked for again each time it closes (`cook-monitoring` › Monitoring through a gateway,
// Reconnection to a gateway). It knows nothing of a cook: each probe's monitor reads the stream.
package org.rotisseur.monitoring

import org.rotisseur.pairing.GatewayAddress
import org.rotisseur.pairing.GatewayBrowser
import org.rotisseur.pairing.GatewayCredentials
import org.rotisseur.pairing.StreamEnd
import org.rotisseur.pairing.StreamListener
import org.rotisseur.pairing.StreamOpener

/**
 * The event stream of the gateway at [address], shared by every probe followed on it. It opens with
 * the first probe followed and closes with the last. Once closed by the gateway or the network, it
 * is asked for again after 1, 2, 5 and 10 s, then every 30 s, each counted from the last failure,
 * and at once when the phone joins a network again; not at all once the gateway has refused the
 * password, until the person enters it again.
 *
 * Its methods may be called from any thread, and so are the monitors.
 *
 * @param announcedName The gateway's name on the local network, by which it is looked for again when
 *   its address no longer answers; null for an address the person typed.
 * @param credentials What the gateway asks for, or null when it asks for nothing.
 * @param onMoved Called when the gateway is found again at another address, where it is now followed;
 *   with the stream's lock held, it must return at once.
 */
class GatewayStream(
    address: GatewayAddress,
    private val announcedName: String?,
    credentials: GatewayCredentials?,
    private val opener: StreamOpener,
    private val browser: GatewayBrowser,
    private val nowMillis: () -> Long,
    private val onMoved: (GatewayAddress) -> Unit = {},
) {
    private val followers = mutableListOf<Follower>()
    private var credentials = credentials
    private var opening: Opening? = null
    private var search: Search? = null
    private var state = StreamState.CLOSED
    private var failures = 0

    /** When the stream is asked for again; null while it opens, is open, or waits for the person. */
    private var nextAtMillis: Long? = null

    /** Where the gateway is followed: what the app saved, or where it was found again since. */
    var address: GatewayAddress = address
        @Synchronized get
        private set

    /**
     * Hands the stream's events to [monitor] from now on, as those of the probe of [device], null for
     * the gateway's own. Closing what it returns leaves the probe, and the gateway with its last one.
     *
     * A gateway lists its values once, when a stream opens. A probe followed on a stream already open
     * has missed them, so that the stream opens again; the other probes carry on where they were.
     */
    @Synchronized
    fun follow(device: String?, monitor: CookMonitor): AutoCloseable {
        val follower = Follower(device, monitor)
        followers += follower
        when {
            state == StreamState.PASSWORD_REFUSED -> monitor.streamClosed(state, nowMillis())
            // A stream asked for and not open yet will list its values to this probe too.
            opening?.answered != false -> open()
        }
        return AutoCloseable { leave(follower) }
    }

    /** The time on the app's timer, every second: the stream is asked for again once it is time to. */
    @Synchronized
    fun tick(atMillis: Long) {
        if (nextAtMillis?.let { atMillis >= it } == true) open()
    }

    /** The phone joined a network: a stream that is not open is asked for at once. */
    @Synchronized
    fun networkBack() {
        if (followers.isEmpty() || state == StreamState.PASSWORD_REFUSED || opening?.answered == true) return
        failures = 0
        open()
    }

    /** The person entered the password again: the stream is asked for at once with [credentials]. */
    @Synchronized
    fun enter(credentials: GatewayCredentials?) {
        if (credentials == this.credentials && state != StreamState.PASSWORD_REFUSED) return
        this.credentials = credentials
        failures = 0
        if (state == StreamState.PASSWORD_REFUSED) {
            // No screen says that the password is refused while the gateway reads the new one.
            state = StreamState.CLOSED
            val now = nowMillis()
            followers.forEach { it.monitor.streamClosed(state, now) }
        }
        if (followers.isNotEmpty() && state != StreamState.OPEN) open()
    }

    private fun open() {
        opening?.close()
        nextAtMillis = null
        val next = Opening()
        opening = next
        next.start(opener.open(address, credentials, next))
    }

    private fun streamOpened() {
        state = StreamState.OPEN
        failures = 0
        stopSearching()
        val now = nowMillis()
        followers.forEach { it.monitor.streamOpened(it.device, now) }
    }

    private fun closed(end: StreamEnd) {
        opening = null
        val now = nowMillis()
        when (end) {
            StreamEnd.PASSWORD_NEEDED, StreamEnd.PASSWORD_REFUSED, StreamEnd.BASIC_AUTHENTICATION -> {
                state = StreamState.PASSWORD_REFUSED
                stopSearching()
            }
            StreamEnd.CLOSED, StreamEnd.UNREACHABLE, StreamEnd.UNRESOLVED,
            StreamEnd.OUTSIDE_LOCAL_NETWORK, StreamEnd.NO_EVENT_STREAM,
            -> {
                state = StreamState.CLOSED
                nextAtMillis = now + RETRY_DELAYS_MILLIS[failures.coerceAtMost(RETRY_DELAYS_MILLIS.lastIndex)]
                failures++
            }
        }
        followers.forEach { it.monitor.streamClosed(state, now) }
        // Last: the browser may answer at once, which opens the stream again.
        if (nextAtMillis != null && end != StreamEnd.CLOSED) searchAgain()
    }

    /**
     * Looks for the gateway under its name: its address no longer answers, or answers as another
     * device. An older Android tells an address once, which may be the former one: the search starts
     * afresh at a later failure, once it had [SEARCH_MILLIS] to hear the gateway.
     */
    private fun searchAgain() {
        val now = nowMillis()
        if (announcedName == null || search?.let { now - it.sinceMillis < SEARCH_MILLIS } == true) return
        stopSearching()
        // Known before the browser answers, which it may do at once.
        val started = Search(now)
        search = started
        started.watch = browser.locate(announcedName) { found -> located(started, found) }
        if (search !== started) started.close()
    }

    @Synchronized
    private fun located(by: Search, found: GatewayAddress) {
        if (search !== by || found == address) return
        address = found
        onMoved(found)
        failures = 0
        if (nextAtMillis != null) open()
    }

    private fun stopSearching() {
        search?.close()
        search = null
    }

    @Synchronized
    private fun leave(follower: Follower) {
        if (!followers.remove(follower) || followers.isNotEmpty()) return
        opening?.close()
        opening = null
        nextAtMillis = null
        failures = 0
        state = StreamState.CLOSED
        stopSearching()
    }

    private class Follower(val device: String?, val monitor: CookMonitor)

    private class Search(val sinceMillis: Long) : AutoCloseable {
        var watch: AutoCloseable? = null

        override fun close() {
            watch?.close()
        }
    }

    /** One stream asked for: what it says counts while it is the last one asked for. */
    private inner class Opening : StreamListener, AutoCloseable {
        private var stream: AutoCloseable? = null

        /** Whether the gateway answered: its listing has started. */
        var answered = false
            private set

        fun start(stream: AutoCloseable) {
            this.stream = stream
        }

        override fun opened() = current {
            answered = true
            streamOpened()
        }

        override fun event(name: String, data: String) = current {
            val now = nowMillis()
            followers.forEach { it.monitor.streamEvent(name, data, now) }
        }

        override fun ended(end: StreamEnd) = current { closed(end) }

        override fun close() {
            stream?.close()
        }

        private fun current(act: () -> Unit) = synchronized(this@GatewayStream) {
            if (opening === this) act()
        }
    }

    private companion object {
        /** How long after a failure the stream is asked for again, the last one from then on. */
        val RETRY_DELAYS_MILLIS = listOf(1_000L, 2_000L, 5_000L, 10_000L, 30_000L)

        /** How long a search by name has to find the gateway before a new one replaces it. */
        const val SEARCH_MILLIS = 10_000L
    }
}
