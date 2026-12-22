// `cook-monitoring` › Nothing to monitor ends monitoring, on Android: the list says which probes
// ended so until they are monitored again, and its message shows once, even after the app's
// process ended.
package org.rotisseur.system

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [MIN_SDK, RECENT_SDK])
class NothingToMonitorFileTest {
    private val context = RuntimeEnvironment.getApplication()
    private val address = madeUpAddress(1)

    @Test
    fun `nothing is said of a probe never ended so`() {
        assertEquals(NothingToMonitor(emptyMap(), unseen = null), NothingToMonitorFile(context).read())
    }

    @Test
    fun `a probe ended so is said until monitored again, its message once`() {
        NothingToMonitorFile(context).ended(address.lowercase(), NothingToMonitor.Cause.NO_COOK)
        // Read again from disk, as after the app's process ended.
        val file = NothingToMonitorFile(context)
        assertEquals(NothingToMonitor.Cause.NO_COOK, file.read()[address])
        assertEquals(NothingToMonitor.Cause.NO_COOK, file.read()[address.lowercase()])
        assertEquals(address, file.read().unseen)

        file.seen(address)
        assertEquals(NothingToMonitor.Cause.NO_COOK, file.read()[address])
        assertNull(file.read().unseen)

        file.clear(address)
        assertEquals(NothingToMonitor(emptyMap(), unseen = null), file.read())
    }

    @Test
    fun `a probe unheard when it ended so says no signal`() {
        val file = NothingToMonitorFile(context)
        file.ended(address, NothingToMonitor.Cause.NO_SIGNAL)
        assertEquals(NothingToMonitor.Cause.NO_SIGNAL, file.read()[address])
    }

    @Test
    fun `a probe monitored again before its message showed takes its message with it`() {
        val file = NothingToMonitorFile(context)
        file.ended(address, NothingToMonitor.Cause.NO_COOK)
        file.clear(address.lowercase())
        assertNull(file.read().unseen)
    }

    @Test
    fun `another probe ended so owes its own message, kept when the first one's shows`() {
        val file = NothingToMonitorFile(context)
        val other = madeUpAddress(2)
        file.ended(address, NothingToMonitor.Cause.NO_COOK)
        file.ended(other, NothingToMonitor.Cause.NO_SIGNAL)
        // The first probe's message, still showing, ends after the second probe ended.
        file.seen(address)
        assertEquals(2, file.read().probes.size)
        assertEquals(other, file.read().unseen)
        // Monitoring the first probe again leaves the second one's message owed.
        file.clear(address)
        assertEquals(other, file.read().unseen)
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun `the list hears of a probe ended so while it shows`() = runTest(UnconfinedTestDispatcher()) {
        val file = NothingToMonitorFile(context)
        val seen = mutableListOf<NothingToMonitor>()
        val listening = launch { file.changes().toList(seen) }

        file.ended(address, NothingToMonitor.Cause.NO_COOK)
        shadowOf(android.os.Looper.getMainLooper()).idle()

        assertEquals(NothingToMonitor(emptyMap(), unseen = null), seen.first())
        assertEquals(NothingToMonitor(mapOf(address to NothingToMonitor.Cause.NO_COOK), unseen = address), seen.last())
        listening.cancel()
    }
}
