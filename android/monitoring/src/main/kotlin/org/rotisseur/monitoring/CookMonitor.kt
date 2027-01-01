// One probe monitored, without Android: the app hands it the connection's frames, its opening and
// end, the phone's signal strength and the time on its timer; it feeds the core's probe monitor, says
// what to do next with the connection, and gives the cook screen's state (`cook-monitoring`,
// docs/UX.md C1 to C7 and D5 to D8), with the frames the driver keeps rejecting (`cook-screen` ›
// Incomplete data chip). It decides nothing about a cook: the core does.
package org.rotisseur.monitoring

import java.util.UUID
import uniffi.rotisseur_uniffi.ChannelKind
import uniffi.rotisseur_uniffi.CookEvent
import uniffi.rotisseur_uniffi.CookState
import uniffi.rotisseur_uniffi.CookSummary
import uniffi.rotisseur_uniffi.Disconnection
import uniffi.rotisseur_uniffi.FrameException
import uniffi.rotisseur_uniffi.FrameProblem
import uniffi.rotisseur_uniffi.LinkState
import uniffi.rotisseur_uniffi.ProbeMonitor
import uniffi.rotisseur_uniffi.RemainingTime
import uniffi.rotisseur_uniffi.ScanSignalLevel
import uniffi.rotisseur_uniffi.Snapshot
import uniffi.rotisseur_uniffi.measuredRssi
import uniffi.rotisseur_uniffi.scanSignalLevel

/** What the app does with the connection next. */
sealed interface NextStep {
    /** Ask Android to connect again, with `autoConnect`: it connects once the charger is in reach. */
    data object Reconnect : NextStep

    /** Leave the connection closed until the person tries again (D8). */
    data object WaitForPerson : NextStep

    /** Monitoring has ended: close the connection, stop the service. */
    data class End(val ending: Ending) : NextStep
}

/**
 * Monitoring holds a probe's link while a cook is monitored, and keeps monitoring after the cook ends,
 * on its summary (C7), while the dish cools down: until the probe is back in its charger, the person
 * taps "Done" or "Stop monitoring", or [COOL_DOWN_MILLIS] have passed since the cook ended. A cook's
 * end alone does not end it: the person may start another cook with the probe still out. Monitoring with nothing to follow,
 * no cook or the probe unheard, ends after [NOTHING_TO_MONITOR_MILLIS].
 *
 * [acknowledged] restores a "Got it" the person gave before Android restarted the service: the
 * core, started again, raises target reached once more, and the screen does not ask again.
 * [startCoreCelsius] restores the core the cook started from, which the progress bar counts from:
 * the cook the probe reports first takes it if it has already started cooking.
 * [onRejected] hears of each frame the driver rejects, for the app's log: it is called with the
 * monitor's lock held, and must return at once.
 */
class CookMonitor(
    val driverKey: String,
    acknowledged: Boolean = false,
    startCoreCelsius: Float? = null,
    private val onRejected: (RejectedFrame) -> Unit = {},
) : AutoCloseable {
    private val monitored = ProbeMonitor(driverKey).also { monitor ->
        startCoreCelsius?.let(monitor::restoreStartCoreCelsius)
    }
    private var lostAlert = false
    private var busy = false
    private var phoneDbm: Int? = null
    private var summary: CookEvent.CookEnded? = null
    private var cookEndedAtMillis: Long? = null
    private var nothingSinceMillis: Long? = null
    private var acknowledged = acknowledged
    private var restoredAcknowledged = acknowledged

    /** The restored starting core, until the probe reports a cook: kept as it was until then. */
    private var restoredStartCore = startCoreCelsius
    private var ending: Ending? = null
    private val alerts = mutableListOf<AlertChange>()

    /** Whether monitoring has ended, and why; null while it goes on. */
    val ended: Ending?
        @Synchronized get() = ending

    /** A connection opened at [atMillis], before its connection script runs. */
    @Synchronized
    fun connected(atMillis: Long) {
        if (ending != null) return
        busy = false
        monitored.onConnected(atMillis.toULong())
    }

    /**
     * A frame received at [atMillis] from [characteristic]. Returns the cook events it raised; a
     * damaged frame is dropped, raises none, and goes to [onRejected]: the core counts it towards
     * a frame problem, which [state] gives.
     */
    @Synchronized
    fun frame(characteristic: UUID, value: ByteArray, atMillis: Long): List<CookEvent> {
        if (ending != null) return emptyList()
        val events = try {
            monitored.onFrame(characteristic, value, atMillis.toULong())
        } catch (error: FrameException) {
            onRejected(RejectedFrame(characteristic, value.size, error, monitored.frameProblem()))
            return emptyList()
        }
        observe(events, atMillis)
        // A cook that started again: the summary of the last one gives way to it.
        if (monitored.cookUnderWay()) summary = null
        return events
    }

    /** The connection ended at [atMillis]: in the charger, monitoring ends; otherwise, reconnect. */
    @Synchronized
    fun disconnected(atMillis: Long): NextStep {
        ending?.let { return NextStep.End(it) }
        phoneDbm = null
        return when (monitored.onDisconnected(atMillis.toULong())) {
            Disconnection.PROBE_DOCKED -> end(Ending.DOCKED)
            Disconnection.LOST, null -> NextStep.Reconnect
            // Refused again if retried: no reconnection (D13); its screen comes with tp904 5.5.
            Disconnection.LOGIN_REFUSED -> NextStep.WaitForPerson
        }
    }

    /**
     * A connection attempt failed at [atMillis]. A charger that still advertises refuses the
     * phone: both its slots are taken (D8), and trying again is the person's choice. A charger
     * that does not advertise is out of reach: Android connects once it is back. A probe docked
     * while the connection was being set up ends monitoring, as [disconnected] does.
     */
    @Synchronized
    fun connectionFailed(atMillis: Long, chargerAdvertising: Boolean): NextStep {
        ending?.let { return NextStep.End(it) }
        phoneDbm = null
        if (monitored.onDisconnected(atMillis.toULong()) == Disconnection.PROBE_DOCKED) return end(Ending.DOCKED)
        if (!chargerAdvertising) return NextStep.Reconnect
        busy = true
        return NextStep.WaitForPerson
    }

    /** The person tries again after D8. */
    @Synchronized
    fun retry(): NextStep {
        ending?.let { return NextStep.End(it) }
        busy = false
        return NextStep.Reconnect
    }

    /**
     * The signal strength at which the phone hears the charger, in dBm as Android reported it;
     * null when Android could not read it.
     */
    @Synchronized
    fun signal(reportedDbm: Int?) {
        phoneDbm = reportedDbm
    }

    /**
     * The time on the app's timer, every second. Returns the cook events it raised. Monitoring ends
     * once [COOL_DOWN_MILLIS] have passed since the cook ended, whatever the core reads, or once it
     * has had nothing to follow for [NOTHING_TO_MONITOR_MILLIS].
     */
    @Synchronized
    fun tick(atMillis: Long): List<CookEvent> {
        if (ending != null) return emptyList()
        val events = monitored.tick(atMillis.toULong()).also { observe(it, atMillis) }
        val endedAt = cookEndedAtMillis.takeIf { summary != null }
        if (endedAt != null && atMillis - endedAt >= COOL_DOWN_MILLIS) end(Ending.COOL_DOWN_OVER)
        nothingSinceMillis = if (nothingToMonitor(atMillis)) nothingSinceMillis ?: atMillis else null
        val nothingSince = nothingSinceMillis
        if (nothingSince != null && atMillis - nothingSince >= NOTHING_TO_MONITOR_MILLIS) {
            end(Ending.NOTHING_TO_MONITOR)
        }
        return events
    }

    /**
     * The alert changes of the cook events raised since the last call, in their order: frames
     * arrive on Android's Bluetooth thread, the alerts are posted on the service's timer.
     */
    @Synchronized
    fun takeAlerts(): List<AlertChange> = alerts.toList().also { alerts.clear() }

    /** "Got it" on C6: the screen stops asking, monitoring goes on. See [MonitorState.stage]. */
    @Synchronized
    fun acknowledge() {
        acknowledged = true
    }

    /** "Done" on C7, or "Stop following": monitoring ends, the probe stays saved. */
    @Synchronized
    fun stop(ending: Ending = Ending.STOPPED): NextStep = end(ending)

    /** The cook screen's state at [nowMillis]. */
    @Synchronized
    fun state(nowMillis: Long): MonitorState {
        val now = nowMillis.toULong()
        val snapshot = monitored.snapshot()
        if (snapshot.cook != null) restoredStartCore = null
        val link = linkView(monitored.linkState(now))
        val stage = stage(snapshot, monitored.remainingTime(now))
        // No cook known yet, after a restart, says nothing about a "Got it" given before.
        if (stage !is CookStage.TargetReached && stage != CookStage.NoCook) {
            acknowledged = false
            restoredAcknowledged = false
        }
        val heard = link == LinkView.Heard
        return MonitorState(
            stage = stage,
            link = link,
            values = values(snapshot),
            phoneSignal = signalLevel(phoneDbm).takeIf { heard },
            probeSignal = signalLevel(snapshot.signalDbm?.toInt()).takeIf { heard },
            ended = ending,
            frameProblem = monitored.frameProblem(),
        )
    }

    /**
     * Ends monitoring, then frees the core's monitor: a call that comes after, from a Bluetooth
     * callback already on its way, finds monitoring ended and leaves the core alone.
     */
    @Synchronized
    override fun close() {
        ending = ending ?: Ending.STOPPED
        monitored.close()
    }

    private fun end(why: Ending): NextStep {
        ending = ending ?: why
        return NextStep.End(ending!!)
    }

    /**
     * No cook under way and no target set, or the probe unheard or lost, at [atMillis]. A cook that
     * ended has its own delay, its cool-down's [COOL_DOWN_MILLIS].
     */
    private fun nothingToMonitor(atMillis: Long): Boolean {
        if (summary != null) return false
        val now = atMillis.toULong()
        return lostAlert || monitored.linkState(now) != LinkState.Connected ||
            !monitored.cookUnderWay() && stage(monitored.snapshot(), monitored.remainingTime(now)) == CookStage.NoCook
    }

    private fun observe(events: List<CookEvent>, atMillis: Long) {
        val targetCelsius = monitored.snapshot().cook?.targetCelsius
        for (event in events) {
            // The "Got it" given before the restart answers the core's target reached again.
            if (event == CookEvent.TargetReached && restoredAcknowledged) {
                restoredAcknowledged = false
                continue
            }
            alerts += alertChanges(listOf(event), targetCelsius)
            when (event) {
                CookEvent.ProbeLost -> lostAlert = true
                CookEvent.ProbeFound -> lostAlert = false
                is CookEvent.CookEnded -> {
                    summary = event
                    cookEndedAtMillis = atMillis
                }
                CookEvent.TargetReached -> acknowledged = false
            }
        }
    }

    private fun linkView(state: LinkState): LinkView {
        val lastHeard = monitored.lastHeardMillis()?.toLong()
        return when {
            busy -> LinkView.Busy
            state == LinkState.Docked -> LinkView.Docked
            lostAlert -> LinkView.Lost(lastHeard)
            state == LinkState.Connected -> LinkView.Heard
            else -> LinkView.Unheard(lastHeard)
        }
    }

    private fun stage(snapshot: Snapshot, remaining: RemainingTime): CookStage {
        summary?.let { return CookStage.Ended(it.summary) }
        return when (remaining) {
            RemainingTime.Inactive ->
                if (snapshot.cook?.state == CookState.TargetSet) CookStage.NotStarted else CookStage.NoCook
            is RemainingTime.Estimating -> CookStage.Estimating(remaining.elapsedCookingSeconds?.toLong())
            is RemainingTime.Approximate -> CookStage.About(remaining.minutes.toInt())
            is RemainingTime.Precise ->
                CookStage.Countdown(remaining.remainingSeconds.toLong(), remaining.endsAtMillis.toLong())
            RemainingTime.Done ->
                CookStage.TargetReached(monitored.timeToTargetSeconds()?.toLong(), acknowledged)
        }
    }

    private fun values(snapshot: Snapshot): CookValues = CookValues(
        coreCelsius = snapshot.channels.firstOrNull { it.kind == ChannelKind.CORE }?.celsius,
        ambientCelsius = snapshot.channels.firstOrNull { it.kind == ChannelKind.AMBIENT }?.celsius,
        targetCelsius = snapshot.cook?.targetCelsius,
        startCoreCelsius = monitored.startCoreCelsius() ?: restoredStartCore,
        batteryPercent = snapshot.batteryPercent?.toInt(),
        elapsedSeconds = snapshot.cook?.elapsedCookingSeconds?.toLong(),
    )

    companion object {
        /**
         * How long monitoring follows the dish's cool-down once the cook ended, on its summary (C7),
         * before it ends on its own, whatever the core reads: 2 hours.
         */
        const val COOL_DOWN_MILLIS: Long = 2 * 60 * 60 * 1000L

        /**
         * How long monitoring goes on with nothing to follow, no cook or the probe unheard, before
         * it ends on its own: 30 minutes.
         */
        const val NOTHING_TO_MONITOR_MILLIS: Long = 30 * 60 * 1000L

        /**
         * The level of a signal reported at [reportedDbm], for either link the cook screen shows,
         * or null when the radio did not measure it: Android's reading of the charger, and the
         * charger's of the probe, take the same thresholds.
         */
        private fun signalLevel(reportedDbm: Int?): ScanSignalLevel? =
            reportedDbm?.let(::measuredRssi)?.let { scanSignalLevel(it.toInt()) }
    }
}

/** Why monitoring ended. */
enum class Ending {
    /** The probe is back in its charger (D7). */
    DOCKED,

    /** "Done" on the cook's summary (C7). */
    DONE,

    /** "Stop following". */
    STOPPED,

    /** [CookMonitor.COOL_DOWN_MILLIS] passed since the cook ended, without "Done" (C7). */
    COOL_DOWN_OVER,

    /**
     * No cook under way, or the probe unheard, for [CookMonitor.NOTHING_TO_MONITOR_MILLIS]: the
     * probe was left out of its charger, or is out of reach for good.
     */
    NOTHING_TO_MONITOR,
}

/** What the cook screen shows. */
data class MonitorState(
    val stage: CookStage,
    val link: LinkView,
    val values: CookValues,
    /** How well the phone hears the charger, while the probe is heard; null otherwise. */
    val phoneSignal: ScanSignalLevel?,
    /** How well the charger hears the probe, while the probe is heard; null otherwise. */
    val probeSignal: ScanSignalLevel?,
    val ended: Ending?,
    /**
     * The frames of one content that the driver keeps rejecting, three in a row at least, across
     * connections; null once one of them arrives whole. The screen shows it whatever the stage and
     * the link.
     */
    val frameProblem: FrameProblem? = null,
)

/**
 * A frame the driver rejected: from [characteristic], [length] bytes long, why, and the frame
 * problem it is part of once three in a row of its content were; null before. No device address
 * or serial: it may go to the log as it is.
 */
data class RejectedFrame(
    val characteristic: UUID,
    val length: Int,
    val error: FrameException,
    val problem: FrameProblem?,
) {
    /** One line for the log: the characteristic, why it was rejected, and the problem's text. */
    val description: String
        get() {
            val why = when (error) {
                is FrameException.WrongLength -> "$length bytes, ${error.expected} expected"
                is FrameException.BadChecksum -> "$length bytes, checksum does not match"
            }
            return "Frame rejected from $characteristic: $why; ${problem?.text ?: "no frame problem yet"}"
        }
}

/** Where the cook stands, from the core's remaining time and cook events (C1 to C7). */
sealed interface CookStage {
    /** C1: no cook under way. */
    data object NoCook : CookStage

    /** C2: a target is set, the cook has not started. */
    data object NotStarted : CookStage

    /** C3: cooking, no estimate yet. */
    data class Estimating(val elapsedSeconds: Long?) : CookStage

    /** C4: about N minutes, while estimates settle. */
    data class About(val minutes: Int) : CookStage

    /** C5: a countdown, and the time of day it ends at, on the monotonic clock. */
    data class Countdown(val remainingSeconds: Long, val endsAtMillis: Long) : CookStage

    /** C6: the target is reached; [acknowledged] once the person tapped "Got it". */
    data class TargetReached(val timeToTargetSeconds: Long?, val acknowledged: Boolean) : CookStage

    /** C7: the cook ended. */
    data class Ended(val summary: CookSummary) : CookStage
}

/** Whether the probe is heard, as the cook screen says it (D5 to D8). */
sealed interface LinkView {
    /** Heard: the values are live. */
    data object Heard : LinkView

    /** D5: waiting for the probe; [lastHeardMillis] is null before any reading. */
    data class Unheard(val lastHeardMillis: Long?) : LinkView

    /** D6: the core raised probe lost. */
    data class Lost(val lastHeardMillis: Long?) : LinkView

    /** D8: the charger refused the phone. */
    data object Busy : LinkView

    /** D7: the probe is in its charger. */
    data object Docked : LinkView
}

/** The cook's values, the last known while the probe is unheard. */
data class CookValues(
    val coreCelsius: Float?,
    val ambientCelsius: Float?,
    val targetCelsius: Float?,
    /** The core at the start of cooking: the progress runs from it to the target. */
    val startCoreCelsius: Float?,
    val batteryPercent: Int?,
    /** How long the probe has cooked, as it reports it. */
    val elapsedSeconds: Long?,
)
