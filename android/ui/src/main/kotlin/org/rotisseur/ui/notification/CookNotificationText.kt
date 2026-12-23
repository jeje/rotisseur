// The words of a monitored cook's notifications (docs/UX.md, Notifications and alerts, E1 to E9),
// in the person's language. The values come rounded from the monitoring module, through the app;
// these functions only put them in words, from resources, as Android builds a notification outside
// any composition.
package org.rotisseur.ui.notification

import android.content.res.Resources
import org.rotisseur.ui.R

/** The ongoing notification's text, by stage, or by link when the probe is not heard. */
sealed interface NotificationStage {
    /** No cook under way (C1). */
    data object NoCook : NotificationStage

    /** A target set, the cook not started (C2). */
    data object NotStarted : NotificationStage

    /** E4: estimating, cooking for [elapsedMinutes] when the probe reports it. */
    data class Estimating(val elapsedMinutes: Int?) : NotificationStage

    /** E5: about [minutes] left. */
    data class About(val minutes: Int) : NotificationStage

    /**
     * E3: [minutesLeft], rounded up, and ready around [readyAround], a time in the phone's format.
     * Posted again as the minutes change, without a chronometer.
     */
    data class Countdown(val minutesLeft: Int, val readyAround: String) : NotificationStage

    /** The target reached (C6), in [minutesToTarget] when the core has a time to target. */
    data class TargetReached(val minutesToTarget: Int?) : NotificationStage

    /** The probe lost (D6), while alert E7 is out. */
    data object ProbeLost : NotificationStage

    /** The charger refused the phone (D8). */
    data object ChargerBusy : NotificationStage
}

/** E1 to E5: what the ongoing notification says, in whole degrees and minutes. */
data class OngoingNotification(
    val coreCelsius: Int?,
    val targetCelsius: Int?,
    val stage: NotificationStage,
    val ambientCelsius: Int?,
    val elapsedMinutes: Int?,
)

/** E8: the summary of a cook that ended; a value the core does not know is null. */
data class EndedNotification(
    val targetCelsius: Int?,
    val targetReached: Boolean,
    val minutesToTarget: Int?,
    val peakCoreCelsius: Int?,
)

/**
 * A notification's words: its [title], its [text], and the [details] that the classic notification
 * shows once expanded; a Live Update leaves them to the app.
 */
data class NotificationText(val title: String, val text: String, val details: List<String> = emptyList())

/** E1 to E5: "44 °C → 65 °C", "14 min left · ready around 15:38", the ambient and the elapsed time. */
fun Resources.ongoingText(notification: OngoingNotification): NotificationText {
    val core = notification.coreCelsius?.let(::temperature) ?: (NO_VALUE + " " + getString(R.string.unit_celsius))
    val title = notification.targetCelsius?.let { getString(R.string.notification_title, core, temperature(it)) }
        ?: core
    val details = listOfNotNull(
        notification.ambientCelsius?.let {
            getString(R.string.notification_detail, getString(R.string.label_ambient_probe), temperature(it))
        },
        notification.elapsedMinutes?.let {
            getString(R.string.notification_detail, getString(R.string.label_elapsed), duration(it))
        },
    )
    return NotificationText(title, stageText(notification.stage), details)
}

/** E6: "Target reached: 65 °C", "Take the dish out." */
fun Resources.targetReachedText(targetCelsius: Int?): NotificationText = NotificationText(
    targetCelsius?.let { getString(R.string.target_reached_title, temperature(it)) }
        ?: getString(R.string.chip_target_reached),
    getString(R.string.target_reached_text),
)

/** E7: "Probe lost", and where to bring the phone. */
fun Resources.probeLostText(): NotificationText =
    NotificationText(getString(R.string.probe_lost_title), getString(R.string.alert_probe_lost_text))

/** E8: "Cook ended", "65 °C reached in 27 min · peak core 70 °C" and its variants. */
fun Resources.endedText(notification: EndedNotification): NotificationText {
    val target = notification.targetCelsius?.let(::temperature)
    val outcome = when {
        target == null -> null
        !notification.targetReached -> getString(R.string.ended_stopped_before, target)
        notification.minutesToTarget != null ->
            getString(R.string.ended_reached_in, target, duration(notification.minutesToTarget))
        else -> getString(R.string.ended_reached, target)
    }
    val peak = notification.peakCoreCelsius?.let { getString(R.string.ended_peak_core, temperature(it)) }
    val text = when {
        outcome != null && peak != null -> getString(R.string.notification_joined, outcome, peak)
        else -> outcome ?: peak?.replaceFirstChar { it.titlecase(configuration.locales[0]) }
            ?: getString(R.string.cook_ended_text)
    }
    return NotificationText(getString(R.string.chip_cook_ended), text)
}

/** The name of the ongoing notifications' channel, and of the alerts' channel. */
fun Resources.channelNames(): Pair<String, String> =
    getString(R.string.channel_cook_in_progress) to getString(R.string.channel_cook_alerts)

private fun Resources.stageText(stage: NotificationStage): String = when (stage) {
    NotificationStage.NoCook -> getString(R.string.no_cook_title)
    NotificationStage.NotStarted -> getString(R.string.not_started_title)
    is NotificationStage.Estimating ->
        stage.elapsedMinutes?.let { getString(R.string.notification_estimating, duration(it)) }
            ?: getString(R.string.estimating_title)
    is NotificationStage.About -> getString(R.string.notification_about, duration(stage.minutes))
    is NotificationStage.Countdown ->
        getString(R.string.notification_minutes_left, duration(stage.minutesLeft), stage.readyAround)
    is NotificationStage.TargetReached ->
        stage.minutesToTarget?.let { getString(R.string.reached_text, duration(it)) }
            ?: getString(R.string.chip_target_reached)
    NotificationStage.ProbeLost -> getString(R.string.probe_lost_title)
    NotificationStage.ChargerBusy -> getString(R.string.charger_busy_title)
}

private fun Resources.temperature(celsius: Int): String = getString(R.string.temperature_celsius, celsius)

/** A duration, "18 min", or "1 h 05 min" from an hour on, as the cook screen shows it. */
private fun Resources.duration(minutes: Int): String =
    if (minutes < 60) {
        getString(R.string.duration_minutes, minutes)
    } else {
        getString(R.string.duration_hours_minutes, minutes / 60, minutes % 60)
    }

private const val NO_VALUE = "–"
