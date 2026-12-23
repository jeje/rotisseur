// When the cook screen goes back to the list: at once once the probe it showed is no longer
// monitored, after a moment when the probe never showed (`cook-monitoring`; P6-16).
package org.rotisseur.cook

import android.bluetooth.BluetoothManager
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.v2.createComposeRule
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import org.junit.Rule
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.rotisseur.monitoring.CookStage
import org.rotisseur.monitoring.CookValues
import org.rotisseur.monitoring.LinkView
import org.rotisseur.monitoring.MonitorState
import org.rotisseur.system.MIN_SDK
import org.rotisseur.system.RECENT_SDK
import org.rotisseur.system.madeUpAddress
import org.rotisseur.ui.theme.RotisseurTheme

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [MIN_SDK, RECENT_SDK])
class MonitoredCookTest {
    @get:Rule
    val compose = createComposeRule()

    private val bluetooth = RuntimeEnvironment.getApplication().getSystemService(BluetoothManager::class.java).adapter
    private val first = MonitoredProbe(madeUpAddress(1), "Thermomix Sensor (1)", "thermomix-sensor")
    private val second = MonitoredProbe(madeUpAddress(2), "Thermomix Sensor (2)", "thermomix-sensor")

    @BeforeTest
    fun receiversAllowed() = shadowOf(RuntimeEnvironment.getApplication()).grantPermissions(
        // What ContextCompat asks below API 33 for a receiver not exported; the merged manifest
        // declares it, and a phone grants it on install, Robolectric does not.
        "${RuntimeEnvironment.getApplication().packageName}.DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION",
    )

    @AfterTest
    fun noProbe() = Monitors.publish(emptyMap())

    @Test
    fun `another probe's screen, opened from its notification, leaves at once once it ends`() {
        Monitors.publish(readings(first, second))
        var address by mutableStateOf(first.address)
        var left = 0
        compose.setContent { RotisseurTheme { MonitoredCook(address, bluetooth) { left++ } } }
        compose.waitForIdle()

        address = second.address
        compose.waitForIdle()
        compose.mainClock.autoAdvance = false
        Monitors.publish(readings(first))
        compose.mainClock.advanceTimeBy(1_000)

        assertEquals(1, left)
    }

    private fun readings(vararg probes: MonitoredProbe) = probes.associate {
        it.address to MonitorReading(it, MonitorState(CookStage.NoCook, LinkView.Heard, NO_VALUES, null, null, ended = null), 0)
    }

    private companion object {
        val NO_VALUES = CookValues(null, null, null, null, null, null)
    }
}
