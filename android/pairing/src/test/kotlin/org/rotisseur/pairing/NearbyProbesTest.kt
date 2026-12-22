// `probe-pairing` › Supported probes only › Other Bluetooth devices around; the probe labels,
// numbered as docs/UX.md (Voice) says, the scan signal level of a nearby probe and the presence of
// a saved probe, all the core's (`probe-listing`).
package org.rotisseur.pairing

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TestTimeSource
import uniffi.rotisseur_uniffi.Advertisement
import uniffi.rotisseur_uniffi.Presence
import uniffi.rotisseur_uniffi.ScanSignalLevel
import uniffi.rotisseur_uniffi.claimant
import uniffi.rotisseur_uniffi.drivers

class NearbyProbesTest {
    private val drivers = drivers()

    @Test
    fun `only the probe is listed, under the name of its type`() {
        // Advertises the charger's name without its service: no driver claims it.
        val nameOnly = Advertisement(localName = "TM Sensor", serviceUuids = emptyList(), manufacturerData = emptyList())
        for (mode in ScanMode.entries) {
            val sightings = listOf(
                ScanSighting(madeUpAddress(1), null, rssi = -60, recordedAdvertisement(UNRELATED, mode)),
                ScanSighting(madeUpAddress(2), null, rssi = -70, recordedAdvertisement(CHARGER, mode)),
                ScanSighting(madeUpAddress(3), null, rssi = -50, nameOnly),
            )
            assertEquals(
                listOf(NearbyProbe(madeUpAddress(2), null, THERMOMIX, "Thermomix Sensor", rssi = -70)),
                nearbyProbes(sightings, saved = emptyList(), drivers, ::claimant),
                mode.name,
            )
        }
    }

    @Test
    fun `a second probe of the same type is numbered, after the saved ones`() {
        val sightings = listOf(charger(madeUpAddress(1)), charger(madeUpAddress(2)))
        assertEquals(
            listOf("Thermomix Sensor", "Thermomix Sensor (2)"),
            nearbyProbes(sightings, saved = emptyList(), drivers, ::claimant).map { it.label },
        )
        val saved = listOf(SavedProbe(THERMOMIX, madeUpAddress(9)))
        assertEquals(
            listOf("Thermomix Sensor (2)", "Thermomix Sensor (3)"),
            nearbyProbes(sightings, saved, drivers, ::claimant).map { it.label },
        )
    }

    @Test
    fun `saved probes are named as they were listed, an unknown driver by its key`() {
        val saved = listOf(
            SavedProbe(THERMOMIX, madeUpAddress(1)),
            SavedProbe("retired-probe", madeUpAddress(2)),
            SavedProbe(THERMOMIX, madeUpAddress(3)),
        )
        assertEquals(
            listOf("Thermomix Sensor", "retired-probe", "Thermomix Sensor (2)"),
            savedProbeLabels(saved),
        )
    }

    @Test
    fun `the probe just paired is named as the saved probes will list it`() {
        // Two probes around, none saved: the second one seen is listed as "(2)", and picked.
        val sightings = listOf(charger(madeUpAddress(1)), charger(madeUpAddress(2)))
        val picked = nearbyProbes(sightings, saved = emptyList(), drivers, ::claimant)[1]
        assertEquals("Thermomix Sensor (2)", picked.label)
        // Saved alone, it is the first of its type, and the address may come back in lower case.
        val saved = listOf(SavedProbe(THERMOMIX, picked.address.lowercase()))
        assertEquals("Thermomix Sensor", savedProbeLabel(picked.address, saved))
        assertEquals(null, savedProbeLabel(madeUpAddress(1), saved))
    }

    @Test
    fun `probe already saved`() {
        // `probe-pairing` › Scan list › Probe already saved: under its saved label, the new one after it.
        val saved = listOf(SavedProbe(THERMOMIX, madeUpAddress(0xAB)))
        val sightings = listOf(charger(madeUpAddress(0xAB).lowercase()), charger(madeUpAddress(1)))
        val listed = nearbyProbes(sightings, saved, drivers, ::claimant)
        assertEquals(listOf("Thermomix Sensor", "Thermomix Sensor (2)"), listed.map { it.label })
        assertEquals(listOf(true, false), listed.map { it.alreadySaved })
    }

    @Test
    fun `a device seen twice is listed once, with its latest signal`() {
        val sightings = listOf(
            charger(madeUpAddress(0xAB), rssi = -80),
            charger(madeUpAddress(0xAB).lowercase(), rssi = -55),
        )
        assertEquals(listOf(-55), nearbyProbes(sightings, emptyList(), drivers, ::claimant).map { it.rssi })
    }

    @Test
    fun `signal of a probe`() {
        // `probe-pairing` › Scan list › Signal of a probe: the recorded advertisement at -60 dBm.
        val listed = nearbyProbes(listOf(charger(madeUpAddress(1), rssi = -60)), emptyList(), drivers, ::claimant)
        assertEquals(listOf(ScanSignalLevel.GOOD), listed.map { it.signal })
    }

    @Test
    fun `a signal the controller did not measure has no level`() {
        // 127 is the Bluetooth Core's "not available", which Android reports as it reads it.
        val listed = nearbyProbes(listOf(charger(madeUpAddress(1), rssi = 127)), emptyList(), drivers, ::claimant)
        assertEquals(listOf(null), listed.map { it.rssi })
        assertEquals(listOf(null), listed.map { it.signal })
        val weakest = nearbyProbes(listOf(charger(madeUpAddress(1), rssi = -127)), emptyList(), drivers, ::claimant)
        assertEquals(listOf(-127), weakest.map { it.rssi })
    }

    @Test
    fun `presence of a saved probe`() {
        val heard = SavedProbe(THERMOMIX, madeUpAddress(1), lastSeenMillis = T)
        assertEquals(Presence.Nearby, heard.presence(T + 10_000))
        assertEquals(Presence.Away(T.toULong()), heard.presence(T + 600_000))
        assertEquals(Presence.Unseen, heard.copy(lastSeenMillis = null).presence(T))
        assertEquals(Presence.Unseen, heard.copy(lastSeenMillis = -1).presence(T))
        assertEquals(Presence.Away(T.toULong()), heard.presence(-1))
    }

    @Test
    fun `a key that no registered driver holds is not listed`() {
        val sightings = listOf(charger(madeUpAddress(1)))
        assertEquals(emptyList(), nearbyProbes(sightings, emptyList(), drivers) { "retired-probe" })
    }

    @Test
    fun `a sixth scan within 30 seconds waits until Android starts it`() {
        val clock = TestTimeSource()
        val starts = ScanStarts(clock)
        repeat(5) {
            assertEquals(Duration.ZERO, starts.reserve())
            clock += 2.seconds
        }
        // 10 s after the first start: the sixth waits until that one is 31 s old.
        assertEquals(21.seconds, starts.reserve())
        // The seventh waits until the second start is 31 s old.
        assertEquals(23.seconds, starts.reserve())
        clock += 40.seconds
        assertEquals(Duration.ZERO, starts.reserve())
    }

    private companion object {
        /** A time on the wall clock, in milliseconds since the epoch. */
        const val T = 1_800_000_000_000
    }

    private fun charger(address: String, rssi: Int = -60) =
        ScanSighting(address, null, rssi, recordedAdvertisement(CHARGER, ScanMode.ACTIVE))
}
