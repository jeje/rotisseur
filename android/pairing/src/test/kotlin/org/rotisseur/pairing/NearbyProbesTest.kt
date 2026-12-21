// `probe-pairing` › Supported probes only › Other Bluetooth devices around, and the numbering of a
// second probe of the same type (docs/UX.md, Voice).
package org.rotisseur.pairing

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TestTimeSource
import uniffi.rotisseur_uniffi.Advertisement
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
            savedProbeLabels(saved, drivers),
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
        assertEquals("Thermomix Sensor", savedProbeLabel(picked.address, saved, drivers))
        assertEquals(null, savedProbeLabel(madeUpAddress(1), saved, drivers))
    }

    @Test
    fun `a saved probe is not listed again`() {
        val saved = listOf(SavedProbe(THERMOMIX, madeUpAddress(0xAB)))
        val sightings = listOf(charger(madeUpAddress(0xAB).lowercase()))
        assertEquals(emptyList(), nearbyProbes(sightings, saved, drivers, ::claimant))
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

    private fun charger(address: String, rssi: Int = -60) =
        ScanSighting(address, null, rssi, recordedAdvertisement(CHARGER, ScanMode.ACTIVE))
}
