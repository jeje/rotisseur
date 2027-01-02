// The list of saved probes, without Android: its rows, each probe's presence as the core infers
// it, and the scan that keeps the last-seen times current, restarted before Android slows it
// down, tried again soon when Android refuses it, and what stops it, which the list's banner says
// (`probe-pairing` › List of saved probes, Presence of saved probes, List that cannot scan;
// docs/UX.md B, D1, D2, D2b, D10).
package org.rotisseur.pairing

import java.io.IOException
import java.time.Instant
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import kotlin.time.Duration
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import uniffi.rotisseur_uniffi.Presence

/**
 * How long the list's scan lasts before the app stops it and starts it again. Android turns a
 * scan that lasts longer than its scan timeout, 5 minutes on Android 14 and 15, into an
 * opportunistic one, which hears a probe only when another app scans (AOSP,
 * `ScanManager.SCAN_TIMEOUT_MS`): a probe in reach would then blink to its last-seen time.
 */
val LIST_SCAN_RESTART: Duration = 4.minutes

/**
 * How often the list looks at the clock again: a probe no longer heard turns from nearby to its
 * last-seen time within this long, and "2 min ago" to "3 min ago".
 */
val PRESENCE_REFRESH: Duration = 1.seconds

/**
 * How old a saved last-seen time must be before a new sighting replaces it. A probe advertises
 * several times a second; writing the file at each would wear the flash for nothing, since the
 * core's nearby window is 30 seconds and the list shows minutes.
 */
val LAST_SEEN_RESOLUTION: Duration = 5.seconds

/**
 * How long the list waits before starting again a scan that Android refused: 10 seconds after the
 * first failure, 30 after the second, then a minute after each, rather than [LIST_SCAN_RESTART].
 */
val SCAN_RETRIES: List<Duration> = listOf(10.seconds, 30.seconds, 1.minutes)

/**
 * How long a scan must run without Android refusing it for the list to count it as running.
 * Android refuses a scan as it starts.
 */
val SCAN_SETTLED: Duration = 2.seconds

/**
 * Failed starts in a row after which the list says that its search is interrupted: one failure,
 * soon tried again, stays quiet.
 */
const val SCAN_FAILURES_SHOWN: Int = 2

/** Why the list cannot hear its probes, as its banner says, from the most pressing. */
enum class ListScanBlock {
    /** Nearby devices is missing, and Android can still ask for it (docs/UX.md D2). */
    NEARBY_REFUSED,

    /** Nearby devices is missing, and only the app's settings can give it (D2b). */
    NEARBY_REFUSED_FOR_GOOD,

    /** Bluetooth is off (D1). */
    BLUETOOTH_OFF,

    /** Android refused the scan [SCAN_FAILURES_SHOWN] times in a row. */
    SEARCH_INTERRUPTED,
}

/**
 * What stops the list's scan, or null when it runs. The missing permission comes first: without
 * it, the app can neither scan nor ask Android to turn Bluetooth on. [route] says where to lead
 * the person for the missing permission; [failures] counts the scan's failed starts in a row.
 */
fun listScanBlock(nearbyDevicesMissing: Boolean, route: PermissionRoute, bluetoothOn: Boolean, failures: Int): ListScanBlock? =
    when {
        nearbyDevicesMissing && route == PermissionRoute.SETTINGS -> ListScanBlock.NEARBY_REFUSED_FOR_GOOD
        nearbyDevicesMissing -> ListScanBlock.NEARBY_REFUSED
        !bluetoothOn -> ListScanBlock.BLUETOOTH_OFF
        failures >= SCAN_FAILURES_SHOWN -> ListScanBlock.SEARCH_INTERRUPTED
        else -> null
    }

/** When the list last heard a probe, as docs/UX.md B words it. */
sealed interface LastSeen {
    /** Heard within the core's nearby window. */
    data object Nearby : LastSeen

    /** Heard [minutes] ago, from 1 to 59: "Last seen 2 min ago". */
    data class MinutesAgo(val minutes: Int) : LastSeen

    /** Heard an hour ago or more, earlier today, at [at]. */
    data class Today(val at: LocalTime) : LastSeen

    /** Heard yesterday, at [at]: "Last seen yesterday 20:14". */
    data class Yesterday(val at: LocalTime) : LastSeen

    /** Heard before yesterday, or at a time after now, after the clock was set back. */
    data class Earlier(val at: LocalDateTime) : LastSeen
}

/**
 * How the list words [presence] at [nowMillis] on the wall clock, in [zone]: null for a probe never
 * heard, which shows no presence line.
 */
fun lastSeen(presence: Presence, nowMillis: Long, zone: ZoneId): LastSeen? = when (presence) {
    is Presence.Nearby -> LastSeen.Nearby
    is Presence.Unseen -> null
    is Presence.Away -> {
        val lastSeenMillis = presence.lastSeenUnixMillis.coerceAtMost(Long.MAX_VALUE.toULong()).toLong()
        val elapsed = nowMillis - lastSeenMillis
        if (elapsed in 0 until 1.hours.inWholeMilliseconds) {
            LastSeen.MinutesAgo((elapsed / 1.minutes.inWholeMilliseconds).toInt().coerceAtLeast(1))
        } else {
            val then = LocalDateTime.ofInstant(Instant.ofEpochMilli(lastSeenMillis), zone)
            val today = LocalDateTime.ofInstant(Instant.ofEpochMilli(nowMillis), zone).toLocalDate()
            when {
                elapsed < 0 -> LastSeen.Earlier(then)
                then.toLocalDate() == today -> LastSeen.Today(then.toLocalTime())
                then.toLocalDate() == today.minusDays(1) -> LastSeen.Yesterday(then.toLocalTime())
                else -> LastSeen.Earlier(then)
            }
        }
    }
}

/** One row of the list: a saved probe, its probe label, and when the list last heard it. */
data class SavedProbeRow(val probe: SavedProbe, val label: String, val lastSeen: LastSeen?) {
    /**
     * This row while the list cannot scan: a probe it no longer hears is not said to be nearby,
     * and shows the last-seen time it reaches once the core's nearby window is over.
     */
    fun unheard(): SavedProbeRow = if (lastSeen == LastSeen.Nearby) copy(lastSeen = LastSeen.MinutesAgo(1)) else this
}

/**
 * The list's rows for the [saved] probes at [nowMillis] on the wall clock, in [zone]: in the order
 * they were paired, under the core's probe labels, numbered when two share a driver. No row says
 * that no probe is saved, which the list shows as such (docs/UX.md B1).
 */
fun savedProbeRows(saved: List<SavedProbe>, nowMillis: Long, zone: ZoneId): List<SavedProbeRow> =
    saved.zip(savedProbeLabels(saved)) { probe, label ->
        SavedProbeRow(probe, label, lastSeen(probe.presence(nowMillis), nowMillis, zone))
    }

/**
 * The list's rows as [saved] and the clock move: again when a probe is saved, forgotten or heard,
 * and when the clock moves a row's presence, looked at every [PRESENCE_REFRESH]. [wallClock] gives
 * the wall clock in milliseconds since the epoch, [zone] the phone's time zone.
 */
fun savedProbeRows(saved: Flow<List<SavedProbe>>, wallClock: () -> Long, zone: () -> ZoneId): Flow<List<SavedProbeRow>> =
    combine(saved, presenceTicks()) { probes, _ -> savedProbeRows(probes, wallClock(), zone()) }.distinctUntilChanged()

/** A turn every [PRESENCE_REFRESH], the first one at once. */
internal fun presenceTicks(): Flow<Unit> = flow {
    while (true) {
        emit(Unit)
        delay(PRESENCE_REFRESH)
    }
}

/**
 * The results of [scan], started again every [LIST_SCAN_RESTART]: each scan is stopped, by
 * cancelling its flow, then the next one starts once [scanStarts] allows it. It never completes;
 * a scan that ends on its own starts again at the next turn. A scan that fails with an error for
 * which [isFailure] holds, Android refusing it, starts again sooner, after [SCAN_RETRIES];
 * [onFailures] hears the failed starts in a row, counted from [failedSoFar], the failed starts in
 * a row before this flow, and 0 once a scan has run for [SCAN_SETTLED]. Any other error ends the
 * flow.
 */
fun <T> restartedScan(
    scanStarts: ScanStarts,
    isFailure: (Throwable) -> Boolean = { false },
    onFailures: (Int) -> Unit = {},
    failedSoFar: Int = 0,
    scan: () -> Flow<T>,
): Flow<T> = flow {
    var failures = failedSoFar
    fun failures(count: Int) {
        if (count != failures) {
            failures = count
            onFailures(count)
        }
    }
    while (true) {
        delay(scanStarts.reserve())
        val ended = try {
            coroutineScope {
                val settled = launch {
                    delay(SCAN_SETTLED)
                    failures(0)
                }
                val ended = withTimeoutOrNull(LIST_SCAN_RESTART) { emitAll(scan()) } != null
                settled.cancel()
                ended
            }
        } catch (error: Exception) {
            if (!isFailure(error)) throw error
            failures(failures + 1)
            delay(SCAN_RETRIES[(failures - 1).coerceAtMost(SCAN_RETRIES.lastIndex)])
            continue
        }
        if (ended) delay(LIST_SCAN_RESTART)
    }
}

/**
 * Records in this store each saved probe that [sightings] hear, at the time [wallClock] gives,
 * in milliseconds since the epoch. Sightings of other devices are ignored, and so is a sighting
 * the file cannot record, full or unreadable: the scan goes on, and the next sighting tries
 * again. Returns only once [sightings] complete.
 */
suspend fun SavedProbeStore.recordSightings(sightings: Flow<ScanSighting>, wallClock: () -> Long) {
    sightings.collect {
        try {
            heard(it.address, wallClock())
        } catch (_: IOException) {
            // Only the last-seen time is lost; the probe is not dropped.
        }
    }
}
