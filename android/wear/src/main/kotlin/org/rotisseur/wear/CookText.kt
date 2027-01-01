// A relayed cook in the words of the phone's notification (`watch-companion` › Values computed
// once, on the phone): the same functions of `:ui`, fed with the phone's values, in the watch's
// language and time format. Nothing here computes a value.
package org.rotisseur.wear

import android.content.Context
import android.text.format.DateFormat
import androidx.wear.compose.material3.TimeTextDefaults
import java.time.ZoneId
import java.util.Calendar
import java.util.TimeZone
import org.rotisseur.ui.notification.EndedNotification
import org.rotisseur.ui.notification.NotificationStage
import org.rotisseur.ui.notification.NotificationText
import org.rotisseur.ui.notification.OngoingNotification
import org.rotisseur.ui.notification.coolingText
import org.rotisseur.ui.notification.ongoingText
import org.rotisseur.watchmessage.WatchLine
import org.rotisseur.watchmessage.WatchState
import org.rotisseur.ui.R as UiR

/** What the phone's ongoing notification says of [state]: its title, its stage's text and its details. */
fun Context.cookText(state: WatchState): NotificationText = when (state) {
    is WatchState.Ongoing -> resources.ongoingText(
        OngoingNotification(state.coreCelsius, state.targetCelsius, stage(state.line), state.ambientCelsius, state.elapsedMinutes),
    )
    // Titled "Cooling", as the phone's ongoing notification during the cool-down.
    is WatchState.Ended -> resources.coolingText(
        EndedNotification(state.targetCelsius, state.targetReached, state.minutesToTarget, state.peakCoreCelsius, state.coreCelsius),
    )
}

/** "52 °C", as the phone writes a temperature. */
fun Context.temperature(celsius: Int): String = getString(UiR.string.temperature_celsius, celsius)

/**
 * [atMillis], on the wall clock, as the clock at the top of the screen shows it: "19:42", or "7:42"
 * on a 12-hour watch. The pattern and the formatter are `TimeTextDefaults.timeFormat()`'s and its
 * time source's, which need a composition: the tile, the complication and the ongoing activity
 * have none. The pattern is an ICU one, which `java.time` does not read in full.
 */
fun Context.timeOfDay(atMillis: Long, zone: ZoneId = ZoneId.systemDefault()): String {
    val locale = resources.configuration.locales[0]
    val skeleton = if (DateFormat.is24HourFormat(this)) TimeTextDefaults.TimeFormat24Hours else TimeTextDefaults.TimeFormat12Hours
    val pattern = DateFormat.getBestDateTimePattern(locale, skeleton).replace("a", "").trim()
    val calendar = Calendar.getInstance(TimeZone.getTimeZone(zone), locale).apply { timeInMillis = atMillis }
    return DateFormat.format(pattern, calendar).toString()
}

private fun Context.stage(line: WatchLine): NotificationStage = when (line) {
    WatchLine.NoCook -> NotificationStage.NoCook
    WatchLine.NotStarted -> NotificationStage.NotStarted
    is WatchLine.Estimating -> NotificationStage.Estimating(line.elapsedMinutes)
    is WatchLine.About -> NotificationStage.About(line.minutes)
    is WatchLine.Countdown -> NotificationStage.Countdown(line.minutesLeft, timeOfDay(line.readyAtMillis))
    is WatchLine.TargetReached -> NotificationStage.TargetReached(line.minutesToTarget)
    WatchLine.ProbeLost -> NotificationStage.ProbeLost
    WatchLine.ChargerBusy -> NotificationStage.ChargerBusy
}
