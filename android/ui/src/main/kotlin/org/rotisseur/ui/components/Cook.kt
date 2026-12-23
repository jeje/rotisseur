package org.rotisseur.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.progressSemantics
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.layout.LastBaseline
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import org.rotisseur.ui.theme.RotisseurTheme

/**
 * The cook's state, as a chip: a dot and a word. The dot is in the accent colour while cooking,
 * in the target-reached colour with the word once the target is reached, and muted when nothing
 * cooks or the link is lost.
 */
@Composable
fun StateChip(text: String, modifier: Modifier = Modifier, tone: ValueTone = ValueTone.Normal) {
    val colors = RotisseurTheme.colors
    Row(
        modifier
            .height(32.dp)
            .clip(RotisseurTheme.shapes.pill)
            .background(colors.surface)
            .padding(start = 12.dp, end = 14.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(8.dp).clip(CircleShape).background(tone.color(colors.accent)))
        val textColor = if (tone == ValueTone.Reached) colors.ok else colors.text2
        Text(text, RotisseurTheme.typography.caption, textColor)
    }
}

/**
 * The core temperature in the readout style, [value] and [unit] apart, with the target on the
 * right under its label when there is one.
 */
@Composable
fun TemperatureReadout(
    value: String,
    unit: String,
    modifier: Modifier = Modifier,
    targetLabel: String? = null,
    target: String? = null,
    tone: ValueTone = ValueTone.Normal,
) {
    val colors = RotisseurTheme.colors
    val typography = RotisseurTheme.typography
    Row(modifier.fillMaxWidth()) {
        Text(value, typography.readout, tone.color(colors.text), Modifier.alignBy(LastBaseline))
        Text(
            unit,
            typography.display.copy(fontWeight = FontWeight.Normal),
            if (tone == ValueTone.Dimmed) colors.muted else colors.text2,
            Modifier.align(Alignment.Top).padding(start = 6.dp, top = 10.dp),
        )
        Spacer(Modifier.weight(1f))
        if (targetLabel != null && target != null) {
            Column(Modifier.alignBy(LastBaseline), horizontalAlignment = Alignment.End) {
                Label(targetLabel)
                Text(target, typography.title, tone.color(colors.text))
            }
        }
    }
}

/**
 * The cook's progress, from the core at the start of cooking to the target ([progress] from 0 to
 * 1), with [startLabel] and [endLabel] under its two ends; without labels, the bar alone.
 */
@Composable
fun CookProgressBar(
    progress: Float,
    startLabel: String,
    endLabel: String,
    modifier: Modifier = Modifier,
    tone: ValueTone = ValueTone.Normal,
) {
    val colors = RotisseurTheme.colors
    val fill = tone.color(colors.accent)
    val fraction = progress.coerceIn(0f, 1f)
    Column(modifier.fillMaxWidth()) {
        Canvas(Modifier.fillMaxWidth().height(22.dp).progressSemantics(fraction)) {
            val track = 10.dp.toPx()
            val thumb = 11.dp.toPx()
            val ring = 4.dp.toPx()
            val top = (size.height - track) / 2
            val radius = CornerRadius(track / 2)
            val x = thumb + (size.width - 2 * thumb) * fraction
            drawRoundRect(colors.tile, Offset(0f, top), Size(size.width, track), radius)
            drawRoundRect(fill, Offset(0f, top), Size(x, track), radius)
            drawCircle(fill, thumb, Offset(x, center.y))
            drawCircle(colors.bg, thumb - ring, Offset(x, center.y))
        }
        if (startLabel.isNotEmpty() || endLabel.isNotEmpty()) {
            Row(Modifier.fillMaxWidth().padding(top = 9.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(startLabel, RotisseurTheme.typography.caption, colors.muted)
                Text(endLabel, RotisseurTheme.typography.caption, colors.muted)
            }
        }
    }
}
