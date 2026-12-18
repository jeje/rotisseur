package org.rotisseur.ui

import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.createFontFamilyResolver
import androidx.compose.ui.text.intl.LocaleList
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.rotisseur.ui.sheets.SPECIMEN_FIGURES
import org.rotisseur.ui.theme.DefaultTypography
import org.rotisseur.ui.theme.tabularFigures

/**
 * `cook-notification` › Readable figures: 11 °C, 19 °C and 88 °C have the same width in every
 * figure style of the theme, so a value does not shift as it changes. Text styles keep
 * proportional figures, unless a component asks for tabular ones.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [SCREENSHOT_SDK])
class TabularFiguresTest {
    private val measurer = RuntimeEnvironment.getApplication().let { context ->
        TextMeasurer(createFontFamilyResolver(context), LocaleList("en"), Density(context), LayoutDirection.Ltr)
    }

    private fun widths(style: TextStyle): List<Int> =
        SPECIMEN_FIGURES.map { measurer.measure(it, style).size.width }

    @Test
    fun `every figure style sets the three values at one width`() {
        DefaultTypography.figureStyles.forEach { (name, style) ->
            val widths = widths(style)
            assertEquals("$name: $widths", 1, widths.distinct().size)
        }
    }

    @Test
    fun `a text style keeps proportional figures`() {
        val widths = widths(DefaultTypography.body)
        assertNotEquals("$widths", 1, widths.distinct().size)
    }

    @Test
    fun `a text style asked for tabular figures sets the three values at one width`() {
        val widths = widths(DefaultTypography.caption.tabularFigures())
        assertEquals("$widths", 1, widths.distinct().size)
    }
}
