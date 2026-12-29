package org.rotisseur.wear

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.State
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.rotisseur.watchmessage.STALE_AFTER_MILLIS
import org.rotisseur.watchmessage.WatchCook
import org.rotisseur.watchmessage.WatchCooks
import org.rotisseur.watchmessage.WatchLine
import org.rotisseur.watchmessage.WatchState

/** When the cook screen says the phone is out of reach (`watch-companion` › Stale values say so). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class StaleTest {
    @get:Rule
    val compose = createComposeRule()

    /** The watch's clock, which the test moves by hand. */
    private var nowMillis = RECEIVED_AT

    private val screen = object : LifecycleOwner {
        val registry = LifecycleRegistry.createUnsafe(this).apply { currentState = Lifecycle.State.STARTED }
        override val lifecycle: Lifecycle get() = registry
    }

    private fun stale(cooks: List<WatchCook>): State<Boolean> {
        lateinit var stale: State<Boolean>
        val received = Received(WatchCooks(sentAtMillis = RECEIVED_AT, cooks = cooks), RECEIVED_AT)
        compose.setContent {
            CompositionLocalProvider(LocalLifecycleOwner provides screen) {
                stale = rememberStale(received) { nowMillis }
            }
        }
        compose.waitForIdle()
        return stale
    }

    @Test
    fun `a cook goes stale two minutes after the phone's last message`() {
        compose.mainClock.autoAdvance = false
        val stale = stale(listOf(COOK))
        assertFalse(stale.value)

        nowMillis += STALE_AFTER_MILLIS
        compose.mainClock.advanceTimeBy(STALE_AFTER_MILLIS)
        assertTrue(stale.value)
    }

    @Test
    fun `a cook last heard of while the watch slept is stale when the screen comes back`() {
        compose.mainClock.autoAdvance = false
        val stale = stale(listOf(COOK))
        compose.runOnIdle { screen.registry.currentState = Lifecycle.State.CREATED }

        // The screen's timer stands still while the watch sleeps; the watch's clock does not.
        nowMillis += 5 * 60_000L
        compose.runOnIdle { screen.registry.currentState = Lifecycle.State.STARTED }
        compose.mainClock.advanceTimeByFrame()
        assertTrue(stale.value)
    }

    @Test
    fun `no cook followed never goes stale, as the phone says it only once`() {
        nowMillis += 5 * 60_000L
        assertFalse(stale(emptyList()).value)
    }

    private companion object {
        const val RECEIVED_AT = 1_000_000L

        val COOK = WatchCook(state = WatchState.Ongoing(52, 65, WatchLine.About(15), null, "~15 min", 162, 18))
    }
}
