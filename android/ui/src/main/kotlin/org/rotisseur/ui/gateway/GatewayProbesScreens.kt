// The screens that open a gateway found (docs/UX.md, Following through a gateway: G3 and G4, with
// D16 and D17): its password, then its probes. They draw what they are given and report the
// person's choices: the app connects, and keeps the password.
package org.rotisseur.ui.gateway

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import org.rotisseur.ui.R
import org.rotisseur.ui.components.Banner
import org.rotisseur.ui.components.Card
import org.rotisseur.ui.components.Icon
import org.rotisseur.ui.components.Label
import org.rotisseur.ui.components.StateTone
import org.rotisseur.ui.components.Text
import org.rotisseur.ui.components.TextField
import org.rotisseur.ui.components.TextFieldKind
import org.rotisseur.ui.components.TonalButton
import org.rotisseur.ui.components.TopBar
import org.rotisseur.ui.icons.ChevronRight
import org.rotisseur.ui.icons.CircleCheck
import org.rotisseur.ui.icons.Lock
import org.rotisseur.ui.icons.RotisseurIcons
import org.rotisseur.ui.icons.Router
import org.rotisseur.ui.icons.TriangleExclamationPoint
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
 * G3, the user name and password of the gateway named [gateway]. [refused] says under the password
 * that the gateway refused it, or that it changed since: D16.
 */
@Composable
fun GatewayPasswordScreen(
    gateway: String,
    user: TextFieldState,
    password: TextFieldState,
    refused: Boolean,
    connecting: Boolean,
    onConnect: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    WizardScaffold(modifier) {
        TopBar(gateway, onBack = onBack)
        StepBody {
            BodyText(stringResource(R.string.gateway_password_asked))
            TextField(user, stringResource(R.string.gateway_user_label), TextFieldKind.Name)
            TextField(
                password,
                stringResource(R.string.gateway_password_label),
                TextFieldKind.Password,
                error = if (refused) stringResource(R.string.gateway_password_refused) else null,
                onDone = { if (!connecting) onConnect() },
            )
            Caption(stringResource(R.string.gateway_password_kept))
        }
        ConnectButton(connecting, onConnect)
    }
}

/**
 * D17, in place of G3: the web server of [gateway] asks for basic authentication, which would send
 * the password in clear. No password is asked for, and the line to add is shown.
 */
@Composable
fun GatewayBasicAuthenticationScreen(
    gateway: String,
    onTryAgain: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    WizardScaffold(modifier) {
        TopBar(gateway, onBack = onBack)
        StepBody {
            Banner(
                stringResource(R.string.gateway_basic_title),
                stringResource(R.string.gateway_basic_text),
                StateTone.Alert,
                RotisseurIcons.Lock,
            )
            BodyText(stringResource(R.string.gateway_basic_fix))
            Text(
                DIGEST_BLOCK,
                RotisseurTheme.typography.caption.copy(fontFamily = FontFamily.Monospace),
                RotisseurTheme.colors.text,
                Modifier
                    .fillMaxWidth()
                    .clip(RotisseurTheme.shapes.tile)
                    .background(RotisseurTheme.colors.tile)
                    .padding(14.dp),
            )
        }
        TonalButton(stringResource(R.string.action_try_again), onTryAgain, Modifier.bottomAction())
    }
}

/** What the gateway's configuration must hold, as in esphome/README.md: the same in every language. */
private const val DIGEST_BLOCK = """web_server:
  auth:
    username: rotisseur
    password: !secret …
    type: digest"""

/** A probe to choose on G4, under its device's name, with its type as its driver names it. */
data class GatewayProbeChoice(
    val id: String,
    val name: String,
    val probeType: String,
    val driverKey: String,
    val alreadySaved: Boolean,
)

/** Why G4 has no probe to offer. */
enum class NoGatewayProbe {
    /** The gateway's software says nothing of its probes' type: it must be updated. */
    GatewayTooOld,

    /** The device follows no probe. */
    FollowsNoProbe,
}

/**
 * G4, the probes of the gateway named [gateway], as they come while [reading] is true. Choosing one
 * is the whole decision. [needingAnAppUpdate] names those this version cannot follow. [openToAll]
 * tells that the gateway asked for no password.
 */
@Composable
fun GatewayProbesScreen(
    gateway: String,
    reading: Boolean,
    openToAll: Boolean,
    probes: List<GatewayProbeChoice>,
    needingAnAppUpdate: List<String>,
    noProbe: NoGatewayProbe?,
    onChoose: (GatewayProbeChoice) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    WizardScaffold(modifier) {
        TopBar(gateway, onBack = onBack)
        StepBody {
            if (noProbe != null) {
                NoProbe(noProbe)
                return@StepBody
            }
            if (openToAll) {
                Banner(
                    stringResource(R.string.gateway_open_title),
                    stringResource(R.string.gateway_open_text),
                    StateTone.Warn,
                    RotisseurIcons.TriangleExclamationPoint,
                )
            }
            Label(stringResource(if (reading) R.string.gateway_reading_probes else R.string.gateway_choose_probe))
            probes.forEach { probe -> key(probe.id) { ProbeChoiceCard(probe) { onChoose(probe) } } }
            needingAnAppUpdate.forEach { name -> key(name) { AppUpdateCard(name) } }
        }
    }
}

@Composable
private fun NoProbe(reason: NoGatewayProbe) = when (reason) {
    NoGatewayProbe.GatewayTooOld -> EmptyState(
        RotisseurIcons.Router,
        stringResource(R.string.gateway_too_old_title),
        stringResource(R.string.gateway_too_old_text),
    )
    NoGatewayProbe.FollowsNoProbe -> EmptyState(
        RotisseurIcons.Router,
        stringResource(R.string.gateway_no_probe_title),
        stringResource(R.string.gateway_no_probe_text),
    )
}

@Composable
private fun ProbeChoiceCard(probe: GatewayProbeChoice, onClick: () -> Unit) {
    val colors = RotisseurTheme.colors
    val shape = Modifier.clip(RotisseurTheme.shapes.card)
    Card(if (probe.alreadySaved) shape else shape.clickable(onClick = onClick)) {
        ProbeRow(
            probeIllustration(probe.driverKey),
            probe.name,
            iconTint = if (probe.alreadySaved) colors.faint else colors.text2,
            labelColor = if (probe.alreadySaved) colors.muted else colors.text,
            iconSize = 40.dp,
            below = {
                Caption(if (probe.alreadySaved) stringResource(R.string.nearby_already_saved) else probe.probeType)
            },
        ) {
            if (probe.alreadySaved) {
                Icon(RotisseurIcons.CircleCheck, null, tint = colors.muted)
            } else {
                Icon(RotisseurIcons.ChevronRight, null, tint = colors.muted)
            }
        }
    }
}

/** A probe whose driver this version of the app lacks: nothing to choose, and what to do. */
@Composable
private fun AppUpdateCard(name: String) {
    val colors = RotisseurTheme.colors
    Card {
        ProbeRow(
            probeIllustration(""),
            name,
            iconTint = colors.faint,
            labelColor = colors.muted,
            iconSize = 40.dp,
            below = { Caption(stringResource(R.string.gateway_probe_unknown)) },
        )
        Caption(stringResource(R.string.gateway_probe_unknown_note), Modifier.padding(top = 10.dp), colors.text2)
    }
}
