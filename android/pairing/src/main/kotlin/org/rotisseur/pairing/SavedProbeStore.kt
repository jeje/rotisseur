// The saved probes against the system's associations: saving, forgetting, and the clean-up at
// start (`probe-pairing` › Saved probes).
package org.rotisseur.pairing

import androidx.datastore.core.DataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import uniffi.rotisseur_uniffi.addressKey

/** A system association of this app. [id] is null on API 31 and 32. */
data class Association(val id: Int?, val address: String)

/** The system's associations of this app: the Companion Device Manager, behind an interface. */
interface Associations {
    /** This app's associations, as the system holds them now. */
    suspend fun current(): List<Association>

    /** Releases [association], one of [current], even when the system has released it since. */
    suspend fun release(association: Association)
}

/** The first screen at start. */
enum class FirstScreen { WIZARD, PROBES }

/**
 * The first screen when [saved] are the probes paired with the phone, and [throughGateways] those
 * followed through a gateway: the wizard while there is neither.
 */
fun firstScreen(saved: List<SavedProbe>, throughGateways: List<SavedGatewayProbe> = emptyList()): FirstScreen =
    if (saved.isEmpty() && throughGateways.isEmpty()) FirstScreen.WIZARD else FirstScreen.PROBES

/**
 * The saved probes, in [dataStore], kept in step with [associations]. Addresses compare by
 * [addressKeyOf], the core's address key: tests on Robolectric's Android, which never load the
 * core's native library, give it another.
 */
class SavedProbeStore(
    private val dataStore: DataStore<SavedProbes>,
    private val associations: Associations,
    private val addressKeyOf: (String) -> String = ::addressKey,
) {
    /** The saved probes, in the order they were paired. */
    val probes: Flow<List<SavedProbe>> = dataStore.data.map { it.probes }

    /** Saves [probe], in place of a probe saved at the same address. */
    suspend fun save(probe: SavedProbe) {
        dataStore.updateData { saved ->
            val index = saved.probes.indexOfFirst { sameKey(it.address, probe.address) }
            val probes = if (index < 0) {
                saved.probes + probe
            } else {
                saved.probes.toMutableList().apply { set(index, probe) }
            }
            saved.copy(probes = probes)
        }
    }

    /** Releases every system association at [probe]'s address, then forgets it. */
    suspend fun forget(probe: SavedProbe) {
        associations.current()
            .filter { sameKey(it.address, probe.address) }
            .forEach { associations.release(it) }
        dataStore.updateData { saved ->
            saved.copy(probes = saved.probes.filterNot { sameKey(it.address, probe.address) })
        }
    }

    /**
     * Records that a scan heard the probe saved at [address] at [nowMillis], on the wall clock:
     * its last-seen time becomes [nowMillis]. An address no probe is saved at is ignored. To spare
     * the file a write per advertisement, the time moves only once it is [LAST_SEEN_RESOLUTION]
     * old, or when it is later than [nowMillis], after the clock was set back.
     */
    suspend fun heard(address: String, nowMillis: Long) {
        val resolution = LAST_SEEN_RESOLUTION.inWholeMilliseconds
        dataStore.updateData { saved ->
            val index = saved.probes.indexOfFirst { sameKey(it.address, address) }
            val lastSeen = saved.probes.getOrNull(index)?.lastSeenMillis
            val stale = index >= 0 && (lastSeen == null || nowMillis - lastSeen >= resolution || nowMillis < lastSeen)
            if (!stale) {
                // Unchanged data: DataStore does not write the file.
                saved
            } else {
                val probes = saved.probes.toMutableList()
                probes[index] = probes[index].copy(lastSeenMillis = nowMillis)
                saved.copy(probes = probes)
            }
        }
    }

    /**
     * Forgets every saved probe whose system association is gone, removed from the system
     * settings, and returns the probes that remain.
     */
    suspend fun cleanUp(): List<SavedProbe> {
        val associated = associations.current().map { addressKeyOf(it.address) }.toSet()
        return dataStore.updateData { saved ->
            saved.copy(probes = saved.probes.filter { addressKeyOf(it.address) in associated })
        }.probes
    }

    private fun sameKey(a: String, b: String): Boolean = addressKeyOf(a) == addressKeyOf(b)
}
