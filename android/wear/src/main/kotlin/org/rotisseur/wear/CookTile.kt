// The tile: the core, target, stage and progress arc of the first cook under way, else of the first
// relayed (`watch-companion` › Tile), the arc at the screen's edge as on the cook screen.
// Its timeline holds the fresh layout until the stale time and the dimmed one after, so that the tile
// goes stale without a wake-up (`watch-companion` › Stale values say so).
package org.rotisseur.wear

import android.content.ComponentName
import android.content.Context
import androidx.wear.protolayout.ActionBuilders
import androidx.wear.protolayout.DimensionBuilders.dp
import androidx.wear.protolayout.DimensionBuilders.expand
import androidx.wear.protolayout.LayoutElementBuilders.LayoutElement
import androidx.wear.protolayout.TimelineBuilders.Timeline
import androidx.wear.protolayout.layout.box
import androidx.wear.protolayout.layout.column
import androidx.wear.protolayout.material3.MaterialScope
import androidx.wear.protolayout.material3.ProgressIndicatorColors
import androidx.wear.protolayout.material3.Typography
import androidx.wear.protolayout.material3.circularProgressIndicator
import androidx.wear.protolayout.material3.primaryLayout
import androidx.wear.protolayout.material3.text
import androidx.wear.protolayout.modifiers.clickable
import androidx.wear.protolayout.types.LayoutColor
import androidx.wear.protolayout.types.layoutString
import androidx.wear.tiles.Material3TileService
import androidx.wear.tiles.RequestBuilders.TileRequest
import androidx.wear.tiles.TileBuilders.Tile
import androidx.wear.tiles.tile
import androidx.wear.tiles.timeInterval
import androidx.wear.tiles.timeline
import androidx.wear.tiles.timelineEntry
import kotlin.math.roundToInt
import kotlin.time.Duration.Companion.milliseconds
import org.rotisseur.watchmessage.WatchCook
import org.rotisseur.watchmessage.staleAtMillis
import org.rotisseur.ui.R as UiR

/** Serves the tile from the cooks held; the cook listener asks for it again at each message kept. */
class CookTileService : Material3TileService() {
    override suspend fun MaterialScope.tileResponse(requestParams: TileRequest): Tile =
        tile(cookTimeline(WatchStore.of(context).received.value) { cook, stale -> cookTileLayout(cook, stale) })
}

/**
 * The tile's timeline for [received], each entry laid out by [layout]: with a cook, the dimmed
 * layout by default and the fresh one while the phone is heard, from the reception to the stale
 * time, as a timeline shows the entry with the shortest validity; with none, "no cook under way",
 * which never goes stale.
 */
internal fun cookTimeline(received: Received?, layout: (cook: WatchCook?, stale: Boolean) -> LayoutElement): Timeline {
    val cook = received?.cooks?.shown() ?: return timeline(timelineEntry(layout(null, false)))
    val fresh = timeInterval(received.receivedAtMillis.milliseconds, staleAtMillis(received.receivedAtMillis).milliseconds)
    return timeline(timelineEntry(layout(cook, true)), timelineEntry(layout(cook, false), fresh))
}

/** The tile for [cook], dimmed when [stale], or "no cook under way" without one. A touch opens the cook screen. */
internal fun MaterialScope.cookTileLayout(cook: WatchCook?, stale: Boolean): LayoutElement {
    val open = clickable(ActionBuilders.launchAction(ComponentName(context, CookActivity::class.java)))
    if (cook == null) {
        return primaryLayout(
            titleSlot = { text(context.getString(R.string.app_name).layoutString) },
            mainSlot = {
                column(
                    text(context.getString(UiR.string.no_cook_title).layoutString, typography = Typography.TITLE_MEDIUM, maxLines = 2),
                    text(
                        context.getString(UiR.string.watch_start_from_phone).layoutString,
                        typography = Typography.BODY_SMALL,
                        color = colorScheme.onSurfaceVariant,
                        maxLines = 2,
                    ),
                )
            },
            onClick = open,
        )
    }
    val state = cook.state
    // Sized in dp: below renderer 1.403 the indicator cannot expand, and falls back to 52 dp.
    val ring = circularProgressIndicator(
        staticProgress = state.fraction(),
        startAngleDegrees = TOP_GAP / 2,
        endAngleDegrees = 360f - TOP_GAP / 2,
        colors = ProgressIndicatorColors(colorScheme.primary.fadedWhen(stale), colorScheme.surfaceContainer.fadedWhen(stale)),
        size = dp(deviceConfiguration.screenWidthDp - 2 * EDGE_PADDING_DP),
    )
    val layout = primaryLayout(
        titleSlot = { text((cook.label ?: context.getString(R.string.app_name)).layoutString) },
        // The stage, or the phone's absence at full strength in its place, under the values as on
        // the cook screen: the bottom slot would reach the ring.
        mainSlot = {
            column(
                text(
                    (state.core()?.let(context::temperature) ?: NO_VALUE).layoutString,
                    typography = Typography.NUMERAL_MEDIUM,
                    color = colorScheme.onBackground.fadedWhen(stale),
                ),
                *listOfNotNull(
                    state.target()?.let {
                        text(
                            context.targetLabel(it).layoutString,
                            typography = Typography.LABEL_MEDIUM,
                            color = colorScheme.primary.fadedWhen(stale),
                        )
                    },
                ).toTypedArray(),
                if (stale) {
                    text(context.getString(UiR.string.watch_phone_out_of_reach).layoutString, typography = Typography.BODY_SMALL, color = colorScheme.error, maxLines = 2)
                } else {
                    text(context.stageLine(state).layoutString, typography = Typography.BODY_SMALL, maxLines = 2)
                },
                width = expand(),
            )
        },
        onClick = open,
    )
    return box(ring, layout, width = expand(), height = expand())
}

/** The gap between the ring and the screen's edge, as Wear's full-screen indicator leaves it. */
private const val EDGE_PADDING_DP = 2f

/** What the phone said, dimmed once it went unheard, as the cook screen dims it. */
private fun LayoutColor.fadedWhen(stale: Boolean): LayoutColor {
    if (!stale) return this
    val alpha = ((staticArgb ushr 24) * STALE_ALPHA).roundToInt()
    return LayoutColor((staticArgb and 0x00FFFFFF) or (alpha shl 24))
}
