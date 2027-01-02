// What the wizard's screens share (docs/UX.md, First launch and pairing): full-screen, one
// decision per screen, the content scrolled when it does not fit, the main button at the bottom.
package org.rotisseur.ui.wizard

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import org.rotisseur.ui.components.Card
import org.rotisseur.ui.components.Icon
import org.rotisseur.ui.components.Text
import org.rotisseur.ui.icons.ProbeGeneric
import org.rotisseur.ui.icons.ProbeThermomixSensor
import org.rotisseur.ui.icons.RotisseurIcons
import org.rotisseur.ui.theme.RotisseurDimensions
import org.rotisseur.ui.theme.RotisseurTheme

/**
 * The line illustration of a probe type, by its driver's key: one per key that has a drawing, the
 * generic probe otherwise, so a new driver shows without a change here.
 */
fun probeIllustration(driverKey: String): ImageVector = when (driverKey) {
    "thermomix-sensor" -> RotisseurIcons.ProbeThermomixSensor
    else -> RotisseurIcons.ProbeGeneric
}

/**
 * Below this height, as a phone in landscape, a screen's opening icon sits beside its title rather
 * than above it, so that its text and its button fit without a scroll.
 */
private val COMPACT_HEIGHT = 480.dp

/** Whether the screen is too low to stack a large icon over the title. */
internal val LocalCompactHeight = compositionLocalOf { false }

/**
 * A wizard screen: inside the system bars, centred, no wider than the theme allows, on an unfolded
 * phone as on a tablet.
 */
@Composable
internal fun WizardScaffold(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    BoxWithConstraints(
        modifier.fillMaxSize().background(RotisseurTheme.colors.bg).windowInsetsPadding(WindowInsets.safeDrawing),
        contentAlignment = Alignment.TopCenter,
    ) {
        CompositionLocalProvider(LocalCompactHeight provides (maxHeight < COMPACT_HEIGHT)) {
            Column(
                Modifier.widthIn(max = RotisseurDimensions.contentMaxWidth).fillMaxWidth().fillMaxHeight(),
                content = content,
            )
        }
    }
}

/** A step's content between its top bar and its bottom action, scrolled when it does not fit. */
@Composable
internal fun ColumnScope.StepBody(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier
            .weight(1f)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = RotisseurDimensions.margin, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        content = content,
    )
}

/** Where a step's main button sits: across the bottom, inside the margins. */
internal fun Modifier.bottomAction(): Modifier = fillMaxWidth().padding(RotisseurDimensions.margin)

/**
 * A card's row: an icon, the [label] and, beside it or under it with large text, [end], rather
 * than break a word.
 */
@Composable
internal fun ProbeRow(
    icon: ImageVector,
    label: String,
    iconTint: Color = RotisseurTheme.colors.text2,
    labelColor: Color = RotisseurTheme.colors.text,
    iconSize: Dp = RotisseurDimensions.icon,
    below: (@Composable () -> Unit)? = null,
    end: @Composable () -> Unit = {},
) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Icon(icon, null, tint = iconTint, size = iconSize)
        FlowRow(
            Modifier.weight(1f),
            horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.End),
            itemVerticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                RowTitle(label, color = labelColor)
                below?.invoke()
            }
            end()
        }
    }
}

/** A card's or a row's name, in the weight of a banner's title. */
@Composable
internal fun RowTitle(text: String, modifier: Modifier = Modifier, color: Color = RotisseurTheme.colors.text) {
    Text(text, RotisseurTheme.typography.body.copy(fontWeight = FontWeight.SemiBold), color, modifier)
}

/** A permission on A2: its icon and name, then what Rotisseur needs it for. */
@Composable
internal fun PermissionCardView(icon: ImageVector, title: String, text: String) {
    Card {
        ProbeRow(icon, title)
        BodyText(text, Modifier.padding(top = 4.dp))
    }
}

/** The large icon that opens a step, in a circle of its own colour, faded. */
@Composable
internal fun HeroIcon(icon: ImageVector, tint: Color, modifier: Modifier = Modifier, size: Dp = 76.dp) {
    Box(
        modifier.size(size).clip(CircleShape).background(tint.copy(alpha = 0.16f)),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, null, tint = tint, size = size * 40 / 76)
    }
}

/**
 * A step's opening: its large icon over its [title] or, on a low screen ([LocalCompactHeight]),
 * a smaller one beside it.
 */
@Composable
internal fun HeroTitle(icon: ImageVector, tint: Color, title: String) {
    if (LocalCompactHeight.current) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            HeroIcon(icon, tint, size = 48.dp)
            Title(title)
        }
    } else {
        HeroIcon(icon, tint, Modifier.padding(top = 36.dp, bottom = 12.dp))
        Title(title)
    }
}

/** A wizard step's title, at the top of its content. */
@Composable
internal fun Title(text: String, modifier: Modifier = Modifier) {
    Text(text, RotisseurTheme.typography.title, RotisseurTheme.colors.text, modifier.semantics { heading() })
}

/** A step's running text. */
@Composable
internal fun BodyText(text: String, modifier: Modifier = Modifier, color: Color = RotisseurTheme.colors.text2) {
    Text(text, RotisseurTheme.typography.body, color, modifier)
}

/** A small line under a row's name, or under the list. */
@Composable
internal fun Caption(text: String, modifier: Modifier = Modifier, color: Color = RotisseurTheme.colors.muted) {
    Text(text, RotisseurTheme.typography.caption, color, modifier)
}

/** What a list says while it is empty: [icon] large, a title and a sentence, centred. */
@Composable
internal fun EmptyState(icon: ImageVector, title: String, text: String) {
    val colors = RotisseurTheme.colors
    val typography = RotisseurTheme.typography
    Column(Modifier.fillMaxWidth().padding(top = 108.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        HeroIcon(icon, colors.accent)
        Text(
            title,
            typography.sheetTitle.copy(textAlign = TextAlign.Center),
            colors.text,
            Modifier.padding(top = 22.dp).semantics { heading() },
        )
        Text(text, typography.body.copy(textAlign = TextAlign.Center), colors.text2, Modifier.padding(top = 8.dp))
    }
}
