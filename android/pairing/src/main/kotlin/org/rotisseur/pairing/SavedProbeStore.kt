// The saved probes against the system's associations: saving, forgetting, and the clean-up at
// start (`probe-pairing` › Saved probes).
package org.rotisseur.pairing

import androidx.datastore.core.DataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

/** A system association of this app. [id] is null on API 31 and 32. */
data class Association(val id: Int?, val address: String)

/** The system's associations of this app: the Companion Device Manager, behind an interface. */
interface Associations {
    /** This app's associations, as the system holds them now. */
    suspend fun current(): List<Association>

    /** Releases the association of [probe], if the system still holds one. */
    suspend fun release(probe: SavedProbe)
}

/** The first screen at start. */
enum class FirstScreen { WIZARD, PROBES }

/** The first screen when [saved] are the saved probes: the wizard while none is. */
fun firstScreen(saved: List<SavedProbe>): FirstScreen =
    if (saved.isEmpty()) FirstScreen.WIZARD else FirstScreen.PROBES

/** The saved probes, in [dataStore], kept in step with [associations]. */
class SavedProbeStore(
    private val dataStore: DataStore<SavedProbes>,
    private val associations: Associations,
) {
    /** The saved probes, in the order they were paired. */
    val probes: Flow<List<SavedProbe>> = dataStore.data.map { it.probes }

    /** Saves [probe], in place of a probe saved at the same address. */
    suspend fun save(probe: SavedProbe) {
        dataStore.updateData { saved ->
            val index = saved.probes.indexOfFirst { sameAddress(it, probe) }
            val probes = if (index < 0) {
                saved.probes + probe
            } else {
                saved.probes.toMutableList().apply { set(index, probe) }
            }
            saved.copy(probes = probes)
        }
    }

    /** Releases the system association of [probe], then forgets it. */
    suspend fun forget(probe: SavedProbe) {
        associations.release(probe)
        dataStore.updateData { saved ->
            saved.copy(probes = saved.probes.filterNot { sameAddress(it, probe) })
        }
    }

    /**
     * Forgets every saved probe whose system association is gone, removed from the system
     * settings, and returns the probes that remain.
     */
    suspend fun cleanUp(): List<SavedProbe> {
        val associated = associations.current().map { addressKey(it.address) }.toSet()
        return dataStore.updateData { saved ->
            saved.copy(probes = saved.probes.filter { addressKey(it.address) in associated })
        }.probes
    }
}

private fun sameAddress(a: SavedProbe, b: SavedProbe) = addressKey(a.address) == addressKey(b.address)
