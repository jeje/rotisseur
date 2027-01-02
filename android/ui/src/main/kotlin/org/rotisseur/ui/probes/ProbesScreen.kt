// Your probes (docs/UX.md, Your probes: B1 to B4, and D7): the saved probes with their presence
// or their cook, Forget at the end of each row, "Pair a probe", and the banner that says why the
// list cannot hear its probes (D1, D2, D2b, D10). The screens draw what they are given and report
// the person's choices: the app reads the saved probes, scans and forgets.
package org.rotisseur.ui.probes

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import org.rotisseur.ui.R
import org.rotisseur.ui.components.Banner
import org.rotisseur.ui.components.Card
import org.rotisseur.ui.components.Icon
import org.rotisseur.ui.components.IconButton
import org.rotisseur.ui.components.PrimaryButton
import org.rotisseur.ui.components.Snackbar
import org.rotisseur.ui.components.StateTone
import org.rotisseur.ui.components.Text
import org.rotisseur.ui.components.TextButton
import org.rotisseur.ui.components.TonalButton
import org.rotisseur.ui.components.TopBar
import org.rotisseur.ui.cook.CookScreenStage
import org.rotisseur.ui.cook.chipText
import org.rotisseur.ui.cook.countdownText
import org.rotisseur.ui.cook.durationText
import org.rotisseur.ui.icons.BluetoothOff
import org.rotisseur.ui.icons.LinkOff
import org.rotisseur.ui.icons.RotateCw
import org.rotisseur.ui.icons.RotisseurIcons
import org.rotisseur.ui.icons.Router
import org.rotisseur.ui.icons.Settings
import org.rotisseur.ui.icons.Thermometer
import org.rotisseur.ui.icons.TriangleExclamationPoint
import org.rotisseur.ui.theme.RotisseurDimensions
import org.rotisseur.ui.theme.RotisseurTheme
import org.rotisseur.ui.wizard.BodyText
import org.rotisseur.ui.wizard.Caption
import org.rotisseur.ui.wizard.EmptyState
import org.rotisseur.ui.wizard.ProbeRow
import org.rotisseur.ui.wizard.StepBody
import org.rotisseur.ui.wizard.WizardScaffold
import org.rotisseur.ui.wizard.bottomAction
import org.rotisseur.ui.wizard.probeIllustration

/**
 * When the list last heard a row's probe, as B2 and B3 word it; the app formats the times and
 * dates in the phone's own format.
 */
sealed interface ProbePresence {
    /** Heard within the core's nearby window: "Nearby". */
    data object Nearby : ProbePresence

    /** Heard [minutes] ago, under an hour: "Last seen 2 min ago". */
    data class MinutesAgo(val minutes: Int) : ProbePresence

    /** Heard earlier today, at [time]: "Last seen at 09:00". */
    data class Today(val time: String) : ProbePresence

    /** Heard yesterday, at [time]: "Last seen yesterday 20:14". */
    data class Yesterday(val time: String) : ProbePresence

    /** Heard on an earlier [date]: "Last seen 20 Dec". */
    data class Earlier(val date: String) : ProbePresence

    /** Back in its charger, its monitoring just ended (D7): "In its charger". */
    data object InCharger : ProbePresence

    /**
     * Its monitoring ended after [minutes] with nothing to monitor, until it is monitored again:
     * "Following stopped: no cook for 30 min", or "no signal" when the probe was unheard.
     */
    data class NothingToMonitor(val minutes: Int, val noSignal: Boolean = false) : ProbePresence
}

/** A row's cook while it is monitored (B3): where it stands, and the core in whole degrees. */
data class RowCook(val stage: CookScreenStage, val coreCelsius: Int?)

/** A message over the bottom of the list. */
sealed interface ProbesNotice {
    /** D7: a probe went back in its charger, and its monitoring ended. */
    data object MonitoringEnded : ProbesNotice

    /** A probe's monitoring ended after [minutes] with nothing to monitor, or [noSignal] from it. */
    data class NothingToMonitor(val minutes: Int, val noSignal: Boolean = false) : ProbesNotice
}

/**
 * A row of B2: a saved probe's [label], numbered when two share a driver, drawn by its
 * [driverKey], with its [presence], none for a probe never heard, or, while it is monitored, its
 * [cook] instead (B3). A probe followed through a [gateway] says so by the gateway's name, and its
 * [presence] is when it was last followed, as the phone does not listen for it.
 */
data class ProbeListRow(
    val address: String,
    val label: String,
    val driverKey: String,
    val presence: ProbePresence?,
    val cook: RowCook? = null,
    val gateway: String? = null,
)

/** Why the list cannot hear its probes, which its banner says, with one way out. */
enum class ListNotice {
    /** D2: Nearby devices refused; Allow asks again. */
    NearbyRefused,

    /** D2b: refused for good; Open settings. */
    NearbyRefusedForGood,

    /** D1: Bluetooth off; Turn on. */
    BluetoothOff,

    /** D10: Android refused the scan twice in a row; Try again, as an icon. */
    SearchInterrupted,
}

/**
 * B, the saved probes: a card per row, or B1 once none is saved, and "Pair a probe". Nothing
 * shows in the list while [rows] is null, until the saved probes are read, so that B1 does not
 * flash. A tap on a row opens its cook screen; the gear opens Settings. A [notice] shows as a
 * banner under the title, its action calling [onNoticeAction]; a [message] shows over "Pair a
 * probe". "Follow through a gateway" shows under it when [onGateway] is given.
 */
@Composable
fun ProbesScreen(
    rows: List<ProbeListRow>?,
    onPair: () -> Unit,
    onOpen: (ProbeListRow) -> Unit,
    onForget: (ProbeListRow) -> Unit,
    onSettings: () -> Unit,
    modifier: Modifier = Modifier,
    notice: ListNotice? = null,
    onNoticeAction: () -> Unit = {},
    message: ProbesNotice? = null,
    onGateway: (() -> Unit)? = null,
) {
    WizardScaffold(modifier) {
        TopBar(null) {
            IconButton(RotisseurIcons.Settings, stringResource(R.string.settings_title), onSettings)
        }
        StepBody {
            ScreenTitle(stringResource(R.string.probes_title))
            if (notice != null) ListBanner(notice, onNoticeAction)
            when {
                rows == null -> Unit
                rows.isEmpty() -> NoProbes()
                else -> rows.forEach { row ->
                    key(row.address) {
                        Card(Modifier.clip(RotisseurTheme.shapes.card).clickable { onOpen(row) }) {
                            SavedProbeRow(row, onForget = { onForget(row) })
                        }
                    }
                }
            }
        }
        if (message != null) {
            Snackbar(
                when (message) {
                    ProbesNotice.MonitoringEnded -> stringResource(R.string.docked_message)
                    is ProbesNotice.NothingToMonitor -> stringResource(
                        if (message.noSignal) R.string.no_signal_message else R.string.nothing_to_monitor_message,
                        stringResource(R.string.duration_minutes, message.minutes),
                    )
                },
                Modifier.padding(start = RotisseurDimensions.margin, end = RotisseurDimensions.margin, top = 8.dp),
            )
        }
        Column(Modifier.bottomAction(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            PrimaryButton(stringResource(R.string.action_pair_probe), onPair, Modifier.fillMaxWidth())
            if (onGateway != null) {
                TonalButton(stringResource(R.string.gateway_title), onGateway, Modifier.fillMaxWidth())
            }
        }
    }
}

/** The banner of [notice], in the words of docs/UX.md D1, D2, D2b and D10. */
@Composable
private fun ListBanner(notice: ListNotice, onAction: () -> Unit) {
    when (notice) {
        ListNotice.NearbyRefused, ListNotice.NearbyRefusedForGood -> {
            val forGood = notice == ListNotice.NearbyRefusedForGood
            Banner(
                title = stringResource(R.string.nearby_refused_title),
                text = stringResource(if (forGood) R.string.nearby_refused_for_good_text else R.string.nearby_refused_text),
                tone = StateTone.Warn,
                icon = RotisseurIcons.TriangleExclamationPoint,
                action = stringResource(if (forGood) R.string.action_open_settings else R.string.action_allow),
                onAction = onAction,
            )
        }
        ListNotice.BluetoothOff -> Banner(
            title = stringResource(R.string.bluetooth_off_title),
            text = stringResource(R.string.bluetooth_off_text),
            tone = StateTone.Warn,
            icon = RotisseurIcons.BluetoothOff,
            action = stringResource(R.string.action_turn_on),
            onAction = onAction,
        )
        ListNotice.SearchInterrupted -> Banner(
            title = stringResource(R.string.search_interrupted_title),
            text = stringResource(R.string.search_interrupted_text),
            tone = StateTone.Warn,
            icon = RotisseurIcons.TriangleExclamationPoint,
            action = stringResource(R.string.action_try_again),
            actionIcon = RotisseurIcons.RotateCw,
            onAction = onAction,
        )
    }
}

/**
 * A saved probe's row: its drawing, its label over its cook or its presence, and Forget at the
 * end. The gateway it is followed through, if any, shows right under its label.
 */
@Composable
private fun SavedProbeRow(row: ProbeListRow, onForget: () -> Unit) {
    val below: (@Composable () -> Unit)? = if (row.gateway == null && row.cook == null && row.presence == null) {
        null
    } else {
        {
            if (row.gateway != null) ThroughGateway(row.gateway)
            when {
                row.cook != null -> RowCookLines(row.cook)
                row.presence != null -> Caption(
                    if (row.gateway != null) followedText(row.presence) else presenceText(row.presence),
                )
            }
        }
    }
    ProbeRow(probeIllustration(row.driverKey), row.label, iconSize = 40.dp, below = below) {
        IconButton(
            RotisseurIcons.LinkOff,
            stringResource(R.string.cd_forget, row.label),
            onClick = onForget,
            tint = RotisseurTheme.colors.text2,
        )
    }
}

/** A row's presence line, in the words of docs/UX.md B2 and B3. */
@Composable
private fun presenceText(presence: ProbePresence): String = when (presence) {
    ProbePresence.Nearby -> stringResource(R.string.presence_nearby)
    is ProbePresence.MinutesAgo -> stringResource(
        R.string.presence_minutes_ago,
        stringResource(R.string.duration_minutes, presence.minutes),
    )
    is ProbePresence.Today -> stringResource(R.string.presence_today, presence.time)
    is ProbePresence.Yesterday -> stringResource(R.string.presence_yesterday, presence.time)
    is ProbePresence.Earlier -> stringResource(R.string.presence_earlier, presence.date)
    ProbePresence.InCharger -> stringResource(R.string.presence_in_charger)
    is ProbePresence.NothingToMonitor -> stringResource(
        if (presence.noSignal) R.string.presence_no_signal else R.string.presence_nothing_to_monitor,
        stringResource(R.string.duration_minutes, presence.minutes),
    )
}

/** When a probe was last followed through its gateway; how its monitoring ended reads as for any probe. */
@Composable
private fun followedText(presence: ProbePresence): String = when (presence) {
    is ProbePresence.MinutesAgo -> stringResource(
        R.string.followed_minutes_ago,
        stringResource(R.string.duration_minutes, presence.minutes),
    )
    is ProbePresence.Today -> stringResource(R.string.followed_today, presence.time)
    is ProbePresence.Yesterday -> stringResource(R.string.followed_yesterday, presence.time)
    is ProbePresence.Earlier -> stringResource(R.string.followed_earlier, presence.date)
    ProbePresence.Nearby, ProbePresence.InCharger, is ProbePresence.NothingToMonitor -> presenceText(presence)
}

/** "Through Rotisseur gateway", after a router. */
@Composable
private fun ThroughGateway(gateway: String) {
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(RotisseurIcons.Router, null, tint = RotisseurTheme.colors.muted, size = 14.dp)
        Caption(stringResource(R.string.row_gateway, gateway))
    }
}

/** B3: "Cooking · 52 °C", then the time left when the core gives one. */
@Composable
private fun RowCookLines(cook: RowCook) {
    val chip = chipText(cook.stage)
    Caption(
        cook.coreCelsius?.let {
            stringResource(R.string.row_cook, chip, stringResource(R.string.temperature_celsius, it))
        } ?: chip,
    )
    val left = when (val stage = cook.stage) {
        is CookScreenStage.Countdown -> countdownText(stage.remainingSeconds)
        is CookScreenStage.About -> stringResource(R.string.about_value, durationText(stage.minutes))
        else -> null
    }
    if (left != null) Caption(stringResource(R.string.row_left, left))
}

/** No saved probe (B1): the probe's icon, then what to do, centred under the screen's title. */
@Composable
private fun NoProbes() {
    EmptyState(RotisseurIcons.Thermometer, stringResource(R.string.probes_empty_title), stringResource(R.string.probes_empty_text))
}

/** A screen's title, at the top of its content, in the display style (B, Settings). */
@Composable
internal fun ScreenTitle(text: String, modifier: Modifier = Modifier) {
    Text(text, RotisseurTheme.typography.display, RotisseurTheme.colors.text, modifier.semantics { heading() })
}

/**
 * B4, Forget, as a bottom sheet: its handle, "Forget [label]?", what forgetting does, then Forget
 * and Cancel. It draws its own surface, sheet-shaped, so that the app hands it to a modal bottom
 * sheet with no container of its own, and the screenshot tests draw it as it shows. For a probe
 * followed [throughGateway], it speaks of the gateway rather than of an Android pairing.
 */
@Composable
fun ForgetSheet(
    label: String,
    onForget: () -> Unit,
    onCancel: () -> Unit,
    modifier: Modifier = Modifier,
    throughGateway: Boolean = false,
) {
    Column(
        modifier
            .fillMaxWidth()
            .clip(RotisseurTheme.shapes.sheet)
            .background(RotisseurTheme.colors.surface)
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
                .background(RotisseurTheme.colors.faint),
        )
        Text(
            stringResource(R.string.forget_title, label),
            RotisseurTheme.typography.sheetTitle,
            RotisseurTheme.colors.text,
            Modifier.padding(top = 8.dp).semantics { heading() },
        )
        BodyText(
            stringResource(if (throughGateway) R.string.forget_gateway_text else R.string.forget_text),
            Modifier.padding(top = 8.dp, bottom = 20.dp),
        )
        PrimaryButton(stringResource(R.string.action_forget), onForget, Modifier.fillMaxWidth())
        TextButton(stringResource(R.string.action_cancel), onCancel, Modifier.fillMaxWidth().padding(top = 4.dp))
    }
}
