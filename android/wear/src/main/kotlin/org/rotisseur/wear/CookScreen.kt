// The cook screen: the whole round screen is a dial, its ring at the edge filling towards the
// target, the core in the largest numerals inside, one page a cook (`watch-companion` › Cook
// screen). Pure: it shows what it is given, in the words of the phone's notification.
package org.rotisseur.wear

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import androidx.wear.compose.foundation.CurvedTextStyle
import androidx.wear.compose.foundation.pager.HorizontalPager
import androidx.wear.compose.foundation.pager.rememberPagerState
import androidx.wear.compose.foundation.rotary.RotaryScrollableDefaults
import androidx.wear.compose.material3.AnimatedPage
import androidx.wear.compose.material3.AppScaffold
import androidx.wear.compose.material3.CircularProgressIndicator
import androidx.wear.compose.material3.CircularProgressIndicatorDefaults
import androidx.wear.compose.material3.ColorScheme
import androidx.wear.compose.material3.HorizontalPagerScaffold
import androidx.wear.compose.material3.Icon
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.ScreenScaffold
import androidx.wear.compose.material3.Text
import androidx.wear.compose.material3.TimeSource
import androidx.wear.compose.material3.TimeText
import androidx.wear.compose.material3.TimeTextDefaults
import androidx.wear.compose.material3.curvedText
import androidx.wear.compose.material3.timeTextCurvedText
import androidx.wear.compose.material3.timeTextSeparator
import androidx.wear.compose.material3.dynamicColorScheme
import kotlin.math.PI
import kotlinx.coroutines.delay
import org.rotisseur.watchmessage.WatchCook
import org.rotisseur.watchmessage.WatchState
import org.rotisseur.watchmessage.isStale
import org.rotisseur.watchmessage.staleAtMillis
import org.rotisseur.ui.R as UiR

/** The degrees the ring leaves open at 12 o'clock for the time, as Wear's full-screen indicator. */
internal const val TOP_GAP = 51f

/** The most the ring opens for a probe's name beside the time; a longer name ends in an ellipsis. */
private const val MAX_LABELLED_GAP = 150f

/** The degrees kept clear on either side of the probe's name and the time, between them and the ring. */
private const val GAP_MARGIN = 4f

/** The padding on either side of the dot between a probe's name and the time, as Wear's `timeTextSeparator`. */
private val SEPARATOR_PADDING = 4.dp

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
 * The relayed [cooks], each filling the dial on a page of its own, swiped through when there are
 * several. Greyed under "Phone out of reach" when [stale]. [timeSource] tells the time at the top.
 */
@Composable
fun CookScreen(
    cooks: List<WatchCook>,
    stale: Boolean,
    timeSource: TimeSource = TimeTextDefaults.rememberTimeSource(TimeTextDefaults.timeFormat()),
) {
    AppScaffold(timeText = { TimeText(timeSource = timeSource) }) {
        when (cooks.size) {
            0 -> CookPage(null, stale = false, timeSource) { _, gap -> NoCook(gap) }
            1 -> cooks.single().let { cook -> CookPage(cook.label, stale, timeSource) { compact, gap -> OneCook(cook, stale, compact, gap) } }
            else -> CookPager(cooks, stale, timeSource)
        }
    }
}

/**
 * Several cooks: one page each, in the order of the phone's notifications, the dots at the bottom
 * telling how many and which. A page follows its probe when a cook before it comes or goes; the
 * crown turns the pages too. Never turned by itself.
 */
@Composable
private fun CookPager(cooks: List<WatchCook>, stale: Boolean, timeSource: TimeSource) {
    val pagerState = rememberPagerState(pageCount = { cooks.size })
    val keys = pageKeys(cooks)
    HorizontalPagerScaffold(pagerState = pagerState) {
        HorizontalPager(
            state = pagerState,
            key = { keys[it] },
            rotaryScrollableBehavior = RotaryScrollableDefaults.snapBehavior(pagerState = pagerState),
        ) { page ->
            AnimatedPage(pageIndex = page, pagerState = pagerState) {
                val cook = cooks[page]
                CookPage(cook.label, stale, timeSource) { compact, gap -> OneCook(cook, stale, compact, gap) }
            }
        }
    }
}

/** A page's key: its probe's label, told apart by its rank among the same labels, or its index without one. */
private fun pageKeys(cooks: List<WatchCook>): List<String> {
    val seen = mutableMapOf<String, Int>()
    return cooks.mapIndexed { index, cook ->
        cook.label?.let { "$it#${seen.merge(it, 1, Int::plus)}" } ?: "#$index"
    }
}

/**
 * A page of the dial, its type a size smaller on a small screen. With a [label], the probe's name
 * curves before the time at the top, and the ring opens wider to leave room for both.
 */
@Composable
private fun CookPage(
    label: String?,
    stale: Boolean,
    timeSource: TimeSource,
    content: @Composable BoxScope.(compact: Boolean, gap: Float) -> Unit,
) {
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val compact = maxHeight < COMPACT_HEIGHT
        val labelStyle = TimeTextDefaults.timeTextStyle(
            color = MaterialTheme.colorScheme.primary.let { if (stale) it.copy(alpha = STALE_ALPHA) else it },
        )
        val gap = label?.let { labelledGap(it, labelStyle, maxWidth) } ?: TOP_GAP
        ScreenScaffold(
            timeText = label?.let {
                {
                    TimeText(timeSource = timeSource, maxSweepAngle = gap - 2 * GAP_MARGIN) { time ->
                        curvedText(it, style = labelStyle, maxSweepAngle = gap - 2 * GAP_MARGIN, overflow = TextOverflow.Ellipsis)
                        timeTextSeparator()
                        timeTextCurvedText(time)
                    }
                }
            },
        ) { _ ->
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { content(compact, gap) }
        }
    }
}

/**
 * The degrees the ring leaves open at the top of a screen [diameter] wide for [label], the
 * separator and the time curved along its edge, with a margin on either side.
 */
@Composable
private fun labelledGap(label: String, style: CurvedTextStyle, diameter: Dp): Float {
    val density = LocalDensity.current
    // The name, the separator's dot and the time, the dot padded on either side as Wear does.
    val text = rememberTextMeasurer().measure(
        "$label·00:00",
        TextStyle(fontSize = style.fontSize, fontFamily = style.fontFamily, fontWeight = style.fontWeight, letterSpacing = style.letterSpacing),
    )
    val width = text.size.width + with(density) { (SEPARATOR_PADDING * 2).toPx() }
    // Curved text keeps its width about its middle, inside the screen's edge padding.
    val radius = with(density) { (diameter / 2 - TimeTextDefaults.ContentPadding.calculateTopPadding()).toPx() } - text.size.height / 2f
    return (width / radius * 180f / PI.toFloat() + 2 * GAP_MARGIN).coerceIn(TOP_GAP, MAX_LABELLED_GAP)
}

/** One cook: the ring at the edge, open [gap] degrees at the top, the core in the largest numerals, its target, stage and details under it. */
@Composable
private fun OneCook(cook: WatchCook, stale: Boolean, compact: Boolean, gap: Float) {
    val state = cook.state
    val context = LocalContext.current
    val type = MaterialTheme.typography
    val faded = Modifier.fadedWhen(stale)
    EdgeRing(state.fraction(), enabled = !stale, gap = gap)
    // A little above the centre, where the round screen is still wide for the lines under the core.
    Column(
        Modifier.offset(y = -LIFT).padding(horizontal = if (compact) 14.dp else 20.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Core(state, if (compact) type.numeralLarge else type.numeralExtraLarge, type.titleMedium, faded)
        state.target()?.let {
            Text(context.targetLabel(it), faded, color = MaterialTheme.colorScheme.primary, style = if (compact) type.labelMedium else type.labelLarge)
        }
        Spacer(Modifier.height(4.dp))
        // Out of reach, the phone's absence takes the stage's place, at full strength.
        Text(
            if (stale) stringResource(UiR.string.watch_phone_out_of_reach) else context.stageLine(state),
            textAlign = TextAlign.Center,
            color = if (stale) MaterialTheme.colorScheme.error else Color.Unspecified,
            maxLines = 2,
            style = type.bodySmall,
        )
        // One detail a line: the shortest sits lowest, where the round screen is narrowest.
        context.details(state).takeIf { it.isNotEmpty() }?.let {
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

/** What the phone said, dimmed once it went unheard. */
private fun Modifier.fadedWhen(stale: Boolean): Modifier = if (stale) alpha(STALE_ALPHA) else this

/** No cook followed: the empty ring, the flame, and where to start one. Never stale. */
@Composable
private fun NoCook(gap: Float) {
    EdgeRing(0f, enabled = true, gap = gap)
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

/** The ring at the edge of the screen, open [gap] degrees at the top for the time. */
@Composable
private fun EdgeRing(fraction: Float, enabled: Boolean, modifier: Modifier = Modifier, gap: Float = TOP_GAP) {
    CircularProgressIndicator(
        progress = { fraction },
        modifier = modifier.fillMaxSize().padding(CircularProgressIndicatorDefaults.FullScreenPadding),
        enabled = enabled,
        startAngle = 270f + gap / 2,
        endAngle = 270f - gap / 2,
    )
}

/** The core in numerals, its unit small at their top right. */
@Composable
private fun Core(state: WatchState, digits: TextStyle, unit: TextStyle, modifier: Modifier = Modifier) {
    Row(modifier, verticalAlignment = Alignment.Top) {
        Text(state.core()?.toString() ?: NO_VALUE, style = digits)
        Text(
            stringResource(UiR.string.unit_celsius),
            Modifier.padding(top = (digits.fontSize.value * 0.16f).dp, start = 2.dp),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            style = unit,
        )
    }
}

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
