// What a monitored probe's state looks like on the cook screen and in the list: whole degrees and
// minutes, times of day from the monotonic clock, and the link as the screen words it.
package org.rotisseur.cook

import kotlin.test.Test
import kotlin.test.assertEquals
import org.rotisseur.monitoring.CookStage
import org.rotisseur.monitoring.CookValues
import org.rotisseur.monitoring.LinkView
import org.rotisseur.monitoring.MonitorState
import org.rotisseur.monitoring.StreamState
import org.rotisseur.ui.cook.CookScreenLink
import org.rotisseur.ui.cook.CookScreenStage
import org.rotisseur.ui.cook.GatewayLink
import org.rotisseur.ui.cook.IncompleteData
import org.rotisseur.ui.cook.MissingData
import org.rotisseur.ui.cook.SignalLevel
import uniffi.rotisseur_uniffi.CookSummary
import uniffi.rotisseur_uniffi.FrameContent
import uniffi.rotisseur_uniffi.FrameProblem
import uniffi.rotisseur_uniffi.FrameProblemKind
import uniffi.rotisseur_uniffi.ScanSignalLevel

private val VALUES = CookValues(
    coreCelsius = 51.6f,
    ambientCelsius = 182.4f,
    targetCelsius = 65f,
    startCoreCelsius = 6.2f,
    batteryPercent = 80,
    elapsedSeconds = 38 * 60 + 59L,
)

private fun state(stage: CookStage, link: LinkView = LinkView.Heard) =
    MonitorState(stage, link, VALUES, ScanSignalLevel.GOOD, ScanSignalLevel.WEAK, ended = null)

/** A time on the monotonic clock, as the test's own words. */
private val TIME_OF_DAY: (Long) -> String = { "at $it" }

class CookScreenStatesTest {
    @Test
    fun `whole degrees and minutes`() {
        val screen = state(CookStage.Estimating(elapsedSeconds = 4 * 60 + 59L))
            .toScreen("Probe", "thermomix-sensor", nowMillis = 0, bluetoothOn = true, TIME_OF_DAY)

        assertEquals(CookScreenStage.Estimating(elapsedMinutes = 4), screen.stage)
        assertEquals(52, screen.coreCelsius)
        assertEquals(182, screen.ambientCelsius)
        assertEquals(65, screen.targetCelsius)
        assertEquals(6, screen.startCelsius)
        assertEquals(38, screen.elapsedMinutes)
        assertEquals(SignalLevel.Good, screen.linkSignal)
        assertEquals(SignalLevel.Weak, screen.probeSignal)
    }

    @Test
    fun `a countdown ends at a time of day`() {
        val stage = state(CookStage.Countdown(remainingSeconds = 505, endsAtMillis = 1_000_000)).toRow(TIME_OF_DAY).stage

        assertEquals(CookScreenStage.Countdown(remainingSeconds = 505, readyAround = "at 1000000"), stage)
    }

    @Test
    fun `the time to target in minutes, to the nearest`() {
        val reached = state(CookStage.TargetReached(timeToTargetSeconds = 1594, acknowledged = false)).toRow(TIME_OF_DAY)
        val summary = CookSummary(targetCelsius = 65f, targetReached = true, timeToTargetSeconds = 1594u, peakCoreCelsius = 66.6f)
        val ended = state(CookStage.Ended(summary)).toRow(TIME_OF_DAY)

        assertEquals(CookScreenStage.TargetReached(minutesToTarget = 27, acknowledged = false), reached.stage)
        assertEquals(CookScreenStage.Ended(minutesToTarget = 27, peakCoreCelsius = 67), ended.stage)
    }

    @Test
    fun `the link as the screen words it`() {
        fun link(view: LinkView) = state(CookStage.NoCook, view).toScreen("Probe", "thermomix-sensor", 60_000, bluetoothOn = true, TIME_OF_DAY).link

        assertEquals(CookScreenLink.Waiting(secondsAgo = 18), link(LinkView.Unheard(lastHeardMillis = 42_000)))
        assertEquals(CookScreenLink.Waiting(secondsAgo = null), link(LinkView.Unheard(lastHeardMillis = null)))
        assertEquals(CookScreenLink.Lost(lastReadingAt = "at 42000"), link(LinkView.Lost(lastHeardMillis = 42_000)))
        assertEquals(CookScreenLink.Busy, link(LinkView.Busy))
        // Monitoring has ended: the list's D7 message says it, not the screen.
        assertEquals(CookScreenLink.Heard, link(LinkView.Docked))
    }

    @Test
    fun `with Bluetooth off, the screen says so in place of the link's state, with no signal`() {
        fun screen(view: LinkView) = state(CookStage.NoCook, view).toScreen("Probe", "thermomix-sensor", 60_000, bluetoothOn = false, TIME_OF_DAY)

        for (view in listOf(LinkView.Heard, LinkView.Unheard(42_000), LinkView.Lost(42_000), LinkView.Busy)) {
            val screen = screen(view)
            assertEquals(CookScreenLink.BluetoothOff, screen.link, "$view")
            assertEquals(null, screen.linkSignal, "$view")
            assertEquals(null, screen.probeSignal, "$view")
        }
    }

    // "Links through a gateway": Gateway heard.
    @Test
    fun `through a gateway heard, the three links, whatever the phone's Bluetooth`() {
        val heard = state(CookStage.NoCook).copy(
            phoneSignal = null, stream = StreamState.OPEN, gatewaySignal = ScanSignalLevel.GOOD, probeSignal = ScanSignalLevel.GOOD,
        )
        for (bluetoothOn in listOf(true, false)) {
            val screen = heard.toScreen("Probe", "thermomix-sensor", 60_000, bluetoothOn, TIME_OF_DAY)
            assertEquals(CookScreenLink.Heard, screen.link)
            assertEquals(GatewayLink.Reached, screen.gateway)
            assertEquals(SignalLevel.Good, screen.linkSignal)
            assertEquals(SignalLevel.Good, screen.probeSignal)
        }
    }

    // "Links through a gateway": Stream closed.
    @Test
    fun `a closed stream, or a refused password, reads on the gateway's link, with no signal`() {
        fun screen(stream: StreamState) = state(CookStage.NoCook, LinkView.Unheard(42_000))
            .copy(phoneSignal = null, probeSignal = null, stream = stream)
            .toScreen("Probe", "thermomix-sensor", 60_000, bluetoothOn = false, TIME_OF_DAY)

        assertEquals(GatewayLink.Unreachable, screen(StreamState.CLOSED).gateway)
        assertEquals(GatewayLink.PasswordRefused, screen(StreamState.PASSWORD_REFUSED).gateway)
        for (stream in listOf(StreamState.CLOSED, StreamState.PASSWORD_REFUSED)) {
            assertEquals(null, screen(stream).linkSignal)
            assertEquals(null, screen(stream).probeSignal)
        }
    }

    @Test
    fun `a probe the phone connects to has no gateway link`() {
        assertEquals(null, state(CookStage.NoCook).toScreen("Probe", "thermomix-sensor", 60_000, bluetoothOn = true, TIME_OF_DAY).gateway)
    }

    @Test
    fun `a frame problem reads as incomplete data, its code and text unchanged`() {
        fun incomplete(problem: FrameProblem?) = state(CookStage.NoCook).copy(frameProblem = problem)
            .toScreen("Probe", "thermomix-sensor", 60_000, bluetoothOn = true, TIME_OF_DAY).incompleteData

        val cut = FrameProblem("F1", FrameProblemKind.WRONG_LENGTH, FrameContent.COOK_STATUS, 3u, "F1 · status · 3")
        val damaged = FrameProblem("F2", FrameProblemKind.BAD_CHECKSUM, FrameContent.TEMPERATURES, 5u, "F2 · temperatures · 5")

        assertEquals(IncompleteData("F1", "F1 · status · 3", damaged = false, MissingData.CookStatus), incomplete(cut))
        assertEquals(IncompleteData("F2", "F2 · temperatures · 5", damaged = true, MissingData.Temperatures), incomplete(damaged))
        assertEquals(null, incomplete(null))
    }
}
