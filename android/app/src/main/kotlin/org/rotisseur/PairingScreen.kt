// The temporary pairing screen (openspec/changes/add-android-direct-mode/tasks.md, 2.2): enough of
// the saved probes, the permissions and the nearby probes to pair a probe on a phone. The wizard
// and the list of saved probes (docs/UX.md A, B and D) replace it.
package org.rotisseur

import android.Manifest
import android.app.Activity
import android.bluetooth.BluetoothAdapter
import android.companion.CompanionDeviceManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts.RequestMultiplePermissions
import androidx.activity.result.contract.ActivityResultContracts.StartActivityForResult
import androidx.activity.result.contract.ActivityResultContracts.StartIntentSenderForResult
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
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.compose.currentStateAsState
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.rotisseur.pairing.AddressType
import org.rotisseur.pairing.NearbyProbe
import org.rotisseur.pairing.PermissionRoute
import org.rotisseur.pairing.SEARCH_TIMEOUT
import org.rotisseur.pairing.SavedProbe
import org.rotisseur.pairing.SavedProbeStore
import org.rotisseur.pairing.ScanSighting
import org.rotisseur.pairing.nearbyProbes
import org.rotisseur.pairing.savedProbeLabel
import org.rotisseur.pairing.savedProbeLabels
import org.rotisseur.pairing.scanFilters
import org.rotisseur.system.AssociationFailedException
import org.rotisseur.system.BluetoothOffException
import org.rotisseur.system.CompanionAssociations
import org.rotisseur.system.bluetoothOn
import org.rotisseur.system.PAIRING_PERMISSIONS
import org.rotisseur.system.PermissionRefusals
import org.rotisseur.system.ScanFailedException
import org.rotisseur.system.androidScanFilters
import org.rotisseur.system.associationFromResult
import org.rotisseur.system.associationRequest
import org.rotisseur.system.awaitDialog
import org.rotisseur.system.holds
import org.rotisseur.system.missingNearbyDevices
import org.rotisseur.system.scanStarts
import org.rotisseur.system.sightings
import org.rotisseur.ui.components.Banner
import org.rotisseur.ui.components.Card
import org.rotisseur.ui.components.Icon
import org.rotisseur.ui.components.IconButton
import org.rotisseur.ui.components.PrimaryButton
import org.rotisseur.ui.components.StateTone
import org.rotisseur.ui.components.TextButton
import org.rotisseur.ui.components.TopBar
import org.rotisseur.ui.icons.Bell
import org.rotisseur.ui.icons.Bluetooth
import org.rotisseur.ui.icons.BluetoothOff
import org.rotisseur.ui.icons.Check
import org.rotisseur.ui.icons.CircleCheck
import org.rotisseur.ui.icons.LinkOff
import org.rotisseur.ui.icons.RotateCw
import org.rotisseur.ui.icons.RotisseurIcons
import org.rotisseur.ui.icons.Thermometer
import org.rotisseur.ui.icons.TriangleExclamationPoint
import org.rotisseur.ui.theme.RotisseurDimensions
import org.rotisseur.ui.theme.RotisseurTheme
import uniffi.rotisseur_uniffi.Advertisement
import uniffi.rotisseur_uniffi.DriverInfo
import org.rotisseur.ui.R as UiR

private enum class Step { PROBES, PERMISSIONS, SEARCH, PAIRED }

/**
 * The saved probes and a "Pair a probe" button, which leads through the permissions and the
 * nearby probes to Android's pairing dialog. [showsRationale] is the activity's
 * `shouldShowRequestPermissionRationale`.
 */
@Composable
fun PairingScreen(
    drivers: List<DriverInfo>,
    claimant: (Advertisement) -> String?,
    store: SavedProbeStore,
    refusals: PermissionRefusals,
    manager: CompanionDeviceManager,
    bluetooth: BluetoothAdapter,
    showsRationale: (String) -> Boolean,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    // Null until the file is read, so the empty state does not flash.
    val saved by store.probes.collectAsState<List<SavedProbe>, List<SavedProbe>?>(null)
    var step by rememberSaveable(stateSaver = stepSaver(context)) { mutableStateOf(Step.PROBES) }
    var pairedLabel by rememberSaveable { mutableStateOf("") }
    LaunchedEffect(Unit) { store.cleanUp() }
    BackHandler(enabled = step != Step.PROBES) { step = Step.PROBES }

    fun startPairing() {
        refusals.forgetGranted(context::holds)
        // Notifications are asked for with Nearby devices; refused, they do not stop pairing.
        step = if (context.missingNearbyDevices().isEmpty()) Step.SEARCH else Step.PERMISSIONS
    }

    // Centred, and no wider than the theme allows, on an unfolded phone as on a tablet.
    Box(
        modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing),
        contentAlignment = Alignment.TopCenter,
    ) {
        Column(Modifier.widthIn(max = RotisseurDimensions.contentMaxWidth).fillMaxWidth().fillMaxHeight()) {
            when (step) {
                Step.PROBES -> ProbesStep(
                    saved = saved,
                    drivers = drivers,
                    onForget = { probe -> scope.launch { store.forget(probe) } },
                    onPair = ::startPairing,
                )
                Step.PERMISSIONS -> PermissionsStep(
                    refusals = refusals,
                    showsRationale = showsRationale,
                    onBack = { step = Step.PROBES },
                    onGranted = { step = Step.SEARCH },
                )
                Step.SEARCH -> SearchStep(
                    drivers = drivers,
                    claimant = claimant,
                    saved = saved.orEmpty(),
                    store = store,
                    manager = manager,
                    bluetooth = bluetooth,
                    onBack = { step = Step.PROBES },
                    onPaired = { label ->
                        pairedLabel = label
                        step = Step.PAIRED
                    },
                )
                Step.PAIRED -> PairedStep(pairedLabel, onDone = { step = Step.PROBES })
            }
        }
    }
}

/**
 * The step, saved by name. Android stops the app when a permission is taken back in the system
 * settings, and the search restored without Nearby devices could neither scan nor turn Bluetooth
 * on: it comes back as the permissions step.
 */
private fun stepSaver(context: Context) = Saver<Step, String>(
    save = { it.name },
    restore = { name ->
        val step = Step.valueOf(name)
        if (step == Step.SEARCH && context.missingNearbyDevices().isNotEmpty()) Step.PERMISSIONS else step
    },
)

/** The saved probes (B1, B2), each with Forget (B4), and the button that starts pairing. */
@Composable
private fun ColumnScope.ProbesStep(
    saved: List<SavedProbe>?,
    drivers: List<DriverInfo>,
    onForget: (SavedProbe) -> Unit,
    onPair: () -> Unit,
) {
    var forgetting by remember { mutableStateOf<Pair<SavedProbe, String>?>(null) }
    TopBar(null)
    StepBody {
        ScreenTitle(stringResource(R.string.probes_title))
        when {
            saved == null -> Unit
            saved.isEmpty() -> NoProbes()
            else -> saved.zip(savedProbeLabels(saved, drivers)).forEach { (probe, label) ->
                Card {
                    ProbeRow(RotisseurIcons.Thermometer, label) {
                        IconButton(
                            RotisseurIcons.LinkOff,
                            stringResource(R.string.cd_forget, label),
                            onClick = { forgetting = probe to label },
                            tint = RotisseurTheme.colors.text2,
                        )
                    }
                }
            }
        }
    }
    PrimaryButton(stringResource(R.string.action_pair_probe), onPair, Modifier.bottomAction())

    forgetting?.let { (probe, label) ->
        AlertDialog(
            onDismissRequest = { forgetting = null },
            confirmButton = {
                TextButton(
                    stringResource(R.string.action_forget),
                    onClick = {
                        onForget(probe)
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

/**
 * The two permissions (A2), then, once Nearby devices is refused, the way out: ask again (D2), or
 * the app's settings once Android no longer asks (D2b).
 */
@Composable
private fun ColumnScope.PermissionsStep(
    refusals: PermissionRefusals,
    showsRationale: (String) -> Boolean,
    onBack: () -> Unit,
    onGranted: () -> Unit,
) {
    val context = LocalContext.current
    var checks by remember { mutableIntStateOf(0) }
    val missing = remember(checks) { context.missingNearbyDevices() }
    var refused by rememberSaveable { mutableStateOf(missing.any(refusals::deniedBefore)) }
    val route = remember(checks) {
        if (missing.isEmpty()) PermissionRoute.REQUEST else refusals.route(missing, showsRationale)
    }

    val request = rememberLauncherForActivityResult(RequestMultiplePermissions()) { granted ->
        refusals.record(granted, showsRationale)
        checks++
        if (context.missingNearbyDevices().isEmpty()) onGranted() else refused = true
    }
    val settings = rememberLauncherForActivityResult(StartActivityForResult()) {
        refusals.forgetGranted(context::holds)
        checks++
        if (context.missingNearbyDevices().isEmpty()) onGranted()
    }
    val askAgain = { request.launch(PAIRING_PERMISSIONS.toTypedArray()) }

    TopBar(null, onBack = onBack)
    StepBody {
        Title(stringResource(R.string.permissions_title))
        BodyText(stringResource(R.string.permissions_text))
        PermissionCard(
            RotisseurIcons.Bluetooth,
            stringResource(R.string.permission_nearby_devices),
            stringResource(R.string.permission_nearby_devices_text),
        )
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            PermissionCard(
                RotisseurIcons.Bell,
                stringResource(R.string.permission_notifications),
                stringResource(R.string.permission_notifications_text),
            )
        }
        if (refused || route == PermissionRoute.SETTINGS) {
            val forGood = route == PermissionRoute.SETTINGS
            Banner(
                title = stringResource(R.string.nearby_refused_title),
                text = stringResource(if (forGood) R.string.nearby_refused_for_good_text else R.string.nearby_refused_text),
                tone = StateTone.Warn,
                icon = RotisseurIcons.TriangleExclamationPoint,
                action = stringResource(if (forGood) R.string.action_open_settings else R.string.action_allow),
                onAction = if (forGood) {
                    { settings.launch(context.appSettings()) }
                } else {
                    askAgain
                },
            )
        }
    }
    if (!refused && route == PermissionRoute.REQUEST) {
        PrimaryButton(stringResource(R.string.action_continue), askAgain, Modifier.bottomAction())
    }
}

/**
 * The nearby probes (A3) as the scan finds them, one to pick, then Android's pairing dialog for
 * that one; Bluetooth off (D1), or nothing found within [SEARCH_TIMEOUT] (D9).
 */
@Composable
private fun ColumnScope.SearchStep(
    drivers: List<DriverInfo>,
    claimant: (Advertisement) -> String?,
    saved: List<SavedProbe>,
    store: SavedProbeStore,
    manager: CompanionDeviceManager,
    bluetooth: BluetoothAdapter,
    onBack: () -> Unit,
    onPaired: (String) -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var attempt by rememberSaveable { mutableIntStateOf(0) }
    // Followed live, so that turning Bluetooth off or on, here or elsewhere, shows at once.
    val bluetoothOn by remember(context, bluetooth) { context.bluetoothOn(bluetooth) }
        .collectAsStateWithLifecycle(bluetooth.isEnabled)
    var nothingFound by rememberSaveable { mutableStateOf(false) }
    var sightings by remember { mutableStateOf(emptyList<ScanSighting>()) }
    // Saved whole: the dialog's result may come back to a new process, which has seen nothing.
    var chosen by rememberSaveable(stateSaver = NearbyProbeSaver) { mutableStateOf<NearbyProbe?>(null) }
    // Android looking for the chosen probe again: not saved, as a new activity does not hear back,
    // and the person continues again.
    var requesting by remember { mutableStateOf(false) }
    // Android's dialog on screen: saved, as its result comes back to a new activity.
    var dialogShown by rememberSaveable { mutableStateOf(false) }
    val pairing = requesting || dialogShown
    val lifecycle by LocalLifecycleOwner.current.lifecycle.currentStateAsState()
    val nearby = remember(sightings, saved) { nearbyProbes(sightings, saved, drivers, claimant) }
    // Only while the screen shows: the scan, and the time it is given, stop in the background.
    val searching = lifecycle.isAtLeast(Lifecycle.State.STARTED) && bluetoothOn && !nothingFound && !pairing

    val hasProbes by rememberUpdatedState(nearby.isNotEmpty())
    LaunchedEffect(attempt, searching) {
        if (!searching) return@LaunchedEffect
        val scan = context.scanOrNull(bluetooth, drivers)
        if (scan == null) {
            // Android has no scanner while Bluetooth is off, which the live state is about to show.
            if (bluetooth.isEnabled) nothingFound = true
            return@LaunchedEffect
        }
        // A scan started too soon after others is dropped without a word: wait for its turn, and
        // only then give the search its time.
        delay(scanStarts.reserve())
        launch {
            val found = withTimeoutOrNull(SEARCH_TIMEOUT) { snapshotFlow { hasProbes }.first { it } }
            if (found == null) nothingFound = true
        }
        try {
            scan.collect { sighting -> sightings = sightings.with(sighting) }
        } catch (_: ScanFailedException) {
            nothingFound = true
        } catch (_: BluetoothOffException) {
            // Bluetooth went off as the scan started: the live state is about to show it.
        }
    }

    // Nothing to do with the answer: the live state shows Bluetooth turning on.
    val enable = rememberLauncherForActivityResult(StartActivityForResult()) {}
    val dialog = rememberLauncherForActivityResult(StartIntentSenderForResult()) { result ->
        val probe = chosen
        if (result.resultCode != Activity.RESULT_OK || probe == null) {
            dialogShown = false
            return@rememberLauncherForActivityResult
        }
        scope.launch(start = CoroutineStart.UNDISPATCHED) {
            // A result that does not name it: Android holds it under the chosen probe's address,
            // the latest if several. None there: Android associated nothing, back to the list.
            val association = associationFromResult(result.resultCode, result.data)
                ?: CompanionAssociations(manager).current()
                    .filter { it.address.equals(probe.address, ignoreCase = true) }
                    .maxByOrNull { it.id ?: Int.MIN_VALUE }
            if (association == null) {
                dialogShown = false
                return@launch
            }
            // Saved even when the screen goes at once: Android holds the association already.
            withContext(NonCancellable) {
                store.save(
                    SavedProbe(
                        driverKey = probe.driverKey,
                        // The association's address, which the clean-up at start matches.
                        address = association.address,
                        addressType = probe.addressType,
                        associationId = association.id,
                        lastSeenMillis = System.currentTimeMillis(),
                    ),
                )
            }
        }
    }
    // Paired once the chosen probe is saved, named as the saved probes list it (A5). Followed from
    // the saved probes, as the screen may be remade between the save and its end.
    LaunchedEffect(dialogShown, saved) {
        val probe = chosen
        if (dialogShown && probe != null) savedProbeLabel(probe.address, saved, drivers)?.let(onPaired)
    }

    TopBar(null, onBack = onBack)
    if (searching || pairing) {
        LinearProgressIndicator(
            Modifier.fillMaxWidth(),
            color = RotisseurTheme.colors.accent,
            trackColor = RotisseurTheme.colors.tile,
        )
    }
    StepBody(Modifier.selectableGroup()) {
        Title(stringResource(R.string.nearby_title))
        BodyText(stringResource(R.string.nearby_text))
        if (!bluetoothOn) {
            Banner(
                title = stringResource(UiR.string.bluetooth_off_title),
                text = stringResource(UiR.string.bluetooth_off_text),
                tone = StateTone.Warn,
                icon = RotisseurIcons.BluetoothOff,
                action = stringResource(UiR.string.action_turn_on),
                onAction = { enable.launch(Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE)) },
            )
        } else if (nothingFound) {
            Banner(
                title = stringResource(UiR.string.no_probe_title),
                text = stringResource(UiR.string.no_probe_text),
                tone = StateTone.Warn,
                icon = RotisseurIcons.TriangleExclamationPoint,
                items = stringArrayResource(UiR.array.no_probe_checks).toList(),
                action = stringResource(UiR.string.action_try_again),
                actionIcon = RotisseurIcons.RotateCw,
                onAction = {
                    sightings = emptyList()
                    chosen = null
                    nothingFound = false
                    attempt++
                },
            )
        } else if (nearby.isEmpty()) {
            val seconds = SEARCH_TIMEOUT.inWholeSeconds.toInt()
            Text(
                pluralStringResource(R.plurals.nearby_caption, seconds, seconds),
                style = RotisseurTheme.typography.caption,
                color = RotisseurTheme.colors.muted,
            )
        }
        // Nothing found, or Android did not find the chosen probe again: the list is out of date.
        if (!nothingFound) nearby.forEach { probe ->
            val selected = chosen?.address.equals(probe.address, ignoreCase = true)
            Card(
                Modifier
                    .clip(RotisseurTheme.shapes.card)
                    .selectable(selected, role = Role.RadioButton, onClick = { chosen = probe }),
            ) {
                ProbeRow(RotisseurIcons.Thermometer, probe.label) {
                    if (selected) Icon(RotisseurIcons.CircleCheck, null, tint = RotisseurTheme.colors.accent)
                }
            }
        }
    }
    val probe = chosen
    when {
        nothingFound -> TextButton(stringResource(UiR.string.action_cancel), onBack, Modifier.bottomAction())
        probe != null && !pairing -> PrimaryButton(
            stringResource(R.string.action_continue),
            onClick = {
                requesting = true
                scope.launch {
                    try {
                        val sender = manager.awaitDialog(associationRequest(probe.address))
                        dialogShown = true
                        dialog.launch(IntentSenderRequest.Builder(sender).build())
                    } catch (_: AssociationFailedException) {
                        // Android did not find the probe again.
                        chosen = null
                        nothingFound = true
                    } finally {
                        requesting = false
                    }
                }
            },
            Modifier.bottomAction(),
        )
    }
}

/** The probe just paired (A5). */
@Composable
private fun ColumnScope.PairedStep(label: String, onDone: () -> Unit) {
    StepBody {
        HeroIcon(RotisseurIcons.Check, RotisseurTheme.colors.ok, Modifier.padding(top = 36.dp, bottom = 12.dp))
        Title(stringResource(R.string.paired_title))
        Column {
            RowTitle(label)
            BodyText(stringResource(R.string.paired_text))
        }
    }
    PrimaryButton(stringResource(R.string.action_done), onDone, Modifier.bottomAction())
}

/** A step's content between its top bar and its bottom action, scrolled when it does not fit. */
@Composable
private fun ColumnScope.StepBody(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier
            .weight(1f)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = RotisseurDimensions.margin, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        content = content,
    )
}

private fun Modifier.bottomAction(): Modifier = fillMaxWidth().padding(RotisseurDimensions.margin)

@Composable
private fun ProbeRow(
    icon: ImageVector,
    label: String,
    iconTint: Color = RotisseurTheme.colors.text2,
    end: @Composable () -> Unit = {},
) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Icon(icon, null, tint = iconTint)
        // The action beside the name or, with large text, under it, rather than break a word.
        FlowRow(
            Modifier.weight(1f),
            horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.End),
            itemVerticalAlignment = Alignment.CenterVertically,
        ) {
            RowTitle(label, Modifier.weight(1f))
            end()
        }
    }
}

/** A card's or a row's name, in the weight of a banner's title. */
@Composable
private fun RowTitle(text: String, modifier: Modifier = Modifier) {
    Text(
        text,
        modifier,
        style = RotisseurTheme.typography.body.copy(fontWeight = FontWeight.SemiBold),
        color = RotisseurTheme.colors.text,
    )
}

@Composable
private fun PermissionCard(icon: ImageVector, title: String, text: String) {
    Card {
        ProbeRow(icon, title)
        BodyText(text, Modifier.padding(top = 4.dp))
    }
}

/** No saved probe yet (B1): the probe's icon, then what to do, centred under the screen's title. */
@Composable
private fun NoProbes() {
    Column(Modifier.fillMaxWidth().padding(top = 108.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        HeroIcon(RotisseurIcons.Thermometer, RotisseurTheme.colors.accent)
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

/** The large icon that opens a step, in a circle of its own colour, faded. */
@Composable
private fun HeroIcon(icon: ImageVector, tint: Color, modifier: Modifier = Modifier) {
    Box(
        modifier.size(76.dp).clip(CircleShape).background(tint.copy(alpha = 0.16f)),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, null, tint = tint, size = 40.dp)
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

/** A wizard step's title, at the top of its content (A). */
@Composable
private fun Title(text: String) {
    Text(
        text,
        Modifier.semantics { heading() },
        style = RotisseurTheme.typography.title,
        color = RotisseurTheme.colors.text,
    )
}

@Composable
private fun BodyText(text: String, modifier: Modifier = Modifier, textAlign: TextAlign? = null) {
    Text(text, modifier, style = RotisseurTheme.typography.body, color = RotisseurTheme.colors.text2, textAlign = textAlign)
}

/** The app's page in the system settings, where a permission Android no longer asks for is allowed. */
private fun Context.appSettings(): Intent =
    Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, "package:$packageName".toUri())

/** The scan for the drivers' probes, or null without the permission or a Bluetooth LE scanner. */
private fun Context.scanOrNull(bluetooth: BluetoothAdapter, drivers: List<DriverInfo>): Flow<ScanSighting>? {
    // Spelled out rather than through holds(), for lint to see the check.
    if (checkSelfPermission(Manifest.permission.BLUETOOTH_SCAN) != PackageManager.PERMISSION_GRANTED) return null
    val scanner = bluetooth.bluetoothLeScanner ?: return null
    return scanner.sightings(androidScanFilters(scanFilters(drivers)))
}

/** These sightings with [sighting] in place of the previous one at its address. */
private fun List<ScanSighting>.with(sighting: ScanSighting): List<ScanSighting> {
    val index = indexOfFirst { it.address.equals(sighting.address, ignoreCase = true) }
    return if (index < 0) this + sighting else toMutableList().apply { set(index, sighting) }
}

private val NearbyProbeSaver = listSaver<NearbyProbe?, Any>(
    save = { probe ->
        if (probe == null) {
            emptyList()
        } else {
            listOf(probe.address, probe.addressType?.name.orEmpty(), probe.driverKey, probe.label, probe.rssi)
        }
    },
    restore = { values ->
        if (values.isEmpty()) {
            null
        } else {
            NearbyProbe(
                address = values[0] as String,
                addressType = (values[1] as String).takeIf { it.isNotEmpty() }?.let(AddressType::valueOf),
                driverKey = values[2] as String,
                label = values[3] as String,
                rssi = values[4] as Int,
            )
        }
    },
)
