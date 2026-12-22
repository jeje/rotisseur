// The saved probes, for now: enough of docs/UX.md B1, B2 and B4 to see and forget the probes the
// wizard paired, and to open it for one more. `add-android-probe-list` replaces it.
package org.rotisseur

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import org.rotisseur.pairing.SavedProbe
import org.rotisseur.pairing.SavedProbeStore
import org.rotisseur.pairing.savedProbeLabels
import org.rotisseur.ui.components.Card
import org.rotisseur.ui.components.Icon
import org.rotisseur.ui.components.IconButton
import org.rotisseur.ui.components.PrimaryButton
import org.rotisseur.ui.components.TextButton
import org.rotisseur.ui.components.TopBar
import org.rotisseur.ui.icons.LinkOff
import org.rotisseur.ui.icons.RotisseurIcons
import org.rotisseur.ui.icons.Thermometer
import org.rotisseur.ui.theme.RotisseurDimensions
import org.rotisseur.ui.theme.RotisseurTheme
import org.rotisseur.ui.R as UiR

/** The saved probes (B1, B2), each with Forget (B4), and "Pair a probe", which opens the wizard. */
@Composable
fun ProbesScreen(store: SavedProbeStore, onPair: () -> Unit, modifier: Modifier = Modifier) {
    val scope = rememberCoroutineScope()
    // Null until the file is read, so the empty state does not flash.
    val saved by store.probes.collectAsState<List<SavedProbe>, List<SavedProbe>?>(null)
    var forgetting by remember { mutableStateOf<Pair<SavedProbe, String>?>(null) }

    // Centred, and no wider than the theme allows, on an unfolded phone as on a tablet.
    Box(
        modifier
            .fillMaxSize()
            .background(RotisseurTheme.colors.bg)
            .windowInsetsPadding(WindowInsets.safeDrawing),
        contentAlignment = Alignment.TopCenter,
    ) {
        Column(Modifier.widthIn(max = RotisseurDimensions.contentMaxWidth).fillMaxWidth().fillMaxHeight()) {
            TopBar(null)
            Body {
                ScreenTitle(stringResource(R.string.probes_title))
                val probes = saved
                when {
                    probes == null -> Unit
                    probes.isEmpty() -> NoProbes()
                    else -> probes.zip(savedProbeLabels(probes)).forEach { (probe, label) ->
                        Card { SavedProbeRow(label, onForget = { forgetting = probe to label }) }
                    }
                }
            }
            PrimaryButton(
                stringResource(R.string.action_pair_probe),
                onPair,
                Modifier.fillMaxWidth().padding(RotisseurDimensions.margin),
            )
        }
    }

    forgetting?.let { (probe, label) ->
        AlertDialog(
            onDismissRequest = { forgetting = null },
            confirmButton = {
                TextButton(
                    stringResource(R.string.action_forget),
                    onClick = {
                        scope.launch { store.forget(probe) }
                        forgetting = null
                    },
                )
            },
            dismissButton = { TextButton(stringResource(UiR.string.action_cancel), onClick = { forgetting = null }) },
            title = {
                Text(
                    stringResource(R.string.forget_title, label),
                    style = RotisseurTheme.typography.sheetTitle,
                    color = RotisseurTheme.colors.text,
                )
            },
            text = { BodyText(stringResource(R.string.forget_text)) },
            containerColor = RotisseurTheme.colors.surface,
        )
    }
}

/** The content between the top bar and the button, scrolled when it does not fit. */
@Composable
private fun ColumnScope.Body(content: @Composable ColumnScope.() -> Unit) {
    Column(
        Modifier
            .weight(1f)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = RotisseurDimensions.margin, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        content = content,
    )
}

@Composable
private fun SavedProbeRow(label: String, onForget: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Icon(RotisseurIcons.Thermometer, null, tint = RotisseurTheme.colors.text2)
        // Forget beside the name or, with large text, under it, rather than break a word.
        FlowRow(
            Modifier.weight(1f),
            horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.End),
            itemVerticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                label,
                Modifier.weight(1f),
                style = RotisseurTheme.typography.body.copy(fontWeight = FontWeight.SemiBold),
                color = RotisseurTheme.colors.text,
            )
            IconButton(
                RotisseurIcons.LinkOff,
                stringResource(R.string.cd_forget, label),
                onClick = onForget,
                tint = RotisseurTheme.colors.text2,
            )
        }
    }
}

/** No saved probe yet (B1): the probe's icon, then what to do, centred under the screen's title. */
@Composable
private fun NoProbes() {
    Column(Modifier.fillMaxWidth().padding(top = 108.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            Modifier.size(76.dp).clip(CircleShape).background(RotisseurTheme.colors.accent.copy(alpha = 0.16f)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(RotisseurIcons.Thermometer, null, tint = RotisseurTheme.colors.accent, size = 40.dp)
        }
        Text(
            stringResource(R.string.probes_empty_title),
            Modifier.padding(top = 22.dp).semantics { heading() },
            style = RotisseurTheme.typography.sheetTitle,
            color = RotisseurTheme.colors.text,
            textAlign = TextAlign.Center,
        )
        BodyText(stringResource(R.string.probes_empty_text), Modifier.padding(top = 8.dp), TextAlign.Center)
    }
}

/** A screen's title, at the top of its content (B). */
@Composable
private fun ScreenTitle(text: String) {
    Text(
        text,
        Modifier.semantics { heading() },
        style = RotisseurTheme.typography.display,
        color = RotisseurTheme.colors.text,
    )
}

@Composable
private fun BodyText(text: String, modifier: Modifier = Modifier, textAlign: TextAlign? = null) {
    Text(text, modifier, style = RotisseurTheme.typography.body, color = RotisseurTheme.colors.text2, textAlign = textAlign)
}
