// The cook screen (docs/UX.md, Following a cook: C1 to C7, and the link's states D1, D3, D5, D6, D8
// and D16), for a probe followed by the phone itself or through a gateway.
// It draws what it is given and reports the person's choices: the app monitors the probe, and
// formats the times of day in the phone's own format.
package org.rotisseur.ui.cook

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.unit.dp
import org.rotisseur.ui.R
import org.rotisseur.ui.components.Banner
import org.rotisseur.ui.components.Card
import org.rotisseur.ui.components.CookProgressBar
import org.rotisseur.ui.components.Icon
import org.rotisseur.ui.components.Label
import org.rotisseur.ui.components.PrimaryButton
import org.rotisseur.ui.components.SideBySide
import org.rotisseur.ui.components.Snackbar
import org.rotisseur.ui.components.StateChip
import org.rotisseur.ui.components.StateTone
import org.rotisseur.ui.components.TemperatureReadout
import org.rotisseur.ui.components.Text
import org.rotisseur.ui.components.TextButton
import org.rotisseur.ui.components.TopBar
import org.rotisseur.ui.components.ValueTile
import org.rotisseur.ui.components.ValueTone
import org.rotisseur.ui.components.WideTile
import org.rotisseur.ui.components.color
import org.rotisseur.ui.icons.Bell
import org.rotisseur.ui.icons.BluetoothOff
import org.rotisseur.ui.icons.BluetoothSearching
import org.rotisseur.ui.icons.Charger
import org.rotisseur.ui.icons.LinkOff
import org.rotisseur.ui.icons.Lock
import org.rotisseur.ui.icons.Probe
import org.rotisseur.ui.icons.RotateCw
import org.rotisseur.ui.icons.RotisseurIcons
import org.rotisseur.ui.icons.Router
import org.rotisseur.ui.icons.SignalHigh
import org.rotisseur.ui.icons.SignalLow
import org.rotisseur.ui.icons.SignalMedium
import org.rotisseur.ui.icons.SignalZero
import org.rotisseur.ui.icons.TriangleExclamationPoint
import org.rotisseur.ui.icons.Wifi
import org.rotisseur.ui.icons.WifiOff
import org.rotisseur.ui.theme.RotisseurDimensions
import org.rotisseur.ui.theme.RotisseurTheme
import org.rotisseur.ui.wizard.WizardScaffold

/**
 * The Thermomix Sensor's driver key, whose probe type has its own hints: on C1, and under the
 * ambient, which the probe never reports below the core (`docs/PROTOCOL.md` § 4.1).
 */
private const val THERMOMIX_SENSOR = "thermomix-sensor"

/** Where the cook stands (C1 to C7), as the cook screen words it. */
sealed interface CookScreenStage {
    /** C1: no cook under way. */
    data object NoCook : CookScreenStage

    /** C2: a target is set, the cook has not started. */
    data object NotStarted : CookScreenStage

    /** C3: cooking for [elapsedMinutes], no estimate yet. */
    data class Estimating(val elapsedMinutes: Int?) : CookScreenStage

    /** C4: about [minutes], while estimates settle. */
    data class About(val minutes: Int) : CookScreenStage

    /** C5: [remainingSeconds] to go, ready around [readyAround], a time in the phone's format. */
    data class Countdown(val remainingSeconds: Long, val readyAround: String) : CookScreenStage

    /** C6: the target is reached, in [minutesToTarget] when known; [acknowledged] after "Got it". */
    data class TargetReached(val minutesToTarget: Int?, val acknowledged: Boolean) : CookScreenStage

    /** C7: the cook ended, with its summary; a value the core does not know is left out. */
    data class Ended(val minutesToTarget: Int?, val peakCoreCelsius: Int?) : CookScreenStage
}

/** Whether the probe is heard (D1, D5, D6, D8). */
sealed interface CookScreenLink {
    /** Heard: the values are live. */
    data object Heard : CookScreenLink

    /** D5: waiting for the probe, last heard [secondsAgo], null before any reading. */
    data class Waiting(val secondsAgo: Long?) : CookScreenLink

    /** D6: probe lost, last heard at [lastReadingAt], a time in the phone's format. */
    data class Lost(val lastReadingAt: String?) : CookScreenLink

    /** D8: the charger refused the phone, both its places taken. */
    data object Busy : CookScreenLink

    /** D1: Bluetooth is off, so the probe cannot be heard; it stands in for D5, D6 and D8. */
    data object BluetoothOff : CookScreenLink
}

/** Whether the phone reaches the gateway it follows a probe through: the state of its stream. */
enum class GatewayLink {
    /** The stream is open: the gateway says what it hears. */
    Reached,

    /** The stream is closed, and the app keeps trying to open it. */
    Unreachable,

    /** D16: the gateway refused the password, and the app waits for the person to type it again. */
    PasswordRefused,
}

/** The signal levels of the cook screen, from the core's thresholds, weakest first. */
enum class SignalLevel { Weak, Fair, Good }

/**
 * What the cook screen shows: the probe's [probeName], drawn by its [driverKey], where the cook
 * stands, the link, and the values in whole degrees, the last known while the probe is unheard.
 * [linkSignal], how well the phone hears the charger, or the gateway when the probe is followed
 * through one, and [probeSignal], how well the charger hears the probe, are null while the probe is
 * not heard or the level is not known. [gateway] is null for a probe the phone follows itself.
 * [startCelsius] is the core at the start of cooking, where the progress starts. [incompleteData] is
 * the core's frame problem, null while the probe's frames arrive whole.
 */
data class CookScreenState(
    val probeName: String,
    val driverKey: String,
    val stage: CookScreenStage,
    val link: CookScreenLink,
    val coreCelsius: Int?,
    val targetCelsius: Int?,
    val startCelsius: Int?,
    val ambientCelsius: Int?,
    val elapsedMinutes: Int?,
    val linkSignal: SignalLevel?,
    val probeSignal: SignalLevel?,
    val incompleteData: IncompleteData? = null,
    val gateway: GatewayLink? = null,
)

/**
 * C, the cook screen: the link's banner when the probe is not heard, the chip, the core and the
 * target, the progress, the remaining time or what replaces it, the ambient and elapsed tiles,
 * which scroll, and "Stop following", pinned at the bottom. The top bar shows the signal of each
 * link: two, or three through a gateway. [onAboutGateway] is null while no page explains the gateway, and D8 then offers only
 * "Try again".
 * [onTurnOnBluetooth] is D1's "Turn on", [onTypePassword] is D16's "Type the password". D3 sits on top while [notificationsOff]: "Turn on" calls
 * [onTurnOnNotifications]. The incomplete data chip, under the state chip, calls [onIncompleteData].
 * While [codeCopied], "Code copied" shows over "Stop following", where the system confirms no copy.
 */
@Composable
fun CookScreen(
    state: CookScreenState,
    onBack: () -> Unit,
    onGotIt: () -> Unit,
    onDone: () -> Unit,
    onStop: () -> Unit,
    onRetry: () -> Unit,
    onTurnOnBluetooth: () -> Unit,
    modifier: Modifier = Modifier,
    onAboutGateway: (() -> Unit)? = null,
    notificationsOff: Boolean = false,
    onTurnOnNotifications: () -> Unit = {},
    onIncompleteData: () -> Unit = {},
    codeCopied: Boolean = false,
    onTypePassword: () -> Unit = {},
) {
    val heard = state.link == CookScreenLink.Heard
    WizardScaffold(modifier) {
        TopBar(state.probeName, onBack = onBack) {
            SignalLinks(state, heard, Modifier.padding(horizontal = 12.dp))
        }
        Column(
            Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(start = RotisseurDimensions.margin, top = 8.dp, end = RotisseurDimensions.margin, bottom = 8.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            if (notificationsOff) {
                Banner(
                    stringResource(R.string.notifications_off_title),
                    stringResource(R.string.notifications_off_text),
                    StateTone.Warn,
                    RotisseurIcons.Bell,
                    action = stringResource(R.string.action_turn_on),
                    onAction = onTurnOnNotifications,
                )
            }
            if (state.gateway == null || state.gateway == GatewayLink.Reached) {
                LinkBanner(state.link, state.gateway != null, onRetry, onAboutGateway, onTurnOnBluetooth)
            } else {
                GatewayBanner(state.link, state.gateway, onTypePassword)
            }
            val tone = when {
                !heard -> ValueTone.Dimmed
                state.stage is CookScreenStage.TargetReached -> ValueTone.Reached
                else -> ValueTone.Normal
            }
            Column {
                StateChip(chipText(state.stage), tone = chipTone(state.stage, heard))
                state.incompleteData?.let { IncompleteDataChip(it, onIncompleteData) }
            }
            Readout(state, tone)
            Progress(state, tone)
            Remaining(state, onGotIt, onDone)
            state.ambientCelsius?.let { ambient ->
                WideTile(
                    stringResource(R.string.label_ambient_probe),
                    stringResource(R.string.temperature_celsius, ambient),
                    tone = if (heard) ValueTone.Normal else ValueTone.Dimmed,
                    supporting = if (state.driverKey == THERMOMIX_SENSOR) {
                        stringResource(R.string.ambient_hint_thermomix_sensor)
                    } else {
                        null
                    },
                )
            }
            state.elapsedMinutes?.let {
                WideTile(
                    stringResource(R.string.label_elapsed),
                    durationText(it),
                    tone = if (heard) ValueTone.Normal else ValueTone.Dimmed,
                )
            }
        }
        if (codeCopied) {
            Snackbar(
                stringResource(R.string.code_copied),
                Modifier.padding(start = RotisseurDimensions.margin, end = RotisseurDimensions.margin, top = 8.dp),
            )
        }
        // Pinned under the values, out of their scroll, so that it is in view on every screen.
        TextButton(
            stringResource(R.string.action_stop_following),
            onClick = onStop,
            Modifier.align(Alignment.CenterHorizontally).padding(bottom = 8.dp),
        )
    }
}

/**
 * D1, D5, D6 or D8, over the values, while the probe is not heard: by the phone, or by the gateway
 * that it reaches, [throughGateway].
 */
@Composable
private fun LinkBanner(
    link: CookScreenLink,
    throughGateway: Boolean,
    onRetry: () -> Unit,
    onAboutGateway: (() -> Unit)?,
    onTurnOnBluetooth: () -> Unit,
) {
    when (link) {
        CookScreenLink.Heard -> Unit
        // As on the list and in the wizard: the same words, icon and way out.
        CookScreenLink.BluetoothOff -> Banner(
            stringResource(R.string.bluetooth_off_title),
            stringResource(R.string.bluetooth_off_text),
            StateTone.Warn,
            RotisseurIcons.BluetoothOff,
            action = stringResource(R.string.action_turn_on),
            onAction = onTurnOnBluetooth,
        )
        is CookScreenLink.Waiting -> Banner(
            stringResource(R.string.reconnecting_title),
            link.secondsAgo?.let { stringResource(R.string.reconnecting_text, ageText(it)) }.orEmpty(),
            StateTone.Warn,
            RotisseurIcons.BluetoothSearching,
            tabularFigures = true,
        )
        is CookScreenLink.Lost -> {
            val text = stringResource(if (throughGateway) R.string.probe_lost_gateway_text else R.string.probe_lost_text)
            Banner(
                stringResource(R.string.probe_lost_title),
                lostText(text, link),
                StateTone.Alert,
                RotisseurIcons.TriangleExclamationPoint,
                tabularFigures = true,
            )
        }
        CookScreenLink.Busy -> Column {
            Banner(
                stringResource(R.string.charger_busy_title),
                stringResource(R.string.charger_busy_text),
                StateTone.Warn,
                RotisseurIcons.LinkOff,
                action = stringResource(R.string.action_try_again),
                actionIcon = RotisseurIcons.RotateCw,
                onAction = onRetry,
            )
            if (onAboutGateway != null) {
                TextButton(
                    stringResource(R.string.action_about_gateway),
                    onClick = onAboutGateway,
                    Modifier.align(Alignment.End),
                )
            }
        }
    }
}

/**
 * D5, D6 or D16 while the phone does not reach the gateway: the link that broke is that one, whatever
 * the gateway last said of the probe.
 */
@Composable
private fun GatewayBanner(link: CookScreenLink, gateway: GatewayLink, onTypePassword: () -> Unit) {
    when {
        gateway == GatewayLink.PasswordRefused -> Banner(
            stringResource(R.string.password_refused_title),
            stringResource(R.string.password_refused_text),
            StateTone.Alert,
            RotisseurIcons.Lock,
            action = stringResource(R.string.action_type_password),
            onAction = onTypePassword,
        )
        link is CookScreenLink.Lost -> Banner(
            stringResource(R.string.gateway_unreachable_title),
            lostText(stringResource(R.string.gateway_unreachable_text), link),
            StateTone.Alert,
            RotisseurIcons.WifiOff,
            tabularFigures = true,
        )
        else -> Banner(
            stringResource(R.string.gateway_waiting_title),
            (link as? CookScreenLink.Waiting)?.secondsAgo
                ?.let { stringResource(R.string.reconnecting_text, ageText(it)) }.orEmpty(),
            StateTone.Warn,
            RotisseurIcons.WifiOff,
            tabularFigures = true,
        )
    }
}

/** [text], then the time of the last reading when there was one. */
@Composable
private fun lostText(text: String, link: CookScreenLink.Lost): String =
    link.lastReadingAt?.let { text + " " + stringResource(R.string.probe_lost_last_reading, it) } ?: text

/** The core, and the target on the right when one is set. */
@Composable
private fun Readout(state: CookScreenState, tone: ValueTone) {
    val target = state.targetCelsius?.let { stringResource(R.string.temperature_celsius, it) }
    TemperatureReadout(
        state.coreCelsius?.toString() ?: NO_VALUE,
        stringResource(R.string.unit_celsius),
        targetLabel = target?.let { stringResource(R.string.label_target) },
        target = target,
        tone = tone,
    )
}

/** The bar from the core at the start of cooking to the target, from C3 to C6. */
@Composable
private fun Progress(state: CookScreenState, tone: ValueTone) {
    val cooking = when (state.stage) {
        is CookScreenStage.Estimating, is CookScreenStage.About,
        is CookScreenStage.Countdown, is CookScreenStage.TargetReached,
        -> true
        else -> false
    }
    val start = state.startCelsius ?: return
    val target = state.targetCelsius ?: return
    val core = state.coreCelsius ?: return
    if (!cooking || target <= start) return
    val reached = state.stage is CookScreenStage.TargetReached
    CookProgressBar(
        progress = if (reached) 1f else (core - start).toFloat() / (target - start),
        startLabel = stringResource(R.string.temperature_celsius, start),
        endLabel = stringResource(R.string.progress_target, stringResource(R.string.temperature_celsius, target)),
        tone = tone,
    )
}

/** The remaining-time card, or what stands in for it from C1 to C7. */
@Composable
private fun Remaining(state: CookScreenState, onGotIt: () -> Unit, onDone: () -> Unit) {
    val colors = RotisseurTheme.colors
    val typography = RotisseurTheme.typography
    when (val stage = state.stage) {
        CookScreenStage.NoCook -> Card {
            Text(stringResource(R.string.no_cook_title), typography.sheetTitle, colors.text)
            if (state.driverKey == THERMOMIX_SENSOR) {
                Text(
                    stringResource(R.string.no_cook_hint_thermomix_sensor),
                    typography.body,
                    colors.text2,
                    Modifier.padding(top = 4.dp),
                )
            }
        }
        CookScreenStage.NotStarted -> RemainingCard(
            stringResource(R.string.not_started_title),
            stringResource(R.string.not_started_text),
            words = true,
        )
        is CookScreenStage.Estimating -> RemainingCard(
            stringResource(R.string.estimating_title),
            stage.elapsedMinutes?.let { stringResource(R.string.estimating_text, durationText(it)) },
            words = true,
        )
        is CookScreenStage.About -> RemainingCard(
            stringResource(R.string.about_value, durationText(stage.minutes)),
            stringResource(R.string.about_text),
            words = true,
        )
        is CookScreenStage.Countdown -> RemainingCard(
            countdownText(stage.remainingSeconds),
            stringResource(R.string.remaining_ready_around, stage.readyAround),
            words = false,
        )
        is CookScreenStage.TargetReached -> Card(tone = StateTone.Ok) {
            Text(stringResource(R.string.reached_title), typography.sheetTitle, colors.ok)
            stage.minutesToTarget?.let { minutes ->
                Text(
                    stringResource(R.string.reached_text, durationText(minutes)),
                    typography.body,
                    colors.text2,
                    Modifier.padding(top = 4.dp),
                )
            }
            if (!stage.acknowledged) {
                PrimaryButton(
                    stringResource(R.string.action_got_it),
                    onClick = onGotIt,
                    Modifier.fillMaxWidth().padding(top = 16.dp),
                )
            }
        }
        is CookScreenStage.Ended -> Ended(stage, onDone)
    }
}

/** A remaining-time card: its label, [value] in the countdown style, and [text] under it. */
@Composable
private fun RemainingCard(value: String, text: String?, words: Boolean) {
    val colors = RotisseurTheme.colors
    val typography = RotisseurTheme.typography
    Card {
        Label(stringResource(R.string.label_remaining))
        Text(
            value,
            if (words) typography.countdownWord else typography.countdown,
            colors.text,
            Modifier.padding(top = 6.dp),
        )
        if (text != null) Text(text, typography.body, colors.text2)
    }
}

/** C7: the summary tiles, where to put the probe, and "Done". */
@Composable
private fun Ended(stage: CookScreenStage.Ended, onDone: () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Text(
            stringResource(R.string.cook_ended_text),
            RotisseurTheme.typography.body,
            RotisseurTheme.colors.text2,
        )
        if (stage.minutesToTarget != null || stage.peakCoreCelsius != null) {
            SideBySide {
                stage.minutesToTarget?.let {
                    ValueTile(stringResource(R.string.label_time_to_target), durationText(it))
                }
                stage.peakCoreCelsius?.let {
                    ValueTile(stringResource(R.string.label_peak_core), stringResource(R.string.temperature_celsius, it))
                }
            }
        }
        PrimaryButton(stringResource(R.string.action_done), onClick = onDone, Modifier.fillMaxWidth())
    }
}

/**
 * The signal of each link, in the top bar: the charger's icon with how well the phone hears it,
 * then the probe's with how well the charger hears it. Through a gateway, that gateway's icon comes
 * first with whether the phone reaches it, and the charger's says how well the gateway hears it.
 * TalkBack reads every link in one sentence.
 */
@Composable
private fun SignalLinks(state: CookScreenState, heard: Boolean, modifier: Modifier = Modifier) {
    val colors = RotisseurTheme.colors
    val tone = if (heard) ValueTone.Normal else ValueTone.Dimmed
    val description = stringResource(
        when (state.gateway) {
            null -> R.string.cd_signal_links
            GatewayLink.Reached -> R.string.cd_signal_links_gateway
            GatewayLink.Unreachable, GatewayLink.PasswordRefused -> R.string.cd_signal_links_gateway_unreachable
        },
        signalText(state.linkSignal),
        signalText(state.probeSignal),
    )

    @Composable
    fun Link(device: ImageVector, signal: ImageVector) {
        Row(horizontalArrangement = Arrangement.spacedBy(2.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(device, null, tint = tone.color(colors.text2), size = 20.dp)
            Icon(signal, null, tint = tone.color(colors.text), size = 20.dp)
        }
    }
    Row(
        modifier.clearAndSetSemantics { contentDescription = description },
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        state.gateway?.let {
            Link(RotisseurIcons.Router, if (it == GatewayLink.Reached) RotisseurIcons.Wifi else RotisseurIcons.WifiOff)
        }
        Link(RotisseurIcons.Charger, signalIcon(state.linkSignal))
        Link(RotisseurIcons.Probe, signalIcon(state.probeSignal))
    }
}

/** A value the probe has not given yet. */
private const val NO_VALUE = "–"

/** The state chip's words for [stage], on the cook screen and in a row of Your probes (B3). */
@Composable
internal fun chipText(stage: CookScreenStage): String = stringResource(
    when (stage) {
        CookScreenStage.NoCook -> R.string.chip_no_cook
        CookScreenStage.NotStarted -> R.string.chip_target_set
        is CookScreenStage.Estimating, is CookScreenStage.About, is CookScreenStage.Countdown -> R.string.chip_cooking
        is CookScreenStage.TargetReached -> R.string.chip_target_reached
        // The cook ended, its cool-down followed (C7).
        is CookScreenStage.Ended -> R.string.chip_cooling
    },
)

private fun chipTone(stage: CookScreenStage, heard: Boolean): ValueTone = when {
    !heard -> ValueTone.Dimmed
    stage is CookScreenStage.TargetReached -> ValueTone.Reached
    stage is CookScreenStage.Estimating || stage is CookScreenStage.About || stage is CookScreenStage.Countdown ||
        stage is CookScreenStage.Ended -> ValueTone.Normal
    else -> ValueTone.Dimmed
}

@Composable
private fun signalText(level: SignalLevel?): String = stringResource(
    when (level) {
        SignalLevel.Good -> R.string.signal_good
        SignalLevel.Fair -> R.string.signal_fair
        SignalLevel.Weak -> R.string.signal_weak
        null -> R.string.signal_none
    },
)

private fun signalIcon(level: SignalLevel?) = when (level) {
    SignalLevel.Good -> RotisseurIcons.SignalHigh
    SignalLevel.Fair -> RotisseurIcons.SignalMedium
    SignalLevel.Weak -> RotisseurIcons.SignalLow
    null -> RotisseurIcons.SignalZero
}

/** A duration in whole minutes, in the voice of docs/UX.md: "18 min", "1 h 05 min". */
@Composable
internal fun durationText(minutes: Int): String =
    if (minutes < 60) {
        stringResource(R.string.duration_minutes, minutes)
    } else {
        stringResource(R.string.duration_hours_minutes, minutes / 60, minutes % 60)
    }

/** The age of the last reading: seconds under a minute, then as a duration. */
@Composable
private fun ageText(seconds: Long): String =
    if (seconds < 60) stringResource(R.string.duration_seconds, seconds) else durationText((seconds / 60).toInt())

/** A countdown, "12:34", or "1:02:03" from an hour on. */
internal fun countdownText(seconds: Long): String {
    val s = seconds.coerceAtLeast(0)
    val hours = s / 3600
    val minutes = s % 3600 / 60
    val rest = s % 60
    return if (hours > 0) "%d:%02d:%02d".format(hours, minutes, rest) else "%02d:%02d".format(minutes, rest)
}
