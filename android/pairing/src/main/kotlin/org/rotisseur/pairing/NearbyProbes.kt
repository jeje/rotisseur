// The probes the app lists: while it scans, the devices a driver claims, under their probe labels
// (`probe-pairing` › Supported probes only, Scan list, docs/UX.md A3); the saved probes, under
// theirs. The labels, the address key, the scan signal level and the presence are the core's
// (`probe-listing`).
package org.rotisseur.pairing

import kotlin.time.ComparableTimeMark
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeSource
import uniffi.rotisseur_uniffi.Advertisement
import uniffi.rotisseur_uniffi.DriverInfo
import uniffi.rotisseur_uniffi.Presence
import uniffi.rotisseur_uniffi.ScanSignalLevel
import uniffi.rotisseur_uniffi.addressKey
import uniffi.rotisseur_uniffi.measuredRssi
import uniffi.rotisseur_uniffi.probeLabels
import uniffi.rotisseur_uniffi.scanSignalLevel
import uniffi.rotisseur_uniffi.presence as corePresence

/**
 * How long the search lasts without a probe before the app says what to check (docs/UX.md A3 and
 * D9). The caption under the list states it, so the two never disagree. It counts from the scan's
 * start: a scan that waits its turn ([ScanStarts]) makes the search that much longer.
 */
val SEARCH_TIMEOUT: Duration = 30.seconds

/**
 * The scans this app starts, so that none starts while Android would drop it: Android starts at
 * most 5 scans of an app within 30 seconds, and quietly ignores the next one, which would end in
 * "nothing found" (AOSP, `AppScanStats.isScanningTooFrequently`). Turning the phone, leaving the
 * app and trying again each start a scan. Android counts the app's scans across its processes,
 * this counts the scans of one: a process Android has just ended may have started some that are
 * not counted here.
 */
class ScanStarts(private val timeSource: TimeSource.WithComparableMarks) {
    private val starts = ArrayDeque<ComparableTimeMark>()

    /**
     * Counts one more scan, and returns how long to wait before starting it. A scan the caller
     * gives up during the wait still counts, which can only make a later wait longer.
     */
    @Synchronized
    fun reserve(): Duration {
        val now = timeSource.markNow()
        val wait = if (starts.size < ALLOWED) Duration.ZERO else (WINDOW - (now - starts.first())).coerceAtLeast(Duration.ZERO)
        starts.addLast(now + wait)
        if (starts.size > ALLOWED) starts.removeFirst()
        return wait
    }

    private companion object {
        const val ALLOWED = 5

        // Android's 30 seconds, and a second for the two clocks to disagree.
        val WINDOW = 31.seconds
    }
}

/**
 * One scan result, without Android. [addressType] is null when Android does not tell it, before
 * API 35. [rssi] is the signal as Android reports it, in dBm: 127, the Bluetooth Core's "RSSI not
 * available", when the controller did not measure it, which [nearbyProbes] turns into no signal
 * through the core. A device advertising in two packets reaches the app as one result: Android
 * merges the scan response into it.
 */
data class ScanSighting(
    val address: String,
    val addressType: AddressType?,
    val rssi: Int,
    val advertisement: Advertisement,
)

/**
 * A probe the scan lists: a device a driver claims. One [alreadySaved] goes by its saved label,
 * and the person cannot pick it again (`probe-pairing` › Scan list).
 */
data class NearbyProbe(
    val address: String,
    val addressType: AddressType?,
    val driverKey: String,
    val label: String,
    val rssi: Int?,
    val alreadySaved: Boolean = false,
)

/**
 * How strongly the scan heard this probe, for people: the core's scan signal level of
 * [NearbyProbe.rssi], or null when the scan did not measure it.
 */
val NearbyProbe.signal: ScanSignalLevel?
    get() = rssi?.let(::scanSignalLevel)

/**
 * The probes to list from [sightings], in the order they were first seen: one per address, with
 * its latest signal, none when the controller did not measure it; only devices that [claimant] gives to a driver among [drivers]. A probe not
 * saved goes by its probe label, numbered after the saved probes; a saved one, by its saved label,
 * whatever driver its advertisement now points to.
 */
fun nearbyProbes(
    sightings: List<ScanSighting>,
    saved: List<SavedProbe>,
    drivers: List<DriverInfo>,
    claimant: (Advertisement) -> String?,
): List<NearbyProbe> {
    val registered = drivers.map { it.key }.toSet()
    val savedIndex = saved.withIndex().associate { (index, probe) -> addressKey(probe.address) to index }
    val savedLabels = savedProbeLabels(saved)
    val latest = LinkedHashMap<String, Pair<ScanSighting, String>>()
    for (sighting in sightings) {
        val key = claimant(sighting.advertisement)?.takeIf { it in registered } ?: continue
        latest[addressKey(sighting.address)] = sighting to key
    }
    val newKeys = latest.filterKeys { it !in savedIndex }.values.map { (_, key) -> key }
    val newLabels = probeLabels(saved.map { it.driverKey } + newKeys).drop(saved.size).iterator()
    return latest.map { (address, found) ->
        val (sighting, key) = found
        val index = savedIndex[address]
        NearbyProbe(
            address = sighting.address,
            addressType = sighting.addressType,
            driverKey = if (index == null) key else saved[index].driverKey,
            label = if (index == null) newLabels.next() else savedLabels[index],
            rssi = measuredRssi(sighting.rssi)?.toInt(),
            alreadySaved = index != null,
        )
    }
}

/**
 * The probe labels of the [saved] probes, in their order, as [nearbyProbes] numbers them. A probe
 * whose driver the core no longer knows goes by its driver's key.
 */
fun savedProbeLabels(saved: List<SavedProbe>): List<String> =
    if (saved.isEmpty()) emptyList() else probeLabels(saved.map { it.driverKey })

/**
 * The probe label of the probe saved at [address] among [saved], as the list of saved probes shows
 * it, or null when none is saved there.
 */
fun savedProbeLabel(address: String, saved: List<SavedProbe>): String? {
    val index = saved.indexOfFirst { sameAddress(it.address, address) }
    return if (index < 0) null else savedProbeLabels(saved)[index]
}

/**
 * Whether this saved probe is nearby at [nowMillis], since the epoch on the wall clock: the core's
 * presence, from the last time the app heard it. A time before the epoch, which no clock of the
 * app gives, is no time: a last-seen time is never heard, a current time the epoch.
 */
fun SavedProbe.presence(nowMillis: Long): Presence =
    corePresence(lastSeenMillis?.takeIf { it >= 0 }?.toULong(), nowMillis.coerceAtLeast(0).toULong())

/** Whether [a] and [b] are the address of one probe: their address keys, the core's, are equal. */
fun sameAddress(a: String, b: String): Boolean = addressKey(a) == addressKey(b)
