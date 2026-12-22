// `probe-pairing` › First-run wizard and Scan list: the wizard's steps, its permission cards and
// its search, driven as the app drives them, against the probe fixtures.
package org.rotisseur.pairing

import androidx.datastore.core.DataStoreFactory
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TestTimeSource
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.rules.TemporaryFolder
import uniffi.rotisseur_uniffi.claimant
import uniffi.rotisseur_uniffi.drivers

class WizardTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val drivers = drivers()
    private val clock = TestTimeSource()

    @Test
    fun `first launch with a charger nearby`() = runTest {
        val address = madeUpAddress(1)
        val associations = FakeAssociations()
        val store = store(backgroundScope, associations)
        assertEquals(FirstScreen.WIZARD, store.firstScreenAtStart())

        // Every permission granted: A1 leads to the search.
        var steps = listOf(WizardStep.WELCOME)
        steps = steps.forward(stepAfterWelcome(permissionCards(false, false, false)))
        assertEquals(listOf(WizardStep.WELCOME, WizardStep.SEARCH), steps)

        var search = SearchState(bluetoothOn = true)
        assertTrue(search.wantsScan)
        search = search.scanStarted(clock.markNow())
        search = search.seen(listed(charger(address), saved = store.probes.first()))
        assertEquals(listOf("Thermomix Sensor"), search.probes.map { it.label })

        search = search.choose(address).pairing()
        assertEquals(SearchPhase.PAIRING, search.phase)
        assertFalse(search.wantsScan)

        // Android's dialog is approved; API 31 returns no association, the newest at that address is it.
        associations.add(Association(3, address.lowercase()))
        val association = checkNotNull(pairedAssociation(address, fromResult = null, associations.current()))
        store.save(checkNotNull(search.chosenProbe).toSaved(association, nowMillis = 1_800_000_000_000))

        val saved = store.probes.first()
        assertEquals(listOf(SavedProbe(THERMOMIX, address.lowercase(), null, 3, 1_800_000_000_000)), saved)
        assertEquals("Thermomix Sensor", savedProbeLabel(address, saved))
        steps = steps.forward(WizardStep.PAIRED)
        assertEquals(listOf(WizardStep.PAIRED), steps)
        assertEquals(FirstScreen.PROBES, store.firstScreenAtStart())
    }

    @Test
    fun `scan that waits its turn`() {
        val starts = ScanStarts(clock)
        repeat(5) { starts.reserve() }
        val wait = starts.reserve()
        assertTrue(wait > Duration.ZERO)

        // While the scan waits, the search is being prepared: no progress, and no time limit.
        var search = SearchState(bluetoothOn = true)
        assertEquals(SearchPhase.PREPARING, search.phase)
        clock += wait
        search = search.tick(clock.markNow())
        assertEquals(SearchPhase.PREPARING, search.phase)
        assertNull(search.progress(clock.markNow()))

        // Both count from the scan's start.
        search = search.scanStarted(clock.markNow())
        assertEquals(0f, search.progress(clock.markNow()))
        clock += 15.seconds
        assertEquals(0.5f, search.progress(clock.markNow()))
        clock += 14.seconds
        assertEquals(SearchPhase.SCANNING, search.tick(clock.markNow()).phase)
        clock += 1.seconds
        assertEquals(SearchPhase.NOTHING_FOUND, search.tick(clock.markNow()).phase)
    }

    @Test
    fun `last association removed outside the app`() = runTest {
        val associations = FakeAssociations(Association(1, madeUpAddress(1)))
        val store = store(backgroundScope, associations)
        store.save(SavedProbe(THERMOMIX, madeUpAddress(1), associationId = 1))
        assertEquals(FirstScreen.PROBES, store.firstScreenAtStart())

        associations.removeAll()
        assertEquals(FirstScreen.WIZARD, store.firstScreenAtStart())
        assertEquals(emptyList(), store.probes.first())
    }

    @Test
    fun `supported probes on the welcome screen`() {
        assertEquals(drivers.map { it.name }, supportedProbes(drivers))
        assertTrue("Thermomix Sensor" in supportedProbes(drivers))
    }

    @Test
    fun `nothing picked yet`() {
        var search = SearchState(bluetoothOn = true).scanStarted(clock.markNow())
        search = search.seen(listed(charger(madeUpAddress(1))))
        assertFalse(search.canContinue)
        assertEquals(search, search.pairing())

        search = search.choose(madeUpAddress(1).lowercase())
        assertTrue(search.canContinue)
        assertEquals(madeUpAddress(1), search.chosen)
    }

    @Test
    fun `a probe already saved cannot be picked, and keeps the search going`() {
        val saved = listOf(SavedProbe(THERMOMIX, madeUpAddress(1)))
        var search = SearchState(bluetoothOn = true).scanStarted(clock.markNow())
        search = search.seen(listed(charger(madeUpAddress(1)), saved = saved))
        assertEquals(listOf(true), search.probes.map { it.alreadySaved })

        assertEquals(search, search.choose(madeUpAddress(1)))
        clock += 60.seconds
        assertEquals(SearchPhase.SCANNING, search.tick(clock.markNow()).phase)
    }

    @Test
    fun `the dialog cancelled returns to the search, the pick kept`() {
        val address = madeUpAddress(1)
        val search = SearchState(bluetoothOn = true).scanStarted(clock.markNow())
            .seen(listed(charger(address))).choose(address).pairing()

        val back = search.cancelled()
        assertEquals(SearchPhase.PREPARING, back.phase)
        assertEquals(address, back.chosen)
        assertTrue(back.wantsScan)
        assertTrue(back.canContinue)
    }

    @Test
    fun `nothing found, then a new search`() {
        val address = madeUpAddress(1)
        val notFound = SearchState(bluetoothOn = true).scanStarted(clock.markNow())
            .seen(listed(charger(address))).choose(address).pairing().notFoundAgain()
        assertEquals(SearchPhase.NOTHING_FOUND, notFound.phase)
        assertFalse(notFound.wantsScan)
        assertFalse(notFound.canContinue)

        assertEquals(SearchState(bluetoothOn = true), notFound.retry())
        assertEquals(SearchPhase.NOTHING_FOUND, SearchState(bluetoothOn = true).scanFailed().phase)
    }

    @Test
    fun `bluetooth off stops the search, back on starts a new one`() {
        val search = SearchState(bluetoothOn = true).scanStarted(clock.markNow())
            .seen(listed(charger(madeUpAddress(1))))
        val off = search.bluetooth(false)
        assertFalse(off.wantsScan)
        assertEquals(emptyList(), off.probes)
        assertEquals(SearchState(bluetoothOn = true), off.bluetooth(true))
        assertEquals(search, search.bluetooth(true))
    }

    @Test
    fun `a search left in the background starts its time over`() {
        val scanning = SearchState(bluetoothOn = true).scanStarted(clock.markNow())
            .seen(listed(charger(madeUpAddress(1)))).choose(madeUpAddress(1))
        clock += 25.seconds
        val paused = scanning.paused()
        assertEquals(SearchPhase.PREPARING, paused.phase)
        assertNull(paused.progress(clock.markNow()))
        assertEquals(madeUpAddress(1), paused.chosen)
        assertTrue(paused.wantsScan)

        clock += 60.seconds
        assertEquals(SearchPhase.SCANNING, paused.scanStarted(clock.markNow()).tick(clock.markNow()).phase)
        val pairing = scanning.pairing()
        assertEquals(pairing, pairing.paused())
    }

    @Test
    fun `a pick that leaves the list is dropped`() {
        val search = SearchState(bluetoothOn = true).scanStarted(clock.markNow())
            .seen(listed(charger(madeUpAddress(1)))).choose(madeUpAddress(1))
        assertNull(search.seen(emptyList()).chosen)
    }

    @Test
    fun `the pick and D9 outlive the screen remade`() {
        val address = madeUpAddress(1)
        val picked = SearchState(bluetoothOn = true).scanStarted(clock.markNow())
            .seen(listed(charger(address), charger(madeUpAddress(2)))).choose(address)

        val restored = picked.restored(on = true, pairing = null)
        assertEquals(SearchPhase.PREPARING, restored.phase)
        assertFalse(restored.canContinue)
        val waiting = restored.seen(emptyList()).seen(listed(charger(madeUpAddress(2))))
        assertEquals(address, waiting.chosen)
        assertTrue(waiting.seen(listed(charger(madeUpAddress(2)), charger(address))).canContinue)

        val notFound = picked.pairing().notFoundAgain().restored(on = true, pairing = null)
        assertEquals(SearchPhase.NOTHING_FOUND, notFound.phase)
        assertEquals(SearchState(bluetoothOn = false), picked.restored(on = false, pairing = null))
        val probe = picked.chosenProbe!!
        assertEquals(SearchPhase.PAIRING, picked.pairing().restored(on = true, pairing = probe).phase)
    }

    @Test
    fun `permission cards`() {
        val both = listOf(PermissionCard.NEARBY_DEVICES, PermissionCard.NOTIFICATIONS)
        assertEquals(both, permissionCards(true, true, false))
        assertEquals(both, permissionCards(true, true, true))
        assertEquals(listOf(PermissionCard.NEARBY_DEVICES), permissionCards(true, false, false))
        assertEquals(listOf(PermissionCard.NOTIFICATIONS), permissionCards(false, true, false))
        assertEquals(emptyList(), permissionCards(false, true, true))
        assertEquals(emptyList(), permissionCards(false, false, false))
        assertEquals(WizardStep.PERMISSIONS, stepAfterWelcome(both))
        assertEquals(WizardStep.SEARCH, stepAfterWelcome(emptyList()))
    }

    @Test
    fun `after pairing, the battery hint only when battery-optimised, and no way back`() {
        assertEquals(WizardStep.BATTERY, stepAfterPaired(batteryOptimised = true))
        assertNull(stepAfterPaired(batteryOptimised = false))
        val searching = listOf(WizardStep.WELCOME, WizardStep.PERMISSIONS, WizardStep.SEARCH)
        assertEquals(listOf(WizardStep.WELCOME, WizardStep.PERMISSIONS), searching.back())
        assertEquals(listOf(WizardStep.BATTERY), searching.forward(WizardStep.PAIRED).forward(WizardStep.BATTERY))
        assertEquals(emptyList(), listOf(WizardStep.BATTERY).back())
    }

    @Test
    fun `a step already on top is not shown twice`() {
        val welcome = listOf(WizardStep.WELCOME)
        assertEquals(listOf(WizardStep.WELCOME, WizardStep.SEARCH), welcome.forward(WizardStep.SEARCH).forward(WizardStep.SEARCH))
        assertEquals(listOf(WizardStep.PAIRED), listOf(WizardStep.PAIRED).forward(WizardStep.PAIRED))
    }

    @Test
    fun `permissions granted twice replace A2 once`() {
        val granted = listOf(WizardStep.WELCOME, WizardStep.PERMISSIONS).permissionsGranted()
        assertEquals(listOf(WizardStep.WELCOME, WizardStep.SEARCH), granted)
        assertEquals(granted, granted.permissionsGranted())
        assertEquals(listOf(WizardStep.SEARCH), listOf(WizardStep.PERMISSIONS).permissionsGranted())
    }

    @Test
    fun `the association returned by the dialog comes first`() {
        val current = listOf(Association(1, madeUpAddress(1)), Association(4, madeUpAddress(1)), Association(9, madeUpAddress(2)))
        assertEquals(Association(7, madeUpAddress(1)), pairedAssociation(madeUpAddress(1), Association(7, madeUpAddress(1)), current))
        assertEquals(Association(4, madeUpAddress(1)), pairedAssociation(madeUpAddress(1), null, current))
        assertNull(pairedAssociation(madeUpAddress(3), null, current))
    }

    private fun listed(vararg sightings: ScanSighting, saved: List<SavedProbe> = emptyList()) =
        nearbyProbes(sightings.toList(), saved, drivers, ::claimant)

    private fun charger(address: String) =
        ScanSighting(address, null, rssi = -60, recordedAdvertisement(CHARGER, ScanMode.ACTIVE))

    private fun store(scope: CoroutineScope, associations: Associations) = SavedProbeStore(
        DataStoreFactory.create(SavedProbesSerializer, scope = scope, produceFile = { File(folder.root, "probes.json") }),
        associations,
    )
}
