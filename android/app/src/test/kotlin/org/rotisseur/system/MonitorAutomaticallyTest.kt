// `cook-monitoring` › Probe taken out of its charger, on Android: the setting that lets monitoring
// start on its own is on until the cook turns it off, and stays as they left it.
package org.rotisseur.system

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [MIN_SDK, RECENT_SDK])
class MonitorAutomaticallyTest {
    private val context = RuntimeEnvironment.getApplication()

    @Test
    fun isOnByDefault() {
        assertTrue(MonitorAutomatically(context).on)
    }

    @Test
    fun keepsTheCooksChoice() {
        MonitorAutomatically(context).on = false
        assertFalse(MonitorAutomatically(context).on)
    }
}
