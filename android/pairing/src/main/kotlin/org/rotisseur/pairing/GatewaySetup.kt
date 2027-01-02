// The gateway screens' state, from the search to a gateway's probes: the `gateway-pairing` spec, docs/UX.md G1 to G4.
package org.rotisseur.pairing

import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** The time the screen says it searches before it says that it found nothing. */
val GATEWAY_SEARCH_TIMEOUT = 15.seconds

/** The time a device has to announce its web server too before the app says that it is off. */
internal val WEB_SERVER_WAIT = 3.seconds

/** The time from a visit that a device missed to the next one. */
private val VISIT_AGAIN = 5.seconds

/** The ends of a visit that a later one may not meet: the device was busy, or still starting. */
private val MISSED = setOf(StreamEnd.CLOSED, StreamEnd.UNREACHABLE, StreamEnd.UNRESOLVED)

/** Where the search for gateways stands. */
enum class GatewaySearchPhase {
    /** The screen does not show. */
    IDLE,

    /** The local network permission is refused: nothing is browsed or reached. */
    BLOCKED,

    SEARCHING,

    /** The search has lasted long enough to say what it found; the app still browses while the screen shows. */
    SETTLED,
}

/** What the gateway screens show. */
data class GatewaySetupState(
    val phase: GatewaySearchPhase = GatewaySearchPhase.IDLE,
    /** The ESPHome devices whose web server has answered, in the order they did. */
    val gateways: List<FoundGateway> = emptyList(),
    /** The names of the ESPHome devices found without a web server. */
    val webServersOff: List<String> = emptyList(),
    /** The gateway the person is connecting to, from the list or by its address. */
    val chosen: FoundGateway? = null,
) {
    val nothingFound: Boolean
        get() = phase == GatewaySearchPhase.SETTLED && gateways.isEmpty() && webServersOff.isEmpty()
}

/**
 * Finds the gateways of the local network and reads the probes of the one chosen.
 *
 * Without the local network permission it neither browses nor connects. [nowMillis] never goes back; [tick] lets the
 * time pass. Every function can be called from any thread.
 */
class GatewaySetup(
    private val browser: GatewayBrowser,
    private val opener: StreamOpener,
    private val nowMillis: () -> Long,
) : AutoCloseable {
    private val lock = Any()
    private val current = MutableStateFlow(GatewaySetupState())
    private val devices = LinkedHashMap<String, Device>()
    private var permitted = false
    private var browsing: AutoCloseable? = null
    private var searchStartedAt = 0L
    private var chosen: GatewayVisit? = null

    val state: StateFlow<GatewaySetupState> = current.asStateFlow()

    /** The search screen shows, with the local network [permitted] or not: starts the search over unless it runs. */
    fun show(permitted: Boolean) = synchronized(lock) {
        this.permitted = permitted
        if (!permitted) {
            stopSearch()
            leaveChosen()
        } else if (browsing == null) {
            searchStartedAt = nowMillis()
            browsing = browser.browse(services)
        }
        publish()
    }

    /** The search screen no longer shows. */
    fun hide() = synchronized(lock) {
        stopSearch()
        publish()
    }

    /**
     * Connects to the gateway at [address], found as [announcedName] or typed. A gateway whose probes the search is
     * already reading is not asked twice.
     */
    fun connect(address: GatewayAddress, announcedName: String? = null, credentials: GatewayCredentials? = null) =
        synchronized(lock) {
            if (permitted) {
                leaveChosen()
                chosen = takeVisit(address, announcedName, credentials)
                    ?: visit(FoundGateway(address, announcedName, credentials))
                stopSearch()
                publish()
            }
        }

    /** The person goes back from the gateway chosen. */
    fun leave() = synchronized(lock) {
        leaveChosen()
        publish()
    }

    fun tick() = synchronized(lock) {
        devices.values.forEach { device ->
            device.visit?.tick()
            device.visit = device.visit?.let(::askedAgain)
        }
        chosen?.tick()
        publish()
    }

    override fun close() = synchronized(lock) {
        stopSearch()
        leaveChosen()
    }

    private val services = object : ServiceListener {
        override fun found(kind: ServiceKind, name: String) = whileBrowsing {
            val device = devices.getOrPut(name) { Device(nowMillis()) }
            device.kinds += kind
            if (device.locating == null && device.kinds.containsAll(ServiceKind.entries)) {
                device.locating = browser.locate(name) { address -> whileBrowsing { located(name, address) } }
            }
        }

        override fun lost(kind: ServiceKind, name: String) = whileBrowsing {
            val device = devices[name]
            if (device != null) {
                device.kinds -= kind
                device.close()
                if (device.kinds.isEmpty()) devices -= name
            }
        }
    }

    private fun located(name: String, address: GatewayAddress) {
        val device = devices[name] ?: return
        if (device.visit?.gateway?.address == address) return
        device.visit?.close()
        device.visit = visit(FoundGateway(address, announcedName = name))
    }

    /** A gateway still announced that missed its visit, busy or just started, is visited again. */
    private fun askedAgain(visit: GatewayVisit): GatewayVisit {
        val missed = !visit.gateway.answered && visit.gateway.end in MISSED
        return if (missed && nowMillis() - visit.startedAt >= VISIT_AGAIN.inWholeMilliseconds) {
            visit(FoundGateway(visit.gateway.address, visit.gateway.announcedName))
        } else {
            visit
        }
    }

    private fun visit(gateway: FoundGateway) = GatewayVisit(gateway, nowMillis, lock, ::publish).start(opener)

    /** The search's own visit to this gateway, when it already says what a new one would. */
    private fun takeVisit(address: GatewayAddress, name: String?, credentials: GatewayCredentials?): GatewayVisit? {
        val device = devices[name] ?: return null
        val visit = device.visit?.takeIf {
            it.gateway.address == address && credentials == null && (it.gateway.end == null || it.gateway.locked)
        }
        if (visit != null) device.visit = null
        return visit
    }

    private fun whileBrowsing(change: () -> Unit) = synchronized(lock) {
        if (browsing != null) {
            change()
            publish()
        }
    }

    private fun stopSearch() {
        browsing?.close()
        browsing = null
        devices.values.forEach(Device::close)
        devices.clear()
    }

    private fun leaveChosen() {
        chosen?.close()
        chosen = null
    }

    private fun publish() {
        val now = nowMillis()
        current.value = GatewaySetupState(
            phase = when {
                !permitted -> GatewaySearchPhase.BLOCKED
                browsing == null -> GatewaySearchPhase.IDLE
                now - searchStartedAt < GATEWAY_SEARCH_TIMEOUT.inWholeMilliseconds -> GatewaySearchPhase.SEARCHING
                else -> GatewaySearchPhase.SETTLED
            },
            gateways = devices.values.mapNotNull { it.visit?.gateway }.filter(FoundGateway::answered),
            webServersOff = devices.filterValues { it.webServerOff(now) }.keys.toList(),
            chosen = chosen?.gateway,
        )
    }

    /** A device announced on the local network. */
    private class Device(private val foundAt: Long) : AutoCloseable {
        val kinds = mutableSetOf<ServiceKind>()
        var locating: AutoCloseable? = null
        var visit: GatewayVisit? = null

        fun webServerOff(now: Long) =
            kinds == setOf(ServiceKind.NATIVE_API) && now - foundAt >= WEB_SERVER_WAIT.inWholeMilliseconds

        override fun close() {
            locating?.close()
            locating = null
            visit?.close()
            visit = null
        }
    }
}
