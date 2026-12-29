// The cook screen: the whole round screen is a dial, its ring at the edge filling towards the
// target, the core in the largest numerals inside (`watch-companion` › Cook screen). Pure: it
// shows what it is given, in the words of the phone's notification.
package org.rotisseur.wear

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import androidx.wear.compose.foundation.lazy.TransformingLazyColumn
import androidx.wear.compose.foundation.lazy.TransformingLazyColumnItemScope
import androidx.wear.compose.foundation.lazy.rememberTransformingLazyColumnState
import androidx.wear.compose.material3.AppScaffold
import androidx.wear.compose.material3.CircularProgressIndicator
import androidx.wear.compose.material3.CircularProgressIndicatorDefaults
import androidx.wear.compose.material3.ColorScheme
import androidx.wear.compose.material3.Icon
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.ScreenScaffold
import androidx.wear.compose.material3.Text
import androidx.wear.compose.material3.TimeText
import androidx.wear.compose.material3.dynamicColorScheme
import androidx.wear.compose.material3.lazy.TransformationSpec
import androidx.wear.compose.material3.lazy.rememberTransformationSpec
import androidx.wear.compose.material3.lazy.transformedHeight
import kotlinx.coroutines.delay
import org.rotisseur.watchmessage.WatchCook
import org.rotisseur.watchmessage.WatchState
import org.rotisseur.watchmessage.isStale
import org.rotisseur.watchmessage.staleAtMillis
import org.rotisseur.ui.R as UiR

/** The opacity of what the phone said before it went unheard. */
private const val STALE_ALPHA = 0.38f

/** The degrees the ring leaves open at 12 o'clock for the time, as Wear's full-screen indicator. */
private const val TOP_GAP = 51f

/** Under this height, such as a 192 dp round screen, the type steps down one size. */
private val COMPACT_HEIGHT = 210.dp

/** How far one cook's block sits above the centre of the screen. */
private val LIFT = 10.dp

/** The watch's theme: the watch face's colours when the watch has them, Wear's default otherwise. */
@Composable
fun WatchTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = dynamicColorScheme(LocalContext.current) ?: ColorScheme(), content = content)
}

/**
 * The relayed [cooks]: one fills the dial, two share it half and half, more fall back to a list.
 * Greyed under "Phone out of reach" when [stale]. [timeText] is the watch's time at the top.
 */
@Composable
fun CookScreen(cooks: List<WatchCook>, stale: Boolean, timeText: @Composable () -> Unit = { TimeText() }) {
    AppScaffold(timeText = timeText) {
        if (cooks.size > 2) {
            CookList(cooks, stale)
        } else {
            ScreenScaffold { _ ->
                BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    val compact = maxHeight < COMPACT_HEIGHT
                    when (cooks.size) {
                        0 -> NoCook()
                        1 -> OneCook(cooks.single().state, stale, compact)
                        else -> TwoCooks(cooks[0], cooks[1], stale, compact)
                    }
                }
            }
        }
    }
}

/** One cook: the ring at the edge, the core in the largest numerals, its target, stage and details under it. */
@Composable
private fun OneCook(state: WatchState, stale: Boolean, compact: Boolean) {
    val type = MaterialTheme.typography
    val faded = Modifier.fadedWhen(stale)
    EdgeRing(state.fraction(), enabled = !stale)
    // A little above the centre, where the round screen is still wide for the lines under the core.
    Column(
        Modifier.offset(y = -LIFT).padding(horizontal = if (compact) 14.dp else 20.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Core(state, if (compact) type.numeralLarge else type.numeralExtraLarge, type.titleMedium, faded)
        state.target()?.let {
            Text(targetLabel(it), faded, color = MaterialTheme.colorScheme.primary, style = if (compact) type.labelMedium else type.labelLarge)
        }
        Spacer(Modifier.height(4.dp))
        // Out of reach, the phone's absence takes the stage's place, at full strength.
        Text(
            if (stale) stringResource(UiR.string.watch_phone_out_of_reach) else stageLine(state),
            textAlign = TextAlign.Center,
            color = if (stale) MaterialTheme.colorScheme.error else Color.Unspecified,
            maxLines = 2,
            style = type.bodySmall,
        )
        // One detail a line: the shortest sits lowest, where the round screen is narrowest.
        details(state).takeIf { it.isNotEmpty() }?.let {
            Text(
                it.joinToString("\n"),
                faded,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                style = if (compact) type.bodyExtraSmall else type.bodySmall,
            )
        }
    }
}

/**
 * Two cooks: the left half of the ring for the first, the right half for the second, both filling
 * upwards. Out of reach, the phone's absence takes the place of their stages, under them.
 */
@Composable
private fun TwoCooks(first: WatchCook, second: WatchCook, stale: Boolean, compact: Boolean) {
    val digits = if (compact) MaterialTheme.typography.numeralSmall else MaterialTheme.typography.numeralMedium
    EdgeRing(first.state.fraction(), enabled = !stale, startAngle = 105f, endAngle = 245f)
    EdgeRing(second.state.fraction(), enabled = !stale, Modifier.scale(scaleX = -1f, scaleY = 1f), startAngle = 105f, endAngle = 245f)
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Row(
            Modifier.fadedWhen(stale).fillMaxWidth().padding(horizontal = if (compact) 16.dp else 22.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            CookSummary(first, digits, Modifier.weight(1f), withStage = !stale)
            CookSummary(second, digits, Modifier.weight(1f), withStage = !stale)
        }
        if (stale) {
            Spacer(Modifier.height(4.dp))
            Text(
                stringResource(UiR.string.watch_phone_out_of_reach),
                Modifier.padding(horizontal = 28.dp),
                color = MaterialTheme.colorScheme.error,
                textAlign = TextAlign.Center,
                maxLines = 2,
                style = MaterialTheme.typography.bodySmall,
            )
        }
    }
}

/** Three cooks or more, rare: one under the other in a list that scrolls, so that none is left out. */
@Composable
private fun CookList(cooks: List<WatchCook>, stale: Boolean) {
    val listState = rememberTransformingLazyColumnState()
    val spec = rememberTransformationSpec()
    ScreenScaffold(scrollState = listState) { contentPadding ->
        TransformingLazyColumn(
            state = listState,
            contentPadding = contentPadding,
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (stale) {
                item {
                    Text(
                        stringResource(UiR.string.watch_phone_out_of_reach),
                        Modifier.fillMaxWidth().shrinkingAtEdges(this, spec).padding(horizontal = 20.dp),
                        color = MaterialTheme.colorScheme.error,
                        textAlign = TextAlign.Center,
                        style = MaterialTheme.typography.labelMedium,
                    )
                }
            }
            val faded = Modifier.fadedWhen(stale)
            cooks.forEach { cook ->
                item {
                    CookSummary(
                        cook,
                        MaterialTheme.typography.numeralSmall,
                        Modifier.fillMaxWidth().shrinkingAtEdges(this, spec).padding(horizontal = 20.dp).then(faded),
                        withStage = !stale,
                    )
                }
            }
        }
    }
}

/** What the phone said, dimmed once it went unheard. */
private fun Modifier.fadedWhen(stale: Boolean): Modifier = if (stale) alpha(STALE_ALPHA) else this

/** Shrinks and fades an item of a list as it scrolls towards the top or bottom edge of the round screen. */
private fun Modifier.shrinkingAtEdges(item: TransformingLazyColumnItemScope, spec: TransformationSpec): Modifier =
    transformedHeight(item, spec).graphicsLayer { with(item) { with(spec) { applyContainerTransformation(scrollProgress) } } }

/** A cook in short, beside or under others: its core, target, probe's name, and its chip or stage [withStage]. */
@Composable
private fun CookSummary(cook: WatchCook, digits: TextStyle, modifier: Modifier, withStage: Boolean) {
    val type = MaterialTheme.typography
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Core(cook.state, digits, type.labelMedium)
        cook.state.target()?.let {
            Text(LocalContext.current.temperature(it), color = MaterialTheme.colorScheme.primary, style = type.labelMedium)
        }
        cook.label?.let {
            Text(
                it,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                style = type.labelSmall,
            )
        }
        if (withStage) {
            Text(
                (cook.state as? WatchState.Ongoing)?.chip ?: stageLine(cook.state),
                textAlign = TextAlign.Center,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                style = type.labelSmall,
            )
        }
    }
}

/** No cook followed: the empty ring, the flame, and where to start one. Never stale. */
@Composable
private fun NoCook() {
    EdgeRing(0f, enabled = true)
    Column(Modifier.padding(horizontal = 34.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Icon(
            painterResource(UiR.drawable.ic_notification),
            contentDescription = null,
            modifier = Modifier.size(36.dp),
            tint = MaterialTheme.colorScheme.primary,
        )
        Spacer(Modifier.height(6.dp))
        Text(stringResource(UiR.string.no_cook_title), textAlign = TextAlign.Center, style = MaterialTheme.typography.titleMedium)
        Text(
            stringResource(UiR.string.watch_start_from_phone),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            style = MaterialTheme.typography.bodySmall,
        )
    }
}

/** The ring at the edge of the screen, open at the top for the time unless told otherwise. */
@Composable
private fun EdgeRing(
    fraction: Float,
    enabled: Boolean,
    modifier: Modifier = Modifier,
    startAngle: Float = 270f + TOP_GAP / 2,
    endAngle: Float = 270f - TOP_GAP / 2,
) {
    CircularProgressIndicator(
        progress = { fraction },
        modifier = modifier.fillMaxSize().padding(CircularProgressIndicatorDefaults.FullScreenPadding),
        enabled = enabled,
        startAngle = startAngle,
        endAngle = endAngle,
    )
}

/** The core in numerals, its unit small at their top right. */
@Composable
private fun Core(state: WatchState, digits: TextStyle, unit: TextStyle, modifier: Modifier = Modifier) {
    Row(modifier, verticalAlignment = Alignment.Top) {
        Text(state.core()?.toString() ?: "–", style = digits)
        Text(
            stringResource(UiR.string.unit_celsius),
            Modifier.padding(top = (digits.fontSize.value * 0.16f).dp, start = 2.dp),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            style = unit,
        )
    }
}

private fun WatchState.core(): Int? = when (this) {
    is WatchState.Ongoing -> coreCelsius
    is WatchState.Ended -> coreCelsius
}

private fun WatchState.target(): Int? = when (this) {
    is WatchState.Ongoing -> targetCelsius
    is WatchState.Ended -> targetCelsius
}

/** How far the core has come from its start towards the target, from 0 to 1: the phone's progress bar. */
private fun WatchState.fraction(): Float = when (this) {
    is WatchState.Ongoing -> progress?.takeIf { it.max > 0 }?.let { it.current.toFloat() / it.max }?.coerceIn(0f, 1f) ?: 0f
    is WatchState.Ended -> if (targetReached) 1f else 0f
}

@Composable
private fun targetLabel(target: Int): String =
    stringResource(UiR.string.notification_detail, stringResource(UiR.string.label_target), LocalContext.current.temperature(target))

/** "13 min left · ready around 19:42", or "Cooling" once the cook has ended. */
@Composable
private fun stageLine(state: WatchState): String =
    LocalContext.current.cookText(state).let { if (state is WatchState.Ended) it.title else it.text }

/** The ambient and the elapsed time; once ended, the core and its peak, then the cook's outcome. */
@Composable
private fun details(state: WatchState): List<String> =
    LocalContext.current.cookText(state).let { if (state is WatchState.Ended) listOf(it.text) + it.details else it.details }

/**
 * Whether [received] is stale, turning true by itself when the phone goes unheard. Reckoned again
 * each time the screen comes back to the front, since its timer does not run while the watch
 * sleeps. "No cook followed" never goes stale: the phone sends it once, with no heartbeat after.
 */
@Composable
fun rememberStale(received: Received?, now: () -> Long = System::currentTimeMillis): State<Boolean> {
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val receivedAtMillis = received?.takeIf { it.cooks.cooks.isNotEmpty() }?.receivedAtMillis
    return produceState(receivedAtMillis?.let { isStale(it, now()) } ?: false, receivedAtMillis, lifecycle) {
        if (receivedAtMillis == null) {
            value = false
            return@produceState
        }
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            val nowMillis = now()
            value = isStale(receivedAtMillis, nowMillis)
            if (!value) {
                delay(staleAtMillis(receivedAtMillis) - nowMillis)
                value = true
            }
        }
    }
}
