// `watch-companion` › Values computed once, on the phone, and › No identifier leaves the phone: the
// message carries the notification's values, and reads back the same on the watch.
package org.rotisseur.watchmessage

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull

class WatchCooksTest {
    private fun ongoing(line: WatchLine) = WatchState.Ongoing(
        coreCelsius = 52,
        targetCelsius = 65,
        line = line,
        progress = WatchProgress(max = 330, current = 200),
        chip = "13\u00a0min",
        ambientCelsius = 180,
        elapsedMinutes = 21,
    )

    @Test
    fun `every stage reads back the same`() {
        val lines = listOf(
            WatchLine.NoCook,
            WatchLine.NotStarted,
            WatchLine.Estimating(elapsedMinutes = 3),
            WatchLine.Estimating(elapsedMinutes = null),
            WatchLine.About(minutes = 15),
            WatchLine.Countdown(minutesLeft = 13, readyAtMillis = 1_798_000_000_000),
            WatchLine.TargetReached(minutesToTarget = 27),
            WatchLine.TargetReached(minutesToTarget = null),
            WatchLine.ProbeLost,
            WatchLine.ChargerBusy,
        )
        for (line in lines) {
            val message = WatchCooks(sentAtMillis = 1_798_000_000_000, cooks = listOf(WatchCook(state = ongoing(line))))
            assertEquals(message, decodeWatchCooks(message.encode()), "$line")
        }
    }

    @Test
    fun `an ended cook and two labelled cooks read back the same`() {
        val cooling = WatchState.Ended(
            targetCelsius = 92,
            targetReached = true,
            minutesToTarget = 27,
            peakCoreCelsius = 96,
            coreCelsius = 76,
        )
        val message = WatchCooks(
            sentAtMillis = 1_798_000_000_000,
            cooks = listOf(
                WatchCook(label = "Sensor 1", state = cooling),
                WatchCook(label = "Sensor 2", state = ongoing(WatchLine.About(minutes = 40))),
            ),
        )
        assertEquals(message, decodeWatchCooks(message.encode()))
    }

    @Test
    fun `nothing followed reads back as no cook`() {
        val message = WatchCooks(sentAtMillis = 1_798_000_000_000, cooks = emptyList())
        assertEquals(message, decodeWatchCooks(message.encode()))
    }

    @Test
    fun `the run and the sequence read back the same`() {
        val message = WatchCooks(sentAtMillis = 1_798_000_000_000, cooks = emptyList(), run = 7, sequence = 12)
        assertEquals(message, decodeWatchCooks(message.encode()))
    }

    @Test
    fun `a phone that numbers nothing reads as run 0`() {
        val unnumbered = """{"sentAtMillis":1798000000000,"cooks":[]}"""
        val read = decodeWatchCooks(unnumbered.encodeToByteArray())
        assertEquals(WatchCooks(sentAtMillis = 1_798_000_000_000, cooks = emptyList(), run = 0, sequence = 0), read)
    }

    @Test
    fun `a newer phone's field is skipped`() {
        val newer = """
            {"sentAtMillis":1,"origin":"gateway","cooks":[{"state":{"type":"ongoing","coreCelsius":41,
            "targetCelsius":65,"line":{"type":"estimating","elapsedMinutes":3},"progress":null,
            "chip":null,"ambientCelsius":null,"elapsedMinutes":3,"trend":"up"}}]}
        """.trimIndent()
        val read = decodeWatchCooks(newer.encodeToByteArray())
        assertEquals(41, (read?.cooks?.single()?.state as WatchState.Ongoing).coreCelsius)
    }

    @Test
    fun `an unknown stage or a broken message drops the message`() {
        val unknown = """{"sentAtMillis":1,"cooks":[{"state":{"type":"paused"}}]}"""
        assertNull(decodeWatchCooks(unknown.encodeToByteArray()))
        assertNull(decodeWatchCooks("not json".encodeToByteArray()))
        assertNull(decodeWatchCooks(ByteArray(0)))
    }

    @Test
    fun `a single cook carries no label and no address`() {
        val text = WatchCooks(sentAtMillis = 1, cooks = listOf(WatchCook(state = ongoing(WatchLine.NotStarted))))
            .encode().decodeToString()
        assertFalse("label" in text, text)
        assertFalse("address" in text, text)
    }
}
