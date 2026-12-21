// `probe-pairing` › List of saved probes, Presence of saved probes: the list's rows, the presence
// they show, and the scan that keeps it current, on the virtual clock of the coroutine tests.
package org.rotisseur.pairing

import androidx.datastore.core.DataStore
import androidx.datastore.core.DataStoreFactory
import java.io.File
import java.io.IOException
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneOffset
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.rules.TemporaryFolder
import uniffi.rotisseur_uniffi.Presence
import uniffi.rotisseur_uniffi.probeLabels

/** 2026-12-22 10:00 UTC, on the wall clock: the time T of the scenarios. */
private const val T = 1_797_933_600_000L

private val UTC = ZoneOffset.UTC

class ProbeListTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val probe = SavedProbe(THERMOMIX, madeUpAddress(1), associationId = 1)
    private val other = SavedProbe(THERMOMIX, madeUpAddress(2), associationId = 2)

    @Test
    fun `two probes of the same type`() {
        val rows = savedProbeRows(listOf(probe, other), T, UTC)

        assertEquals(probeLabels(listOf(THERMOMIX, THERMOMIX)), rows.map { it.label })
        assertEquals(2, rows.map { it.label }.toSet().size, "the labels are numbered apart")
        assertEquals(listOf(probe, other), rows.map { it.probe })
    }

    @Test
    fun `last probe forgotten`() = runTest {
        val store = SavedProbeStore(dataStore(backgroundScope), FakeAssociations(Association(1, probe.address)))
        store.save(probe)

        store.forget(probe)

        assertEquals(emptyList(), savedProbeRows(store.probes, wallClock(), { UTC }).first())
        assertEquals(FirstScreen.WIZARD, firstScreen(store.probes.first()), "the wizard shows at the next start only")
    }

    @Test
    fun `saved probe heard by the list's scan`() = runTest {
        val store = SavedProbeStore(dataStore(backgroundScope), FakeAssociations())
        store.save(probe.copy(lastSeenMillis = T))
        val air = MutableSharedFlow<ScanSighting>()
        val clock = wallClock()
        backgroundScope.launch {
            store.recordSightings(restartedScan(ScanStarts(testScheduler.timeSource)) { air }, clock)
        }

        testScheduler.advanceTimeBy(10.minutes)
        testScheduler.runCurrent()
        air.emit(sighting(probe.address))
        air.emit(sighting(madeUpAddress(9)))
        testScheduler.runCurrent()

        val saved = store.probes.first()
        assertEquals(listOf(T + 10.minutes.inWholeMilliseconds), saved.map { it.lastSeenMillis })
        assertEquals(LastSeen.Nearby, savedProbeRows(saved, clock(), UTC).single().lastSeen)
    }

    @Test
    fun `list's scan restarted`() = runTest {
        val events = mutableListOf<String>()
        val start = testScheduler.timeSource.markNow()
        val scan = {
            flow<ScanSighting> {
                events += "start at ${start.elapsedNow().inWholeMinutes}"
                try {
                    awaitCancellation()
                } finally {
                    events += "stop at ${start.elapsedNow().inWholeMinutes}"
                }
            }
        }
        backgroundScope.launch { restartedScan(ScanStarts(testScheduler.timeSource), scan = scan).collect() }

        testScheduler.advanceTimeBy(8.minutes)
        testScheduler.runCurrent()

        assertEquals(
            listOf("start at 0", "stop at 4", "start at 4", "stop at 8", "start at 8"),
            events,
        )
    }

    @Test
    fun `list's scan refused by Android`() = runTest {
        val events = mutableListOf<String>()
        val start = testScheduler.timeSource.markNow()
        var refusals = 3
        val scan = {
            flow<ScanSighting> {
                val at = start.elapsedNow().inWholeSeconds
                if (refusals-- > 0) {
                    events += "refused at $at"
                    throw Refused()
                }
                events += "start at $at"
                awaitCancellation()
            }
        }
        backgroundScope.launch {
            restartedScan(ScanStarts(testScheduler.timeSource), { it is Refused }, { events += "failures $it" }, scan = scan)
                .collect()
        }

        testScheduler.advanceTimeBy(2.minutes)
        testScheduler.runCurrent()

        assertEquals(
            listOf(
                "refused at 0", "failures 1",
                "refused at 10", "failures 2",
                "refused at 40", "failures 3",
                "start at 100", "failures 0",
            ),
            events,
        )
    }

    @Test
    fun `failures in a row before the list's scan started again`() = runTest {
        val events = mutableListOf<String>()
        val start = testScheduler.timeSource.markNow()
        var refusals = 1
        val scan = {
            flow<ScanSighting> {
                val at = start.elapsedNow().inWholeSeconds
                if (refusals-- > 0) {
                    events += "refused at $at"
                    throw Refused()
                }
                events += "start at $at"
                awaitCancellation()
            }
        }
        backgroundScope.launch {
            restartedScan(ScanStarts(testScheduler.timeSource), { it is Refused }, { events += "failures $it" }, failedSoFar = 2, scan = scan)
                .collect()
        }

        testScheduler.advanceTimeBy(2.minutes)
        testScheduler.runCurrent()

        assertEquals(listOf("refused at 0", "failures 3", "start at 60", "failures 0"), events)
    }

    @Test
    fun `a sighting the file cannot record is skipped`() = runTest {
        val saved = SavedProbes(listOf(probe))
        val full = object : DataStore<SavedProbes> {
            override val data = flowOf(saved)

            override suspend fun updateData(transform: suspend (t: SavedProbes) -> SavedProbes): SavedProbes =
                throw IOException("No space left on device")
        }
        val store = SavedProbeStore(full, FakeAssociations())

        store.recordSightings(flowOf(sighting(probe.address), sighting(probe.address)), wallClock())

        assertEquals(listOf(probe), store.probes.first())
    }

    @Test
    fun `an error other than a refusal ends the list's scan`() = runTest {
        val error = assertFailsWith<IllegalStateException> {
            restartedScan<ScanSighting>(ScanStarts(testScheduler.timeSource), { it is Refused }) {
                flow { error("not a refusal") }
            }.collect()
        }
        assertEquals("not a refusal", error.message)
    }

    @Test
    fun `what stops the list's scan`() {
        val request = PermissionRoute.REQUEST
        assertNull(listScanBlock(false, request, bluetoothOn = true, failures = 1))
        assertEquals(ListScanBlock.SEARCH_INTERRUPTED, listScanBlock(false, request, true, SCAN_FAILURES_SHOWN))
        assertEquals(ListScanBlock.BLUETOOTH_OFF, listScanBlock(false, request, false, SCAN_FAILURES_SHOWN))
        assertEquals(ListScanBlock.NEARBY_REFUSED, listScanBlock(true, request, false, 0))
        assertEquals(ListScanBlock.NEARBY_REFUSED_FOR_GOOD, listScanBlock(true, PermissionRoute.SETTINGS, false, 0))
    }

    @Test
    fun `a probe the list cannot hear is not said to be nearby`() {
        val row = SavedProbeRow(probe, "Thermomix Sensor", LastSeen.Nearby)
        assertEquals(LastSeen.MinutesAgo(1), row.unheard().lastSeen)
        assertEquals(LastSeen.MinutesAgo(5), row.copy(lastSeen = LastSeen.MinutesAgo(5)).unheard().lastSeen)
        assertNull(row.copy(lastSeen = null).unheard().lastSeen)
    }

    @Test
    fun `a nearby probe turns to its last-seen time once no longer heard`() = runTest {
        val store = SavedProbeStore(dataStore(backgroundScope), FakeAssociations())
        store.save(probe)
        val clock = wallClock()
        store.heard(probe.address, clock())
        val shown = mutableListOf<List<SavedProbeRow>>()
        backgroundScope.launch { savedProbeRows(store.probes, clock, { UTC }).toList(shown) }

        testScheduler.advanceTimeBy(29.seconds)
        testScheduler.runCurrent()
        assertEquals(LastSeen.Nearby, shown.last().single().lastSeen)

        testScheduler.advanceTimeBy(1.seconds)
        testScheduler.runCurrent()
        assertEquals(LastSeen.MinutesAgo(1), shown.last().single().lastSeen)

        testScheduler.advanceTimeBy(2.minutes)
        testScheduler.runCurrent()
        assertEquals(LastSeen.MinutesAgo(2), shown.last().single().lastSeen)
        assertEquals(3, shown.size, "a row shows again only when its presence changes")
    }

    @Test
    fun `a probe never heard shows no presence`() {
        assertNull(savedProbeRows(listOf(probe), T, UTC).single().lastSeen)
    }

    @Test
    fun `last-seen times as the list words them`() {
        fun at(iso: String) = Presence.Away(LocalDateTime.parse(iso).toInstant(UTC).toEpochMilli().toULong())

        assertEquals(LastSeen.MinutesAgo(2), lastSeen(at("2026-12-22T09:58:00"), T, UTC))
        assertEquals(LastSeen.MinutesAgo(59), lastSeen(at("2026-12-22T09:00:01"), T, UTC))
        assertEquals(LastSeen.Today(LocalTime.of(9, 0)), lastSeen(at("2026-12-22T09:00:00"), T, UTC))
        assertEquals(LastSeen.Yesterday(LocalTime.of(20, 14)), lastSeen(at("2026-12-21T20:14:00"), T, UTC))
        assertEquals(
            LastSeen.Earlier(LocalDateTime.parse("2026-12-20T23:59:00")),
            lastSeen(at("2026-12-20T23:59:00"), T, UTC),
        )
        // A time after now, once the clock was set back, shows as it is.
        assertEquals(
            LastSeen.Earlier(LocalDateTime.parse("2026-12-22T10:05:00")),
            lastSeen(at("2026-12-22T10:05:00"), T, UTC),
        )
        // The day changes with the phone's time zone.
        assertEquals(LastSeen.Yesterday(LocalTime.of(20, 0)), lastSeen(at("2026-12-21T20:00:00"), T, UTC))
        assertEquals(LastSeen.Today(LocalTime.of(9, 0)), lastSeen(at("2026-12-21T20:00:00"), T, ZoneOffset.ofHours(-11)))
        assertEquals(LastSeen.Nearby, lastSeen(Presence.Nearby, T, UTC))
        assertNull(lastSeen(Presence.Unseen, T, UTC))
    }

    @Test
    fun `a sighting moves the last-seen time once it is old enough`() = runTest {
        val store = SavedProbeStore(dataStore(backgroundScope), FakeAssociations())
        store.save(probe)

        store.heard(probe.address.lowercase(), T)
        store.heard(probe.address, T + 4_999)
        assertEquals(T, store.probes.first().single().lastSeenMillis)

        store.heard(probe.address, T + 5_000)
        assertEquals(T + 5_000, store.probes.first().single().lastSeenMillis)

        // The clock was set back.
        store.heard(probe.address, T - 60_000)
        assertEquals(T - 60_000, store.probes.first().single().lastSeenMillis)

        store.heard(madeUpAddress(9), T + 60_000)
        assertEquals(listOf(probe.copy(lastSeenMillis = T - 60_000)), store.probes.first())
    }

    private class Refused : Exception("Android refused the scan")

    /** The wall clock: T now, then moving with the test's virtual time. */
    private fun TestScope.wallClock(): () -> Long {
        val start = testScheduler.timeSource.markNow()
        return { T + start.elapsedNow().inWholeMilliseconds }
    }

    private fun sighting(address: String) =
        ScanSighting(address, AddressType.PUBLIC, rssi = -60, advertisement = recordedAdvertisement(CHARGER, ScanMode.PASSIVE))

    private fun dataStore(scope: CoroutineScope) =
        DataStoreFactory.create(SavedProbesSerializer, scope = scope, produceFile = { File(folder.root, "probes.json") })
}
