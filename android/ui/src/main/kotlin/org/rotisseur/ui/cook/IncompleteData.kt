// The cook screen's incomplete data chip and its sheet (docs/UX.md, Following a cook): the core
// reports that the probe's frames keep being rejected, and the person gets a code to report.
package org.rotisseur.ui.cook

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import org.rotisseur.ui.R
import org.rotisseur.ui.components.Icon
import org.rotisseur.ui.components.PrimaryButton
import org.rotisseur.ui.components.Text
import org.rotisseur.ui.icons.RotisseurIcons
import org.rotisseur.ui.icons.TriangleExclamationPoint
import org.rotisseur.ui.theme.RotisseurDimensions
import org.rotisseur.ui.theme.RotisseurTheme
import org.rotisseur.ui.theme.stateBackground
import org.rotisseur.ui.wizard.BodyText

/** What a rejected frame was to bring, so that the sheet says what the person misses. */
enum class MissingData { Temperatures, CookStatus, CookSetup, Battery }

/**
 * The core's frame problem, as the cook screen shows it: its short [code] (`F1`) on the chip, its
 * full [text] (`F1 · status · 122`) to copy, written by the core and never translated, whether the
 * frames arrive [damaged] rather than cut short, and what they were to bring, [missing].
 */
data class IncompleteData(val code: String, val text: String, val damaged: Boolean, val missing: MissingData)

/**
 * The amber chip under the state chip, "Incomplete data · F1", with the warning icon: amber, since
 * following goes on. It is a button, a touch target tall, which [onClick] answers with the sheet.
 */
@Composable
internal fun IncompleteDataChip(data: IncompleteData, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val colors = RotisseurTheme.colors
    Box(
        modifier
            .heightIn(min = RotisseurDimensions.touchTarget)
            .clip(RotisseurTheme.shapes.pill)
            .clickable(
                onClickLabel = stringResource(R.string.action_show_details),
                role = Role.Button,
                onClick = onClick,
            ),
        contentAlignment = Alignment.CenterStart,
    ) {
        Row(
            Modifier
                .height(32.dp)
                .clip(RotisseurTheme.shapes.pill)
                .background(colors.stateBackground(colors.warn))
                .padding(start = 10.dp, end = 14.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(RotisseurIcons.TriangleExclamationPoint, null, tint = colors.warn, size = 16.dp)
            Text(
                stringResource(R.string.chip_incomplete_data, data.code),
                RotisseurTheme.typography.caption,
                colors.warn,
            )
        }
    }
}

/**
 * The incomplete data sheet: its handle, "Incomplete data", what goes wrong with the frames, what
 * the person misses as a result, then the code for the developer and "Copy the code", which
 * [onCopy] answers. It draws its own surface, as the forget sheet does, so that the app hands it
 * to a modal bottom sheet with no container of its own.
 */
@Composable
fun IncompleteDataSheet(data: IncompleteData, onCopy: () -> Unit, modifier: Modifier = Modifier) {
    val colors = RotisseurTheme.colors
    Column(
        modifier
            .fillMaxWidth()
            .clip(RotisseurTheme.shapes.sheet)
            .background(colors.surface)
            .windowInsetsPadding(WindowInsets.navigationBars)
            .padding(horizontal = RotisseurDimensions.margin)
            .padding(bottom = 12.dp),
    ) {
        // The handle, where a drag closes the sheet.
        Box(
            Modifier
                .align(Alignment.CenterHorizontally)
                .padding(vertical = 12.dp)
                .size(width = 36.dp, height = 4.dp)
                .clip(RoundedCornerShape(2.dp))
                .background(colors.faint),
        )
        Text(
            stringResource(R.string.incomplete_data_title),
            RotisseurTheme.typography.sheetTitle,
            colors.text,
            Modifier.padding(top = 8.dp).semantics { heading() },
        )
        val cause = if (data.damaged) R.string.incomplete_data_damaged else R.string.incomplete_data_cut_short
        BodyText(stringResource(cause), Modifier.padding(top = 8.dp))
        BodyText(stringResource(data.missing.consequence()), Modifier.padding(top = 8.dp))
        BodyText(stringResource(R.string.incomplete_data_report), Modifier.padding(top = 16.dp))
        Text(
            data.text,
            RotisseurTheme.typography.body.copy(fontWeight = FontWeight.SemiBold),
            colors.text,
            Modifier.padding(top = 4.dp, bottom = 20.dp),
        )
        PrimaryButton(stringResource(R.string.action_copy_code), onCopy, Modifier.fillMaxWidth())
    }
}

/** The sheet's sentence on what the person misses while frames of this content are rejected. */
private fun MissingData.consequence(): Int = when (this) {
    MissingData.Temperatures -> R.string.incomplete_data_missing_temperatures
    MissingData.CookStatus -> R.string.incomplete_data_missing_status
    MissingData.CookSetup -> R.string.incomplete_data_missing_setup
    MissingData.Battery -> R.string.incomplete_data_missing_battery
}
