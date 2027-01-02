// The saved gateway probes and their gateways' passwords, kept in step (gateway-pairing › Gateway
// probe saved, Password kept encrypted).
package org.rotisseur.pairing

import androidx.datastore.core.DataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import uniffi.rotisseur_uniffi.GatewayProbe

/** The probes saved through a gateway, in [dataStore], and the [passwords] of their gateways. */
class GatewayProbeStore(
    private val dataStore: DataStore<SavedGatewayProbes>,
    private val passwords: GatewayPasswords,
) {
    /** The saved gateway probes, in the order the person chose them. */
    val probes: Flow<List<SavedGatewayProbe>> = dataStore.data.map { it.probes }

    /**
     * Saves [probe] of [gateway], and the password that opened it. A probe already saved there
     * stays where it is: nothing is saved twice. A gateway saved before keeps its identity, whether
     * its address was typed or it was found by name: its probes share one stream and one password.
     */
    suspend fun save(gateway: FoundGateway, probe: GatewayProbe) {
        val saved = dataStore.updateData { saved ->
            val known = saved.probes.firstOrNull { it.isOn(gateway.announcedName, gateway.address) }
            val chosen = SavedGatewayProbe(
                driverKey = probe.driverKey,
                device = probe.device,
                address = gateway.address,
                announcedName = if (known == null) gateway.announcedName else known.announcedName,
                gatewayName = gateway.label,
            )
            if (saved.probes.any { it.isSaved(gateway, probe) }) saved else saved.copy(probes = saved.probes + chosen)
        }
        keepCredentials(saved.probes.first { it.isSaved(gateway, probe) }, gateway.credentials)
        gateway.announcedName?.let { moved(it, gateway.address) }
    }

    /** Forgets [probe], and its gateway's password with the last probe saved on it. */
    suspend fun forget(probe: SavedGatewayProbe) {
        val left = dataStore.updateData { saved -> saved.copy(probes = saved.probes.filterNot { it.key == probe.key }) }
        passwords.keepOnly(left.probes.map { it.gateway }.toSet())
    }

    /**
     * Records that [key]'s probe was heard at [nowMillis], on the wall clock. As for a Bluetooth
     * probe, the time moves only once it is [LAST_SEEN_RESOLUTION] old, or later than [nowMillis].
     */
    suspend fun followed(key: String, nowMillis: Long) {
        val resolution = LAST_SEEN_RESOLUTION.inWholeMilliseconds
        update({ it.key == key }) { probe ->
            val last = probe.lastFollowedMillis
            val stale = last == null || nowMillis - last >= resolution || nowMillis < last
            if (stale) probe.copy(lastFollowedMillis = nowMillis) else probe
        }
    }

    /** Takes [address] for every probe of the gateway that announces itself as [announcedName]. */
    suspend fun moved(announcedName: String, address: GatewayAddress) =
        update({ it.announcedName == announcedName }) { it.copy(address = address) }

    /** The user name and password of [probe]'s gateway; null without one, or when unreadable. */
    suspend fun credentials(probe: SavedGatewayProbe): GatewayCredentials? = passwords.of(probe.gateway)

    /** The user name and password kept for a gateway found at [address]; null without one. */
    suspend fun credentials(announcedName: String?, address: GatewayAddress): GatewayCredentials? =
        probes.first().firstOrNull { it.isOn(announcedName, address) }?.let { credentials(it) }

    /**
     * Whether [probe]'s password must be typed again before connecting: its gateway asks for one,
     * and none can be read, on a restored phone for instance.
     */
    suspend fun needsPassword(probe: SavedGatewayProbe): Boolean = probe.passwordProtected && credentials(probe) == null

    /** Keeps the [credentials] that opened [probe]'s gateway; null when it asked for none. */
    suspend fun keepCredentials(probe: SavedGatewayProbe, credentials: GatewayCredentials?) {
        passwords.keep(probe.gateway, credentials)
        update({ it.gateway == probe.gateway }) { it.copy(passwordProtected = credentials != null) }
    }

    /** DataStore does not write the file when [changed] returns the same data. */
    private suspend fun update(
        concerned: (SavedGatewayProbe) -> Boolean,
        changed: (SavedGatewayProbe) -> SavedGatewayProbe,
    ) {
        dataStore.updateData { saved ->
            saved.copy(probes = saved.probes.map { if (concerned(it)) changed(it) else it })
        }
    }
}

/** Whether this is [probe] of [gateway]. */
internal fun SavedGatewayProbe.isSaved(gateway: FoundGateway, probe: GatewayProbe): Boolean =
    device == probe.device && isOn(gateway.announcedName, gateway.address)
