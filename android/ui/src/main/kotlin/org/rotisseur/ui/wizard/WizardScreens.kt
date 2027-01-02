// The first-run wizard's screens (docs/UX.md, First launch and pairing: A1, A2, A3, A5 and A6,
// with D1, D2, D2b and D9). They draw what they are given and report the person's choices: the
// app decides the steps and talks to Android.
package org.rotisseur.ui.wizard

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import org.rotisseur.ui.R
import org.rotisseur.ui.components.Banner
import org.rotisseur.ui.components.Card
import org.rotisseur.ui.components.Icon
import org.rotisseur.ui.components.Label
import org.rotisseur.ui.components.PrimaryButton
import org.rotisseur.ui.components.StateTone
import org.rotisseur.ui.components.TextButton
import org.rotisseur.ui.components.TopBar
import org.rotisseur.ui.icons.Bell
import org.rotisseur.ui.icons.Bluetooth
import org.rotisseur.ui.icons.BluetoothOff
import org.rotisseur.ui.icons.BluetoothSearching
import org.rotisseur.ui.icons.Check
import org.rotisseur.ui.icons.CircleCheck
import org.rotisseur.ui.icons.RotateCw
import org.rotisseur.ui.icons.RotisseurIcons
import org.rotisseur.ui.icons.ShieldCheck
import org.rotisseur.ui.icons.TriangleExclamationPoint
import org.rotisseur.ui.theme.RotisseurTheme

/** A probe type A1 names: its driver's probe name, drawn by its driver's key. */
data class SupportedProbe(val name: String, val driverKey: String)

/** How strongly the scan hears a probe, the core's scan signal level. */
enum class ProbeSignal { Good, Fair, Weak }

/** Where the search on A3 stands. */
enum class SearchStatus {
    /** The scan waits its turn: "Preparing the search…". */
    Preparing,

    /** The scan runs. */
    Scanning,

    /** Nothing found within the search's time, or the scan failed: D9. */
    NothingFound,

    /** Android's dialog looks for the picked probe and asks the person (A4). */
    Pairing,
}

/**
 * A probe on A3: its [label], the probe label or the saved one, over its [signal], none when the
 * scan did not measure it. One [alreadySaved] is dimmed and cannot be picked.
 */
data class SearchRow(
    val address: String,
    val label: String,
    val driverKey: String,
    val signal: ProbeSignal?,
    val alreadySaved: Boolean = false,
)

/** Why A2 shows its banner: Nearby devices refused once (D2), or for good (D2b). */
enum class NearbyRefusal { AskAgain, ForGood }

/**
 * A1, the welcome: the title by who opened the wizard, the supported [probes], what pairing takes.
 * From "Pair a probe" the screen has a way back, [onBack]; on first launch there is nowhere to go.
 * "Follow through a gateway" shows under Start when [onGateway] is given.
 */
@Composable
fun WelcomeScreen(
    firstLaunch: Boolean,
    probes: List<SupportedProbe>,
    onStart: () -> Unit,
    modifier: Modifier = Modifier,
    onBack: (() -> Unit)? = null,
    onGateway: (() -> Unit)? = null,
) {
    WizardScaffold(modifier) {
        TopBar(null, onBack = onBack)
        StepBody {
            Title(stringResource(if (firstLaunch) R.string.welcome_title_first_launch else R.string.welcome_title_pair))
            BodyText(stringResource(R.string.welcome_text))
            Label(stringResource(R.string.welcome_supported), Modifier.padding(top = 12.dp))
            probes.forEach { probe ->
                Card {
                    ProbeRow(probeIllustration(probe.driverKey), probe.name, iconSize = 40.dp)
                }
            }
            Label(stringResource(R.string.welcome_steps_title), Modifier.padding(top = 12.dp))
            Card {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    stringArrayResource(R.array.welcome_steps).forEachIndexed { index, step ->
                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            // One em wide, whatever the digit, so that the steps' text lines up.
                            val numberWidth = with(LocalDensity.current) { RotisseurTheme.typography.body.fontSize.toDp() }
                            RowTitle("${index + 1}", Modifier.widthIn(min = numberWidth), RotisseurTheme.colors.accent)
                            BodyText(step, Modifier.weight(1f), color = RotisseurTheme.colors.text)
                        }
                    }
                }
            }
        }
        Column(Modifier.bottomAction(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            PrimaryButton(stringResource(R.string.action_start), onStart, Modifier.fillMaxWidth())
            if (onGateway != null) {
                TextButton(stringResource(R.string.gateway_title), onGateway, Modifier.align(Alignment.CenterHorizontally))
            }
        }
    }
}

/**
 * A2, the permissions: a card per permission still missing, titled by their number, and, once
 * Nearby devices was refused, the banner of D2 or D2b in place of Continue.
 */
@Composable
fun PermissionsScreen(
    nearbyDevices: Boolean,
    notifications: Boolean,
    refusal: NearbyRefusal?,
    onContinue: () -> Unit,
    onAllow: () -> Unit,
    onOpenSettings: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    WizardScaffold(modifier) {
        TopBar(null, onBack = onBack)
        StepBody {
            val cards = listOf(nearbyDevices, notifications).count { it }
            Title(stringResource(if (cards == 1) R.string.permissions_title_one else R.string.permissions_title_two))
            BodyText(stringResource(R.string.permissions_text))
            if (nearbyDevices) {
                PermissionCardView(
                    RotisseurIcons.Bluetooth,
                    stringResource(R.string.permission_nearby_devices),
                    stringResource(R.string.permission_nearby_devices_text),
                )
            }
            if (notifications) {
                PermissionCardView(
                    RotisseurIcons.Bell,
                    stringResource(R.string.permission_notifications),
                    stringResource(R.string.permission_notifications_text),
                )
            }
            if (refusal != null) {
                val forGood = refusal == NearbyRefusal.ForGood
                Banner(
                    title = stringResource(R.string.nearby_refused_title),
                    text = stringResource(if (forGood) R.string.nearby_refused_for_good_text else R.string.nearby_refused_text),
                    tone = StateTone.Warn,
                    icon = RotisseurIcons.TriangleExclamationPoint,
                    action = stringResource(if (forGood) R.string.action_open_settings else R.string.action_allow),
                    onAction = if (forGood) onOpenSettings else onAllow,
                )
            }
        }
        if (refusal == null) {
            PrimaryButton(stringResource(R.string.action_continue), onContinue, Modifier.bottomAction())
        }
    }
}

/**
 * A3, the nearby probes, with Bluetooth off (D1) and nothing found (D9). [progress] is how far the
 * search's time has run, from 0 to 1, while the scan runs with nothing listed; null otherwise.
 * [searchSeconds] is that time, which the caption states. [chosen] is the picked row's address.
 */
@Composable
fun SearchScreen(
    bluetoothOn: Boolean,
    status: SearchStatus,
    progress: Float?,
    rows: List<SearchRow>,
    chosen: String?,
    canContinue: Boolean,
    searchSeconds: Int,
    onChoose: (String) -> Unit,
    onContinue: () -> Unit,
    onTurnOn: () -> Unit,
    onTryAgain: () -> Unit,
    onCancel: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = RotisseurTheme.colors
    val nothingFound = bluetoothOn && status == SearchStatus.NothingFound
    WizardScaffold(modifier) {
        TopBar(null, onBack = onBack)
        // The search's time limit running out, while the scan has nothing to list; no bar otherwise,
        // rather than one that never ends.
        if (bluetoothOn && !nothingFound && progress != null) {
            LinearProgressIndicator(
                progress = { progress },
                modifier = Modifier.fillMaxWidth(),
                color = colors.accent,
                trackColor = colors.tile,
                drawStopIndicator = {},
            )
        }
        StepBody(Modifier.selectableGroup()) {
            Title(stringResource(R.string.nearby_title))
            BodyText(stringResource(R.string.nearby_text))
            when {
                !bluetoothOn -> Banner(
                    title = stringResource(R.string.bluetooth_off_title),
                    text = stringResource(R.string.bluetooth_off_text),
                    tone = StateTone.Warn,
                    icon = RotisseurIcons.BluetoothOff,
                    action = stringResource(R.string.action_turn_on),
                    onAction = onTurnOn,
                )
                nothingFound -> Banner(
                    title = stringResource(R.string.no_probe_title),
                    text = stringResource(R.string.no_probe_text),
                    tone = StateTone.Warn,
                    icon = RotisseurIcons.TriangleExclamationPoint,
                    items = stringArrayResource(R.array.no_probe_checks).toList(),
                    action = stringResource(R.string.action_try_again),
                    actionIcon = RotisseurIcons.RotateCw,
                    onAction = onTryAgain,
                )
                status == SearchStatus.Preparing && rows.isEmpty() -> ProbeRow(
                    RotisseurIcons.BluetoothSearching,
                    stringResource(R.string.nearby_preparing),
                    labelColor = colors.muted,
                )
                rows.isEmpty() -> Caption(pluralStringResource(R.plurals.nearby_caption, searchSeconds, searchSeconds))
            }
            if (bluetoothOn && !nothingFound) {
                rows.forEach { row -> SearchRowCard(row, selected = row.address == chosen, enabled = status != SearchStatus.Pairing, onChoose) }
            }
        }
        if (nothingFound) {
            TextButton(stringResource(R.string.action_cancel), onCancel, Modifier.bottomAction())
        } else {
            PrimaryButton(stringResource(R.string.action_continue), onContinue, Modifier.bottomAction(), enabled = canContinue)
        }
    }
}

@Composable
private fun SearchRowCard(row: SearchRow, selected: Boolean, enabled: Boolean, onChoose: (String) -> Unit) {
    val colors = RotisseurTheme.colors
    Card(
        Modifier
            .clip(RotisseurTheme.shapes.card)
            .selectable(
                selected,
                enabled = enabled && !row.alreadySaved,
                role = Role.RadioButton,
                onClick = { onChoose(row.address) },
            ),
    ) {
        ProbeRow(
            probeIllustration(row.driverKey),
            row.label,
            iconTint = if (row.alreadySaved) colors.faint else colors.text2,
            labelColor = if (row.alreadySaved) colors.muted else colors.text,
            iconSize = 40.dp,
            below = {
                val line = when {
                    row.alreadySaved -> R.string.nearby_already_saved
                    else -> when (row.signal) {
                        ProbeSignal.Good -> R.string.nearby_signal_good
                        ProbeSignal.Fair -> R.string.nearby_signal_fair
                        ProbeSignal.Weak -> R.string.nearby_signal_weak
                        null -> null
                    }
                }
                if (line != null) Caption(stringResource(line))
            },
        ) {
            if (selected) Icon(RotisseurIcons.CircleCheck, null, tint = colors.accent)
        }
    }
}

/**
 * A5, the probe just paired, under its [label] as the saved probes list it. On a low screen, a
 * phone in landscape, the check sits beside the title, so that the text and Done fit.
 */
@Composable
fun PairedScreen(label: String, onDone: () -> Unit, modifier: Modifier = Modifier) {
    WizardScaffold(modifier) {
        StepBody(Modifier.padding(top = 12.dp)) {
            HeroTitle(RotisseurIcons.Check, RotisseurTheme.colors.ok, stringResource(R.string.paired_title))
            Column {
                RowTitle(label)
                BodyText(stringResource(R.string.paired_text))
            }
        }
        PrimaryButton(stringResource(R.string.action_done), onDone, Modifier.bottomAction())
    }
}

/** A6, the battery hint: Allow opens the battery-optimisation settings, Not now ends the wizard. */
@Composable
fun BatteryScreen(onAllow: () -> Unit, onNotNow: () -> Unit, modifier: Modifier = Modifier) {
    WizardScaffold(modifier) {
        StepBody(Modifier.padding(top = 12.dp)) {
            HeroTitle(RotisseurIcons.ShieldCheck, RotisseurTheme.colors.accent, stringResource(R.string.battery_title))
            BodyText(stringResource(R.string.battery_text))
        }
        Column(Modifier.bottomAction(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            PrimaryButton(stringResource(R.string.action_allow), onAllow, Modifier.fillMaxWidth())
            TextButton(stringResource(R.string.action_not_now), onNotNow, Modifier.align(Alignment.CenterHorizontally))
        }
    }
}
