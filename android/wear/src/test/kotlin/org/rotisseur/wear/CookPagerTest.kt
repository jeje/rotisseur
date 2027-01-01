package org.rotisseur.wear

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import com.github.takahirom.roborazzi.RobolectricDeviceQualifiers
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.rotisseur.watchmessage.WatchCook
import org.rotisseur.watchmessage.WatchLine
import org.rotisseur.watchmessage.WatchState

/** The cook screen's pages (`watch-companion` › Cook pages): a page stays on its probe, never turned by itself. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = RobolectricDeviceQualifiers.WearOSLargeRound)
class CookPagerTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun aPageStaysOnItsProbeWhenACookBeforeItEnds() {
        var cooks by mutableStateOf(listOf(cook("Probe", 52), cook("Probe (2)", 9), cook("Probe (3)", 76)))
        compose.setContent { WatchTheme { CookScreen(cooks, stale = false) } }
        compose.onRoot().performTouchInput { swipeLeft() }
        compose.onNodeWithText("9").assertIsDisplayed()

        cooks = cooks.drop(1)

        compose.onNodeWithText("9").assertIsDisplayed()
    }

    private fun cook(label: String, core: Int) =
        WatchCook(label, WatchState.Ongoing(core, 65, WatchLine.Estimating(3), null, null, null, 3))
}
