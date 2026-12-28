package org.rotisseur.ui.components

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Dp
import org.rotisseur.ui.theme.RotisseurDimensions
import org.rotisseur.ui.theme.RotisseurTheme

/**
 * How a value reads, as the cook states of `docs/UX.md` set it: [Normal]; [Reached], in the
 * target-reached colour (C6); or [Dimmed], in the muted colour while the link is lost (D5, D6),
 * which stays readable. A dimmed value is always shown next to the age of the last reading.
 */
enum class ValueTone { Normal, Reached, Dimmed }

/** The state colour of a banner or a card: target reached, attention or alert. */
enum class StateTone { Ok, Warn, Alert }

/** [normal], or the colour that [ValueTone.Reached] or [ValueTone.Dimmed] gives a value. */
@Composable
@ReadOnlyComposable
internal fun ValueTone.color(normal: Color): Color = when (this) {
    ValueTone.Normal -> normal
    ValueTone.Reached -> RotisseurTheme.colors.ok
    ValueTone.Dimmed -> RotisseurTheme.colors.muted
}

/** The full state colour, for the icon and the title. */
@Composable
@ReadOnlyComposable
internal fun StateTone.color(): Color = when (this) {
    StateTone.Ok -> RotisseurTheme.colors.ok
    StateTone.Warn -> RotisseurTheme.colors.warn
    StateTone.Alert -> RotisseurTheme.colors.alert
}

/** One piece of text in a style of the theme. */
@Composable
internal fun Text(text: String, style: TextStyle, color: Color, modifier: Modifier = Modifier) {
    BasicText(text, modifier, style.copy(color = color))
}

/** Text with spans or paragraphs of its own, such as a bulleted list, in a style of the theme. */
@Composable
internal fun Text(text: AnnotatedString, style: TextStyle, color: Color, modifier: Modifier = Modifier) {
    BasicText(text, modifier, style.copy(color = color))
}

/**
 * A tile or card label, in capitals by its style: the string itself stays in sentence case
 * (`docs/UX.md`, Voice), and the capitals follow the app's language.
 */
@Composable
fun Label(text: String, modifier: Modifier = Modifier, color: Color = RotisseurTheme.colors.muted) {
    val locale = LocalConfiguration.current.locales[0]
    Text(text.uppercase(locale), RotisseurTheme.typography.label, color, modifier)
}

/**
 * An icon, tinted: a Lucide one of [org.rotisseur.ui.icons.RotisseurIcons], or the logo's flame.
 * [contentDescription] is null when the text next to the icon already says what it means.
 */
@Composable
fun Icon(
    icon: ImageVector,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    tint: Color = RotisseurTheme.colors.text2,
    size: Dp = RotisseurDimensions.icon,
) {
    Image(icon, contentDescription, modifier.size(size), colorFilter = ColorFilter.tint(tint))
}
