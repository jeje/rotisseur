package org.rotisseur.ui

import androidx.compose.runtime.Composable
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.rotisseur.ui.cook.CookScreen
import org.rotisseur.ui.cook.CookScreenLink
import org.rotisseur.ui.cook.CookScreenState
import org.rotisseur.ui.cook.GatewayLink
import org.rotisseur.ui.theme.RotisseurTheme

/** A folded phone's outer screen: narrow and tall. */
private const val FOLDED = "w369dp-h905dp-420dpi"

/** An unfolded phone's inner screen: about as tall as wide. */
private const val UNFOLDED = "w707dp-h823dp-420dpi"

/**
 * The list while probes are monitored (docs/UX.md B3) and the cook screen (C5, D3 with its banner,
 * and C5 and D6 through a gateway) on a foldable phone, folded and unfolded (`readable-screens`),
 * in the light and the dark theme. French only: its strings are the longest. References are
 * recorded on CI only, as for [ScreenshotTest].
 */
@RunWith(ParameterizedRobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [SCREENSHOT_SDK])
class FoldablePhoneScreenshotTest(private val theme: String) {
    @Before
    fun configure() {
        RuntimeEnvironment.setQualifiers("+fr-${nightQualifier(theme)}")
    }

    @Test
    @Config(qualifiers = FOLDED)
    fun foldedList() = capture("folded-following-b3") { MonitoringList() }

    @Test
    @Config(qualifiers = FOLDED)
    fun foldedCountdown() = capture("folded-following-c5") { Cook(notificationsOff = false) }

    @Test
    @Config(qualifiers = FOLDED)
    fun foldedNotificationsOff() = capture("folded-following-d3") { Cook(notificationsOff = true) }

    /** The three links of a gateway beside the probe's name, whole. */
    @Test
    @Config(qualifiers = FOLDED)
    fun foldedGatewayHeard() = capture("folded-following-c5-gateway") {
        Cook(notificationsOff = false, COOK_UNDER_WAY.copy(gateway = GatewayLink.Reached))
    }

    @Test
    @Config(qualifiers = FOLDED)
    fun foldedGatewayUnreachable() = capture("folded-following-d6-gateway-unreachable") {
        Cook(
            notificationsOff = false,
            COOK_UNDER_WAY.throughGateway(GatewayLink.Unreachable, CookScreenLink.Lost(lastReadingAt = "19:31")),
        )
    }

    @Test
    @Config(qualifiers = UNFOLDED)
    fun unfoldedList() = capture("unfolded-following-b3") { MonitoringList() }

    @Test
    @Config(qualifiers = UNFOLDED)
    fun unfoldedCountdown() = capture("unfolded-following-c5") { Cook(notificationsOff = false) }

    @Test
    @Config(qualifiers = UNFOLDED)
    fun unfoldedNotificationsOff() = capture("unfolded-following-d3") { Cook(notificationsOff = true) }

    private fun capture(name: String, content: @Composable () -> Unit) =
        captureRoboImage("$name-$theme-fr.png") { RotisseurTheme { content() } }

    companion object {
        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "{0}")
        fun themes(): List<Array<String>> = listOf("light", "dark").map { arrayOf(it) }
    }
}

@Composable
private fun Cook(notificationsOff: Boolean, state: CookScreenState = COOK_UNDER_WAY) = CookScreen(
    state,
    onBack = {},
    onGotIt = {},
    onDone = {},
    onStop = {},
    onRetry = {},
    onTurnOnBluetooth = {},
    notificationsOff = notificationsOff,
)
