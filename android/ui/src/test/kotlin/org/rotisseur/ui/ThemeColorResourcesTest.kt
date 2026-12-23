package org.rotisseur.ui

import androidx.compose.ui.graphics.toArgb
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.rotisseur.ui.theme.LightColors

/**
 * The colour resources copy the light theme's tokens, for the drawables that cannot read them:
 * a token changed in `theme/Colors.kt` without its resource fails here.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [SCREENSHOT_SDK])
class ThemeColorResourcesTest {
    private val context = RuntimeEnvironment.getApplication()

    @Test
    fun `the accent resource is the light theme's accent`() {
        assertEquals(LightColors.accent.toArgb(), context.getColor(R.color.theme_accent))
    }

    @Test
    fun `the ok resource is the light theme's ok`() {
        assertEquals(LightColors.ok.toArgb(), context.getColor(R.color.theme_ok))
    }
}
