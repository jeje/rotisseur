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

/** A cook ended: 65 °C reached in 26 min 34 s, a 96 °C peak core. */
private val ENDED = CookStage.Ended(CookSummary(65f, targetReached = true, timeToTargetSeconds = 1594u, peakCoreCelsius = 96f))

/** The recorded cook's core, rounded, as its end is heard. */
private const val CORE_AT_END = 36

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
    fun `cooking with an estimate - core against target, minutes left and end, progress from the starting core`() {
        val state = replay { state -> state.takeIf { (it.stage as? CookStage.Countdown)?.remainingSeconds in 0L..16 * 60 } }
        val stage = assertIs<CookStage.Countdown>(state.stage)
        val shown = assertIs<CookNotification.Ongoing>(state.notification())
        // The recorded cook reaches 16 min left at a 30 °C core.
        assertEquals(30, shown.coreCelsius)
        assertEquals(65, shown.targetCelsius)
        assertEquals(16, stage.remainingSeconds / 60)
        assertEquals(NotificationLine.Countdown(16, stage.endsAtMillis), shown.line, "16 min left exactly, the core's end")
        assertEquals("16\u00a0min", shown.chip, "the chip reads the minutes left")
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
    fun `target reached - the segment stays full while the dish rests`() {
        val shown = replayUntil { n ->
            (n as? CookNotification.Ongoing)?.takeIf { it.line is NotificationLine.TargetReached && it.coreCelsius!! < 60 }
        }
        assertEquals(NotificationLine.TargetReached(27), shown.line)
        assertTrue(assertNotNull(shown.progress).reached)
        assertNull(shown.chip)
    }

    @Test
    fun `chip with the minutes left - seven characters at most, the text's duration without its last unit`() {
        assertEquals("14\u00a0min", chip(NotificationLine.Countdown(14, 0)))
        assertEquals("1\u00a0h\u00a005", chip(NotificationLine.Countdown(65, 0)))
        assertEquals("~99\u00a0min", chip(NotificationLine.About(99)))
        assertEquals("~2\u00a0h", chip(NotificationLine.About(100)))
        assertNull(chip(NotificationLine.Estimating(3)))
        assertNull(chip(NotificationLine.TargetReached(27)))
        val lines = listOf(
            NotificationLine.About(99),
            NotificationLine.About(599),
            NotificationLine.Countdown(59, 0),
            NotificationLine.Countdown(599, 0),
        )
        for (line in lines) {
            assertTrue(chip(line)!!.length <= CHIP_LENGTH, "$line")
        }
    }

    @Test
    fun `last minute - the minutes left rounded up, one at the least`() {
        assertEquals(13, minutesLeft(12 * 60 + 34))
        assertEquals(13, minutesLeft(13 * 60))
        assertEquals(65, minutesLeft(64 * 60 + 10))
        assertEquals(1, minutesLeft(40), "the last 40 s")
        assertEquals(1, minutesLeft(0), "never 0 min while the core is short of the target")
    }

    @Test
    fun `ready around - the clock's minute plus the minutes left, whatever the second`() {
        // The core ends at 15:36:20; the clock runs from 15:24:00 to 15:27:00, a second at a time.
        val end = clock(15, 36) + 20_000
        for (now in clock(15, 24)..clock(15, 27) step 1_000) {
            val line = countdown(remainingSeconds = (end - now) / 1000, endsAtMillis = end)
            assertEquals(minuteOf(now) + line.minutesLeft, minuteOf(line.endsAtMillis), "at ${now / 1000} s")
        }
        // At 15:24:10, 12 min 10 s left: 13 min, ready around 15:37 rather than the core's 15:36.
        assertEquals(
            NotificationLine.Countdown(13, clock(15, 37) + 10_000),
            countdown(remainingSeconds = 12 * 60 + 10, endsAtMillis = end),
        )
    }

    @Test
    fun `posted again as the minutes left change - or as the clock turns`() {
        // 600_000 is 00:10:00 on the test clock.
        val posted = ongoing(NotificationLine.Countdown(minutesLeft = 14, endsAtMillis = 600_000))

        assertTrue(ongoing(NotificationLine.Countdown(14, 600_900)).sameAs(posted, ::minuteOf), "a tick later")
        assertTrue(ongoing(NotificationLine.Countdown(14, 659_999)).sameAs(posted, ::minuteOf), "the same minute")
        assertFalse(ongoing(NotificationLine.Countdown(13, 600_000)).sameAs(posted, ::minuteOf), "a minute less")
        assertFalse(ongoing(NotificationLine.Countdown(14, 660_000)).sameAs(posted, ::minuteOf), "the clock turned")
        assertFalse(ongoing(NotificationLine.Countdown(14, 599_999)).sameAs(posted, ::minuteOf), "an end a minute sooner")
        assertFalse(
            ongoing(NotificationLine.Countdown(14, 600_000)).copy(coreCelsius = 53).sameAs(posted, ::minuteOf),
            "another core",
        )
        assertFalse(ongoing(NotificationLine.About(15)).sameAs(posted, ::minuteOf))
        assertTrue(ongoing(NotificationLine.About(15)).sameAs(ongoing(NotificationLine.About(15)), ::minuteOf))
        assertFalse(ongoing(NotificationLine.About(15)).sameAs(null, ::minuteOf), "nothing posted yet")
    }

    private fun ongoing(line: NotificationLine) = CookNotification.Ongoing(52, 65, line, null, null, 162, 18)

    private fun countdown(remainingSeconds: Long, endsAtMillis: Long): NotificationLine.Countdown {
        val shown = state(CookStage.Countdown(remainingSeconds, endsAtMillis)).notification()
        return assertIs<NotificationLine.Countdown>(assertIs<CookNotification.Ongoing>(shown).line)
    }

    private fun state(stage: CookStage, coreCelsius: Float? = null, link: LinkView = LinkView.Heard) = MonitorState(
        stage = stage,
        link = link,
        values = CookValues(coreCelsius, null, null, null, null, null),
        phoneSignal = null,
        probeSignal = null,
        ended = null,
    )

    /** [hours]:[minutes] on the test clock, which is the phone's: a minute is 60 000 ms. */
    private fun clock(hours: Int, minutes: Int): Long = (hours * 60L + minutes) * 60_000

    private fun minuteOf(atMillis: Long): Long = atMillis / 60_000

    @Test
    fun `cook ended after the target - 27 min to target and a 70 °C peak core`() {
        val shown = replayUntil { it as? CookNotification.Ended }
        assertEquals(CookNotification.Ended(65, targetReached = true, minutesToTarget = 27, peakCoreCelsius = 70, coreCelsius = CORE_AT_END), shown)
    }

    @Test
    fun `core followed during the cool-down - rounded to 76 °C, the probe heard`() {
        val state = state(ENDED, coreCelsius = 75.6f)
        assertEquals(76, assertIs<CookNotification.Ended>(state.notification()).coreCelsius)
    }

    @Test
    fun `probe unheard during the cool-down - the summary without a core`() {
        val state = state(ENDED, coreCelsius = 75.6f, link = LinkView.Unheard(lastHeardMillis = 0))
        assertEquals(CookNotification.Ended(65, targetReached = true, minutesToTarget = 27, peakCoreCelsius = 96), state.notification())
    }

    @Test
    fun `cook ended without a time to target - the peak core alone`() {
        val state = state(CookStage.Ended(CookSummary(65f, targetReached = false, timeToTargetSeconds = null, peakCoreCelsius = 52.2f)))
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
            assertNotNull((player.state().notification() as CookNotification.Ongoing).chip)

            player.advance(lossAt)
            monitoring.disconnected(lossAt)
            player.advance(backAt)
            assertEquals(listOf(AlertChange.ProbeLost), monitoring.takeAlerts())
            val lost = player.state().notification() as CookNotification.Ongoing
            assertEquals(NotificationLine.ProbeLost, lost.line)
            assertNull(lost.chip, "no time left counted while the probe is unheard")

            monitoring.connected(backAt)
            player.play(lines.first { it.atMillis >= backAt && it.name == "ProbeTemp" })
            assertEquals(listOf(AlertChange.ProbeLostWithdrawn), monitoring.takeAlerts())
        }
    }
}
