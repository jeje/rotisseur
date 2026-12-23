// The `cook-notification` and `cook-alerts` scenarios on a JDK: the notifications' content and the
// alerts, replaying the recorded cook on a test clock.
package org.rotisseur.monitoring

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import uniffi.rotisseur_uniffi.CookSummary

class CookNotificationTest {
    /** Replays the recorded cook until [until] gives something of its state, and returns it. */
    private fun <T> replay(until: (MonitorState) -> T?): T {
        CookMonitor(SENSOR).use { monitoring ->
            val lines = recording(COOK)
            val player = Player(monitoring, lines.first().atMillis)
            for (line in lines) {
                player.play(line)
                until(player.state())?.let { return it }
            }
        }
        error("the recorded cook never shows it")
    }

    /** Replays the recorded cook until [until] holds of the notification, and returns it. */
    private fun <T : CookNotification> replayUntil(until: (CookNotification) -> T?): T = replay { until(it.notification()) }

    @Test
    fun `cooking with an estimate - core against target, countdown, progress from the starting core`() {
        val state = replay { state -> state.takeIf { (it.stage as? CookStage.Countdown)?.remainingSeconds in 0L..16 * 60 } }
        val stage = assertIs<CookStage.Countdown>(state.stage)
        val shown = assertIs<CookNotification.Ongoing>(state.notification())
        // The recorded cook reaches 16 min left at a 30 °C core.
        assertEquals(30, shown.coreCelsius)
        assertEquals(65, shown.targetCelsius)
        assertEquals(16, stage.remainingSeconds / 60)
        assertEquals(NotificationLine.Countdown(stage.endsAtMillis), shown.line, "an end time, which Android counts down to")
        assertNull(shown.chip, "Android's chronometer fills the chip")
        val progress = assertNotNull(shown.progress)
        assertEquals(598, progress.max, "from the starting core, 5.2 °C, to 65 °C, in tenths")
        assertTrue(progress.current in 1 until progress.max, "$progress")
    }

    @Test
    fun `cooking before the first estimate - estimating, with the elapsed cooking time`() {
        val shown = replayUntil { n ->
            (n as? CookNotification.Ongoing)?.takeIf { (it.line as? NotificationLine.Estimating)?.elapsedMinutes == 3 }
        }
        assertEquals(NotificationLine.Estimating(3), shown.line)
        assertNull(shown.chip, "the icon alone while estimating")
        assertEquals(65, shown.targetCelsius)
    }

    @Test
    fun `estimates still settling - about 45 min, no countdown`() {
        val shown = replayUntil { n -> (n as? CookNotification.Ongoing)?.takeIf { it.line is NotificationLine.About } }
        assertEquals(NotificationLine.About(45), shown.line)
        assertEquals("~45 min", shown.chip)
    }

    @Test
    fun `expanded notification - the ambient measured by the probe, and the elapsed time`() {
        val shown = replayUntil { n ->
            (n as? CookNotification.Ongoing)?.takeIf { it.line is NotificationLine.Countdown && it.coreCelsius == 40 }
        }
        assertEquals(168, shown.ambientCelsius)
        assertEquals(17, shown.elapsedMinutes, "as the probe reports it, behind the recording's clock")
    }

    @Test
    fun `point kept inside the bar - the target a tenth of a degree before its end`() {
        val progress = assertNotNull(replayUntil { (it as? CookNotification.Ongoing)?.takeIf { n -> n.progress != null } }.progress)
        // Android drops a point at either end of the bar; a tenth before the end is drawn at it.
        assertEquals(progress.max - 1, progress.targetPoint)
        assertNull(NotificationProgress(max = 1, current = 0).targetPoint, "a segment too short to hold a point")
    }

    @Test
    fun `target reached - the segment stays full while the dish rests`() {
        val shown = replayUntil { n ->
            (n as? CookNotification.Ongoing)?.takeIf { it.line is NotificationLine.TargetReached && it.coreCelsius!! < 60 }
        }
        assertEquals(NotificationLine.TargetReached(27), shown.line)
        assertTrue(assertNotNull(shown.progress).reached)
        assertNull(shown.chip)
    }

    @Test
    fun `chip - seven characters at most, none for a countdown, which Android shows`() {
        assertEquals("~99 min", chip(CookStage.About(99)))
        assertEquals("~2 h", chip(CookStage.About(100)))
        assertNull(chip(CookStage.Countdown(588, 0)))
        assertNull(chip(CookStage.Estimating(180)))
        assertNull(chip(CookStage.TargetReached(1594, acknowledged = false)))
        for (stage in listOf(CookStage.About(99), CookStage.About(599))) {
            assertTrue(chip(stage)!!.length <= CHIP_LENGTH, "$stage")
        }
    }

    @Test
    fun `countdown shown as an end time - posted again only once its end moved`() {
        val posted = ongoing(NotificationLine.Countdown(endsAtMillis = 600_000))

        assertTrue(ongoing(NotificationLine.Countdown(600_900)).sameAs(posted), "the core's end, a tick later")
        assertTrue(ongoing(NotificationLine.Countdown(604_999)).sameAs(posted))
        assertFalse(ongoing(NotificationLine.Countdown(605_000)).sameAs(posted), "an end 5 s later")
        assertFalse(ongoing(NotificationLine.Countdown(595_000)).sameAs(posted), "an end 5 s sooner")
        assertFalse(ongoing(NotificationLine.Countdown(600_000)).copy(coreCelsius = 53).sameAs(posted), "another core")
        assertFalse(ongoing(NotificationLine.About(15)).sameAs(posted))
        assertTrue(ongoing(NotificationLine.About(15)).sameAs(ongoing(NotificationLine.About(15))))
        assertFalse(ongoing(NotificationLine.About(15)).sameAs(null), "nothing posted yet")
    }

    private fun ongoing(line: NotificationLine) = CookNotification.Ongoing(52, 65, line, null, null, 162, 18)

    @Test
    fun `cook ended after the target - 27 min to target and a 70 °C peak core`() {
        val shown = replayUntil { it as? CookNotification.Ended }
        assertEquals(CookNotification.Ended(65, targetReached = true, minutesToTarget = 27, peakCoreCelsius = 70), shown)
    }

    @Test
    fun `cook ended without a time to target - the peak core alone`() {
        val state = MonitorState(
            stage = CookStage.Ended(CookSummary(65f, targetReached = false, timeToTargetSeconds = null, peakCoreCelsius = 52.2f)),
            link = LinkView.Heard,
            values = CookValues(null, null, null, null, null, null),
            phoneSignal = null,
            probeSignal = null,
            ended = null,
        )
        assertEquals(CookNotification.Ended(65, targetReached = false, minutesToTarget = null, peakCoreCelsius = 52), state.notification())
    }

    @Test
    fun `target reached - one alert, at the cook's target, withdrawn once the cook ended`() {
        CookMonitor(SENSOR).use { monitoring ->
            val lines = recording(COOK)
            val player = Player(monitoring, lines.first().atMillis)
            val alerts = mutableListOf<AlertChange>()
            for (line in lines) {
                player.play(line)
                alerts += monitoring.takeAlerts()
            }
            assertEquals(
                listOf(AlertChange.TargetReached(65), AlertChange.ProbeLostWithdrawn, AlertChange.TargetReachedWithdrawn),
                alerts,
            )
            assertEquals(emptyList(), monitoring.takeAlerts(), "each change is handed out once")
        }
    }

    @Test
    fun `target reached after a restart that kept got it - no alert`() {
        val lines = recording(COOK)
        val reached = CookMonitor(SENSOR).use { monitoring ->
            val player = Player(monitoring, lines.first().atMillis)
            lines.indexOfFirst {
                player.play(it)
                player.state().stage is CookStage.TargetReached
            }
        }
        // Android restarts the service after "Got it": the new core raises target reached again.
        CookMonitor(SENSOR, acknowledged = true).use { monitoring ->
            val rest = lines.drop(reached + 1)
            val player = Player(monitoring, rest.first().atMillis)
            val alerts = mutableListOf<AlertChange>()
            for (line in rest) {
                player.play(line)
                alerts += monitoring.takeAlerts()
            }
            assertEquals(listOf(AlertChange.ProbeLostWithdrawn, AlertChange.TargetReachedWithdrawn), alerts)
        }
    }

    @Test
    fun `probe lost then found - the alert is raised, then withdrawn`() {
        CookMonitor(SENSOR).use { monitoring ->
            val lines = recording(COOK)
            val player = Player(monitoring, lines.first().atMillis)
            val lossAt = 1_000_000L
            val backAt = lossAt + 120_000
            lines.filter { it.atMillis < lossAt }.forEach(player::play)
            monitoring.takeAlerts()

            player.advance(lossAt)
            monitoring.disconnected(lossAt)
            player.advance(backAt)
            assertEquals(listOf(AlertChange.ProbeLost), monitoring.takeAlerts())
            assertEquals(NotificationLine.ProbeLost, (player.state().notification() as CookNotification.Ongoing).line)

            monitoring.connected(backAt)
            player.play(lines.first { it.atMillis >= backAt && it.name == "ProbeTemp" })
            assertEquals(listOf(AlertChange.ProbeLostWithdrawn), monitoring.takeAlerts())
        }
    }
}
