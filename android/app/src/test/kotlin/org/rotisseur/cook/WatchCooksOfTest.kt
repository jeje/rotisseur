// `watch-companion` › Values computed once, on the phone, and No identifier leaves the phone: the
// watch gets each cook's notification as the phone decided it, the countdown's end on the phone's
// wall clock, and a probe's short label only while several cooks are followed.
package org.rotisseur.cook

import kotlin.test.Test
import kotlin.test.assertEquals
import org.rotisseur.monitoring.CookNotification
import org.rotisseur.monitoring.CookStage
import org.rotisseur.monitoring.CookValues
import org.rotisseur.monitoring.LinkView
import org.rotisseur.monitoring.MonitorState
import org.rotisseur.monitoring.NotificationLine
import org.rotisseur.monitoring.NotificationProgress
import org.rotisseur.system.madeUpAddress
import org.rotisseur.watchmessage.WatchCook
import org.rotisseur.watchmessage.WatchLine
import org.rotisseur.watchmessage.WatchProgress
import org.rotisseur.watchmessage.WatchState

class WatchCooksOfTest {
    // The monotonic clock started 1 000 000 ms after the epoch's T+0:00, as a stand-in.
    private val wallClock: (Long) -> Long = { it + 1_000_000 }

    private val countdown = CookNotification.Ongoing(
        coreCelsius = 52,
        targetCelsius = 65,
        line = NotificationLine.Countdown(minutesLeft = 13, endsAtMillis = 780_000 + 12_345),
        progress = NotificationProgress(max = 300, current = 170),
        chip = "13 min",
        ambientCelsius = 160,
        elapsedMinutes = 22,
    )

    private val coolDown = CookNotification.Ended(
        targetCelsius = 65,
        targetReached = true,
        minutesToTarget = 27,
        peakCoreCelsius = 96,
        coreCelsius = 76,
    )

    @Test
    fun aCountdownEndsOnThePhonesWallClockToTheMinute() {
        val cooks = watchCooksOf(listOf("Sensor" to countdown), wallClock)

        assertEquals(
            listOf(
                WatchCook(
                    label = null,
                    state = WatchState.Ongoing(
                        coreCelsius = 52,
                        targetCelsius = 65,
                        line = WatchLine.Countdown(minutesLeft = 13, readyAtMillis = 1_740_000),
                        progress = WatchProgress(max = 300, current = 170),
                        chip = "13 min",
                        ambientCelsius = 160,
                        elapsedMinutes = 22,
                    ),
                ),
            ),
            cooks,
        )
    }

    @Test
    fun theCoolDownKeepsItsPeakAndItsCore() {
        val cooks = watchCooksOf(listOf("Sensor" to coolDown), wallClock)

        assertEquals(listOf(WatchCook(null, WatchState.Ended(65, true, 27, 96, 76))), cooks)
    }

    @Test
    fun oneCookIsNotNamed() {
        val cooks = watchCooksOf(listOf("Sensor" to countdown), wallClock)

        assertEquals(listOf<String?>(null), cooks.map { it.label })
    }

    @Test
    fun twoCooksAreNamedInTheirOrder() {
        val cooks = watchCooksOf(listOf("Sensor (1)" to countdown, "Sensor (2)" to coolDown), wallClock)

        assertEquals(listOf<String?>("Sensor (1)", "Sensor (2)"), cooks.map { it.label })
    }

    @Test
    fun aProbeIsNamedByItsShortLabel() {
        val probes = listOf(MonitoredProbe(madeUpAddress(1), "Sensor", "sensor"), MonitoredProbe(madeUpAddress(2), "Sensor (2)", "sensor"))
        val readings = probes.map { MonitorReading(it, MonitorState(CookStage.NoCook, LinkView.Heard, NO_VALUES, null, null, ended = null), 0) }

        val cooks = watchCooksOf(readings, wallClock) { driverKey, label -> "$driverKey: $label" }

        assertEquals(listOf<String?>("sensor: Sensor", "sensor: Sensor (2)"), cooks.map { it.label })
    }

    @Test
    fun theSameEndReadTwiceIsTheSameMessage() {
        val drifted: (Long) -> Long = { it + 1_000_003 }

        assertEquals(watchCooksOf(listOf("Sensor" to countdown), wallClock), watchCooksOf(listOf("Sensor" to countdown), drifted))
    }

    private companion object {
        val NO_VALUES = CookValues(null, null, null, null, null, null)
    }
}
