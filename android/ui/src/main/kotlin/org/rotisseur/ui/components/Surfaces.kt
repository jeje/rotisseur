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
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.ui.text.ParagraphStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.withStyle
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
    Tile(label, modifier) { TileValueRow(value, icon, tone) }
}

/** One of the values of a [ValuesTile]: [value], with its [icon], and [caption] under it. */
data class TileValue(val value: String, val caption: String, val icon: ImageVector?)

/**
 * Several values under one label, each with its icon and a caption under it, as the signal tile's
 * phone and probe.
 */
@Composable
fun ValuesTile(
    label: String,
    values: List<TileValue>,
    modifier: Modifier = Modifier,
    tone: ValueTone = ValueTone.Normal,
) {
    val colors = RotisseurTheme.colors
    Tile(label, modifier) {
        values.forEach { item ->
            TileValueRow(item.value, item.icon, tone) {
                Text(item.caption, RotisseurTheme.typography.caption, tone.color(colors.text2))
            }
        }
    }
}

/** A tile's surface, with its [label] above its content. */
@Composable
private fun Tile(label: String, modifier: Modifier, content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier
            .clip(RotisseurTheme.shapes.tile)
            .background(RotisseurTheme.colors.surface)
            .padding(horizontal = 18.dp, vertical = 16.dp),
    ) {
        Label(label)
        content()
    }
}

/** A tile's value, after its [icon], with what [under] adds below it. */
@Composable
private fun TileValueRow(
    value: String,
    icon: ImageVector?,
    tone: ValueTone,
    under: @Composable () -> Unit = {},
) {
    val colors = RotisseurTheme.colors
    Row(
        Modifier.padding(top = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) Icon(icon, null, tint = tone.color(colors.text2))
        Column {
            Text(value, RotisseurTheme.typography.tileValue, tone.color(colors.text))
            under()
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
 * text, the value goes under the label rather than break. A [supporting] line, when given, says
 * under them how to read the value, across the tile, and keeps its colour when the value is
 * [ValueTone.Dimmed]: it describes the value, not the reading.
 */
@Composable
fun WideTile(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    tone: ValueTone = ValueTone.Normal,
    supporting: String? = null,
) {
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
        // Across the whole tile, so the flow puts it on a line of its own.
        supporting?.let {
            Text(it, RotisseurTheme.typography.caption, RotisseurTheme.colors.text2, Modifier.fillMaxWidth())
        }
    }
}

/**
 * A banner at the top of the screen it concerns: what happened in [title] and [text], and the
 * way out in [action] when there is one. A text action goes under the text, at the end, so that
 * the text keeps the width; with [actionIcon], the action is that icon in the top corner, beside
 * the title, with [action] read aloud and shown on a long press. It sits on its state colour at 14 % over the
 * background, with the icon and the title in the full state colour. [items], such as things to
 * check, follow [text] as a bulleted list, so that a wrapped line does not read as a new item.
 * [tabularFigures] is for a [text] whose figure changes while the banner shows, such as the age of
 * the last reading, so the line does not shift.
 */
@Composable
fun Banner(
    title: String,
    text: String,
    tone: StateTone,
    icon: ImageVector,
    modifier: Modifier = Modifier,
    tabularFigures: Boolean = false,
    items: List<String> = emptyList(),
    action: String? = null,
    actionIcon: ImageVector? = null,
    onAction: () -> Unit = {},
) {
    val colors = RotisseurTheme.colors
    val typography = RotisseurTheme.typography
    val stateColor = tone.color()
    val textAction = action != null && actionIcon == null
    Box(
        modifier
            .fillMaxWidth()
            .clip(RotisseurTheme.shapes.banner)
            .background(colors.stateBackground(stateColor)),
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                // A text action's touch target brings its own room, which the padding gives back.
                .padding(
                    start = 16.dp,
                    top = 14.dp,
                    end = if (textAction) 4.dp else 16.dp,
                    bottom = if (textAction) 4.dp else 14.dp,
                ),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Icon(icon, null, tint = stateColor)
            Column(Modifier.weight(1f)) {
                Column(
                    Modifier.padding(end = if (textAction) 12.dp else 0.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Text(
                        title,
                        typography.body.copy(fontWeight = FontWeight.SemiBold),
                        stateColor,
                        // Room for an icon action in the corner; the text below runs under it.
                        Modifier.padding(end = if (actionIcon != null) 36.dp else 0.dp),
                    )
                    val body = buildAnnotatedString {
                        if (items.isEmpty()) {
                            append(text)
                        } else {
                            // Each item is a paragraph, whose line height is trimmed at both ends by default,
                            // which would set the items closer together than the lines of a wrapped one. Only
                            // the outer edges of the whole text are trimmed, so every step is one line height.
                            withStyle(trimmed(LineHeightStyle.Trim.FirstLineTop)) { append(text) }
                            withBulletList {
                                items.forEachIndexed { index, item ->
                                    val trim = if (index == items.lastIndex) LineHeightStyle.Trim.LastLineBottom else LineHeightStyle.Trim.None
                                    withStyle(trimmed(trim)) { withBulletListItem { append(item) } }
                                }
                            }
                        }
                    }
                    Text(body, typography.caption.let { if (tabularFigures) it.tabularFigures() else it }, colors.text2)
                }
                if (action != null && actionIcon == null) {
                    Box(
                        Modifier
                            .align(Alignment.End)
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
        if (action != null && actionIcon != null) {
            // In the corner, centred on the title's line like the leading icon.
            IconButton(
                actionIcon,
                action,
                onAction,
                Modifier.align(Alignment.TopEnd).padding(top = 2.dp, end = 4.dp),
                tint = colors.accent,
            )
        }
    }
}

/**
 * A screen's top bar: back when [onBack] is set, the [title], and [actions] at the end, such as
 * the signal icon and the overflow menu. The bar grows when large text wraps the title, so a
 * probe's number, as in "Thermomix Sensor (2)", always shows. Without a title, as on the screens
 * whose title opens their content (`docs/UX.md`, A and B), the bar keeps only back and [actions].
 */
@Composable
fun TopBar(
    title: String?,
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
        if (title == null) {
            Spacer(Modifier.weight(1f))
        } else {
            Text(
                title,
                RotisseurTheme.typography.topBar,
                RotisseurTheme.colors.text,
                Modifier
                    .weight(1f)
                    .padding(start = if (onBack == null) RotisseurDimensions.margin else 4.dp, top = 8.dp, bottom = 8.dp)
                    .semantics { heading() },
            )
        }
        actions()
    }
}

/**
 * A short message over the bottom of a screen, in the inverted colours, such as D7's "Probe back
 * in its charger: monitoring ended." The screen that shows it decides how long it stays.
 */
@Composable
fun Snackbar(text: String, modifier: Modifier = Modifier) {
    Box(
        modifier
            .fillMaxWidth()
            .clip(RotisseurTheme.shapes.tile)
            .background(RotisseurTheme.colors.text)
            .padding(horizontal = 16.dp, vertical = 14.dp),
    ) {
        Text(text, RotisseurTheme.typography.body, RotisseurTheme.colors.bg)
    }
}

/** A paragraph whose line height is trimmed only at [trim], spread proportionally like the default. */
private fun trimmed(trim: LineHeightStyle.Trim) =
    ParagraphStyle(lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Proportional, trim))
