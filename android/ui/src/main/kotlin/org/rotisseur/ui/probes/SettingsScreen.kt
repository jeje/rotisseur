// Settings (docs/UX.md, Your probes): whether monitoring starts on its own, the app's version and
// the open-source licences it ships, each opening its text. The language follows the phone, so
// Settings has no choice of it.
package org.rotisseur.ui.probes

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import org.rotisseur.ui.R
import org.rotisseur.ui.components.Card
import org.rotisseur.ui.components.Icon
import org.rotisseur.ui.components.Label
import org.rotisseur.ui.components.Switch
import org.rotisseur.ui.components.Text
import org.rotisseur.ui.components.TopBar
import org.rotisseur.ui.icons.ChevronRight
import org.rotisseur.ui.icons.RotisseurIcons
import org.rotisseur.ui.theme.RotisseurDimensions
import org.rotisseur.ui.theme.RotisseurTheme
import org.rotisseur.ui.wizard.Caption
import org.rotisseur.ui.wizard.RowTitle
import org.rotisseur.ui.wizard.StepBody
import org.rotisseur.ui.wizard.WizardScaffold

/**
 * An open-source work the app ships, as Settings lists it: its [name], the [licence] it comes
 * under, and the asset that holds the licence's text, at [assetPath].
 */
data class OpenSourceLicence(val name: String, val licence: String, val assetPath: String)

/**
 * The licences of the theme's typeface and icons, whose texts this module ships in its assets.
 * Another source of licences, such as the core's crates, joins the list the app hands to
 * [SettingsScreen], beside these.
 */
val THEME_LICENCES: List<OpenSourceLicence> = listOf(
    OpenSourceLicence("Sora", "SIL Open Font License 1.1", "licenses/Sora-OFL.txt"),
    OpenSourceLicence("Lucide", "ISC License", "licenses/Lucide-LICENSE.txt"),
)

/**
 * The licences of the HTTP libraries that reach a gateway, OkHttp's text covering Okio, which comes
 * with it. Their jars hold no licence text, so this module ships them beside the theme's.
 */
val HTTP_LICENCES: List<OpenSourceLicence> = listOf(
    OpenSourceLicence("OkHttp", "Apache License 2.0", "licenses/OkHttp-LICENSE.txt"),
    OpenSourceLicence("okhttp-digest", "Apache License 2.0", "licenses/okhttp-digest-LICENSE.txt"),
)

/**
 * The asset in which the app's build gathers the licence texts of the Rust crates the core links,
 * each with the crates it covers (docs/RELEASE.md). This module does not ship it: the app does.
 */
const val CORE_CRATES_LICENCE_ASSET = "licenses/Rust-crates.txt"

/** The licences of the Rust crates the core links, as Settings lists them, in the phone's language. */
@Composable
fun coreCratesLicence(): OpenSourceLicence = OpenSourceLicence(
    stringResource(R.string.licence_core_crates),
    stringResource(R.string.licence_core_crates_licences),
    CORE_CRATES_LICENCE_ASSET,
)

/**
 * The asset in which the app's build gathers the licence texts of the open-source components inside
 * the Google Play services libraries the app links, each with the components it covers
 * (docs/RELEASE.md). This module does not ship it: the app does.
 */
const val PLAY_SERVICES_LICENCE_ASSET = "licenses/Google-Play-services.txt"

/**
 * The licences of the open-source components inside Google Play services, as Settings lists them,
 * in the phone's language.
 */
@Composable
fun playServicesLicence(): OpenSourceLicence = OpenSourceLicence(
    stringResource(R.string.licence_play_services),
    stringResource(R.string.licence_play_services_licences),
    PLAY_SERVICES_LICENCE_ASSET,
)

/**
 * Settings: whether to [monitorAutomatically] a probe taken out of its charger, which the whole card
 * toggles, then the app's [version], then each of [licences], which opens its text.
 */
@Composable
fun SettingsScreen(
    monitorAutomatically: Boolean,
    onMonitorAutomatically: (Boolean) -> Unit,
    version: String,
    licences: List<OpenSourceLicence>,
    onLicence: (OpenSourceLicence) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    WizardScaffold(modifier) {
        TopBar(null, onBack = onBack)
        StepBody {
            ScreenTitle(stringResource(R.string.settings_title))
            Card(
                Modifier
                    .clip(RotisseurTheme.shapes.card)
                    .toggleable(monitorAutomatically, role = Role.Switch, onValueChange = onMonitorAutomatically),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        RowTitle(stringResource(R.string.settings_follow_automatically))
                        Caption(stringResource(R.string.settings_follow_automatically_text))
                    }
                    Switch(monitorAutomatically, onCheckedChange = null)
                }
            }
            Card {
                RowTitle(stringResource(R.string.settings_version))
                Caption(version, Modifier.padding(top = 2.dp), color = RotisseurTheme.colors.text2)
            }
            Label(stringResource(R.string.settings_licences), Modifier.padding(top = 12.dp))
            licences.forEach { licence ->
                Card(
                    Modifier
                        .clip(RotisseurTheme.shapes.card)
                        .clickable(role = Role.Button) { onLicence(licence) },
                ) {
                    LicenceRow(licence)
                }
            }
        }
    }
}

/** A licence's card: the work's name over its licence, and a chevron, as it opens a screen. */
@Composable
private fun LicenceRow(licence: OpenSourceLicence) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            RowTitle(licence.name)
            Caption(licence.licence)
        }
        Icon(RotisseurIcons.ChevronRight, null)
    }
}

/**
 * A licence's text, under the work's [name]: paragraph by paragraph, so that a long text, such as
 * a list of crates, shows without laying it out at once, and each paragraph's wrapped lines
 * joined, so that it wraps to the screen.
 */
@Composable
fun LicenceScreen(name: String, text: String, onBack: () -> Unit, modifier: Modifier = Modifier) {
    val paragraphs = remember(text) { paragraphs(text) }
    WizardScaffold(modifier) {
        TopBar(name, onBack = onBack)
        LazyColumn(
            Modifier.weight(1f).background(RotisseurTheme.colors.bg),
            contentPadding = PaddingValues(horizontal = RotisseurDimensions.margin, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            items(paragraphs) { paragraph ->
                Text(paragraph, RotisseurTheme.typography.caption, RotisseurTheme.colors.text2)
            }
        }
    }
}

/**
 * [text]'s paragraphs, split at blank lines, with each paragraph's lines joined: a licence is
 * written at 72 or 80 columns, and the screen wraps it again. A list's item starts its own line
 * and keeps its indentation within the paragraph, which keeps its lines; any other line goes on
 * the line before it.
 */
private fun paragraphs(text: String): List<String> =
    text.trimEnd().split(Regex("\n[ \t]*\n")).filter { it.isNotBlank() }.map { paragraph ->
        val lines = paragraph.trimStart('\n').lines().map { it.trimEnd() }.filter { it.isNotEmpty() }
        val indent = lines.minOf { line -> line.indexOfFirst { !it.isWhitespace() } }
        buildString {
            lines.map { it.substring(indent) }.forEachIndexed { index, line ->
                when {
                    index == 0 -> append(line)
                    LIST_ITEM.containsMatchIn(line) -> append('\n').append(line)
                    else -> append(' ').append(line.trimStart())
                }
            }
        }
    }

/** A list's item: `-`, `*`, `•`, `1.`, `1)` or `(a)`, then a space. */
private val LIST_ITEM = Regex("""^\s*([-*•]|\d+[.)]|\([a-z0-9]+\))\s""")
