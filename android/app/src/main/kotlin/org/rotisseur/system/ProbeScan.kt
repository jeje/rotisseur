// The scan, on Android: the drivers' discovery filters as Android's scan filters, each scan result
// as a sighting that the pairing module sorts (`probe-pairing` › Supported probes only), and
// whether Bluetooth is on to scan at all.
package org.rotisseur.system

import android.Manifest
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.le.BluetoothLeScanner
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanFilter
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.Context
import android.content.IntentFilter
import android.os.Build
import android.os.ParcelUuid
import android.os.SystemClock
import androidx.annotation.RequiresPermission
import androidx.core.content.ContextCompat
import androidx.core.content.receiveBroadcasts
import androidx.core.util.size
import kotlin.time.AbstractLongTimeSource
import kotlin.time.DurationUnit
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import org.rotisseur.pairing.AddressType
import org.rotisseur.pairing.ScanFilterSpec
import org.rotisseur.pairing.ScanSighting
import org.rotisseur.pairing.ScanStarts
import uniffi.rotisseur_uniffi.Advertisement
import uniffi.rotisseur_uniffi.ManufacturerData

/** Android's scan filters for [specs]: a device passes when any of them passes it. */
fun androidScanFilters(specs: List<ScanFilterSpec>): List<ScanFilter> = specs.map { spec ->
    ScanFilter.Builder().apply {
        spec.name?.let { setDeviceName(it) }
        spec.serviceUuid?.let { setServiceUuid(ParcelUuid(it)) }
    }.build()
}

/**
 * This scan result as a sighting. Android merges a scan response into the advertising packet, so
 * the name and the data of both reach the core together. The signal goes on as Android reports
 * it, 127 when the controller did not measure it: the core judges it with the rest.
 */
fun ScanResult.toSighting(): ScanSighting {
    val record = scanRecord
    val manufacturerData = record?.manufacturerSpecificData?.let { byCompany ->
        List(byCompany.size) { index ->
            ManufacturerData(companyId = byCompany.keyAt(index).toUShort(), data = byCompany.valueAt(index))
        }
    }
    return ScanSighting(
        address = device.address,
        addressType = device.addressTypeOrNull(),
        rssi = rssi,
        advertisement = Advertisement(
            localName = record?.deviceName,
            serviceUuids = record?.serviceUuids.orEmpty().map { it.uuid },
            manufacturerData = manufacturerData.orEmpty(),
        ),
    )
}

/** The device's address type, which Android tells from API 35 on. */
private fun BluetoothDevice.addressTypeOrNull(): AddressType? {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.VANILLA_ICE_CREAM) return null
    return when (addressType) {
        BluetoothDevice.ADDRESS_TYPE_PUBLIC -> AddressType.PUBLIC
        BluetoothDevice.ADDRESS_TYPE_RANDOM -> AddressType.RANDOM
        else -> null
    }
}

/** Android's clock that keeps counting in deep sleep, the one its limit on scans reads. */
object ElapsedRealtime : AbstractLongTimeSource(DurationUnit.NANOSECONDS) {
    override fun read(): Long = SystemClock.elapsedRealtimeNanos()
}

/** The scans this process starts: [ScanStarts.reserve] before each. */
val scanStarts = ScanStarts(ElapsedRealtime)

/** A scan Android could not start, with its `ScanCallback` error code. */
class ScanFailedException(val errorCode: Int) : Exception("Bluetooth scan failed: error $errorCode")

/** A scan that could not start because Bluetooth went off after the app checked it. */
class BluetoothOffException : Exception("Bluetooth is off")

/**
 * The devices that pass [filters], while the flow is collected: a scan that only listens, and
 * stops when the collector does. Fails with [ScanFailedException] when Android cannot scan, and
 * with [BluetoothOffException] when Bluetooth is off.
 */
@RequiresPermission(Manifest.permission.BLUETOOTH_SCAN)
fun BluetoothLeScanner.sightings(filters: List<ScanFilter>): Flow<ScanSighting> = callbackFlow {
    val callback = object : ScanCallback() {
        override fun onScanResult(callbackType: Int, result: ScanResult) {
            trySend(result.toSighting())
        }

        override fun onBatchScanResults(results: List<ScanResult>) {
            results.forEach { trySend(it.toSighting()) }
        }

        override fun onScanFailed(errorCode: Int) {
            close(ScanFailedException(errorCode))
        }
    }
    val settings = ScanSettings.Builder().setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY).build()
    // Android refuses to start or stop a scan with an IllegalStateException once Bluetooth is off.
    try {
        startScan(filters, settings, callback)
    } catch (_: IllegalStateException) {
        close(BluetoothOffException())
    }
    awaitClose {
        try {
            stopScan(callback)
        } catch (_: IllegalStateException) {
            // Bluetooth went off, and the scan stopped with it.
        }
    }
}

/**
 * Whether Bluetooth is on, while the flow is collected: now, then each time it turns on or off.
 * Bluetooth turning on or off counts as off.
 */
fun Context.bluetoothOn(adapter: BluetoothAdapter): Flow<Boolean> = channelFlow {
    // The receiver is registered before the state is read, so a change in between is not lost:
    // receiveBroadcasts registers it before it first suspends.
    launch(start = CoroutineStart.UNDISPATCHED) {
        receiveBroadcasts(IntentFilter(BluetoothAdapter.ACTION_STATE_CHANGED), ContextCompat.RECEIVER_NOT_EXPORTED) { intent ->
            trySend(intent?.getIntExtra(BluetoothAdapter.EXTRA_STATE, BluetoothAdapter.ERROR) == BluetoothAdapter.STATE_ON)
        }
    }
    send(adapter.isEnabled)
}.distinctUntilChanged()
