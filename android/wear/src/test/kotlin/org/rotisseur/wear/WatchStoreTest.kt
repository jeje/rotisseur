package org.rotisseur.wear

import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.rotisseur.watchmessage.STALE_AFTER_MILLIS
import org.rotisseur.watchmessage.WatchCook
import org.rotisseur.watchmessage.WatchCooks
import org.rotisseur.watchmessage.WatchLine
import org.rotisseur.watchmessage.WatchState

/** The watch's store of the phone's cooks (`watch-companion` › Stale values say so). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class WatchStoreTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val file by lazy { folder.root.resolve("watch-cooks") }

    private val cook = WatchCook(
        state = WatchState.Ongoing(52, 65, WatchLine.About(15), null, "~15 min", 162, 18),
    )

    @Test
    fun `nothing is held before the first message`() {
        assertNull(WatchStore(file).received.value)
    }

    @Test
    fun `the cooks received are read back after the app restarts`() {
        val cooks = WatchCooks(sentAtMillis = 1_000, cooks = listOf(cook), run = 7, sequence = 3)

        assertTrue(WatchStore(file).put(cooks, receivedAtMillis = 2_000))

        assertEquals(Received(cooks, 2_000), WatchStore(file).received.value)
    }

    @Test
    fun `an older message of the same run is dropped, even after a restart`() {
        val held = WatchCooks(sentAtMillis = 1_000, cooks = listOf(cook), run = 7, sequence = 3)
        WatchStore(file).put(held, receivedAtMillis = 2_000)
        val late = WatchCooks(sentAtMillis = 900, cooks = emptyList(), run = 7, sequence = 2)

        val store = WatchStore(file)
        assertFalse(store.put(late, receivedAtMillis = 2_500))

        assertEquals(Received(held, 2_000), store.received.value)
        assertEquals(Received(held, 2_000), WatchStore(file).received.value)
    }

    @Test
    fun `any message replaces one gone stale`() {
        val store = WatchStore(file)
        store.put(WatchCooks(sentAtMillis = 5_000, cooks = listOf(cook), run = 7, sequence = 3), 5_000)
        // The phone restarted with its clock set back: a new run, sent "before" the one held.
        val restarted = WatchCooks(sentAtMillis = 1_000, cooks = emptyList(), run = 9, sequence = 1)
        val now = 5_000 + STALE_AFTER_MILLIS

        assertTrue(store.put(restarted, receivedAtMillis = now))

        assertEquals(Received(restarted, now), store.received.value)
    }
}
