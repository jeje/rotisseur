// What the gateway screens share.
package org.rotisseur.ui.gateway

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import org.rotisseur.ui.R
import org.rotisseur.ui.components.Icon
import org.rotisseur.ui.components.PrimaryButton
import org.rotisseur.ui.icons.Lock
import org.rotisseur.ui.icons.RotisseurIcons
import org.rotisseur.ui.theme.RotisseurTheme
import org.rotisseur.ui.wizard.Caption
import org.rotisseur.ui.wizard.bottomAction

/** A lock and "Password", under the name of a gateway that asks for one. */
@Composable
internal fun LockedCaption(modifier: Modifier = Modifier) {
    Row(
        modifier,
        horizontalArrangement = Arrangement.spacedBy(5.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(RotisseurIcons.Lock, null, tint = RotisseurTheme.colors.muted, size = 14.dp)
        Caption(stringResource(R.string.gateway_password_label))
    }
}

/** Connect at the bottom of a form, in place and dimmed while the gateway is being reached. */
@Composable
internal fun ColumnScope.ConnectButton(connecting: Boolean, onConnect: () -> Unit) {
    PrimaryButton(
        stringResource(if (connecting) R.string.gateway_connecting else R.string.action_connect),
        onConnect,
        Modifier.bottomAction(),
        enabled = !connecting,
    )
}
