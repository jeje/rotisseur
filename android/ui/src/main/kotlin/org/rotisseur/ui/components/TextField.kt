package org.rotisseur.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicSecureTextField
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.KeyboardActionHandler
import androidx.compose.foundation.text.input.TextFieldDecorator
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.error
import androidx.compose.ui.semantics.hideFromAccessibility
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import org.rotisseur.ui.theme.RotisseurDimensions
import org.rotisseur.ui.theme.RotisseurTheme

/** What a [TextField] holds: it picks the keyboard, which never corrects or capitalises. */
enum class TextFieldKind {
    /** A name, such as a user name. */
    Name,

    /** A host name or an IP address. */
    Address,

    /** A password: masked, and neither copied nor suggested by the keyboard. */
    Password,
}

/**
 * One line to type, 54 dp tall, under its [label], with [error] under it once what was typed is
 * refused. The keyboard's action is Next, or Done calling [onDone] when the field ends the form.
 */
@Composable
fun TextField(
    state: TextFieldState,
    label: String,
    kind: TextFieldKind,
    modifier: Modifier = Modifier,
    error: String? = null,
    onDone: (() -> Unit)? = null,
) {
    val colors = RotisseurTheme.colors
    val interactions = remember { MutableInteractionSource() }
    val focused by interactions.collectIsFocusedAsState()
    val outline = when {
        error != null -> colors.alert
        focused -> colors.accent
        else -> colors.border
    }
    val box = Modifier
        .fillMaxWidth()
        .heightIn(min = RotisseurDimensions.buttonHeight)
        .clip(RotisseurTheme.shapes.tile)
        .background(colors.surface)
        .border(if (focused) 2.dp else 1.dp, outline, RotisseurTheme.shapes.tile)
        .semantics {
            contentDescription = label
            if (error != null) error(error)
        }
    val decorator = TextFieldDecorator { typed ->
        Box(Modifier.padding(horizontal = 16.dp, vertical = 14.dp), contentAlignment = Alignment.CenterStart) { typed() }
    }
    val textStyle = RotisseurTheme.typography.body.copy(color = colors.text)
    val cursor = SolidColor(colors.accent)
    val keyboardOptions = KeyboardOptions(
        capitalization = KeyboardCapitalization.None,
        autoCorrectEnabled = false,
        keyboardType = when (kind) {
            TextFieldKind.Name -> KeyboardType.Ascii
            TextFieldKind.Address -> KeyboardType.Uri
            TextFieldKind.Password -> KeyboardType.Password
        },
        imeAction = if (onDone == null) ImeAction.Next else ImeAction.Done,
    )
    val onKeyboardAction = onDone?.let { KeyboardActionHandler { _ -> it() } }
    Column(modifier, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        // Read aloud as the field's own name.
        Text(label, RotisseurTheme.typography.caption, colors.text2, Modifier.semantics { hideFromAccessibility() })
        if (kind == TextFieldKind.Password) {
            BasicSecureTextField(
                state,
                box,
                textStyle = textStyle,
                keyboardOptions = keyboardOptions,
                onKeyboardAction = onKeyboardAction,
                interactionSource = interactions,
                cursorBrush = cursor,
                decorator = decorator,
            )
        } else {
            BasicTextField(
                state,
                box,
                textStyle = textStyle,
                keyboardOptions = keyboardOptions,
                onKeyboardAction = onKeyboardAction,
                lineLimits = TextFieldLineLimits.SingleLine,
                interactionSource = interactions,
                cursorBrush = cursor,
                decorator = decorator,
            )
        }
        if (error != null) {
            Text(
                error,
                RotisseurTheme.typography.caption,
                colors.alert,
                Modifier.semantics { liveRegion = LiveRegionMode.Polite },
            )
        }
    }
}
