// The probes monitored in this process (`cook-monitoring`): what the service holds, one link per
// probe, and what the screens read, each probe's state on the timer and the D7 message once a
// probe went back in its charger.
package org.rotisseur.cook

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.rotisseur.monitoring.AlertChange
import org.rotisseur.monitoring.Ending
import org.rotisseur.monitoring.MonitorState
import org.rotisseur.pairing.SavedProbe
import org.rotisseur.pairing.isGatewayProbeKey
import org.rotisseur.pairing.sameAddress
import org.rotisseur.pairing.savedProbeLabels

/**
 * A saved probe to monitor: its [address], its [label] for people and its driver's key. The address
 * of a probe saved through a gateway is its key among the saved gateway probes.
 */
data class MonitoredProbe(val address: String, val label: String, val driverKey: String) {
    /** Whether the probe is followed through its gateway's event stream, without Bluetooth. */
    val throughGateway: Boolean
        get() = isGatewayProbeKey(address)
}

/**
 * The probe saved at [address], among [saved], to monitor when its charger appears, under the label
 * the list gives it; null when no probe is saved there. Addresses compare by [sameAddress], the
 * core's address key, and labels come from [labels], the core's: tests on Robolectric's Android,
 * which never load the core's native library, give others. A probe saved through a gateway is never
 * among them: it starts only when the person opens it.
 */
fun probeToMonitor(
    address: String,
    saved: List<SavedProbe>,
    sameAddress: (String, String) -> Boolean = ::sameAddress,
    labels: (List<SavedProbe>) -> List<String> = ::savedProbeLabels,
): MonitoredProbe? {
    val index = saved.indexOfFirst { sameAddress(it.address, address) }
    if (index < 0) return null
    val probe = saved[index]
    return MonitoredProbe(probe.address, labels(saved)[index], probe.driverKey)
}

/**
 * One probe monitored, as the service drives it: on Android's side the Bluetooth connection to its
 * charger or the event stream of its gateway, and the monitoring of `:monitoring` that decides what
 * to do with it. Times are on the monotonic clock that keeps counting in deep sleep.
 */
interface ProbeLink : AutoCloseable {
    val probe: MonitoredProbe

    /** Opens the connection: Android connects once the charger is in reach, or to the gateway. */
    fun start()

    /** The timer's second, at [atMillis]. */
    fun tick(atMillis: Long)

    /** What the cook screen shows at [atMillis]. */
    fun state(atMillis: Long): MonitorState

    /** The alerts to raise or withdraw since the last call (E6, E7), in their order. */
    fun takeAlerts(): List<AlertChange>

    /** "Got it" on C6. */
    fun acknowledge()

    /** "Try again" on D8. */
    fun retry()

    /**
     * Bluetooth is on again: a connection asked for while it was off went with it, so a link
     * that still wants its probe asks again. One that waits for the person (D8) or has ended does
     * not, and a gateway's stream goes on without Bluetooth.
     */
    fun bluetoothOn()

    /**
     * The probe is asked for again: the person opened it, or its charger appeared. A link that
     * waits for the person (D8) tries again, as "Try again" would; one that wants its probe without
     * having asked Android for it asks now. One whose connection is asked for or open stays as it is.
     * A gateway that refused the password (D16) is asked again with the one the person entered since.
     */
    fun wake()

    /** "Done" on C7, or "Stop following": monitoring ends, the connection closes. */
    fun stop(ending: Ending)
}

/** A monitored probe's state, at [atMillis] on the monotonic clock. */
data class MonitorReading(val probe: MonitoredProbe, val state: MonitorState, val atMillis: Long)

/** What the screens read of the probes monitored. Only the service writes it. */
object Monitors {
    private val monitored = MutableStateFlow<Map<String, MonitorReading>>(emptyMap())
    private val docked = MutableStateFlow<Map<String, Long>>(emptyMap())
    private val dockedNotice = MutableStateFlow(false)

    /** The probes monitored, by address, updated on the service's timer. */
    val probes: StateFlow<Map<String, MonitorReading>> = monitored.asStateFlow()

    /**
     * The probes whose monitoring ended in their charger (D7), by address, until monitored again:
     * when they went back in, in milliseconds since the epoch. See [stillInCharger].
     */
    val inCharger: StateFlow<Map<String, Long>> = docked.asStateFlow()

    /** Whether a probe went back in its charger and the list has not shown D7 yet. */
    val probeDocked: StateFlow<Boolean> = dockedNotice.asStateFlow()

    internal fun publish(probes: Map<String, MonitorReading>) {
        monitored.value = probes
        docked.value -= probes.keys
        // Every docked probe monitored again: D7 no longer has an ending to tell.
        if (docked.value.isEmpty()) dockedNotice.value = false
    }

    internal fun ended(address: String, ending: Ending, atMillis: Long = System.currentTimeMillis()) {
        if (ending != Ending.DOCKED) return
        docked.value += address to atMillis
        dockedNotice.value = true
    }

    /**
     * Whether the list says a probe that went back in its charger at [dockedAtMillis] is in it
     * still: until a later sighting, [lastSeenMillis], tells more recent news. Both are
     * milliseconds since the epoch; a probe that never went back in is not.
     */
    fun stillInCharger(dockedAtMillis: Long?, lastSeenMillis: Long?): Boolean =
        dockedAtMillis != null && (lastSeenMillis == null || lastSeenMillis <= dockedAtMillis)

    /** The list showed D7. */
    fun dockedShown() {
        dockedNotice.value = false
    }
}
