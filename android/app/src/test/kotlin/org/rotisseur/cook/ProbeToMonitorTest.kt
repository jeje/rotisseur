// `cook-monitoring` › Probe taken out of its charger, on Android: the probe that appears is monitored
// under the label the probe list gives it, and a probe that is not saved is not monitored. The
// core's address rules and labels are stood in for: these tests load no core.
package org.rotisseur.cook

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import org.rotisseur.pairing.SavedProbe
import org.rotisseur.system.madeUpAddress

class ProbeToMonitorTest {
    private val saved = listOf(
        SavedProbe("thermomix-sensor", madeUpAddress(1), associationId = 1),
        SavedProbe("thermomix-sensor", madeUpAddress(2), associationId = 2),
    )

    private fun find(address: String) = probeToMonitor(
        address,
        saved,
        sameAddress = { a, b -> a.equals(b, ignoreCase = true) },
        labels = { probes -> probes.mapIndexed { i, probe -> "${probe.driverKey} (${i + 1})" } },
    )

    @Test
    fun theProbeThatAppearsIsMonitoredUnderItsLabel() {
        assertEquals(
            MonitoredProbe(madeUpAddress(2), "thermomix-sensor (2)", "thermomix-sensor"),
            find(madeUpAddress(2).lowercase()),
        )
    }

    @Test
    fun aProbeThatIsNotSavedIsNotMonitored() {
        assertNull(find(madeUpAddress(3)))
    }
}
