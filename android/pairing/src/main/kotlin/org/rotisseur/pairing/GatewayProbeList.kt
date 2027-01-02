// The rows of the probes followed through a gateway, in the list of probes (gateway-pairing ›
// Gateway probes in the list).
package org.rotisseur.pairing

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import uniffi.rotisseur_uniffi.Presence
import java.time.ZoneId

/**
 * One row of the list: a probe saved through a gateway, and when the app last followed it, null
 * before the first time. It is never nearby: the phone does not listen for it.
 */
data class GatewayProbeRow(val probe: SavedGatewayProbe, val lastFollowed: LastSeen?)

/** The rows of the [saved] probes at [nowMillis] on the wall clock, in [zone], in the order chosen. */
fun gatewayProbeRows(saved: List<SavedGatewayProbe>, nowMillis: Long, zone: ZoneId): List<GatewayProbeRow> =
    saved.map { probe ->
        val followed = probe.lastFollowedMillis?.let { lastSeen(Presence.Away(it.toULong()), nowMillis, zone) }
        GatewayProbeRow(probe, followed)
    }

/** The rows as [saved] and the clock move, looked at every [PRESENCE_REFRESH]. */
fun gatewayProbeRows(
    saved: Flow<List<SavedGatewayProbe>>,
    wallClock: () -> Long,
    zone: () -> ZoneId,
): Flow<List<GatewayProbeRow>> =
    combine(saved, presenceTicks()) { probes, _ -> gatewayProbeRows(probes, wallClock(), zone()) }.distinctUntilChanged()
