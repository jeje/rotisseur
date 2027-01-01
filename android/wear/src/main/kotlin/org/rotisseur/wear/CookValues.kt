// What every surface of the watch shows of a relayed cook, so that the cook screen, the ongoing
// activity, the tile and the complication agree: the phone's values, read as they came, and the
// lines of the phone's notification. Nothing here computes a value.
package org.rotisseur.wear

import android.content.Context
import org.rotisseur.watchmessage.WatchCook
import org.rotisseur.watchmessage.WatchCooks
import org.rotisseur.watchmessage.WatchLine
import org.rotisseur.watchmessage.WatchState
import org.rotisseur.ui.R as UiR

/** The opacity of what the phone said before it went unheard. */
internal const val STALE_ALPHA = 0.38f

/** What a surface shows for a value the phone did not send, as the phone's notification does. */
internal const val NO_VALUE = "–"

/**
 * Whether the cook is under way: ongoing on the phone, which does not say "No cook under way" of it,
 * as it does of a probe at rest. A cook that has ended, cooling down, is no longer under way.
 */
internal val WatchCook.underWay: Boolean
    get() = state.let { it is WatchState.Ongoing && it.line != WatchLine.NoCook }

/** The cook under way that the ongoing activity shows, the first in the phone's order; none when nothing cooks. */
internal fun WatchCooks.firstUnderWay(): WatchCook? = cooks.firstOrNull { it.underWay }

/** The cook the tile and the complication show: the first under way, else the first relayed. */
internal fun WatchCooks.shown(): WatchCook? = firstUnderWay() ?: cooks.firstOrNull()

internal fun WatchState.core(): Int? = when (this) {
    is WatchState.Ongoing -> coreCelsius
    is WatchState.Ended -> coreCelsius
}

internal fun WatchState.target(): Int? = when (this) {
    is WatchState.Ongoing -> targetCelsius
    is WatchState.Ended -> targetCelsius
}

/** How far the core has come from its start towards the target, from 0 to 1: the phone's progress bar. */
internal fun WatchState.fraction(): Float = when (this) {
    is WatchState.Ongoing -> progress?.takeIf { it.max > 0 }?.let { it.current.toFloat() / it.max }?.coerceIn(0f, 1f) ?: 0f
    is WatchState.Ended -> if (targetReached) 1f else 0f
}

/** "Target 65 °C". */
internal fun Context.targetLabel(target: Int): String =
    getString(UiR.string.notification_detail, getString(UiR.string.label_target), temperature(target))

/** "13 min left · ready around 19:42", or "Cooling" once the cook has ended. */
internal fun Context.stageLine(state: WatchState): String =
    cookText(state).let { if (state is WatchState.Ended) it.title else it.text }

/** The ambient and the elapsed time; once ended, the core and its peak, then the cook's outcome. */
internal fun Context.details(state: WatchState): List<String> =
    cookText(state).let { if (state is WatchState.Ended) listOf(it.text) + it.details else it.details }

/**
 * The cook in a few characters, for the watch face: the phone's chip, such as "13 min", else the
 * core, such as "41 °C", else a dash.
 */
internal fun Context.shortStatus(state: WatchState): String =
    (state as? WatchState.Ongoing)?.chip ?: state.core()?.let(::temperature) ?: NO_VALUE

/**
 * The ongoing activity's status: the short status, then the probe's short label, which the phone
 * sends only with several cooks, "13 min · Thermomix (2)". The time comes first, so that a card
 * too narrow for both cuts the label, not the time.
 */
internal fun Context.ongoingStatus(cook: WatchCook): String =
    shortStatus(cook.state).let { status -> cook.label?.let { getString(UiR.string.notification_joined, status, it) } ?: status }
