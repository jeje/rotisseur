// What a gateway's device list offers to follow, and why it offers nothing (gateway-pairing ›
// Probes of a gateway chosen, Probes the app cannot follow).
package org.rotisseur.pairing

import uniffi.rotisseur_uniffi.GatewayProbe
import uniffi.rotisseur_uniffi.UnfollowedReason

/**
 * A probe of a gateway the person can choose.
 *
 * @property label Its device's name, else the gateway's.
 * @property alreadySaved Whether it is among the person's probes: nothing is left to choose.
 */
data class ProbeChoice(val probe: GatewayProbe, val label: String, val alreadySaved: Boolean)

/** Why a gateway offers no probe to follow. */
enum class NoProbe {
    /** Its devices publish a probe without naming its driver: an older release of the gateway. */
    GATEWAY_TOO_OLD,

    /** Nothing it publishes is a probe's. */
    FOLLOWS_NO_PROBE,
}

/** The probes this gateway follows, as they come, against the ones already [saved]. */
fun FoundGateway.choices(saved: List<SavedGatewayProbe>): List<ProbeChoice> =
    probes.map { probe -> ProbeChoice(probe, labelOf(probe), saved.any { it.isSaved(this, probe) }) }

/** The names of the devices whose probe needs a later version of this app. */
val FoundGateway.needingAnAppUpdate: List<String>
    get() = unfollowed.filter { it.reason is UnfollowedReason.UnknownDriver }.map { it.device ?: label }

/** Why there is nothing to choose, once the gateway has listed everything it publishes. */
val FoundGateway.noProbe: NoProbe?
    get() = when {
        unfollowed.any { it.reason == UnfollowedReason.NoDriverEntity } && probes.isEmpty() -> NoProbe.GATEWAY_TOO_OLD
        !complete || probes.isNotEmpty() || unfollowed.isNotEmpty() -> null
        else -> NoProbe.FOLLOWS_NO_PROBE
    }
