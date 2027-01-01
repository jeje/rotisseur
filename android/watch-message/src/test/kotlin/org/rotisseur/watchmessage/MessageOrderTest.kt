// `watch-companion` › The phone relays its cooks: which message the watch keeps, on deterministic
// clocks.
package org.rotisseur.watchmessage

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class MessageOrderTest {
    private val cook = WatchCook(
        state = WatchState.Ongoing(
            coreCelsius = 52,
            targetCelsius = 65,
            line = WatchLine.About(minutes = 15),
            progress = null,
            chip = null,
            ambientCelsius = null,
            elapsedMinutes = 21,
        ),
    )
    private val nothing = emptyList<WatchCook>()

    @Test
    fun `within a run, the sequence decides`() {
        val run = RelayRun(run = 7)
        val first = run.message(sentAtMillis = 1_798_000_000_000, cooks = listOf(cook))
        // The phone's clock went back between two messages.
        val second = run.message(sentAtMillis = 1_797_999_000_000, cooks = nothing)
        assertTrue(second.isNewerThan(first))
        assertFalse(first.isNewerThan(second))
        // The same message twice is not newer.
        assertFalse(second.isNewerThan(second))
    }

    @Test
    fun `a new run is heard although its sequence starts again`() {
        val before = RelayRun(run = 7)
        repeat(50) { before.message(sentAtMillis = 1_798_000_000_000 + it, cooks = listOf(cook)) }
        val last = before.message(sentAtMillis = 1_798_000_030_000, cooks = listOf(cook))
        // The phone's process restarted: a new run, from 1.
        val restarted = RelayRun(run = 8).message(sentAtMillis = 1_798_000_040_000, cooks = listOf(cook))
        assertEquals(1, restarted.sequence)
        assertTrue(restarted.isNewerThan(last))
        // A message of the old run, delivered late, is dropped.
        val late = before.message(sentAtMillis = 1_798_000_035_000, cooks = nothing)
        assertFalse(late.isNewerThan(restarted))
    }

    @Test
    fun `a phone that numbers nothing is ordered by its clock`() {
        val older = WatchCooks(sentAtMillis = 1_798_000_000_000, cooks = listOf(cook))
        val newer = WatchCooks(sentAtMillis = 1_798_000_030_000, cooks = listOf(cook))
        assertTrue(newer.isNewerThan(older))
        assertFalse(older.isNewerThan(newer))
        // Its numbered successor, after an update, is heard by its clock.
        val updated = RelayRun(run = 7).message(sentAtMillis = 1_798_000_060_000, cooks = nothing)
        assertTrue(updated.isNewerThan(newer))
    }

    @Test
    fun `the watch keeps the newer message, or any once what it holds is stale`() {
        val run = RelayRun(run = 7)
        val held = run.message(sentAtMillis = 1_798_000_000_000, cooks = listOf(cook))
        val later = run.message(sentAtMillis = 1_798_000_030_000, cooks = listOf(cook))
        val receivedAt = 1_798_000_000_500L
        assertTrue(keeps(held = null, heldAtMillis = 0, incoming = held, nowMillis = receivedAt))
        assertTrue(keeps(held, receivedAt, later, nowMillis = receivedAt + 30_000))
        assertFalse(keeps(later, receivedAt, held, nowMillis = receivedAt + 30_000))
        // A phone whose clock went back across a restart: heard once what the watch holds is stale.
        val restarted = RelayRun(run = 8).message(sentAtMillis = 1_797_000_000_000, cooks = nothing)
        assertFalse(keeps(later, receivedAt, restarted, nowMillis = receivedAt + 60_000))
        assertTrue(keeps(later, receivedAt, restarted, nowMillis = receivedAt + STALE_AFTER_MILLIS))
    }

    @Test
    fun `no run is 0`() {
        assertFailsWith<IllegalArgumentException> { RelayRun(run = 0) }
        repeat(100) { assertTrue(RelayRun().message(sentAtMillis = 0, cooks = nothing).run != 0L) }
    }
}
