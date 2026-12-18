package org.rotisseur.ui.sheets

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import org.rotisseur.ui.R
import org.rotisseur.ui.components.Card
import org.rotisseur.ui.components.CookProgressBar
import org.rotisseur.ui.components.Icon
import org.rotisseur.ui.components.IconButton
import org.rotisseur.ui.components.Label
import org.rotisseur.ui.components.SideBySide
import org.rotisseur.ui.components.StateChip
import org.rotisseur.ui.components.TemperatureReadout
import org.rotisseur.ui.components.Text
import org.rotisseur.ui.components.TextButton
import org.rotisseur.ui.components.TopBar
import org.rotisseur.ui.components.ValueTile
import org.rotisseur.ui.components.WideTile
import org.rotisseur.ui.icons.EllipsisVertical
import org.rotisseur.ui.icons.RotisseurIcons
import org.rotisseur.ui.icons.SignalHigh
import org.rotisseur.ui.theme.RotisseurDimensions
import org.rotisseur.ui.theme.RotisseurTheme

/** A probe's display name, as its driver gives it: sample data, not a string of the app. */
internal const val SAMPLE_PROBE_NAME = "Thermomix Sensor"

/**
 * The cook screen while cooking with a settled estimate (C5 in `docs/UX.md`), built from the
 * theme's components with hand-written values, for the screenshot tests.
 */
@Composable
internal fun CookSheet(modifier: Modifier = Modifier) {
    val colors = RotisseurTheme.colors
    val typography = RotisseurTheme.typography
    val signal = stringResource(R.string.signal_good)
    val target = stringResource(R.string.temperature_celsius, 65)
    Column(modifier.fillMaxWidth().background(colors.bg)) {
        CookTopBar(signal)
        Column(
            Modifier.padding(
                start = RotisseurDimensions.margin,
                top = 8.dp,
                end = RotisseurDimensions.margin,
                bottom = RotisseurDimensions.margin,
            ),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            StateChip(stringResource(R.string.chip_cooking))
            TemperatureReadout(
                "52",
                stringResource(R.string.unit_celsius),
                targetLabel = stringResource(R.string.label_target),
                target = target,
            )
            CookProgressBar(
                progress = (52f - 6f) / (65f - 6f),
                startLabel = stringResource(R.string.temperature_celsius, 6),
                endLabel = stringResource(R.string.progress_target, target),
            )
            Card {
                Label(stringResource(R.string.label_remaining))
                Text("12:34", typography.countdown, colors.text, Modifier.padding(top = 6.dp))
                Text(stringResource(R.string.remaining_ready_around, "19:42"), typography.body, colors.text2)
            }
            WideTile(stringResource(R.string.label_ambient_probe), stringResource(R.string.temperature_celsius, 162))
            SideBySide {
                ValueTile(stringResource(R.string.label_elapsed), stringResource(R.string.duration_minutes, 18))
                ValueTile(stringResource(R.string.label_signal), signal, icon = RotisseurIcons.SignalHigh)
            }
            TextButton(
                stringResource(R.string.action_stop_following),
                onClick = {},
                Modifier.align(Alignment.CenterHorizontally),
            )
        }
    }
}

/** The cook screen's top bar: back, the probe's name, the signal icon and the overflow menu. */
@Composable
private fun CookTopBar(signal: String) {
    TopBar(SAMPLE_PROBE_NAME, onBack = {}) {
        Icon(
            RotisseurIcons.SignalHigh,
            stringResource(R.string.cd_signal, signal),
            Modifier.padding(horizontal = 12.dp),
        )
        IconButton(RotisseurIcons.EllipsisVertical, stringResource(R.string.cd_more), onClick = {})
    }
}
