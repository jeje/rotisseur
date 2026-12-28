// The `cook-monitoring` scenarios on a JDK, replaying the probe recordings on a test clock.
package org.rotisseur.monitoring

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import uniffi.rotisseur_uniffi.CookEvent
import uniffi.rotisseur_uniffi.ScanSignalLevel

class CookMonitorTest {
    /** The stages a replay went through, each once, in order. */
    private fun stages(path: String): List<String> {
        val stages = mutableListOf<String>()
        CookMonitor(SENSOR).use { monitoring ->
            val lines = recording(path)
            val player = Player(monitoring, lines.first().atMillis)
            for (line in lines) {
                player.play(line)
                val stage = player.state().stage::class.simpleName!!
                if (stages.lastOrNull() != stage) stages += stage
            }
        }
        return stages
    }

    @Test
    fun `phone locked during a cook - every estimate update reaches the screen`() {
        CookMonitor(SENSOR).use { monitoring ->
            val lines = recording(COOK)
            val player = Player(monitoring, lines.first().atMillis)
            var updates = 0
            var previous: MonitorState? = null
            for (line in lines) {
                player.play(line)
                if (line.name != "EstimatorCookStatus") continue
                val state = player.state()
                val stage = state.stage
                if (stage is CookStage.Countdown) {
                    assertEquals(line.atMillis + stage.remainingSeconds * 1000, stage.endsAtMillis)
                }
                if (state != previous) updates++
                previous = state
            }
            assertTrue(updates > 100, "$updates updates")
        }
        val seen = stages(COOK)
        val expected = listOf("NotStarted", "Estimating", "About", "Countdown", "TargetReached", "Ended")
        assertEquals(expected, seen.filter { it in expected }.distinct(), "$seen")
        assertEquals(expected.map(seen::indexOf), expected.map(seen::indexOf).sorted(), "$seen")
    }

    @Test
    fun `charger briefly out of range - reconnects without any action`() {
        CookMonitor(SENSOR).use { monitoring ->
            val lines = recording(COOK)
            val player = Player(monitoring, lines.first().atMillis)
            val lossAt = 1_000_000L
            val backAt = lossAt + 120_000
            lines.filter { it.atMillis < lossAt }.forEach(player::play)
            val before = player.state()
            assertEquals(LinkView.Heard, before.link)

            player.advance(lossAt)
            assertEquals(NextStep.Reconnect, monitoring.disconnected(lossAt))
            val waiting = player.state().link
            assertIs<LinkView.Unheard>(waiting)
            assertEquals(before.values, player.state().values, "the last values stay")

            player.advance(backAt)
            assertEquals(listOf(CookEvent.ProbeLost), player.raised.filter { it == CookEvent.ProbeLost })
            assertIs<LinkView.Lost>(player.state().link)
            assertEquals(waiting.lastHeardMillis, (player.state().link as LinkView.Lost).lastHeardMillis)

            monitoring.connected(backAt)
            val after = lines.filter { it.atMillis >= backAt }
            player.play(after.first { it.name == "ProbeTemp" })
            assertTrue(CookEvent.ProbeFound in player.raised)
            assertEquals(LinkView.Heard, player.state().link)
            after.dropWhile { it.name != "ProbeTemp" }.drop(1).forEach(player::play)
            assertEquals(Ending.DOCKED, monitoring.ended)
        }
    }

    @Test
    fun `probe out of reach with the connection open - waits, then hears it again`() {
        CookMonitor(SENSOR).use { monitoring ->
            val lines = recording(OUT_OF_REACH)
            val player = Player(monitoring, lines.first().atMillis)
            val links = mutableListOf<String>()
            for (line in lines) {
                player.play(line)
                val link = player.state().link::class.simpleName!!
                if (links.lastOrNull() != link) links += link
            }
            assertTrue(links.containsAll(listOf("Heard", "Unheard")), "$links")
            assertTrue(links.indexOf("Heard") < links.lastIndexOf("Heard") || links.last() == "Docked", "$links")
            assertTrue(player.steps.none { it == NextStep.Reconnect }, "${player.steps}")
        }
    }

    @Test
    fun `connection refused - explains the charger's slots, and the person tries again`() {
        CookMonitor(SENSOR).use { monitoring ->
            assertEquals(NextStep.WaitForPerson, monitoring.connectionFailed(1_000, chargerAdvertising = true))
            assertEquals(LinkView.Busy, monitoring.state(1_000).link)
            assertEquals(LinkView.Busy, monitoring.state(120_000).link, "D8 stays until the person acts")
            assertEquals(NextStep.Reconnect, monitoring.retry())
            assertIs<LinkView.Unheard>(monitoring.state(121_000).link)
            assertEquals(NextStep.Reconnect, monitoring.connectionFailed(130_000, chargerAdvertising = false))
            assertIs<LinkView.Unheard>(monitoring.state(130_000).link)
        }
    }

    @Test
    fun `probe back in its charger - monitoring ends quietly`() {
        for (path in listOf(COOK, DESK, OUT_OF_REACH)) {
            CookMonitor(SENSOR).use { monitoring ->
                val lines = recording(path)
                val player = Player(monitoring, lines.first().atMillis)
                lines.forEach(player::play)
                assertEquals<List<NextStep>>(listOf(NextStep.End(Ending.DOCKED)), player.steps, path)
                assertEquals(Ending.DOCKED, monitoring.ended, path)
                assertEquals(LinkView.Docked, player.state().link, path)
                player.advance(player.now + 300_000)
                assertFalse(CookEvent.ProbeLost in player.raised, path)
            }
        }
    }

    @Test
    fun `probe docked while the connection is set up - monitoring ends quietly`() {
        for (advertising in listOf(false, true)) {
            CookMonitor(SENSOR).use { monitoring ->
                val lines = recording(COOK).filter { it.name != null }
                val player = Player(monitoring, lines.first().atMillis)
                lines.forEach(player::play)
                val step = monitoring.connectionFailed(player.now, chargerAdvertising = advertising)
                assertEquals<NextStep>(NextStep.End(Ending.DOCKED), step, "advertising: $advertising")
                assertEquals(LinkView.Docked, player.state().link)
            }
        }
    }

    @Test
    fun `calls that come after monitoring is closed do nothing`() {
        val monitoring = CookMonitor(SENSOR)
        val line = recording(COOK).first { it.characteristic != null }
        monitoring.close()

        monitoring.connected(line.atMillis)
        assertTrue(monitoring.frame(checkNotNull(line.characteristic), line.value, line.atMillis).isEmpty())
        assertEquals<NextStep>(NextStep.End(Ending.STOPPED), monitoring.disconnected(line.atMillis))
        assertEquals<NextStep>(NextStep.End(Ending.STOPPED), monitoring.connectionFailed(line.atMillis, true))
        assertTrue(monitoring.tick(line.atMillis).isEmpty())
    }

    @Test
    fun `target reached - got it keeps monitoring`() {
        CookMonitor(SENSOR).use { monitoring ->
            val lines = recording(COOK)
            val player = Player(monitoring, lines.first().atMillis)
            val reached = lines.indexOfFirst {
                player.play(it)
                player.state().stage is CookStage.TargetReached
            }
            val stage = assertIs<CookStage.TargetReached>(player.state().stage)
            assertEquals(1594L, stage.timeToTargetSeconds)
            assertFalse(stage.acknowledged)
            monitoring.acknowledge()
            assertEquals(CookStage.TargetReached(1594, acknowledged = true), player.state().stage)
            assertNull(monitoring.ended)
            lines.drop(reached + 1).forEach(player::play)
            val ended = assertIs<CookStage.Ended>(player.state().stage)
            assertEquals(65f, ended.summary.targetCelsius)
            assertTrue(ended.summary.targetReached)
        }
    }

    @Test
    fun `progress starts from the core at the start of cooking`() {
        CookMonitor(SENSOR).use { monitoring ->
            val lines = recording(COOK)
            val player = Player(monitoring, lines.first().atMillis)
            val started = lines.firstOrNull { line ->
                player.play(line)
                player.state().stage is CookStage.Estimating && player.state().values.startCoreCelsius != null
            }
            assertTrue(started != null, "no start of cooking")
            val values = player.state().values
            assertEquals(65f, values.targetCelsius)
            assertTrue(values.startCoreCelsius!! < 65f, "$values")
        }
    }

    @Test
    fun `signal of both links while heard, none otherwise`() {
        CookMonitor(SENSOR).use { monitoring ->
            val lines = recording(COOK)
            val player = Player(monitoring, lines.first().atMillis)
            lines.take(50).forEach(player::play)
            assertTrue(player.state().probeSignal != null, "the charger reports how well it hears the probe")
            monitoring.signal(-60)
            assertEquals(ScanSignalLevel.GOOD, player.state().phoneSignal)
            monitoring.signal(-90)
            assertEquals(ScanSignalLevel.WEAK, player.state().phoneSignal)
            monitoring.signal(127)
            assertNull(player.state().phoneSignal, "127 is Android's \"not available\"")
            monitoring.signal(-60)
            monitoring.disconnected(player.now)
            assertNull(player.state().phoneSignal)
            assertNull(player.state().probeSignal)
        }
    }

    @Test
    fun `cool-down followed - monitoring goes on 1 h 59 min after the cook ended`() {
        CookMonitor(SENSOR).use { monitoring ->
            val (player, endedAt) = endedOutOfCharger(monitoring)
            player.advance(endedAt + CookMonitor.COOL_DOWN_MILLIS - 60_000)
            assertNull(monitoring.ended)
            assertIs<CookStage.Ended>(player.state().stage)
        }
    }

    @Test
    fun `summary left on screen - monitoring ends 2 hours after the cook ended`() {
        CookMonitor(SENSOR).use { monitoring ->
            val (player, endedAt) = endedOutOfCharger(monitoring)
            player.advance(endedAt + CookMonitor.COOL_DOWN_MILLIS - 1_000)
            assertNull(monitoring.ended)
            // The timer's first second once the 2 hours have passed.
            player.advance(endedAt + CookMonitor.COOL_DOWN_MILLIS + 1_000)
            assertEquals(Ending.COOL_DOWN_OVER, monitoring.ended)
            assertEquals(Ending.COOL_DOWN_OVER, player.state().ended)
        }
    }

    @Test
    fun `probe unheard during the cool-down - no probe-lost alert, the summary still shown`() {
        CookMonitor(SENSOR).use { monitoring ->
            val (player, _) = endedOutOfCharger(monitoring)
            monitoring.takeAlerts()
            val lossAt = player.now
            assertEquals(NextStep.Reconnect, monitoring.disconnected(lossAt))
            player.advance(lossAt + 120_000)
            assertFalse(CookEvent.ProbeLost in player.raised)
            assertEquals(emptyList(), monitoring.takeAlerts())
            assertIs<CookStage.Ended>(player.state().stage)
            assertIs<LinkView.Unheard>(player.state().link)
            assertNull(monitoring.ended)
        }
    }

    /**
     * Plays [COOK] up to its cook's end, then the probe stays out of its charger, heard: the lines
     * of its first minute after, then silence. Returns the player and when the cook ended.
     */
    private fun endedOutOfCharger(monitoring: CookMonitor): Pair<Player, Long> {
        val lines = recording(COOK)
        val player = Player(monitoring, lines.first().atMillis)
        val ended = lines.indexOfFirst {
            player.play(it)
            player.raised.any { event -> event is CookEvent.CookEnded }
        }
        assertIs<CookStage.Ended>(player.state().stage)
        val endedAt = lines[ended].atMillis
        lines.drop(ended + 1).takeWhile { it.name != null && it.atMillis < endedAt + 60_000 }.forEach(player::play)
        return player to endedAt
    }

    @Test
    fun `probe left out of its charger with no cook - monitoring ends after half an hour`() {
        CookMonitor(SENSOR).use { monitoring ->
            val lines = recording(DESK)
            val player = Player(monitoring, lines.first().atMillis)
            val heard = lines.first {
                player.play(it)
                it.name == "ProbeTemp" && player.state().link == LinkView.Heard
            }
            // The probe stays heard, its readings every 5 seconds, and no cook starts.
            val endsAt = heard.atMillis + CookMonitor.NOTHING_TO_MONITOR_MILLIS
            for (atMillis in heard.atMillis + 5_000..endsAt + 10_000 step 5_000) {
                player.play(Recorded(atMillis, heard.name, heard.value))
                if (monitoring.ended != null) {
                    assertTrue(atMillis >= endsAt, "ended early, at ${atMillis - heard.atMillis} ms")
                    break
                }
                assertEquals(LinkView.Heard, player.state().link)
                assertEquals(CookStage.NoCook, player.state().stage)
            }
            assertEquals(Ending.NOTHING_TO_MONITOR, monitoring.ended)
            assertEquals(Ending.NOTHING_TO_MONITOR, player.state().ended)
        }
    }

    @Test
    fun `probe out of reach for good during a cook - monitoring ends after half an hour`() {
        CookMonitor(SENSOR).use { monitoring ->
            val lines = recording(COOK)
            val player = Player(monitoring, lines.first().atMillis)
            player.playUntil(lines.iterator()) { it.stage is CookStage.Countdown }
            val lossAt = player.now
            assertEquals(NextStep.Reconnect, monitoring.disconnected(lossAt))
            player.advance(lossAt + CookMonitor.NOTHING_TO_MONITOR_MILLIS - 2_000)
            assertNull(monitoring.ended)
            player.advance(lossAt + CookMonitor.NOTHING_TO_MONITOR_MILLIS + 1_000)
            assertEquals(Ending.NOTHING_TO_MONITOR, monitoring.ended)
        }
    }

    @Test
    fun `got it given before a restart stays given`() {
        val lines = recording(COOK)
        val reached = CookMonitor(SENSOR).use { monitoring ->
            val player = Player(monitoring, lines.first().atMillis)
            lines.indexOfFirst {
                player.play(it)
                player.state().stage is CookStage.TargetReached
            }
        }
        // Android restarts the service on C6, after "Got it": a new core hears the cook from there.
        CookMonitor(SENSOR, acknowledged = true).use { monitoring ->
            val rest = lines.drop(reached + 1)
            val player = Player(monitoring, rest.first().atMillis)
            val iterator = rest.iterator()
            player.playUntil(iterator) { it.stage is CookStage.TargetReached }
            // The new core did not see the cook start: it cannot say how long the target took.
            assertEquals(CookStage.TargetReached(null, acknowledged = true), player.state().stage)
            repeat(200) { if (iterator.hasNext()) player.play(iterator.next()) }
            assertEquals(true, (player.state().stage as? CookStage.TargetReached)?.acknowledged)
        }
    }

    @Test
    fun `the core a cook started from comes back after a restart`() {
        val lines = recording(COOK)
        var started: Float? = null
        val cooking = CookMonitor(SENSOR).use { monitoring ->
            val player = Player(monitoring, lines.first().atMillis)
            lines.indexOfFirst {
                player.play(it)
                started = player.state().values.startCoreCelsius
                player.state().stage is CookStage.Countdown
            }
        }
        val start = assertNotNull(started)
        // Android restarts the service mid-cook: the new core never saw the core it started from.
        CookMonitor(SENSOR, startCoreCelsius = start).use { monitoring ->
            val rest = lines.drop(cooking + 1)
            val player = Player(monitoring, rest.first().atMillis)
            player.playUntil(rest.iterator()) { it.values.startCoreCelsius != null }
            assertEquals(start, player.state().values.startCoreCelsius)
        }
    }

    @Test
    fun `the core restored stays as it was until the probe reports a cook`() {
        CookMonitor(SENSOR, startCoreCelsius = 6.5f).use { monitoring ->
            val lines = recording(DESK)
            val player = Player(monitoring, lines.first().atMillis)
            // Nothing reported yet: kept as it was, so that a restart before any status keeps it.
            assertEquals(6.5f, player.state().values.startCoreCelsius)
            lines.forEach(player::play)
            // A probe that reports no cook under way had none to carry on.
            assertEquals(CookStage.NoCook, player.state().stage)
            assertNull(player.state().values.startCoreCelsius)
        }
    }

    @Test
    fun `got it carried over a restart is forgotten by a new cook`() {
        CookMonitor(SENSOR, acknowledged = true).use { monitoring ->
            val lines = recording(COOK)
            val player = Player(monitoring, lines.first().atMillis)
            val rest = lines.iterator()
            player.playUntil(rest) { it.stage is CookStage.Estimating }
            player.playUntil(rest) { it.stage is CookStage.TargetReached }
            assertEquals(CookStage.TargetReached(1594, acknowledged = false), player.state().stage)
        }
    }

    @Test
    fun `status frames cut short - the screen reads incomplete data, the log hears each frame`() {
        val rejected = mutableListOf<RejectedFrame>()
        CookMonitor(SENSOR, onRejected = rejected::add).use { monitoring ->
            val lines = recording(DESK)
            val player = Player(monitoring, lines.first().atMillis)
            // At Android's default MTU, a status frame arrives with its first 20 bytes alone.
            val cut = lines.filter { it.name != null }.map { line ->
                if (line.name == "EstimatorCookStatus") Recorded(line.atMillis, line.name, line.value.copyOf(20)) else line
            }
            val statuses = cut.withIndex().filter { it.value.name == "EstimatorCookStatus" }.map { it.index }
            cut.take(statuses[1] + 1).forEach(player::play)
            assertNull(player.state().frameProblem, "two cut frames are not a problem yet")

            cut.take(statuses[2] + 1).drop(statuses[1] + 1).forEach(player::play)
            val problem = assertNotNull(player.state().frameProblem)
            assertEquals("F1 · status · 3", problem.text)
            assertEquals(3, rejected.size)
            val third = rejected.last()
            assertEquals(problem, third.problem)
            assertEquals(
                "Frame rejected from eebdfbf7-3125-495f-9a70-7e36799c9a65: 20 bytes, 31 expected; F1 · status · 3",
                third.description,
            )

            val whole = lines.first { it.name == "EstimatorCookStatus" && it.atMillis > player.now }
            player.play(whole)
            assertNull(player.state().frameProblem, "a whole status frame clears it")
        }
    }

    @Test
    fun `stop monitoring ends it, and nothing comes after`() {
        CookMonitor(SENSOR).use { monitoring ->
            assertEquals(NextStep.End(Ending.STOPPED), monitoring.stop())
            assertEquals(NextStep.End(Ending.STOPPED), monitoring.retry())
            assertEquals(NextStep.End(Ending.STOPPED), monitoring.disconnected(5_000))
            assertEquals(Ending.STOPPED, monitoring.state(5_000).ended)
        }
    }
}

/** Plays the lines of [lines] not played yet until the state meets [until]. */
private fun Player.playUntil(lines: Iterator<Recorded>, until: (MonitorState) -> Boolean) {
    while (lines.hasNext()) {
        play(lines.next())
        if (until(state())) return
    }
    error("the recording ended first")
}
