// The cook screen of a monitored probe (docs/UX.md C1 to C7, D1, D3, D5, D6 and D8): the screen of
// `:ui` over the state the service publishes and Bluetooth's, its buttons sent to the service, the
// phone's clock, and whether the app may notify.
package org.rotisseur.cook

import android.bluetooth.BluetoothAdapter
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.SystemClock
import android.provider.Settings
import android.text.format.DateFormat
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.StartActivityForResult
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SheetValue
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.core.app.NotificationManagerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.rotisseur.system.bluetoothOn
import org.rotisseur.ui.cook.CookScreen
import org.rotisseur.ui.cook.IncompleteData
import org.rotisseur.ui.cook.IncompleteDataSheet

/** How long the screen waits for the service's first state before it gives way to the list. */
private const val FIRST_STATE_MILLIS = 5_000L

/** How long "Code copied" shows, as a short snackbar. */
private const val CODE_COPIED_MILLIS = 4_000L

/**
 * The cook screen of the probe at [address], while it is monitored. Once monitoring ends, "Done",
 * "Stop following" or the probe back in its charger, [onLeave] goes back to the list. While
 * [bluetooth] is off, the screen says so, with the system's request to turn it on. [onTypePassword]
 * asks again for the password its gateway refused (D16), the cook followed all the while.
 */
@Composable
fun MonitoredCook(address: String, bluetooth: BluetoothAdapter, onTypePassword: () -> Unit, onLeave: () -> Unit) {
    val context = LocalContext.current
    val probes by Monitors.probes.collectAsStateWithLifecycle()
    val bluetoothOn by remember(context, bluetooth) { context.bluetoothOn(bluetooth) }
        .collectAsStateWithLifecycle(bluetooth.isEnabled)
    val enable = rememberLauncherForActivityResult(StartActivityForResult()) {}
    val monitored = probes[address]
    // The service publishes the probe a moment after the list asked to monitor it, or after the
    // app's process came back, which is why the screen does not remember it across one. Both
    // restart with another probe, as when its notification opens the screen over this one.
    var shown by remember(address) { mutableStateOf(false) }
    LaunchedEffect(address, monitored != null) {
        if (monitored != null) {
            shown = true
        } else if (shown) {
            onLeave()
        } else {
            delay(FIRST_STATE_MILLIS)
            onLeave()
        }
    }
    // D3: the person may turn notifications off in the system settings, and back on, at any time.
    var notificationsOn by remember { mutableStateOf(notificationsEnabled(context)) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { notificationsOn = notificationsEnabled(context) }
    // Whether the incomplete data sheet shows, kept across a configuration change.
    var showingIncompleteData by rememberSaveable(address) { mutableStateOf(false) }
    // Android 13 and later confirm a copy themselves; before, "Code copied" shows a few seconds.
    var codeCopied by remember(address) { mutableStateOf(false) }
    LaunchedEffect(codeCopied) {
        if (codeCopied) {
            delay(CODE_COPIED_MILLIS)
            codeCopied = false
        }
    }
    // Out of the sheet's block, which leaves as the sheet closes.
    val scope = rememberCoroutineScope()
    if (monitored == null) return
    val timeOfDay = rememberTimeOfDay()
    val state = monitored.state.toScreen(monitored.probe.label, monitored.probe.driverKey, monitored.atMillis, bluetoothOn, timeOfDay)
    CookScreen(
        state = state,
        onBack = onLeave,
        onGotIt = { MonitorService.acknowledge(context, address) },
        onDone = { MonitorService.done(context, address) },
        onStop = { MonitorService.stop(context, address) },
        onRetry = { MonitorService.retry(context, address) },
        onTurnOnBluetooth = { enable.launch(Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE)) },
        notificationsOff = !notificationsOn,
        onTurnOnNotifications = { context.startActivity(notificationSettings(context)) },
        onIncompleteData = { showingIncompleteData = true },
        codeCopied = codeCopied,
        onTypePassword = onTypePassword,
    )
    // The sheet closes by itself once the frames arrive whole again: the problem is gone, and a
    // later one shows only its chip until it is tapped.
    val incompleteData = state.incompleteData
    LaunchedEffect(incompleteData == null) { if (incompleteData == null) showingIncompleteData = false }
    if (showingIncompleteData && incompleteData != null) {
        IncompleteDataDetails(
            incompleteData,
            scope,
            onCopied = { if (Build.VERSION.SDK_INT <= Build.VERSION_CODES.S_V2) codeCopied = true },
            onClose = { showingIncompleteData = false },
        )
    }
}

/**
 * The incomplete data sheet, over the cook screen: "Copy the code" puts the core's text on the
 * clipboard, alone, tells [onCopied], then closes the sheet. The code is copied even when `hide()`
 * does not finish.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun IncompleteDataDetails(data: IncompleteData, scope: CoroutineScope, onCopied: () -> Unit, onClose: () -> Unit) {
    val context = LocalContext.current
    val sheet = rememberBottomSheetState(
        initialValue = SheetValue.Hidden,
        enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
    )
    ModalBottomSheet(
        onDismissRequest = onClose,
        sheetState = sheet,
        containerColor = Color.Transparent,
        dragHandle = null,
        contentWindowInsets = { WindowInsets(0) },
    ) {
        IncompleteDataSheet(
            data,
            onCopy = {
                copyCode(context, data.text)
                onCopied()
                scope.launch {
                    try {
                        sheet.hide()
                    } finally {
                        onClose()
                    }
                }
            },
        )
    }
}

/** Puts [code], and nothing else, on the clipboard. */
private fun copyCode(context: Context, code: String) {
    val clipboard = context.getSystemService(ClipboardManager::class.java)
    clipboard.setPrimaryClip(ClipData.newPlainText(code, code))
}

private fun notificationsEnabled(context: Context): Boolean =
    NotificationManagerCompat.from(context).areNotificationsEnabled()

/** The app's notification settings, where the person turns them back on (D3). */
private fun notificationSettings(context: Context): Intent =
    Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)

/**
 * Words a time on the monotonic clock as a time of day, in the phone's language and on its 12- or
 * 24-hour clock.
 */
@Composable
fun rememberTimeOfDay(): (Long) -> String {
    val context = LocalContext.current
    val locale = LocalConfiguration.current.locales[0]
    val is24Hour = DateFormat.is24HourFormat(context)
    return remember(locale, is24Hour) { timeOfDay(locale, is24Hour) }
}

/** [rememberTimeOfDay] outside a composition: for the notifications, which the service builds. */
fun timeOfDay(context: Context): (Long) -> String =
    timeOfDay(context.resources.configuration.locales[0], DateFormat.is24HourFormat(context))

private fun timeOfDay(locale: Locale, is24Hour: Boolean): (Long) -> String {
    val format = DateTimeFormatter.ofPattern(DateFormat.getBestDateTimePattern(locale, if (is24Hour) "Hm" else "hma"), locale)
    return { atMillis -> format.format(Instant.ofEpochMilli(wallClock(atMillis)).atZone(ZoneId.systemDefault())) }
}

/** The wall-clock time of [atMillis], a time on the monotonic clock that the core's stages use. */
fun wallClock(atMillis: Long): Long = System.currentTimeMillis() + (atMillis - SystemClock.elapsedRealtime())
