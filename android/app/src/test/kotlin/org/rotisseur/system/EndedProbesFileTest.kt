// `cook-monitoring` › Probe taken out of its charger, on Android: a probe whose monitoring the
// person ended away from its charger starts on its own again only once back from its charger,
// which Android shows as its charger gone for a while, then back.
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
class EndedProbesFileTest {
    private val context = RuntimeEnvironment.getApplication()
    private val address = madeUpAddress(1)
    private val now = 1_000_000_000L

    @Test
    fun `a probe never ended away from its charger starts on its own`() {
        assertTrue(EndedProbesFile(context).appeared(address, now))
    }

    @Test
    fun `a probe ended away from its charger does not start while its charger stays in sight`() {
        EndedProbesFile(context).ended(address)
        assertFalse(EndedProbesFile(context).appeared(address, now))
        assertFalse(EndedProbesFile(context).appeared(address, now + BACK_IN_CHARGER_MILLIS))
    }

    @Test
    fun `a charger gone a moment does not count as its probe back in`() {
        val file = EndedProbesFile(context)
        file.ended(address)
        file.disappeared(address, now)
        assertFalse(file.appeared(address, now + BACK_IN_CHARGER_MILLIS - 1))
        // The next absence counts from its own start.
        file.disappeared(address, now + BACK_IN_CHARGER_MILLIS)
        assertFalse(file.appeared(address, now + BACK_IN_CHARGER_MILLIS + 1_000))
    }

    @Test
    fun `a charger gone long enough had its probe back in, and starts it again`() {
        val file = EndedProbesFile(context)
        file.ended(address)
        file.disappeared(address, now)
        assertTrue(EndedProbesFile(context).appeared(address, now + BACK_IN_CHARGER_MILLIS))
        // No longer kept: the next appearances start it too.
        assertTrue(file.appeared(address, now + BACK_IN_CHARGER_MILLIS + 1_000))
    }

    @Test
    fun `a probe monitored again or forgotten is no longer kept`() {
        val file = EndedProbesFile(context)
        file.ended(address)
        file.clear(address)
        assertTrue(file.appeared(address, now))
    }

    @Test
    fun `a charger disappearing marks nothing for a probe not ended away from it`() {
        val file = EndedProbesFile(context)
        file.disappeared(address, now)
        assertTrue(file.appeared(address, now + 1_000))
        file.ended(address)
        assertFalse(file.appeared(address, now + 2_000))
    }

    @Test
    fun `an address counts whatever its case`() {
        val file = EndedProbesFile(context)
        file.ended(address.uppercase())
        assertFalse(file.appeared(address.lowercase(), now))
        file.disappeared(address.lowercase(), now)
        assertTrue(file.appeared(address.uppercase(), now + BACK_IN_CHARGER_MILLIS))
    }

    @Test
    fun `a probe ended with its charger already out of sight starts once back from it`() {
        val file = EndedProbesFile(context)
        file.ended(address, chargerGoneSinceMillis = now)
        assertFalse(file.appeared(address, now + BACK_IN_CHARGER_MILLIS - 1))
        file.ended(address, chargerGoneSinceMillis = now)
        assertTrue(file.appeared(address, now + BACK_IN_CHARGER_MILLIS))
    }
}
