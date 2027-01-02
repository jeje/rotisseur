// One gateway read once, for the probes it has: `gateway-pairing › Probes of a gateway chosen`.
package org.rotisseur.pairing

import kotlin.time.Duration.Companion.seconds
import uniffi.rotisseur_uniffi.GatewayListing
import uniffi.rotisseur_uniffi.GatewayProbe
import uniffi.rotisseur_uniffi.UnfollowedDevice

/** The time a `.local` name has to be resolved before the app asks for the IP address. */
val LOCAL_NAME_TIMEOUT = 5.seconds

/** What a gateway's web server has said so far. */
data class FoundGateway(
    val address: GatewayAddress,
    /** The name it is announced under, for a gateway found on the local network. */
    val announcedName: String? = null,
    /** What the person typed, for a gateway that asks for a password. */
    val credentials: GatewayCredentials? = null,
    /** The name the gateway gives itself. */
    val name: String? = null,
    val probes: List<GatewayProbe> = emptyList(),
    val unfollowed: List<UnfollowedDevice> = emptyList(),
    /** Whether the gateway has named everything it has. */
    val complete: Boolean = false,
    /** Whether its event stream has opened. */
    val opened: Boolean = false,
    /** Why the stream ended before the gateway had named everything. */
    val end: StreamEnd? = null,
) {
    /** The name to show. */
    val label: String get() = name ?: announcedName ?: address.toString()

    /** Whether it asks for a password before it says anything. */
    val locked: Boolean
        get() = end == StreamEnd.PASSWORD_NEEDED || end == StreamEnd.PASSWORD_REFUSED || end == StreamEnd.BASIC_AUTHENTICATION

    /** Whether anyone on the local network can read it. */
    val openToAll: Boolean get() = opened && credentials == null

    /** Whether its web server has answered, with the name to show. */
    val answered: Boolean get() = name != null || complete || locked

    /** Whether the stream ended before the gateway had named everything, for a reason no password settles. */
    val failed: Boolean get() = end != null && !locked && !complete

    /** The name of [probe]: its device's, or the gateway's for the probe on the gateway's own device. */
    fun labelOf(probe: GatewayProbe): String = probe.device ?: label
}

/**
 * Opens a gateway's stream, and closes it once the gateway has named everything it has: each client costs the gateway
 * memory. Every call comes under [lock], which the stream's own threads take.
 */
internal class GatewayVisit(
    private var found: FoundGateway,
    private val nowMillis: () -> Long,
    private val lock: Any,
    private val changed: () -> Unit,
) : StreamListener, AutoCloseable {
    private val listing = GatewayListing()
    val startedAt = nowMillis()
    private var stream: AutoCloseable? = null
    private var over = false

    val gateway: FoundGateway get() = found

    fun start(opener: StreamOpener): GatewayVisit {
        val opened = opener.open(found.address, found.credentials, this)
        if (over) opened.close() else stream = opened
        return this
    }

    override fun opened() = heard {
        listing.onOpened(nowMillis().toULong())
        found = found.copy(opened = true)
    }

    override fun event(name: String, data: String) = heard {
        listing.onEvent(name, data, nowMillis().toULong())
        read()
    }

    override fun ended(end: StreamEnd) = heard { finish(end) }

    /** Lets the time pass: a listing that never ends is complete, a `.local` name nobody answers is unresolved. */
    fun tick() {
        if (over) return
        if (found.opened) {
            listing.tick(nowMillis().toULong())
            read()
        } else if (found.address.isLocalName && nowMillis() - startedAt >= LOCAL_NAME_TIMEOUT.inWholeMilliseconds) {
            finish(StreamEnd.UNRESOLVED)
        }
    }

    override fun close() {
        if (over) return
        over = true
        stream?.close()
        listing.close()
    }

    private fun heard(change: () -> Unit) = synchronized(lock) {
        if (!over) {
            change()
            changed()
        }
    }

    private fun read() {
        found = found.copy(
            name = listing.name(),
            probes = listing.probes(),
            unfollowed = listing.unfollowedDevices(),
            complete = listing.isComplete(),
        )
        if (found.complete) close()
    }

    private fun finish(end: StreamEnd) {
        found = found.copy(end = end)
        close()
    }
}
