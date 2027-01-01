package org.rotisseur.wear

import androidx.compose.runtime.Composable
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import androidx.wear.compose.material3.TimeSource
import com.github.takahirom.roborazzi.RobolectricDeviceQualifiers
import com.github.takahirom.roborazzi.captureRoboImage
import java.util.TimeZone
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.rotisseur.watchmessage.WatchCook

/** The watch's time at the top of the screen, the same on every run. */
private val FIXED_TIME = object : TimeSource {
    @Composable
    override fun currentTime(): String = "10:09"
}

/**
 * The watch's cook screen (docs/UX.md › On a paired watch), on a large and a small round watch, in
 * English and in French; a watch has no light theme. References are recorded on CI only, as in the
 * ui module.
 */
@RunWith(ParameterizedRobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
abstract class CookScreenScreenshot(private val size: String, private val language: String) {
    @get:Rule
    val compose = createComposeRule()

    private val defaultZone = TimeZone.getDefault()

    @Before
    fun configure() {
        RuntimeEnvironment.setQualifiers("+$language")
        TimeZone.setDefault(ZONE)
    }

    @After
    fun restore() = TimeZone.setDefault(defaultZone)

    @Test
    fun countdown() = capture("watch-countdown", listOf(WatchCook(state = COUNTDOWN)))

    /** Two cooks, each on a page of its own under its probe's name: the first page. */
    @Test
    fun twoCooks() = capture("watch-two-cooks", TWO_COOKS)

    /** Two cooks, swiped to the second page. */
    @Test
    fun twoCooksSecondPage() = capture("watch-two-cooks-page-2", TWO_COOKS, swipes = 1)

    /** Three cooks, swiped to the last page: the page indicator at its end. */
    @Test
    fun threeCooksLastPage() = capture(
        "watch-three-cooks-page-3",
        TWO_COOKS + WatchCook("Thermomix (3)", COOLING),
        swipes = 2,
    )

    @Test
    fun cooling() = capture("watch-cooling", listOf(WatchCook(state = COOLING)))

    @Test
    fun nothingFollowed() = capture("watch-nothing-followed", emptyList())

    /** The phone unheard for two minutes: what it last said, dimmed. */
    @Test
    fun stale() = capture("watch-stale", listOf(WatchCook(state = COUNTDOWN)), stale = true)

    /** Two cooks when the phone went unheard: each page dimmed under the message. */
    @Test
    fun twoCooksStale() = capture("watch-two-cooks-stale", TWO_COOKS, stale = true)

    /** Renders [cooks] and captures the page reached after [swipes] swipes to the left. */
    private fun capture(name: String, cooks: List<WatchCook>, stale: Boolean = false, swipes: Int = 0) {
        compose.setContent {
            RoundScreen {
                WatchTheme {
                    CookScreen(cooks, stale, timeSource = FIXED_TIME)
                }
            }
        }
        repeat(swipes) { compose.onRoot().performTouchInput { swipeLeft() } }
        compose.onRoot().captureRoboImage("$name-$size-$language.png")
    }
}

@Config(sdk = [SCREENSHOT_SDK], qualifiers = RobolectricDeviceQualifiers.WearOSLargeRound)
class CookScreenLargeScreenshotTest(language: String) : CookScreenScreenshot("large", language) {
    companion object {
        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "{0}")
        fun languages(): List<String> = LANGUAGES
    }
}

@Config(sdk = [SCREENSHOT_SDK], qualifiers = RobolectricDeviceQualifiers.WearOSSmallRound)
class CookScreenSmallScreenshotTest(language: String) : CookScreenScreenshot("small", language) {
    companion object {
        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "{0}")
        fun languages(): List<String> = LANGUAGES
    }
}
