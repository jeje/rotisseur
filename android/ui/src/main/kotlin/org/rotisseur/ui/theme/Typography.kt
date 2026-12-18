package org.rotisseur.ui.theme

import androidx.compose.runtime.Immutable
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import org.rotisseur.ui.R

/**
 * Sora, in the two weights the theme uses. It has no narrow no-break space (U+202F), which French
 * typography needs: that one character falls back to the system typeface.
 */
val Sora = FontFamily(
    Font(R.font.sora_regular, FontWeight.Normal),
    Font(R.font.sora_semibold, FontWeight.SemiBold),
)

/**
 * The type scale of `docs/UX.md`. The figure styles of [figureStyles] use tabular figures, so
 * digits share one width and a value does not shift as it changes (`cook-notification` ›
 * Readable figures). The text styles keep Sora's proportional figures, which read better in a
 * sentence; [tabularFigures] gives them tabular ones for a figure that changes while it shows.
 */
@Immutable
data class RotisseurTypography(
    /** Core temperature. */
    val readout: TextStyle,
    /** Remaining time. */
    val countdown: TextStyle,
    /** Remaining time when it is a word ("Estimating…", "about 15 min"). */
    val countdownWord: TextStyle,
    /** Screen titles, the wide tile's value. */
    val display: TextStyle,
    /** The probe's name in the cook screen's top bar. */
    val topBar: TextStyle,
    /** Wizard and state titles; the target next to the readout. */
    val title: TextStyle,
    /** Bottom sheets, target-reached card. */
    val sheetTitle: TextStyle,
    /** Tile values. */
    val tileValue: TextStyle,
    /** Sentences. */
    val body: TextStyle,
    /** Secondary lines, chips. */
    val caption: TextStyle,
    /** Tile and card labels, set in capitals by [org.rotisseur.ui.components.Label]. */
    val label: TextStyle,
) {
    /** Every style, under its name in `docs/UX.md`. */
    val styles: List<Pair<String, TextStyle>>
        get() = listOf(
            "Readout" to readout,
            "Countdown" to countdown,
            "Countdown, word" to countdownWord,
            "Display" to display,
            "Top bar" to topBar,
            "Title" to title,
            "Sheet title" to sheetTitle,
            "Tile value" to tileValue,
            "Body" to body,
            "Caption" to caption,
            "Label" to label,
        )

    /** The styles with tabular figures, under their names in `docs/UX.md`. */
    val figureStyles: List<Pair<String, TextStyle>>
        get() = listOf(
            "Readout" to readout,
            "Countdown" to countdown,
            "Countdown, word" to countdownWord,
            "Display" to display,
            "Title" to title,
            "Tile value" to tileValue,
        )
}

/**
 * This style with tabular figures, for a figure that changes while it shows inside a text, such
 * as the age of the last reading. Only the digits change.
 */
fun TextStyle.tabularFigures(): TextStyle = copy(fontFeatureSettings = "tnum")

private fun style(size: Float, weight: FontWeight, letterSpacingEm: Float = 0f, lineHeightEm: Float = 1.25f) =
    TextStyle(
        fontFamily = Sora,
        fontWeight = weight,
        fontSize = size.sp,
        letterSpacing = letterSpacingEm.em,
        lineHeight = lineHeightEm.em,
    )

/** The theme's type scale, the same in both themes. */
val DefaultTypography = RotisseurTypography(
    readout = style(112f, FontWeight.Normal, letterSpacingEm = -0.03f, lineHeightEm = 0.95f).tabularFigures(),
    countdown = style(46f, FontWeight.SemiBold, letterSpacingEm = -0.02f, lineHeightEm = 1.1f).tabularFigures(),
    countdownWord = style(34f, FontWeight.SemiBold, letterSpacingEm = -0.02f, lineHeightEm = 1.1f).tabularFigures(),
    display = style(30f, FontWeight.SemiBold, lineHeightEm = 1.2f).tabularFigures(),
    topBar = style(18f, FontWeight.SemiBold),
    title = style(26f, FontWeight.SemiBold, lineHeightEm = 1.2f).tabularFigures(),
    sheetTitle = style(22f, FontWeight.SemiBold, lineHeightEm = 1.2f),
    tileValue = style(24f, FontWeight.SemiBold, lineHeightEm = 1.2f).tabularFigures(),
    body = style(16f, FontWeight.Normal, lineHeightEm = 1.5f),
    caption = style(13.5f, FontWeight.Normal, lineHeightEm = 1.45f),
    label = style(11.5f, FontWeight.SemiBold, letterSpacingEm = 0.09f, lineHeightEm = 1.3f),
)
