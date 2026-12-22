// Your probes (docs/UX.md, Your probes: B1, B2 and B4): the saved probes with their presence,
// Forget at the end of each row, "Pair a probe", and the banner that says why the list cannot
// hear its probes (D1, D2, D2b, D10). The screens draw what they are given and report the
// person's choices: the app reads the saved probes, scans and forgets.
package org.rotisseur.ui.probes

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import org.rotisseur.ui.R
import org.rotisseur.ui.components.Banner
import org.rotisseur.ui.components.Card
import org.rotisseur.ui.components.IconButton
import org.rotisseur.ui.components.PrimaryButton
import org.rotisseur.ui.components.StateTone
import org.rotisseur.ui.components.Text
import org.rotisseur.ui.components.TextButton
import org.rotisseur.ui.components.TopBar
import org.rotisseur.ui.icons.BluetoothOff
import org.rotisseur.ui.icons.LinkOff
import org.rotisseur.ui.icons.RotateCw
import org.rotisseur.ui.icons.RotisseurIcons
import org.rotisseur.ui.icons.Settings
import org.rotisseur.ui.icons.Thermometer
import org.rotisseur.ui.icons.TriangleExclamationPoint
import org.rotisseur.ui.theme.RotisseurDimensions
import org.rotisseur.ui.theme.RotisseurTheme
import org.rotisseur.ui.wizard.BodyText
import org.rotisseur.ui.wizard.Caption
import org.rotisseur.ui.wizard.HeroIcon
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
}

/**
 * A row of B2: a saved probe's [label], numbered when two share a driver, drawn by its
 * [driverKey], with its [presence], none for a probe never heard.
 */
data class ProbeListRow(
    val address: String,
    val label: String,
    val driverKey: String,
    val presence: ProbePresence?,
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
 * flash. A [notice] shows as a banner under the title, its action calling [onNoticeAction]. The
 * gear opens Settings.
 */
@Composable
fun ProbesScreen(
    rows: List<ProbeListRow>?,
    onPair: () -> Unit,
    onForget: (ProbeListRow) -> Unit,
    onSettings: () -> Unit,
    modifier: Modifier = Modifier,
    notice: ListNotice? = null,
    onNoticeAction: () -> Unit = {},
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
                        Card { SavedProbeRow(row, onForget = { onForget(row) }) }
                    }
                }
            }
        }
        PrimaryButton(stringResource(R.string.action_pair_probe), onPair, Modifier.bottomAction())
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

/** A saved probe's row: its drawing, its label over its presence, and Forget at the end. */
@Composable
private fun SavedProbeRow(row: ProbeListRow, onForget: () -> Unit) {
    ProbeRow(
        probeIllustration(row.driverKey),
        row.label,
        iconSize = 40.dp,
        below = row.presence?.let { presence -> { Caption(presenceText(presence)) } },
    ) {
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
}

/** No saved probe (B1): the probe's icon, then what to do, centred under the screen's title. */
@Composable
private fun NoProbes() {
    Column(Modifier.fillMaxWidth().padding(top = 108.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        HeroIcon(RotisseurIcons.Thermometer, RotisseurTheme.colors.accent)
        Text(
            stringResource(R.string.probes_empty_title),
            RotisseurTheme.typography.sheetTitle.copy(textAlign = TextAlign.Center),
            RotisseurTheme.colors.text,
            Modifier.padding(top = 22.dp).semantics { heading() },
        )
        Text(
            stringResource(R.string.probes_empty_text),
            RotisseurTheme.typography.body.copy(textAlign = TextAlign.Center),
            RotisseurTheme.colors.text2,
            Modifier.padding(top = 8.dp),
        )
    }
}

/** A screen's title, at the top of its content, in the display style (B, Settings). */
@Composable
internal fun ScreenTitle(text: String, modifier: Modifier = Modifier) {
    Text(text, RotisseurTheme.typography.display, RotisseurTheme.colors.text, modifier.semantics { heading() })
}

/**
 * B4, Forget, as a bottom sheet: its handle, "Forget [label]?", what forgetting does, then Forget
 * and Cancel. It draws its own surface, sheet-shaped, so that the app hands it to a modal bottom
 * sheet with no container of its own, and the screenshot tests draw it as it shows.
 */
@Composable
fun ForgetSheet(label: String, onForget: () -> Unit, onCancel: () -> Unit, modifier: Modifier = Modifier) {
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
        BodyText(stringResource(R.string.forget_text), Modifier.padding(top = 8.dp, bottom = 20.dp))
        PrimaryButton(stringResource(R.string.action_forget), onForget, Modifier.fillMaxWidth())
        TextButton(stringResource(R.string.action_cancel), onCancel, Modifier.fillMaxWidth().padding(top = 4.dp))
    }
}
