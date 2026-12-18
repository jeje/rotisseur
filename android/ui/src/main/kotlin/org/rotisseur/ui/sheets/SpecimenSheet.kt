package org.rotisseur.ui.sheets

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.dp
import org.rotisseur.ui.components.Text
import org.rotisseur.ui.theme.RotisseurDimensions
import org.rotisseur.ui.theme.RotisseurTheme
import kotlin.math.roundToInt

/** Three values whose figures differ in width in a proportional typeface. */
internal val SPECIMEN_FIGURES = listOf("11 °C", "19 °C", "88 °C")

/**
 * The theme's type scale and colours, for the screenshot tests. Each style sets the same three
 * values on the tile colour: in a figure style, tabular figures show as three boxes of one width
 * (`cook-notification` › Readable figures); in a text style, proportional figures show as boxes
 * of different widths. Names and sizes are the ones of `docs/UX.md`, in English in both
 * languages.
 */
@Composable
internal fun SpecimenSheet(modifier: Modifier = Modifier) {
    Column(
        modifier
            .fillMaxWidth()
            .background(RotisseurTheme.colors.bg)
            .padding(RotisseurDimensions.margin),
        verticalArrangement = Arrangement.spacedBy(32.dp),
    ) {
        TypeScale()
        Swatches()
    }
}

@Composable
private fun TypeScale() {
    val colors = RotisseurTheme.colors
    val typography = RotisseurTheme.typography
    Column(verticalArrangement = Arrangement.spacedBy(20.dp)) {
        typography.styles.forEach { (name, style) ->
            val figures = if (name to style in typography.figureStyles) "tabular" else "proportional"
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("$name · ${style.fontSize.value.trimmed()} sp · $figures", typography.caption, colors.muted)
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    SPECIMEN_FIGURES.forEach { value ->
                        Text(value, style, colors.text, Modifier.background(colors.tile))
                    }
                }
            }
        }
    }
}

@Composable
private fun Swatches() {
    val colors = RotisseurTheme.colors
    val shape = RoundedCornerShape(10.dp)
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        colors.tokens.forEach { (name, color) ->
            Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(40.dp).clip(shape).background(color).border(1.dp, colors.border, shape))
                Column {
                    Text(name, RotisseurTheme.typography.body, colors.text)
                    Text(color.hex(), RotisseurTheme.typography.caption, colors.muted)
                }
            }
        }
    }
}

/** "#RRGGBB", followed by the opacity when the colour is not opaque. */
private fun Color.hex(): String {
    val rgb = (toArgb() and 0xFFFFFF).toString(16).padStart(6, '0').uppercase()
    return if (alpha == 1f) "#$rgb" else "#$rgb at ${(alpha * 100).roundToInt()}%"
}

/** 112 as "112", 13.5 as "13.5". */
private fun Float.trimmed(): String = if (this % 1f == 0f) toInt().toString() else toString()
