// A notification's content drawn with the theme, as a Live Update lays it out: what the screenshot
// tests record in both themes and both languages. Android draws the notification itself; this
// preview only shows its small icon, the logo's flame, with its words, its progress and its action.
package org.rotisseur.ui.notification

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.unit.dp
import org.rotisseur.ui.R
import org.rotisseur.ui.components.Card
import org.rotisseur.ui.components.CookProgressBar
import org.rotisseur.ui.components.Icon
import org.rotisseur.ui.components.Text
import org.rotisseur.ui.components.TextButton
import org.rotisseur.ui.components.ValueTone
import org.rotisseur.ui.theme.RotisseurTheme

/**
 * A notification showing [text], as a Live Update: the probe's name in the header when given, as
 * with several cooks or on an alert, the [progress] from the starting core to the target when it has one, and its
 * [action]. No chronometer and no details: the text says the time, and the details stay in the app.
 */
@Composable
internal fun NotificationPreview(
    text: NotificationText,
    modifier: Modifier = Modifier,
    probeName: String? = null,
    progress: Float? = null,
    action: String? = null,
) {
    val colors = RotisseurTheme.colors
    val typography = RotisseurTheme.typography
    Card(modifier) {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(ImageVector.vectorResource(R.drawable.ic_notification), contentDescription = null, tint = colors.accent)
                Text(
                    probeName?.let { stringResource(R.string.notification_joined, APP_NAME, it) } ?: APP_NAME,
                    typography.caption,
                    colors.text2,
                )
            }
            Text(text.title, typography.sheetTitle, colors.text)
            Text(text.text, typography.body, colors.text2)
            progress?.let {
                CookProgressBar(
                    it,
                    startLabel = "",
                    endLabel = "",
                    Modifier.padding(vertical = 4.dp),
                    tone = if (it >= 1f) ValueTone.Reached else ValueTone.Normal,
                )
            }
            action?.let { TextButton(it, onClick = {}, Modifier.align(Alignment.End)) }
        }
    }
}

/** The app's name, as Android's header shows it; a name, the same in every language. */
private const val APP_NAME = "Rotisseur"
