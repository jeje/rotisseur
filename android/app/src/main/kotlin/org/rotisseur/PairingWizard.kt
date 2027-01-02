// The first-run wizard and "Pair a probe" (`probe-pairing` › First-run wizard and Scan list,
// docs/UX.md A1 to A6, D1, D2, D2b and D9): the screens of `:ui` over the states of `:pairing`,
// and what only Android does, the permissions, the scan, the pairing dialog and the battery.
package org.rotisseur

import android.Manifest
import android.app.Activity
import android.bluetooth.BluetoothAdapter
import android.companion.CompanionDeviceManager
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.PowerManager
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts.RequestMultiplePermissions
import androidx.activity.result.contract.ActivityResultContracts.StartActivityForResult
import androidx.activity.result.contract.ActivityResultContracts.StartIntentSenderForResult
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.net.toUri
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.compose.currentStateAsState
import androidx.navigation3.runtime.NavEntry
import androidx.navigation3.ui.NavDisplay
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.rotisseur.pairing.AddressType
import org.rotisseur.pairing.NearbyProbe
import org.rotisseur.pairing.PermissionCard
import org.rotisseur.pairing.PermissionRoute
import org.rotisseur.pairing.SEARCH_TIMEOUT
import org.rotisseur.pairing.SavedProbe
import org.rotisseur.pairing.SavedProbeStore
import org.rotisseur.pairing.ScanSighting
import org.rotisseur.pairing.SearchPhase
import org.rotisseur.pairing.SearchState
import org.rotisseur.pairing.WizardOrigin
import org.rotisseur.pairing.WizardStep
import org.rotisseur.pairing.back
import org.rotisseur.pairing.forward
import org.rotisseur.pairing.nearbyProbes
import org.rotisseur.pairing.pairedAssociation
import org.rotisseur.pairing.permissionCards
import org.rotisseur.pairing.permissionsGranted
import org.rotisseur.pairing.sameAddress
import org.rotisseur.pairing.savedProbeLabel
import org.rotisseur.pairing.scanFilters
import org.rotisseur.pairing.signal
import org.rotisseur.pairing.stepAfterPaired
import org.rotisseur.pairing.stepAfterWelcome
import org.rotisseur.pairing.toSaved
import org.rotisseur.system.AssociationFailedException
import org.rotisseur.system.BluetoothOffException
import org.rotisseur.system.CompanionAssociations
import org.rotisseur.system.ElapsedRealtime
import org.rotisseur.system.NEARBY_DEVICES_REQUEST
import org.rotisseur.system.NOTIFICATIONS
import org.rotisseur.system.PermissionRefusals
import org.rotisseur.system.ScanFailedException
import org.rotisseur.system.androidScanFilters
import org.rotisseur.system.associationFromResult
import org.rotisseur.system.associationRequest
import org.rotisseur.system.awaitDialog
import org.rotisseur.system.bluetoothOn
import org.rotisseur.system.holds
import org.rotisseur.system.missingNearbyDevices
import org.rotisseur.system.scanStarts
import org.rotisseur.system.sightings
import org.rotisseur.ui.wizard.BatteryScreen
import org.rotisseur.ui.wizard.NearbyRefusal
import org.rotisseur.ui.wizard.PairedScreen
import org.rotisseur.ui.wizard.PermissionsScreen
import org.rotisseur.ui.wizard.ProbeSignal
import org.rotisseur.ui.wizard.SearchRow
import org.rotisseur.ui.wizard.SearchScreen
import org.rotisseur.ui.wizard.SearchStatus
import org.rotisseur.ui.wizard.SupportedProbe
import org.rotisseur.ui.wizard.WelcomeScreen
import uniffi.rotisseur_uniffi.Advertisement
import uniffi.rotisseur_uniffi.DriverInfo
import uniffi.rotisseur_uniffi.ScanSignalLevel

/** How often the search's progress bar and its time limit are looked at while the scan runs. */
private const val TICK_MILLIS = 250L

/**
 * The wizard, opened by [origin]. It ends with [onDone] once a probe is paired, or with [onLeave]
 * when the person goes back out of it. At the first launch, [onGateway] opens the gateway's own
 * wizard instead, without the Bluetooth steps. [showsRationale] is the activity's
 * `shouldShowRequestPermissionRationale`.
 */
@Composable
fun PairingWizard(
    origin: WizardOrigin,
    drivers: List<DriverInfo>,
    claimant: (Advertisement) -> String?,
    store: SavedProbeStore,
    refusals: PermissionRefusals,
    manager: CompanionDeviceManager,
    bluetooth: BluetoothAdapter,
    showsRationale: (String) -> Boolean,
    onGateway: () -> Unit,
    onLeave: () -> Unit,
    onDone: () -> Unit,
) {
    val context = LocalContext.current
    var stack by rememberSaveable(stateSaver = stackSaver(context)) { mutableStateOf(listOf(WizardStep.WELCOME)) }
    var pairedLabel by rememberSaveable { mutableStateOf("") }

    fun go(step: WizardStep) {
        stack = stack.forward(step)
    }

    // Back from the screen showing [from], or from whichever shows when null: a second tap that
    // lands as the step is already gone does nothing.
    fun back(from: WizardStep? = null) {
        val top = stack.lastOrNull() ?: return
        if (from != null && from != top) return
        val ended = top == WizardStep.PAIRED || top == WizardStep.BATTERY
        stack = stack.back()
        if (stack.isEmpty()) if (ended) onDone() else onLeave()
    }

    fun finishPaired() {
        stepAfterPaired(context.batteryOptimised())?.let(::go) ?: onDone()
    }

    // The way out of the first screen, which Navigation 3 leaves to the app.
    BackHandler(enabled = stack.size == 1) { back() }
    if (stack.isEmpty()) return

    NavDisplay(
        backStack = stack,
        onBack = { back() },
        entryProvider = { step ->
            NavEntry(step) {
                when (step) {
                    WizardStep.WELCOME -> WelcomeScreen(
                        firstLaunch = origin == WizardOrigin.FIRST_LAUNCH,
                        probes = drivers.map { SupportedProbe(it.name, it.key) },
                        onStart = {
                            refusals.forgetGranted(context::holds)
                            go(stepAfterWelcome(context.permissionCards(refusals)))
                        },
                        onBack = if (origin == WizardOrigin.FIRST_LAUNCH) null else ({ back(step) }),
                        // The list, where the wizard opens otherwise, has this action itself.
                        onGateway = if (origin == WizardOrigin.FIRST_LAUNCH) onGateway else null,
                    )
                    WizardStep.PERMISSIONS -> PermissionsStep(
                        refusals = refusals,
                        showsRationale = showsRationale,
                        onGranted = { stack = stack.permissionsGranted() },
                        onBack = { back(step) },
                    )
                    WizardStep.SEARCH -> SearchStep(
                        drivers = drivers,
                        claimant = claimant,
                        store = store,
                        manager = manager,
                        bluetooth = bluetooth,
                        onBack = { back(step) },
                        onPaired = { label ->
                            pairedLabel = label
                            go(WizardStep.PAIRED)
                        },
                    )
                    WizardStep.PAIRED -> PairedScreen(pairedLabel, onDone = ::finishPaired)
                    WizardStep.BATTERY -> BatteryStep(onDone)
                }
            }
        },
    )
}

/**
 * The steps, saved by name. Android stops the app when a permission is taken back in the system
 * settings, and the search restored without Nearby devices could neither scan nor turn Bluetooth
 * on: it comes back as the permissions step.
 */
private fun stackSaver(context: Context) = listSaver<List<WizardStep>, String>(
    save = { steps -> steps.map { it.name } },
    restore = { names ->
        names.map(WizardStep::valueOf).map { step ->
            if (step == WizardStep.SEARCH && context.missingNearbyDevices().isNotEmpty()) WizardStep.PERMISSIONS else step
        }.distinct()
    },
)

/** The cards A2 shows now: Nearby devices if missing, notifications if missing and never refused. */
private fun Context.permissionCards(refusals: PermissionRefusals): List<PermissionCard> {
    val notifications = NOTIFICATIONS
    return permissionCards(
        nearbyDevicesMissing = missingNearbyDevices().isNotEmpty(),
        notificationsMissing = notifications != null && !holds(notifications),
        notificationsRefusedBefore = notifications != null && refusals.deniedBefore(notifications),
    )
}

/** The Android permissions behind [cards]. */
private fun permissionsOf(cards: List<PermissionCard>): Array<String> = cards.flatMap { card ->
    when (card) {
        PermissionCard.NEARBY_DEVICES -> NEARBY_DEVICES_REQUEST
        PermissionCard.NOTIFICATIONS -> listOfNotNull(NOTIFICATIONS)
    }
}.toTypedArray()

/**
 * A2, then, once Nearby devices is refused, the way out: ask again (D2), or the app's settings
 * once Android no longer asks (D2b). Notifications refused do not stop pairing.
 */
@Composable
private fun PermissionsStep(
    refusals: PermissionRefusals,
    showsRationale: (String) -> Boolean,
    onGranted: () -> Unit,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    // Looked at again on every answer, and on coming back from the settings or another app.
    var checks by remember { mutableIntStateOf(0) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { checks++ }
    val cards = remember(checks) { context.permissionCards(refusals) }
    val missing = remember(checks) { context.missingNearbyDevices() }
    var refused by rememberSaveable { mutableStateOf(missing.any(refusals::deniedBefore)) }
    val route = remember(checks) {
        if (missing.isEmpty()) PermissionRoute.REQUEST else refusals.route(missing, showsRationale)
    }
    LaunchedEffect(cards) { if (cards.isEmpty()) onGranted() }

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
    val ask = { request.launch(permissionsOf(cards)) }

    PermissionsScreen(
        nearbyDevices = PermissionCard.NEARBY_DEVICES in cards,
        notifications = PermissionCard.NOTIFICATIONS in cards,
        refusal = when {
            missing.isEmpty() -> null
            route == PermissionRoute.SETTINGS -> NearbyRefusal.ForGood
            refused -> NearbyRefusal.AskAgain
            else -> null
        },
        onContinue = ask,
        onAllow = ask,
        onOpenSettings = { settings.launch(context.appSettings()) },
        onBack = onBack,
    )
}

/**
 * A3: the nearby probes as the scan finds them, one to pick, then Android's pairing dialog for
 * that one (A4); Bluetooth off (D1), or nothing found within [SEARCH_TIMEOUT] (D9).
 */
@Composable
private fun SearchStep(
    drivers: List<DriverInfo>,
    claimant: (Advertisement) -> String?,
    store: SavedProbeStore,
    manager: CompanionDeviceManager,
    bluetooth: BluetoothAdapter,
    onBack: () -> Unit,
    onPaired: (String) -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    // Null until the file is read.
    val saved by store.probes.collectAsState<List<SavedProbe>, List<SavedProbe>?>(null)
    // Followed live, so that turning Bluetooth off or on, here or elsewhere, shows at once.
    val bluetoothOn by remember(context, bluetooth) { context.bluetoothOn(bluetooth) }
        .collectAsStateWithLifecycle(bluetooth.isEnabled)
    // The probe given to Android's dialog, and the dialog on screen: saved, as the dialog's result
    // may come back to a new activity, or a new process, which has seen nothing.
    var pending by rememberSaveable(stateSaver = NearbyProbeSaver) { mutableStateOf<NearbyProbe?>(null) }
    var dialogShown by rememberSaveable { mutableStateOf(false) }
    // Saved too, for the pick and D9 to outlive a rotation; the list comes back with a new scan.
    val searchSaver = remember(bluetooth) {
        listSaver<SearchState, String>(
            save = { listOf(it.phase.name, it.chosen.orEmpty()) },
            restore = { (phase, chosen) ->
                SearchState(bluetooth.isEnabled, SearchPhase.valueOf(phase), chosen = chosen.ifEmpty { null })
                    .restored(bluetooth.isEnabled, pending.takeIf { dialogShown })
            },
        )
    }
    var search by rememberSaveable(stateSaver = searchSaver) { mutableStateOf(SearchState(bluetooth.isEnabled)) }
    var sightings by remember { mutableStateOf(emptyList<ScanSighting>()) }
    var attempt by remember { mutableIntStateOf(0) }
    var now by remember { mutableStateOf(ElapsedRealtime.markNow()) }
    val lifecycle by LocalLifecycleOwner.current.lifecycle.currentStateAsState()
    val foreground = lifecycle.isAtLeast(Lifecycle.State.STARTED)

    LaunchedEffect(bluetoothOn) {
        search = search.bluetooth(bluetoothOn)
        if (!bluetoothOn) sightings = emptyList()
    }
    LaunchedEffect(sightings, saved) {
        if (search.wantsScan) search = search.seen(nearbyProbes(sightings, saved.orEmpty(), drivers, claimant))
    }
    // Only while the screen shows: the scan stops in the background, and its time starts over.
    LaunchedEffect(foreground) { if (!foreground) search = search.paused() }

    LaunchedEffect(attempt, foreground && search.wantsScan) {
        if (!foreground || !search.wantsScan) return@LaunchedEffect
        val scan = context.scanOrNull(bluetooth, drivers)
        if (scan == null) {
            // Android has no scanner while Bluetooth is off, which the live state is about to show.
            if (bluetooth.isEnabled) search = search.scanFailed()
            return@LaunchedEffect
        }
        // A scan started too soon after others is dropped without a word: wait for its turn, and
        // only then give the search its time.
        delay(scanStarts.reserve())
        search = search.scanStarted(ElapsedRealtime.markNow())
        try {
            scan.collect { sighting -> sightings = sightings.with(sighting) }
        } catch (_: ScanFailedException) {
            search = search.scanFailed()
        } catch (_: BluetoothOffException) {
            // Bluetooth went off as the scan started: the live state is about to show it.
        }
    }
    LaunchedEffect(search.phase == SearchPhase.SCANNING) {
        while (isActive && search.phase == SearchPhase.SCANNING) {
            now = ElapsedRealtime.markNow()
            search = search.tick(now)
            delay(TICK_MILLIS)
        }
    }

    // Nothing to do with the answer: the live state shows Bluetooth turning on.
    val enable = rememberLauncherForActivityResult(StartActivityForResult()) {}
    val dialog = rememberLauncherForActivityResult(StartIntentSenderForResult()) { result ->
        val probe = pending
        if (result.resultCode != Activity.RESULT_OK || probe == null) {
            dialogShown = false
            search = search.cancelled()
            return@rememberLauncherForActivityResult
        }
        scope.launch(start = CoroutineStart.UNDISPATCHED) {
            val association = pairedAssociation(
                probe.address,
                associationFromResult(result.resultCode, result.data),
                CompanionAssociations(manager).current(),
            )
            if (association == null) {
                // Android associated nothing: back to the list.
                dialogShown = false
                search = search.cancelled()
                return@launch
            }
            // Saved even when the screen goes at once: Android holds the association already.
            withContext(NonCancellable) { store.save(probe.toSaved(association, System.currentTimeMillis())) }
        }
    }
    // Paired once the probe is saved, named as the saved probes list it (A5). Followed from the
    // saved probes, as the screen may be remade between the save and its end.
    LaunchedEffect(dialogShown, saved) {
        val probe = pending
        if (dialogShown && probe != null) savedProbeLabel(probe.address, saved.orEmpty())?.let(onPaired)
    }

    SearchScreen(
        bluetoothOn = search.bluetoothOn,
        status = search.phase.status(),
        progress = search.progress(now),
        rows = search.probes.map { it.toRow() },
        chosen = search.chosen,
        canContinue = search.canContinue,
        searchSeconds = SEARCH_TIMEOUT.inWholeSeconds.toInt(),
        onChoose = { address -> search = search.choose(address) },
        onContinue = {
            // A second tap lands while the first already handed the probe to Android.
            if (!search.canContinue) return@SearchScreen
            val probe = search.chosenProbe ?: return@SearchScreen
            search = search.pairing()
            pending = probe
            scope.launch {
                // Android looks for the probe on its own, and may never answer, as when Bluetooth
                // goes off meanwhile: past the search's own time, it did not find the probe again.
                val sender = try {
                    withTimeoutOrNull(SEARCH_TIMEOUT) { manager.awaitDialog(associationRequest(probe.address)) }
                } catch (_: AssociationFailedException) {
                    null
                }
                if (sender == null) {
                    search = search.notFoundAgain()
                    sightings = emptyList()
                    return@launch
                }
                dialogShown = true
                dialog.launch(IntentSenderRequest.Builder(sender).build())
            }
        },
        onTurnOn = { enable.launch(Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE)) },
        onTryAgain = {
            sightings = emptyList()
            search = search.retry()
            attempt++
        },
        onCancel = onBack,
        onBack = onBack,
    )
}

private fun SearchPhase.status(): SearchStatus = when (this) {
    SearchPhase.PREPARING -> SearchStatus.Preparing
    SearchPhase.SCANNING -> SearchStatus.Scanning
    SearchPhase.NOTHING_FOUND -> SearchStatus.NothingFound
    SearchPhase.PAIRING -> SearchStatus.Pairing
}

private fun NearbyProbe.toRow(): SearchRow = SearchRow(
    address = address,
    label = label,
    driverKey = driverKey,
    signal = when (signal) {
        ScanSignalLevel.GOOD -> ProbeSignal.Good
        ScanSignalLevel.FAIR -> ProbeSignal.Fair
        ScanSignalLevel.WEAK -> ProbeSignal.Weak
        null -> null
    },
    alreadySaved = alreadySaved,
)

/**
 * A6, the battery hint. Allow opens the system's battery-optimisation settings, where the person
 * turns it off for Rotisseur; the app does not ask Android directly, a request the Play policy
 * keeps for few apps. Back from the settings, the wizard ends once the app is no longer
 * battery-optimised, and stays on A6 otherwise. Not now ends it.
 */
@Composable
private fun BatteryStep(onDone: () -> Unit) {
    val context = LocalContext.current
    val settings = rememberLauncherForActivityResult(StartActivityForResult()) {
        if (!context.batteryOptimised()) onDone()
    }
    BatteryScreen(
        onAllow = {
            try {
                settings.launch(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
            } catch (_: ActivityNotFoundException) {
                // A phone without that list: the app's own page, where its battery use is set too.
                settings.launch(context.appSettings())
            }
        },
        onNotNow = onDone,
    )
}

/** Whether Android may pause the app to save battery. */
private fun Context.batteryOptimised(): Boolean =
    !getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(packageName)

/** The app's page in the system settings, where a permission Android no longer asks for is allowed. */
internal fun Context.appSettings(): Intent =
    Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, "package:$packageName".toUri())

/** The scan for the drivers' probes, or null without the permission or a Bluetooth LE scanner. */
internal fun Context.scanOrNull(bluetooth: BluetoothAdapter, drivers: List<DriverInfo>): Flow<ScanSighting>? {
    // Spelled out rather than through holds(), for lint to see the check.
    if (checkSelfPermission(Manifest.permission.BLUETOOTH_SCAN) != PackageManager.PERMISSION_GRANTED) return null
    val scanner = bluetooth.bluetoothLeScanner ?: return null
    return scanner.sightings(androidScanFilters(scanFilters(drivers)))
}

/** These sightings with [sighting] in place of the previous one at its address. */
private fun List<ScanSighting>.with(sighting: ScanSighting): List<ScanSighting> {
    val index = indexOfFirst { sameAddress(it.address, sighting.address) }
    return if (index < 0) this + sighting else toMutableList().apply { set(index, sighting) }
}

private val NearbyProbeSaver = listSaver<NearbyProbe?, Any?>(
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
                rssi = values[4] as Int?,
            )
        }
    },
)
