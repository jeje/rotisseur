package org.rotisseur.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import org.rotisseur.ui.R
import org.rotisseur.ui.icons.ChevronLeft
import org.rotisseur.ui.icons.RotisseurIcons
import org.rotisseur.ui.theme.RotisseurDimensions
import org.rotisseur.ui.theme.RotisseurTheme
import org.rotisseur.ui.theme.stateBackground
import org.rotisseur.ui.theme.tabularFigures

/**
 * A card on the surface colour, or, with a [tone], on its state colour at 14 % over the
 * background, as the target-reached card.
 */
@Composable
fun Card(modifier: Modifier = Modifier, tone: StateTone? = null, content: @Composable ColumnScope.() -> Unit) {
    val colors = RotisseurTheme.colors
    val background = if (tone == null) colors.surface else colors.stateBackground(tone.color())
    Column(
        modifier.fillMaxWidth().clip(RotisseurTheme.shapes.card).background(background).padding(20.dp),
        content = content,
    )
}

/** A value under its label, as the two tiles side by side under the readout. */
@Composable
fun ValueTile(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    tone: ValueTone = ValueTone.Normal,
) {
    val colors = RotisseurTheme.colors
    Column(
        modifier
            .clip(RotisseurTheme.shapes.tile)
            .background(colors.surface)
            .padding(horizontal = 18.dp, vertical = 16.dp),
    ) {
        Label(label)
        Row(
            Modifier.padding(top = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (icon != null) Icon(icon, null, tint = tone.color(colors.text2))
            Text(value, RotisseurTheme.typography.tileValue, tone.color(colors.text))
        }
    }
}

/**
 * Two items side by side, as two tiles or two buttons, each half the width. When large text
 * leaves either too narrow for its longest word, they stack, each across the width, rather than
 * break the word; so do a lone item and any other count.
 */
@Composable
fun SideBySide(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Layout(content, modifier) { items, constraints ->
        val gap = 12.dp.roundToPx()
        val half = (constraints.maxWidth - gap) / 2
        val stacked = items.size != 2 || items.any { it.minIntrinsicWidth(Constraints.Infinity) > half }
        val width = if (stacked) constraints.maxWidth else half
        val placeables = items.map { it.measure(Constraints(minWidth = width, maxWidth = width)) }
        val height = if (stacked) {
            placeables.sumOf { it.height } + gap * (placeables.size - 1).coerceAtLeast(0)
        } else {
            placeables.maxOf { it.height }
        }
        layout(constraints.maxWidth, height) {
            var offset = 0
            placeables.forEach {
                if (stacked) it.placeRelative(0, offset) else it.placeRelative(offset, 0)
                offset += (if (stacked) it.height else it.width) + gap
            }
        }
    }
}

/**
 * A label and its value on one line across the screen, as the ambient temperature. With large
 * text, the value goes under the label rather than break.
 */
@Composable
fun WideTile(label: String, value: String, modifier: Modifier = Modifier, tone: ValueTone = ValueTone.Normal) {
    FlowRow(
        modifier
            .fillMaxWidth()
            .clip(RotisseurTheme.shapes.tile)
            .background(RotisseurTheme.colors.surface)
            .padding(horizontal = 18.dp, vertical = 20.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
        itemVerticalAlignment = Alignment.CenterVertically,
    ) {
        Label(label, Modifier.weight(1f))
        Text(value, RotisseurTheme.typography.display, tone.color(RotisseurTheme.colors.text))
    }
}

/**
 * A banner at the top of the screen it concerns: what happened in [title] and [text], and the
 * way out in [action] when there is one, beside the text or, with large text, under it. It sits
 * on its state colour at 14 % over the background, with the icon and the title in the full state
 * colour. [tabularFigures] is for a [text] whose figure changes while the banner shows, such as
 * the age of the last reading, so the line does not shift.
 */
@Composable
fun Banner(
    title: String,
    text: String,
    tone: StateTone,
    icon: ImageVector,
    modifier: Modifier = Modifier,
    tabularFigures: Boolean = false,
    action: String? = null,
    onAction: () -> Unit = {},
) {
    val colors = RotisseurTheme.colors
    val typography = RotisseurTheme.typography
    val stateColor = tone.color()
    Row(
        modifier
            .fillMaxWidth()
            .clip(RotisseurTheme.shapes.banner)
            .background(colors.stateBackground(stateColor))
            .padding(start = 16.dp, top = 14.dp, end = if (action == null) 16.dp else 4.dp, bottom = 14.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Icon(icon, null, tint = stateColor)
        FlowRow(
            Modifier.weight(1f),
            horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.End),
            itemVerticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(title, typography.body.copy(fontWeight = FontWeight.SemiBold), stateColor)
                Text(text, typography.caption.let { if (tabularFigures) it.tabularFigures() else it }, colors.text2)
            }
            if (action != null) {
                Box(
                    Modifier
                        .heightIn(min = RotisseurDimensions.touchTarget)
                        .clip(RotisseurTheme.shapes.pill)
                        .clickable(role = Role.Button, onClick = onAction)
                        .padding(horizontal = 12.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(action, typography.body.copy(fontWeight = FontWeight.SemiBold), colors.accent)
                }
            }
        }
    }
}

/**
 * A screen's top bar: back when [onBack] is set, the [title], and [actions] at the end, such as
 * the signal icon and the overflow menu. The bar grows when large text wraps the title, so a
 * probe's number, as in "Thermomix Sensor (2)", always shows.
 */
@Composable
fun TopBar(
    title: String,
    modifier: Modifier = Modifier,
    onBack: (() -> Unit)? = null,
    actions: @Composable RowScope.() -> Unit = {},
) {
    Row(
        modifier.fillMaxWidth().heightIn(min = 60.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (onBack != null) {
            IconButton(RotisseurIcons.ChevronLeft, stringResource(R.string.cd_back), onBack)
        }
        Text(
            title,
            RotisseurTheme.typography.topBar,
            RotisseurTheme.colors.text,
            Modifier
                .weight(1f)
                .padding(start = if (onBack == null) RotisseurDimensions.margin else 4.dp, top = 8.dp, bottom = 8.dp)
                .semantics { heading() },
        )
        actions()
    }
}
