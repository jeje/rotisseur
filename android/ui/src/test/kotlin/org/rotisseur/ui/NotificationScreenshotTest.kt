package org.rotisseur.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.rotisseur.ui.cook.GatewayLink
import org.rotisseur.ui.notification.EndedNotification
import org.rotisseur.ui.notification.NotificationPreview
import org.rotisseur.ui.notification.NotificationStage
import org.rotisseur.ui.notification.NotificationText
import org.rotisseur.ui.notification.OngoingNotification
import org.rotisseur.ui.notification.coolingText
import org.rotisseur.ui.notification.endedText
import org.rotisseur.ui.notification.ongoingText
import org.rotisseur.ui.notification.probeLostText
import org.rotisseur.ui.notification.targetReachedText
import org.rotisseur.ui.theme.RotisseurTheme

/** A strip of a phone's notification shade, one notification high. */
private const val SHADE = "w411dp-h320dp-xhdpi"

private const val PROBE = "Thermomix Sensor"

/** A cook under way, its values those of docs/UX.md's examples. */
private val COOKING = OngoingNotification(
    coreCelsius = 44,
    targetCelsius = 65,
    stage = NotificationStage.Countdown(minutesLeft = 14, readyAround = "15:38"),
    ambientCelsius = 182,
    elapsedMinutes = 38,
)

/**
 * The words of the notifications (docs/UX.md E3 to E9), as a Live Update shows them, in the light
 * and the dark theme, in English and in French. Android draws the notification itself: these
 * record what it says, so that a translation that runs long shows. References are recorded on CI
 * only, as for [ScreenshotTest].
 */
@RunWith(ParameterizedRobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [SCREENSHOT_SDK], qualifiers = SHADE)
class NotificationScreenshotTest(private val theme: String, private val language: String) {
    private val variant = "$theme-$language"

    @Before
    fun configure() {
        RuntimeEnvironment.setQualifiers("+$language-${nightQualifier(theme)}")
    }

    @Test
    fun countdown() = capture("notification-e3", progress = 0.62f) { ongoingText(COOKING) }

    @Test
    fun longCountdown() = capture("notification-e3-long", progress = 0.18f) {
        ongoingText(COOKING.copy(coreCelsius = 21, stage = NotificationStage.Countdown(65, "16:29")))
    }

    @Test
    fun estimating() = capture("notification-e4", progress = 0.05f) {
        ongoingText(COOKING.copy(coreCelsius = 9, stage = NotificationStage.Estimating(3), elapsedMinutes = 3))
    }

    @Test
    fun about() = capture("notification-e5", progress = 0.42f) {
        ongoingText(COOKING.copy(coreCelsius = 31, stage = NotificationStage.About(15)))
    }

    @Test
    fun severalCooks() = capture("notification-e9", probeName = PROBE, progress = 0.62f) { ongoingText(COOKING) }

    @Test
    fun targetReached() =
        capture("notification-e6", probeName = PROBE, action = R.string.action_got_it) { targetReachedText(65) }

    @Test
    fun probeLost() = capture("notification-e7", probeName = PROBE, action = R.string.action_open) { probeLostText() }

    /** E7 in gateway mode: the phone no longer reaches the gateway. */
    @Test
    fun gatewayUnreachable() = capture("notification-e7-gateway-unreachable", probeName = PROBE, action = R.string.action_open) {
        probeLostText(GatewayLink.Unreachable)
    }

    /** E7 in gateway mode: the gateway, still reached, no longer hears the probe. */
    @Test
    fun probeLostByGateway() = capture("notification-e7-gateway", probeName = PROBE, action = R.string.action_open) {
        probeLostText(GatewayLink.Reached)
    }

    @Test
    fun ended() = capture("notification-e8", probeName = PROBE) {
        endedText(EndedNotification(65, targetReached = true, minutesToTarget = 27, peakCoreCelsius = 70))
    }

    /** The ongoing notification once the cook ended, "Cooling": the core followed while the dish cools. */
    @Test
    fun cooling() = capture("notification-e8-cooling", probeName = PROBE) {
        coolingText(EndedNotification(65, targetReached = true, minutesToTarget = 27, peakCoreCelsius = 96, coreCelsius = 76))
    }

    private fun capture(
        name: String,
        probeName: String? = null,
        progress: Float? = null,
        action: Int? = null,
        text: android.content.res.Resources.() -> NotificationText,
    ) = captureRoboImage("$name-$variant.png") {
        RotisseurTheme {
            Shade {
                NotificationPreview(
                    LocalResources.current.text(),
                    Modifier.fillMaxWidth(),
                    probeName = probeName,
                    progress = progress,
                    action = action?.let { stringResource(it) },
                )
            }
        }
    }

    @Composable
    private fun Shade(content: @Composable () -> Unit) =
        Box(Modifier.fillMaxWidth().background(RotisseurTheme.colors.bg).padding(12.dp)) { content() }

    companion object {
        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "{0}-{1}")
        fun variants(): List<Array<String>> = listOf("en", "fr").flatMap { language ->
            listOf("light", "dark").map { theme -> arrayOf(theme, language) }
        }
    }
}
