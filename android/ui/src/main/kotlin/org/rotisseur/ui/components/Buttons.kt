package org.rotisseur.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.PlainTooltip
import androidx.compose.material3.TooltipAnchorPosition
import androidx.compose.material3.TooltipBox
import androidx.compose.material3.TooltipDefaults
import androidx.compose.material3.rememberTooltipState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import org.rotisseur.ui.theme.RotisseurDimensions
import org.rotisseur.ui.theme.RotisseurTheme

/**
 * The screen's main action: a pill in the accent colour, 54 dp tall. Its text is a verb. Disabled,
 * it stays in place in the tile colour, its text faint, and is read aloud as dimmed.
 */
@Composable
fun PrimaryButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true) {
    val colors = RotisseurTheme.colors
    PillButton(
        text,
        onClick,
        modifier,
        if (enabled) colors.accent else colors.tile,
        if (enabled) colors.onAccent else colors.faint,
        RotisseurDimensions.buttonHeight,
        enabled = enabled,
    )
}

/** A second action next to a [PrimaryButton]: a pill in the tile colour, 54 dp tall. */
@Composable
fun TonalButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val colors = RotisseurTheme.colors
    PillButton(text, onClick, modifier, colors.tile, colors.text, RotisseurDimensions.buttonHeight)
}

/** A quiet action, such as Stop following: text alone, on a 48 dp touch target. */
@Composable
fun TextButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    PillButton(
        text,
        onClick,
        modifier,
        Color.Transparent,
        RotisseurTheme.colors.text2,
        RotisseurDimensions.touchTarget,
        RotisseurTheme.typography.body,
    )
}

/**
 * An icon alone, on a 48 dp touch target, such as the top bar's back arrow. A long press shows
 * [contentDescription] in a tooltip, for those who do not recognise the icon. Material's tooltip
 * is still experimental; the opt-in stays on this one component.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun IconButton(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    tint: Color = RotisseurTheme.colors.text,
) {
    val colors = RotisseurTheme.colors
    // TooltipBox hands its modifier to an inner box, where a Row's align or weight is lost.
    Box(modifier) {
        TooltipBox(
            positionProvider = TooltipDefaults.rememberTooltipPositionProvider(TooltipAnchorPosition.Above),
            tooltip = {
                // Not read aloud: the button already carries the same words.
                PlainTooltip(containerColor = colors.text, contentColor = colors.bg) {
                    Text(contentDescription, RotisseurTheme.typography.caption, colors.bg)
                }
            },
            state = rememberTooltipState(),
        ) {
            Box(
                Modifier
                    .size(RotisseurDimensions.touchTarget)
                    .clip(CircleShape)
                    .clickable(role = Role.Button, onClick = onClick),
                contentAlignment = Alignment.Center,
            ) {
                Icon(icon, contentDescription, tint = tint)
            }
        }
    }
}

/**
 * A setting that is on or off: a pill track, in the accent colour when [checked], with its thumb
 * at the end; off, the track is the tile colour and the thumb sits at the start. With
 * [onCheckedChange], it toggles on its own 48 dp touch target; without, it only shows the state,
 * and the row that holds it, such as a settings card, toggles instead.
 */
@Composable
fun Switch(checked: Boolean, onCheckedChange: ((Boolean) -> Unit)?, modifier: Modifier = Modifier) {
    val colors = RotisseurTheme.colors
    val toggle =
        if (onCheckedChange == null) {
            Modifier
        } else {
            Modifier.toggleable(checked, role = Role.Switch, onValueChange = onCheckedChange)
        }
    Box(modifier.then(toggle).size(SWITCH_WIDTH + 4.dp, RotisseurDimensions.touchTarget), Alignment.Center) {
        Box(
            Modifier
                .size(SWITCH_WIDTH, SWITCH_HEIGHT)
                .clip(RotisseurTheme.shapes.pill)
                .background(if (checked) colors.accent else colors.tile)
                .border(1.dp, if (checked) colors.accent else colors.border, RotisseurTheme.shapes.pill),
            contentAlignment = Alignment.CenterStart,
        ) {
            Box(
                Modifier
                    .offset(x = if (checked) SWITCH_WIDTH - SWITCH_HEIGHT + 4.dp else 4.dp)
                    .size(SWITCH_HEIGHT - 8.dp)
                    .clip(CircleShape)
                    .background(if (checked) colors.onAccent else colors.muted),
            )
        }
    }
}

private val SWITCH_WIDTH = 52.dp
private val SWITCH_HEIGHT = 32.dp

@Composable
private fun PillButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier,
    container: Color,
    content: Color,
    height: Dp,
    style: TextStyle = RotisseurTheme.typography.body.copy(fontWeight = FontWeight.SemiBold),
    enabled: Boolean = true,
) {
    Box(
        modifier
            .heightIn(min = height)
            .clip(RotisseurTheme.shapes.pill)
            .background(container)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = 24.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, style, content)
    }
}
