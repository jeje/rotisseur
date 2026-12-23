package org.rotisseur.ui

import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.rotisseur.ui.cook.CookScreen
import org.rotisseur.ui.sheets.ComponentSheet
import org.rotisseur.ui.sheets.CookSheet
import org.rotisseur.ui.theme.RotisseurTheme

/**
 * The worst case for layouts: a narrow phone, 360 dp wide, with the system's largest text (200 %)
 * and the French strings, which are the longest. One theme is enough, as colours do not move
 * anything.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [SCREENSHOT_SDK], qualifiers = "w360dp-h4000dp-xhdpi", fontScale = 2f)
class LargeTextScreenshotTest {
    @Before
    fun configure() {
        RuntimeEnvironment.setQualifiers("+fr-night")
    }

    @Test
    fun cook() = captureRoboImage("cook-large-text.png") { RotisseurTheme { CookSheet() } }

    @Test
    fun components() = captureRoboImage("components-large-text.png") { RotisseurTheme { ComponentSheet() } }

    /**
     * The cook screen itself, with the notifications banner (D3), on a phone's height: the values
     * scroll, and "Stop following" stays pinned at the bottom.
     */
    @Test
    @Config(qualifiers = "w360dp-h800dp-xhdpi")
    fun cookScreen() = captureRoboImage("following-d3-large-text.png") {
        RotisseurTheme {
            CookScreen(
                COOK_UNDER_WAY,
                onBack = {},
                onGotIt = {},
                onDone = {},
                onStop = {},
                onRetry = {},
                onTurnOnBluetooth = {},
                notificationsOff = true,
            )
        }
    }
}
