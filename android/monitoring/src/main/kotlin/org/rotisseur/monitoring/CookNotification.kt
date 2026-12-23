// What the notifications of a monitored cook say (`cook-notification`, `cook-alerts`, docs/UX.md
// E1 to E9), decided on a JDK from the monitoring's state and the core's cook events. The values
// are rounded here, once for every client; the app only puts them in words, in the person's
// language, and hands them to Android.
package org.rotisseur.monitoring

import kotlin.math.abs
import kotlin.math.roundToInt
import uniffi.rotisseur_uniffi.CookEvent

/** The notification of a monitored cook: ongoing while it is under way, a summary once it ended. */
sealed interface CookNotification {
    /**
     * E1 to E5: the core against the target as the title, a [line] of text, the [progress] from
     * the starting core to the target, the Live Update [chip], and the expanded details.
     */
    data class Ongoing(
        val coreCelsius: Int?,
        val targetCelsius: Int?,
        val line: NotificationLine,
        val progress: NotificationProgress?,
        /** The Live Update chip's text, at most [CHIP_LENGTH] characters; null for the icon alone. */
        val chip: String?,
        val ambientCelsius: Int?,
        val elapsedMinutes: Int?,
    ) : CookNotification

    /** E8: the cook's summary, which replaces the ongoing notification. */
    data class Ended(
        val targetCelsius: Int?,
        val targetReached: Boolean,
        /** The time to target to the nearest minute (1594 s give 27 min), when the summary has one. */
        val minutesToTarget: Int?,
        val peakCoreCelsius: Int?,
    ) : CookNotification
}

/** The ongoing notification's text, by stage (E1 to E5) or by link when the probe is not heard. */
sealed interface NotificationLine {
    /** No cook under way (C1). */
    data object NoCook : NotificationLine

    /** A target set, the cook not started (C2). */
    data object NotStarted : NotificationLine

    /** E4: "Estimating · cooking for 3 min". */
    data class Estimating(val elapsedMinutes: Int?) : NotificationLine

    /** E5: "about 15 min left". */
    data class About(val minutes: Int) : NotificationLine

    /**
     * E3: "Ready around 19:42", and the countdown to [endsAtMillis], on the monotonic clock, which
     * Android's chronometer counts itself (D-73): no text rewritten every second.
     */
    data class Countdown(val endsAtMillis: Long) : NotificationLine

    /** The target reached (C6), in [minutesToTarget] when the core has a time to target. */
    data class TargetReached(val minutesToTarget: Int?) : NotificationLine

    /** The probe lost (D6): its alert E7 is out. */
    data object ProbeLost : NotificationLine

    /** The charger serving two devices already (D8). */
    data object ChargerBusy : NotificationLine
}

/**
 * The progress segment, in tenths of a degree from the starting core: [current] out of [max], the
 * target at the end. [reached] once the core is at the target.
 */
data class NotificationProgress(val max: Int, val current: Int) {
    val reached: Boolean get() = current >= max

    /**
     * Where the Live Update marks the target: a tenth of a degree before the end of the bar, since
     * Android drops a point at either end; null for a segment too short to hold one.
     */
    val targetPoint: Int? get() = (max - 1).takeIf { it > 0 }
}

/** The Live Update chip's longest text: Android shows 7 characters, docs/UX.md. */
const val CHIP_LENGTH = 7

/**
 * How far a countdown's end may move before its notification is posted again: Android counts the
 * countdown down itself, and the core's end moves by under a second from one tick to the next as
 * the estimate settles.
 */
const val END_TOLERANCE_MILLIS = 5_000L

/** The notification of this state. */
fun MonitorState.notification(): CookNotification {
    val stage = stage
    if (stage is CookStage.Ended) {
        val summary = stage.summary
        return CookNotification.Ended(
            targetCelsius = summary.targetCelsius?.roundToInt(),
            targetReached = summary.targetReached,
            minutesToTarget = summary.timeToTargetSeconds?.toLong()?.let(::nearestMinute),
            peakCoreCelsius = summary.peakCoreCelsius?.roundToInt(),
        )
    }
    return CookNotification.Ongoing(
        coreCelsius = values.coreCelsius?.roundToInt(),
        targetCelsius = values.targetCelsius?.roundToInt(),
        line = line(stage, link),
        // Once reached, the segment stays full while the core cools in the resting dish.
        progress = progress(values)?.let { if (stage is CookStage.TargetReached) it.copy(current = it.max) else it },
        chip = chip(stage),
        ambientCelsius = values.ambientCelsius?.roundToInt(),
        elapsedMinutes = values.elapsedSeconds?.let { (it / 60).toInt() },
    )
}

/**
 * Whether this notification says what [shown], the one last posted, says: the same values, and a
 * countdown ending within [END_TOLERANCE_MILLIS] of it. Only a notification that says something
 * else is worth posting again.
 */
fun CookNotification.sameAs(shown: CookNotification?): Boolean {
    if (this !is CookNotification.Ongoing || shown !is CookNotification.Ongoing) return this == shown
    val line = line
    val shownLine = shown.line
    if (line !is NotificationLine.Countdown || shownLine !is NotificationLine.Countdown) return this == shown
    return abs(line.endsAtMillis - shownLine.endsAtMillis) < END_TOLERANCE_MILLIS && copy(line = shownLine) == shown
}

/** What the alert notifications do on the core's cook events (E6, E7). */
sealed interface AlertChange {
    /** E6: rings and vibrates until "Got it". */
    data class TargetReached(val targetCelsius: Int?) : AlertChange

    /** E7: the probe is lost. */
    data object ProbeLost : AlertChange

    /** E7 is withdrawn: the probe is heard again or docked, or its cook is over. */
    data object ProbeLostWithdrawn : AlertChange

    /** E6 is withdrawn, "Got it" or not: the cook is over, the dish out (D-98). */
    data object TargetReachedWithdrawn : AlertChange
}

/**
 * The alert changes of the core's [events], in their order; [targetCelsius] is the cook's target
 * when they were handed out. When an alert is due is the core's to decide (`cook-events`): this
 * only says which notification each event raises or withdraws.
 */
fun alertChanges(events: List<CookEvent>, targetCelsius: Float?): List<AlertChange> = events.flatMap { event ->
    when (event) {
        CookEvent.TargetReached -> listOf(AlertChange.TargetReached(targetCelsius?.roundToInt()))
        CookEvent.ProbeLost -> listOf(AlertChange.ProbeLost)
        CookEvent.ProbeFound -> listOf(AlertChange.ProbeLostWithdrawn)
        is CookEvent.CookEnded -> listOf(AlertChange.ProbeLostWithdrawn, AlertChange.TargetReachedWithdrawn)
    }
}

/**
 * The chip of an approximate time, "~15 min" or "~2 h" from 100 minutes on, a no-break space
 * before the unit; null for the icon alone, and for a countdown, which Android's chronometer shows
 * in the chip itself (D-73).
 */
fun chip(stage: CookStage): String? = when (stage) {
    is CookStage.About ->
        if (stage.minutes < 100) "~${stage.minutes} min" else "~${(stage.minutes + 30) / 60} h"
    else -> null
}

/** Seconds to the nearest minute, as docs/UX.md shows a duration: 1594 s give 27 min. */
fun nearestMinute(seconds: Long): Int = ((seconds + 30) / 60).toInt()

private fun line(stage: CookStage, link: LinkView): NotificationLine = when {
    link is LinkView.Lost -> NotificationLine.ProbeLost
    link == LinkView.Busy -> NotificationLine.ChargerBusy
    else -> when (stage) {
        CookStage.NoCook -> NotificationLine.NoCook
        CookStage.NotStarted -> NotificationLine.NotStarted
        is CookStage.Estimating -> NotificationLine.Estimating(stage.elapsedSeconds?.let { (it / 60).toInt() })
        is CookStage.About -> NotificationLine.About(stage.minutes)
        is CookStage.Countdown -> NotificationLine.Countdown(stage.endsAtMillis)
        is CookStage.TargetReached -> NotificationLine.TargetReached(stage.timeToTargetSeconds?.let(::nearestMinute))
        is CookStage.Ended -> error("an ended cook has its own notification")
    }
}

private fun progress(values: CookValues): NotificationProgress? {
    val start = values.startCoreCelsius ?: return null
    val target = values.targetCelsius ?: return null
    val core = values.coreCelsius ?: return null
    val max = ((target - start) * 10).roundToInt()
    if (max <= 0) return null
    return NotificationProgress(max, ((core - start) * 10).roundToInt().coerceIn(0, max))
}
