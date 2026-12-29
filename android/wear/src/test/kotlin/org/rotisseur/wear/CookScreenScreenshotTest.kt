package org.rotisseur.wear

import androidx.compose.runtime.Composable
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.wear.compose.material3.TimeSource
import androidx.wear.compose.material3.TimeText
import com.github.takahirom.roborazzi.RobolectricDeviceQualifiers
import com.github.takahirom.roborazzi.captureRoboImage
import java.time.Instant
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
import org.rotisseur.watchmessage.WatchLine
import org.rotisseur.watchmessage.WatchProgress
import org.rotisseur.watchmessage.WatchState

/**
 * The Android release the screenshots run on: Robolectric renders blank screenshots on the
 * release the module compiles against (37), as in the ui module.
 */
private const val SCREENSHOT_SDK = 36

/** The time zone the cooks' end times are shown in, the same on every machine. */
private val ZONE: TimeZone = TimeZone.getTimeZone("UTC")

/** A cook under way, its values those of docs/UX.md's examples. */
private val COUNTDOWN = WatchState.Ongoing(
    coreCelsius = 52,
    targetCelsius = 65,
    line = WatchLine.Countdown(minutesLeft = 13, readyAtMillis = Instant.parse("2026-01-01T19:42:00Z").toEpochMilli()),
    progress = WatchProgress(max = 56, current = 43),
    chip = "13 min",
    ambientCelsius = 162,
    elapsedMinutes = 18,
)

private val ESTIMATING = WatchState.Ongoing(
    coreCelsius = 9,
    targetCelsius = 65,
    line = WatchLine.Estimating(3),
    progress = null,
    chip = null,
    ambientCelsius = 182,
    elapsedMinutes = 3,
)

/** The cool-down after a cook that reached its target, as docs/UX.md's E8. */
private val COOLING = WatchState.Ended(
    targetCelsius = 65,
    targetReached = true,
    minutesToTarget = 27,
    peakCoreCelsius = 96,
    coreCelsius = 76,
)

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

    /** Two cooks, each on its half of the dial, under its probe's name. */
    @Test
    fun twoCooks() = capture(
        "watch-two-cooks",
        listOf(WatchCook("Thermomix Sensor (1)", COUNTDOWN), WatchCook("Thermomix Sensor (2)", ESTIMATING)),
    )

    /** Three cooks, one under the other in a list. */
    @Test
    fun threeCooks() = capture(
        "watch-three-cooks",
        listOf(
            WatchCook("Thermomix Sensor (1)", COUNTDOWN),
            WatchCook("Thermomix Sensor (2)", ESTIMATING),
            WatchCook("Thermomix Sensor (3)", COOLING),
        ),
    )

    @Test
    fun cooling() = capture("watch-cooling", listOf(WatchCook(state = COOLING)))

    @Test
    fun nothingFollowed() = capture("watch-nothing-followed", emptyList())

    /** The phone unheard for two minutes: what it last said, dimmed. */
    @Test
    fun stale() = capture("watch-stale", listOf(WatchCook(state = COUNTDOWN)), stale = true)

    /** Two cooks when the phone went unheard: the message curves along the bottom. */
    @Test
    fun twoCooksStale() = capture(
        "watch-two-cooks-stale",
        listOf(WatchCook("Thermomix Sensor (1)", COUNTDOWN), WatchCook("Thermomix Sensor (2)", ESTIMATING)),
        stale = true,
    )

    private fun capture(name: String, cooks: List<WatchCook>, stale: Boolean = false) {
        compose.setContent {
            WatchTheme {
                CookScreen(cooks, stale, timeText = { TimeText(timeSource = FIXED_TIME) })
            }
        }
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

private val LANGUAGES = listOf("en", "fr")
