package org.rotisseur.ui.sheets

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import org.rotisseur.ui.R
import org.rotisseur.ui.components.Banner
import org.rotisseur.ui.components.Card
import org.rotisseur.ui.components.CookProgressBar
import org.rotisseur.ui.components.PrimaryButton
import org.rotisseur.ui.components.SideBySide
import org.rotisseur.ui.components.StateChip
import org.rotisseur.ui.components.StateTone
import org.rotisseur.ui.components.TemperatureReadout
import org.rotisseur.ui.components.Text
import org.rotisseur.ui.components.TextButton
import org.rotisseur.ui.components.TonalButton
import org.rotisseur.ui.components.ValueTile
import org.rotisseur.ui.components.ValueTone
import org.rotisseur.ui.icons.Bell
import org.rotisseur.ui.icons.BluetoothOff
import org.rotisseur.ui.icons.BluetoothSearching
import org.rotisseur.ui.icons.CircleCheck
import org.rotisseur.ui.icons.RotateCw
import org.rotisseur.ui.icons.RotisseurIcons
import org.rotisseur.ui.icons.SignalHigh
import org.rotisseur.ui.icons.SignalLow
import org.rotisseur.ui.icons.SignalMedium
import org.rotisseur.ui.icons.SignalZero
import org.rotisseur.ui.icons.TriangleExclamationPoint
import org.rotisseur.ui.theme.RotisseurDimensions
import org.rotisseur.ui.theme.RotisseurTheme

/**
 * The theme's components in the states `docs/UX.md` gives them, with hand-written values, for
 * the screenshot tests: target reached (C6), reconnecting (D5), the banners, among them nothing
 * found (D9) with its icon action and its list, the chips, the buttons and the signal levels.
 */
@Composable
internal fun ComponentSheet(modifier: Modifier = Modifier) {
    Column(
        modifier
            .fillMaxWidth()
            .background(RotisseurTheme.colors.bg)
            .padding(RotisseurDimensions.margin),
        verticalArrangement = Arrangement.spacedBy(32.dp),
    ) {
        TargetReached()
        Reconnecting()
        Banners()
        Chips()
        Buttons()
        SignalLevels()
    }
}

@Composable
private fun TargetReached() {
    val colors = RotisseurTheme.colors
    val target = stringResource(R.string.temperature_celsius, 65)
    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        StateChip(stringResource(R.string.chip_target_reached), tone = ValueTone.Reached)
        TemperatureReadout(
            "65",
            stringResource(R.string.unit_celsius),
            targetLabel = stringResource(R.string.label_target),
            target = target,
            tone = ValueTone.Reached,
        )
        CookProgressBar(
            progress = 1f,
            startLabel = stringResource(R.string.temperature_celsius, 6),
            endLabel = stringResource(R.string.progress_target, target),
            tone = ValueTone.Reached,
        )
        Card(tone = StateTone.Ok) {
            Text(stringResource(R.string.reached_title), RotisseurTheme.typography.sheetTitle, colors.ok)
            Text(
                stringResource(R.string.reached_text, stringResource(R.string.duration_minutes, 28)),
                RotisseurTheme.typography.body,
                colors.text2,
                Modifier.padding(top = 4.dp),
            )
            PrimaryButton(
                stringResource(R.string.action_got_it),
                onClick = {},
                Modifier.fillMaxWidth().padding(top = 16.dp),
            )
        }
    }
}

@Composable
private fun Reconnecting() {
    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Banner(
            stringResource(R.string.reconnecting_title),
            stringResource(R.string.reconnecting_text, 18),
            StateTone.Warn,
            RotisseurIcons.BluetoothSearching,
            tabularFigures = true,
        )
        StateChip(stringResource(R.string.chip_cooking), tone = ValueTone.Dimmed)
        TemperatureReadout(
            "52",
            stringResource(R.string.unit_celsius),
            targetLabel = stringResource(R.string.label_target),
            target = stringResource(R.string.temperature_celsius, 65),
            tone = ValueTone.Dimmed,
        )
        SideBySide {
            ValueTile(
                stringResource(R.string.label_elapsed),
                stringResource(R.string.duration_minutes, 18),
                tone = ValueTone.Dimmed,
            )
            ValueTile(
                stringResource(R.string.label_signal),
                stringResource(R.string.signal_none),
                icon = RotisseurIcons.SignalZero,
                tone = ValueTone.Dimmed,
            )
        }
    }
}

@Composable
private fun Banners() {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Banner(
            stringResource(R.string.bluetooth_off_title),
            stringResource(R.string.bluetooth_off_text),
            StateTone.Warn,
            RotisseurIcons.BluetoothOff,
            action = stringResource(R.string.action_turn_on),
        )
        Banner(
            stringResource(R.string.notifications_off_title),
            stringResource(R.string.notifications_off_text),
            StateTone.Warn,
            RotisseurIcons.Bell,
            action = stringResource(R.string.action_turn_on),
        )
        Banner(
            stringResource(R.string.no_probe_title),
            stringResource(R.string.no_probe_text),
            StateTone.Warn,
            RotisseurIcons.TriangleExclamationPoint,
            items = stringArrayResource(R.array.no_probe_checks).toList(),
            action = stringResource(R.string.action_try_again),
            actionIcon = RotisseurIcons.RotateCw,
        )
        Banner(
            stringResource(R.string.probe_lost_title),
            stringResource(R.string.probe_lost_text, stringResource(R.string.duration_minutes, 1)),
            StateTone.Alert,
            RotisseurIcons.TriangleExclamationPoint,
            tabularFigures = true,
        )
        Banner(
            stringResource(R.string.target_reached_title, stringResource(R.string.temperature_celsius, 65)),
            stringResource(R.string.target_reached_text),
            StateTone.Ok,
            RotisseurIcons.CircleCheck,
        )
    }
}

@Composable
private fun Chips() {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        StateChip(stringResource(R.string.chip_no_cook), tone = ValueTone.Dimmed)
        StateChip(stringResource(R.string.chip_target_set), tone = ValueTone.Dimmed)
        StateChip(stringResource(R.string.chip_cooking))
        StateChip(stringResource(R.string.chip_target_reached), tone = ValueTone.Reached)
        StateChip(stringResource(R.string.chip_cook_ended), tone = ValueTone.Dimmed)
    }
}

@Composable
private fun Buttons() {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        SideBySide {
            TonalButton(stringResource(R.string.action_cancel), onClick = {})
            PrimaryButton(stringResource(R.string.action_try_again), onClick = {})
        }
        PrimaryButton(stringResource(R.string.action_continue), onClick = {}, Modifier.fillMaxWidth(), enabled = false)
        TextButton(
            stringResource(R.string.action_stop_following),
            onClick = {},
            Modifier.align(Alignment.CenterHorizontally),
        )
    }
}

@Composable
private fun SignalLevels() {
    val levels: List<Pair<Int, ImageVector>> = listOf(
        R.string.signal_good to RotisseurIcons.SignalHigh,
        R.string.signal_fair to RotisseurIcons.SignalMedium,
        R.string.signal_weak to RotisseurIcons.SignalLow,
        R.string.signal_none to RotisseurIcons.SignalZero,
    )
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        levels.chunked(2).forEach { pair ->
            SideBySide {
                pair.forEach { (level, icon) -> ValueTile(stringResource(R.string.label_signal), stringResource(level), icon = icon) }
            }
        }
    }
}
