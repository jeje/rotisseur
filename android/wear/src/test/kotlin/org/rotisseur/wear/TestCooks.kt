package org.rotisseur.wear

import java.time.Instant
import java.util.TimeZone
import org.rotisseur.watchmessage.WatchCook
import org.rotisseur.watchmessage.WatchCooks
import org.rotisseur.watchmessage.WatchLine
import org.rotisseur.watchmessage.WatchProgress
import org.rotisseur.watchmessage.WatchState

/**
 * The Android release the screenshots run on: Robolectric renders blank screenshots on the
 * release the module compiles against (37), as in the ui module.
 */
internal const val SCREENSHOT_SDK = 36

/** The languages every screenshot is taken in. */
internal val LANGUAGES = listOf("en", "fr")

/** The time zone the cooks' end times are shown in, the same on every machine. */
internal val ZONE: TimeZone = TimeZone.getTimeZone("UTC")

/** When the watch kept the phone's message, on its wall clock. */
internal const val RECEIVED_AT = 1_000_000L

/** A cook under way, its values those of docs/UX.md's examples. */
internal val COUNTDOWN = WatchState.Ongoing(
    coreCelsius = 52,
    targetCelsius = 65,
    line = WatchLine.Countdown(minutesLeft = 13, readyAtMillis = Instant.parse("2026-01-01T19:42:00Z").toEpochMilli()),
    progress = WatchProgress(max = 56, current = 43),
    chip = "13 min",
    ambientCelsius = 162,
    elapsedMinutes = 18,
)

internal val ESTIMATING = WatchState.Ongoing(
    coreCelsius = 9,
    targetCelsius = 65,
    line = WatchLine.Estimating(3),
    progress = null,
    chip = null,
    ambientCelsius = 182,
    elapsedMinutes = 3,
)

/** The cool-down after a cook that reached its target, as docs/UX.md's E8. */
internal val COOLING = WatchState.Ended(
    targetCelsius = 65,
    targetReached = true,
    minutesToTarget = 27,
    peakCoreCelsius = 96,
    coreCelsius = 76,
)

/** Two cooks under way, each under its probe's name as the phone relays them. */
internal val TWO_COOKS = listOf(WatchCook("Thermomix", COUNTDOWN), WatchCook("Thermomix (2)", ESTIMATING))

/** A probe followed at rest, out of any dish: the phone says "No cook under way" of it. */
internal val AT_REST = WatchState.Ongoing(
    coreCelsius = 21,
    targetCelsius = null,
    line = WatchLine.NoCook,
    progress = null,
    chip = null,
    ambientCelsius = null,
    elapsedMinutes = null,
)

/** A probe at rest first in the phone's order, then a cook under way. */
internal val AT_REST_THEN_COUNTDOWN = listOf(WatchCook("Thermomix", AT_REST), WatchCook("Thermomix (2)", COUNTDOWN))

/** Nothing under way: a probe at rest, then a cook cooling down. */
internal val NOTHING_UNDER_WAY = listOf(WatchCook("Thermomix", AT_REST), WatchCook("Thermomix (2)", COOLING))

/** [cooks] as the watch kept them at [RECEIVED_AT]. */
internal fun received(cooks: List<WatchCook>) = Received(WatchCooks(sentAtMillis = RECEIVED_AT, cooks = cooks), RECEIVED_AT)
