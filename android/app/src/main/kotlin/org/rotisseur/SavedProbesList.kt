// The list of saved probes (`probe-pairing` › List of saved probes, Presence of saved probes, List
// that cannot scan, docs/UX.md B1, B2 and B4, with the banners D1, D2, D2b and D10): the screen of
// `:ui` over the rows of `:pairing`, and what only Android does, the scan that keeps the last-seen
// times current, the permission and Bluetooth it needs, the clock's format and Forget's bottom
// sheet.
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
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.rotisseur.pairing.LastSeen
import org.rotisseur.pairing.ListScanBlock
import org.rotisseur.pairing.PermissionRoute
import org.rotisseur.pairing.SavedProbeRow
import org.rotisseur.pairing.SavedProbeStore
import org.rotisseur.pairing.listScanBlock
import org.rotisseur.pairing.recordSightings
import org.rotisseur.pairing.restartedScan
import org.rotisseur.pairing.savedProbeRows
import org.rotisseur.system.BluetoothOffException
import org.rotisseur.system.NEARBY_DEVICES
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
import org.rotisseur.ui.probes.ProbesScreen
import uniffi.rotisseur_uniffi.DriverInfo

/**
 * The saved probes, each with its presence. While the list shows, Bluetooth on and the permission
 * held, it scans for them, the scan started again every few minutes, and records when it hears
 * each. When it cannot scan, a banner says why and how to fix it, and the scan starts again as
 * soon as it can. "Pair a probe" calls [onPair], the gear [onSettings].
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SavedProbesList(
    store: SavedProbeStore,
    drivers: List<DriverInfo>,
    bluetooth: BluetoothAdapter,
    refusals: PermissionRefusals,
    showsRationale: (String) -> Boolean,
    onPair: () -> Unit,
    onSettings: () -> Unit,
) {
    val context = LocalContext.current
    val rows by remember(store) { savedProbeRows(store.probes, System::currentTimeMillis, ZoneId::systemDefault) }
        .collectAsStateWithLifecycle<List<SavedProbeRow>?>(null)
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
    val canScan = foreground && bluetoothOn && missing.isEmpty()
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
    val block = listScanBlock(missing.isNotEmpty(), route, bluetoothOn, failures)

    val locale = LocalConfiguration.current.locales[0]
    val formats = remember(locale, DateFormat.is24HourFormat(context)) {
        PresenceFormats(locale, DateFormat.is24HourFormat(context))
    }
    // A probe the list cannot hear is not said to be nearby.
    val shown = rows?.map { if (block != null) it.unheard() else it }?.map { row ->
        ProbeListRow(row.probe.address, row.label, row.probe.driverKey, row.lastSeen?.let(formats::presence))
    }

    // The probe whose Forget sheet shows, by its address, kept across a configuration change.
    var forgetting by rememberSaveable { mutableStateOf<String?>(null) }
    // Out of the sheet's block, which leaves as the sheet closes: Forget outlives the sheet.
    val scope = rememberCoroutineScope()
    ProbesScreen(
        shown,
        onPair,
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
                ListScanBlock.NEARBY_REFUSED -> request.launch(NEARBY_DEVICES.toTypedArray())
                ListScanBlock.NEARBY_REFUSED_FOR_GOOD -> settings.launch(context.appSettings())
                ListScanBlock.BLUETOOTH_OFF -> enable.launch(Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE))
                ListScanBlock.SEARCH_INTERRUPTED -> attempt++
            }
        },
    )

    val row = rows?.firstOrNull { it.probe.address == forgetting }
    if (row != null) {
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
                row.label,
                onForget = {
                    close {
                        try {
                            store.forget(row.probe)
                        } catch (_: IOException) {
                            // The file is full or unreadable: the probe stays listed, to forget again.
                        }
                    }
                },
                onCancel = { close() },
            )
        }
    }
    // The probe went while its sheet showed, forgotten outside the app: the sheet closes.
    LaunchedEffect(row == null && rows != null) { if (row == null && rows != null) forgetting = null }
}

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
