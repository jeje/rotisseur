// What a monitored probe's state looks like on the cook screen and in the list (docs/UX.md C1 to C7,
// B3, D1, D5, D6, D8 and D16): whole degrees and minutes, and times of day in the phone's format. Nothing is
// decided here: the core and `:monitoring` decide, this only words their answer for `:ui`.
package org.rotisseur.cook

import kotlin.math.roundToInt
import org.rotisseur.monitoring.CookStage
import org.rotisseur.monitoring.LinkView
import org.rotisseur.monitoring.MonitorState
import org.rotisseur.monitoring.StreamState
import org.rotisseur.ui.cook.CookScreenLink
import org.rotisseur.ui.cook.CookScreenStage
import org.rotisseur.ui.cook.CookScreenState
import org.rotisseur.ui.cook.GatewayLink
import org.rotisseur.ui.cook.IncompleteData
import org.rotisseur.ui.cook.MissingData
import org.rotisseur.ui.cook.SignalLevel
import org.rotisseur.ui.probes.RowCook
import uniffi.rotisseur_uniffi.FrameContent
import uniffi.rotisseur_uniffi.FrameProblem
import uniffi.rotisseur_uniffi.FrameProblemKind
import uniffi.rotisseur_uniffi.ScanSignalLevel

/**
 * The cook screen of [probeName], drawn by its [driverKey], at [nowMillis] on the monotonic clock.
 * [timeOfDay] words a time on that clock as a time of day in the phone's format. While Bluetooth is
 * off, [bluetoothOn] false, the screen says so (D1) in place of the link's own state, and both
 * signals read None, whatever was read last: nothing is heard until it is turned on again. A probe
 * followed through a gateway, which has a stream, does without the phone's Bluetooth: its first link
 * is that stream, and the charger's signal is the one the gateway publishes.
 */
fun MonitorState.toScreen(
    probeName: String,
    driverKey: String,
    nowMillis: Long,
    bluetoothOn: Boolean,
    timeOfDay: (Long) -> String,
): CookScreenState {
    val hears = bluetoothOn || stream != null
    return CookScreenState(
        probeName = probeName,
        driverKey = driverKey,
        stage = stage.toScreen(timeOfDay),
        link = if (hears) link.toScreen(nowMillis, timeOfDay) else CookScreenLink.BluetoothOff,
        coreCelsius = values.coreCelsius?.roundToInt(),
        targetCelsius = values.targetCelsius?.roundToInt(),
        startCelsius = values.startCoreCelsius?.roundToInt(),
        ambientCelsius = values.ambientCelsius?.roundToInt(),
        elapsedMinutes = values.elapsedSeconds?.let { (it / 60).toInt() },
        linkSignal = (if (stream == null) phoneSignal else gatewaySignal)?.takeIf { hears }?.toScreen(),
        probeSignal = probeSignal?.takeIf { hears }?.toScreen(),
        incompleteData = frameProblem?.toScreen(),
        gateway = stream?.toScreen(),
    )
}

/** The list's B3 row of a monitored probe. */
fun MonitorState.toRow(timeOfDay: (Long) -> String): RowCook =
    RowCook(stage.toScreen(timeOfDay), values.coreCelsius?.roundToInt())

private fun CookStage.toScreen(timeOfDay: (Long) -> String): CookScreenStage = when (this) {
    CookStage.NoCook -> CookScreenStage.NoCook
    CookStage.NotStarted -> CookScreenStage.NotStarted
    is CookStage.Estimating -> CookScreenStage.Estimating(elapsedSeconds?.let { (it / 60).toInt() })
    is CookStage.About -> CookScreenStage.About(minutes)
    is CookStage.Countdown -> CookScreenStage.Countdown(remainingSeconds, timeOfDay(endsAtMillis))
    is CookStage.TargetReached -> CookScreenStage.TargetReached(timeToTargetSeconds?.let(::roundedMinutes), acknowledged)
    is CookStage.Ended -> CookScreenStage.Ended(
        minutesToTarget = summary.timeToTargetSeconds?.toLong()?.let(::roundedMinutes),
        peakCoreCelsius = summary.peakCoreCelsius?.roundToInt(),
    )
}

/**
 * The link as the screen says it. A docked probe reads as heard: monitoring has ended, and the
 * screen gives way to the list and its D7 message.
 */
private fun LinkView.toScreen(nowMillis: Long, timeOfDay: (Long) -> String): CookScreenLink = when (this) {
    LinkView.Heard, LinkView.Docked -> CookScreenLink.Heard
    is LinkView.Unheard -> CookScreenLink.Waiting(lastHeardMillis?.let { ((nowMillis - it) / 1000).coerceAtLeast(0) })
    is LinkView.Lost -> CookScreenLink.Lost(lastHeardMillis?.let(timeOfDay))
    LinkView.Busy -> CookScreenLink.Busy
}

internal fun StreamState.toScreen(): GatewayLink = when (this) {
    StreamState.OPEN -> GatewayLink.Reached
    StreamState.CLOSED -> GatewayLink.Unreachable
    StreamState.PASSWORD_REFUSED -> GatewayLink.PasswordRefused
}

/** The core's frame problem as the incomplete data chip and its sheet show it, its text unchanged. */
private fun FrameProblem.toScreen(): IncompleteData = IncompleteData(
    code = code,
    text = text,
    damaged = kind == FrameProblemKind.BAD_CHECKSUM,
    missing = when (content) {
        FrameContent.TEMPERATURES -> MissingData.Temperatures
        FrameContent.COOK_STATUS -> MissingData.CookStatus
        FrameContent.COOK_SETUP -> MissingData.CookSetup
        FrameContent.BATTERY -> MissingData.Battery
    },
)

private fun ScanSignalLevel.toScreen(): SignalLevel = when (this) {
    ScanSignalLevel.GOOD -> SignalLevel.Good
    ScanSignalLevel.FAIR -> SignalLevel.Fair
    ScanSignalLevel.WEAK -> SignalLevel.Weak
}

/** [seconds] in whole minutes, to the nearest: a summary's "in 27 min" from 1594 s. */
private fun roundedMinutes(seconds: Long): Int = ((seconds + 30) / 60).toInt()
