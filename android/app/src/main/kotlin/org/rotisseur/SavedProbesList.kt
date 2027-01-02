// The list of saved probes (`probe-pairing` › List of saved probes, Presence of saved probes, List
// that cannot scan, docs/UX.md B1 to B4, with the banners D1, D2, D2b and D10, and D7 once a
// monitored probe is back in its charger; `gateway-pairing` › Gateway reached from the app, Gateway
// probes in the list): the screen of `:ui` over the rows of `:pairing`, and
// what only Android does, the scan that keeps the last-seen times current, the permission and
// Bluetooth it needs, the clock's format and Forget's bottom sheet.
package org.rotisseur

import android.bluetooth.BluetoothAdapter
import android.content.Intent
import android.text.format.DateFormat
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.RequestMultiplePermissions
import androidx.activity.result.contract.ActivityResultContracts.StartActivityForResult
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SheetValue
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.compose.currentStateAsState
import java.io.IOException
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.rotisseur.cook.MonitorService
import org.rotisseur.cook.Monitors
import org.rotisseur.cook.rememberTimeOfDay
import org.rotisseur.cook.toRow
import org.rotisseur.monitoring.CookMonitor
import org.rotisseur.pairing.GatewayProbeRow
import org.rotisseur.pairing.GatewayProbeStore
import org.rotisseur.pairing.LastSeen
import org.rotisseur.pairing.ListScanBlock
import org.rotisseur.pairing.PermissionRoute
import org.rotisseur.pairing.SavedProbeRow
import org.rotisseur.pairing.SavedProbeStore
import org.rotisseur.pairing.gatewayProbeRows
import org.rotisseur.pairing.listScanBlock
import org.rotisseur.pairing.recordSightings
import org.rotisseur.pairing.restartedScan
import org.rotisseur.pairing.savedProbeRows
import org.rotisseur.system.BluetoothOffException
import org.rotisseur.system.NEARBY_DEVICES_REQUEST
import org.rotisseur.system.NothingToMonitor
import org.rotisseur.system.NothingToMonitorFile
import org.rotisseur.system.PermissionRefusals
import org.rotisseur.system.ScanFailedException
import org.rotisseur.system.bluetoothOn
import org.rotisseur.system.holds
import org.rotisseur.system.missingNearbyDevices
import org.rotisseur.system.scanStarts
import org.rotisseur.ui.probes.ForgetSheet
import org.rotisseur.ui.probes.ListNotice
import org.rotisseur.ui.probes.ProbeListRow
import org.rotisseur.ui.probes.ProbePresence
import org.rotisseur.ui.probes.ProbesNotice
import org.rotisseur.ui.probes.ProbesScreen
import uniffi.rotisseur_uniffi.DriverInfo

/**
 * The saved probes, each with its presence. While the list shows, Bluetooth on and the permission
 * held, it scans for them, the scan started again every few minutes, and records when it hears
 * each. When it cannot scan, a banner says why and how to fix it, and the scan starts again as
 * soon as it can. "Pair a probe" calls [onPair], "Follow through a gateway" [onGateway], the gear
 * [onSettings], a tap on a row [onOpen]. The probes saved through a gateway, of [gatewayStore], come
 * after the others; with them alone, the list neither scans nor says what a scan would need.
 * A monitored probe's row shows its cook (B3); one whose monitoring ended in its charger shows so,
 * with D7's message; one whose monitoring ended with nothing to monitor shows so until monitored
 * again, with a message the first time the list shows after it, kept on disk so that a later
 * opening of the app still shows it.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SavedProbesList(
    store: SavedProbeStore,
    gatewayStore: GatewayProbeStore,
    drivers: List<DriverInfo>,
    bluetooth: BluetoothAdapter,
    refusals: PermissionRefusals,
    showsRationale: (String) -> Boolean,
    onPair: () -> Unit,
    onGateway: () -> Unit,
    onOpen: (ProbeListRow) -> Unit,
    onSettings: () -> Unit,
) {
    val context = LocalContext.current
    val rows by remember(store) { savedProbeRows(store.probes, System::currentTimeMillis, ZoneId::systemDefault) }
        .collectAsStateWithLifecycle<List<SavedProbeRow>?>(null)
    val gatewayRows by remember(gatewayStore) {
        gatewayProbeRows(gatewayStore.probes, System::currentTimeMillis, ZoneId::systemDefault)
    }.collectAsStateWithLifecycle<List<GatewayProbeRow>?>(null)
    val bluetoothOn by remember(context, bluetooth) { context.bluetoothOn(bluetooth) }
        .collectAsStateWithLifecycle(bluetooth.isEnabled)
    val lifecycle by LocalLifecycleOwner.current.lifecycle.currentStateAsState()
    val foreground = lifecycle.isAtLeast(Lifecycle.State.STARTED)

    // The permission, looked at again on every answer, and on coming back from the settings or
    // another app, where it may have been taken back.
    var checks by remember { mutableIntStateOf(0) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { checks++ }
    val missing = remember(checks) { context.missingNearbyDevices() }
    val route = remember(checks) {
        if (missing.isEmpty()) PermissionRoute.REQUEST else refusals.route(missing, showsRationale)
    }
    val request = rememberLauncherForActivityResult(RequestMultiplePermissions()) { granted ->
        refusals.record(granted, showsRationale)
        checks++
    }
    val settings = rememberLauncherForActivityResult(StartActivityForResult()) {
        refusals.forgetGranted(context::holds)
        checks++
    }
    val enable = rememberLauncherForActivityResult(StartActivityForResult()) {}

    // Only while the list shows, Bluetooth on and the permission held, so that it starts again as
    // soon as all three are back. A scan Android refuses is tried again within a minute, and
    // shows a banner once refused twice in a row; Try again starts it at once, and the banner
    // stays until a scan runs.
    var failures by remember { mutableIntStateOf(0) }
    var attempt by remember { mutableIntStateOf(0) }
    // A list of gateway probes alone has nothing to hear over Bluetooth, nor to ask for it.
    val scans = !rows.isNullOrEmpty() || gatewayRows.isNullOrEmpty()
    val canScan = scans && foreground && bluetoothOn && missing.isEmpty()
    LaunchedEffect(attempt, canScan) {
        if (!canScan) {
            failures = 0
            return@LaunchedEffect
        }
        // A scan Android would not start because Bluetooth went off counts as refused: if
        // Bluetooth is off indeed, this effect ends at once, as `bluetoothOn` turns false.
        val scan = restartedScan(
            scanStarts,
            isFailure = { it is ScanFailedException || it is BluetoothOffException },
            onFailures = { failures = it },
            failedSoFar = failures,
        ) {
            context.scanOrNull(bluetooth, drivers) ?: flow { throw ScanFailedException(0) }
        }
        store.recordSightings(scan, System::currentTimeMillis)
    }
    val block = if (scans) listScanBlock(missing.isNotEmpty(), route, bluetoothOn, failures) else null

    val locale = LocalConfiguration.current.locales[0]
    val formats = remember(locale, DateFormat.is24HourFormat(context)) {
        PresenceFormats(locale, DateFormat.is24HourFormat(context))
    }
    val monitored by Monitors.probes.collectAsStateWithLifecycle()
    val inCharger by Monitors.inCharger.collectAsStateWithLifecycle()
    val docked by Monitors.probeDocked.collectAsStateWithLifecycle()
    val idleFile = remember(context) { NothingToMonitorFile(context) }
    val idle by remember(idleFile) { idleFile.changes() }.collectAsStateWithLifecycle(null)
    val timeOfDay = rememberTimeOfDay()

    fun presenceOf(address: String, lastHeardMillis: Long?, lastSeen: LastSeen?): ProbePresence? {
        // Back in its charger, until a later sighting says more recent news (lid open, or out again).
        val ended = idle?.get(address)
        return if (Monitors.stillInCharger(inCharger[address], lastHeardMillis)) {
            ProbePresence.InCharger
        } else if (ended != null) {
            ProbePresence.NothingToMonitor(NOTHING_TO_MONITOR_MINUTES, ended == NothingToMonitor.Cause.NO_SIGNAL)
        } else {
            lastSeen?.let(formats::presence)
        }
    }
    // A probe the list cannot hear is not said to be nearby.
    val direct = rows?.map { if (block != null) it.unheard() else it }?.map { row ->
        val address = row.probe.address
        ProbeListRow(
            address,
            row.label,
            row.probe.driverKey,
            presenceOf(address, row.probe.lastSeenMillis, row.lastSeen),
            monitored[address]?.state?.toRow(timeOfDay),
        )
    }
    val throughGateways = gatewayRows?.map { row ->
        val key = row.probe.key
        ProbeListRow(
            key,
            row.probe.label,
            row.probe.driverKey,
            presenceOf(key, row.probe.lastFollowedMillis, row.lastFollowed),
            monitored[key]?.state?.toRow(timeOfDay),
            gateway = row.probe.gatewayName,
        )
    }
    // Null until both files are read, so that the list does not show half of itself.
    val shown = if (direct != null && throughGateways != null) direct + throughGateways else null
    // D7's message shows a few seconds, as a snackbar does.
    LaunchedEffect(docked) {
        if (docked) {
            delay(NOTICE_MILLIS)
            Monitors.dockedShown()
        }
    }
    // Its own message waits for D7's to end, then shows a few seconds as well, for the probe it
    // concerns: one monitored again or forgotten meanwhile has nothing more to say.
    val idleShown = idle?.unseen?.takeIf { foreground && !docked }
    LaunchedEffect(idleShown) {
        if (idleShown != null) {
            delay(NOTICE_MILLIS)
            idleFile.seen(idleShown)
        }
    }

    // The probe whose Forget sheet shows, by its address or its key, kept across a configuration change.
    var forgetting by rememberSaveable { mutableStateOf<String?>(null) }
    // Out of the sheet's block, which leaves as the sheet closes: Forget outlives the sheet.
    val scope = rememberCoroutineScope()
    ProbesScreen(
        shown,
        onPair,
        onOpen = onOpen,
        onForget = { forgetting = it.address },
        onSettings = onSettings,
        notice = when (block) {
            null -> null
            ListScanBlock.NEARBY_REFUSED -> ListNotice.NearbyRefused
            ListScanBlock.NEARBY_REFUSED_FOR_GOOD -> ListNotice.NearbyRefusedForGood
            ListScanBlock.BLUETOOTH_OFF -> ListNotice.BluetoothOff
            ListScanBlock.SEARCH_INTERRUPTED -> ListNotice.SearchInterrupted
        },
        onNoticeAction = {
            when (block) {
                null -> Unit
                ListScanBlock.NEARBY_REFUSED -> request.launch(NEARBY_DEVICES_REQUEST.toTypedArray())
                ListScanBlock.NEARBY_REFUSED_FOR_GOOD -> settings.launch(context.appSettings())
                ListScanBlock.BLUETOOTH_OFF -> enable.launch(Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE))
                ListScanBlock.SEARCH_INTERRUPTED -> attempt++
            }
        },
        message = when {
            docked -> ProbesNotice.MonitoringEnded
            idleShown != null -> ProbesNotice.NothingToMonitor(
                NOTHING_TO_MONITOR_MINUTES,
                idle?.get(idleShown) == NothingToMonitor.Cause.NO_SIGNAL,
            )
            else -> null
        },
        onGateway = onGateway,
    )

    val row = rows?.firstOrNull { it.probe.address == forgetting }
    val gatewayRow = gatewayRows?.firstOrNull { it.probe.key == forgetting }
    val forgettable = row?.label ?: gatewayRow?.probe?.label
    if (forgettable != null) {
        val sheet = rememberBottomSheetState(
            initialValue = SheetValue.Hidden,
            enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
        )
        // What the button asked is done even when `hide()` does not finish: a drag on the sheet
        // cancels it, and so does the screen leaving, as the phone turns.
        fun close(then: suspend () -> Unit = {}) {
            scope.launch {
                try {
                    sheet.hide()
                } finally {
                    forgetting = null
                    withContext(NonCancellable) { then() }
                }
            }
        }
        ModalBottomSheet(
            onDismissRequest = { forgetting = null },
            sheetState = sheet,
            containerColor = Color.Transparent,
            dragHandle = null,
            contentWindowInsets = { WindowInsets(0) },
        ) {
            ForgetSheet(
                forgettable,
                onForget = {
                    close {
                        try {
                            if (row != null) {
                                store.forget(row.probe)
                                MonitorService.forgotten(context, row.probe.address)
                            } else if (gatewayRow != null) {
                                gatewayStore.forget(gatewayRow.probe)
                                MonitorService.forgotten(context, gatewayRow.probe.key)
                            }
                        } catch (_: IOException) {
                            // The file is full or unreadable: the probe stays listed, to forget again.
                        }
                    }
                },
                onCancel = { close() },
                throughGateway = gatewayRow != null,
            )
        }
    }
    // The probe went while its sheet showed, forgotten outside the app: the sheet closes.
    val gone = forgettable == null && shown != null
    LaunchedEffect(gone) { if (gone) forgetting = null }
}

/** How long D7's message, or the one of monitoring ended with nothing to monitor, shows, as a short snackbar. */
private const val NOTICE_MILLIS = 4_000L

/** After how many minutes with nothing to monitor monitoring ends, as the list says it. */
private const val NOTHING_TO_MONITOR_MINUTES = (CookMonitor.NOTHING_TO_MONITOR_MILLIS / 60_000L).toInt()

/** The phone's formats of a time and a date, in [locale], on its 12- or 24-hour clock. */
private class PresenceFormats(private val locale: Locale, is24Hour: Boolean) {
    private val time = formatter(if (is24Hour) "Hm" else "hma")
    private val date = formatter("dMMM")
    private val dateWithYear = formatter("dMMMy")

    private fun formatter(skeleton: String) =
        DateTimeFormatter.ofPattern(DateFormat.getBestDateTimePattern(locale, skeleton), locale)

    fun presence(lastSeen: LastSeen): ProbePresence = when (lastSeen) {
        LastSeen.Nearby -> ProbePresence.Nearby
        is LastSeen.MinutesAgo -> ProbePresence.MinutesAgo(lastSeen.minutes)
        is LastSeen.Today -> ProbePresence.Today(time.format(lastSeen.at))
        is LastSeen.Yesterday -> ProbePresence.Yesterday(time.format(lastSeen.at))
        is LastSeen.Earlier -> ProbePresence.Earlier(
            (if (lastSeen.at.year == LocalDate.now().year) date else dateWithYear).format(lastSeen.at),
        )
    }
}
