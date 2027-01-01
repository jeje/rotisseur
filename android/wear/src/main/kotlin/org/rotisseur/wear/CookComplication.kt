// The complication a watch face can show: the chip, else the core, of the first cook under way, else
// of the first relayed, as short text, and its progress as a ranged value (`watch-companion` ›
// Complication). Its timeline holds the cook from the reception to the stale time, and a dash by
// default, so that it goes stale without a wake-up.
package org.rotisseur.wear

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.graphics.drawable.Icon
import androidx.wear.watchface.complications.data.ComplicationData
import androidx.wear.watchface.complications.data.ComplicationType
import androidx.wear.watchface.complications.data.MonochromaticImage
import androidx.wear.watchface.complications.data.PlainComplicationText
import androidx.wear.watchface.complications.data.RangedValueComplicationData
import androidx.wear.watchface.complications.data.ShortTextComplicationData
import androidx.wear.watchface.complications.datasource.ComplicationDataTimeline
import androidx.wear.watchface.complications.datasource.ComplicationRequest
import androidx.wear.watchface.complications.datasource.SuspendingTimelineComplicationDataSourceService
import androidx.wear.watchface.complications.datasource.TimeInterval
import androidx.wear.watchface.complications.datasource.TimelineEntry
import java.time.Instant
import org.rotisseur.watchmessage.WatchLine
import org.rotisseur.watchmessage.WatchProgress
import org.rotisseur.watchmessage.WatchState
import org.rotisseur.watchmessage.staleAtMillis
import org.rotisseur.ui.R as UiR

/** Serves the complication from the cooks held; the cook listener asks for it again at each message kept. */
class CookComplicationService : SuspendingTimelineComplicationDataSourceService() {
    override suspend fun onComplicationRequest(request: ComplicationRequest): ComplicationDataTimeline? =
        complicationTimeline(request.complicationType, WatchStore.of(this).received.value)

    // A countdown, as the watch face's editor shows the complication before it is chosen.
    override fun getPreviewData(type: ComplicationType): ComplicationData? = complicationData(type, PREVIEW)
}

/**
 * The complication's timeline of [type] for [received]: a dash by default, and the cook [shown] from
 * its reception to the stale time. Null for a type the complication does not offer.
 */
internal fun Context.complicationTimeline(type: ComplicationType, received: Received?): ComplicationDataTimeline? {
    val dash = complicationData(type, null) ?: return null
    val cook = received?.cooks?.shown() ?: return ComplicationDataTimeline(dash, emptyList())
    val fresh = TimeInterval(Instant.ofEpochMilli(received.receivedAtMillis), Instant.ofEpochMilli(staleAtMillis(received.receivedAtMillis)))
    return ComplicationDataTimeline(dash, listOfNotNull(complicationData(type, cook.state)?.let { TimelineEntry(fresh, it) }))
}

/**
 * The complication of [type] for [state], or a dash for none: the chip, else the core, as short text,
 * the progress to the target as a ranged value. Null for a type the complication does not offer.
 */
internal fun Context.complicationData(type: ComplicationType, state: WatchState?): ComplicationData? {
    val text = PlainComplicationText.Builder(state?.let(::shortStatus) ?: NO_VALUE).build()
    val description = PlainComplicationText.Builder(state?.let { cookText(it).title } ?: getString(UiR.string.no_cook_title)).build()
    val icon = MonochromaticImage.Builder(Icon.createWithResource(this, UiR.drawable.ic_notification)).build()
    val open = PendingIntent.getActivity(
        this,
        0,
        Intent(this, CookActivity::class.java),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )
    return when (type) {
        ComplicationType.SHORT_TEXT -> ShortTextComplicationData.Builder(text, description)
            .setMonochromaticImage(icon)
            .setTapAction(open)
            .build()
        ComplicationType.RANGED_VALUE -> RangedValueComplicationData.Builder(state?.fraction() ?: 0f, 0f, 1f, description)
            .setText(text)
            .setMonochromaticImage(icon)
            .setTapAction(open)
            .build()
        else -> null
    }
}

private val PREVIEW = WatchState.Ongoing(
    coreCelsius = 52,
    targetCelsius = 65,
    line = WatchLine.Countdown(minutesLeft = 13, readyAtMillis = 0),
    progress = WatchProgress(max = 56, current = 43),
    chip = "13 min",
    ambientCelsius = 162,
    elapsedMinutes = 18,
)
