// What the phone tells the watch of its cooks (`watch-companion` › Values computed once, on the
// phone; No identifier leaves the phone): each cook's notification, as `:monitoring` decided it,
// with the countdown's end on the phone's wall clock, and a probe's short label only while several
// cooks are followed. The probe's address never leaves the phone.
package org.rotisseur.cook

import org.rotisseur.monitoring.CookNotification
import org.rotisseur.monitoring.NotificationLine
import org.rotisseur.monitoring.notification
import org.rotisseur.watchmessage.WatchCook
import org.rotisseur.watchmessage.WatchLine
import org.rotisseur.watchmessage.WatchProgress
import org.rotisseur.watchmessage.WatchState
import uniffi.rotisseur_uniffi.shortLabel

/**
 * The cooks of [readings], in their order, for the watch; [wallClock] turns a monotonic time into the wall clock, and
 * [shortLabel] shortens a probe's label for the watch's screen from its driver's key: the core's, which tests on
 * Robolectric's Android replace.
 */
fun watchCooksOf(
    readings: Collection<MonitorReading>,
    wallClock: (Long) -> Long = ::wallClock,
    shortLabel: (driverKey: String, label: String) -> String = ::shortLabel,
): List<WatchCook> =
    watchCooksOf(readings.map { shortLabel(it.probe.driverKey, it.probe.label) to it.state.notification() }, wallClock)

/** The cooks of [notifications], each a probe's short label and its notification, for the watch. */
fun watchCooksOf(notifications: List<Pair<String, CookNotification>>, wallClock: (Long) -> Long): List<WatchCook> {
    val several = notifications.size > 1
    return notifications.map { (label, notification) -> WatchCook(label.takeIf { several }, notification.toWatch(wallClock)) }
}

private fun CookNotification.toWatch(wallClock: (Long) -> Long): WatchState = when (this) {
    is CookNotification.Ongoing -> WatchState.Ongoing(
        coreCelsius = coreCelsius,
        targetCelsius = targetCelsius,
        line = line.toWatch(wallClock),
        progress = progress?.let { WatchProgress(it.max, it.current) },
        chip = chip,
        ambientCelsius = ambientCelsius,
        elapsedMinutes = elapsedMinutes,
    )
    is CookNotification.Ended -> WatchState.Ended(targetCelsius, targetReached, minutesToTarget, peakCoreCelsius, coreCelsius)
}

private fun NotificationLine.toWatch(wallClock: (Long) -> Long): WatchLine = when (this) {
    NotificationLine.NoCook -> WatchLine.NoCook
    NotificationLine.NotStarted -> WatchLine.NotStarted
    is NotificationLine.Estimating -> WatchLine.Estimating(elapsedMinutes)
    is NotificationLine.About -> WatchLine.About(minutes)
    // To the minute the phone's clock shows: the same end, read twice, is the same message.
    is NotificationLine.Countdown -> WatchLine.Countdown(minutesLeft, Math.floorDiv(wallClock(endsAtMillis), MINUTE) * MINUTE)
    is NotificationLine.TargetReached -> WatchLine.TargetReached(minutesToTarget)
    NotificationLine.ProbeLost -> WatchLine.ProbeLost
    NotificationLine.ChargerBusy -> WatchLine.ChargerBusy
}

private const val MINUTE = 60_000L
