package org.rotisseur.wear

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Rect
import androidx.wear.watchface.complications.data.ComplicationData
import androidx.wear.watchface.complications.data.ComplicationType
import androidx.wear.watchface.complications.data.RangedValueComplicationData
import androidx.wear.watchface.complications.data.ShortTextComplicationData
import androidx.wear.watchface.complications.datasource.ComplicationDataTimeline
import androidx.wear.watchface.complications.rendering.ComplicationDrawable
import com.github.takahirom.roborazzi.captureRoboImage
import java.time.Instant
import kotlin.test.assertEquals
import kotlin.test.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.rotisseur.watchmessage.STALE_AFTER_MILLIS
import org.rotisseur.watchmessage.WatchCook
import org.rotisseur.watchmessage.WatchCooks
import org.rotisseur.watchmessage.WatchLine
import org.rotisseur.watchmessage.WatchState

/** The complication a watch face shows (`watch-companion` › Complication), at a time on the watch's clock. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [SCREENSHOT_SDK])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class CookComplicationTest {
    private val context = RuntimeEnvironment.getApplication()

    @Test
    fun `a countdown shows the phone's chip`() {
        assertEquals("13 min", shortText(timeline(COUNTDOWN), RECEIVED_AT))
    }

    @Test
    fun `an estimate shows the core`() {
        assertEquals(context.temperature(41), shortText(timeline(CORE_ONLY), RECEIVED_AT))
    }

    @Test
    fun `the phone unheard for two minutes shows a dash`() {
        val timeline = timeline(COUNTDOWN)
        assertEquals("13 min", shortText(timeline, RECEIVED_AT + STALE_AFTER_MILLIS - 1))
        assertEquals(NO_VALUE, shortText(timeline, RECEIVED_AT + STALE_AFTER_MILLIS))
    }

    @Test
    fun `a probe at rest before a cook under way, the complication shows the cook under way`() {
        assertEquals("13 min", shortText(context.complicationTimeline(ComplicationType.SHORT_TEXT, received(AT_REST_THEN_COUNTDOWN)), RECEIVED_AT))
    }

    @Test
    fun `with nothing under way, the complication shows the first cook relayed`() {
        assertEquals(context.temperature(21), shortText(context.complicationTimeline(ComplicationType.SHORT_TEXT, received(NOTHING_UNDER_WAY)), RECEIVED_AT))
    }

    @Test
    fun `no cook followed shows a dash`() {
        val received = Received(WatchCooks(sentAtMillis = RECEIVED_AT, cooks = emptyList()), RECEIVED_AT)
        assertEquals(NO_VALUE, shortText(context.complicationTimeline(ComplicationType.SHORT_TEXT, received), RECEIVED_AT))
    }

    @Test
    fun `the ranged value is the progress to the target, with the chip`() {
        val data = context.complicationData(ComplicationType.RANGED_VALUE, COUNTDOWN) as RangedValueComplicationData
        assertEquals(43f / 56, data.value)
        assertEquals(0f, data.min)
        assertEquals(1f, data.max)
        assertEquals("13 min", data.text?.getTextAt(context.resources, Instant.EPOCH).toString())
    }

    @Test
    fun `a type the complication does not offer gets nothing`() {
        assertNull(context.complicationTimeline(ComplicationType.LONG_TEXT, null))
    }

    /** The countdown and the estimate as short text, the countdown as a ranged value, then the dash, side by side. */
    @Test
    fun screenshot() {
        val cells = listOf(
            context.complicationData(ComplicationType.SHORT_TEXT, COUNTDOWN),
            context.complicationData(ComplicationType.SHORT_TEXT, CORE_ONLY),
            context.complicationData(ComplicationType.RANGED_VALUE, COUNTDOWN),
            context.complicationData(ComplicationType.SHORT_TEXT, null),
        )
        val bitmap = Bitmap.createBitmap(CELL * cells.size, CELL, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap).apply { drawColor(android.graphics.Color.rgb(32, 32, 32)) }
        cells.forEachIndexed { index, data ->
            ComplicationDrawable(context).apply {
                setComplicationData(checkNotNull(data), false)
                bounds = Rect(index * CELL + PADDING, PADDING, (index + 1) * CELL - PADDING, CELL - PADDING)
                draw(canvas)
            }
        }
        bitmap.captureRoboImage("watch-complications-en.png")
    }

    private fun timeline(state: WatchState): ComplicationDataTimeline? = context.complicationTimeline(
        ComplicationType.SHORT_TEXT,
        Received(WatchCooks(sentAtMillis = RECEIVED_AT, cooks = listOf(WatchCook(state = state))), RECEIVED_AT),
    )

    /** The short text the watch face shows at [atMillis]: the entry valid then, else the default. */
    private fun shortText(timeline: ComplicationDataTimeline?, atMillis: Long): String {
        val at = Instant.ofEpochMilli(atMillis)
        val data: ComplicationData = checkNotNull(timeline).timelineEntries
            .firstOrNull { !at.isBefore(it.validity.start) && at.isBefore(it.validity.end) }
            ?.complicationData
            ?: timeline.defaultComplicationData
        return (data as ShortTextComplicationData).text.getTextAt(context.resources, at).toString()
    }

    private companion object {
        /** A cook whose core estimates, so that the phone shows no chip. */
        val CORE_ONLY = WatchState.Ongoing(41, 65, WatchLine.Estimating(12), null, null, 175, 12)

        /** A complication's cell in the reference, in pixels, and its margin. */
        const val CELL = 160
        const val PADDING = 16
    }
}
