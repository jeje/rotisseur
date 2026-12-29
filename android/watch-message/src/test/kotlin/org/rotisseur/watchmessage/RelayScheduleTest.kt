// `watch-companion` › When the phone sends, on a deterministic clock.
package org.rotisseur.watchmessage

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class RelayScheduleTest {
    private fun cook(core: Int) = WatchCook(
        state = WatchState.Ongoing(
            coreCelsius = core,
            targetCelsius = 65,
            line = WatchLine.Estimating(elapsedMinutes = 3),
            progress = null,
            chip = null,
            ambientCelsius = null,
            elapsedMinutes = 3,
        ),
    )

    @Test
    fun `nothing changes`() {
        val schedule = RelaySchedule()
        val cooks = listOf(cook(41))
        assertTrue(schedule.shouldSend(cooks, nowMillis = 0))
        assertEquals(30_000, schedule.untilDue(nowMillis = 0))
        // The same values each second: nothing before 30 seconds.
        for (now in 1_000L..29_000L step 1_000) assertFalse(schedule.shouldSend(cooks, now), "at $now")
        assertEquals(1_000, schedule.untilDue(nowMillis = 29_000))
        assertTrue(schedule.shouldSend(cooks, nowMillis = 30_000))
        assertFalse(schedule.shouldSend(cooks, nowMillis = 31_000))
    }

    @Test
    fun `a change is sent at once`() {
        val schedule = RelaySchedule()
        assertTrue(schedule.shouldSend(listOf(cook(41)), nowMillis = 0))
        assertTrue(schedule.shouldSend(listOf(cook(42)), nowMillis = 1_000))
        // The heartbeat counts from the last send.
        assertFalse(schedule.shouldSend(listOf(cook(42)), nowMillis = 30_000))
        assertTrue(schedule.shouldSend(listOf(cook(42)), nowMillis = 31_000))
    }

    @Test
    fun `monitoring ends`() {
        val schedule = RelaySchedule()
        assertTrue(schedule.shouldSend(listOf(cook(41)), nowMillis = 0))
        // The last cook ends: "nothing followed" once, then nothing.
        assertTrue(schedule.shouldSend(emptyList(), nowMillis = 5_000))
        assertNull(schedule.untilDue(nowMillis = 5_000))
        assertFalse(schedule.shouldSend(emptyList(), nowMillis = 6_000))
        assertFalse(schedule.shouldSend(emptyList(), nowMillis = 600_000))
        // Until a cook is followed again.
        assertTrue(schedule.shouldSend(listOf(cook(20)), nowMillis = 700_000))
    }

    @Test
    fun `the watch app opens`() {
        val schedule = RelaySchedule()
        val cooks = listOf(cook(41))
        assertTrue(schedule.shouldSend(cooks, nowMillis = 0))
        assertFalse(schedule.shouldSend(cooks, nowMillis = 1_000))
        // A watch asks: sent at once, whether something changed or not.
        assertTrue(schedule.shouldSend(cooks, nowMillis = 2_000, requested = true))
        // With no cook too.
        assertTrue(schedule.shouldSend(emptyList(), nowMillis = 3_000))
        assertTrue(schedule.shouldSend(emptyList(), nowMillis = 4_000, requested = true))
    }

    @Test
    fun `the first answer tells a watch that nothing is followed`() {
        val schedule = RelaySchedule()
        // Due at once, cook or not.
        assertEquals(0, schedule.untilDue(nowMillis = 0))
        assertTrue(schedule.shouldSend(emptyList(), nowMillis = 0))
        assertFalse(schedule.shouldSend(emptyList(), nowMillis = 1_000))
    }

    @Test
    fun `the phone's process restarts in the middle of a cook`() {
        // Probes to restore: no "nothing followed" until they come back.
        val schedule = RelaySchedule(restoringUntilMillis = 10_000)
        assertFalse(schedule.shouldSend(emptyList(), nowMillis = 0))
        assertEquals(10_000, schedule.untilDue(nowMillis = 0))
        // A watch asking meanwhile waits too.
        assertFalse(schedule.shouldSend(emptyList(), nowMillis = 1_000, requested = true))
        // The cook comes back: sent at once, then as usual.
        assertTrue(schedule.shouldSend(listOf(cook(52)), nowMillis = 2_000))
        assertEquals(30_000, schedule.untilDue(nowMillis = 2_000))
        assertTrue(schedule.shouldSend(emptyList(), nowMillis = 3_000))
        assertFalse(schedule.shouldSend(emptyList(), nowMillis = 4_000))
    }

    @Test
    fun `the probes to restore never come back`() {
        val schedule = RelaySchedule(restoringUntilMillis = 10_000)
        assertFalse(schedule.shouldSend(emptyList(), nowMillis = 9_999))
        assertEquals(1, schedule.untilDue(nowMillis = 9_999))
        // The restoring ends: "nothing followed", once.
        assertTrue(schedule.shouldSend(emptyList(), nowMillis = 10_000))
        assertNull(schedule.untilDue(nowMillis = 10_000))
        assertFalse(schedule.shouldSend(emptyList(), nowMillis = 11_000))
    }
}
