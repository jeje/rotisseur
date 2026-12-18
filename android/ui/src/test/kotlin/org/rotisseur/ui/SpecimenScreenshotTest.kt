package org.rotisseur.ui

import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.rotisseur.ui.sheets.SpecimenSheet
import org.rotisseur.ui.theme.RotisseurTheme

/**
 * The theme's type scale and colours, once per theme: figures and colours do not change with the
 * language.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [SCREENSHOT_SDK], qualifiers = SCREENSHOT_DEVICE)
class SpecimenScreenshotTest {
    @Test
    fun light() = specimen("light")

    @Test
    fun dark() = specimen("dark")

    private fun specimen(theme: String) {
        RuntimeEnvironment.setQualifiers("+${nightQualifier(theme)}")
        captureRoboImage("specimen-$theme.png") { RotisseurTheme { SpecimenSheet() } }
    }
}
