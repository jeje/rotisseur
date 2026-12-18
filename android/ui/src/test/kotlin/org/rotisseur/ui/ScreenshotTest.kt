package org.rotisseur.ui

import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.rotisseur.ui.sheets.ComponentSheet
import org.rotisseur.ui.sheets.CookSheet
import org.rotisseur.ui.theme.RotisseurTheme

/**
 * The theme's components, in the light and the dark theme, in English and in French. The theme
 * follows the system setting and the strings the language, as on a phone. References are
 * recorded on CI only (Linux), where `verifyRoborazziDebug` checks every pull request against
 * them.
 */
@RunWith(ParameterizedRobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [SCREENSHOT_SDK], qualifiers = SCREENSHOT_DEVICE)
class ScreenshotTest(private val theme: String, private val language: String) {
    private val variant = "$theme-$language"

    @Before
    fun configure() {
        RuntimeEnvironment.setQualifiers("+$language-${nightQualifier(theme)}")
    }

    @Test
    fun cook() = captureRoboImage("cook-$variant.png") { RotisseurTheme { CookSheet() } }

    @Test
    fun components() = captureRoboImage("components-$variant.png") { RotisseurTheme { ComponentSheet() } }

    companion object {
        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "{0}-{1}")
        fun variants(): List<Array<String>> = listOf("en", "fr").flatMap { language ->
            listOf("light", "dark").map { theme -> arrayOf(theme, language) }
        }
    }
}
