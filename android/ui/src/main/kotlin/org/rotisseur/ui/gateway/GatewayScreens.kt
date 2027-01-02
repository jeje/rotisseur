// The screens that find a gateway (docs/UX.md, Following through a gateway: G1 and G2, with D13,
// D14 and D15). They draw what they are given and report the person's choices: the app browses the
// local network and connects.
package org.rotisseur.ui.gateway

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import org.rotisseur.ui.R
import org.rotisseur.ui.components.Card
import org.rotisseur.ui.components.Icon
import org.rotisseur.ui.components.Label
import org.rotisseur.ui.components.PrimaryButton
import org.rotisseur.ui.components.TextField
import org.rotisseur.ui.components.TextFieldKind
import org.rotisseur.ui.components.TonalButton
import org.rotisseur.ui.components.TopBar
import org.rotisseur.ui.icons.ChevronRight
import org.rotisseur.ui.icons.RotisseurIcons
import org.rotisseur.ui.icons.Router
import org.rotisseur.ui.icons.Search
import org.rotisseur.ui.theme.RotisseurTheme
import org.rotisseur.ui.wizard.BodyText
import org.rotisseur.ui.wizard.Caption
import org.rotisseur.ui.wizard.EmptyState
import org.rotisseur.ui.wizard.ProbeRow
import org.rotisseur.ui.wizard.StepBody
import org.rotisseur.ui.wizard.WizardScaffold
import org.rotisseur.ui.wizard.bottomAction

/** Where G1 stands. */
enum class GatewaySearchStatus {
    /** The app browses the local network. */
    Searching,

    /** The search's time is over: what was found stays, or D13 says that nothing was. */
    Settled,

    /** D14: the local network permission was refused; nothing is browsed or reached. */
    LocalNetworkRefused,
}

/** A gateway on G1, by its name, with a lock when it asks for a password. */
data class GatewayRow(val id: String, val name: String, val locked: Boolean)

/** Why the address typed on G2 leads nowhere: D15. */
enum class AddressProblem {
    /** Neither a host name nor an IP address. */
    NotAnAddress,

    /** Outside the local network: the app did not connect. */
    OutsideLocalNetwork,

    /** The name was not found; the IP address is asked for. */
    NameNotFound,

    /** Nothing answers there. */
    Unreachable,

    /** What answers is no gateway's web server. */
    NotAGateway,
}

/**
 * G1, the gateways of the local network: a card per gateway found, by its name, then the devices
 * whose web server is off, [webServersOff], with what to add to follow their probes. While the
 * search runs, its [progress] from 0 to 1 shows under the top bar. "Type an address" is the other
 * way in, and the main one once nothing was found (D13). Without the local network permission, D14
 * says why it is needed and opens the app's settings.
 */
@Composable
fun GatewaySearchScreen(
    status: GatewaySearchStatus,
    gateways: List<GatewayRow>,
    webServersOff: List<String>,
    onChoose: (GatewayRow) -> Unit,
    onTypeAddress: () -> Unit,
    onOpenSettings: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    progress: Float = 0f,
) {
    val colors = RotisseurTheme.colors
    val searching = status == GatewaySearchStatus.Searching
    val nothingFound = status == GatewaySearchStatus.Settled && gateways.isEmpty() && webServersOff.isEmpty()
    WizardScaffold(modifier) {
        TopBar(stringResource(R.string.gateway_title), onBack = onBack)
        if (searching) {
            LinearProgressIndicator(
                progress = { progress },
                modifier = Modifier.fillMaxWidth(),
                color = colors.accent,
                trackColor = colors.tile,
                drawStopIndicator = {},
            )
        }
        StepBody {
            when {
                status == GatewaySearchStatus.LocalNetworkRefused -> EmptyState(
                    RotisseurIcons.Router,
                    stringResource(R.string.local_network_title),
                    stringResource(R.string.local_network_text),
                )
                nothingFound -> EmptyState(
                    RotisseurIcons.Search,
                    stringResource(R.string.gateway_none_title),
                    stringResource(R.string.gateway_none_text),
                )
                else -> {
                    Label(stringResource(if (searching) R.string.gateway_searching else R.string.gateway_on_network))
                    gateways.forEach { gateway ->
                        key(gateway.id) { GatewayCard(gateway) { onChoose(gateway) } }
                    }
                    webServersOff.forEach { name -> key(name) { WebServerOffCard(name) } }
                }
            }
        }
        when {
            status == GatewaySearchStatus.LocalNetworkRefused ->
                PrimaryButton(stringResource(R.string.action_open_settings), onOpenSettings, Modifier.bottomAction())
            nothingFound ->
                PrimaryButton(stringResource(R.string.action_type_address), onTypeAddress, Modifier.bottomAction())
            else -> TonalButton(stringResource(R.string.action_type_address), onTypeAddress, Modifier.bottomAction())
        }
    }
}

@Composable
private fun GatewayCard(gateway: GatewayRow, onClick: () -> Unit) {
    val colors = RotisseurTheme.colors
    Card(Modifier.clip(RotisseurTheme.shapes.card).clickable(onClick = onClick)) {
        ProbeRow(
            RotisseurIcons.Router,
            gateway.name,
            below = if (gateway.locked) {
                { LockedCaption() }
            } else {
                null
            },
        ) { Icon(RotisseurIcons.ChevronRight, null, tint = colors.muted) }
    }
}

/** A device seen without its web server: nothing to open, and what to add for it to be a gateway. */
@Composable
private fun WebServerOffCard(name: String) {
    val colors = RotisseurTheme.colors
    Card {
        ProbeRow(
            RotisseurIcons.Router,
            name,
            iconTint = colors.faint,
            labelColor = colors.muted,
            below = { Caption(stringResource(R.string.gateway_web_server_off)) },
        )
        Caption(stringResource(R.string.gateway_web_server_off_note), Modifier.padding(top = 10.dp), colors.text2)
    }
}

/**
 * G2, a gateway by its address: a host name or an IP address, with its port when it is not 80.
 * Under the field, D15 says what is wrong with the address once it was tried.
 */
@Composable
fun GatewayAddressScreen(
    address: TextFieldState,
    problem: AddressProblem?,
    connecting: Boolean,
    onConnect: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    WizardScaffold(modifier) {
        TopBar(stringResource(R.string.gateway_address_title), onBack = onBack)
        StepBody {
            TextField(
                address,
                stringResource(R.string.gateway_address_label),
                TextFieldKind.Address,
                error = problem?.let { stringResource(it.text) },
                onDone = { if (!connecting) onConnect() },
            )
            BodyText(stringResource(R.string.gateway_address_hint))
        }
        ConnectButton(connecting, onConnect)
    }
}

private val AddressProblem.text: Int
    get() = when (this) {
        AddressProblem.NotAnAddress -> R.string.gateway_address_not_one
        AddressProblem.OutsideLocalNetwork -> R.string.gateway_address_outside
        AddressProblem.NameNotFound -> R.string.gateway_address_name_not_found
        AddressProblem.Unreachable -> R.string.gateway_address_unreachable
        AddressProblem.NotAGateway -> R.string.gateway_address_no_gateway
    }
